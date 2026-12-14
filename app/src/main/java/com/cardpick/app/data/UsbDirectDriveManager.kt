package com.cardpick.app.data

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

data class UsbDirectSession(
    val sessionId: Long,
    val target: UsbBotTarget,
    val blockDevice: UsbBotBlockDevice,
    val fileSystem: UsbFileSystem,
    val displayLabel: String,
    val nodesByRelPath: ConcurrentHashMap<String, UsbFsNode> = ConcurrentHashMap()
) {
    fun buildUri(relativePath: String): Uri {
        val builder = Uri.Builder()
            .scheme(UsbDirectDriveManager.URI_SCHEME)
            .authority(sessionId.toString())
        relativePath.split('/').filter { it.isNotEmpty() }.forEach { seg ->
            builder.appendPath(seg)
        }
        return builder.build()
    }

    fun registerNode(node: UsbFsNode): Uri {
        nodesByRelPath[node.relativePath] = node
        return buildUri(node.relativePath)
    }
}

sealed class UsbMountResult {
    data object NoDevice : UsbMountResult()
    data class PermissionDenied(val target: UsbBotTarget, val timedOut: Boolean = false) : UsbMountResult()
    data class Mounted(val session: UsbDirectSession) : UsbMountResult()
    data class Failed(val reason: String) : UsbMountResult()
}

/**
 * Singleton lifecycle manager for CardPick's User-Space USB Direct-Drive Engine.
 *
 * Manages:
 * - UsbManager discovery & permission handshake
 * - Multi-LUN / exFAT / FAT32 mounting via [UsbBotBlockDevice] + [UsbFileSystem]
 * - Virtual `usbdirect://<sessionId>/<relPath>` URI resolution for [OtgThumbnailLoader],
 *   [PhotoRepository], and [XmpRatingStore]
 * - Clean interface release so Android `vold` can remount when needed (e.g. safe OS-level delete/XMP sync)
 */
object UsbDirectDriveManager {

    private const val TAG = "UsbDirectDriveManager"
    const val URI_SCHEME = "usbdirect"
    private const val ACTION_USB_DIRECT_PERM = "com.cardpick.app.USB_DIRECT_DRIVE_PERMISSION"

    private val sessionSeq = AtomicLong(1L)
    private val claimingFlag = AtomicBoolean(false)
    private val mountMutex = Mutex()

    @Volatile
    private var currentSession: UsbDirectSession? = null

    fun isDirectUri(uri: Uri): Boolean = uri.scheme == URI_SCHEME

    fun extractRelativePath(uri: Uri): String? {
        if (uri.scheme != URI_SCHEME) return null
        val path = uri.pathSegments.joinToString("/")
        return path.takeIf { it.isNotEmpty() }
    }

    fun getActiveSession(): UsbDirectSession? {
        val s = currentSession ?: return null
        return if (s.blockDevice.isClosed) null else s
    }

    /**
     * Returns true while we are actively claiming a USB interface or holding an active session.
     * Used to ignore Android's expected ACTION_MEDIA_UNMOUNTED / BAD_REMOVAL broadcasts triggered
     * when our own `claimInterface(force = true)` detaches kernel `usb-storage`.
     */
    fun isClaimingOrActive(): Boolean {
        return claimingFlag.get() || getActiveSession() != null
    }

    fun findConnectedDevice(context: Context): UsbBotTarget? {
        val usbManager = context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return null
        return UsbBotBlockDevice.findMassStorageTarget(usbManager)
    }

    fun hasPermission(context: Context, target: UsbBotTarget): Boolean {
        val usbManager = context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return false
        return usbManager.hasPermission(target.device)
    }

    suspend fun mountOrReuse(
        context: Context,
        requestPermissionIfNeeded: Boolean = true
    ): UsbMountResult = mountMutex.withLock {
        withContext(Dispatchers.IO) {
            mountOrReuseLocked(context, requestPermissionIfNeeded)
        }
    }

    private suspend fun mountOrReuseLocked(
        context: Context,
        requestPermissionIfNeeded: Boolean
    ): UsbMountResult {
        val appCtx = context.applicationContext
        val usbManager = appCtx.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return UsbMountResult.NoDevice

        val target = UsbBotBlockDevice.findMassStorageTarget(usbManager)
            ?: return UsbMountResult.NoDevice

        // Reuse live session for the exact same connected device
        val existing = getActiveSession()
        if (existing != null && existing.target.deviceKey == target.deviceKey) {
            return UsbMountResult.Mounted(existing)
        }

        if (!usbManager.hasPermission(target.device)) {
            if (!requestPermissionIfNeeded) {
                return UsbMountResult.PermissionDenied(target, timedOut = false)
            }
            val outcome = requestUsbPermission(appCtx, usbManager, target.device)
            if (outcome != UsbPermOutcome.GRANTED) {
                return UsbMountResult.PermissionDenied(
                    target = target,
                    timedOut = outcome == UsbPermOutcome.TIMED_OUT
                )
            }
        }

        claimingFlag.set(true)
        return try {
            // Release any previous stale session first
            releaseSessionInternal("re-mount")

            val opened = UsbBotBlockDevice.open(usbManager, target)
                ?: return UsbMountResult.Failed("无法接管 USB 读卡器或未检测到就绪存储卡")

            var activeDev = opened.first
            val lunCandidates = opened.second

            // Try mounting filesystems across all ready LUNs, preferring one containing DCIM/
            var bestDev: UsbBotBlockDevice? = null
            var bestFs: UsbFileSystem? = null
            var bestHasDcim = false

            for (cand in lunCandidates) {
                val devForLun = if (cand.lun == activeDev.lun) activeDev else activeDev.switchLun(cand)
                val fs = runCatching { UsbFileSystem.mountBestPartition(devForLun) }.getOrNull() ?: continue
                val hasDcim = runCatching {
                    fs.listRoot().any { it.isDirectory && it.name.equals("DCIM", ignoreCase = true) }
                }.getOrDefault(false)

                if (bestFs == null || (hasDcim && !bestHasDcim)) {
                    bestDev = devForLun
                    bestFs = fs
                    bestHasDcim = hasDcim
                    if (hasDcim) break
                }
            }

            if (bestDev == null || bestFs == null) {
                activeDev.close()
                return UsbMountResult.Failed("暂不支持该存储卡文件系统（需 exFAT 或 FAT32）")
            }

            activeDev = bestDev
            val volLabel = runCatching { bestFs.volumeLabel }.getOrNull()
                ?.takeIf { it.isNotBlank() && !it.equals("disk", ignoreCase = true) && !it.equals("NO NAME", ignoreCase = true) }
            val devLabel = target.displayName
            val finalLabel = "${volLabel ?: devLabel} · USB 直连"

            val session = UsbDirectSession(
                sessionId = sessionSeq.getAndIncrement(),
                target = target,
                blockDevice = activeDev,
                fileSystem = bestFs,
                displayLabel = finalLabel
            )
            currentSession = session

            val vidPid = String.format("0x%04X:0x%04X", target.device.vendorId, target.device.productId)
            val gb = activeDev.blockCount.toDouble() * activeDev.blockSize.toDouble() / (1024.0 * 1024.0 * 1024.0)
            val logMsg = "直驱就绪: $vidPid LUN${activeDev.lun} ${bestFs.fsType} %.1fGB (簇${bestFs.bytesPerCluster / 1024}KB)".format(gb)
            Log.i(TAG, logMsg)
            OtgDiagnostics.log("USB-DIRECT", logMsg)

            UsbMountResult.Mounted(session)
        } catch (t: Throwable) {
            Log.e(TAG, "USB Direct mount failed", t)
            releaseSessionInternal("mount-error")
            UsbMountResult.Failed(t.message ?: t.javaClass.simpleName)
        } finally {
            claimingFlag.set(false)
        }
    }

    /**
     * Re-indexes the filesystem node map after a safe OS-level write handoff re-mount,
     * so existing UI [SdPhoto] URIs continue resolving seamlessly.
     */
    fun refreshNodeIndex(session: UsbDirectSession) {
        val rootEntries = runCatching { session.fileSystem.listRoot() }.getOrDefault(emptyList())
        val dcim = rootEntries.firstOrNull { it.isDirectory && it.name.equals("DCIM", ignoreCase = true) }
        val startNodes = if (dcim != null) listOf(dcim) else rootEntries
        session.nodesByRelPath.clear()

        fun walk(dir: UsbFsNode, depth: Int) {
            if (depth > 4) return
            val children = runCatching { session.fileSystem.listNodeChildren(dir) }.getOrDefault(emptyList())
            for (c in children) {
                if (c.name.startsWith(".")) continue
                session.nodesByRelPath[c.relativePath] = c
                if (c.isDirectory) walk(c, depth + 1)
            }
        }
        for (n in startNodes) {
            session.nodesByRelPath[n.relativePath] = n
            if (n.isDirectory) walk(n, 0)
        }
    }

    fun openRandomAccess(uri: Uri): RandomAccessReader? {
        val session = getActiveSession() ?: return null
        val relPath = extractRelativePath(uri) ?: return null
        val node = session.nodesByRelPath[relPath] ?: return null
        if (node.isDirectory) return null
        return session.fileSystem.openRandomAccess(node)
    }

    fun openInputStream(uri: Uri, strictVerify: Boolean = false): InputStream? {
        val session = getActiveSession() ?: return null
        val relPath = extractRelativePath(uri) ?: return null
        val node = session.nodesByRelPath[relPath] ?: return null
        if (node.isDirectory) return null
        return session.fileSystem.openInputStream(node, strictVerify = strictVerify)
    }

    fun releaseSession(reason: String = "manual") {
        releaseSessionInternal(reason)
    }

    private fun releaseSessionInternal(reason: String) {
        val prev = currentSession
        currentSession = null
        if (prev != null) {
            Log.i(TAG, "Releasing USB Direct session #${prev.sessionId} (reason=$reason)")
            OtgDiagnostics.log("USB-DIRECT", "释放直驱会话 #${prev.sessionId} ($reason)")
            runCatching { prev.blockDevice.close() }
        }
    }

    fun describeState(): String {
        val s = getActiveSession() ?: return "USB直驱=未激活"
        val vidPid = String.format("0x%04X:0x%04X", s.target.device.vendorId, s.target.device.productId)
        return "USB直驱=在线($vidPid ${s.fileSystem.fsType} files=${s.nodesByRelPath.size} reset=${s.blockDevice.resetCount} reclaim=${s.blockDevice.reclaimCount} heal=${s.blockDevice.silentHealCount})"
    }

    private enum class UsbPermOutcome {
        GRANTED,
        DENIED,
        TIMED_OUT
    }

    private suspend fun requestUsbPermission(
        context: Context,
        usbManager: UsbManager,
        device: UsbDevice
    ): UsbPermOutcome {
        if (usbManager.hasPermission(device)) return UsbPermOutcome.GRANTED

        val granted: Boolean? = withTimeoutOrNull(60_000L) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (intent?.action != ACTION_USB_DIRECT_PERM) return
                        val ok = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        runCatching { context.unregisterReceiver(this) }
                        if (cont.isActive) cont.resume(ok)
                    }
                }

                val filter = IntentFilter(ACTION_USB_DIRECT_PERM)
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )

                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                val permIntent = Intent(ACTION_USB_DIRECT_PERM).setPackage(context.packageName)
                val pi = PendingIntent.getBroadcast(context, 9052, permIntent, flags)

                cont.invokeOnCancellation {
                    runCatching { context.unregisterReceiver(receiver) }
                }

                usbManager.requestPermission(device, pi)
            }
        }

        if (granted == true || usbManager.hasPermission(device)) return UsbPermOutcome.GRANTED
        return if (granted == null) UsbPermOutcome.TIMED_OUT else UsbPermOutcome.DENIED
    }
}
