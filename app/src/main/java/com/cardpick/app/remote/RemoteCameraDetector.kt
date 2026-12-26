package com.cardpick.app.remote

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Passive, read-only USB discovery implementation for Sony Still Image / PTP cameras
 * (`VID == 0x054C` with an `interfaceClass == 0x06` interface carrying Bulk IN and Bulk OUT).
 *
 * Strictly obeys architecture safety rules:
 * - Never triggers `requestPermission()` automatically on USB attach or scan.
 * - Exposes explicit [requestPermission] to be called ONLY after an explicit user action.
 * - Unregisters dynamic broadcast receivers cleanly on [stop].
 */
class RemoteCameraDetector(
    context: Context,
    private val usbManager: UsbManager? = context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager,
) : RemoteCameraDiscovery {

    private val appContext: Context = context.applicationContext
    private val started = AtomicBoolean(false)
    private val _cameraDevice = MutableStateFlow<RemoteCameraDevice?>(null)
    override val cameraDevice: StateFlow<RemoteCameraDevice?> = _cameraDevice.asStateFlow()

    private val usbEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_DEVICE_DETACHED,
                -> {
                    // Read-only refresh from authoritative UsbManager.deviceList;
                    // MUST NOT call requestPermission() here.
                    refresh()
                }
            }
        }
    }

    override fun start() {
        if (!started.compareAndSet(false, true)) {
            refresh()
            return
        }
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(
            appContext,
            usbEventReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        refresh()
    }

    override fun stop() {
        if (!started.compareAndSet(true, false)) {
            return
        }
        runCatching { appContext.unregisterReceiver(usbEventReceiver) }
        _cameraDevice.value = null
    }

    /**
     * Re-scans `UsbManager.deviceList` without prompting for permission and updates [cameraDevice].
     */
    fun refresh(): RemoteCameraDevice? {
        val manager = usbManager ?: run {
            _cameraDevice.value = null
            return null
        }
        val previous = _cameraDevice.value
        val detected = scanDevices(manager)
        _cameraDevice.value = detected
        if (previous != detected) {
            if (detected != null) {
                val vid = RemoteException.formatCodeHex(detected.vendorId)
                val pid = RemoteException.formatCodeHex(detected.productId)
                RemoteLog.d(
                    "[USB] detected ${detected.displayName} (${detected.deviceName}, vid=$vid, pid=$pid, iface=${detected.interfaceId})",
                )
            } else if (previous != null) {
                RemoteLog.d("[USB] camera detached (${previous.deviceName})")
            }
        }
        return detected
    }

    /**
     * Resolves the live [UsbDevice] corresponding to [device], or `null` if detached.
     */
    fun findUsbDevice(device: RemoteCameraDevice): UsbDevice? {
        val manager = usbManager ?: return null
        val devices = manager.deviceList ?: return null
        val direct = devices[device.deviceName]
        if (direct != null &&
            direct.vendorId == device.vendorId &&
            direct.productId == device.productId
        ) {
            return direct
        }
        return devices.values.firstOrNull {
            it.deviceName == device.deviceName &&
                it.vendorId == device.vendorId &&
                it.productId == device.productId
        }
    }

    override fun hasPermission(device: RemoteCameraDevice): Boolean {
        val manager = usbManager ?: return false
        val usbDevice = findUsbDevice(device) ?: return false
        return manager.hasPermission(usbDevice)
    }

    /**
     * Explicitly requests Android USB permission for [device].
     * Callers MUST invoke this only in response to an explicit user gesture (e.g., tapping Connect).
     */
    override suspend fun requestPermission(device: RemoteCameraDevice): Boolean {
        val manager = usbManager ?: return false
        val usbDevice = findUsbDevice(device) ?: return false
        if (manager.hasPermission(usbDevice)) return true

        val granted: Boolean? = withTimeoutOrNull(PERMISSION_TIMEOUT_MS) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val settled = AtomicBoolean(false)
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (intent?.action != ACTION_USB_REMOTE_PERMISSION) return
                        val receivedDevice = extractUsbDevice(intent)
                        if (receivedDevice != null && receivedDevice.deviceId != usbDevice.deviceId) return
                        val ok = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        if (settled.compareAndSet(false, true)) {
                            runCatching { appContext.unregisterReceiver(this) }
                            if (cont.isActive) cont.resume(ok)
                        }
                    }
                }

                val filter = IntentFilter(ACTION_USB_REMOTE_PERMISSION)
                ContextCompat.registerReceiver(
                    appContext,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )

                val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                val permIntent = Intent(ACTION_USB_REMOTE_PERMISSION).setPackage(appContext.packageName)
                val pi = PendingIntent.getBroadcast(
                    appContext,
                    requestCodeSeq.incrementAndGet(),
                    permIntent,
                    flags,
                )

                cont.invokeOnCancellation {
                    if (settled.compareAndSet(false, true)) {
                        runCatching { appContext.unregisterReceiver(receiver) }
                    }
                }

                try {
                    RemoteLog.d("[USB] requesting permission for ${usbDevice.deviceName}")
                    manager.requestPermission(usbDevice, pi)
                } catch (_: Throwable) {
                    if (settled.compareAndSet(false, true)) {
                        runCatching { appContext.unregisterReceiver(receiver) }
                        if (cont.isActive) cont.resume(false)
                    }
                }
            }
        }

        val finalGranted = granted == true || manager.hasPermission(usbDevice)
        RemoteLog.d("[USB] permission result for ${usbDevice.deviceName}: granted=$finalGranted")
        return finalGranted
    }

    private fun scanDevices(manager: UsbManager): RemoteCameraDevice? {
        val devices = manager.deviceList?.values?.sortedBy { it.deviceName } ?: return null
        for (device in devices) {
            if (device.vendorId != RemoteUsbConstants.SONY_VENDOR_ID) continue
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                var hasBulkIn = false
                var hasBulkOut = false
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_IN) {
                            hasBulkIn = true
                        } else if (ep.direction == UsbConstants.USB_DIR_OUT) {
                            hasBulkOut = true
                        }
                    }
                }
                if (isSonyStillImageInterface(device.vendorId, iface.interfaceClass, hasBulkIn, hasBulkOut)) {
                    // Never read device.serialNumber here (throws SecurityException on Android 10+ without permission).
                    val productName = runCatching { device.productName }.getOrNull()
                    val manufacturerName = runCatching { device.manufacturerName }.getOrNull()
                    return RemoteCameraDevice(
                        deviceName = device.deviceName,
                        vendorId = device.vendorId,
                        productId = device.productId,
                        interfaceId = iface.id,
                        displayName = buildDisplayName(productName, manufacturerName, device.productId),
                    )
                }
            }
        }
        return null
    }

    private fun extractUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    companion object {
        private const val ACTION_USB_REMOTE_PERMISSION = "com.cardpick.app.remote.USB_PERMISSION"
        private const val PERMISSION_TIMEOUT_MS = 60_000L
        private val requestCodeSeq = AtomicInteger(9200)

        /**
         * Pure filter predicate: accepts only Sony (`0x054C`) Still Image / PTP (`0x06`)
         * interfaces exposing both Bulk IN and Bulk OUT endpoints.
         */
        internal fun isSonyStillImageInterface(
            vendorId: Int,
            interfaceClass: Int,
            hasBulkIn: Boolean,
            hasBulkOut: Boolean,
        ): Boolean {
            return vendorId == RemoteUsbConstants.SONY_VENDOR_ID &&
                interfaceClass == RemoteUsbConstants.USB_CLASS_STILL_IMAGE &&
                hasBulkIn &&
                hasBulkOut
        }

        /**
         * Produces a human-readable camera label without requiring USB permission or serial access.
         */
        internal fun buildDisplayName(
            productName: String?,
            manufacturerName: String?,
            productId: Int,
        ): String {
            val prod = productName?.trim().orEmpty()
            val mfg = manufacturerName?.trim().orEmpty()
            val pidHex = String.format(Locale.US, "0x%04X", productId and 0xFFFF)
            return when {
                prod.isNotEmpty() -> prod
                mfg.isNotEmpty() -> "$mfg PTP ($pidHex)"
                else -> "Sony Camera ($pidHex)"
            }
        }
    }
}
