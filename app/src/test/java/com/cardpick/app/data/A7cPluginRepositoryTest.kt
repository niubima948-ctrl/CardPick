package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

class A7cPluginRepositoryTest {

    companion object {
        fun buildValidSmodBytes(
            version: Int = 2,
            hookCount: Int = 1,
            codeBytes: ByteArray = byteArrayOf(0x00, 0x20, 0x70, 0x47, 0x01, 0x20, 0x70, 0x47)
        ): ByteArray {
            val totalSize = 68 + hookCount * 40 + codeBytes.size
            val buf = ByteArray(totalSize)
            val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
            buf[0] = 'S'.code.toByte()
            buf[1] = 'M'.code.toByte()
            buf[2] = 'O'.code.toByte()
            buf[3] = 'D'.code.toByte()
            bb.putInt(4, version)
            val codeOffset = 68 + hookCount * 40
            System.arraycopy(codeBytes, 0, buf, codeOffset, codeBytes.size)
            val fnv = A7cPluginProtocol.computeFnv1a32(buf, codeOffset, codeBytes.size).toInt()
            if (version == 2) {
                bb.putInt(44, codeBytes.size)
                bb.putInt(48, fnv)
                bb.putInt(64, hookCount)
            } else {
                bb.putInt(48, codeBytes.size)
                bb.putInt(60, hookCount)
                bb.putInt(64, fnv)
            }
            return buf
        }

        fun buildValidZvcBytes(totalSize: Int = 2180): ByteArray {
            val buf = ByteArray(totalSize)
            val magic = "ZVLOOK01".toByteArray(Charsets.US_ASCII)
            System.arraycopy(magic, 0, buf, 0, magic.size)
            return buf
        }
    }

    @Test
    fun resolveFileVolumeRoot_handlesDcimAndSubfolderAndRoot() {
        val root = File("/storage/1234-5678")
        val dcim = File(root, "DCIM")
        val msdcf = File(dcim, "100MSDCF")

        assertEquals(root, A7cPluginProtocol.resolveFileVolumeRoot(dcim))
        assertEquals(root, A7cPluginProtocol.resolveFileVolumeRoot(msdcf))
        assertEquals(root, A7cPluginProtocol.resolveFileVolumeRoot(root))
    }

    @Test
    fun detectModsAndMissingRequiredDirectories_isCaseInsensitive() {
        assertFalse(A7cPluginProtocol.hasModsDirectory(listOf("DCIM", "PRIVATE", "AVF_INFO")))
        assertTrue(A7cPluginProtocol.hasModsDirectory(listOf("DCIM", "mods")))
        assertTrue(A7cPluginProtocol.hasModsDirectory(listOf("DCIM", "MODS")))

        assertEquals(
            listOf("CROP", "SOUNDS", "ZVC"),
            A7cPluginProtocol.findMissingRequiredDirs(listOf("DCIM", "mods"))
        )
        assertEquals(
            listOf("SOUNDS"),
            A7cPluginProtocol.findMissingRequiredDirs(listOf("mods", "crop", "ZVC"))
        )
        assertTrue(
            A7cPluginProtocol.findMissingRequiredDirs(listOf("mods", "CROP", "SOUNDS", "ZVC")).isEmpty()
        )
    }

    @Test
    fun protectedCoreAndSoftSkinModIdentification() {
        assertTrue(A7cPluginProtocol.isProtectedCoreMod("MenuTouchFull.mod"))
        assertTrue(A7cPluginProtocol.isProtectedCoreMod("menutouchfull.MOD"))
        assertTrue(A7cPluginProtocol.isProtectedCoreMod("LookPicker.mod"))
        assertFalse(A7cPluginProtocol.isProtectedCoreMod("AspectCrop.mod"))
        assertFalse(A7cPluginProtocol.isProtectedCoreMod("SoftSkinMenu.mod"))

        assertTrue(A7cPluginProtocol.isSoftSkinMod("SoftSkinMenu.mod"))
        assertTrue(A7cPluginProtocol.isSoftSkinMod("softskinmenu.mod"))
        assertFalse(A7cPluginProtocol.isSoftSkinMod("ScreenCal.mod"))
    }

    @Test
    fun validateSmodContent_acceptsValidV1AndV2AndRejectsCorrupt() {
        val v2 = buildValidSmodBytes(version = 2, hookCount = 2)
        val resV2 = A7cPluginProtocol.validateSmodContent(v2, "MenuTouchFull.mod")
        assertTrue(resV2.isSuccess)
        assertEquals(2, resV2.getOrThrow().version)
        assertEquals(2, resV2.getOrThrow().hookCount)

        val v1 = buildValidSmodBytes(version = 1, hookCount = 1)
        val resV1 = A7cPluginProtocol.validateSmodContent(v1, "Legacy.mod")
        assertTrue(resV1.isSuccess)
        assertEquals(1, resV1.getOrThrow().version)

        // Too short
        assertTrue(A7cPluginProtocol.validateSmodContent(ByteArray(67)).isFailure)
        // Bad magic
        val badMagic = v2.copyOf().apply { this[0] = 'X'.code.toByte() }
        assertTrue(A7cPluginProtocol.validateSmodContent(badMagic).isFailure)
        // Unsupported version
        val badVer = v2.copyOf()
        ByteBuffer.wrap(badVer).order(ByteOrder.LITTLE_ENDIAN).putInt(4, 3)
        assertTrue(A7cPluginProtocol.validateSmodContent(badVer).isFailure)
        // Unaligned code size
        val badAlign = v2.copyOf()
        ByteBuffer.wrap(badAlign).order(ByteOrder.LITTLE_ENDIAN).putInt(44, 6)
        assertTrue(A7cPluginProtocol.validateSmodContent(badAlign).isFailure)
        // Too many hooks (> 8)
        val badHooks = v2.copyOf()
        ByteBuffer.wrap(badHooks).order(ByteOrder.LITTLE_ENDIAN).putInt(64, 9)
        assertTrue(A7cPluginProtocol.validateSmodContent(badHooks).isFailure)
        // Truncated file
        assertTrue(A7cPluginProtocol.validateSmodContent(v2.copyOf(v2.size - 2)).isFailure)
        // Tampered code byte (FNV-1a mismatch)
        val tampered = v2.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        assertTrue(A7cPluginProtocol.validateSmodContent(tampered).isFailure)
        // Exceeds 600 KiB single mod limit
        assertTrue(A7cPluginProtocol.validateSmodContent(ByteArray(A7cPluginProtocol.MAX_MOD_BYTES + 1)).isFailure)
    }

    @Test
    fun validateModsQuotaAfterChange_enforces16FilesAnd600KiBHardLimits() {
        val existing15 = (1..15).map { "Mod$it.mod" to 10_000L }
        assertTrue(
            A7cPluginProtocol.validateModsQuotaAfterChange(
                existingMods = existing15,
                incomingMods = listOf("Mod16.mod" to 10_000L)
            ).isSuccess
        )
        // 17th file rejected
        assertTrue(
            A7cPluginProtocol.validateModsQuotaAfterChange(
                existingMods = existing15 + ("Mod16.mod" to 10_000L),
                incomingMods = listOf("Mod17.mod" to 1_000L)
            ).isFailure
        )
        // Overwriting existing file keeps count at 16 -> allowed
        assertTrue(
            A7cPluginProtocol.validateModsQuotaAfterChange(
                existingMods = existing15 + ("Mod16.mod" to 10_000L),
                incomingMods = listOf("mod16.mod" to 12_000L)
            ).isSuccess
        )
        // Deleting one obsolete frees a slot -> allowed
        assertTrue(
            A7cPluginProtocol.validateModsQuotaAfterChange(
                existingMods = existing15 + ("OldMod.mod" to 10_000L),
                incomingMods = listOf("NewMod.mod" to 10_000L),
                deleteNames = setOf("OldMod.mod")
            ).isSuccess
        )
        // Exact 600 KiB allowed; 600 KiB + 1 B rejected
        assertTrue(
            A7cPluginProtocol.validateModsQuotaAfterChange(
                existingMods = listOf("A.mod" to 300_000L),
                incomingMods = listOf("B.mod" to (A7cPluginProtocol.MAX_MODS_TOTAL_BYTES - 300_000L))
            ).isSuccess
        )
        assertTrue(
            A7cPluginProtocol.validateModsQuotaAfterChange(
                existingMods = listOf("A.mod" to 300_000L),
                incomingMods = listOf("B.mod" to (A7cPluginProtocol.MAX_MODS_TOTAL_BYTES - 300_000L + 1L))
            ).isFailure
        )
    }

    @Test
    fun validateZvcAndSoundBinContent_enforcesCameraSpecs() {
        assertTrue(A7cPluginProtocol.validateZvcBinContent(buildValidZvcBytes(64)).isSuccess)
        assertTrue(A7cPluginProtocol.validateZvcBinContent(buildValidZvcBytes(A7cPluginProtocol.MAX_ZVC_BYTES)).isSuccess)
        assertTrue(A7cPluginProtocol.validateZvcBinContent(buildValidZvcBytes(63)).isFailure)
        assertTrue(A7cPluginProtocol.validateZvcBinContent(buildValidZvcBytes(A7cPluginProtocol.MAX_ZVC_BYTES + 1)).isFailure)
        assertTrue(A7cPluginProtocol.validateZvcBinContent(ByteArray(256)).isFailure)

        assertTrue(A7cPluginProtocol.validateSoundBinContent(ByteArray(32)).isSuccess)
        assertTrue(A7cPluginProtocol.validateSoundBinContent(ByteArray(A7cPluginProtocol.MAX_SOUND_BYTES)).isSuccess)
        assertTrue(A7cPluginProtocol.validateSoundBinContent(ByteArray(0)).isFailure)
        assertTrue(A7cPluginProtocol.validateSoundBinContent(ByteArray(33)).isFailure)
        assertTrue(A7cPluginProtocol.validateSoundBinContent(ByteArray(A7cPluginProtocol.MAX_SOUND_BYTES + 32)).isFailure)
    }

    @Test
    fun backupStore_atomicSaveAndLoadRoundTrip() {
        val tempRoot = Files.createTempDirectory("a7c_backup_test").toFile()
        try {
            val modA = buildValidSmodBytes(version = 2, hookCount = 1)
            val modB = buildValidSmodBytes(version = 2, hookCount = 0)
            val meta = A7cModsBackupStore.saveBackupAtomicToDir(
                backupRoot = tempRoot,
                volumeLabel = "SONY A7C",
                previousTag = "v0.4.0",
                modEntries = listOf("MenuTouchFull.mod" to modA, "ScreenCal.mod" to modB),
                nowMillis = 1_700_000_000_000L
            )
            assertEquals(2, meta.fileCount)
            assertEquals("v0.4.0", meta.previousTag)

            val loadedMeta = A7cModsBackupStore.loadBackupMetaFromDir(tempRoot, "SONY A7C")
            assertNotNull(loadedMeta)
            assertEquals(listOf("MenuTouchFull.mod", "ScreenCal.mod"), loadedMeta!!.fileNames)
            assertEquals((modA.size + modB.size).toLong(), loadedMeta.totalBytes)

            val loadedFiles = A7cModsBackupStore.loadBackupFilesFromDir(tempRoot, "SONY A7C")
            assertEquals(2, loadedFiles.size)
            assertTrue(loadedFiles[0].second.contentEquals(modA))
            assertTrue(loadedFiles[1].second.contentEquals(modB))

            assertNull(A7cModsBackupStore.loadBackupMetaFromDir(tempRoot, "OTHER_CARD"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun cropExportNameAndStemMatching_pairsOriginalsAndPreservesOrphans() {
        assertEquals("dsc00001_CROP.jpg", buildCropExportDisplayName("dsc00001.jpg"))
        assertEquals("DSC00099_CROP.JPG", buildCropExportDisplayName("DSC00099.JPG"))
        assertEquals("RAWNAME_CROP.JPG", buildCropExportDisplayName("RAWNAME"))

        val (matched, orphans) = matchCropFileNamesByStem(
            photoNames = listOf("DSC00001.JPG", "DSC00002.JPG"),
            cropNames = listOf("dsc00001.jpg", "DSC00099.JPG")
        )
        assertEquals(mapOf("DSC00001.JPG" to "dsc00001.jpg"), matched)
        assertEquals(listOf("DSC00099.JPG"), orphans)
    }

    @Test
    fun safeModeFlagToggle_zeroByteFileCreateAndDelete() {
        val tempRoot = Files.createTempDirectory("a7c_card_test").toFile()
        try {
            File(tempRoot, "mods").mkdirs()
            val initialFiles = tempRoot.listFiles().orEmpty().filter { it.isFile }.map { it.name }
            assertFalse(A7cPluginProtocol.hasSafeModeFlag(initialFiles))

            val flagFile = File(tempRoot, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
            FileOutputStream(flagFile, false).use { out ->
                out.flush()
                out.fd.sync()
            }
            assertTrue(flagFile.exists())
            assertEquals(0L, flagFile.length())
            val afterEnable = tempRoot.listFiles().orEmpty().filter { it.isFile }.map { it.name }
            assertTrue(A7cPluginProtocol.hasSafeModeFlag(afterEnable))

            assertTrue(flagFile.delete())
            val afterDisable = tempRoot.listFiles().orEmpty().filter { it.isFile }.map { it.name }
            assertFalse(A7cPluginProtocol.hasSafeModeFlag(afterDisable))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun validateModAndBinImportFileNames() {
        assertTrue(A7cPluginProtocol.validateModFileName("a7c_open_plugin.mod").isSuccess)
        assertTrue(A7cPluginProtocol.validateModFileName("LUT_V2.MOD").isSuccess)
        assertTrue(A7cPluginProtocol.validateModFileName("not_a_mod.bin").isFailure)
        assertTrue(A7cPluginProtocol.validateModFileName(".mod").isFailure)
        assertTrue(A7cPluginProtocol.validateModFileName("bad/name.mod").isFailure)
        assertTrue(A7cPluginProtocol.validateModFileName("bad:name.mod").isFailure)

        assertTrue(A7cPluginProtocol.validateBinImportFileName("kodak_gold.bin").isSuccess)
        assertTrue(A7cPluginProtocol.validateBinImportFileName("SHUTTER_01.BIN").isSuccess)
        assertTrue(A7cPluginProtocol.validateBinImportFileName("lut.cube").isFailure)
        assertTrue(A7cPluginProtocol.validateBinImportFileName(".bin").isFailure)
        assertTrue(A7cPluginProtocol.validateBinImportFileName("bad*char.bin").isFailure)
    }

    @Test
    fun normalizeBinRename_preservesSuffixAndRejectsConflictsAndIllegalChars() {
        val existing = listOf("ClassicChrome.bin", "Portra400.bin")

        val r1 = A7cPluginProtocol.normalizeBinRename("KodakGold", existing, currentName = "Portra400.bin")
        assertEquals("KodakGold.bin", r1.getOrNull())

        val r2 = A7cPluginProtocol.normalizeBinRename("FujiVelvia.BIN", existing, currentName = "Portra400.bin")
        assertEquals("FujiVelvia.bin", r2.getOrNull())

        val r3 = A7cPluginProtocol.normalizeBinRename("portra400", existing, currentName = "Portra400.bin")
        assertEquals("portra400.bin", r3.getOrNull())

        val r4 = A7cPluginProtocol.normalizeBinRename("classicchrome", existing, currentName = "Portra400.bin")
        assertTrue(r4.isFailure)

        assertTrue(A7cPluginProtocol.normalizeBinRename("   ", existing).isFailure)
        assertTrue(A7cPluginProtocol.normalizeBinRename(".bin", existing).isFailure)
        assertTrue(A7cPluginProtocol.normalizeBinRename("my/look", existing).isFailure)
        assertTrue(A7cPluginProtocol.normalizeBinRename("look?1", existing).isFailure)
    }

    @Test
    fun zvLook01MagicHeaderDetection() {
        val validExact = "ZVLOOK01".toByteArray(Charsets.US_ASCII)
        val validWithPayload = "ZVLOOK01\u0000\u0001\u0002\u0003".toByteArray(Charsets.US_ASCII)
        val wrongMagic = "ZVLOOK02\u0000\u0001".toByteArray(Charsets.US_ASCII)
        val shortHeader = "ZVLOOK".toByteArray(Charsets.US_ASCII)

        assertTrue(A7cPluginProtocol.hasZvLook01Magic(validExact))
        assertTrue(A7cPluginProtocol.hasZvLook01Magic(validWithPayload))
        assertFalse(A7cPluginProtocol.hasZvLook01Magic(wrongMagic))
        assertFalse(A7cPluginProtocol.hasZvLook01Magic(shortHeader))
        assertFalse(A7cPluginProtocol.hasZvLook01Magic(ByteArray(0)))
    }

    @Test
    fun safTreeRootDetection_identifiesSubdirectoryFallback() {
        assertTrue(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1A2B-3C4D:", "SD 卡"))
        assertTrue(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("primary:", "内部存储"))

        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1A2B-3C4D:DCIM", "DCIM"))
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1A2B-3C4D:DCIM/100MSDCF", "100MSDCF"))
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1A2B-3C4D:PRIVATE/M4ROOT", "M4ROOT"))

        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot(null, "DCIM"))
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot(null, "100MSDCF"))
        assertTrue(A7cPluginProtocol.isSafTreeLikelyVolumeRoot(null, "SONY_A7C"))
    }
}
