package com.cardpick.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class Phase1AuditHardeningTest {

    @Test
    fun p0_atomicWriteFileStrict_writesValidModAndCleansArtifacts() {
        val dir = Files.createTempDirectory("cardpick_p0_ok").toFile()
        try {
            val v1 = A7cPluginRepositoryTest.buildValidSmodBytes(
                version = 2,
                codeBytes = byteArrayOf(0x01, 0x20, 0x70, 0x47, 0x02, 0x20, 0x70, 0x47)
            )
            val v2 = A7cPluginRepositoryTest.buildValidSmodBytes(
                version = 2,
                codeBytes = byteArrayOf(0x09, 0x20, 0x70, 0x47, 0x0A, 0x20, 0x70, 0x47)
            )
            atomicWriteFileStrict(dir, "LookPicker.mod", v1)
            assertArrayEquals(v1, File(dir, "LookPicker.mod").readBytes())
            assertEquals(listOf("LookPicker.mod"), dir.listFiles()?.map { it.name })

            atomicWriteFileStrict(dir, "LookPicker.mod", v2)
            assertArrayEquals(v2, File(dir, "LookPicker.mod").readBytes())
            assertEquals(listOf("LookPicker.mod"), dir.listFiles()?.map { it.name })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun p0_atomicWriteFileStrict_preservesOriginalModOnMidWriteFailure() {
        val dir = Files.createTempDirectory("cardpick_p0_fail").toFile()
        try {
            val original = A7cPluginRepositoryTest.buildValidSmodBytes(
                version = 2,
                codeBytes = byteArrayOf(0x11, 0x20, 0x70, 0x47, 0x12, 0x20, 0x70, 0x47)
            )
            val updated = A7cPluginRepositoryTest.buildValidSmodBytes(
                version = 2,
                codeBytes = byteArrayOf(0x22, 0x20, 0x70, 0x47, 0x23, 0x20, 0x70, 0x47)
            )
            atomicWriteFileStrict(dir, "MenuTouchFull.mod", original)

            // Simulate power loss / mid-write I/O error
            try {
                atomicWriteFileStrict(dir, "MenuTouchFull.mod", updated) { tmpFile, bytes ->
                    tmpFile.writeBytes(bytes.copyOf(16)) // truncated write before crash
                    throw IOException("Simulated ENOSPC / disconnect")
                }
                fail("Expected IOException")
            } catch (_: IOException) {
            }

            // Original .mod must be 100% intact and no temp/bak left behind
            assertArrayEquals(original, File(dir, "MenuTouchFull.mod").readBytes())
            assertEquals(listOf("MenuTouchFull.mod"), dir.listFiles()?.map { it.name })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun p0_atomicWriteFileStrict_rejectsCorruptedReadbackWithoutTouchingOriginal() {
        val dir = Files.createTempDirectory("cardpick_p0_corrupt").toFile()
        try {
            val original = A7cPluginRepositoryTest.buildValidSmodBytes(
                version = 2,
                codeBytes = byteArrayOf(0x31, 0x20, 0x70, 0x47, 0x32, 0x20, 0x70, 0x47)
            )
            val updated = A7cPluginRepositoryTest.buildValidSmodBytes(
                version = 2,
                codeBytes = byteArrayOf(0x41, 0x20, 0x70, 0x47, 0x42, 0x20, 0x70, 0x47)
            )
            atomicWriteFileStrict(dir, "AspectCrop.mod", original)

            try {
                atomicWriteFileStrict(dir, "AspectCrop.mod", updated) { tmpFile, bytes ->
                    val corrupted = bytes.copyOf()
                    corrupted[corrupted.lastIndex] = (corrupted[corrupted.lastIndex].toInt() xor 0xFF).toByte()
                    tmpFile.writeBytes(corrupted)
                }
                fail("Expected IOException on byte mismatch")
            } catch (_: IOException) {
            }

            assertArrayEquals(original, File(dir, "AspectCrop.mod").readBytes())
            assertEquals(listOf("AspectCrop.mod"), dir.listFiles()?.map { it.name })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun p1_isFileWriteProtectedForDeletion_detectsReadOnlyFileInWritableDir() {
        val dir = Files.createTempDirectory("cardpick_p1_rdo").toFile()
        try {
            val normal = File(dir, "DSC00001.JPG").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val locked = File(dir, "DSC00002.JPG").apply {
                writeBytes(byteArrayOf(4, 5, 6))
                setWritable(false)
            }
            val missing = File(dir, "DSC00003.JPG")

            assertFalse(isFileWriteProtectedForDeletion(normal))
            assertTrue(isFileWriteProtectedForDeletion(locked))
            assertFalse(isFileWriteProtectedForDeletion(missing))
            // Restore writable so cleanup succeeds on Windows
            locked.setWritable(true)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun p1_selectMatchingUsbTarget_preventsCrossReaderTakeover() {
        val readerA = UsbDeviceIdentity(0x05E3, 0x0747, "/dev/bus/usb/002/002", "SN-AAA")
        val readerB = UsbDeviceIdentity(0x05E3, 0x0747, "/dev/bus/usb/002/003", "SN-BBB")

        // 1. Exact deviceName match when two identical VID:PID readers are plugged in
        val matchedByName = selectMatchingUsbTarget(
            target = readerA,
            candidates = listOf(readerA to "A", readerB to "B")
        )
        assertEquals("A", matchedByName)

        // 2. Hard bus-reset increments deviceName, but unique serialNumber distinguishes it
        val readerAReEnum = readerA.copy(deviceName = "/dev/bus/usb/002/005")
        val matchedBySerial = selectMatchingUsbTarget(
            target = readerA,
            candidates = listOf(readerB to "B", readerAReEnum to "A-re")
        )
        assertEquals("A-re", matchedBySerial)

        // 3. Ambiguous: two identical VID:PID readers with no serial and changed deviceName -> MUST return null
        val noSerialA = UsbDeviceIdentity(0x05E3, 0x0747, "/dev/bus/usb/002/002", null)
        val noSerialNew1 = UsbDeviceIdentity(0x05E3, 0x0747, "/dev/bus/usb/002/004", null)
        val noSerialNew2 = UsbDeviceIdentity(0x05E3, 0x0747, "/dev/bus/usb/002/005", null)
        val ambiguous = selectMatchingUsbTarget(
            target = noSerialA,
            candidates = listOf(noSerialNew1 to "X", noSerialNew2 to "Y")
        )
        assertNull(ambiguous)

        // 4. Single reader with matching VID:PID and no serial after hard bus reset -> allowed unambiguously
        val singleReEnum = selectMatchingUsbTarget(
            target = noSerialA,
            candidates = listOf(noSerialNew1 to "X")
        )
        assertEquals("X", singleReEnum)

        // 5. Single reader online with matching VID:PID but DIFFERENT non-empty serialNumber -> MUST return null
        val swappedDifferentSerial = selectMatchingUsbTarget(
            target = readerA,
            candidates = listOf(readerB to "B")
        )
        assertNull(swappedDifferentSerial)
    }
}
