package com.cardpick.app.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

/**
 * Production Android coordinator for short-lived direct USB write transactions over ChaN FatFs.
 *
 * Guarantees:
 * - Mutual exclusion against all OTG thumbnail/preview/import reads via [OtgThumbnailLoader.withHighPriorityOtg]
 *   + [UsbDirectDriveManager.ioMutex].
 * - Strict partition LBA fencing via [PartitionWindowBlockDevice].
 * - Zero idle residency: FatFs is mounted only for the duration of [withWriteTransaction] and
 *   unmounted + synced in `finally`.
 * - Seamless in-place refresh of [UsbDirectSession.fileSystem] and `nodesByRelPath` while keeping
 *   `sessionId` intact so UI `usbdirect://` URIs never flicker or break.
 */
object UsbDirectWriteEngine {

    private const val TAG = "UsbDirectWriteEngine"

    private val transactionCount = AtomicLong(0L)
    private val lastTxDurationMs = AtomicLong(0L)
    private val totalRecoveredArtifacts = AtomicLong(0L)

    fun isNativeEngineAvailable(): Boolean = FatFsNativeBridge.isAvailable()

    fun shouldUseDirectWrite(session: UsbDirectSession?, mode: UsbDirectWriteMode): Boolean {
        if (session == null || session.blockDevice.isClosed) return false
        if (session.blockDevice.is32BitLbaSaturated) return false
        if (!mode.allowsDirectWrite(session.blockDevice.isUsb2Connection)) return false
        return isNativeEngineAvailable()
    }

    fun describeStats(): String {
        val tx = transactionCount.get()
        val lastMs = lastTxDurationMs.get()
        val rec = totalRecoveredArtifacts.get()
        return "直写事务=$tx 最近耗时=${lastMs}ms 异常恢复=$rec"
    }

    /**
     * Executes a short-lived direct write transaction on [session] with full LBA fencing,
     * pre-flight write-protect check, automatic FatFs unmount, and in-place read-engine refresh.
     *
     * Set [acquireOtgPermit] to `false` ONLY when the caller already holds
     * [OtgThumbnailLoader.withHighPriorityOtg] to avoid non-reentrant semaphore deadlock.
     */
    suspend fun <T> withWriteTransaction(
        session: UsbDirectSession,
        tag: String = "write",
        runStandardRecovery: Boolean = false,
        acquireOtgPermit: Boolean = true,
        dirtyParentDirs: Set<String>? = null,
        block: (FatFsVolumeHandle) -> T
    ): T {
        val body: suspend () -> T = {
            UsbDirectDriveManager.ioMutex.withLock {
                withContext(Dispatchers.IO) {
                    if (session.blockDevice.isClosed) {
                        throw IOException("USB 直驱会话已关闭")
                    }
                    if (session.blockDevice.is32BitLbaSaturated) {
                        throw IOException("不支持超过 2TB 的存储设备进行直连写入")
                    }
                    if (!FatFsNativeBridge.isAvailable()) {
                        throw IOException("FatFs 原生直写引擎未加载")
                    }

                    val t0 = System.nanoTime()
                    val fs = session.fileSystem
                    val window = PartitionWindowBlockDevice(
                        delegate = session.blockDevice,
                        partitionStartLba = fs.partitionStartLba,
                        partitionSectorCount = fs.partitionSectorCount
                    )

                    if (window.queryWriteProtected()) {
                        throw UsbWriteProtectedException("SD 卡已开启物理写保护开关，无法写入")
                    }

                    val batchesBefore = session.blockDevice.writeBatchCount
                    val bytesBefore = session.blockDevice.writeBytesTotal
                    val disambigBefore = session.blockDevice.writeReadDisambigCount
                    val retryBefore = session.blockDevice.writeVerifyRetryCount

                    var touchedDisk = false
                    try {
                        val result = FatFsNativeBridge.withMountedVolume(
                            blockDevice = window,
                            precheckedWriteProtected = false
                        ) { vol ->
                            touchedDisk = true
                            if (runStandardRecovery) {
                                val rep = FatFsAtomicOperations.recoverStandardCardDirs(vol)
                                if (rep.totalActions > 0) {
                                    totalRecoveredArtifacts.addAndGet(rep.totalActions.toLong())
                                    OtgDiagnostics.log(
                                        "USB-WRITE",
                                        "启动自愈: 恢复备份=${rep.restoredBackups} 清理旧备份=${rep.cleanedBackups} 清理残余临时=${rep.cleanedTemps}"
                                    )
                                }
                            }
                            block(vol)
                        }
                        val ms = (System.nanoTime() - t0) / 1_000_000L
                        transactionCount.incrementAndGet()
                        lastTxDurationMs.set(ms)

                        val dBatches = session.blockDevice.writeBatchCount - batchesBefore
                        val dBytes = session.blockDevice.writeBytesTotal - bytesBefore
                        val dDisambig = session.blockDevice.writeReadDisambigCount - disambigBefore
                        val dRetries = session.blockDevice.writeVerifyRetryCount - retryBefore
                        val summary = "直写[$tag] 成功 ${ms}ms 写入=${dBytes / 1024}KB($dBatches 批) 读消歧=$dDisambig 重写=$dRetries"
                        Log.i(TAG, summary)
                        OtgDiagnostics.log("USB-WRITE", summary)
                        result
                    } catch (t: Throwable) {
                        val ms = (System.nanoTime() - t0) / 1_000_000L
                        Log.w(TAG, "Direct write [$tag] failed in ${ms}ms: ${t.message}", t)
                        OtgDiagnostics.log("USB-WRITE", "直写[$tag] 失败 ${ms}ms: ${t.message ?: t.javaClass.simpleName}")
                        throw t
                    } finally {
                        if (touchedDisk && !session.blockDevice.isClosed) {
                            val refreshed = UsbDirectDriveManager.remountFileSystemInPlace(session, dirtyParentDirs)
                            if (!refreshed) {
                                Log.w(TAG, "Post-write in-place FS remount failed for session #${session.sessionId}")
                                OtgDiagnostics.log("USB-WRITE", "直写后只读缓存重挂载失败 session=#${session.sessionId}")
                            }
                        }
                    }
                }
            }
        }
        return if (acquireOtgPermit) {
            OtgThumbnailLoader.withHighPriorityOtg { body() }
        } else {
            body()
        }
    }
}
