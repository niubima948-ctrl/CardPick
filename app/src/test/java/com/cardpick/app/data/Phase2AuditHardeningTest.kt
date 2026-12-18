package com.cardpick.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Phase2AuditHardeningTest {

    @Test
    fun p2_1_isCswTransferComplete_rejectsNonZeroResidueOnFixedLengthCommands() {
        val okZeroResidue = CswResult(signatureOk = true, tag = 1, dataResidue = 0, status = 0)
        val okWithResidue = CswResult(signatureOk = true, tag = 1, dataResidue = 512, status = 0)
        val failed = CswResult(signatureOk = true, tag = 1, dataResidue = 0, status = 1)

        assertTrue(isCswTransferComplete(okZeroResidue, 4096, 4096, 0, allowShortRead = false))
        assertFalse(isCswTransferComplete(okWithResidue, 4096, 4096, 0, allowShortRead = false))
        assertFalse(isCswTransferComplete(okWithResidue, 4096, 3584, 0, allowShortRead = false))
        assertFalse(isCswTransferComplete(failed, 4096, 4096, 0, allowShortRead = false))
        // Variable-length commands (INQUIRY / MODE SENSE / REQUEST SENSE) remain allowed with residue
        assertTrue(isCswTransferComplete(okWithResidue, 192, 36, 0, allowShortRead = true))
        // Zero-length commands (TEST UNIT READY / SYNCHRONIZE CACHE)
        assertTrue(isCswTransferComplete(okZeroResidue, 0, 0, 0, allowShortRead = false))
    }

    @Test
    fun p2_3_atomicXmpWriteAndVolumeScopedPendingSyncKeys() {
        val dir = Files.createTempDirectory("cardpick_p2_xmp").toFile()
        try {
            val target = File(dir, "DSC00001.xmp")
            val payload1 = "<x:xmpmeta>v1</x:xmpmeta>".toByteArray(Charsets.UTF_8)
            val payload2 = "<x:xmpmeta>v2-updated</x:xmpmeta>".toByteArray(Charsets.UTF_8)
            writeXmpFileAtomically(target, payload1)
            assertArrayEquals(payload1, target.readBytes())
            writeXmpFileAtomically(target, payload2)
            assertArrayEquals(payload2, target.readBytes())
            assertEquals(listOf("DSC00001.xmp"), dir.listFiles()?.map { it.name })
        } finally {
            dir.deleteRecursively()
        }

        val k1 = formatScopedPendingSyncKey("DSC00001.JPG|12345", "1A2B-3C4D")
        val k2 = formatScopedPendingSyncKey("DSC00001.JPG|12345", "9999-8888")
        val legacy = "DSC00002.JPG|67890"
        val persisted = setOf(k1, k2, legacy)
        val scanned = setOf("DSC00001.JPG|12345", "DSC00002.JPG|67890")

        // Card 1A2B-3C4D sees its own scoped key + legacy key
        assertEquals(
            setOf("DSC00001.JPG|12345", "DSC00002.JPG|67890"),
            restoreUnsyncedKeys(persisted, scanned, volumeId = "1A2B-3C4D")
        )
        // Different card 7777-6666 must NOT match k1 or k2, only legacy unscoped
        assertEquals(
            setOf("DSC00002.JPG|67890"),
            restoreUnsyncedKeys(persisted, scanned, volumeId = "7777-6666")
        )
    }

    @Test
    fun p2_4_backupStoreIsolatesSameDefaultLabelCardsByVolumeId() {
        val root = Files.createTempDirectory("cardpick_p2_bak").toFile()
        try {
            val modA = A7cPluginRepositoryTest.buildValidSmodBytes(
                version = 2,
                codeBytes = byteArrayOf(0x01, 0x20, 0x70, 0x47, 0x02, 0x20, 0x70, 0x47)
            )
            val modB = A7cPluginRepositoryTest.buildValidSmodBytes(
                version = 2,
                codeBytes = byteArrayOf(0x05, 0x20, 0x70, 0x47, 0x06, 0x20, 0x70, 0x47)
            )
            A7cModsBackupStore.saveBackupAtomicToDir(
                backupRoot = root,
                volumeLabel = "SD 卡",
                previousTag = "v1",
                modEntries = listOf("LookPicker.mod" to modA),
                nowMillis = 1000L,
                volumeId = "AAAA-1111"
            )
            A7cModsBackupStore.saveBackupAtomicToDir(
                backupRoot = root,
                volumeLabel = "SD 卡",
                previousTag = "v2",
                modEntries = listOf("LookPicker.mod" to modB),
                nowMillis = 2000L,
                volumeId = "BBBB-2222"
            )

            val metaA = A7cModsBackupStore.loadBackupMetaFromDir(root, "SD 卡", volumeId = "AAAA-1111")
            val metaB = A7cModsBackupStore.loadBackupMetaFromDir(root, "SD 卡", volumeId = "BBBB-2222")
            assertNotNull(metaA)
            assertNotNull(metaB)
            assertEquals("v1", metaA?.previousTag)
            assertEquals("v2", metaB?.previousTag)

            val filesA = A7cModsBackupStore.loadBackupFilesFromDir(root, "SD 卡", volumeId = "AAAA-1111")
            val filesB = A7cModsBackupStore.loadBackupFilesFromDir(root, "SD 卡", volumeId = "BBBB-2222")
            assertArrayEquals(modA, filesA.single().second)
            assertArrayEquals(modB, filesB.single().second)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun p2_6_fat32LfnValidationAndExFatEntrySetChecksum() {
        // Valid 2-part LFN preserves trailing/leading space (no .trim())
        val valid = listOf(
            Fat32FileSystem.LfnPart(seq = 2, checksum = 0x5A, text = " test.jpg", isLast = true),
            Fat32FileSystem.LfnPart(seq = 1, checksum = 0x5A, text = "DSC0001", isLast = false)
        )
        assertEquals("DSC0001 test.jpg", assembleValidatedFat32Lfn(valid, 0x5A))

        // Gap in sequence (1, 3) -> rejected
        val gapped = listOf(
            Fat32FileSystem.LfnPart(seq = 3, checksum = 0x5A, text = "b", isLast = true),
            Fat32FileSystem.LfnPart(seq = 1, checksum = 0x5A, text = "a", isLast = false)
        )
        assertNull(assembleValidatedFat32Lfn(gapped, 0x5A))

        // Missing last-entry flag -> rejected
        val noLast = listOf(
            Fat32FileSystem.LfnPart(seq = 1, checksum = 0x5A, text = "a", isLast = false)
        )
        assertNull(assembleValidatedFat32Lfn(noLast, 0x5A))

        // exFAT SetChecksum stability & sensitivity to bit flip
        val set = ByteArray(96)
        set[0] = 0x85.toByte()
        set[1] = 2
        set[32] = 0xC0.toByte()
        set[64] = 0xC1.toByte()
        set[66] = 'A'.code.toByte()
        val sum1 = computeExFatEntrySetChecksum(set, 0, 3)
        // Changing bytes 2..3 (SetChecksum field itself) must NOT alter computed checksum
        set[2] = (sum1 and 0xFF).toByte()
        set[3] = ((sum1 ushr 8) and 0xFF).toByte()
        assertEquals(sum1, computeExFatEntrySetChecksum(set, 0, 3))
        // Flipping a payload byte MUST alter computed checksum
        set[66] = 'B'.code.toByte()
        assertTrue(sum1 != computeExFatEntrySetChecksum(set, 0, 3))
    }
}
