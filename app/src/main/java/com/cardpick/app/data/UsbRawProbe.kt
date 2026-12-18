package com.cardpick.app.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.random.Random

enum class UsbProbeMode(val title: String, val enduranceSeconds: Int) {
    QUICK("512MB 生产引擎零错校验 + 自愈压测（约22秒）", enduranceSeconds = 0),
    ENDURANCE_4M("4分钟保活耐力测（生产引擎 16KB 分块 + 自愈）", enduranceSeconds = 240)
}

/**
 * Developer diagnostic probe for User-Space USB Mass Storage (BOT/SCSI) direct-drive.
 * Both [UsbProbeMode.QUICK] and [UsbProbeMode.ENDURANCE_4M] execute directly against the
 * production [UsbBotBlockDevice] driver so endurance & integrity results reflect real behavior.
 */
object UsbRawProbe {

    private const val TAG = "UsbRawProbe"
    private const val ACTION_USB_PERMISSION = "com.cardpick.app.USB_RAW_PROBE_PERMISSION"
    private const val KEEPALIVE_INTERVAL_MS = 750L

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

        emit("=== CardPick USB 原生直驱诊断探针 ===")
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

        val prodTarget = UsbBotBlockDevice.findMassStorageTarget(usbManager)
        if (prodTarget == null) {
            emit()
            emit("[!] 未发现 USB 大容量存储 (Mass Storage BOT) 设备。")
            emit("请插上读卡器（含 SD 卡）或相机（设为 USB 大容量存储）后再测。")
            return@withContext sb.toString()
        }

        val vidPid = String.format(Locale.US, "0x%04X:0x%04X", prodTarget.device.vendorId, prodTarget.device.productId)
        emit()
        emit("锁定目标: $vidPid (${prodTarget.device.deviceName}) | maxPkt=${prodTarget.epIn.maxPacketSize}")

        withContext(Dispatchers.Main) { onProgress("正在申请 USB 原生访问权限 ($vidPid)…") }
        val granted = requestUsbPermission(appCtx, usbManager, prodTarget.device)
        if (!granted) {
            emit("[FAIL] 未获得 USB 权限（用户取消或超时）。")
            return@withContext sb.toString()
        }

        withContext(Dispatchers.Main) { onProgress("正在打开生产直驱块设备…") }
        val opened = UsbBotBlockDevice.open(usbManager, prodTarget)
        if (opened == null) {
            emit("[FAIL] 生产直驱引擎无法打开设备或未检测到就绪存储介质。")
            return@withContext sb.toString()
        }

        val prodDev = opened.first
        try {
            val blockSize = prodDev.blockSize
            val totalSectors = prodDev.blockCount
            val gb = (totalSectors.toDouble() * blockSize.toDouble()) / (1024.0 * 1024.0 * 1024.0)
            emit("[OK] 生产引擎接管成功 | LUN=${prodDev.lun} | ${String.format(Locale.US, "%.2f GB", gb)} (block=${blockSize}B)")
            prodDev.inquiry?.let { inq ->
                emit("INQUIRY: ${inq.vendor} ${inq.product} rev=${inq.revision}")
            }

            // Read MBR + Boot Sector via production block device
            var scanStartLba = 0L
            val mbrBuf = ByteArray(blockSize)
            if (prodDev.readSectors(0L, 1, mbrBuf, 0)) {
                val parts = UsbBotProtocol.parseMbrPartitions(mbrBuf)
                if (parts.isNotEmpty()) {
                    val p1 = parts.first()
                    scanStartLba = p1.startLba
                    val bootBuf = ByteArray(blockSize)
                    if (prodDev.readSectors(p1.startLba, 1, bootBuf, 0)) {
                        val fs = UsbBotProtocol.inspectBootSector(bootBuf)
                        emit("分区1: startLBA=${p1.startLba} | ${fs.fsType} (${fs.detail})")
                    }
                }
            }
            emit()

            if (mode == UsbProbeMode.QUICK) {
                runQuick512MbVerify(prodDev, scanStartLba, onProgress, ::emit)
            } else {
                runEndurance4m(prodDev, mode.enduranceSeconds, scanStartLba, blockSize, totalSectors, onProgress, ::emit)
            }
        } catch (ce: CancellationException) {
            emit("[CANCELLED] 用户已手动停止压测。")
            throw ce
        } catch (t: Throwable) {
            emit("[ERROR] ${t.javaClass.simpleName}: ${t.message}")
        } finally {
            runCatching { prodDev.close() }
        }

        sb.toString()
    }

    private suspend fun runQuick512MbVerify(
        prodDev: UsbBotBlockDevice,
        scanStartLba: Long,
        onProgress: (String) -> Unit,
        emit: (String) -> Unit
    ) {
        val verifyMb = 16
        val verifyBytes = verifyMb * 1024 * 1024
        val sectorsPerPass = verifyBytes / prodDev.blockSize
        val passes = 32 // 32 x 16MB = 512MB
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
            return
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
    }

    private suspend fun runEndurance4m(
        prodDev: UsbBotBlockDevice,
        holdSec: Int,
        scanStartLba: Long,
        blockSize: Int,
        totalSectors: Long,
        onProgress: (String) -> Unit,
        emit: (String) -> Unit
    ) {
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

        emit("--- 4分钟生产引擎耐力压测 (16KB安全分块 + 每750ms TUR保活 + 每2.25s读写1.25MB + 自动自愈) ---")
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
                        dataRounds, dataFailRounds + heartbeatFails, prodDev.resetCount, prodDev.reclaimCount
                    )
                )
            }

            if (tick % 3 == 0) {
                var ok = true
                for (k in 0 until 8) {
                    currentCoroutineContext().ensureActive()
                    if (lba > maxSafeLba) lba = scanStartLba.coerceAtMost(maxSafeLba)
                    if (prodDev.readSectors(lba, seqBlocks, seqBuf, 0)) {
                        totalBytes += seqBytes
                    } else {
                        ok = false
                        emit("[!] 第 ${elapsedSec}s 数据读失败 (lba=$lba)")
                        break
                    }
                    lba += seqBlocks
                }
                if (ok) {
                    val rLba = if (seekSpanEnd > scanStartLba) rng.nextLong(scanStartLba, seekSpanEnd) else 0L
                    if (prodDev.readSectors(rLba, seekBlocks, seekBuf, 0)) {
                        totalBytes += seekBytes
                    } else {
                        ok = false
                        emit("[!] 第 ${elapsedSec}s 随机读失败 (lba=$rLba)")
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
                val hbOk = prodDev.testUnitReady()
                heartbeats++
                if (!hbOk) {
                    heartbeatFails++
                    emit("[!] 第 ${elapsedSec}s TUR心跳异常")
                }
            }

            tick++
            val rem = holdEndMs - System.currentTimeMillis()
            if (rem > 0L) delay(minOf(KEEPALIVE_INTERVAL_MS, rem))
        }

        val totalSec = (System.currentTimeMillis() - holdStartMs) / 1000L
        val passed = dataFailRounds == 0 && heartbeatFails == 0
        emit("")
        emit("=== 4分钟耐力压测结论 ===")
        emit(
            String.format(
                Locale.US,
                "[%s] 坚持 %ds/%ds | 数据轮次=%d(失败=%d) | TUR心跳=%d(失败=%d) | 累计=%.1fMB | Heal=%d | Reset=%d | Reclaim=%d",
                if (passed) "PASS" else "FAIL",
                totalSec, holdSec, dataRounds, dataFailRounds, heartbeats, heartbeatFails,
                totalBytes / (1024.0 * 1024.0), prodDev.silentHealCount, prodDev.resetCount, prodDev.reclaimCount
            )
        )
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
                        val receivedDevice: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                        }
                        if (receivedDevice != null && receivedDevice.deviceId != device.deviceId) return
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
