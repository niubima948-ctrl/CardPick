package com.cardpick.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FatFsAtomicOperationsTest {

    private class InMemoryFatFsVolume : FatFsVolumeOps {
        val dirs = linkedSetOf("/")
        val files = linkedMapOf<String, ByteArray>()
        val readOnlyFiles = linkedSetOf<String>()
        var syncCalls = 0
        var failWriteOnPath: String? = null
        var corruptReadBackOnPath: String? = null
        var failRenameTargetPath: String? = null

        override fun normalizePath(raw: String): String {
            val cleaned = raw.replace('\\', '/').trim()
            val parts = cleaned.split('/').filter { it.isNotEmpty() && it != "." }
            require(parts.none { it == ".." }) { "Invalid path: $raw" }
            return if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
        }

        private fun parentOf(norm: String): String {
            val idx = norm.lastIndexOf('/')
            return if (idx <= 0) "/" else norm.substring(0, idx)
        }

        override fun stat(path: String): FatFsStat? {
            val norm = normalizePath(path)
            if (norm in dirs) return FatFsStat(0L, true, 0L, false)
            val data = files[norm] ?: return null
            return FatFsStat(data.size.toLong(), false, 0L, norm in readOnlyFiles)
        }

        override fun exists(path: String): Boolean = stat(path) != null

        override fun listDir(path: String): List<FatFsDirEntry> {
            val norm = normalizePath(path)
            if (norm !in dirs) throw FatFsException(FatFsNativeBridge.FR_NO_PATH, "no dir $norm")
            val result = mutableListOf<FatFsDirEntry>()
            for (d in dirs) {
                if (d != "/" && parentOf(d) == norm) {
                    result.add(FatFsDirEntry(d.substringAfterLast('/'), true, 0L, false))
                }
            }
            for ((f, bytes) in files) {
                if (parentOf(f) == norm) {
                    result.add(FatFsDirEntry(f.substringAfterLast('/'), false, bytes.size.toLong(), f in readOnlyFiles))
                }
            }
            return result
        }

        override fun mkdir(path: String) {
            val norm = normalizePath(path)
            if (norm in files) throw FatFsException(FatFsNativeBridge.FR_EXIST, "file exists $norm")
            dirs.add(norm)
        }

        override fun ensureDir(path: String) {
            val norm = normalizePath(path)
            if (norm == "/") return
            var cur = ""
            for (seg in norm.removePrefix("/").split('/')) {
                cur = "$cur/$seg"
                mkdir(cur)
            }
        }

        override fun readBytes(path: String, maxBytes: Int): ByteArray {
            val norm = normalizePath(path)
            val data = files[norm] ?: throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "no file $norm")
            if (norm == corruptReadBackOnPath) {
                return data.copyOf().also { if (it.isNotEmpty()) it[0] = (it[0].toInt() xor 0xFF).toByte() }
            }
            return data.copyOf()
        }

        override fun writeFileRaw(path: String, bytes: ByteArray) {
            val norm = normalizePath(path)
            if (norm == failWriteOnPath || norm in readOnlyFiles) {
                throw FatFsException(FatFsNativeBridge.FR_DENIED, "disk full or read-only")
            }
            if (parentOf(norm) !in dirs) {
                throw FatFsException(FatFsNativeBridge.FR_NO_PATH, "missing parent")
            }
            files[norm] = bytes.copyOf()
        }

        override fun unlink(path: String) {
            val norm = normalizePath(path)
            if (norm in readOnlyFiles) {
                throw FatFsException(FatFsNativeBridge.FR_DENIED, "read-only $norm")
            }
            if (files.remove(norm) != null) return
            if (norm != "/" && dirs.remove(norm)) return
            throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "no such file $norm")
        }

        override fun unlinkIfExists(path: String): Boolean {
            val norm = normalizePath(path)
            if (norm in readOnlyFiles) {
                throw FatFsException(FatFsNativeBridge.FR_DENIED, "read-only $norm")
            }
            if (files.remove(norm) != null) return true
            if (norm != "/" && dirs.remove(norm)) return true
            return false
        }

        override fun rename(oldPath: String, newPath: String) {
            val normOld = normalizePath(oldPath)
            val normNew = normalizePath(newPath)
            if (normNew == failRenameTargetPath) {
                throw FatFsException(FatFsNativeBridge.FR_DISK_ERR, "injected rename failure")
            }
            // Enforce ChaN FatFs non-overwriting f_rename semantics!
            if (normNew in files || normNew in dirs) {
                throw FatFsException(FatFsNativeBridge.FR_EXIST, "target exists $normNew")
            }
            val data = files.remove(normOld)
                ?: throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "missing $normOld")
            files[normNew] = data
            if (readOnlyFiles.remove(normOld)) {
                readOnlyFiles.add(normNew)
            }
        }

        override fun clearReadOnly(path: String) {
            setReadOnly(path, false)
        }

        override fun setReadOnly(path: String, readOnly: Boolean) {
            val norm = normalizePath(path)
            if (norm !in files && norm !in dirs) {
                throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "no file $norm")
            }
            if (readOnly) readOnlyFiles.add(norm) else readOnlyFiles.remove(norm)
        }

        override fun freeBytes(): Long = 64L * 1024L * 1024L

        override fun sync() {
            syncCalls++
        }

        var streamCancelAfterChunks: Int = Int.MAX_VALUE
        var streamDiskFullAfterBytes: Long = Long.MAX_VALUE
        var streamMaxChunkBytes: Int = 0
        var streamLastTempPath: String? = null

        override fun copyFileStreaming(
            srcPath: String,
            dstTmpPath: String,
            dstFinalPath: String,
            verifyJpeg: Boolean,
            callback: FatFsStreamCopyCallback?
        ): FatFsStreamCopyResult {
            val normSrc = normalizePath(srcPath)
            val normTmp = normalizePath(dstTmpPath)
            val normFinal = normalizePath(dstFinalPath)
            streamLastTempPath = normTmp
            val srcData = files[normSrc]
                ?: throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "no src $normSrc")
            if (verifyJpeg && srcData.size < 4) {
                throw FatFsException(FatFsNativeBridge.FR_CORRUPT_JPEG, "jpeg too short")
            }
            if (callback?.isCancelled() == true) {
                return FatFsStreamCopyResult(0L, cancelled = true)
            }
            val chunkSize = 65536
            val out = java.io.ByteArrayOutputStream(srcData.size)
            var offset = 0
            var chunks = 0
            while (offset < srcData.size) {
                if (chunks >= streamCancelAfterChunks || callback?.isCancelled() == true) {
                    files.remove(normTmp)
                    return FatFsStreamCopyResult(offset.toLong(), cancelled = true)
                }
                val take = minOf(chunkSize, srcData.size - offset)
                if (take > streamMaxChunkBytes) streamMaxChunkBytes = take
                if (offset.toLong() + take > streamDiskFullAfterBytes) {
                    files.remove(normTmp)
                    throw FatFsException(FatFsNativeBridge.FR_DISK_FULL, "disk full")
                }
                out.write(srcData, offset, take)
                offset += take
                chunks++
                if (offset == srcData.size || offset % (512 * 1024) == 0) {
                    callback?.onProgress(offset.toLong(), srcData.size.toLong())
                }
            }
            val written = out.toByteArray()
            if (verifyJpeg && (!OtgIoEngine.hasJpegSoi(written) || !OtgIoEngine.hasJpegEoi(written))) {
                files.remove(normTmp)
                throw FatFsException(FatFsNativeBridge.FR_CORRUPT_JPEG, "bad jpeg markers")
            }
            files[normTmp] = written
            rename(normTmp, normFinal)
            return FatFsStreamCopyResult(written.size.toLong(), cancelled = false)
        }
    }

    @Test
    fun tempAndBackupPaths_neverUseCameraSensitiveExtensions() {
        val modTmp = FatFsAtomicOperations.tempPathFor("/mods/Core.mod")
        val modBak = FatFsAtomicOperations.backupPathFor("/mods/Core.mod")
        assertFalse(modTmp.endsWith(".mod", ignoreCase = true))
        assertFalse(modBak.endsWith(".mod", ignoreCase = true))
        assertTrue(modTmp.endsWith(FatFsAtomicOperations.TMP_SUFFIX))
        assertTrue(modBak.endsWith(FatFsAtomicOperations.BAK_SUFFIX))
    }

    @Test
    fun atomicWriteFile_createsNewAndOverwritesExistingCleanly() {
        val vol = InMemoryFatFsVolume()
        val v1 = "rating=3".toByteArray()
        val v2 = "rating=5".toByteArray()

        FatFsAtomicOperations.atomicWriteFile(vol, "/DCIM/100MSDCF/DSC00001.xmp", v1)
        assertArrayEquals(v1, vol.readBytes("/DCIM/100MSDCF/DSC00001.xmp"))
        assertEquals(listOf("DSC00001.xmp"), vol.listDir("/DCIM/100MSDCF").map { it.name })

        FatFsAtomicOperations.atomicWriteFile(vol, "/DCIM/100MSDCF/DSC00001.xmp", v2)
        assertArrayEquals(v2, vol.readBytes("/DCIM/100MSDCF/DSC00001.xmp"))
        assertEquals(listOf("DSC00001.xmp"), vol.listDir("/DCIM/100MSDCF").map { it.name })
        assertTrue(vol.syncCalls >= 2)
    }

    @Test
    fun atomicWriteFile_preservesOriginalWhenTempWriteOrReadBackVerifyFails() {
        val vol = InMemoryFatFsVolume()
        val orig = "ORIGINAL-CORE-MOD".toByteArray()
        FatFsAtomicOperations.atomicWriteFile(vol, "/mods/Core.mod", orig)

        // 1. Disk full during temp write -> original intact, no leftover temp
        vol.failWriteOnPath = FatFsAtomicOperations.tempPathFor("/mods/Core.mod")
        val err1 = runCatching {
            FatFsAtomicOperations.atomicWriteFile(vol, "/mods/Core.mod", "NEW-MOD".toByteArray())
        }.exceptionOrNull()
        assertTrue(err1 is FatFsException)
        assertArrayEquals(orig, vol.readBytes("/mods/Core.mod"))
        assertNull(vol.stat(FatFsAtomicOperations.tempPathFor("/mods/Core.mod")))

        // 2. Read-back mismatch -> original intact, temp deleted
        vol.failWriteOnPath = null
        vol.corruptReadBackOnPath = FatFsAtomicOperations.tempPathFor("/mods/Core.mod")
        val err2 = runCatching {
            FatFsAtomicOperations.atomicWriteFile(vol, "/mods/Core.mod", "NEW-MOD".toByteArray())
        }.exceptionOrNull()
        assertTrue(err2 is IOException)
        assertArrayEquals(orig, vol.readBytes("/mods/Core.mod"))
        assertNull(vol.stat(FatFsAtomicOperations.tempPathFor("/mods/Core.mod")))
    }

    @Test
    fun atomicWriteFile_rollsBackBackupWhenSwapRenameFails() {
        val vol = InMemoryFatFsVolume()
        val orig = "SAFE-V1".toByteArray()
        FatFsAtomicOperations.atomicWriteFile(vol, "/mods/LookPicker.mod", orig)

        // Fail ONLY on step 3 (renaming tmp -> /mods/LookPicker.mod); rollback restores bak -> target!
        vol.failRenameTargetPath = "/mods/LookPicker.mod"
        // Allow rollback to succeed by clearing trigger after first failure? Wait: let's wrap rename or test recovery:
        // Here failRenameTargetPath blocks both swap and rollback, leaving bak intact so recovery heals it!
        val err = runCatching {
            FatFsAtomicOperations.atomicWriteFile(vol, "/mods/LookPicker.mod", "SAFE-V2".toByteArray())
        }.exceptionOrNull()
        assertTrue(err is FatFsException)
        assertNull(vol.stat("/mods/LookPicker.mod"))
        assertTrue(vol.exists(FatFsAtomicOperations.backupPathFor("/mods/LookPicker.mod")))

        // Next mount startup recovery restores the exact original file losslessly!
        vol.failRenameTargetPath = null
        val report = FatFsAtomicOperations.recoverStandardCardDirs(vol)
        assertEquals(1, report.restoredBackups)
        assertArrayEquals(orig, vol.readBytes("/mods/LookPicker.mod"))
        assertFalse(vol.exists(FatFsAtomicOperations.backupPathFor("/mods/LookPicker.mod")))
    }

    @Test
    fun recoverDirectory_cleansStaleTempAndStaleBackupWhenTargetExists() {
        val vol = InMemoryFatFsVolume()
        vol.ensureDir("/mods")
        vol.writeFileRaw("/mods/Core.mod", "V2".toByteArray())
        vol.writeFileRaw("/mods/Core.mod._cp_bak.part", "V1".toByteArray())
        vol.writeFileRaw("/mods/Other.mod._cp_tmp.part", "PARTIAL".toByteArray())

        val rep = FatFsAtomicOperations.recoverDirectory(vol, "/mods")
        assertEquals(0, rep.restoredBackups)
        assertEquals(1, rep.cleanedBackups)
        assertEquals(1, rep.cleanedTemps)
        assertArrayEquals("V2".toByteArray(), vol.readBytes("/mods/Core.mod"))
        assertEquals(listOf("Core.mod"), vol.listDir("/mods").map { it.name })
    }

    @Test
    fun renameSafe_handlesNonOverwritingFatFsSemantics() {
        val vol = InMemoryFatFsVolume()
        FatFsAtomicOperations.atomicWriteFile(vol, "/ZVC/a.bin", byteArrayOf(1, 2, 3))
        FatFsAtomicOperations.atomicWriteFile(vol, "/ZVC/b.bin", byteArrayOf(9, 9))

        // Without overwrite=true -> throws FR_EXIST
        val ex = runCatching {
            FatFsAtomicOperations.renameSafe(vol, "/ZVC/a.bin", "/ZVC/b.bin", overwrite = false)
        }.exceptionOrNull()
        assertTrue(ex is FatFsException && ex.fresult == FatFsNativeBridge.FR_EXIST)

        // With overwrite=true -> swaps cleanly
        FatFsAtomicOperations.renameSafe(vol, "/ZVC/a.bin", "/ZVC/b.bin", overwrite = true)
        assertFalse(vol.exists("/ZVC/a.bin"))
        assertArrayEquals(byteArrayOf(1, 2, 3), vol.readBytes("/ZVC/b.bin"))
    }

    @Test
    fun atomicWriteAndRecovery_clearReadOnlyPoisonPillArtifactsCleanly() {
        val vol = InMemoryFatFsVolume()
        FatFsAtomicOperations.atomicWriteFile(vol, "/mods/Core.mod", "RDO-V1".toByteArray())
        vol.setReadOnly("/mods/Core.mod", true)
        assertTrue(vol.stat("/mods/Core.mod")!!.isReadOnly)

        // Overwriting an AM_RDO file must clear AM_RDO on ._cp_bak.part and leave zero residue
        FatFsAtomicOperations.atomicWriteFile(vol, "/mods/Core.mod", "NEW-V2".toByteArray())
        assertArrayEquals("NEW-V2".toByteArray(), vol.readBytes("/mods/Core.mod"))
        assertFalse(vol.exists("/mods/Core.mod._cp_bak.part"))

        // Stale read-only ._cp_bak.part & ._cp_tmp.part poison pills must be purged by recovery
        vol.writeFileRaw("/mods/Poison.mod", "LATEST".toByteArray())
        vol.writeFileRaw("/mods/Poison.mod._cp_bak.part", "OLD".toByteArray())
        vol.setReadOnly("/mods/Poison.mod._cp_bak.part", true)
        vol.writeFileRaw("/mods/Temp.mod._cp_tmp.part", "HALF".toByteArray())
        vol.setReadOnly("/mods/Temp.mod._cp_tmp.part", true)

        val rep = FatFsAtomicOperations.recoverDirectory(vol, "/mods")
        assertEquals(1, rep.cleanedBackups)
        assertEquals(1, rep.cleanedTemps)
        assertFalse(vol.exists("/mods/Poison.mod._cp_bak.part"))
        assertFalse(vol.exists("/mods/Temp.mod._cp_tmp.part"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun forceUnlinkInternalArtifact_refusesRegularUserPhoto() {
        val vol = InMemoryFatFsVolume()
        FatFsAtomicOperations.atomicWriteFile(vol, "/DCIM/100MSDCF/DSC00001.JPG", byteArrayOf(1, 2, 3))
        vol.setReadOnly("/DCIM/100MSDCF/DSC00001.JPG", true)
        FatFsAtomicOperations.forceUnlinkInternalArtifact(vol, "/DCIM/100MSDCF/DSC00001.JPG")
    }

    @Test
    fun recoverStandardCardDirs_cleansCardPickPickedTempsAndReadOnlyArtifacts() {
        val vol = InMemoryFatFsVolume()
        vol.ensureDir(FatFsAtomicOperations.PICKED_DIR_PATH)
        vol.writeFileRaw("${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC01001.JPG", byteArrayOf(1, 2))
        vol.writeFileRaw("${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC01002.ARW._cp_tmp.part", byteArrayOf(3, 4))
        vol.setReadOnly("${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC01002.ARW._cp_tmp.part", true)
        vol.writeFileRaw("${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC01001.JPG._cp_bak.part", byteArrayOf(9))

        val rep = FatFsAtomicOperations.recoverStandardCardDirs(vol)
        assertEquals(1, rep.cleanedTemps)
        assertEquals(1, rep.cleanedBackups)
        assertEquals(listOf("DSC01001.JPG"), vol.listDir(FatFsAtomicOperations.PICKED_DIR_PATH).map { it.name })
    }

    @Test
    fun atomicCopyFileStreaming_verifiesJpegHandlesCancelAndCleansTemp() {
        val vol = InMemoryFatFsVolume()
        vol.ensureDir("/DCIM/100MSDCF")
        vol.ensureDir(FatFsAtomicOperations.PICKED_DIR_PATH)

        val validJpeg = ByteArray(140 * 1024) { 0x42 }.apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[size - 2] = 0xFF.toByte()
            this[size - 1] = 0xD9.toByte()
        }
        vol.writeFileRaw("/DCIM/100MSDCF/DSC00100.JPG", validJpeg)

        // Happy path: copies cleanly and removes temp
        val okRes = FatFsAtomicOperations.atomicCopyFileStreaming(
            vol = vol,
            srcPath = "/DCIM/100MSDCF/DSC00100.JPG",
            targetPath = "${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC00100.JPG",
            verifyJpeg = true
        )
        assertFalse(okRes.cancelled)
        assertEquals(validJpeg.size.toLong(), okRes.bytesCopied)
        assertArrayEquals(validJpeg, vol.readBytes("${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC00100.JPG"))
        assertFalse(vol.exists(FatFsAtomicOperations.tempPathFor("${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC00100.JPG")))

        // Cancel mid-stream: returns cancelled=true and leaves zero temp/target
        vol.streamCancelAfterChunks = 1
        val cancelRes = FatFsAtomicOperations.atomicCopyFileStreaming(
            vol = vol,
            srcPath = "/DCIM/100MSDCF/DSC00100.JPG",
            targetPath = "${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC00101.JPG",
            verifyJpeg = true
        )
        assertTrue(cancelRes.cancelled)
        assertFalse(vol.exists("${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC00101.JPG"))
        assertFalse(vol.exists(FatFsAtomicOperations.tempPathFor("${FatFsAtomicOperations.PICKED_DIR_PATH}/DSC00101.JPG")))

        // Bad JPEG: throws FR_CORRUPT_JPEG and leaves zero temp/target
        vol.streamCancelAfterChunks = Int.MAX_VALUE
        val badJpeg = ByteArray(1024) { 0x11 }
        vol.writeFileRaw("/DCIM/100MSDCF/BAD.JPG", badJpeg)
        val err = runCatching {
            FatFsAtomicOperations.atomicCopyFileStreaming(
                vol = vol,
                srcPath = "/DCIM/100MSDCF/BAD.JPG",
                targetPath = "${FatFsAtomicOperations.PICKED_DIR_PATH}/BAD.JPG",
                verifyJpeg = true
            )
        }.exceptionOrNull()
        assertTrue(err is FatFsException && err.fresult == FatFsNativeBridge.FR_CORRUPT_JPEG)
        assertFalse(vol.exists("${FatFsAtomicOperations.PICKED_DIR_PATH}/BAD.JPG"))
        assertFalse(vol.exists(FatFsAtomicOperations.tempPathFor("${FatFsAtomicOperations.PICKED_DIR_PATH}/BAD.JPG")))
    }
}
