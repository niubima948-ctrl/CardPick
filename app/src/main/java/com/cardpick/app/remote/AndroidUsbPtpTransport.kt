package com.cardpick.app.remote

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Resolved endpoints belonging to a USB Still Image / PTP interface (`class 0x06`).
 */
data class UsbPtpEndpoints(
    val usbInterface: UsbInterface,
    val bulkOut: UsbEndpoint,
    val bulkIn: UsbEndpoint,
    val interruptIn: UsbEndpoint?,
)

/**
 * Android `UsbManager` implementation of [PtpTransport] using synchronous Bulk transfers
 * bounded by Android `libusbhost`'s 16 KiB single-URB ceiling.
 *
 * Completely independent from `UsbDirectDriveManager` (no shared locks or state).
 * Calling [close] is idempotent and strictly performs `releaseInterface()` then `close()`.
 */
class AndroidUsbPtpTransport private constructor(
    private val connection: UsbDeviceConnection,
    val endpoints: UsbPtpEndpoints,
    commandTimeoutMs: Int,
    dataTimeoutMs: Int,
) : PtpTransport {

    private val ioLock = Any()
    private val closed = AtomicBoolean(false)
    private val zlpDummy = ByteArray(1)

    private val pipe = object : PtpBulkPipe {
        override val maxPacketSizeOut: Int = endpoints.bulkOut.maxPacketSize.coerceAtLeast(1)
        override val maxPacketSizeIn: Int = endpoints.bulkIn.maxPacketSize.coerceAtLeast(1)
        override val maxChunkBytes: Int = USBFS_MAX_CHUNK_BYTES

        override fun writeBulk(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Int): Int {
            if (closed.get()) return -1
            return if (length == 0) {
                // Pass a 1-byte backing array with length=0 to avoid JNI zero-length edge cases.
                connection.bulkTransfer(endpoints.bulkOut, zlpDummy, 0, 0, timeoutMs)
            } else {
                connection.bulkTransfer(endpoints.bulkOut, buffer, offset, length, timeoutMs)
            }
        }

        override fun readBulk(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Int): Int {
            if (closed.get()) return -1
            return connection.bulkTransfer(endpoints.bulkIn, buffer, offset, length, timeoutMs)
        }

        override fun isDeviceConnected(): Boolean = !closed.get()
    }

    private val engine = PtpBulkTransactionEngine(
        pipe = pipe,
        commandTimeoutMs = commandTimeoutMs,
        dataTimeoutMs = dataTimeoutMs,
        logger = RemoteLog::d,
    )

    /** Optional Interrupt IN endpoint preserved for Phase 2 event handling. */
    val interruptInEndpoint: UsbEndpoint?
        get() = endpoints.interruptIn

    val isClosed: Boolean
        get() = closed.get()

    override val lastResponseCode: Int
        get() = engine.lastResponseCode

    override val lastResponseParams: IntArray
        get() = engine.lastResponseParams

    override fun executeCommand(
        code: Int,
        params: IntArray,
        dataOut: ByteArray?,
        onDataChunk: ((buffer: ByteArray, offset: Int, length: Int) -> Unit)?,
    ): PtpResponse {
        synchronized(ioLock) {
            if (closed.get()) {
                throw RemoteException(
                    kind = RemoteErrorKind.DEVICE_DISCONNECTED,
                    message = "PTP USB transport is closed",
                )
            }
            return engine.executeCommand(
                code = code,
                params = params,
                dataOut = dataOut,
                onDataChunk = onDataChunk,
            )
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        // Intentionally do NOT block on ioLock so detach/exit promptly aborts any active URB.
        runCatching { connection.releaseInterface(endpoints.usbInterface) }
        runCatching { connection.close() }
        RemoteLog.d("[USB] transport closed (iface=${endpoints.usbInterface.id})")
    }

    companion object {
        /** Android `libusbhost` `MAX_USBFS_BUFFER_SIZE` single-URB ceiling (16 KiB). */
        const val USBFS_MAX_CHUNK_BYTES: Int = 16 * 1024
        const val DEFAULT_COMMAND_TIMEOUT_MS: Int = 5_000
        const val DEFAULT_DATA_TIMEOUT_MS: Int = 15_000

        /**
         * Scans [device] for a Still Image / PTP interface (`interfaceClass == 0x06`) with
         * Bulk IN and Bulk OUT endpoints (plus optional Interrupt IN).
         */
        fun findPtpEndpoints(
            device: UsbDevice,
            preferredInterfaceId: Int? = null,
        ): UsbPtpEndpoints? {
            var fallback: UsbPtpEndpoints? = null
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass != RemoteUsbConstants.USB_CLASS_STILL_IMAGE) continue
                var bulkOut: UsbEndpoint? = null
                var bulkIn: UsbEndpoint? = null
                var interruptIn: UsbEndpoint? = null
                for (e in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(e)
                    when {
                        ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                            ep.direction == UsbConstants.USB_DIR_OUT &&
                            bulkOut == null -> bulkOut = ep

                        ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                            ep.direction == UsbConstants.USB_DIR_IN &&
                            bulkIn == null -> bulkIn = ep

                        ep.type == UsbConstants.USB_ENDPOINT_XFER_INT &&
                            ep.direction == UsbConstants.USB_DIR_IN &&
                            interruptIn == null -> interruptIn = ep
                    }
                }
                if (bulkOut != null && bulkIn != null) {
                    val resolved = UsbPtpEndpoints(
                        usbInterface = iface,
                        bulkOut = bulkOut,
                        bulkIn = bulkIn,
                        interruptIn = interruptIn,
                    )
                    if (preferredInterfaceId == null || iface.id == preferredInterfaceId) {
                        return resolved
                    }
                    if (fallback == null) {
                        fallback = resolved
                    }
                }
            }
            return fallback
        }

        /**
         * Opens and claims the Still Image / PTP interface on an already-permitted [device].
         */
        fun open(
            usbManager: UsbManager,
            device: UsbDevice,
            preferredInterfaceId: Int? = null,
            commandTimeoutMs: Int = DEFAULT_COMMAND_TIMEOUT_MS,
            dataTimeoutMs: Int = DEFAULT_DATA_TIMEOUT_MS,
        ): AndroidUsbPtpTransport {
            if (!usbManager.hasPermission(device)) {
                throw RemoteException(
                    kind = RemoteErrorKind.PERMISSION_DENIED,
                    message = "USB permission not granted for ${device.deviceName}",
                )
            }
            val endpoints = findPtpEndpoints(device, preferredInterfaceId)
                ?: throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "No Still Image / PTP (class 0x06) Bulk interface found on ${device.deviceName}",
                )
            val connection = usbManager.openDevice(device)
                ?: throw RemoteException(
                    kind = RemoteErrorKind.USB_IO_ERROR,
                    message = "Failed to open USB device ${device.deviceName}",
                )
            val claimed = runCatching { connection.claimInterface(endpoints.usbInterface, true) }
                .getOrDefault(false)
            if (!claimed) {
                runCatching { connection.close() }
                throw RemoteException(
                    kind = RemoteErrorKind.USB_IO_ERROR,
                    message = "Failed to claim PTP interface ${endpoints.usbInterface.id} on ${device.deviceName}",
                )
            }
            val intEp = endpoints.interruptIn
            val intDesc = if (intEp != null) {
                "0x${intEp.address.toString(16)}(mps=${intEp.maxPacketSize})"
            } else {
                "none"
            }
            RemoteLog.d(
                "[USB] opened ${device.deviceName} iface=${endpoints.usbInterface.id} " +
                    "bulkOut=0x${endpoints.bulkOut.address.toString(16)}(mps=${endpoints.bulkOut.maxPacketSize}) " +
                    "bulkIn=0x${endpoints.bulkIn.address.toString(16)}(mps=${endpoints.bulkIn.maxPacketSize}) " +
                    "intIn=$intDesc",
            )
            return AndroidUsbPtpTransport(
                connection = connection,
                endpoints = endpoints,
                commandTimeoutMs = commandTimeoutMs,
                dataTimeoutMs = dataTimeoutMs,
            )
        }

        /**
         * Convenience overload resolving the live [UsbDevice] for [remoteDevice] via [context].
         */
        fun open(
            context: Context,
            remoteDevice: RemoteCameraDevice,
            commandTimeoutMs: Int = DEFAULT_COMMAND_TIMEOUT_MS,
            dataTimeoutMs: Int = DEFAULT_DATA_TIMEOUT_MS,
        ): AndroidUsbPtpTransport {
            val usbManager = context.applicationContext.getSystemService(Context.USB_SERVICE) as? UsbManager
                ?: throw RemoteException(
                    kind = RemoteErrorKind.USB_IO_ERROR,
                    message = "Android UsbManager service unavailable",
                )
            val devices = usbManager.deviceList
            val usbDevice = devices?.get(remoteDevice.deviceName)?.takeIf {
                it.vendorId == remoteDevice.vendorId && it.productId == remoteDevice.productId
            } ?: devices?.values?.firstOrNull {
                it.deviceName == remoteDevice.deviceName &&
                    it.vendorId == remoteDevice.vendorId &&
                    it.productId == remoteDevice.productId
            } ?: throw RemoteException(
                kind = RemoteErrorKind.DEVICE_DISCONNECTED,
                message = "USB camera ${remoteDevice.displayName} is no longer connected",
            )
            return open(
                usbManager = usbManager,
                device = usbDevice,
                preferredInterfaceId = remoteDevice.interfaceId,
                commandTimeoutMs = commandTimeoutMs,
                dataTimeoutMs = dataTimeoutMs,
            )
        }
    }
}
