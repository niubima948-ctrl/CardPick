package com.cardpick.app.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

data class OtgDiagEvent(
    val timeStr: String,
    val tag: String,
    val detail: String
)

object OtgDiagnostics {

    private const val MAX_EVENTS = 150
    private val events = ArrayDeque<OtgDiagEvent>(MAX_EVENTS)
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun log(tag: String, detail: String) {
        val ts = timeFmt.format(Date())
        if (events.size >= MAX_EVENTS) {
            events.removeFirst()
        }
        events.addLast(OtgDiagEvent(ts, tag, detail))
    }

    @Synchronized
    fun getRecentEvents(limit: Int = 40): List<OtgDiagEvent> {
        val list = events.toList()
        return if (list.size > limit) list.takeLast(limit) else list
    }

    @Synchronized
    fun clearEvents() {
        events.clear()
    }

    fun probeUriHealth(context: Context, uri: Uri): String {
        return try {
            when {
                UsbDirectDriveManager.isDirectUri(uri) -> UsbDirectDriveManager.describeState()
                uri.scheme == "file" -> {
                    val path = uri.path ?: return "path=null"
                    val f = File(path)
                    val parent = f.parentFile
                    val volState = runCatching { Environment.getExternalStorageState(f) }.getOrDefault("?")
                    "exists=${f.exists()} canRead=${f.canRead()} len=${runCatching { f.length() }.getOrDefault(-1L)} parentExists=${parent?.exists()} volState=$volState"
                }
                else -> {
                    val pfdOk = runCatching {
                        context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
                    }.getOrElse { -2L }
                    "safStatSize=$pfdOk"
                }
            }
        } catch (t: Throwable) {
            "probeErr=${t.javaClass.simpleName}:${t.message?.take(40)}"
        }
    }

    private fun formatVolumes(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "API<30"
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager ?: return "sm=null"
        val vols = sm.storageVolumes
        return vols.joinToString(" | ") { v ->
            val dirPath = runCatching { v.directory?.absolutePath }.getOrNull() ?: "null"
            val desc = runCatching { v.getDescription(context) }.getOrNull() ?: "?"
            "[$desc rem=${v.isRemovable} state=${v.state} uuid=${v.uuid} dir=$dirPath]"
        }
    }

    /**
     * Runs a controlled 4-mode OTG diagnostic benchmark on up to 3 real photos from the SD card,
     * serialized through the single-concurrency OTG semaphore, and produces a compact text report.
     */
    suspend fun runDiagnosticSuite(
        context: Context,
        photos: List<SdPhoto>,
        autoDir: File?,
        treeUri: Uri?,
        onProgress: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val sb = StringBuilder()

        sb.appendLine("=== CardPick OTG 读写诊断报告 (v2.5.4) ===")
        sb.appendLine("时间: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
        sb.appendLine("机型: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("系统: ${Build.DISPLAY}")
        val activeUsb = UsbDirectDriveManager.getActiveSession()
        sb.appendLine(
            "模式: " + when {
                activeUsb != null -> UsbDirectDriveManager.describeState()
                autoDir != null -> "file:// 直连 (${autoDir.absolutePath})"
                treeUri != null -> "SAF ($treeUri)"
                else -> "未挂载"
            }
        )
        sb.appendLine("照片总数: ${photos.size}")
        sb.appendLine("存储卷: ${formatVolumes(appCtx)}")
        sb.appendLine()

        if (photos.isEmpty()) {
            sb.appendLine("[!] 当前未扫描到照片，请插卡并识别目录后再运行诊断。")
            appendRecentLogs(sb)
            return@withContext sb.toString()
        }

        // Pick 3 spread-out sample photos (first, middle, last)
        val samples = linkedSetOf(
            photos.first(),
            photos[photos.size / 2],
            photos.last()
        ).toList()

        OtgThumbnailLoader.withHighPriorityOtg {
            // Exp 1: Sequential 64KB buffer on up to 3 photos
            sb.appendLine("--- 实验1: 64KB 顺序全文件读取 (${samples.size} 张) ---")
            samples.forEachIndexed { idx, p ->
                withContext(Dispatchers.Main) { onProgress("实验 1/4: 64KB 顺序读 (${idx + 1}/${samples.size}) ${p.name}") }
                sb.appendLine(runSeqReadTest(appCtx, p, bufferSize = 64 * 1024, paceEveryBytes = 0L, paceMs = 0L))
            }
            sb.appendLine()

            // Exp 2: Sequential 16KB small buffer + 1ms pacing every 256KB on first sample
            val target = samples.first()
            sb.appendLine("--- 实验2: 16KB 小块+限速顺序读 (${target.name}) ---")
            withContext(Dispatchers.Main) { onProgress("实验 2/4: 16KB 小块+限速读 ${target.name}") }
            sb.appendLine(runSeqReadTest(appCtx, target, bufferSize = 16 * 1024, paceEveryBytes = 256 * 1024L, paceMs = 1L))
            sb.appendLine()

            // Exp 3: Repeat-read same photo 3 times to distinguish bad-sector vs random USB/FUSE drop
            sb.appendLine("--- 实验3: 同文件连续重读 3 次 (${target.name}) ---")
            for (round in 1..3) {
                withContext(Dispatchers.Main) { onProgress("实验 3/4: 连续重读第 $round/3 次 ${target.name}") }
                sb.appendLine("第${round}次: " + runSeqReadTest(appCtx, target, bufferSize = 64 * 1024, paceEveryBytes = 0L, paceMs = 0L))
                delay(80L)
            }
            sb.appendLine()

            // Exp 4: 128KB header prefetch + RandomAccess seek MPF read
            sb.appendLine("--- 实验4: 128KB 预读头 + MPF Seek (${samples.size} 张) ---")
            samples.forEachIndexed { idx, p ->
                withContext(Dispatchers.Main) { onProgress("实验 4/4: MPF Seek (${idx + 1}/${samples.size}) ${p.name}") }
                sb.appendLine(runMpfSeekTest(appCtx, p))
            }
            sb.appendLine()
        }

        appendRecentLogs(sb)
        sb.toString()
    }

    private fun runSeqReadTest(
        context: Context,
        photo: SdPhoto,
        bufferSize: Int,
        paceEveryBytes: Long,
        paceMs: Long
    ): String {
        val startNs = System.nanoTime()
        var totalRead = 0L
        var sincePace = 0L
        var soiOk = false
        var tail = ByteArray(OtgIoEngine.EOI_TAIL_SCAN_BYTES)
        var tailLen = 0
        val head = ByteArray(2)
        var headFilled = 0

        return try {
            val stream = OtgThumbnailLoader.openStreamStatic(context, photo.uri)
            if (stream == null) {
                val probe = probeUriHealth(context, photo.uri)
                return "${photo.name} | FAIL openStream=null | $probe"
            }
            val buf = ByteArray(bufferSize)
            stream.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    if (n == 0) continue
                    if (headFilled < 2) {
                        val take = minOf(2 - headFilled, n)
                        System.arraycopy(buf, 0, head, headFilled, take)
                        headFilled += take
                    }
                    if (n >= OtgIoEngine.EOI_TAIL_SCAN_BYTES) {
                        System.arraycopy(buf, n - OtgIoEngine.EOI_TAIL_SCAN_BYTES, tail, 0, OtgIoEngine.EOI_TAIL_SCAN_BYTES)
                        tailLen = OtgIoEngine.EOI_TAIL_SCAN_BYTES
                    } else if (tailLen + n <= OtgIoEngine.EOI_TAIL_SCAN_BYTES) {
                        System.arraycopy(buf, 0, tail, tailLen, n)
                        tailLen += n
                    } else {
                        val keep = OtgIoEngine.EOI_TAIL_SCAN_BYTES - n
                        System.arraycopy(tail, tailLen - keep, tail, 0, keep)
                        System.arraycopy(buf, 0, tail, keep, n)
                        tailLen = OtgIoEngine.EOI_TAIL_SCAN_BYTES
                    }
                    totalRead += n
                    if (paceEveryBytes > 0L && paceMs > 0L) {
                        sincePace += n
                        if (sincePace >= paceEveryBytes) {
                            sincePace = 0L
                            Thread.sleep(paceMs)
                        }
                    }
                }
            }
            soiOk = OtgIoEngine.hasJpegSoi(head, headFilled)
            val eoiOk = OtgIoEngine.hasJpegEoi(tail, tailLen)
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val mbps = (totalRead.toDouble() / (1024.0 * 1024.0)) / (elapsedMs.toDouble() / 1000.0)
            val status = if (totalRead == photo.sizeBytes && soiOk && eoiOk) "OK" else "MISMATCH"
            String.format(
                Locale.US,
                "%s | %s | %d/%d B | %.1f MB/s (%dms) | SOI=%b EOI=%b",
                photo.name, status, totalRead, photo.sizeBytes, mbps, elapsedMs, soiOk, eoiOk
            )
        } catch (t: Throwable) {
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            val probe = probeUriHealth(context, photo.uri)
            val pct = if (photo.sizeBytes > 0L) (totalRead * 100L / photo.sizeBytes) else -1L
            "${photo.name} | ERROR@${totalRead}B(${pct}%) ${elapsedMs}ms | ${t.javaClass.simpleName}: ${t.message} | $probe"
        }
    }

    private fun runMpfSeekTest(context: Context, photo: SdPhoto): String {
        val startNs = System.nanoTime()
        return try {
            val reader: RandomAccessReader = when {
                UsbDirectDriveManager.isDirectUri(photo.uri) -> {
                    UsbDirectDriveManager.openRandomAccess(photo.uri)
                        ?: return "${photo.name} | FAIL usbdirect=null"
                }
                photo.uri.scheme == "file" -> {
                    val f = File(photo.uri.path ?: return "${photo.name} | FAIL path=null")
                    val raf = RandomAccessFile(f, "r")
                    object : RandomAccessReader {
                        override val length: Long = raf.length()
                        override fun readAt(offset: Long, buffer: ByteArray, destOffset: Int, count: Int): Int {
                            if (offset < 0L || offset >= length) return -1
                            raf.seek(offset)
                            var tot = 0
                            while (tot < count) {
                                val n = raf.read(buffer, destOffset + tot, count - tot)
                                if (n <= 0) break
                                tot += n
                            }
                            return tot
                        }
                        override fun close() = raf.close()
                    }
                }
                else -> {
                    val pfd = context.contentResolver.openFileDescriptor(photo.uri, "r")
                        ?: return "${photo.name} | FAIL pfd=null"
                    val fis = FileInputStream(pfd.fileDescriptor)
                    val ch = fis.channel
                    object : RandomAccessReader {
                        override val length: Long = runCatching { ch.size() }.getOrDefault(-1L)
                        override fun readAt(offset: Long, buffer: ByteArray, destOffset: Int, count: Int): Int {
                            val bb = java.nio.ByteBuffer.wrap(buffer, destOffset, count)
                            var pos = offset
                            var tot = 0
                            while (tot < count) {
                                val n = ch.read(bb, pos)
                                if (n <= 0) break
                                pos += n
                                tot += n
                            }
                            return tot
                        }
                        override fun close() {
                            runCatching { fis.close() }
                            runCatching { pfd.close() }
                        }
                    }
                }
            }

            reader.use { r ->
                val meta = OtgIoEngine.parseHeaderWithPrefetch(r)
                val mpf = meta.mpfPreview
                if (mpf == null) {
                    val ms = (System.nanoTime() - startNs) / 1_000_000L
                    return "${photo.name} | NO_MPF (${ms}ms) orient=${meta.orientationDegrees}"
                }
                val bytes = ByteArray(mpf.size)
                val read = r.readAt(mpf.offset, bytes, 0, mpf.size)
                val soi = OtgIoEngine.hasJpegSoi(bytes, read)
                val eoi = OtgIoEngine.hasJpegEoi(bytes, read)
                val ms = (System.nanoTime() - startNs) / 1_000_000L
                val ok = (read == mpf.size && soi && eoi)
                "${photo.name} | ${if (ok) "OK" else "BAD_MPF"} | read=$read/${mpf.size}B @${mpf.offset} (${ms}ms) SOI=$soi EOI=$eoi"
            }
        } catch (t: Throwable) {
            val ms = (System.nanoTime() - startNs) / 1_000_000L
            val probe = probeUriHealth(context, photo.uri)
            "${photo.name} | ERROR (${ms}ms) | ${t.javaClass.simpleName}: ${t.message} | $probe"
        }
    }

    private fun appendRecentLogs(sb: StringBuilder) {
        val recent = getRecentEvents(35)
        sb.appendLine("--- 最近实时 OTG 事件日志 (${recent.size} 条) ---")
        if (recent.isEmpty()) {
            sb.appendLine("(暂无异常或事件记录)")
        } else {
            recent.forEach { ev ->
                sb.appendLine("${ev.timeStr} [${ev.tag}] ${ev.detail}")
            }
        }
    }
}
