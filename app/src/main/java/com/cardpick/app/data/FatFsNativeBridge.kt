package com.cardpick.app.data

import com.cardpick.app.R

import java.io.IOException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Callback interface invoked directly from C (`cardpick_fatfs_jni.c`) for ChaN FatFs disk I/O.
 * Kept intact under R8 via proguard-rules.pro.
 */
interface FatFsDiskCallbacks {
    fun getSectorSize(): Int
    fun getSectorCount(): Long
    fun isWriteProtected(): Boolean
    fun readSectors(lba: Long, count: Int, dest: ByteArray): Boolean
    fun writeSectors(lba: Long, count: Int, src: ByteArray): Boolean
    fun sync(): Boolean
}

/**
 * Callback interface invoked from C (`cardpick_fatfs_jni.c`) during 64 KiB streaming copy.
 * Kept intact under R8 via proguard-rules.pro.
 */
interface FatFsStreamCopyCallback {
    fun isCancelled(): Boolean
    fun onProgress(bytesCopied: Long, totalBytes: Long)
}

data class FatFsStreamCopyResult(
    val bytesCopied: Long,
    val cancelled: Boolean = false
)

data class FatFsStat(
    val sizeBytes: Long,
    val isDirectory: Boolean,
    val dosTimestamp: Long,
    val isReadOnly: Boolean = false
)

data class FatFsDirEntry(
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val isReadOnly: Boolean = false
)

class FatFsException(
    val fresult: Int,
    message: String
) : IOException(message)

interface FatFsVolumeOps {
    fun normalizePath(raw: String): String
    fun stat(path: String): FatFsStat?
    fun exists(path: String): Boolean
    fun listDir(path: String): List<FatFsDirEntry>
    fun mkdir(path: String)
    fun ensureDir(path: String)
    fun readBytes(path: String, maxBytes: Int = 64 * 1024 * 1024): ByteArray
    fun writeFileRaw(path: String, bytes: ByteArray)
    fun unlink(path: String)
    fun unlinkIfExists(path: String): Boolean
    fun rename(oldPath: String, newPath: String)
    fun clearReadOnly(path: String)
    fun setReadOnly(path: String, readOnly: Boolean)
    fun freeBytes(): Long
    fun sync()
    fun copyFileStreaming(
        srcPath: String,
        dstTmpPath: String,
        dstFinalPath: String,
        verifyJpeg: Boolean,
        callback: FatFsStreamCopyCallback? = null
    ): FatFsStreamCopyResult
}

/**
 * High-level type-safe handle valid ONLY inside [FatFsNativeBridge.withMountedVolume].
 */
class FatFsVolumeHandle internal constructor(
    private val bridge: FatFsNativeBridge
) : FatFsVolumeOps {
    @Volatile
    private var active = true

    internal fun invalidate() {
        active = false
    }

    private fun checkActive() {
        check(active) { "FatFsVolumeHandle 已卸载，禁止在事务外使用" }
    }

    override fun normalizePath(raw: String): String {
        val cleaned = raw.replace('\\', '/').trim()
        val parts = cleaned.split('/').filter { it.isNotEmpty() && it != "." }
        require(parts.none { it == ".." }) { "非法相对路径跳转: $raw" }
        return if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
    }

    override fun stat(path: String): FatFsStat? {
        checkActive()
        val norm = normalizePath(path)
        if (norm == "/") {
            return FatFsStat(sizeBytes = 0L, isDirectory = true, dosTimestamp = 0L)
        }
        val meta = LongArray(4)
        val fr = bridge.callStat(norm, meta)
        if (fr == FatFsNativeBridge.FR_NO_FILE || fr == FatFsNativeBridge.FR_NO_PATH) {
            return null
        }
        bridge.throwIfError(fr, "读取文件状态失败 ($norm)")
        return FatFsStat(
            sizeBytes = meta[0],
            isDirectory = meta[1] != 0L,
            dosTimestamp = meta[2],
            isReadOnly = (meta[3] and FatFsNativeBridge.AM_RDO.toLong()) != 0L
        )
    }

    override fun exists(path: String): Boolean = stat(path) != null

    override fun listDir(path: String): List<FatFsDirEntry> {
        checkActive()
        val norm = normalizePath(path)
        val outRes = IntArray(1)
        val raw = bridge.callListDir(norm, outRes)
        bridge.throwIfError(outRes[0], "枚举目录失败 ($norm)")
        if (raw == null || raw.isEmpty()) return emptyList()
        return raw.mapNotNull { entry ->
            if (entry.size <= 10) return@mapNotNull null
            val isDir = entry[0].toInt() != 0
            val isReadOnly = entry[1].toInt() != 0
            var size = 0L
            for (b in 0 until 8) {
                size = size or ((entry[2 + b].toLong() and 0xFFL) shl (b * 8))
            }
            val name = String(entry, 10, entry.size - 10, Charsets.UTF_8)
            if (name.isEmpty()) null else FatFsDirEntry(
                name = name,
                isDirectory = isDir,
                sizeBytes = size,
                isReadOnly = isReadOnly
            )
        }
    }

    override fun mkdir(path: String) {
        checkActive()
        val norm = normalizePath(path)
        if (norm == "/") return
        val fr = bridge.callMkdir(norm)
        if (fr == FatFsNativeBridge.FR_EXIST) {
            val st = stat(norm)
            if (st?.isDirectory == true) return
        }
        bridge.throwIfError(fr, "创建目录失败 ($norm)")
    }

    override fun ensureDir(path: String) {
        checkActive()
        val norm = normalizePath(path)
        if (norm == "/") return
        val segments = norm.removePrefix("/").split('/')
        var current = ""
        for (seg in segments) {
            current = "$current/$seg"
            val st = stat(current)
            if (st == null) {
                mkdir(current)
            } else if (!st.isDirectory) {
                throw FatFsException(FatFsNativeBridge.FR_EXIST, "同名文件阻塞目录创建 ($current)")
            }
        }
    }

    override fun readBytes(path: String, maxBytes: Int): ByteArray {
        checkActive()
        val norm = normalizePath(path)
        val outRes = IntArray(1)
        val data = bridge.callReadFile(norm, maxBytes, outRes)
        bridge.throwIfError(outRes[0], "读取文件失败 ($norm)")
        return data ?: ByteArray(0)
    }

    override fun writeFileRaw(path: String, bytes: ByteArray) {
        checkActive()
        val norm = normalizePath(path)
        val fr = bridge.callWriteFile(norm, bytes)
        bridge.throwIfError(fr, "写入文件失败 ($norm)")
    }

    override fun unlink(path: String) {
        checkActive()
        val norm = normalizePath(path)
        val fr = bridge.callUnlink(norm)
        bridge.throwIfError(fr, "删除失败 ($norm)")
    }

    override fun unlinkIfExists(path: String): Boolean {
        checkActive()
        val norm = normalizePath(path)
        val fr = bridge.callUnlink(norm)
        if (fr == FatFsNativeBridge.FR_NO_FILE || fr == FatFsNativeBridge.FR_NO_PATH) {
            return false
        }
        bridge.throwIfError(fr, "删除失败 ($norm)")
        return true
    }

    override fun rename(oldPath: String, newPath: String) {
        checkActive()
        val normOld = normalizePath(oldPath)
        val normNew = normalizePath(newPath)
        val fr = bridge.callRename(normOld, normNew)
        bridge.throwIfError(fr, "重命名失败 ($normOld -> $normNew)")
    }

    override fun clearReadOnly(path: String) {
        setReadOnly(path, false)
    }

    override fun setReadOnly(path: String, readOnly: Boolean) {
        checkActive()
        val norm = normalizePath(path)
        if (norm == "/") return
        val attr = if (readOnly) FatFsNativeBridge.AM_RDO else 0
        val fr = bridge.callChmod(norm, attr, FatFsNativeBridge.AM_RDO)
        bridge.throwIfError(fr, "修改只读属性失败 ($norm)")
    }

    override fun freeBytes(): Long {
        checkActive()
        val out = LongArray(1)
        val fr = bridge.callGetFreeBytes(out)
        bridge.throwIfError(fr, "查询剩余空间失败")
        return out[0]
    }

    override fun sync() {
        checkActive()
        val fr = bridge.callSync()
        bridge.throwIfError(fr, "同步底层存储缓存失败")
    }

    override fun copyFileStreaming(
        srcPath: String,
        dstTmpPath: String,
        dstFinalPath: String,
        verifyJpeg: Boolean,
        callback: FatFsStreamCopyCallback?
    ): FatFsStreamCopyResult {
        checkActive()
        val normSrc = normalizePath(srcPath)
        val normTmp = normalizePath(dstTmpPath)
        val normFinal = normalizePath(dstFinalPath)
        val outCopied = LongArray(1)
        val fr = bridge.callCopyFileStream(normSrc, normTmp, normFinal, verifyJpeg, callback, outCopied)
        if (fr == FatFsNativeBridge.FR_CANCELLED) {
            return FatFsStreamCopyResult(bytesCopied = outCopied[0], cancelled = true)
        }
        bridge.throwIfError(fr, "流式复制文件失败 ($normSrc -> $normFinal)")
        return FatFsStreamCopyResult(bytesCopied = outCopied[0], cancelled = false)
    }
}

/**
 * Thread-safe Kotlin bridge to `libcardpick_fatfs.so` (ChaN FatFs R0.16).
 *
 * Enforces short-lived mount transactions: FatFs is NEVER kept mounted during idle photo browsing.
 */
object FatFsNativeBridge {

    const val FR_OK = 0
    const val FR_DISK_ERR = 1
    const val FR_INT_ERR = 2
    const val FR_NOT_READY = 3
    const val FR_NO_FILE = 4
    const val FR_NO_PATH = 5
    const val FR_INVALID_NAME = 6
    const val FR_DENIED = 7
    const val FR_EXIST = 8
    const val FR_INVALID_OBJECT = 9
    const val FR_WRITE_PROTECTED = 10
    const val FR_INVALID_DRIVE = 11
    const val FR_NOT_ENABLED = 12
    const val FR_NO_FILESYSTEM = 13
    const val FR_MKFS_ABORTED = 14
    const val FR_TIMEOUT = 15
    const val FR_LOCKED = 16
    const val FR_NOT_ENOUGH_CORE = 17
    const val FR_TOO_MANY_OPEN_FILES = 18
    const val FR_INVALID_PARAMETER = 19

    const val FR_CANCELLED = 100
    const val FR_CORRUPT_JPEG = 101
    const val FR_SIZE_MISMATCH = 102
    const val FR_DISK_FULL = 103

    const val AM_RDO = 0x01

    private val loadLock = Any()
    private val volumeLock = ReentrantLock()

    @Volatile
    private var loaded = false

    @Volatile
    private var loadError: Throwable? = null

    fun ensureLoaded() {
        if (loaded) return
        synchronized(loadLock) {
            if (loaded) return
            try {
                System.loadLibrary("cardpick_fatfs")
                loaded = true
                loadError = null
            } catch (t: Throwable) {
                loadError = t
                throw t
            }
        }
    }

    /**
     * Explicit library path loader used by the desktop Linux Docker verification suite (`fs-write-gate`).
     */
    fun loadFromPath(absoluteLibraryPath: String) {
        synchronized(loadLock) {
            if (loaded) return
            System.load(absoluteLibraryPath)
            loaded = true
            loadError = null
        }
    }

    fun isAvailable(): Boolean {
        if (loaded) return true
        return runCatching {
            ensureLoaded()
            true
        }.getOrDefault(false)
    }

    fun describeFresult(code: Int): String = when (code) {
        FR_OK -> AppStrings.get(R.string.fatfs_ok, "成功")
        FR_DISK_ERR -> AppStrings.get(R.string.fatfs_disk_err, "存储卡读写异常，请重新插拔")
        FR_INT_ERR -> AppStrings.get(R.string.fatfs_int_err, "文件系统一致性校验失败")
        FR_NOT_READY -> AppStrings.get(R.string.fatfs_not_ready, "存储卡未就绪")
        FR_NO_FILE -> AppStrings.get(R.string.fatfs_no_file, "文件不存在")
        FR_NO_PATH -> AppStrings.get(R.string.fatfs_no_path, "目录不存在")
        FR_INVALID_NAME -> AppStrings.get(R.string.fatfs_invalid_name, "文件名或路径不合法")
        FR_DENIED -> AppStrings.get(R.string.fatfs_denied, "无法写入，请检查卡空间或写保护开关")
        FR_EXIST -> AppStrings.get(R.string.fatfs_exist, "目标文件或目录已存在")
        FR_INVALID_OBJECT -> AppStrings.get(R.string.fatfs_invalid_object, "文件句柄无效")
        FR_WRITE_PROTECTED -> AppStrings.get(R.string.fatfs_write_protected, "SD 卡处于写保护状态")
        FR_NO_FILESYSTEM -> AppStrings.get(R.string.fatfs_no_fs, "未检测到有效的 exFAT/FAT32 分区")
        FR_TIMEOUT -> AppStrings.get(R.string.fatfs_timeout, "存储操作超时")
        FR_LOCKED -> AppStrings.get(R.string.fatfs_locked, "文件被占用")
        FR_NOT_ENOUGH_CORE -> AppStrings.get(R.string.fatfs_no_mem, "内存不足")
        FR_CANCELLED -> AppStrings.get(R.string.fatfs_cancelled, "操作已取消")
        FR_CORRUPT_JPEG -> AppStrings.get(R.string.fatfs_corrupt_jpeg, "JPEG 文件头尾校验失败")
        FR_SIZE_MISMATCH -> AppStrings.get(R.string.fatfs_size_mismatch, "复制字节数与源文件不一致")
        FR_DISK_FULL -> AppStrings.get(R.string.fatfs_disk_full, "SD 卡剩余空间不足")
        else -> AppStrings.get(R.string.fatfs_unknown, "存储异常 (%1\$d)", code)
    }

    internal fun throwIfError(fr: Int, contextMessage: String) {
        if (fr == FR_OK) return
        if (fr == FR_WRITE_PROTECTED) {
            throw UsbWriteProtectedException("$contextMessage：${describeFresult(fr)}")
        }
        throw FatFsException(fr, "$contextMessage：${describeFresult(fr)}")
    }

    /**
     * Mounts [blockDevice] (must be a [PartitionWindowBlockDevice] in production) into FatFs,
     * executes [block], and guarantees unmount + cache sync in `finally`.
     */
    fun <T> withMountedVolume(
        blockDevice: WritableRawBlockDevice,
        precheckedWriteProtected: Boolean? = null,
        block: (FatFsVolumeHandle) -> T
    ): T {
        ensureLoaded()
        return volumeLock.withLock {
            val callbacks = object : FatFsDiskCallbacks {
                override fun getSectorSize(): Int = blockDevice.blockSize
                override fun getSectorCount(): Long = blockDevice.blockCount
                override fun isWriteProtected(): Boolean = precheckedWriteProtected ?: blockDevice.queryWriteProtected()
                override fun readSectors(lba: Long, count: Int, dest: ByteArray): Boolean =
                    blockDevice.readSectorsVerified(lba, count, dest, 0)
                override fun writeSectors(lba: Long, count: Int, src: ByteArray): Boolean =
                    blockDevice.writeSectorsVerified(lba, count, src, 0)
                override fun sync(): Boolean = blockDevice.flushCache()
            }

            val mountRes = nativeMount(callbacks)
            throwIfError(mountRes, "FatFs 挂载分区失败")
            val handle = FatFsVolumeHandle(this)
            var primaryError: Throwable? = null
            try {
                block(handle)
            } catch (t: Throwable) {
                primaryError = t
                throw t
            } finally {
                handle.invalidate()
                val unmountErr = runCatching {
                    val um = nativeUnmount()
                    if (um != FR_OK) {
                        throwIfError(um, "FatFs 卸载同步失败")
                    }
                }.exceptionOrNull()
                if (primaryError == null && unmountErr != null) {
                    throw unmountErr
                }
            }
        }
    }

    internal fun callStat(path: String, outMeta: LongArray): Int =
        nativeStat(path.toByteArray(Charsets.UTF_8), outMeta)
    internal fun callListDir(path: String, outResult: IntArray): Array<ByteArray>? =
        nativeListDir(path.toByteArray(Charsets.UTF_8), outResult)
    internal fun callMkdir(path: String): Int =
        nativeMkdir(path.toByteArray(Charsets.UTF_8))
    internal fun callReadFile(path: String, maxBytes: Int, outResult: IntArray): ByteArray? =
        nativeReadFile(path.toByteArray(Charsets.UTF_8), maxBytes, outResult)
    internal fun callWriteFile(path: String, data: ByteArray): Int =
        nativeWriteFile(path.toByteArray(Charsets.UTF_8), data)
    internal fun callUnlink(path: String): Int =
        nativeUnlink(path.toByteArray(Charsets.UTF_8))
    internal fun callRename(oldPath: String, newPath: String): Int =
        nativeRename(oldPath.toByteArray(Charsets.UTF_8), newPath.toByteArray(Charsets.UTF_8))
    internal fun callChmod(path: String, attr: Int, mask: Int): Int =
        nativeChmod(path.toByteArray(Charsets.UTF_8), attr, mask)
    internal fun callGetFreeBytes(outBytes: LongArray): Int = nativeGetFreeBytes(outBytes)
    internal fun callSync(): Int = nativeSync()
    internal fun callCopyFileStream(
        srcPath: String,
        dstTmpPath: String,
        dstFinalPath: String,
        verifyJpeg: Boolean,
        callback: FatFsStreamCopyCallback?,
        outBytesCopied: LongArray
    ): Int = nativeCopyFileStream(
        srcPath.toByteArray(Charsets.UTF_8),
        dstTmpPath.toByteArray(Charsets.UTF_8),
        dstFinalPath.toByteArray(Charsets.UTF_8),
        verifyJpeg,
        callback,
        outBytesCopied
    )

    // MUST be private (NOT internal) so Kotlin never appends module-name mangling ($app_debug / $main) to JNI symbols!
    private external fun nativeMount(callbacks: FatFsDiskCallbacks): Int
    private external fun nativeUnmount(): Int
    private external fun nativeStat(pathUtf8: ByteArray, outMeta: LongArray): Int
    private external fun nativeListDir(pathUtf8: ByteArray, outResult: IntArray): Array<ByteArray>?
    private external fun nativeMkdir(pathUtf8: ByteArray): Int
    private external fun nativeReadFile(pathUtf8: ByteArray, maxBytes: Int, outResult: IntArray): ByteArray?
    private external fun nativeWriteFile(pathUtf8: ByteArray, data: ByteArray): Int
    private external fun nativeUnlink(pathUtf8: ByteArray): Int
    private external fun nativeRename(oldPathUtf8: ByteArray, newPathUtf8: ByteArray): Int
    private external fun nativeChmod(pathUtf8: ByteArray, attr: Int, mask: Int): Int
    private external fun nativeGetFreeBytes(outBytes: LongArray): Int
    private external fun nativeSync(): Int
    private external fun nativeCopyFileStream(
        srcPathUtf8: ByteArray,
        dstTmpPathUtf8: ByteArray,
        dstFinalPathUtf8: ByteArray,
        verifyJpeg: Boolean,
        callback: FatFsStreamCopyCallback?,
        outBytesCopied: LongArray
    ): Int
}
