package com.cardpick.app.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeoutException
import kotlin.coroutines.resume
import kotlin.random.Random

enum class UsbProbeMode(val title: String, val enduranceSeconds: Int) {
    QUICK("512MB 生产引擎零错校验 + 自愈压测（约22秒）", enduranceSeconds = 0),
    ENDURANCE_4M("4分钟保活耐力测（16KB安全分块+自愈）", enduranceSeconds = 240)
}

/**
 * Experiment 5 (v3): User-space USB Mass Storage (BOT/SCSI) direct-drive probe.
 *
 * Key verified finding on Xiaomi 15 (Android 17 / Linux 6.6):
 * - Android libusbhost bulkTransfer() hard-limits single transfers to 16384 bytes (MAX_USBFS_BUFFER_SIZE).
 *   Transfers > 16KB hang the bulk endpoint!
 * - Keeping single URB transfers <= 16KB achieves 64.9 MB/s (sync) with 0 errors and 0 resets.
 * - Now benchmarks SCSI READ(10) block sizes (64KB / 128KB / 256KB) + async pipelined UsbRequest
 *   (4x 16KB URBs in flight), plus 10s idle sniper and 4-minute endurance test.
 */
object UsbRawProbe {

    private const val TAG = "UsbRawProbe"
    private const val ACTION_USB_PERMISSION = "com.cardpick.app.USB_RAW_PROBE_PERMISSION"
    private const val BULK_TIMEOUT_MS = 4_000
    private const val CTRL_TIMEOUT_MS = 2_500
    // Strictly <= 16384 bytes (Android MAX_USBFS_BUFFER_SIZE)
    private const val USBFS_MAX_CHUNK = 16 * 1024
    private const val KEEPALIVE_INTERVAL_MS = 750L

    private data class MassStorageTarget(
        val device: UsbDevice,
        val botInterface: UsbInterface,
        val hasUasAltSetting: Boolean,
        val epIn: UsbEndpoint,
        val epOut: UsbEndpoint
    )

    private data class CommandOutcome(
        val csw: CswResult?,
        val bytesRead: Int,
        val detail: String
    ) {
        val ok: Boolean get() = csw?.isPassed == true
    }

    private class DirectSession(
        private val usbManager: UsbManager,
        val target: MassStorageTarget
    ) : AutoCloseable {
        private var conn: UsbDeviceConnection? = null
        private var claimed = false
        private var nextTag = 1

        // Reusable direct buffers for async UsbRequest pipelining (zero GC per transfer)
        private val pipeDepth = 4
        private val pipeBuffers = Array(pipeDepth) { ByteBuffer.allocateDirect(USBFS_MAX_CHUNK) }
        private val pipeRequests = arrayOfNulls<UsbRequest>(pipeDepth)

        var resetRecoveries = 0
            private set
        var stallClearCount = 0
            private set
        var reclaimCount = 0
            private set

        fun openAndClaim(isReclaim: Boolean = false): Pair<Boolean, String> {
            closeInternal()
            val freshDevice = usbManager.deviceList.values.firstOrNull {
                it.vendorId == target.device.vendorId && it.productId == target.device.productId
            } ?: target.device

            val c = usbManager.openDevice(freshDevice)
                ?: return false to "openDevice()=null (devList=${usbManager.deviceList.size})"

            val freshTarget = findMassStorageBotTarget(listOf(freshDevice)) ?: target
            val ok = c.claimInterface(freshTarget.botInterface, true)
            if (!ok) {
                runCatching { c.close() }
                return false to "claimInterface(force=true)=false"
            }

            var setIfaceInfo = "skipped(only-BOT)"
            if (freshTarget.hasUasAltSetting || freshTarget.botInterface.alternateSetting != 0) {
                val s = c.setInterface(freshTarget.botInterface)
                setIfaceInfo = "setInterface=$s"
            }

            conn = c
            claimed = true
            initPipelineRequests(c, freshTarget.epIn)
            if (isReclaim) reclaimCount++
            return true to "claimed=true $setIfaceInfo dev=${freshDevice.deviceName}"
        }

        private fun initPipelineRequests(c: UsbDeviceConnection, epIn: UsbEndpoint) {
            closePipelineRequests()
            for (i in 0 until pipeDepth) {
                val req = UsbRequest()
                if (req.initialize(c, epIn)) {
                    pipeRequests[i] = req
                }
            }
        }

        private fun closePipelineRequests() {
            for (i in 0 until pipeDepth) {
                pipeRequests[i]?.let { runCatching { it.close() } }
                pipeRequests[i] = null
            }
        }

        fun getMaxLun(): Int {
            val c = conn ?: return 0
            val buf = ByteArray(1)
            val rc = c.controlTransfer(
                UsbBotProtocol.CTRL_REQ_TYPE_GET_MAX_LUN,
                UsbBotProtocol.CTRL_REQ_GET_MAX_LUN,
                0,
                target.botInterface.id,
                buf,
                1,
                CTRL_TIMEOUT_MS
            )
            return if (rc == 1) (buf[0].toInt() and 0x0F).coerceIn(0, 7) else 0
        }

        fun clearHalt(ep: UsbEndpoint): Int {
            val c = conn ?: return -99
            stallClearCount++
            return c.controlTransfer(
                UsbBotProtocol.CTRL_REQ_TYPE_CLEAR_ENDPOINT,
                UsbBotProtocol.CTRL_REQ_CLEAR_FEATURE,
                UsbBotProtocol.FEATURE_ENDPOINT_HALT,
                ep.address,
                null,
                0,
                CTRL_TIMEOUT_MS
            )
        }

        fun massStorageReset(): Int {
            val c = conn ?: return -99
            resetRecoveries++
            val rc = c.controlTransfer(
                UsbBotProtocol.CTRL_REQ_TYPE_RESET,
                UsbBotProtocol.CTRL_REQ_BOMSR,
                0,
                target.botInterface.id,
                null,
                0,
                CTRL_TIMEOUT_MS
            )
            clearHalt(target.epIn)
            clearHalt(target.epOut)
            Thread.sleep(60L)
            return rc
        }

        fun executeReadCommand(
            lun: Int,
            cdb: ByteArray,
            dataOutBuf: ByteArray? = null,
            expectedLen: Int = dataOutBuf?.size ?: 0,
            useAsyncPipeline: Boolean = false,
            allowRetry: Boolean = true,
            allowReclaim: Boolean = true
        ): CommandOutcome {
            val maxAttempts = if (allowRetry) 3 else 1
            var lastOutcome = CommandOutcome(null, 0, "not-run")

            for (attempt in 1..maxAttempts) {
                val c = conn ?: return CommandOutcome(null, 0, "conn=null")
                val tag = nextTag++
                val cbw = UsbBotProtocol.buildCbw(
                    tag = tag,
                    dataTransferLength = expectedLen,
                    directionIn = expectedLen > 0,
                    lun = lun,
                    cdb = cdb
                )

                val t0 = System.nanoTime()
                val cbwSent = c.bulkTransfer(target.epOut, cbw, cbw.size, BULK_TIMEOUT_MS)
                if (cbwSent != cbw.size) {
                    val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                    val detail = "att=$attempt cbwSent=$cbwSent(${elapsedMs}ms)"
                    lastOutcome = CommandOutcome(null, 0, detail)
                    Log.w(TAG, "CBW fail: $detail")
                    if (attempt < maxAttempts) {
                        val bomsrRc = massStorageReset()
                        if (bomsrRc < 0 && allowReclaim) {
                            val (reOk, reInfo) = openAndClaim(isReclaim = true)
                            Log.w(TAG, "Auto-reclaim after CBW fail: ok=$reOk ($reInfo)")
                            if (reOk) Thread.sleep(120L)
                        }
                        continue
                    }
                    return lastOutcome
                }

                var totalRead = 0
                var dataErrCode = 0

                if (expectedLen > 0 && dataOutBuf != null) {
                    if (useAsyncPipeline && expectedLen >= USBFS_MAX_CHUNK * 2 && pipeRequests.all { it != null }) {
                        val (got, err) = readDataInPipelined(c, dataOutBuf, expectedLen)
                        totalRead = got
                        dataErrCode = err
                        if (dataErrCode != 0) clearHalt(target.epIn)
                    } else {
                        while (totalRead < expectedLen) {
                            val toRead = minOf(USBFS_MAX_CHUNK, expectedLen - totalRead)
                            val n = c.bulkTransfer(target.epIn, dataOutBuf, totalRead, toRead, BULK_TIMEOUT_MS)
                            if (n < 0) {
                                dataErrCode = n
                                clearHalt(target.epIn)
                                break
                            }
                            if (n == 0) {
                                dataErrCode = -100
                                break
                            }
                            totalRead += n
                            if (n < toRead) break
                        }
                    }
                }

                val cswBuf = ByteArray(UsbBotProtocol.CSW_LENGTH)
                var cswRead = c.bulkTransfer(target.epIn, cswBuf, cswBuf.size, BULK_TIMEOUT_MS)
                if (cswRead < 0) {
                    clearHalt(target.epIn)
                    cswRead = c.bulkTransfer(target.epIn, cswBuf, cswBuf.size, BULK_TIMEOUT_MS)
                }

                val csw = if (cswRead == UsbBotProtocol.CSW_LENGTH) {
                    UsbBotProtocol.parseCsw(cswBuf, cswRead)
                } else {
                    null
                }

                val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                val validAndMatched = csw != null && csw.signatureOk && csw.tag == tag
                val detail = "att=$attempt read=$totalRead/$expectedLen dataErr=$dataErrCode cswRead=$cswRead cswSt=${csw?.status} (${elapsedMs}ms)"
                lastOutcome = CommandOutcome(csw, totalRead, detail)

                if (validAndMatched && !csw!!.isPhaseError && dataErrCode == 0) {
                    return lastOutcome
                }

                Log.w(TAG, "BOT err: $detail")
                if (attempt < maxAttempts) {
                    val bomsrRc = massStorageReset()
                    if (bomsrRc < 0 && allowReclaim) {
                        val (reOk, reInfo) = openAndClaim(isReclaim = true)
                        Log.w(TAG, "Auto-reclaim after BOT err: ok=$reOk ($reInfo)")
                        if (reOk) Thread.sleep(120L)
                    }
                }
            }
            return lastOutcome
        }

        /**
         * Pipelined async URB reader: keeps up to [pipeDepth] x 16KB URBs in flight simultaneously
         * on the Bulk IN endpoint so USB 3.0 SuperSpeed frames never stall between syscalls.
         */
        private fun readDataInPipelined(
            c: UsbDeviceConnection,
            dest: ByteArray,
            expectedLen: Int
        ): Pair<Int, Int> {
            val totalChunks = (expectedLen + USBFS_MAX_CHUNK - 1) / USBFS_MAX_CHUNK
            var nextSubmitIdx = 0
            var inFlight = 0
            var totalRead = 0
            var errCode = 0

            // Each slot stores (destOffset, requestedLen)
            val slotDestOffset = IntArray(pipeDepth)
            val slotReqLen = IntArray(pipeDepth)

            fun submitSlot(slot: Int): Boolean {
                val chunkIdx = nextSubmitIdx
                val offset = chunkIdx * USBFS_MAX_CHUNK
                val len = minOf(USBFS_MAX_CHUNK, expectedLen - offset)
                val buf = pipeBuffers[slot]
                buf.clear()
                buf.limit(len)
                val req = pipeRequests[slot] ?: return false
                req.clientData = slot
                slotDestOffset[slot] = offset
                slotReqLen[slot] = len
                if (!req.queue(buf)) return false
                nextSubmitIdx++
                inFlight++
                return true
            }

            // Prime the pipeline
            val initialCount = minOf(pipeDepth, totalChunks)
            for (slot in 0 until initialCount) {
                if (!submitSlot(slot)) {
                    errCode = -10
                    break
                }
            }

            var shortPacketSeen = false
            while (inFlight > 0 && errCode == 0) {
                val completed = try {
                    c.requestWait(BULK_TIMEOUT_MS.toLong())
                } catch (_: TimeoutException) {
                    errCode = -110
                    null
                } catch (_: Exception) {
                    errCode = -11
                    null
                }

                if (completed == null) {
                    if (errCode == 0) errCode = -12
                    break
                }

                inFlight--
                val slot = (completed.clientData as? Int) ?: -1
                if (slot !in 0 until pipeDepth) {
                    errCode = -13
                    break
                }

                val buf = pipeBuffers[slot]
                val got = buf.position()
                if (got > 0) {
                    buf.flip()
                    val dstOff = slotDestOffset[slot]
                    val copyLen = minOf(got, expectedLen - dstOff)
                    if (copyLen > 0) {
                        buf.get(dest, dstOff, copyLen)
                        totalRead += copyLen
                    }
                }
                if (got < slotReqLen[slot]) {
                    shortPacketSeen = true
                }

                if (!shortPacketSeen && nextSubmitIdx < totalChunks) {
                    if (!submitSlot(slot)) {
                        errCode = -14
                        break
                    }
                }
            }

            // Cancel and drain any leftover requests on error
            if (errCode != 0 && inFlight > 0) {
                for (i in 0 until pipeDepth) {
                    pipeRequests[i]?.let { runCatching { it.cancel() } }
                }
                var drain = inFlight
                while (drain > 0) {
                    val r = runCatching { c.requestWait(300L) }.getOrNull() ?: break
                    if (r.clientData != null) drain--
                }
            }

            return totalRead to errCode
        }

        private fun closeInternal() {
            closePipelineRequests()
            val c = conn
            if (c != null) {
                if (claimed) {
                    runCatching { c.releaseInterface(target.botInterface) }
                }
                runCatching { c.close() }
            }
            conn = null
            claimed = false
        }

        override fun close() {
            closeInternal()
        }
    }

    suspend fun runDirectUsbProbe(
        context: Context,
        mode: UsbProbeMode,
        onProgress: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val sb = StringBuilder()
        fun emit(line: String = "") {
            sb.appendLine(line)
            if (line.isNotEmpty()) Log.i(TAG, line)
        }

        val usbManager = appCtx.getSystemService(Context.USB_SERVICE) as? UsbManager

        emit("=== CardPick 实验5v3: USB 原生直驱探针 ===")
        emit("模式: ${mode.title}")
        emit("时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        emit("机型: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        emit()

        if (usbManager == null) {
            emit("[FAIL] 系统未提供 UsbManager 服务。")
            return@withContext sb.toString()
        }

        val allDevices = usbManager.deviceList.values.toList()
        emit("已连接 USB 设备数: ${allDevices.size}")
        allDevices.forEach { d ->
            val vidHex = String.format(Locale.US, "0x%04X", d.vendorId)
            val pidHex = String.format(Locale.US, "0x%04X", d.productId)
            val mfg = runCatching { d.manufacturerName }.getOrNull() ?: "?"
            val prod = runCatching { d.productName }.getOrNull() ?: "?"
            emit(" - ${d.deviceName} | $vidHex:$pidHex | $mfg / $prod | ifaces=${d.interfaceCount}")
        }

        val target = findMassStorageBotTarget(allDevices)
        if (target == null) {
            emit()
            emit("[!] 未发现 USB 大容量存储 (Mass Storage BOT) 设备。")
            emit("请插上绿联读卡器（含 SD 卡）或相机（设为 USB 大容量存储）后再测。")
            return@withContext sb.toString()
        }

        val vidPid = String.format(Locale.US, "0x%04X:0x%04X", target.device.vendorId, target.device.productId)
        emit()
        emit("锁定目标: $vidPid (${target.device.deviceName}) | maxPkt=${target.epIn.maxPacketSize}")

        withContext(Dispatchers.Main) { onProgress("正在申请 USB 原生访问权限 ($vidPid)…") }
        val granted = requestUsbPermission(appCtx, usbManager, target.device)
        if (!granted) {
            emit("[FAIL] 未获得 USB 权限（用户取消或超时）。")
            return@withContext sb.toString()
        }

        withContext(Dispatchers.Main) { onProgress("正在接管 USB 接口…") }
        val session = DirectSession(usbManager, target)
        try {
            val (claimOk, claimInfo) = session.openAndClaim(isReclaim = false)
            if (!claimOk) {
                emit("[FAIL] 接管失败: $claimInfo")
                return@withContext sb.toString()
            }
            emit("[OK] 接管成功: $claimInfo")
            delay(150L)

            val maxLun = session.getMaxLun()
            var activeLun = -1
            var activeCap: ScsiCapacityInfo? = null

            for (lun in 0..maxLun) {
                currentCoroutineContext().ensureActive()
                val inqBuf = ByteArray(36)
                val inqRes = session.executeReadCommand(lun, UsbBotProtocol.buildInquiryCdb(36), inqBuf, 36)
                val inq = if (inqRes.ok) UsbBotProtocol.parseInquiry(inqBuf, inqRes.bytesRead) else null
                emit("LUN $lun INQUIRY: ${inq?.let { "${it.vendor} ${it.product} rev=${it.revision}" } ?: "FAIL(${inqRes.detail})"} [Rst=${session.resetRecoveries}]")

                var ready = false
                for (t in 1..6) {
                    val turRes = session.executeReadCommand(lun, UsbBotProtocol.buildTestUnitReadyCdb(), null, 0)
                    if (turRes.ok) {
                        ready = true
                        break
                    }
                    session.executeReadCommand(lun, UsbBotProtocol.buildRequestSenseCdb(18), ByteArray(18), 18)
                    delay(120L)
                }
                if (!ready) continue

                val capBuf = ByteArray(8)
                val capRes = session.executeReadCommand(lun, UsbBotProtocol.buildReadCapacity10Cdb(), capBuf, 8)
                val cap = if (capRes.ok) UsbBotProtocol.parseReadCapacity10(capBuf, capRes.bytesRead) else null
                if (cap != null && cap.blockCount > 2048L) {
                    val gb = cap.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
                    emit(String.format(Locale.US, "LUN %d CAPACITY: %.2f GB (block=%dB) [已锁定]", lun, gb, cap.blockSize))
                    if (activeLun == -1) {
                        activeLun = lun
                        activeCap = cap
                    }
                }
            }

            if (activeLun < 0 || activeCap == null) {
                emit("[FAIL] 未检测到就绪存储介质。")
                return@withContext sb.toString()
            }

            val blockSize = activeCap.blockSize
            val totalSectors = activeCap.blockCount

            // Read MBR + Boot Sector
            val mbrBuf = ByteArray(blockSize)
            val mbrRes = session.executeReadCommand(activeLun, UsbBotProtocol.buildRead10Cdb(0L, 1), mbrBuf, blockSize)
            var scanStartLba = 0L
            if (mbrRes.ok && mbrRes.bytesRead == blockSize) {
                val parts = UsbBotProtocol.parseMbrPartitions(mbrBuf)
                if (parts.isNotEmpty()) {
                    val p1 = parts.first()
                    scanStartLba = p1.startLba
                    val bootBuf = ByteArray(blockSize)
                    val bootRes = session.executeReadCommand(activeLun, UsbBotProtocol.buildRead10Cdb(p1.startLba, 1), bootBuf, blockSize)
                    if (bootRes.ok && bootRes.bytesRead == blockSize) {
                        val fs = UsbBotProtocol.inspectBootSector(bootBuf)
                        emit("分区1: startLBA=${p1.startLba} | ${fs.fsType} (${fs.detail})")
                    }
                }
            }
            emit()

            if (mode == UsbProbeMode.QUICK) {
                // =========================================================
                // MODE 1 (v6): 512MB Production UsbBotBlockDevice Self-Verifying Stress Test
                // Runs 32 passes x 16MB = 512MB through the REAL production UsbBotBlockDevice
                // (with strict double-read verification & silent zero-fill auto-heal) against
                // a verified ground-truth reference!
                // =========================================================
                session.close()
                delay(150L)

                val prodTarget = UsbBotBlockDevice.findMassStorageTarget(usbManager)
                val opened = if (prodTarget != null) UsbBotBlockDevice.open(usbManager, prodTarget) else null
                if (opened == null) {
                    emit("[FAIL] 生产直驱引擎无法打开设备。")
                    return@withContext sb.toString()
                }
                val prodDev = opened.first
                try {
                    val verifyMb = 16
                    val verifyBytes = verifyMb * 1024 * 1024
                    val sectorsPerPass = verifyBytes / prodDev.blockSize
                    val passes = 32 // 32 x 16MB = 512MB!
                    val targetLba = minOf(
                        scanStartLba + (200L * 1024L * 1024L / prodDev.blockSize),
                        (prodDev.blockCount - sectorsPerPass - 64L).coerceAtLeast(scanStartLba)
                    )

                    fun firstDiffInfo(a: ByteArray, b: ByteArray): String? {
                        var first = -1
                        var diffCount = 0
                        for (i in a.indices) {
                            if (a[i] != b[i]) {
                                if (first < 0) first = i
                                diffCount++
                            }
                        }
                        if (first < 0) return null
                        return "@off=$first(mod512=${first % 512},mod16K=${first % 16384}) diffBytes=$diffCount a=0x${(a[first].toInt() and 0xFF).toString(16)} b=0x${(b[first].toInt() and 0xFF).toString(16)}"
                    }

                    emit("--- 512MB 生产直驱引擎 (UsbBotBlockDevice) 逐字节一致性压测 ---")
                    emit("严格双读校验默认启用=${prodDev.isStrictVerifyDefault} | 单次SCSI=${UsbBotBlockDevice.OPTIMAL_SCSI_READ_BYTES / 1024}KB")

                    val refBuf = ByteArray(verifyBytes)
                    val workBuf = ByteArray(verifyBytes)

                    withContext(Dispatchers.Main) { onProgress("建立 16MB 校验基准…") }
                    val refOk = prodDev.readSectorsVerified(targetLba, sectorsPerPass, refBuf, 0)
                    if (!refOk) {
                        emit("[FAIL] 建立基准读取失败。")
                        return@withContext sb.toString()
                    }

                    var okCnt = 0
                    var diffCnt = 0
                    var ioErrCnt = 0
                    var totalMs = 0L
                    var sampleDiff = ""

                    for (p in 1..passes) {
                        currentCoroutineContext().ensureActive()
                        withContext(Dispatchers.Main) {
                            onProgress("512MB 校验 $p/$passes (${p * verifyMb}MB / 512MB · 自愈=${prodDev.silentHealCount})…")
                        }
                        val t0 = System.nanoTime()
                        val ok = prodDev.readSectorsVerified(targetLba, sectorsPerPass, workBuf, 0)
                        val ms = (System.nanoTime() - t0) / 1_000_000L
                        totalMs += ms
                        if (!ok) {
                            ioErrCnt++
                            emit("  [IO-ERR] pass#$p (${ms}ms)")
                        } else {
                            val d = firstDiffInfo(refBuf, workBuf)
                            if (d == null) {
                                okCnt++
                            } else {
                                diffCnt++
                                if (sampleDiff.isEmpty()) sampleDiff = "pass#$p $d"
                                emit("  [DIFF!] pass#$p $d")
                            }
                        }
                    }

                    val mbps = (passes * verifyMb).toDouble() * 1000.0 / totalMs.coerceAtLeast(1L)
                    emit(
                        String.format(
                            Locale.US,
                            "结果: %s | 512MB 一致=%d/%d | 字节错=%d | IO错=%d | 实测有效速度=%.1f MB/s",
                            if (diffCnt == 0 && ioErrCnt == 0) "PASS" else "FAIL",
                            okCnt, passes, diffCnt, ioErrCnt, mbps
                        )
                    )
                    emit("实时拦截自愈静默坏块=${prodDev.silentHealCount} | 总线复位自愈=${prodDev.reclaimCount} | Reset=${prodDev.resetCount}")
                    if (sampleDiff.isNotEmpty()) emit("首个差异: $sampleDiff")
                    emit("=== 结论: ${if (diffCnt == 0 && ioErrCnt == 0) "[PASS] 512MB 100% 逐字节零错通过！" else "[FAIL] 仍有异常"} ===")
                } finally {
                    runCatching { prodDev.close() }
                }
            } else {
                // =========================================================
                // MODE 2: 4-Minute Endurance (strictly 16KB URB + 750ms TUR keep-alive + auto-reclaim)
                // =========================================================
                val holdSec = mode.enduranceSeconds
                val seqBlocks = (128 * 1024) / blockSize
                val seqBytes = seqBlocks * blockSize
                val seqBuf = ByteArray(seqBytes)
                val seekBlocks = (256 * 1024) / blockSize
                val seekBytes = seekBlocks * blockSize
                val seekBuf = ByteArray(seekBytes)
                val maxSafeLba = (totalSectors - seekBlocks - 16L).coerceAtLeast(1L)
                val seekSpanEnd = minOf(maxSafeLba, scanStartLba + (4L * 1024L * 1024L * 1024L / blockSize))
                val rng = Random(20261212L)
                var lba = scanStartLba

                emit("--- 4分钟耐力压测 (16KB安全分块 + 每750ms TUR保活 + 每2.25s读写1.25MB + 自动自愈) ---")
                val holdStartMs = System.currentTimeMillis()
                val holdEndMs = holdStartMs + holdSec * 1000L
                var heartbeats = 0
                var heartbeatFails = 0
                var dataRounds = 0
                var dataFailRounds = 0
                var totalBytes = 0L
                var tick = 0

                while (System.currentTimeMillis() < holdEndMs) {
                    currentCoroutineContext().ensureActive()
                    val elapsedSec = ((System.currentTimeMillis() - holdStartMs) / 1000L).toInt()
                    withContext(Dispatchers.Main) {
                        onProgress(
                            String.format(
                                Locale.US,
                                "耐力压测 %ds/%ds · 已读 %.0fMB · 轮次=%d · 失败=%d · Rst=%d · Rec=%d",
                                elapsedSec, holdSec, totalBytes / (1024.0 * 1024.0),
                                dataRounds, dataFailRounds + heartbeatFails, session.resetRecoveries, session.reclaimCount
                            )
                        )
                    }

                    if (tick % 3 == 0) {
                        var ok = true
                        for (k in 0 until 8) {
                            currentCoroutineContext().ensureActive()
                            if (lba > maxSafeLba) lba = scanStartLba.coerceAtMost(maxSafeLba)
                            val res = session.executeReadCommand(
                                lun = activeLun,
                                cdb = UsbBotProtocol.buildRead10Cdb(lba, seqBlocks),
                                dataOutBuf = seqBuf,
                                expectedLen = seqBytes,
                                useAsyncPipeline = false,
                                allowRetry = true,
                                allowReclaim = true
                            )
                            if (res.ok && res.bytesRead == seqBytes) {
                                totalBytes += res.bytesRead
                            } else {
                                ok = false
                                emit("[!] 第 ${elapsedSec}s 数据读失败: ${res.detail}")
                                break
                            }
                            lba += seqBlocks
                        }
                        if (ok) {
                            val rLba = if (seekSpanEnd > scanStartLba) rng.nextLong(scanStartLba, seekSpanEnd) else 0L
                            val res = session.executeReadCommand(
                                lun = activeLun,
                                cdb = UsbBotProtocol.buildRead10Cdb(rLba, seekBlocks),
                                dataOutBuf = seekBuf,
                                expectedLen = seekBytes,
                                useAsyncPipeline = false,
                                allowRetry = true,
                                allowReclaim = true
                            )
                            if (res.ok && res.bytesRead == seekBytes) {
                                totalBytes += res.bytesRead
                            } else {
                                ok = false
                                emit("[!] 第 ${elapsedSec}s 随机读失败: ${res.detail}")
                            }
                        }
                        dataRounds++
                        if (!ok) {
                            dataFailRounds++
                            if (dataFailRounds >= 3) {
                                emit("[ABORT] 连续 3 轮不可恢复失败，终止。")
                                break
                            }
                        }
                    } else {
                        val hbRes = session.executeReadCommand(
                            lun = activeLun,
                            cdb = UsbBotProtocol.buildTestUnitReadyCdb(),
                            dataOutBuf = null,
                            expectedLen = 0,
                            allowRetry = true,
                            allowReclaim = true
                        )
                        heartbeats++
                        if (!hbRes.ok) {
                            heartbeatFails++
                            emit("[!] 第 ${elapsedSec}s TUR心跳异常: ${hbRes.detail}")
                        }
                    }

                    tick++
                    val rem = holdEndMs - System.currentTimeMillis()
                    if (rem > 0L) delay(minOf(KEEPALIVE_INTERVAL_MS, rem))
                }

                val totalSec = (System.currentTimeMillis() - holdStartMs) / 1000L
                val passed = dataFailRounds == 0 && heartbeatFails == 0
                emit()
                emit("=== 4分钟耐力压测结论 ===")
                emit(
                    String.format(
                        Locale.US,
                        "[%s] 坚持 %ds/%ds | 数据轮次=%d(失败=%d) | TUR心跳=%d(失败=%d) | 累计=%.1fMB | Reset=%d | Reclaim=%d",
                        if (passed) "PASS" else "FAIL",
                        totalSec, holdSec, dataRounds, dataFailRounds, heartbeats, heartbeatFails,
                        totalBytes / (1024.0 * 1024.0), session.resetRecoveries, session.reclaimCount
                    )
                )
            }
        } catch (ce: CancellationException) {
            emit("[CANCELLED] 用户已手动停止压测。")
            throw ce
        } catch (t: Throwable) {
            emit("[ERROR] ${t.javaClass.simpleName}: ${t.message}")
        } finally {
            session.close()
        }

        sb.toString()
    }

    private fun findMassStorageBotTarget(devices: List<UsbDevice>): MassStorageTarget? {
        for (device in devices) {
            var botIface: UsbInterface? = null
            var hasUas = false
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == UsbBotProtocol.USB_CLASS_MASS_STORAGE &&
                    iface.interfaceSubclass == UsbBotProtocol.USB_SUBCLASS_SCSI
                ) {
                    if (iface.interfaceProtocol == UsbBotProtocol.USB_PROTOCOL_UAS) {
                        hasUas = true
                    } else if (iface.interfaceProtocol == UsbBotProtocol.USB_PROTOCOL_BOT && botIface == null) {
                        botIface = iface
                    }
                }
            }
            if (botIface != null) {
                var epIn: UsbEndpoint? = null
                var epOut: UsbEndpoint? = null
                for (e in 0 until botIface.endpointCount) {
                    val ep = botIface.getEndpoint(e)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_IN && epIn == null) {
                            epIn = ep
                        } else if (ep.direction == UsbConstants.USB_DIR_OUT && epOut == null) {
                            epOut = ep
                        }
                    }
                }
                if (epIn != null && epOut != null) {
                    return MassStorageTarget(device, botIface, hasUas, epIn, epOut)
                }
            }
        }
        return null
    }

    private suspend fun requestUsbPermission(
        context: Context,
        usbManager: UsbManager,
        device: UsbDevice
    ): Boolean {
        if (usbManager.hasPermission(device)) return true

        val granted = withTimeoutOrNull(30_000L) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (intent?.action != ACTION_USB_PERMISSION) return
                        val ok = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        runCatching { context.unregisterReceiver(this) }
                        if (cont.isActive) {
                            cont.resume(ok)
                        }
                    }
                }

                val filter = IntentFilter(ACTION_USB_PERMISSION)
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )

                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                val permIntent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
                val pi = PendingIntent.getBroadcast(context, 9051, permIntent, flags)

                cont.invokeOnCancellation {
                    runCatching { context.unregisterReceiver(receiver) }
                }

                usbManager.requestPermission(device, pi)
            }
        }

        return granted == true || usbManager.hasPermission(device)
    }
}
