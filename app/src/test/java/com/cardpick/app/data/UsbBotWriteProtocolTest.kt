package com.cardpick.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbBotWriteProtocolTest {

    @Test
    fun modeSense6And10_cdbAndWriteProtectParsing() {
        val defaultCdb6 = UsbBotProtocol.buildModeSense6Cdb()
        assertArrayEquals(byteArrayOf(0x1A, 0x00, 0x3F, 0x00, 0xC0.toByte(), 0x00), defaultCdb6)

        val defaultCdb10 = UsbBotProtocol.buildModeSense10Cdb()
        assertArrayEquals(
            byteArrayOf(0x5A, 0x00, 0x3F, 0x00, 0x00, 0x00, 0x00, 0x00, 0xC0.toByte(), 0x00),
            defaultCdb10
        )

        val cdb6 = UsbBotProtocol.buildModeSense6Cdb(pageCode = 0x3F, allocLen = 4)
        assertArrayEquals(byteArrayOf(0x1A, 0x00, 0x3F, 0x00, 0x04, 0x00), cdb6)

        val cdb10 = UsbBotProtocol.buildModeSense10Cdb(pageCode = 0x3F, allocLen = 8)
        assertArrayEquals(byteArrayOf(0x5A, 0x00, 0x3F, 0x00, 0x00, 0x00, 0x00, 0x00, 0x08, 0x00), cdb10)

        assertEquals(false, UsbBotProtocol.parseModeSense6WriteProtected(byteArrayOf(0x03, 0x00, 0x00, 0x00)))
        assertEquals(true, UsbBotProtocol.parseModeSense6WriteProtected(byteArrayOf(0x03, 0x00, 0x80.toByte(), 0x00)))
        assertNull(UsbBotProtocol.parseModeSense6WriteProtected(byteArrayOf(0x03, 0x00, 0x80.toByte())))

        assertEquals(
            false,
            UsbBotProtocol.parseModeSense10WriteProtected(byteArrayOf(0x00, 0x06, 0x00, 0x00, 0, 0, 0, 0))
        )
        assertEquals(
            true,
            UsbBotProtocol.parseModeSense10WriteProtected(byteArrayOf(0x00, 0x06, 0x00, 0x80.toByte(), 0, 0, 0, 0))
        )
        assertNull(UsbBotProtocol.parseModeSense10WriteProtected(byteArrayOf(0, 0, 0, 0x80.toByte(), 0, 0, 0)))
    }

    @Test
    fun write10Cdb_encodesFuaLbaAndBlockCount() {
        val cdbFua = UsbBotProtocol.buildWrite10Cdb(lba = 0x0102_0304L, blockCount = 0x0080, fua = true)
        assertArrayEquals(
            byteArrayOf(0x2A, 0x08, 0x01, 0x02, 0x03, 0x04, 0x00, 0x00, 0x80.toByte(), 0x00),
            cdbFua
        )

        val cdbNoFua = UsbBotProtocol.buildWrite10Cdb(lba = 0x8000_0001L, blockCount = 1, fua = false)
        assertArrayEquals(
            byteArrayOf(0x2A, 0x00, 0x80.toByte(), 0x00, 0x00, 0x01, 0x00, 0x00, 0x01, 0x00),
            cdbNoFua
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun write10Cdb_rejectsZeroBlocks() {
        UsbBotProtocol.buildWrite10Cdb(lba = 0L, blockCount = 0)
    }

    @Test
    fun synchronizeCache10Cdb_encodesDefaultsAndRange() {
        val def = UsbBotProtocol.buildSynchronizeCache10Cdb()
        assertArrayEquals(byteArrayOf(0x35, 0, 0, 0, 0, 0, 0, 0, 0, 0), def)

        val custom = UsbBotProtocol.buildSynchronizeCache10Cdb(lba = 2048L, blockCount = 16)
        assertArrayEquals(byteArrayOf(0x35, 0, 0, 0, 0x08, 0x00, 0, 0, 0x10, 0), custom)
    }

    @Test
    fun classifySense_distinguishesWriteProtectIllegalRetryableAndMediumErrors() {
        assertEquals(ScsiSenseAction.WRITE_PROTECTED, UsbBotProtocol.classifySense(ScsiSenseInfo(0x07, 0x27, 0x00)))
        assertEquals(ScsiSenseAction.WRITE_PROTECTED, UsbBotProtocol.classifySense(ScsiSenseInfo(0x00, 0x27, 0x01)))
        assertEquals(ScsiSenseAction.ILLEGAL_REQUEST, UsbBotProtocol.classifySense(ScsiSenseInfo(0x05, 0x24, 0x00)))
        assertEquals(ScsiSenseAction.RETRYABLE, UsbBotProtocol.classifySense(ScsiSenseInfo(0x06, 0x28, 0x00)))
        assertEquals(ScsiSenseAction.RETRYABLE, UsbBotProtocol.classifySense(ScsiSenseInfo(0x02, 0x04, 0x01)))
        assertEquals(ScsiSenseAction.RETRYABLE, UsbBotProtocol.classifySense(null))
        assertEquals(ScsiSenseAction.MEDIUM_OR_HW_ERROR, UsbBotProtocol.classifySense(ScsiSenseInfo(0x03, 0x0C, 0x00)))
        assertEquals(ScsiSenseAction.MEDIUM_OR_HW_ERROR, UsbBotProtocol.classifySense(ScsiSenseInfo(0x04, 0x00, 0x00)))
    }

    @Test
    fun writeBatchVerify_disambiguatesTransientGl3224ZeroReadWithoutRewrite() {
        val payload = ByteArray(1024) { ((it * 31) and 0xFF).toByte() }
        val scratch = ByteArray(1024)
        var writeCount = 0
        var readCount = 0

        val stats = UsbBotBlockDevice.executeWriteBatchWithVerify(
            src = payload,
            srcOffset = 0,
            batchBytes = payload.size,
            verifyScratch = scratch,
            maxAttempts = 3,
            writeBatch = {
                writeCount++
                true
            },
            readBack = { dst ->
                readCount++
                if (readCount == 1) {
                    // Simulate GL3224 transient read-side silent zero-fill
                    dst.fill(0)
                } else {
                    System.arraycopy(payload, 0, dst, 0, payload.size)
                }
                true
            }
        )

        assertTrue(stats.ok)
        assertEquals(1, writeCount)
        assertEquals(2, readCount)
        assertEquals(1, stats.disambigReads)
        assertEquals(0, stats.rewriteRetries)
    }

    @Test
    fun writeBatchVerify_rewritesOnGenuineWriteCorruptionAndHeals() {
        val payload = ByteArray(512) { (it + 1).toByte() }
        val disk = ByteArray(512)
        val scratch = ByteArray(512)
        var writeCount = 0
        var mismatchCallbacks = 0

        val stats = UsbBotBlockDevice.executeWriteBatchWithVerify(
            src = payload,
            srcOffset = 0,
            batchBytes = payload.size,
            verifyScratch = scratch,
            maxAttempts = 3,
            writeBatch = {
                writeCount++
                if (writeCount == 1) {
                    // First write silently corrupted on media
                    disk.fill(0x5A)
                } else {
                    System.arraycopy(payload, 0, disk, 0, payload.size)
                }
                true
            },
            readBack = { dst ->
                System.arraycopy(disk, 0, dst, 0, payload.size)
                true
            },
            onMismatchBeforeRewrite = { mismatchCallbacks++ }
        )

        assertTrue(stats.ok)
        assertEquals(2, writeCount)
        assertEquals(1, stats.rewriteRetries)
        assertEquals(1, mismatchCallbacks)
    }

    @Test
    fun writeBatchVerify_tripsCircuitBreakerAfterMaxAttempts() {
        val payload = ByteArray(512) { 0x7F }
        val scratch = ByteArray(512)
        var writeCount = 0

        val stats = UsbBotBlockDevice.executeWriteBatchWithVerify(
            src = payload,
            srcOffset = 0,
            batchBytes = payload.size,
            verifyScratch = scratch,
            maxAttempts = 3,
            writeBatch = {
                writeCount++
                true
            },
            readBack = { dst ->
                dst.fill(0x00)
                true
            }
        )

        assertFalse(stats.ok)
        assertEquals(3, writeCount)
        assertEquals(3, stats.disambigReads)
        assertEquals(2, stats.rewriteRetries)
    }

    @Test
    fun writeBatchVerify_propagatesWriteProtectedImmediatelyWithoutRetry() {
        val payload = ByteArray(512) { 1 }
        val scratch = ByteArray(512)
        var attempts = 0

        val thrown = runCatching {
            UsbBotBlockDevice.executeWriteBatchWithVerify(
                src = payload,
                srcOffset = 0,
                batchBytes = payload.size,
                verifyScratch = scratch,
                maxAttempts = 3,
                writeBatch = {
                    attempts++
                    throw UsbWriteProtectedException("WP")
                },
                readBack = { true }
            )
        }.exceptionOrNull()

        assertTrue(thrown is UsbWriteProtectedException)
        assertEquals(1, attempts)
    }
}
