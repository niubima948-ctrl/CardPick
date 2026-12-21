package com.cardpick.app.data

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.annotation.StringRes
import com.cardpick.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.random.Random

enum class OtgHealthMode(val id: String, @StringRes val labelRes: Int, private val fallbackLabel: String) {
    QUICK("quick", R.string.otg_health_mode_quick, "快速检测"),
    DEEP("deep", R.string.otg_health_mode_deep, "深度检测");

    val label: String get() = AppStrings.get(labelRes, fallbackLabel)

    companion object {
        fun fromId(id: String?): OtgHealthMode = entries.firstOrNull { it.id == id } ?: QUICK
    }
}

enum class OtgHealthLevel(val id: String, @StringRes val shortLabelRes: Int, private val fallbackShortLabel: String) {
    SEVERE("severe", R.string.otg_health_level_severe, "存在异常"),
    MILD("mild", R.string.otg_health_level_mild, "有明显卡顿"),
    QUICK_PASS("quick_pass", R.string.otg_health_level_quick_pass, "暂未发现问题"),
    GOOD("good", R.string.otg_health_level_good, "状态良好"),
    NO_PERMISSION("no_permission", R.string.otg_health_level_no_perm, "未授权限"),
    NO_DEVICE("no_device", R.string.otg_health_level_no_device, "未连接读卡器"),
    NO_SAMPLE("no_sample", R.string.otg_health_level_no_sample, "无测试样本");

    val shortLabel: String get() = AppStrings.get(shortLabelRes, fallbackShortLabel)

    companion object {
        fun fromId(id: String?): OtgHealthLevel? = entries.firstOrNull { it.id == id }
    }
}

data class OtgHealthMetrics(
    val usbPresent: Boolean,
    val usbVidPid: String?,
    val isUsb3: Boolean,
    val hasAllFilesAccess: Boolean,
    val mountLatencyMs: Long?,
    val volumeState: String?,
    val dcimListable: Boolean,
    val canWrite: Boolean,
    val bytesRead: Long,
    val avgMBps: Double,
    val stallCount: Int,
    val ioErrorsAfterRetry: Int,
    val zeroRunHits: Int,
    val vanishedDuringRead: Boolean,
    val mode: OtgHealthMode
)

data class OtgHealthVerdict(
    val level: OtgHealthLevel,
    val reasons: List<String>,
    val metrics: OtgHealthMetrics? = null
)

data class OtgHealthRecord(
    val timestampMs: Long,
    val usbVidPid: String?,
    val mode: OtgHealthMode,
    val level: OtgHealthLevel
) {
    fun formatSummary(): String {
        val dateStr = SimpleDateFormat("M/d", Locale.getDefault()).format(Date(timestampMs))
        return AppStrings.get(R.string.otg_health_last_summary, "上次：${level.shortLabel} · $dateStr", level.shortLabel, dateStr)
    }

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("ts", timestampMs)
        put("vidPid", usbVidPid ?: "")
        put("mode", mode.id)
        put("level", level.id)
    }

    companion object {
        fun fromJsonObject(obj: JSONObject): OtgHealthRecord? {
            val ts = obj.optLong("ts", 0L)
            if (ts <= 0L) return null
            val level = OtgHealthLevel.fromId(obj.optString("level", "")) ?: return null
            val mode = OtgHealthMode.fromId(obj.optString("mode", ""))
            val vidPid = obj.optString("vidPid", "").takeIf { it.isNotBlank() }
            return OtgHealthRecord(
                timestampMs = ts,
                usbVidPid = vidPid,
                mode = mode,
                level = level
            )
        }
    }
}

/**
 * Pure classification function for system OTG health check metrics.
 * Enforces strict thresholds tailored to real-world Android FUSE/USB3 bridge failure modes:
 * - Only [OtgHealthMode.DEEP] can award [OtgHealthLevel.GOOD].
 * - Any mount timeout (> 4.5s), unmountable/nofs volume, mid-read vanish, unrecovered I/O error,
 *   or JPEG entropy silent zero-run immediately classifies as [OtgHealthLevel.SEVERE].
 */
fun classifyOtgHealth(m: OtgHealthMetrics): OtgHealthVerdict {
    if (!m.usbPresent) {
        return OtgHealthVerdict(
            level = OtgHealthLevel.NO_DEVICE,
            reasons = listOf(AppStrings.get(R.string.otg_reason_no_device, "未检测到已连接的 USB 读卡器或相机")),
            metrics = m
        )
    }
    if (!m.hasAllFilesAccess) {
        return OtgHealthVerdict(
            level = OtgHealthLevel.NO_PERMISSION,
            reasons = listOf(AppStrings.get(R.string.otg_reason_no_perm, "尚未授予全部文件访问权限，请先在系统设置中开启")),
            metrics = m
        )
    }

    val severeReasons = mutableListOf<String>()
    val stateLower = m.volumeState?.lowercase(Locale.US)
    if (stateLower == Environment.MEDIA_UNMOUNTABLE || stateLower == "nofs") {
        severeReasons.add(AppStrings.get(R.string.otg_reason_unsupported_fs, "系统无法识别该卡的文件系统，常见于不支持 exFAT"))
    }
    if (m.mountLatencyMs == null || m.mountLatencyMs > 4_500L) {
        severeReasons.add(AppStrings.get(R.string.otg_reason_mount_timeout, "系统挂载超时（超过 4.5 秒未就绪）"))
    }
    if (!m.dcimListable && severeReasons.isEmpty()) {
        severeReasons.add(AppStrings.get(R.string.otg_reason_unreadable_dir, "无法读取存储卡照片目录"))
    }
    if (m.vanishedDuringRead) {
        severeReasons.add(AppStrings.get(R.string.otg_reason_dropped, "读取过程中存储卷掉盘或目录变空"))
    }
    if (m.ioErrorsAfterRetry >= 1) {
        severeReasons.add(AppStrings.get(R.string.otg_reason_io_errors, "读取出现 ${m.ioErrorsAfterRetry} 次不可恢复 I/O 错误", m.ioErrorsAfterRetry))
    }
    if (m.zeroRunHits >= 1) {
        severeReasons.add(AppStrings.get(R.string.otg_reason_zero_hits, "检测到 ${m.zeroRunHits} 处 JPEG 静默全零坏块", m.zeroRunHits))
    }
    if (severeReasons.isNotEmpty()) {
        return OtgHealthVerdict(
            level = OtgHealthLevel.SEVERE,
            reasons = severeReasons,
            metrics = m
        )
    }

    if (m.bytesRead <= 0L) {
        return OtgHealthVerdict(
            level = OtgHealthLevel.NO_SAMPLE,
            reasons = listOf(AppStrings.get(R.string.otg_reason_no_samples, "卡内未找到可用于测速的照片文件")),
            metrics = m
        )
    }

    val mildReasons = mutableListOf<String>()
    if (m.stallCount >= 2) {
        mildReasons.add(AppStrings.get(R.string.otg_reason_stalls, "读取过程中出现 ${m.stallCount} 次明显卡顿（单次超过 1.5 秒）", m.stallCount))
    }
    val speedFloor = if (m.isUsb3) 5.0 else 3.0
    if (m.avgMBps < speedFloor) {
        val busLabel = if (m.isUsb3) "USB 3.0" else "USB 2.0"
        val speedFormatted = String.format(Locale.US, "%.1f", m.avgMBps)
        mildReasons.add(AppStrings.get(R.string.otg_reason_low_speed, "$busLabel 平均读取速率偏低（$speedFormatted MB/s）", busLabel, speedFormatted))
    }
    if (mildReasons.isNotEmpty()) {
        return OtgHealthVerdict(
            level = OtgHealthLevel.MILD,
            reasons = mildReasons,
            metrics = m
        )
    }

    val speedStr = String.format(Locale.US, "%.1f", m.avgMBps)
    val mbStr = String.format(Locale.US, "%.0f", m.bytesRead / (1024.0 * 1024.0))
    return if (m.mode == OtgHealthMode.DEEP) {
        OtgHealthVerdict(
            level = OtgHealthLevel.GOOD,
            reasons = listOf(AppStrings.get(R.string.otg_reason_deep_ok, "深度检测完成，累计读取 ${mbStr} MB（平均 ${speedStr} MB/s），全程零错误", mbStr, speedStr)),
            metrics = m
        )
    } else {
        OtgHealthVerdict(
            level = OtgHealthLevel.QUICK_PASS,
            reasons = listOf(AppStrings.get(R.string.otg_reason_quick_ok, "快速检测完成，累计读取 ${mbStr} MB（平均 ${speedStr} MB/s），暂未发现异常", mbStr, speedStr)),
            metrics = m
        )
    }
}

/**
 * Strictly READ-ONLY system OTG stability & data-integrity health checker.
 * Evaluates Android's built-in kernel/FUSE storage stack (`file://`) across:
 * - Stage 1 (<= 5s): USB bridge detection, All Files Access check, OS mount latency & volume state
 * - Stage 2: Quick (~20s, 120MB seq + 30x256KB rand) or Deep (~4min, >=600MB alternating seq/rand +
 *   30s directory liveness checks) with JPEG entropy silent-zero-run detection.
 */
object SystemOtgHealthChecker {

    private const val MOUNT_TIMEOUT_MS = 4_500L
    private const val SEQ_CHUNK_BYTES = 64 * 1024
    private const val RAND_CHUNK_BYTES = 256 * 1024
    private const val STALL_THRESHOLD_MS = 1_500L

    private const val QUICK_SEQ_TARGET_BYTES = 120L * 1024L * 1024L
    private const val QUICK_RAND_OPS = 30

    private const val DEEP_DURATION_MS = 240_000L
    private const val DEEP_TARGET_BYTES = 600L * 1024L * 1024L
    private const val DEEP_SEQ_SLICE_BYTES = 32L * 1024L * 1024L
    private const val DEEP_RAND_SLICE_OPS = 15
    private const val DEEP_LIVENESS_INTERVAL_MS = 30_000L

    private const val MIN_SAMPLE_BYTES = 64L * 1024L
    private val RAW_EXTS = setOf("arw", "cr2", "cr3", "nef", "raf", "orf", "rw2", "dng", "srf", "sr2")

    private data class MountProbeResult(
        val card: DetectedCard?,
        val mountLatencyMs: Long?,
        val volumeState: String?
    )

    private data class SampleFile(
        val file: File,
        val sizeBytes: Long,
        val isJpg: Boolean,
        val isRaw: Boolean,
        val isCached: Boolean
    )

    suspend fun runCheck(
        context: Context,
        repo: PhotoRepository,
        mode: OtgHealthMode,
        onProgress: (stage: String, percent: Int, label: String) -> Unit
    ): OtgHealthVerdict = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val ctx = currentCoroutineContext()

        suspend fun emitProgress(stage: String, percent: Int, label: String) {
            withContext(Dispatchers.Main) {
                onProgress(stage, percent.coerceIn(0, 100), label)
            }
        }

        emitProgress("mount", 2, AppStrings.get(R.string.otg_step_detecting, "正在识别 USB 读卡器…"))
        ctx.ensureActive()

        val usbTarget = UsbDirectDriveManager.findConnectedDevice(appCtx)
        if (usbTarget == null) {
            return@withContext classifyOtgHealth(
                OtgHealthMetrics(
                    usbPresent = false,
                    usbVidPid = null,
                    isUsb3 = false,
                    hasAllFilesAccess = repo.hasAllFilesAccess(),
                    mountLatencyMs = null,
                    volumeState = null,
                    dcimListable = false,
                    canWrite = false,
                    bytesRead = 0L,
                    avgMBps = 0.0,
                    stallCount = 0,
                    ioErrorsAfterRetry = 0,
                    zeroRunHits = 0,
                    vanishedDuringRead = false,
                    mode = mode
                )
            )
        }

        val vidPid = String.format(
            Locale.US,
            "0x%04X:0x%04X",
            usbTarget.device.vendorId,
            usbTarget.device.productId
        )
        val isUsb3 = usbTarget.epIn.maxPacketSize >= 1024 || usbTarget.epOut.maxPacketSize >= 1024

        val hasAccess = repo.hasAllFilesAccess()
        if (!hasAccess) {
            return@withContext classifyOtgHealth(
                OtgHealthMetrics(
                    usbPresent = true,
                    usbVidPid = vidPid,
                    isUsb3 = isUsb3,
                    hasAllFilesAccess = false,
                    mountLatencyMs = null,
                    volumeState = null,
                    dcimListable = false,
                    canWrite = false,
                    bytesRead = 0L,
                    avgMBps = 0.0,
                    stallCount = 0,
                    ioErrorsAfterRetry = 0,
                    zeroRunHits = 0,
                    vanishedDuringRead = false,
                    mode = mode
                )
            )
        }

        emitProgress("mount", 8, AppStrings.get(R.string.otg_step_mounting, "正在等待系统挂载存储卡…"))
        val mountProbe = waitForSystemMount(appCtx, repo, MOUNT_TIMEOUT_MS)
        ctx.ensureActive()

        val card = mountProbe.card
        val volumeState = mountProbe.volumeState
        val stateLower = volumeState?.lowercase(Locale.US)
        if (card == null || stateLower == Environment.MEDIA_UNMOUNTABLE || stateLower == "nofs") {
            return@withContext classifyOtgHealth(
                OtgHealthMetrics(
                    usbPresent = true,
                    usbVidPid = vidPid,
                    isUsb3 = isUsb3,
                    hasAllFilesAccess = true,
                    mountLatencyMs = mountProbe.mountLatencyMs,
                    volumeState = volumeState,
                    dcimListable = false,
                    canWrite = false,
                    bytesRead = 0L,
                    avgMBps = 0.0,
                    stallCount = 0,
                    ioErrorsAfterRetry = 0,
                    zeroRunHits = 0,
                    vanishedDuringRead = false,
                    mode = mode
                )
            )
        }

        val dcimEntries = runCatching { card.scanDir.listFiles() }.getOrNull()
        val dcimListable = dcimEntries != null
        val canWrite = runCatching { card.rootDir.canWrite() }.getOrDefault(false)
        if (!dcimListable) {
            return@withContext classifyOtgHealth(
                OtgHealthMetrics(
                    usbPresent = true,
                    usbVidPid = vidPid,
                    isUsb3 = isUsb3,
                    hasAllFilesAccess = true,
                    mountLatencyMs = mountProbe.mountLatencyMs,
                    volumeState = volumeState ?: Environment.MEDIA_MOUNTED,
                    dcimListable = false,
                    canWrite = canWrite,
                    bytesRead = 0L,
                    avgMBps = 0.0,
                    stallCount = 0,
                    ioErrorsAfterRetry = 0,
                    zeroRunHits = 0,
                    vanishedDuringRead = false,
                    mode = mode
                )
            )
        }

        emitProgress("sample", 14, AppStrings.get(R.string.otg_step_sampling, "正在筛选未缓存照片样本…"))

        var totalBytesRead = 0L
        var totalIoNanos = 0L
        var stallCount = 0
        var ioErrorsAfterRetry = 0
        var zeroRunHits = 0
        var vanishedDuringRead = false

        OtgThumbnailLoader.withHighPriorityOtg {
            val samples = collectSamples(appCtx, card.scanDir)
            if (samples.isEmpty()) {
                return@withHighPriorityOtg
            }

            val seqBuf = ByteArray(SEQ_CHUNK_BYTES)
            val randBuf = ByteArray(RAND_CHUNK_BYTES)
            val rng = Random(SystemClock.elapsedRealtime())

            suspend fun readSequentialTarget(
                playlist: List<SampleFile>,
                targetBytes: Long,
                startIndex: Int,
                deadlineMs: Long?,
                onChunkDone: suspend (bytesSoFar: Long) -> Unit
            ): Int {
                var idx = startIndex
                var phaseBytes = 0L
                while (phaseBytes < targetBytes && !vanishedDuringRead) {
                    ctx.ensureActive()
                    if (deadlineMs != null && SystemClock.elapsedRealtime() >= deadlineMs) break
                    val sample = playlist[idx % playlist.size]
                    idx++
                    if (!sample.file.exists() || !sample.file.canRead()) {
                        vanishedDuringRead = true
                        break
                    }
                    try {
                        RandomAccessFile(sample.file, "r").use { raf ->
                            val fileLen = raf.length()
                            if (fileLen <= 0L) return@use
                            val sosStart = if (sample.isJpg) {
                                locateJpegSosOffset(raf, fileLen)
                            } else {
                                -1
                            }
                            val zeroScanner = if (sample.isJpg && sosStart >= 0) {
                                OtgIoEngine.JpegEntropyZeroRunScanner(OtgIoEngine.DEFAULT_ZERO_RUN_THRESHOLD)
                            } else {
                                null
                            }

                            var offset = 0L
                            while (offset < fileLen && phaseBytes < targetBytes && !vanishedDuringRead) {
                                ctx.ensureActive()
                                if (deadlineMs != null && SystemClock.elapsedRealtime() >= deadlineMs) break
                                val want = minOf(SEQ_CHUNK_BYTES.toLong(), fileLen - offset).toInt()
                                val n = readChunkWithRetry(
                                    raf = raf,
                                    offset = offset,
                                    buf = seqBuf,
                                    count = want,
                                    onStall = { stallCount++ },
                                    onIoNanos = { totalIoNanos += it }
                                )
                                if (n == -2) {
                                    ioErrorsAfterRetry++
                                    break
                                }
                                if (n <= 0) break

                                if (zeroScanner != null && !zeroScanner.reachedEoi) {
                                    val chunkEnd = offset + n
                                    if (chunkEnd > sosStart) {
                                        val feedStart = (sosStart - offset).coerceAtLeast(0L).toInt()
                                        val feedLen = n - feedStart
                                        if (feedLen > 0) {
                                            zeroScanner.feed(seqBuf, feedStart, feedLen)
                                        }
                                    }
                                }

                                offset += n
                                phaseBytes += n
                                totalBytesRead += n
                                onChunkDone(phaseBytes)
                            }
                            if (zeroScanner != null && zeroScanner.hitCount > 0) {
                                zeroRunHits += zeroScanner.hitCount
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: IOException) {
                        ioErrorsAfterRetry++
                    }
                }
                return idx
            }

            suspend fun runRandomBatch(
                playlist: List<SampleFile>,
                opCount: Int,
                deadlineMs: Long?,
                onOpDone: suspend (doneOps: Int) -> Unit
            ) {
                for (op in 1..opCount) {
                    ctx.ensureActive()
                    if (vanishedDuringRead) break
                    if (deadlineMs != null && SystemClock.elapsedRealtime() >= deadlineMs) break
                    val sample = playlist[rng.nextInt(playlist.size)]
                    if (!sample.file.exists() || !sample.file.canRead()) {
                        vanishedDuringRead = true
                        break
                    }
                    try {
                        RandomAccessFile(sample.file, "r").use { raf ->
                            val fileLen = raf.length()
                            if (fileLen <= 0L) return@use
                            val maxOffset = (fileLen - RAND_CHUNK_BYTES).coerceAtLeast(0L)
                            val alignedOffset = if (maxOffset > 4096L) {
                                (rng.nextLong(maxOffset) / 4096L) * 4096L
                            } else {
                                0L
                            }
                            val want = minOf(RAND_CHUNK_BYTES.toLong(), fileLen - alignedOffset).toInt()
                            val n = readChunkWithRetry(
                                raf = raf,
                                offset = alignedOffset,
                                buf = randBuf,
                                count = want,
                                onStall = { stallCount++ },
                                onIoNanos = { totalIoNanos += it }
                            )
                            if (n == -2) {
                                ioErrorsAfterRetry++
                            } else if (n > 0) {
                                totalBytesRead += n
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: IOException) {
                        ioErrorsAfterRetry++
                    }
                    onOpDone(op)
                }
            }

            if (mode == OtgHealthMode.QUICK) {
                // Quick mode (~20s): 120MB sequential (RAW + JPG mix) + 30x256KB random + re-list DCIM
                var lastPct = 15
                readSequentialTarget(
                    playlist = samples,
                    targetBytes = QUICK_SEQ_TARGET_BYTES,
                    startIndex = 0,
                    deadlineMs = null
                ) { seqBytes ->
                    val pct = 15 + ((seqBytes * 60L) / QUICK_SEQ_TARGET_BYTES).toInt().coerceIn(0, 60)
                    if (pct >= lastPct + 2) {
                        lastPct = pct
                        val mb = (seqBytes / (1024 * 1024)).toInt()
                        emitProgress("seq", pct, AppStrings.get(R.string.otg_step_seq, "顺序读取校验中（$mb / 120 MB）…", mb))
                    }
                }

                if (!vanishedDuringRead) {
                    emitProgress("rand", 76, AppStrings.get(R.string.otg_step_rand_start, "随机寻道读取测试中…"))
                    runRandomBatch(
                        playlist = samples,
                        opCount = QUICK_RAND_OPS,
                        deadlineMs = null
                    ) { op ->
                        val pct = 76 + ((op * 19) / QUICK_RAND_OPS).coerceIn(0, 19)
                        if (op % 5 == 0 || op == QUICK_RAND_OPS) {
                            emitProgress("rand", pct, AppStrings.get(R.string.otg_step_rand, "随机寻道读取中（$op / $QUICK_RAND_OPS）…", op, QUICK_RAND_OPS))
                        }
                    }
                }

                if (!vanishedDuringRead) {
                    emitProgress("verify", 96, AppStrings.get(R.string.otg_step_verify, "正在复核存储卷与目录状态…"))
                    if (!checkVolumeStillAlive(repo, card)) {
                        vanishedDuringRead = true
                    }
                }
            } else {
                // Deep mode (~4min): 240s alternating sequential + random reads, >=600MB target,
                // periodic 30s directory liveness check to expose 3-minute FUSE drops & bus resets.
                val startMs = SystemClock.elapsedRealtime()
                val deadlineMs = startMs + DEEP_DURATION_MS
                val hardDeadlineMs = deadlineMs + 30_000L
                var nextLivenessCheckMs = startMs + DEEP_LIVENESS_INTERVAL_MS
                var seqCursor = 0
                var lastProgressMs = 0L

                while (!vanishedDuringRead) {
                    ctx.ensureActive()
                    val now = SystemClock.elapsedRealtime()
                    if (now >= deadlineMs && (totalBytesRead >= DEEP_TARGET_BYTES || now >= hardDeadlineMs)) break

                    seqCursor = readSequentialTarget(
                        playlist = samples,
                        targetBytes = DEEP_SEQ_SLICE_BYTES,
                        startIndex = seqCursor,
                        deadlineMs = if (totalBytesRead >= DEEP_TARGET_BYTES) deadlineMs else hardDeadlineMs
                    ) { _ ->
                        val t = SystemClock.elapsedRealtime()
                        if (t - lastProgressMs >= 700L) {
                            lastProgressMs = t
                            val elapsedSec = ((t - startMs) / 1000L).coerceAtLeast(0L)
                            val timePct = ((t - startMs) * 80L / DEEP_DURATION_MS).toInt().coerceIn(0, 80)
                            val mb = (totalBytesRead / (1024L * 1024L)).toInt()
                            emitProgress(
                                "deep_seq",
                                15 + timePct,
                                AppStrings.get(R.string.otg_step_deep_seq, "深度读取中（${elapsedSec}s / 240s · 已读 ${mb} MB）…", elapsedSec.toInt(), mb)
                            )
                        }
                        if (t >= nextLivenessCheckMs) {
                            nextLivenessCheckMs = t + DEEP_LIVENESS_INTERVAL_MS
                            if (!checkVolumeStillAlive(repo, card)) {
                                vanishedDuringRead = true
                            }
                        }
                    }

                    if (vanishedDuringRead || SystemClock.elapsedRealtime() >= deadlineMs) break

                    runRandomBatch(
                        playlist = samples,
                        opCount = DEEP_RAND_SLICE_OPS,
                        deadlineMs = deadlineMs
                    ) { _ ->
                        val t = SystemClock.elapsedRealtime()
                        if (t - lastProgressMs >= 700L) {
                            lastProgressMs = t
                            val elapsedSec = ((t - startMs) / 1000L).coerceAtLeast(0L)
                            val timePct = ((t - startMs) * 80L / DEEP_DURATION_MS).toInt().coerceIn(0, 80)
                            val mb = (totalBytesRead / (1024L * 1024L)).toInt()
                            emitProgress(
                                "deep_rand",
                                15 + timePct,
                                AppStrings.get(R.string.otg_step_deep_rand, "深度随机校验中（${elapsedSec}s / 240s · 已读 ${mb} MB）…", elapsedSec.toInt(), mb)
                            )
                        }
                    }

                    if (SystemClock.elapsedRealtime() >= nextLivenessCheckMs) {
                        nextLivenessCheckMs = SystemClock.elapsedRealtime() + DEEP_LIVENESS_INTERVAL_MS
                        if (!checkVolumeStillAlive(repo, card)) {
                            vanishedDuringRead = true
                        }
                    }
                }

                if (!vanishedDuringRead) {
                    emitProgress("verify", 98, AppStrings.get(R.string.otg_step_deep_verify, "正在复核长时挂载稳定性…"))
                    if (!checkVolumeStillAlive(repo, card)) {
                        vanishedDuringRead = true
                    }
                }
            }
        }

        val ioSeconds = totalIoNanos / 1_000_000_000.0
        val avgMBps = if (totalBytesRead > 0L && ioSeconds > 0.001) {
            (totalBytesRead.toDouble() / (1024.0 * 1024.0)) / ioSeconds
        } else {
            0.0
        }

        emitProgress("done", 100, AppStrings.get(R.string.otg_step_done, "检测完成"))

        val metrics = OtgHealthMetrics(
            usbPresent = true,
            usbVidPid = vidPid,
            isUsb3 = isUsb3,
            hasAllFilesAccess = true,
            mountLatencyMs = mountProbe.mountLatencyMs,
            volumeState = volumeState ?: Environment.MEDIA_MOUNTED,
            dcimListable = true,
            canWrite = canWrite,
            bytesRead = totalBytesRead,
            avgMBps = avgMBps,
            stallCount = stallCount,
            ioErrorsAfterRetry = ioErrorsAfterRetry,
            zeroRunHits = zeroRunHits,
            vanishedDuringRead = vanishedDuringRead,
            mode = mode
        )
        val verdict = classifyOtgHealth(metrics)
        OtgDiagnostics.log(
            "OTG-HEALTH",
            "mode=${mode.id} level=${verdict.level.id} vidPid=$vidPid usb3=$isUsb3 " +
                "read=${totalBytesRead / (1024 * 1024)}MB avg=${String.format(Locale.US, "%.1f", avgMBps)}MB/s " +
                "stalls=$stallCount ioErr=$ioErrorsAfterRetry zeroHits=$zeroRunHits vanished=$vanishedDuringRead"
        )
        verdict
    }

    /**
     * Reads [count] bytes at [offset] from [raf], retrying once at the exact same offset on IOException.
     * Returns bytes read (> 0), 0 on EOF, or -2 if both attempts failed with IOException.
     */
    private suspend fun readChunkWithRetry(
        raf: RandomAccessFile,
        offset: Long,
        buf: ByteArray,
        count: Int,
        onStall: () -> Unit,
        onIoNanos: (Long) -> Unit
    ): Int {
        for (attempt in 0..1) {
            try {
                raf.seek(offset)
                val t0 = SystemClock.elapsedRealtimeNanos()
                val n = raf.read(buf, 0, count)
                val elapsedNanos = (SystemClock.elapsedRealtimeNanos() - t0).coerceAtLeast(0L)
                onIoNanos(elapsedNanos)
                if (elapsedNanos / 1_000_000L > STALL_THRESHOLD_MS) {
                    onStall()
                }
                return if (n < 0) 0 else n
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: IOException) {
                if (attempt == 0) {
                    delay(100L)
                } else {
                    return -2
                }
            }
        }
        return -2
    }

    private fun locateJpegSosOffset(raf: RandomAccessFile, fileLen: Long): Int {
        val headerLen = minOf(fileLen, OtgIoEngine.MAX_HEADER_SCAN_BYTES.toLong()).toInt()
        if (headerLen < 4) return -1
        val headerBuf = ByteArray(headerLen)
        return runCatching {
            raf.seek(0L)
            var total = 0
            while (total < headerLen) {
                val n = raf.read(headerBuf, total, headerLen - total)
                if (n <= 0) break
                total += n
            }
            OtgIoEngine.findJpegSosDataStart(headerBuf, total)
        }.getOrDefault(-1)
    }

    private fun checkVolumeStillAlive(repo: PhotoRepository, card: DetectedCard): Boolean {
        val live = repo.detectRemovableCard() ?: return false
        if (!live.rootDir.exists() || !card.scanDir.exists()) return false
        val listed = runCatching { card.scanDir.listFiles() }.getOrNull() ?: return false
        return listed.isNotEmpty()
    }

    /**
     * Collects readable test samples under [scanDir], preferring uncached RAW (avoids OS page cache)
     * interleaved with uncached JPG (enables JPEG entropy zero-run detection).
     */
    private fun collectSamples(context: Context, scanDir: File): List<SampleFile> {
        val all = mutableListOf<SampleFile>()

        fun walk(dir: File, depth: Int) {
            if (depth > 4 || all.size >= 80) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (child in children) {
                if (all.size >= 80) break
                val name = child.name
                if (name.startsWith(".")) continue
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else if (child.isFile && child.canRead()) {
                    val len = child.length()
                    if (len < MIN_SAMPLE_BYTES) continue
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.US)
                    val isJpg = ext == "jpg" || ext == "jpeg"
                    val isRaw = ext in RAW_EXTS
                    if (isJpg || isRaw) {
                        val cached = if (isJpg) OtgThumbnailLoader.isOriginalFileCached(context, child) else false
                        all.add(
                            SampleFile(
                                file = child,
                                sizeBytes = len,
                                isJpg = isJpg,
                                isRaw = isRaw,
                                isCached = cached
                            )
                        )
                    }
                }
            }
        }
        walk(scanDir, 0)
        if (all.isEmpty()) return emptyList()

        val uncachedRaw = all.filter { it.isRaw }.sortedByDescending { it.sizeBytes }
        val uncachedJpg = all.filter { it.isJpg && !it.isCached }.sortedByDescending { it.sizeBytes }
        val cachedJpg = all.filter { it.isJpg && it.isCached }.sortedByDescending { it.sizeBytes }

        // Interleave uncached RAW and uncached JPG so every test run exercises both cold large reads
        // and JPEG entropy zero-run scanning.
        val ordered = mutableListOf<SampleFile>()
        val maxPairs = maxOf(uncachedRaw.size, uncachedJpg.size)
        for (i in 0 until maxPairs) {
            if (i < uncachedRaw.size) ordered.add(uncachedRaw[i])
            if (i < uncachedJpg.size) ordered.add(uncachedJpg[i])
        }
        ordered.addAll(cachedJpg)
        return ordered
    }

    /**
     * Waits up to [timeoutMs] for Android's removable volume to finish mounting, using
     * [StorageManager.StorageVolumeCallback] on API 30+ with a short polling backup.
     */
    private suspend fun waitForSystemMount(
        context: Context,
        repo: PhotoRepository,
        timeoutMs: Long
    ): MountProbeResult {
        val startMs = SystemClock.elapsedRealtime()

        fun inspectRemovableState(): String? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                val removable = sm?.storageVolumes?.firstOrNull { it.isRemovable }
                if (removable != null) return removable.state
            }
            return null
        }

        // Immediate check
        val immediateState = inspectRemovableState()
        val immediateLower = immediateState?.lowercase(Locale.US)
        if (immediateLower == Environment.MEDIA_UNMOUNTABLE || immediateLower == "nofs") {
            return MountProbeResult(null, null, immediateState)
        }
        repo.detectRemovableCard()?.let { card ->
            return MountProbeResult(card, SystemClock.elapsedRealtime() - startMs, Environment.MEDIA_MOUNTED)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            if (sm != null) {
                val eventSignal = CompletableDeferred<String?>()
                val executor = Executors.newSingleThreadExecutor()
                val callback = object : StorageManager.StorageVolumeCallback() {
                    override fun onStateChanged(volume: StorageVolume) {
                        if (!volume.isRemovable) return
                        val st = volume.state
                        val stLower = st.lowercase(Locale.US)
                        if (st == Environment.MEDIA_MOUNTED ||
                            stLower == Environment.MEDIA_UNMOUNTABLE ||
                            stLower == "nofs"
                        ) {
                            eventSignal.complete(st)
                        }
                    }
                }
                val registered = runCatching {
                    sm.registerStorageVolumeCallback(executor, callback)
                    true
                }.getOrDefault(false)

                try {
                    val deadline = startMs + timeoutMs
                    while (SystemClock.elapsedRealtime() < deadline) {
                        currentCoroutineContext().ensureActive()
                        val st = inspectRemovableState()
                        val stLower = st?.lowercase(Locale.US)
                        if (stLower == Environment.MEDIA_UNMOUNTABLE || stLower == "nofs") {
                            return MountProbeResult(null, null, st)
                        }
                        val card = repo.detectRemovableCard()
                        if (card != null) {
                            return MountProbeResult(
                                card = card,
                                mountLatencyMs = SystemClock.elapsedRealtime() - startMs,
                                volumeState = Environment.MEDIA_MOUNTED
                            )
                        }
                        val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                        if (remaining <= 0L) break
                        if (registered && !eventSignal.isCompleted) {
                            withTimeoutOrNull(minOf(remaining, 250L)) { eventSignal.await() }
                        } else {
                            delay(minOf(remaining, 200L))
                        }
                    }
                } finally {
                    if (registered) {
                        runCatching { sm.unregisterStorageVolumeCallback(callback) }
                    }
                    executor.shutdownNow()
                }
                return MountProbeResult(null, null, inspectRemovableState())
            }
        }

        // Pre-API 30 fallback
        val deadline = startMs + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            currentCoroutineContext().ensureActive()
            val card = repo.detectRemovableCard()
            if (card != null) {
                return MountProbeResult(card, SystemClock.elapsedRealtime() - startMs, Environment.MEDIA_MOUNTED)
            }
            delay(200L)
        }
        return MountProbeResult(null, null, inspectRemovableState())
    }

    /**
     * Checks whether any removable StorageVolume is currently in `unmountable` or `nofs` state.
     * Used by [OtgFallbackAdvisor] to immediately flag unsupported filesystem cards.
     */
    fun getRemovableVolumeErrorState(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val sm = context.applicationContext.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            ?: return null
        val removable = sm.storageVolumes.firstOrNull { it.isRemovable } ?: return null
        val state = removable.state
        val lower = state.lowercase(Locale.US)
        return if (lower == Environment.MEDIA_UNMOUNTABLE || lower == "nofs") state else null
    }
}
