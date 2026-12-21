package com.cardpick.app.data

import com.cardpick.app.R

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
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

/**
 * Snapshot of an active USB Direct session captured right before Safe Write Handoff so
 * [UsbDirectDriveManager.mountOrReuse] can preserve the same [sessionId] when reclaiming
 * the exact same physical SD card (preventing stale-session URI rejection on live UI lists)
 * while still minting a fresh [sessionId] if a different card was swapped in.
 */
data class UsbDirectHandoffAnchor(
    val sessionId: Long,
    val vendorId: Int,
    val productId: Int,
    val deviceKey: String,
    val volumeSerialNumber: String,
    val volumeId: String,
    val partitionStartLba: Long,
    val partitionSectorCount: Long
)

data class UsbDirectSession(
    val sessionId: Long,
    val target: UsbBotTarget,
    val blockDevice: UsbBotBlockDevice,
    @Volatile var fileSystem: UsbFileSystem,
    val displayLabel: String,
    val nodesByRelPath: ConcurrentHashMap<String, UsbFsNode> = ConcurrentHashMap()
) {
    val volumeId: String
        get() = fileSystem.volumeSerialNumber.ifBlank { displayLabel }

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
    private val internalTransitionFlag = AtomicBoolean(false)
    private val mountMutex = Mutex()
    internal val ioMutex = Mutex()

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

    fun setInternalTransition(active: Boolean) {
        internalTransitionFlag.set(active)
    }

    /**
     * Returns true while we are actively claiming a USB interface, running an internal
     * handoff/health-check transition, or holding an active session.
     * Used to ignore Android's expected ACTION_MEDIA_UNMOUNTED / BAD_REMOVAL broadcasts triggered
     * when our own `claimInterface(force = true)` detaches kernel `usb-storage`.
     */
    fun isClaimingOrActive(): Boolean {
        return claimingFlag.get() || internalTransitionFlag.get() || getActiveSession() != null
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

    fun captureHandoffAnchor(): UsbDirectHandoffAnchor? {
        val session = getActiveSession() ?: return null
        val fs = session.fileSystem
        return UsbDirectHandoffAnchor(
            sessionId = session.sessionId,
            vendorId = session.target.device.vendorId,
            productId = session.target.device.productId,
            deviceKey = session.target.deviceKey,
            volumeSerialNumber = fs.volumeSerialNumber,
            volumeId = session.volumeId,
            partitionStartLba = fs.partitionStartLba,
            partitionSectorCount = fs.partitionSectorCount
        )
    }

    internal fun shouldPreserveSessionIdOnReclaim(
        anchor: UsbDirectHandoffAnchor?,
        reclaimedVendorId: Int,
        reclaimedProductId: Int,
        reclaimedDeviceKey: String,
        reclaimedVolumeSerial: String,
        reclaimedVolumeId: String,
        reclaimedPartitionStartLba: Long,
        reclaimedPartitionSectorCount: Long
    ): Boolean {
        if (anchor == null) return false
        if (anchor.vendorId != reclaimedVendorId || anchor.productId != reclaimedProductId) return false
        if (anchor.partitionStartLba != reclaimedPartitionStartLba) return false
        if (anchor.partitionSectorCount != reclaimedPartitionSectorCount) return false
        val oldSerial = anchor.volumeSerialNumber.trim()
        val newSerial = reclaimedVolumeSerial.trim()
        if (oldSerial.isNotEmpty() || newSerial.isNotEmpty()) {
            return oldSerial == newSerial
        }
        return anchor.deviceKey == reclaimedDeviceKey &&
            anchor.volumeId.isNotBlank() &&
            anchor.volumeId == reclaimedVolumeId
    }

    suspend fun mountOrReuse(
        context: Context,
        requestPermissionIfNeeded: Boolean = true,
        preserveSessionAnchor: UsbDirectHandoffAnchor? = null
    ): UsbMountResult = mountMutex.withLock {
        withContext(Dispatchers.IO) {
            mountOrReuseLocked(context, requestPermissionIfNeeded, preserveSessionAnchor)
        }
    }

    private suspend fun mountOrReuseLocked(
        context: Context,
        requestPermissionIfNeeded: Boolean,
        preserveSessionAnchor: UsbDirectHandoffAnchor? = null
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
            // Release any previous stale session gracefully inside ioMutex before re-opening
            releaseSessionSafely("re-mount")

            val opened = UsbBotBlockDevice.open(usbManager, target)
                ?: return UsbMountResult.Failed(AppStrings.get(R.string.usb_err_mount_failed, "无法接管 USB 读卡器或未检测到存储卡"))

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
                return UsbMountResult.Failed(AppStrings.get(R.string.usb_err_unsupported_fs, "暂不支持该存储卡格式（需 exFAT 或 FAT32）"))
            }

            activeDev = bestDev
            val volLabel = runCatching { bestFs.volumeLabel }.getOrNull()
                ?.takeIf { it.isNotBlank() && !it.equals("disk", ignoreCase = true) && !it.equals("NO NAME", ignoreCase = true) }
            val devLabel = target.displayName
            val finalLabel = AppStrings.get(R.string.usb_label_direct_suffix, "%1\$s · USB 直连", volLabel ?: devLabel)

            val newVolumeId = bestFs.volumeSerialNumber.ifBlank { finalLabel }
            val preserveSessionId = shouldPreserveSessionIdOnReclaim(
                anchor = preserveSessionAnchor,
                reclaimedVendorId = target.device.vendorId,
                reclaimedProductId = target.device.productId,
                reclaimedDeviceKey = target.deviceKey,
                reclaimedVolumeSerial = bestFs.volumeSerialNumber,
                reclaimedVolumeId = newVolumeId,
                reclaimedPartitionStartLba = bestFs.partitionStartLba,
                reclaimedPartitionSectorCount = bestFs.partitionSectorCount
            )
            val assignedSessionId = if (preserveSessionId) {
                preserveSessionAnchor!!.sessionId
            } else {
                sessionSeq.getAndIncrement()
            }

            val session = UsbDirectSession(
                sessionId = assignedSessionId,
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
     * Re-mounts the pure-Kotlin read-only [UsbFileSystem] in-place after a direct FatFs write
     * transaction (dropping stale CachedFatTable entries in < 5 ms) and refreshes the full root
     * node index while keeping [session.sessionId] unchanged so UI `usbdirect://` URIs stay valid.
     */
    fun remountFileSystemInPlace(
        session: UsbDirectSession,
        dirtyParentDirs: Set<String>? = null
    ): Boolean {
        if (session.blockDevice.isClosed) return false
        val prevFs = session.fileSystem
        val freshFs = runCatching {
            UsbFileSystem.tryMountPartition(
                blockDevice = session.blockDevice,
                partStartLba = prevFs.partitionStartLba,
                partSectorCountHint = prevFs.partitionSectorCount
            ) ?: UsbFileSystem.mountBestPartition(session.blockDevice)
        }.getOrNull() ?: return false
        session.fileSystem = freshFs
        if (dirtyParentDirs.isNullOrEmpty() || !refreshDirtyDirectories(session, dirtyParentDirs)) {
            refreshNodeIndex(session)
        }
        return true
    }

    /**
     * Incrementally refreshes only the directories listed in [dirtyParentDirs] (e.g. `DCIM/100MSDCF`, `mods`)
     * instead of walking the entire SD card tree.
     * - If a target directory genuinely does not exist on the refreshed filesystem, any stale cached
     *   subtree for that path is pruned without forcing a full-card rescan.
     * - If an underlying filesystem listing call fails (I/O error), returns false so the caller
     *   automatically falls back to a full [refreshNodeIndex].
     */
    internal fun refreshDirtyDirectories(
        session: UsbDirectSession,
        dirtyParentDirs: Set<String>
    ): Boolean {
        val fs = session.fileSystem
        return refreshDirtyDirectoriesCore(
            nodesByRelPath = session.nodesByRelPath,
            dirtyParentDirs = dirtyParentDirs,
            listRoot = { runCatching { fs.listRoot() }.getOrNull() },
            listChildren = { node -> runCatching { fs.listNodeChildren(node) }.getOrNull() }
        )
    }

    internal fun refreshDirtyDirectoriesCore(
        nodesByRelPath: MutableMap<String, UsbFsNode>,
        dirtyParentDirs: Set<String>,
        listRoot: () -> List<UsbFsNode>?,
        listChildren: (UsbFsNode) -> List<UsbFsNode>?
    ): Boolean {
        val normalizedDirs = dirtyParentDirs
            .map { it.replace('\\', '/').trim().trim('/') }
            .distinct()
        if (normalizedDirs.isEmpty()) return false

        val cachedRoot = listRoot() ?: return false
        for (dirPath in normalizedDirs) {
            if (dirPath.isEmpty()) {
                pruneStaleNodesForDirtyDir(nodesByRelPath, "", cachedRoot)
                continue
            }
            val segments = dirPath.split('/').filter { it.isNotEmpty() }
            var currentEntries = cachedRoot
            var targetDirNode: UsbFsNode? = null
            var missingSegment = false
            for (seg in segments) {
                val matched = currentEntries.firstOrNull {
                    it.isDirectory && it.name.equals(seg, ignoreCase = true)
                }
                if (matched == null) {
                    missingSegment = true
                    break
                }
                nodesByRelPath[matched.relativePath] = matched
                targetDirNode = matched
                currentEntries = listChildren(matched) ?: return false
            }
            if (missingSegment || targetDirNode == null) {
                pruneAbsentDirectorySubtree(nodesByRelPath, dirPath)
                continue
            }
            pruneStaleNodesForDirtyDir(nodesByRelPath, dirPath, currentEntries)
        }
        return true
    }

    internal fun pruneAbsentDirectorySubtree(
        nodesByRelPath: MutableMap<String, UsbFsNode>,
        dirPath: String
    ) {
        val normDir = dirPath.replace('\\', '/').trim().trim('/')
        if (normDir.isEmpty()) return
        val prefix = "$normDir/"
        val stale = nodesByRelPath.keys.filter { key ->
            key.equals(normDir, ignoreCase = true) || key.startsWith(prefix, ignoreCase = true)
        }
        for (k in stale) {
            nodesByRelPath.remove(k)
        }
    }

    /**
     * Removes stale direct children under [dirPath] from [nodesByRelPath], cascading deletion
     * to nested descendants of any subdirectory that no longer exists in [freshChildren],
     * then inserts the refreshed children.
     */
    internal fun pruneStaleNodesForDirtyDir(
        nodesByRelPath: MutableMap<String, UsbFsNode>,
        dirPath: String,
        freshChildren: List<UsbFsNode>
    ) {
        val normDir = dirPath.replace('\\', '/').trim().trim('/')
        val prefix = if (normDir.isEmpty()) "" else "$normDir/"
        val freshDirLowerNames = freshChildren
            .asSequence()
            .filter { it.isDirectory && !it.name.startsWith(".") && !FatFsAtomicOperations.isInternalArtifactName(it.name) }
            .map { it.name.lowercase() }
            .toHashSet()

        val removedDirPrefixes = mutableListOf<String>()
        val staleKeys = mutableListOf<String>()
        for ((key, node) in nodesByRelPath) {
            val isDirectChild = if (normDir.isEmpty()) {
                !key.contains('/')
            } else {
                key.startsWith(prefix, ignoreCase = true) && !key.substring(prefix.length).contains('/')
            }
            if (isDirectChild) {
                staleKeys.add(key)
                if (node.isDirectory) {
                    val baseName = key.substringAfterLast('/')
                    if (baseName.lowercase() !in freshDirLowerNames) {
                        removedDirPrefixes.add("$key/")
                    }
                }
            }
        }
        if (removedDirPrefixes.isNotEmpty()) {
            for (key in nodesByRelPath.keys) {
                if (removedDirPrefixes.any { p -> key.startsWith(p, ignoreCase = true) }) {
                    staleKeys.add(key)
                }
            }
        }
        for (k in staleKeys) {
            nodesByRelPath.remove(k)
        }
        for (child in freshChildren) {
            if (child.name.startsWith(".") || FatFsAtomicOperations.isInternalArtifactName(child.name)) continue
            nodesByRelPath[child.relativePath] = child
        }
    }

    /**
     * Re-indexes the full root directory tree (DCIM/, CROP/, mods/, ZVC/, SOUNDS/, A7C_OFF, etc.)
     * after a write transaction or safe OS-level write handoff re-mount, so all UI URIs continue
     * resolving seamlessly without losing CROP/ or plugin paths.
     */
    fun refreshNodeIndex(session: UsbDirectSession) {
        val rootEntries = runCatching { session.fileSystem.listRoot() }.getOrDefault(emptyList())
        session.nodesByRelPath.clear()

        fun walk(dir: UsbFsNode, depth: Int) {
            if (depth > 4) return
            val children = runCatching { session.fileSystem.listNodeChildren(dir) }.getOrDefault(emptyList())
            for (c in children) {
                if (c.name.startsWith(".") || FatFsAtomicOperations.isInternalArtifactName(c.name)) continue
                session.nodesByRelPath[c.relativePath] = c
                if (c.isDirectory) walk(c, depth + 1)
            }
        }
        for (n in rootEntries) {
            if (n.name.startsWith(".") || FatFsAtomicOperations.isInternalArtifactName(n.name)) continue
            session.nodesByRelPath[n.relativePath] = n
            if (n.isDirectory) walk(n, 0)
        }
    }

    internal fun resolveNodeForSession(
        uriScheme: String?,
        uriAuthority: String?,
        relPath: String?,
        activeSessionId: Long,
        nodesByRelPath: Map<String, UsbFsNode>
    ): UsbFsNode? {
        if (uriScheme != URI_SCHEME) return null
        if (uriAuthority != activeSessionId.toString()) return null
        if (relPath.isNullOrEmpty()) return null
        val node = nodesByRelPath[relPath] ?: return null
        return if (node.isDirectory) null else node
    }

    fun openRandomAccess(uri: Uri): RandomAccessReader? {
        val session = getActiveSession() ?: return null
        val node = resolveNodeForSession(
            uriScheme = uri.scheme,
            uriAuthority = uri.authority,
            relPath = extractRelativePath(uri),
            activeSessionId = session.sessionId,
            nodesByRelPath = session.nodesByRelPath
        ) ?: return null
        return session.fileSystem.openRandomAccess(node)
    }

    fun openInputStream(uri: Uri, strictVerify: Boolean = false): InputStream? {
        val session = getActiveSession() ?: return null
        val node = resolveNodeForSession(
            uriScheme = uri.scheme,
            uriAuthority = uri.authority,
            relPath = extractRelativePath(uri),
            activeSessionId = session.sessionId,
            nodesByRelPath = session.nodesByRelPath
        ) ?: return null
        return session.fileSystem.openInputStream(node, strictVerify = strictVerify)
    }

    /**
     * Lightweight foreground resume check via SCSI TEST UNIT READY.
     * Returns true if no active session exists, if the session was concurrently replaced by a newer
     * mount, or if the expected session responds healthy; releases ONLY the probed stale session
     * inside [ioMutex] and returns false if that card/reader was unplugged in background.
     */
    suspend fun probeActiveSessionHealth(expectedSessionId: Long? = null): Boolean = withContext(Dispatchers.IO) {
        val session = getActiveSession() ?: return@withContext true
        if (expectedSessionId != null && session.sessionId != expectedSessionId) {
            return@withContext true
        }
        ioMutex.withLock {
            // If currentSession was legitimately replaced or released while waiting for ioMutex,
            // do NOT touch the new session and treat this stale probe as non-fatal.
            if (currentSession !== session) return@withLock true
            val alive = runCatching {
                !session.blockDevice.isClosed && session.blockDevice.testUnitReady()
            }.getOrDefault(false)
            if (!alive && currentSession === session) {
                OtgDiagnostics.log("USB-DIRECT", "回前台探活失败，自动释放失联直驱会话 #${session.sessionId}")
                releaseSessionInternal("resume-tur-failed")
            }
            alive
        }
    }

    fun releaseSession(reason: String = "manual") {
        releaseSessionInternal(reason)
    }

    /**
     * Waits for any active [UsbDirectWriteEngine] transaction holding [ioMutex] to finish
     * its short unmount+sync sequence before closing the underlying [UsbDeviceConnection].
     */
    suspend fun releaseSessionSafely(reason: String = "manual") {
        val locked = withTimeoutOrNull(5_000L) {
            ioMutex.withLock {
                releaseSessionInternal(reason)
            }
            true
        }
        if (locked == null) {
            releaseSessionInternal("$reason-timeout")
        }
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
        val dev = s.blockDevice
        val speed = if (dev.isSuperSpeed) "USB3" else "USB2"
        return "USB直驱=在线($vidPid $speed ${s.fileSystem.fsType} files=${s.nodesByRelPath.size} " +
            "reset=${dev.resetCount} reclaim=${dev.reclaimCount} heal=${dev.silentHealCount} " +
            "wBatch=${dev.writeBatchCount} wDisambig=${dev.writeReadDisambigCount} wRetry=${dev.writeVerifyRetryCount} " +
            "fua=${dev.supportsWriteFua} sync=${dev.supportsSyncCache})"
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
                        val receivedDevice: UsbDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                        }
                        if (receivedDevice != null && receivedDevice.deviceId != device.deviceId) return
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
