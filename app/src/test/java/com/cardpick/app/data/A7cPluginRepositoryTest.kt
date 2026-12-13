package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files

class A7cPluginRepositoryTest {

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
    fun safeModeFlagToggle_zeroByteFileCreateAndDelete() {
        val tempRoot = Files.createTempDirectory("a7c_card_test").toFile()
        try {
            File(tempRoot, "mods").mkdirs()
            val initialFiles = tempRoot.listFiles().orEmpty().filter { it.isFile }.map { it.name }
            assertFalse(A7cPluginProtocol.hasSafeModeFlag(initialFiles))

            // Enable safe mode: write 0-byte A7C_OFF and sync
            val flagFile = File(tempRoot, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
            FileOutputStream(flagFile, false).use { out ->
                out.flush()
                out.fd.sync()
            }
            assertTrue(flagFile.exists())
            assertEquals(0L, flagFile.length())
            val afterEnable = tempRoot.listFiles().orEmpty().filter { it.isFile }.map { it.name }
            assertTrue(A7cPluginProtocol.hasSafeModeFlag(afterEnable))

            // Disable safe mode: delete A7C_OFF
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

        // Auto-append .bin when omitted
        val r1 = A7cPluginProtocol.normalizeBinRename("KodakGold", existing, currentName = "Portra400.bin")
        assertEquals("KodakGold.bin", r1.getOrNull())

        // Normalize .BIN suffix cleanly
        val r2 = A7cPluginProtocol.normalizeBinRename("FujiVelvia.BIN", existing, currentName = "Portra400.bin")
        assertEquals("FujiVelvia.bin", r2.getOrNull())

        // Allow changing case of current file name
        val r3 = A7cPluginProtocol.normalizeBinRename("portra400", existing, currentName = "Portra400.bin")
        assertEquals("portra400.bin", r3.getOrNull())

        // Reject case-insensitive collision with another file
        val r4 = A7cPluginProtocol.normalizeBinRename("classicchrome", existing, currentName = "Portra400.bin")
        assertTrue(r4.isFailure)

        // Reject empty stem or illegal characters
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
        // True volume roots
        assertTrue(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1A2B-3C4D:", "SD 卡"))
        assertTrue(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("primary:", "内部存储"))

        // Subdirectories under volume root (must prompt user to re-grant SD card root)
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1A2B-3C4D:DCIM", "DCIM"))
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1A2B-3C4D:DCIM/100MSDCF", "100MSDCF"))
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1A2B-3C4D:PRIVATE/M4ROOT", "M4ROOT"))

        // Fallback when documentId is null/opaque
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot(null, "DCIM"))
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot(null, "100MSDCF"))
        assertTrue(A7cPluginProtocol.isSafTreeLikelyVolumeRoot(null, "SONY_A7C"))
    }
}
