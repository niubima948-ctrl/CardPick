package com.cardpick.app.remote

import kotlinx.coroutines.flow.StateFlow
import java.io.Closeable
import java.util.Locale

/**
 * Shared USB identifiers used for passive, read-only Sony camera detection.
 */
object RemoteUsbConstants {
    /** Sony Corporation USB Vendor ID. */
    const val SONY_VENDOR_ID: Int = 0x054C

    /** USB Still Image / PTP interface class code. */
    const val USB_CLASS_STILL_IMAGE: Int = 0x06
}

/**
 * Lightweight descriptor of a detected Sony Still Image / PTP USB camera interface.
 */
data class RemoteCameraDevice(
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val interfaceId: Int,
    val displayName: String,
)

/**
 * Supported media file categories returned by `NativeT.mod` (`0x923C`).
 */
enum class RemoteFileKind {
    JPEG,
    RAW,
    MP4,
}

/**
 * Metadata for an individual file belonging to a [RemoteContentItem].
 */
data class RemoteFileEntry(
    val fileId: Int,
    val path: String,
    val fileName: String,
    val formatCode: Int,
    val sizeBytes: Long,
    val kind: RemoteFileKind,
)

/**
 * Logical content record from `NativeT.mod` (`0x923C` `ContentInfoList`).
 *
 * [contentId] stores the unsigned 32-bit FNV hash non-negatively in `0L..0xFFFF_FFFFL`
 * because `rt_core.h`'s `hash_id` may set bit 31. Protocol callers should pass
 * `contentId.toInt()` when encoding PTP 32-bit command parameters.
 */
data class RemoteContentItem(
    val contentId: Long,
    val folderNum: Int,
    val fileNum: Int,
    val createdUtcMs: Long,
    val modifiedUtcMs: Long,
    val createdLocalMs: Long,
    val modifiedLocalMs: Long,
    val isProtected: Boolean,
    val files: List<RemoteFileEntry>,
) {
    /** Primary JPEG file if present (including the JPEG half of a RAW+JPG pair). */
    val primaryJpeg: RemoteFileEntry?
        get() = files.firstOrNull { it.kind == RemoteFileKind.JPEG }

    /** Primary RAW file if present. */
    val primaryRaw: RemoteFileEntry?
        get() = files.firstOrNull { it.kind == RemoteFileKind.RAW }

    /** Primary MP4 video file if present. */
    val primaryVideo: RemoteFileEntry?
        get() = files.firstOrNull { it.kind == RemoteFileKind.MP4 }

    /** Preferred file for preview/thumbnail display (JPEG first, otherwise first entry). */
    val displayFile: RemoteFileEntry?
        get() = primaryJpeg ?: files.firstOrNull()
}

/**
 * Categorized failure modes for Sony Remote Transfer (Mode 2) / `NativeT.mod` protocol
 * responses plus transport, permission, and lifecycle errors.
 */
enum class RemoteErrorKind {
    /** Handshake returned `0x8219` / `0x2005` / `0x201D`: Mode 2 is not armed/enabled. */
    MODE2_NOT_ENABLED,

    /** Transient `0x2019` during Live View or polling; retry with short backoff. */
    DEVICE_BUSY,

    /** `0x2019` during `0x923B`/`0x923C`: SD card may exceed 2,048-file cap or be busy. */
    CATALOG_LIMIT_OR_BUSY,

    /** `0x2013`: SD card missing or unmounted. */
    NO_STORAGE_CARD,

    /** `0x2009`: file changed or deleted; refresh the catalog. */
    ITEM_INVALIDATED,

    /** `0x2010`: no embedded thumbnail; UI should show a placeholder icon. */
    NO_THUMBNAIL,

    /** Android USB permission was denied or not yet granted. */
    PERMISSION_DENIED,

    /** USB device detached or lost during operation. */
    DEVICE_DISCONNECTED,

    /** Bulk transfer failure, timeout, or underlying I/O error. */
    USB_IO_ERROR,

    /** Malformed PTP container, bounds violation, or unexpected payload format. */
    PROTOCOL_ERROR,

    /** `0x2003` or command issued while no active session is open. */
    SESSION_CLOSED,

    /** `0x200F` (`PTP_DENIED`). */
    ACCESS_DENIED,

    /** `0x2005` outside the Mode 2 handshake phase. */
    UNSUPPORTED_OPERATION,

    /** Unmapped or unexpected response code/error. */
    UNKNOWN,
}

/**
 * Typed exception carrying the categorized [kind] and optional raw hexadecimal PTP code.
 */
class RemoteException(
    val kind: RemoteErrorKind,
    val codeHex: String? = null,
    override val message: String,
    cause: Throwable? = null,
    val responseCode: Int? = null,
) : Exception(message, cause) {
    companion object {
        /** Formats a 16-bit PTP response/operation code as uppercase `0xXXXX`. */
        fun formatCodeHex(code: Int): String =
            String.format(Locale.US, "0x%04X", code and 0xFFFF)
    }
}

/**
 * High-level lifecycle state of a USB Remote Transfer session.
 */
sealed interface RemoteSessionState {
    /** No active session. */
    data object Idle : RemoteSessionState

    /** Permission or Mode 2 handshake is in progress. */
    data class Connecting(
        val device: RemoteCameraDevice? = null,
        val stage: String = "",
    ) : RemoteSessionState

    /** Mode 2 session established and ready for Live View, shutter, and transfer. */
    data class Ready(
        val device: RemoteCameraDevice? = null,
        val modelName: String = "",
        val firmwareVersion: String = "",
        val contentsTransferSupported: Boolean = true,
    ) : RemoteSessionState

    /** Session failed or encountered a terminal/surfaced error. */
    data class Error(
        val kind: RemoteErrorKind,
        val codeHex: String? = null,
        val message: String,
        val recoverable: Boolean = true,
    ) : RemoteSessionState
}

/**
 * Decoded JPEG Live View frame returned by `0x1009 GetObject(0xFFFFC002)`.
 */
data class RemoteLiveViewFrame(
    val jpegBytes: ByteArray,
    val width: Int,
    val height: Int,
    val timestampMs: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RemoteLiveViewFrame) return false
        return jpegBytes.contentEquals(other.jpegBytes) &&
            width == other.width &&
            height == other.height &&
            timestampMs == other.timestampMs
    }

    override fun hashCode(): Int {
        var result = jpegBytes.contentHashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + timestampMs.hashCode()
        return result
    }
}

/**
 * Parsed PTP Response container returned by [PtpTransport.executeCommand].
 */
data class PtpResponse(
    val code: Int,
    val transactionId: Int = 0,
    val params: IntArray = IntArray(0),
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PtpResponse) return false
        return code == other.code &&
            transactionId == other.transactionId &&
            params.contentEquals(other.params)
    }

    override fun hashCode(): Int {
        var result = code
        result = 31 * result + transactionId
        result = 31 * result + params.contentHashCode()
        return result
    }
}

/**
 * Low-level synchronous PTP Bulk transport contract.
 *
 * Implementations execute a single PTP transaction (`Command -> optional Data Out or streaming
 * Data In -> Response`) per [executeCommand] call. Callers (e.g., `RemoteSessionController`)
 * are responsible for serializing concurrent operations.
 *
 * Implementations must:
 * - Update [lastResponseCode] and [lastResponseParams] whenever a response container is received.
 * - Strip the 12-byte PTP Data container header before invoking [onDataChunk].
 * - Make [close] idempotent, releasing the USB interface and closing the underlying connection.
 */
interface PtpTransport : Closeable {
    /** Raw 16-bit PTP response code from the most recent completed transaction. */
    val lastResponseCode: Int

    /** Little-endian `u32` response parameters from the most recent completed transaction. */
    val lastResponseParams: IntArray

    /**
     * Executes one synchronous PTP transaction and returns its [PtpResponse].
     *
     * @param code 16-bit PTP operation code.
     * @param params 0..5 little-endian `u32` command parameters.
     * @param dataOut Optional payload for host-to-device Data phase.
     * @param onDataChunk Optional streaming callback for device-to-host Data phase payload bytes.
     */
    fun executeCommand(
        code: Int,
        params: IntArray = IntArray(0),
        dataOut: ByteArray? = null,
        onDataChunk: ((buffer: ByteArray, offset: Int, length: Int) -> Unit)? = null,
    ): PtpResponse
}

/**
 * Read-only, passive discovery contract for Sony Still Image / PTP USB devices.
 *
 * Implementations scan for `VID == 0x054C` with an interface whose `interfaceClass == 0x06`.
 * Per architecture safety rules, implementations MUST NOT automatically call `requestPermission()`
 * when a USB device attaches; [requestPermission] may only be called in response to an explicit
 * user action (such as tapping Connect).
 */
interface RemoteCameraDiscovery {
    /** Currently attached compatible Sony PTP camera, or `null` if none is detected. */
    val cameraDevice: StateFlow<RemoteCameraDevice?>

    /** Begins observing currently attached devices and USB attach/detach events. */
    fun start()

    /** Stops observation and unregisters any dynamic listeners/receivers. */
    fun stop()

    /** Returns `true` if USB permission has already been granted for [device]. */
    fun hasPermission(device: RemoteCameraDevice): Boolean = true

    /**
     * Explicitly requests USB permission for [device] following user intent.
     * Returns `true` if permission was granted.
     */
    suspend fun requestPermission(device: RemoteCameraDevice): Boolean = true
}

/**
 * High-level Mode 2 Sony remote camera client contract.
 *
 * Implementations must guarantee strictly serialized access to the underlying [PtpTransport]
 * and enforce idempotent cleanup on [close] (best-effort `CloseSession` followed by
 * closing the transport).
 */
interface RemoteCameraClient : Closeable {
    /** Observable session lifecycle state. */
    val sessionState: StateFlow<RemoteSessionState>

    /**
     * Performs the Mode 2 handshake sequence and transitions [sessionState] to
     * [RemoteSessionState.Ready] on success.
     */
    suspend fun connect(): RemoteSessionState.Ready

    /**
     * Fetches the latest Live View JPEG frame, or `null` if Live View is currently paused
     * or transiently unavailable (e.g. `0x2019` busy after bounded retries).
     */
    suspend fun fetchLiveViewFrame(): RemoteLiveViewFrame?

    /**
     * Controls Live View pause state.
     *
     * Semantics:
     * 1. Explicit caller pause/resume via [setLiveViewPaused] (`true`/`false`) is idempotent
     *    (for example, when entering fullscreen preview or moving the UI to the background).
     * 2. Automatic serialization and pause/resume: [listContents], [fetchThumbnail],
     *    [downloadFile], and [triggerShutter] execute exclusively under a single transport
     *    mutex/serial executor, automatically suspending Live View frame polling while active
     *    and automatically resuming it on completion or exception without overriding an
     *    explicit caller pause.
     */
    fun setLiveViewPaused(paused: Boolean)

    /**
     * Triggers a single shutter release (`S1` half-press -> `S2` full-press -> ~120 ms -> release).
     * Implementations MUST attempt to release `S2` and `S1` in a `finally` block regardless of
     * success or failure to prevent leaving the shutter stuck.
     */
    suspend fun triggerShutter()

    /**
     * Queries the SD card content catalog via `0x923B`/`0x923C` while automatically pausing
     * Live View polling for the duration of the transaction.
     */
    suspend fun listContents(): List<RemoteContentItem>

    /**
     * Fetches an embedded thumbnail (`useLargePreview = false`, `which = 1`) or larger preview
     * (`useLargePreview = true`, `which = 2`) JPEG for [item]/[file].
     *
     * Returns `null` when the camera responds `0x2010` (no embedded thumbnail available).
     */
    suspend fun fetchThumbnail(
        item: RemoteContentItem,
        file: RemoteFileEntry = item.displayFile ?: throw RemoteException(
            kind = RemoteErrorKind.ITEM_INVALIDATED,
            message = "Content item has no files",
        ),
        useLargePreview: Boolean = false,
    ): ByteArray?

    /**
     * Streams raw file bytes for [item]/[file] via `0x923D` chunked reads without buffering
     * the entire file in memory. Automatically pauses Live View polling while transferring.
     */
    suspend fun downloadFile(
        item: RemoteContentItem,
        file: RemoteFileEntry,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit = { _, _ -> },
        onChunk: (buffer: ByteArray, offset: Int, length: Int) -> Unit,
    )
}
