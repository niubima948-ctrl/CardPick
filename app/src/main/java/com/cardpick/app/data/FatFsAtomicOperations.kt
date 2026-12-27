package com.cardpick.app.data

import java.io.IOException

data class AtomicRecoveryReport(
    val restoredBackups: Int = 0,
    val cleanedBackups: Int = 0,
    val cleanedTemps: Int = 0
) {
    val totalActions: Int get() = restoredBackups + cleanedBackups + cleanedTemps
}

/**
 * Pure four-step atomic Write-Verify-Swap protocol over [FatFsVolumeOps].
 * Zero Android framework dependencies so the exact same code runs on Android and inside the
 * desktop Linux Docker `fs-write-gate` verification suite.
 *
 * Designed around ChaN FatFs's non-overwriting `f_rename` semantics and Sony α7C's `sd-boot`
 * plugin boot constraints:
 * 1. Temp/backup artifacts NEVER use `.mod` / `.bin` / `.xmp` suffixes (`._cp_tmp.part` / `._cp_bak.part`),
 *    so an unplanned power-loss or card removal can NEVER cause Sony α7C `sd-boot` to count a
 *    partial file toward the 16-mod / 600 KiB limit or load truncated bytecode.
 * 2. Overwriting an existing target always writes + syncs + read-back verifies the full temp file
 *    BEFORE touching the existing target; swaps `target -> bak` then `tmp -> target` (rolling back
 *    `bak -> target` on any rename error); finally unlinks `bak` and calls `CTRL_SYNC`.
 * 3. Startup / pre-write recovery automatically cleans orphaned `._cp_tmp.part` files and restores
 *    any `._cp_bak.part` whose formal target is missing due to a mid-swap power loss.
 */
object FatFsAtomicOperations {

    const val TMP_SUFFIX = "._cp_tmp.part"
    const val BAK_SUFFIX = "._cp_bak.part"
    const val PICKED_DIR_PATH = "/CardPick_Picked"

    fun splitParentAndName(normalizedPath: String): Pair<String, String> {
        val clean = normalizedPath.trimEnd('/')
        val slash = clean.lastIndexOf('/')
        require(slash >= 0 && slash < clean.length - 1) { "需要合法文件路径: $normalizedPath" }
        val parent = if (slash == 0) "/" else clean.substring(0, slash)
        val name = clean.substring(slash + 1)
        require(name.isNotEmpty() && name != "." && name != "..") { "非法文件名: $normalizedPath" }
        return parent to name
    }

    fun tempPathFor(targetPath: String): String {
        val (parent, name) = splitParentAndName(targetPath)
        val tmpName = "$name$TMP_SUFFIX"
        return if (parent == "/") "/$tmpName" else "$parent/$tmpName"
    }

    fun backupPathFor(targetPath: String): String {
        val (parent, name) = splitParentAndName(targetPath)
        val bakName = "$name$BAK_SUFFIX"
        return if (parent == "/") "/$bakName" else "$parent/$bakName"
    }

    fun isInternalArtifactName(name: String): Boolean {
        return name.endsWith(TMP_SUFFIX, ignoreCase = true) ||
            name.endsWith(BAK_SUFFIX, ignoreCase = true)
    }

    /**
     * Unlinks an internal `._cp_tmp.part` or `._cp_bak.part` artifact even if the original target
     * carried DOS `AM_RDO` (read-only) before rename. Strictly rejects non-internal paths so user
     * camera-protected photos can NEVER have their read-only flag stripped.
     */
    fun forceUnlinkInternalArtifact(vol: FatFsVolumeOps, artifactPath: String): Boolean {
        val norm = vol.normalizePath(artifactPath)
        val (_, name) = splitParentAndName(norm)
        require(isInternalArtifactName(name)) { "仅允许强制清理内部临时/备份构件: $norm" }
        val st = vol.stat(norm) ?: return false
        if (st.isReadOnly) {
            vol.clearReadOnly(norm)
        }
        return try {
            vol.unlinkIfExists(norm)
        } catch (e: FatFsException) {
            if (e.fresult == FatFsNativeBridge.FR_DENIED) {
                vol.clearReadOnly(norm)
                vol.unlinkIfExists(norm)
            } else {
                throw e
            }
        }
    }

    /**
     * Recovers interrupted Write-Verify-Swap artifacts in [dirPath]:
     * - If `<target>._cp_bak.part` exists and `<target>` is missing -> restores `<target>` losslessly!
     * - If `<target>._cp_bak.part` exists and `<target>` already exists -> removes stale backup.
     * - Removes any leftover `<target>._cp_tmp.part`.
     */
    fun recoverDirectory(vol: FatFsVolumeOps, dirPath: String): AtomicRecoveryReport {
        val normDir = vol.normalizePath(dirPath)
        val st = vol.stat(normDir) ?: return AtomicRecoveryReport()
        if (!st.isDirectory) return AtomicRecoveryReport()

        val entries = vol.listDir(normDir)
        if (entries.isEmpty()) return AtomicRecoveryReport()

        val existingNames = entries.map { it.name.lowercase() }.toMutableSet()
        var restored = 0
        var cleanedBak = 0
        var cleanedTmp = 0

        fun childPath(name: String): String = if (normDir == "/") "/$name" else "$normDir/$name"

        // First handle backup files so missing targets are restored before cleanup
        for (entry in entries) {
            if (entry.isDirectory) continue
            if (entry.name.endsWith(BAK_SUFFIX, ignoreCase = true)) {
                val origName = entry.name.dropLast(BAK_SUFFIX.length)
                val bakPath = childPath(entry.name)
                if (origName.isNotEmpty() && origName.lowercase() !in existingNames) {
                    vol.rename(bakPath, childPath(origName))
                    existingNames.add(origName.lowercase())
                    restored++
                } else {
                    forceUnlinkInternalArtifact(vol, bakPath)
                    cleanedBak++
                }
            }
        }

        // Next clean any partial temp files
        for (entry in entries) {
            if (entry.isDirectory) continue
            if (entry.name.endsWith(TMP_SUFFIX, ignoreCase = true)) {
                if (forceUnlinkInternalArtifact(vol, childPath(entry.name))) {
                    cleanedTmp++
                }
            }
        }

        if (restored > 0 || cleanedBak > 0 || cleanedTmp > 0) {
            vol.sync()
        }
        return AtomicRecoveryReport(
            restoredBackups = restored,
            cleanedBackups = cleanedBak,
            cleanedTemps = cleanedTmp
        )
    }

    /**
     * Scans standard SD card & Sony α7C directories (including up to 3 nested levels under `/DCIM`
     * plus any caller-provided [extraDirs]) to heal any prior interrupted transactions.
     */
    fun recoverStandardCardDirs(
        vol: FatFsVolumeOps,
        extraDirs: Collection<String> = emptyList()
    ): AtomicRecoveryReport {
        val dirs = LinkedHashSet<String>()
        dirs.add("/")
        listOf("/mods", "/ZVC", "/SOUNDS", "/CROP", "/DCIM", PICKED_DIR_PATH).forEach { dirs.add(it) }
        if (vol.stat("/DCIM")?.isDirectory == true) {
            val queue = ArrayDeque<Pair<String, Int>>()
            queue.add("/DCIM" to 0)
            var discovered = 0
            while (queue.isNotEmpty() && discovered < 128) {
                val (curPath, depth) = queue.removeFirst()
                if (depth >= 3) continue
                val children = runCatching { vol.listDir(curPath) }.getOrDefault(emptyList())
                for (child in children) {
                    if (!child.isDirectory || child.name.startsWith(".")) continue
                    val childPath = "$curPath/${child.name}"
                    if (dirs.add(childPath)) {
                        discovered++
                        if (depth + 1 < 3) {
                            queue.add(childPath to (depth + 1))
                        }
                        if (discovered >= 128) break
                    }
                }
            }
        }
        for (extra in extraDirs) {
            val norm = vol.normalizePath(extra)
            if (norm.isNotEmpty()) dirs.add(norm)
        }
        var restored = 0
        var cleanedBak = 0
        var cleanedTmp = 0
        for (d in dirs) {
            val r = recoverDirectory(vol, d)
            restored += r.restoredBackups
            cleanedBak += r.cleanedBackups
            cleanedTmp += r.cleanedTemps
        }
        return AtomicRecoveryReport(restored, cleanedBak, cleanedTmp)
    }

    /**
     * Atomically writes [bytes] to [targetPath] using the 4-step Write-Verify-Swap protocol.
     * Guarantees [targetPath] NEVER holds truncated or unverified contents.
     */
    fun atomicWriteFile(
        vol: FatFsVolumeOps,
        targetPath: String,
        bytes: ByteArray,
        ensureParentDir: Boolean = true,
        recoverParentFirst: Boolean = true
    ) {
        val normTarget = vol.normalizePath(targetPath)
        val (parentDir, _) = splitParentAndName(normTarget)
        if (ensureParentDir && parentDir != "/") {
            vol.ensureDir(parentDir)
        }
        if (recoverParentFirst) {
            recoverDirectory(vol, parentDir)
        }

        val tmpPath = tempPathFor(normTarget)
        val bakPath = backupPathFor(normTarget)

        forceUnlinkInternalArtifact(vol, tmpPath)

        // Step 1: Write full payload to non-sensitive temp file and read-back verify byte-for-byte
        try {
            vol.writeFileRaw(tmpPath, bytes)
            val verifyMax = maxOf(bytes.size + 4096, 64 * 1024)
            val readBack = vol.readBytes(tmpPath, maxBytes = verifyMax)
            if (!readBack.contentEquals(bytes)) {
                throw IOException(
                    "临时文件回读校验不一致 ($tmpPath: expected=${bytes.size}B actual=${readBack.size}B)"
                )
            }
        } catch (t: Throwable) {
            runCatching { forceUnlinkInternalArtifact(vol, tmpPath) }
            throw t
        }

        // Step 2 & 3: Swap into formal target path
        val existingStat = vol.stat(normTarget)
        if (existingStat != null && existingStat.isDirectory) {
            runCatching { forceUnlinkInternalArtifact(vol, tmpPath) }
            throw FatFsException(FatFsNativeBridge.FR_EXIST, "目标是目录，无法作为文件覆写 ($normTarget)")
        }

        if (existingStat == null) {
            try {
                vol.rename(tmpPath, normTarget)
            } catch (t: Throwable) {
                runCatching { forceUnlinkInternalArtifact(vol, tmpPath) }
                throw t
            }
            vol.sync()
        } else {
            forceUnlinkInternalArtifact(vol, bakPath)
            vol.rename(normTarget, bakPath)
            try {
                vol.rename(tmpPath, normTarget)
            } catch (t: Throwable) {
                runCatching {
                    vol.rename(bakPath, normTarget)
                    vol.sync()
                }
                runCatching { forceUnlinkInternalArtifact(vol, tmpPath) }
                throw t
            }
            forceUnlinkInternalArtifact(vol, bakPath)
            vol.sync()
        }
    }

    /**
     * Renames [oldPath] to [newPath], handling ChaN FatFs's non-overwriting `f_rename` when
     * [overwrite] is true via reversible backup swap.
     */
    fun renameSafe(
        vol: FatFsVolumeOps,
        oldPath: String,
        newPath: String,
        overwrite: Boolean = false
    ) {
        val normOld = vol.normalizePath(oldPath)
        val normNew = vol.normalizePath(newPath)
        if (normOld == normNew) return

        val (newParent, _) = splitParentAndName(normNew)
        if (newParent != "/") {
            vol.ensureDir(newParent)
        }

        val targetExists = vol.exists(normNew)
        if (!targetExists) {
            vol.rename(normOld, normNew)
            vol.sync()
            return
        }
        if (!overwrite) {
            throw FatFsException(FatFsNativeBridge.FR_EXIST, "目标已存在 ($normNew)")
        }

        val bakPath = backupPathFor(normNew)
        forceUnlinkInternalArtifact(vol, bakPath)
        vol.rename(normNew, bakPath)
        try {
            vol.rename(normOld, normNew)
        } catch (t: Throwable) {
            runCatching {
                vol.rename(bakPath, normNew)
                vol.sync()
            }
            throw t
        }
        forceUnlinkInternalArtifact(vol, bakPath)
        vol.sync()
    }

    /**
     * Atomically copies [srcPath] to [targetPath] using fixed 64 KiB native streaming I/O.
     * Cleans any pre-existing temp artifact before copy and guarantees idempotent cleanup of
     * `._cp_tmp.part` on cancellation or failure.
     */
    fun atomicCopyFileStreaming(
        vol: FatFsVolumeOps,
        srcPath: String,
        targetPath: String,
        verifyJpeg: Boolean,
        callback: FatFsStreamCopyCallback? = null
    ): FatFsStreamCopyResult {
        val normSrc = vol.normalizePath(srcPath)
        val normTarget = vol.normalizePath(targetPath)
        val tmpPath = tempPathFor(normTarget)
        forceUnlinkInternalArtifact(vol, tmpPath)
        return try {
            val res = vol.copyFileStreaming(
                srcPath = normSrc,
                dstTmpPath = tmpPath,
                dstFinalPath = normTarget,
                verifyJpeg = verifyJpeg,
                callback = callback
            )
            if (res.cancelled) {
                runCatching { forceUnlinkInternalArtifact(vol, tmpPath) }
            }
            res
        } catch (t: Throwable) {
            runCatching { forceUnlinkInternalArtifact(vol, tmpPath) }
            throw t
        }
    }

    /**
     * Recursively deletes a file or directory.
     */
    fun deleteRecursiveIfExists(vol: FatFsVolumeOps, path: String): Boolean {
        val norm = vol.normalizePath(path)
        if (norm == "/") throw IllegalArgumentException("禁止删除分区根目录")
        val st = vol.stat(norm) ?: return false
        if (st.isDirectory) {
            for (child in vol.listDir(norm)) {
                deleteRecursiveIfExists(vol, "$norm/${child.name}")
            }
        }
        val removed = vol.unlinkIfExists(norm)
        vol.sync()
        return removed
    }
}
