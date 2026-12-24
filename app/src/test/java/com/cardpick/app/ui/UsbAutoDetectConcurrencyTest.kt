package com.cardpick.app.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class UsbAutoDetectConcurrencyTest {

    @Test
    fun shouldSkipAutoDetectForActiveUsbMount_onlySkipsWhenDirectDriveAndMountActive() {
        assertFalse(shouldSkipAutoDetectForActiveUsbMount(enableUsbDirectDrive = false, isUsbMountActive = false))
        assertFalse(shouldSkipAutoDetectForActiveUsbMount(enableUsbDirectDrive = false, isUsbMountActive = true))
        assertFalse(shouldSkipAutoDetectForActiveUsbMount(enableUsbDirectDrive = true, isUsbMountActive = false))
        assertTrue(shouldSkipAutoDetectForActiveUsbMount(enableUsbDirectDrive = true, isUsbMountActive = true))
    }

    @Test
    fun autoDetectCoalescer_coalescesResumeIntoActiveInitForceReload() {
        val coalescer = AutoDetectCoalescer()

        val initToken = coalescer.tryBegin(forceReload = true, isCurrentJobActive = false)
        assertNotNull(initToken)

        // onResume(forceReload = false) arrives while init(forceReload = true) is still running
        assertNull(coalescer.tryBegin(forceReload = false, isCurrentJobActive = true))
        assertNull(coalescer.pollNextPass(initToken!!))

        coalescer.finish(initToken)

        // After finishing, a fresh call starts a new pass
        val nextToken = coalescer.tryBegin(forceReload = false, isCurrentJobActive = false)
        assertNotNull(nextToken)
        assertNotEquals(initToken, nextToken)
    }

    @Test
    fun autoDetectCoalescer_upgradesWeakActivePassWhenForceReloadArrives() {
        val coalescer = AutoDetectCoalescer()

        val token = coalescer.tryBegin(forceReload = false, isCurrentJobActive = false)!!
        // Another weak call is coalesced without scheduling a rerun
        assertNull(coalescer.tryBegin(forceReload = false, isCurrentJobActive = true))
        assertNull(coalescer.pollNextPass(token))

        // Strong forceReload=true calls coalesce into exactly one follow-up forceReload=true pass
        assertNull(coalescer.tryBegin(forceReload = true, isCurrentJobActive = true))
        assertNull(coalescer.tryBegin(forceReload = true, isCurrentJobActive = true))
        assertEquals(true, coalescer.pollNextPass(token))
        assertNull(coalescer.pollNextPass(token))

        coalescer.finish(token)
    }

    @Test
    fun autoDetectCoalescer_staleFinishDoesNotClobberNewRunAfterExternalCancel() {
        val coalescer = AutoDetectCoalescer()

        val oldToken = coalescer.tryBegin(forceReload = false, isCurrentJobActive = false)!!
        // Previous job was cancelled externally (isCurrentJobActive == false) before its finally ran
        val newToken = coalescer.tryBegin(forceReload = true, isCurrentJobActive = false)!!
        assertNotEquals(oldToken, newToken)

        // Late finally from old coroutine must NOT clear newToken
        coalescer.finish(oldToken)
        assertNull(coalescer.tryBegin(forceReload = false, isCurrentJobActive = true))

        coalescer.finish(newToken)
        assertNotNull(coalescer.tryBegin(forceReload = false, isCurrentJobActive = false))
    }

    @Test
    fun singleFlightProbe_coalescesConcurrentCallersOntoBackgroundThread() = runBlocking {
        val callerThreadName = Thread.currentThread().name
        val workerExecutor = Executors.newFixedThreadPool(2) { runnable ->
            Thread(runnable, "usb-probe-io-worker").apply { isDaemon = true }
        }
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        val ownerScope = CoroutineScope(SupervisorJob() + workerDispatcher)
        try {
            val invocations = AtomicInteger(0)
            val probeThreadName = AtomicReference<String>()
            val enteredProbe = CountDownLatch(1)
            val releaseProbe = CountDownLatch(1)

            val probe = SingleFlightProbe(
                ownerScope = ownerScope,
                dispatcher = workerDispatcher
            ) {
                val n = invocations.incrementAndGet()
                probeThreadName.set(Thread.currentThread().name)
                enteredProbe.countDown()
                assertTrue("Probe should be released before timeout", releaseProbe.await(5, TimeUnit.SECONDS))
                "device-$n"
            }

            val waitersEntered = CountDownLatch(6)
            val waiters = List(6) {
                async(Dispatchers.Default) {
                    waitersEntered.countDown()
                    probe.get()
                }
            }

            assertTrue("All waiters should be scheduled before release", waitersEntered.await(5, TimeUnit.SECONDS))
            assertTrue("Probe did not start on worker thread", enteredProbe.await(5, TimeUnit.SECONDS))
            // Yield briefly so remaining waiters enter SingleFlightProbe.get() while probe is blocked
            Thread.sleep(30L)
            releaseProbe.countDown()

            val results = waiters.awaitAll()
            assertEquals(1, invocations.get())
            assertEquals(List(6) { "device-1" }, results)
            assertTrue(
                "Expected worker thread prefix, got ${probeThreadName.get()}",
                probeThreadName.get().orEmpty().startsWith("usb-probe-io-worker")
            )
            assertNotEquals(callerThreadName, probeThreadName.get())

            // After completion, next call runs a fresh probe
            val secondResult = probe.get()
            assertEquals("device-2", secondResult)
            assertEquals(2, invocations.get())
        } finally {
            ownerScope.cancel()
            workerDispatcher.close()
            workerExecutor.shutdownNow()
        }
    }

    @Test
    fun singleFlightProbe_cancellingOneWaiterDoesNotCancelSharedProbeForOthers() = runBlocking {
        val workerExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "usb-probe-single-worker").apply { isDaemon = true }
        }
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        val ownerScope = CoroutineScope(SupervisorJob() + workerDispatcher)
        try {
            val invocations = AtomicInteger(0)
            val enteredProbe = CountDownLatch(1)
            val releaseProbe = CountDownLatch(1)

            val probe = SingleFlightProbe(
                ownerScope = ownerScope,
                dispatcher = workerDispatcher
            ) {
                invocations.incrementAndGet()
                enteredProbe.countDown()
                assertTrue(releaseProbe.await(5, TimeUnit.SECONDS))
                "shared-result"
            }

            val cancelledWaiter = launch(Dispatchers.Default) {
                try {
                    probe.get()
                } catch (ce: CancellationException) {
                    throw ce
                }
            }
            val survivingWaiter = async(Dispatchers.Default) { probe.get() }

            assertTrue(enteredProbe.await(5, TimeUnit.SECONDS))
            cancelledWaiter.cancel()
            cancelledWaiter.join()

            releaseProbe.countDown()
            assertEquals("shared-result", survivingWaiter.await())
            assertEquals(1, invocations.get())
        } finally {
            ownerScope.cancel()
            workerDispatcher.close()
            workerExecutor.shutdownNow()
        }
    }

    @Test
    fun singleFlightProbe_recoversCleanlyAfterFailure() = runBlocking {
        val workerExecutor = Executors.newSingleThreadExecutor()
        val workerDispatcher = workerExecutor.asCoroutineDispatcher()
        val ownerScope = CoroutineScope(SupervisorJob() + workerDispatcher)
        try {
            val attempts = AtomicInteger(0)
            val probe = SingleFlightProbe(
                ownerScope = ownerScope,
                dispatcher = workerDispatcher
            ) {
                if (attempts.incrementAndGet() == 1) {
                    throw IllegalStateException("transient binder failure")
                }
                "recovered"
            }

            val failed = runCatching { probe.get() }.exceptionOrNull()
            assertTrue(failed is IllegalStateException)
            assertEquals("recovered", probe.get())
            assertEquals(2, attempts.get())
        } finally {
            ownerScope.cancel()
            workerDispatcher.close()
            workerExecutor.shutdownNow()
        }
    }
}
