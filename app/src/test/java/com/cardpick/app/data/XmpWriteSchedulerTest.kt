package com.cardpick.app.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class XmpWriteSchedulerTest {

    @Test
    fun coalescesRapidEditsAndMergesMicroBatchAfterDebounce() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val batches = mutableListOf<List<XmpWriteRequest>>()
            val done = CompletableDeferred<Unit>()
            val scheduler = XmpWriteScheduler(
                scope = scope,
                debounceMs = 60L,
                writeBatch = { reqs ->
                    synchronized(batches) { batches.add(reqs) }
                    done.complete(Unit)
                    reqs.associate { it.photoKey to XmpWriteResult(success = true) }
                }
            )
            scheduler.setSourceGeneration(1L)
            scheduler.enqueue("A.JPG|1", PhotoEvaluation(rating = 1, flag = PhotoFlag.NONE), 1L)
            scheduler.enqueue("A.JPG|1", PhotoEvaluation(rating = 5, flag = PhotoFlag.PICKED), 1L)
            scheduler.enqueue("B.JPG|2", PhotoEvaluation(rating = 3, flag = PhotoFlag.NONE), 1L)

            done.await()
            synchronized(batches) {
                assertEquals(1, batches.size)
                val byKey = batches[0].associateBy { it.photoKey }
                assertEquals(setOf("A.JPG|1", "B.JPG|2"), byKey.keys)
                assertEquals(PhotoEvaluation(rating = 5, flag = PhotoFlag.PICKED), byKey.getValue("A.JPG|1").evaluation)
                assertEquals(PhotoEvaluation(rating = 3, flag = PhotoFlag.NONE), byKey.getValue("B.JPG|2").evaluation)
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun enforcesSingleFlightSerialExecutionAndFlushUnderNonCancellable() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val inFlight = AtomicInteger(0)
            val maxConcurrent = AtomicInteger(0)
            val writtenKeys = mutableListOf<String>()
            val firstStarted = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()

            val scheduler = XmpWriteScheduler(
                scope = scope,
                debounceMs = 5_000L,
                writeBatch = { reqs ->
                    val cur = inFlight.incrementAndGet()
                    maxConcurrent.accumulateAndGet(cur) { a, b -> maxOf(a, b) }
                    try {
                        if (reqs.any { it.photoKey == "A.JPG|1" }) {
                            firstStarted.complete(Unit)
                            releaseFirst.await()
                        }
                        delay(20L)
                        synchronized(writtenKeys) {
                            reqs.forEach { writtenKeys.add(it.photoKey) }
                        }
                        reqs.associate { it.photoKey to XmpWriteResult(success = true) }
                    } finally {
                        inFlight.decrementAndGet()
                    }
                }
            )
            scheduler.setSourceGeneration(1L)
            scheduler.enqueue("A.JPG|1", PhotoEvaluation(4, PhotoFlag.NONE), 1L)
            val flushJob1 = scheduler.flushNow(nonCancellable = true)
            firstStarted.await()

            // Enqueue & flush a second batch while first is still running
            scheduler.enqueue("B.JPG|2", PhotoEvaluation(2, PhotoFlag.NONE), 1L)
            val flushJob2 = scheduler.flushNow(nonCancellable = true)
            releaseFirst.complete(Unit)

            flushJob1?.join()
            flushJob2?.join()

            assertEquals(1, maxConcurrent.get())
            synchronized(writtenKeys) {
                assertEquals(listOf("A.JPG|1", "B.JPG|2"), writtenKeys)
            }
            assertFalse(scheduler.isWriting.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun removePending_preventsWriteForDeletedPhotos() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val written = mutableListOf<String>()
            val scheduler = XmpWriteScheduler(
                scope = scope,
                debounceMs = 5_000L,
                writeBatch = { reqs ->
                    synchronized(written) { reqs.forEach { written.add(it.photoKey) } }
                    reqs.associate { it.photoKey to XmpWriteResult(success = true) }
                }
            )
            scheduler.setSourceGeneration(1L)
            scheduler.enqueue("A.JPG|1", PhotoEvaluation(5, PhotoFlag.PICKED), 1L)
            scheduler.enqueue("B.JPG|2", PhotoEvaluation(3, PhotoFlag.NONE), 1L)
            scheduler.removePending(listOf("A.JPG|1"))

            scheduler.flushAndAwait()
            assertEquals(listOf("B.JPG|2"), written)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun direction2B_memorySingleRetrySucceedsAndSecondFailureDrops() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            var shouldFail = true
            val failures = mutableListOf<XmpBatchFailure>()
            val successes = mutableListOf<Set<String>>()

            val scheduler = XmpWriteScheduler(
                scope = scope,
                debounceMs = 5_000L,
                writeBatch = { reqs ->
                    reqs.associate { req ->
                        req.photoKey to if (shouldFail) {
                            XmpWriteResult(success = false, error = "Write protect")
                        } else {
                            XmpWriteResult(success = true)
                        }
                    }
                },
                onBatchSucceeded = { _, map -> successes.add(map.keys.toSet()) },
                onBatchFailed = { _, f -> failures.add(f) }
            )

            // 1. First failure -> kept in memory, isFinalDrop = false
            scheduler.setSourceGeneration(1L)
            scheduler.enqueue("A.JPG|1", PhotoEvaluation(5, PhotoFlag.PICKED), 1L)
            scheduler.flushAndAwait()
            assertEquals(1, failures.size)
            assertFalse(failures[0].isFinalDrop)
            assertEquals(listOf("A.JPG|1"), failures[0].failedKeys)

            // 2. Retry succeeds
            shouldFail = false
            assertTrue(scheduler.retryFailed())
            scheduler.flushAndAwait()
            assertEquals(1, successes.size)
            assertEquals(setOf("A.JPG|1"), successes[0])
            assertFalse(scheduler.retryFailed())

            // 3. New failure -> retry fails again -> isFinalDrop = true and dropped
            shouldFail = true
            scheduler.enqueue("B.JPG|2", PhotoEvaluation(2, PhotoFlag.REJECTED), 1L)
            scheduler.flushAndAwait()
            assertEquals(2, failures.size)
            assertFalse(failures[1].isFinalDrop)

            assertTrue(scheduler.retryFailed())
            scheduler.flushAndAwait()
            assertEquals(3, failures.size)
            assertTrue(failures[2].isFinalDrop)
            assertEquals(listOf("B.JPG|2"), failures[2].failedKeys)
            assertFalse(scheduler.retryFailed())

            // 4. Source generation change drops retryable failure
            scheduler.enqueue("C.JPG|3", PhotoEvaluation(1, PhotoFlag.NONE), 1L)
            scheduler.flushAndAwait()
            scheduler.setSourceGeneration(2L)
            assertFalse(scheduler.retryFailed())

            // 5. Explicit discard drops retryable failure
            scheduler.enqueue("D.JPG|4", PhotoEvaluation(4, PhotoFlag.NONE), 2L)
            scheduler.flushAndAwait()
            scheduler.discardFailedRetries()
            assertFalse(scheduler.retryFailed())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun discardPendingAndAwaitInFlight_awaitsRunningBatchAndDropsQueued() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        try {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val completedBatches = mutableListOf<List<String>>()
            var succeededCallbacks = 0

            val scheduler = XmpWriteScheduler(
                scope = scope,
                debounceMs = 5_000L,
                writeBatch = { reqs ->
                    started.complete(Unit)
                    release.await()
                    val keys = reqs.map { it.photoKey }
                    completedBatches.add(keys)
                    keys.associateWith { XmpWriteResult(success = true) }
                },
                onBatchSucceeded = { _, _ -> succeededCallbacks++ }
            )

            scheduler.setSourceGeneration(1L)
            scheduler.enqueue("INFLIGHT.JPG|1", PhotoEvaluation(5, PhotoFlag.PICKED), 1L)
            scheduler.flushNow()
            started.await()

            // Enqueue another item while the first batch is in flight
            scheduler.enqueue("QUEUED.JPG|2", PhotoEvaluation(4, PhotoFlag.NONE), 1L)

            val discardJob = launch {
                scheduler.discardPendingAndAwaitInFlight(nextGeneration = 2L)
            }
            // Wait briefly and release in-flight batch
            release.complete(Unit)
            discardJob.join()

            assertEquals(listOf(listOf("INFLIGHT.JPG|1")), completedBatches)
            // Late callback from generation 1 must be ignored after advancing to generation 2
            assertEquals(0, succeededCallbacks)
        } finally {
            scope.cancel()
        }
    }
}
