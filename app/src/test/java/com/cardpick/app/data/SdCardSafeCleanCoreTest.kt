package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SdCardSafeCleanCoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeFatFsVolumeOps(
        private val freeSpace: Long = 1024L * 1024L
    ) : FatFsVolumeOps {
        val dirs = linkedSetOf("/")
        val files = linkedMapOf<String, ByteArray>()
        val readOnly = linkedSetOf<String>()
        var syncCalls = 0
        val clearedReadOnly = mutableListOf<String>()

        override fun normalizePath(raw: String): String {
            val cleaned = raw.replace('\\', '/').trim()
            val parts = cleaned.split('/').filter { it.isNotEmpty() && it != "." }
            return if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
        }

        fun putDir(path: String) {
            val norm = normalizePath(path)
            val segs = norm.removePrefix("/").split('/')
            var cur = ""
            for (s in segs) {
                cur = "$cur/$s"
                dirs.add(cur)
            }
        }

        fun putFile(path: String, size: Int, isReadOnly: Boolean = false) {
            val norm = normalizePath(path)
            val parent = norm.substringBeforeLast('/', "/")
            if (parent.isNotEmpty() && parent != "/") putDir(parent)
            files[norm] = ByteArray(size) { 0x42 }
            if (isReadOnly) readOnly.add(norm)
        }

        override fun stat(path: String): FatFsStat? {
            val norm = normalizePath(path)
            return when {
                norm in dirs -> FatFsStat(0L, true, 0L, norm in readOnly)
                norm in files -> FatFsStat(files.getValue(norm).size.toLong(), false, 0L, norm in readOnly)
                else -> null
            }
        }

        override fun exists(path: String): Boolean = stat(path) != null

        override fun listDir(path: String): List<FatFsDirEntry> {
            val norm = normalizePath(path)
            val prefix = if (norm == "/") "/" else "$norm/"
            val result = mutableListOf<FatFsDirEntry>()
            for (d in dirs) {
                if (d != "/" && d.startsWith(prefix) && !d.removePrefix(prefix).contains('/')) {
                    result.add(FatFsDirEntry(d.removePrefix(prefix), true, 0L, d in readOnly))
                }
            }
            for ((f, bytes) in files) {
                if (f.startsWith(prefix) && !f.removePrefix(prefix).contains('/')) {
                    result.add(FatFsDirEntry(f.removePrefix(prefix), false, bytes.size.toLong(), f in readOnly))
                }
            }
            return result
        }

        override fun mkdir(path: String) = putDir(path)
        override fun ensureDir(path: String) = putDir(path)
        override fun readBytes(path: String, maxBytes: Int): ByteArray = files[normalizePath(path)] ?: ByteArray(0)
        override fun writeFileRaw(path: String, bytes: ByteArray) {
            val norm = normalizePath(path)
            val parent = norm.substringBeforeLast('/', "/")
            if (parent.isNotEmpty() && parent != "/") putDir(parent)
            files[norm] = bytes
        }

        override fun unlink(path: String) {
            val norm = normalizePath(path)
            if (norm in readOnly) throw FatFsException(FatFsNativeBridge.FR_DENIED, "AM_RDO: $norm")
            if (norm in files) {
                files.remove(norm)
                return
            }
            if (norm in dirs) {
                val children = listDir(norm)
                if (children.isNotEmpty()) throw FatFsException(FatFsNativeBridge.FR_DENIED, "Not empty: $norm")
                dirs.remove(norm)
                return
            }
            throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "Missing: $norm")
        }

        override fun unlinkIfExists(path: String): Boolean {
            return if (exists(path)) {
                unlink(path)
                true
            } else false
        }

        override fun rename(oldPath: String, newPath: String) = error("unused")
        override fun clearReadOnly(path: String) {
            val norm = normalizePath(path)
            clearedReadOnly.add(norm)
            readOnly.remove(norm)
        }

        override fun setReadOnly(path: String, readOnly: Boolean) {
            val norm = normalizePath(path)
            if (readOnly) this.readOnly.add(norm) else this.readOnly.remove(norm)
        }

        override fun freeBytes(): Long = freeSpace
        override fun sync() {
            syncCalls++
        }

        override fun copyFileStreaming(
            srcPath: String,
            dstTmpPath: String,
            dstFinalPath: String,
            verifyJpeg: Boolean,
            callback: FatFsStreamCopyCallback?
        ): FatFsStreamCopyResult = error("unused")
    }

    @Test
    fun classifyRootEntry_respectsCaseInsensitivityAndPluginMode() {
        // Plugin whitelist on PLUGIN_CARD
        assertEquals(SdRootEntryPolicy.PLUGIN_PROTECTED, SdCardSafeCleanCore.classifyRootEntry("MODS", true, true))
        assertEquals(SdRootEntryPolicy.PLUGIN_PROTECTED, SdCardSafeCleanCore.classifyRootEntry("zvc", true, true))
        assertEquals(SdRootEntryPolicy.PLUGIN_PROTECTED, SdCardSafeCleanCore.classifyRootEntry("Sounds", true, true))
        assertEquals(SdRootEntryPolicy.PLUGIN_PROTECTED, SdCardSafeCleanCore.classifyRootEntry("a7c_off", false, true))
        assertEquals(SdRootEntryPolicy.PLUGIN_PROTECTED, SdCardSafeCleanCore.classifyRootEntry("a7c_off.txt", false, true))

        // CROP duality
        assertEquals(SdRootEntryPolicy.CROP_CLEAR_CONTENTS_ONLY, SdCardSafeCleanCore.classifyRootEntry("crop", true, true))
        assertEquals(SdRootEntryPolicy.NORMAL_DELETABLE, SdCardSafeCleanCore.classifyRootEntry("CROP", true, false))

        // System skipped on both card types
        for (sys in listOf(
            "system volume information",
            "lost.dir",
            "android",
            ".android_secure",
            ".Trash-1000",
            ".Trashes",
            ".Spotlight-V100",
            ".fseventsd",
            ".TemporaryItems",
            "\$recycle.bin"
        )) {
            assertEquals(SdRootEntryPolicy.SYSTEM_SKIPPED, SdCardSafeCleanCore.classifyRootEntry(sys, true, true))
            assertEquals(SdRootEntryPolicy.SYSTEM_SKIPPED, SdCardSafeCleanCore.classifyRootEntry(sys, true, false))
        }

        // CardPick_Picked
        assertEquals(SdRootEntryPolicy.PICKED_DIR, SdCardSafeCleanCore.classifyRootEntry("cardpick_picked", true, true))
        assertEquals(SdRootEntryPolicy.PICKED_DIR, SdCardSafeCleanCore.classifyRootEntry("CARDPICK_PICKED", true, false))

        // Normal deletable
        assertEquals(SdRootEntryPolicy.NORMAL_DELETABLE, SdCardSafeCleanCore.classifyRootEntry("DCIM", true, true))
        assertEquals(SdRootEntryPolicy.NORMAL_DELETABLE, SdCardSafeCleanCore.classifyRootEntry("PRIVATE", true, true))
        assertEquals(SdRootEntryPolicy.NORMAL_DELETABLE, SdCardSafeCleanCore.classifyRootEntry("AVF_INFO", true, true))
        assertEquals(SdRootEntryPolicy.NORMAL_DELETABLE, SdCardSafeCleanCore.classifyRootEntry("A7C_OFF", false, false))
    }

    @Test
    fun fatFsScanAndClean_defaultSkipsLocked_preservesWhitelistAndEmptyCrop() {
        val vol = FakeFatFsVolumeOps(freeSpace = 500_000L)
        vol.putFile("/mods/LookPicker.mod", 1024)
        vol.putFile("/ZVC/LOOK_LOG.TSV", 256, isReadOnly = true)
        vol.putFile("/SOUNDS/shutter.bin", 512)
        vol.putFile("/A7C_OFF", 0)
        vol.putFile("/A7C_OFF.TXT", 12)
        vol.putFile("/System Volume Information/IndexerVolumeGuid", 64)
        vol.putFile("/CROP/DSC00001.JPG", 400)
        vol.putFile("/CardPick_Picked/DSC00001.JPG", 800)
        vol.putFile("/CardPick_Picked/DSC00001.ARW", 1200, isReadOnly = true)
        vol.putFile("/DCIM/100MSDCF/DSC00001.JPG", 1000)
        vol.putFile("/DCIM/100MSDCF/DSC00002.JPG", 2000, isReadOnly = true)
        vol.putFile("/PRIVATE/SONY/SONYCARD.IND", 300)
        vol.putFile("/AVF_INFO/AVIN0001.BNP", 200)
        vol.putFile("/UNKNOWN/junk.tmp", 100)

        val scan = SdCardSafeCleanCore.scanFatFsVolume(
            vol = vol,
            isPluginCard = true,
            totalCapacityBytes = 1_000_000L
        )
        assertEquals(0, vol.syncCalls) // Strictly read-only
        assertEquals(5, scan.pluginBucket.fileCount)
        assertEquals(1, scan.systemBucket.fileCount)
        assertEquals(2, scan.pickedBucket.fileCount)
        assertEquals(2000L, scan.pickedBucket.totalBytes)
        assertEquals(1, scan.pickedBucket.lockedFileCount)
        assertEquals(2, scan.totalLockedFileCount)
        assertEquals(3200L, scan.totalLockedBytes)
        assertEquals(6, scan.effectiveDeletableFileCount(deleteLockedFiles = false))
        assertEquals(8, scan.effectiveDeletableFileCount(deleteLockedFiles = true))
        assertEquals(2800L, scan.effectiveDeletableBytes(deleteLockedFiles = false))
        assertEquals(6000L, scan.effectiveDeletableBytes(deleteLockedFiles = true))

        val res = SdCardSafeCleanCore.executeFatFsSafeClean(
            vol = vol,
            isPluginCard = true,
            deleteLockedFiles = false
        )
        assertEquals(6, res.deletedFiles)
        assertEquals(2, res.skippedLockedFiles)
        assertEquals(0, res.failedFiles)
        assertFalse(res.cancelled)
        assertTrue(res.syncCount >= 1)

        // Whitelist + system untouched
        assertTrue(vol.exists("/mods/LookPicker.mod"))
        assertTrue(vol.exists("/ZVC/LOOK_LOG.TSV"))
        assertTrue(vol.exists("/SOUNDS/shutter.bin"))
        assertTrue(vol.exists("/A7C_OFF"))
        assertTrue(vol.exists("/A7C_OFF.TXT"))
        assertTrue(vol.exists("/System Volume Information/IndexerVolumeGuid"))

        // CROP survives empty
        assertTrue(vol.stat("/CROP")?.isDirectory == true)
        assertTrue(vol.listDir("/CROP").isEmpty())

        // Locked files & ancestors survive
        assertTrue(vol.exists("/DCIM/100MSDCF/DSC00002.JPG"))
        assertTrue(vol.exists("/CardPick_Picked/DSC00001.ARW"))
        assertFalse(vol.exists("/PRIVATE"))
        assertFalse(vol.exists("/AVF_INFO"))
        assertFalse(vol.exists("/UNKNOWN"))
    }

    @Test
    fun fatFsClean_unlockTrue_clearsReadOnlyAndRemovesParents_andSyncsPeriodically() {
        val vol = FakeFatFsVolumeOps()
        vol.putFile("/mods/Core.mod", 512)
        vol.putFile("/CROP/DSC00001.JPG", 128)
        vol.putFile("/DCIM/100MSDCF/LOCKED.JPG", 256, isReadOnly = true)
        for (i in 1..240) {
            vol.putFile("/DCIM/101MSDCF/IMG_%04d.JPG".format(i), 64)
        }

        val res = SdCardSafeCleanCore.executeFatFsSafeClean(
            vol = vol,
            isPluginCard = true,
            deleteLockedFiles = true,
            syncIntervalItems = 200
        )
        assertEquals(242, res.deletedFiles)
        assertEquals(0, res.skippedLockedFiles)
        assertEquals(0, res.failedFiles)
        assertTrue(vol.clearedReadOnly.contains("/DCIM/100MSDCF/LOCKED.JPG"))
        assertFalse(vol.exists("/DCIM"))
        assertTrue(vol.stat("/CROP")?.isDirectory == true && vol.listDir("/CROP").isEmpty())
        assertTrue(vol.exists("/mods/Core.mod"))
        // Strictly periodic, NOT 1 sync per file
        assertTrue("Expected bounded sync count, got ${res.syncCount}", res.syncCount in 2..10)
    }

    @Test
    fun fatFsClean_cancelMidway_stopsAtFileBoundaryAndSyncsOnce() {
        val vol = FakeFatFsVolumeOps()
        for (i in 1..50) {
            vol.putFile("/DCIM/100MSDCF/IMG_%03d.JPG".format(i), 100)
        }
        var seen = 0
        val res = SdCardSafeCleanCore.executeFatFsSafeClean(
            vol = vol,
            isPluginCard = false,
            deleteLockedFiles = false,
            isCancelled = { seen >= 12 },
            onProgress = { p -> seen = p.deletedFiles }
        )
        assertTrue(res.cancelled)
        assertEquals(12, res.deletedFiles)
        assertTrue(res.syncCount >= 1)
    }

    @Test
    fun fileScanAndClean_standardCardRemovesCropAndRespectsReadOnly() {
        val root = tempFolder.newFolder("sd_std")
        File(root, "CROP").mkdirs()
        File(root, "CROP/c1.jpg").writeBytes(ByteArray(300))
        File(root, "CardPick_Picked").mkdirs()
        File(root, "CardPick_Picked/p1.jpg").writeBytes(ByteArray(400))
        File(root, "DCIM/100MSDCF").mkdirs()
        File(root, "DCIM/100MSDCF/normal.jpg").writeBytes(ByteArray(500))
        val locked = File(root, "DCIM/100MSDCF/locked.jpg").apply {
            writeBytes(ByteArray(600))
            setReadOnly()
        }
        File(root, "System Volume Information").mkdirs()
        File(root, "System Volume Information/meta").writeBytes(ByteArray(50))

        val scan = SdCardSafeCleanCore.scanFileVolume(
            volumeRoot = root,
            isPluginCard = false,
            totalCapacityBytes = 10_000L,
            availableBytes = 8_000L,
            isWriteProtected = false
        )
        assertEquals(1, scan.pickedBucket.fileCount)
        assertEquals(1, scan.totalLockedFileCount)
        assertEquals(1, scan.systemBucket.fileCount)

        // Default skip locked
        val resSkip = SdCardSafeCleanCore.executeFileSafeClean(
            volumeRoot = root,
            isPluginCard = false,
            deleteLockedFiles = false
        )
        assertEquals(3, resSkip.deletedFiles)
        assertEquals(1, resSkip.skippedLockedFiles)
        assertFalse(File(root, "CROP").exists()) // Standard card removes CROP/
        assertFalse(File(root, "CardPick_Picked").exists())
        assertTrue(locked.exists())
        assertTrue(File(root, "System Volume Information/meta").exists())

        // Now unlock & delete locked file
        val resUnlock = SdCardSafeCleanCore.executeFileSafeClean(
            volumeRoot = root,
            isPluginCard = false,
            deleteLockedFiles = true
        )
        assertEquals(1, resUnlock.deletedFiles)
        assertEquals(0, resUnlock.skippedLockedFiles)
        assertFalse(File(root, "DCIM").exists())
        assertTrue(File(root, "System Volume Information/meta").exists())
    }
}
