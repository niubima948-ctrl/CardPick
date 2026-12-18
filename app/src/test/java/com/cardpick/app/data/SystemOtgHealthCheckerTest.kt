package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemOtgHealthCheckerTest {

    private fun baseHealthyMetrics(
        mode: OtgHealthMode = OtgHealthMode.QUICK,
        isUsb3: Boolean = true,
        avgMBps: Double = 25.0
    ): OtgHealthMetrics = OtgHealthMetrics(
        usbPresent = true,
        usbVidPid = "0x05E3:0x0747",
        isUsb3 = isUsb3,
        hasAllFilesAccess = true,
        mountLatencyMs = 950L,
        volumeState = "mounted",
        dcimListable = true,
        canWrite = true,
        bytesRead = 120L * 1024L * 1024L,
        avgMBps = avgMBps,
        stallCount = 0,
        ioErrorsAfterRetry = 0,
        zeroRunHits = 0,
        vanishedDuringRead = false,
        mode = mode
    )

    @Test
    fun `no device takes highest priority`() {
        val v = classifyOtgHealth(
            baseHealthyMetrics().copy(usbPresent = false, hasAllFilesAccess = false)
        )
        assertEquals(OtgHealthLevel.NO_DEVICE, v.level)
    }

    @Test
    fun `no permission takes priority over mount timeout and sample count`() {
        val v = classifyOtgHealth(
            baseHealthyMetrics().copy(
                hasAllFilesAccess = false,
                mountLatencyMs = null,
                bytesRead = 0L
            )
        )
        assertEquals(OtgHealthLevel.NO_PERMISSION, v.level)
    }

    @Test
    fun `quick mode passing all checks yields QUICK_PASS and never GOOD`() {
        val v = classifyOtgHealth(baseHealthyMetrics(mode = OtgHealthMode.QUICK))
        assertEquals(OtgHealthLevel.QUICK_PASS, v.level)
    }

    @Test
    fun `deep mode passing all checks yields GOOD`() {
        val v = classifyOtgHealth(
            baseHealthyMetrics(mode = OtgHealthMode.DEEP).copy(bytesRead = 700L * 1024L * 1024L)
        )
        assertEquals(OtgHealthLevel.GOOD, v.level)
    }

    @Test
    fun `severe conditions classify as SEVERE`() {
        assertEquals(
            OtgHealthLevel.SEVERE,
            classifyOtgHealth(baseHealthyMetrics().copy(mountLatencyMs = null)).level
        )
        assertEquals(
            OtgHealthLevel.SEVERE,
            classifyOtgHealth(baseHealthyMetrics().copy(mountLatencyMs = 4501L)).level
        )
        assertEquals(
            OtgHealthLevel.QUICK_PASS,
            classifyOtgHealth(baseHealthyMetrics().copy(mountLatencyMs = 4500L)).level
        )
        assertEquals(
            OtgHealthLevel.SEVERE,
            classifyOtgHealth(baseHealthyMetrics().copy(volumeState = "unmountable")).level
        )
        assertEquals(
            OtgHealthLevel.SEVERE,
            classifyOtgHealth(baseHealthyMetrics().copy(volumeState = "nofs")).level
        )
        assertEquals(
            OtgHealthLevel.SEVERE,
            classifyOtgHealth(baseHealthyMetrics().copy(dcimListable = false)).level
        )
        assertEquals(
            OtgHealthLevel.SEVERE,
            classifyOtgHealth(baseHealthyMetrics().copy(vanishedDuringRead = true)).level
        )
        assertEquals(
            OtgHealthLevel.SEVERE,
            classifyOtgHealth(baseHealthyMetrics().copy(ioErrorsAfterRetry = 1)).level
        )
        assertEquals(
            OtgHealthLevel.SEVERE,
            classifyOtgHealth(baseHealthyMetrics().copy(zeroRunHits = 1)).level
        )
    }

    @Test
    fun `no sample triggers only when mount and directory check passed without severe errors`() {
        val v = classifyOtgHealth(baseHealthyMetrics().copy(bytesRead = 0L, avgMBps = 0.0))
        assertEquals(OtgHealthLevel.NO_SAMPLE, v.level)

        // If mount failed AND bytesRead == 0, SEVERE takes priority over NO_SAMPLE
        val severe = classifyOtgHealth(
            baseHealthyMetrics().copy(mountLatencyMs = null, bytesRead = 0L, avgMBps = 0.0)
        )
        assertEquals(OtgHealthLevel.SEVERE, severe.level)
    }

    @Test
    fun `mild thresholds distinguish USB 3 and USB 2 throughput and stall count`() {
        // USB 3.0 floor is 5.0 MB/s
        assertEquals(
            OtgHealthLevel.MILD,
            classifyOtgHealth(baseHealthyMetrics(isUsb3 = true, avgMBps = 4.9)).level
        )
        assertEquals(
            OtgHealthLevel.QUICK_PASS,
            classifyOtgHealth(baseHealthyMetrics(isUsb3 = true, avgMBps = 5.0)).level
        )

        // USB 2.0 floor is 3.0 MB/s
        assertEquals(
            OtgHealthLevel.MILD,
            classifyOtgHealth(baseHealthyMetrics(isUsb3 = false, avgMBps = 2.9)).level
        )
        assertEquals(
            OtgHealthLevel.QUICK_PASS,
            classifyOtgHealth(baseHealthyMetrics(isUsb3 = false, avgMBps = 3.0)).level
        )

        // Stall count >= 2 triggers MILD, 1 stall still passes
        assertEquals(
            OtgHealthLevel.QUICK_PASS,
            classifyOtgHealth(baseHealthyMetrics().copy(stallCount = 1)).level
        )
        val mildStall = classifyOtgHealth(baseHealthyMetrics().copy(stallCount = 2))
        assertEquals(OtgHealthLevel.MILD, mildStall.level)
        assertTrue(mildStall.reasons.isNotEmpty())
    }
}
