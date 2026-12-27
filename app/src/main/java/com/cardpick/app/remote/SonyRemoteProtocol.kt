package com.cardpick.app.remote

import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * PTP opcodes, Sony Remote / `NativeT.mod` extension codes, response codes, property IDs,
 * and binary framing constants matching `NativeT.mod` (`rt_core.h`, `native_usb.h`,
 * `notifications.h`).
 */
object SonyPtpCodes {
    // Standard PTP operations
    const val GET_DEVICE_INFO: Int = 0x1001
    const val OPEN_SESSION: Int = 0x1002
    const val CLOSE_SESSION: Int = 0x1003
    const val GET_OBJECT: Int = 0x1009

    // Sony Remote operations
    const val SONY_SDIO_CONNECT: Int = 0x9201
    const val SONY_SDIO_GET_EXT_DEVICE_INFO: Int = 0x9202
    const val SONY_CONTROL_DEVICE: Int = 0x9207
    const val SONY_GET_ALL_EXT_DEVICE_PROP: Int = 0x9209
    const val SONY_OPEN_REMOTE_MODE: Int = 0x9210

    // NativeT.mod Remote Transfer extension operations & events
    const val RT_DESC: Int = 0x923A
    const val RT_DATES: Int = 0x923B
    const val RT_INFO: Int = 0x923C
    const val RT_DATA: Int = 0x923D
    const val RT_PREVIEW: Int = 0x923E
    const val RT_CHANGED_EVENT: Int = 0xC234

    // PTP / Sony SDK response codes (16-bit unsigned values stored in Int)
    const val RC_OK: Int = 0x2001
    const val RC_GENERAL_ERROR: Int = 0x2002
    const val RC_SESSION_NOT_OPEN: Int = 0x2003
    const val RC_OPERATION_NOT_SUPPORTED: Int = 0x2005
    const val RC_PARAMETER_NOT_SUPPORTED: Int = 0x2006
    const val RC_INVALID_OBJECT_HANDLE: Int = 0x2009
    const val RC_ACCESS_DENIED: Int = 0x200F
    const val RC_NO_THUMBNAIL_PRESENT: Int = 0x2010
    const val RC_STORE_NOT_AVAILABLE: Int = 0x2013
    const val RC_DEVICE_BUSY: Int = 0x2019
    const val RC_INVALID_PARAMETER: Int = 0x201D
    const val RC_SESSION_ALREADY_OPEN: Int = 0x201E
    const val RC_SDK_MODE2_REJECTED: Int = 0x8219

    // Live View & shutter control
    const val LIVE_VIEW_OBJECT_HANDLE: Int = 0xFFFFC002.toInt()
    const val PROP_SHUTTER_S1: Int = 0xD2C1
    const val PROP_SHUTTER_S2: Int = 0xD2C2
    const val SHUTTER_UP: Int = 0x0001
    const val SHUTTER_DOWN: Int = 0x0002

    // NativeT.mod extension properties exposed via 0x9202 and 0x9209
    const val PROP_SLOT_LIST_AVAILABILITY: Int = 0xD1D4
    const val PROP_CATALOG_GENERATED_TIME: Int = 0xD1D6
    const val PROP_CATALOG_UPDATED_TIME: Int = 0xE0D9

    // Remote Transfer constants
    const val RT_DESC_KIND_DEVICE: Int = 1
    const val RT_DESC_KIND_IMAGING: Int = 2
    const val RT_SLOT_1: Int = 1
    const val RT_FILE_SELECTOR_PREFIX: Int = 0x0100 shl 16
    const val RT_PREVIEW_THUMBNAIL: Int = 1
    const val RT_PREVIEW_LARGE: Int = 2

    const val CONTENT_TYPE_PHOTO: Int = 1
    const val CONTENT_TYPE_VIDEO: Int = 4

    const val FORMAT_JPEG: Int = 0x3801
    const val FORMAT_RAW: Int = 0xB101
    const val FORMAT_MP4: Int = 0xB982

    const val DEFAULT_DOWNLOAD_CHUNK_BYTES: Int = 256 * 1024
    const val CONTENT_INFO_HEADER_BYTES: Int = 148
    const val CONTENT_RECORD_HEADER_BYTES: Int = 80
    const val FILE_INFO_FIXED_BYTES: Int = 64

    const val EXT_INFO_VERSION_300: Int = 300
    const val EXT_INFO_VERSION_200: Int = 200
}

/**
 * Operation context used to map PTP response codes to actionable [RemoteErrorKind] values
 * (for example, `0x2019` means transient busy in Live View vs. 2,048-file cap/busy in catalog).
 */
enum class PtpErrorContext {
    HANDSHAKE,
    LIVE_VIEW,
    CATALOG,
    PREVIEW,
    TRANSFER,
    SHUTTER,
    GENERAL,
}

/**
 * Parsed XML description from `0x923A RT_DESC`.
 */
data class RemoteDeviceDescription(
    val modelName: String,
    val firmwareVersion: String,
    val contentsTransferSupported: Boolean,
    val rawXml: String,
)

/**
 * Parsed response payload from `0x9202 SonySDIOGetExtDeviceInfo`.
 */
data class ExtDeviceInfoResult(
    val version: Int,
    val propertyCodes: IntArray,
    val controlCodes: IntArray,
) {
    /** `true` when `NativeT.mod` appended all three slot/catalog properties (`0xD1D4`, `0xD1D6`, `0xE0D9`). */
    val hasNativeTProperties: Boolean
        get() = propertyCodes.contains(SonyPtpCodes.PROP_SLOT_LIST_AVAILABILITY) &&
            propertyCodes.contains(SonyPtpCodes.PROP_CATALOG_GENERATED_TIME) &&
            propertyCodes.contains(SonyPtpCodes.PROP_CATALOG_UPDATED_TIME)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ExtDeviceInfoResult) return false
        return version == other.version &&
            propertyCodes.contentEquals(other.propertyCodes) &&
            controlCodes.contentEquals(other.controlCodes)
    }

    override fun hashCode(): Int {
        var result = version
        result = 31 * result + propertyCodes.contentHashCode()
        result = 31 * result + controlCodes.contentHashCode()
        return result
    }
}

/**
 * Parsed 148-byte fixed header of `0x923C ContentInfoList`.
 */
data class ContentInfoListHeader(
    val version: Int,
    val generatedMs: Long,
    val identifier: String,
    val dbDigest: Long,
    val generatedMs2: Long,
    val slot: Int,
    val contentCount: Int,
)

/**
 * Full parsed response from `0x923C RT_INFO`.
 */
data class ContentInfoListResult(
    val header: ContentInfoListHeader,
    val items: List<RemoteContentItem>,
)

/**
 * Outcome of the Sony Mode 2 session handshake sequence.
 */
data class HandshakeResult(
    val sessionId: Int,
    val extVersion: Int,
    val hasNativeTProperties: Boolean,
    val slotListAvailable: Boolean?,
    val modelName: String,
    val firmwareVersion: String,
    val contentsTransferSupported: Boolean,
)

/**
 * Metadata returned by a single `0x923D RT_DATA` chunk transfer.
 */
data class FileChunkResult(
    val bytesRead: Long,
    val modifiedUtcMs: Long?,
)

/**
 * Parsed JPEG pixel dimensions from SOF0/SOF1/SOF2 markers.
 */
data class JpegDimensions(
    val width: Int,
    val height: Int,
)

/**
 * Pure Kotlin/JVM implementation of the Sony α7C FW 2.00 + `NativeT.mod` Mode 2 PTP protocol.
 *
 * This class contains no Android dependencies and no internal locking; concurrent access must be
 * serialized by callers (see [RemoteSessionController]).
 */
class SonyRemoteProtocol(
    private val transport: PtpTransport,
    private val logger: (String) -> Unit = {},
) {
    /**
     * Executes the Mode 2 handshake sequence in the exact order required by `native_usb.h`:
     * 1. Optional read-only `0x1001 GetDeviceInfo` probe.
     * 2. **Directly** sends `0x9210(sessionId, 2)` (Sony's extended OpenSession) BEFORE any
     *    `0x1002 OpenSession`, `0x9201`, or normal `0x9210(sid, 0)`. `NativeT.mod` requires
     *    `IS_OPEN == 0 && GET_MODE == 0` on entry to `0x9210(sid, 2)`.
     *    If `0x201E SessionAlreadyOpen` is returned, attempts a single best-effort `0x1003`
     *    and retries `0x9210(sessionId, 2)` once; any other non-`0x2001` response aborts
     *    immediately with the raw hex response code.
     * 3. `0x9201(1, 0, 0)` -> `0x9201(2, 0, 0)` -> `0x9202(300)` (fallback `200`) -> `0x9201(3, 0, 0)`.
     * 4. `0x9209 GetAllExtDeviceProp` (triggers `NativeT.mod` catalog refresh & exposes `0xD1D4`).
     * 5. Optional `0x923A(2)` imaging XML description (model, firmware, transfer capability).
     */
    fun openMode2Session(
        sessionId: Int = 1,
        probeDeviceInfo: Boolean = true,
        fetchDescription: Boolean = true,
        closeSessionSettleMs: Long = DEFAULT_CLOSE_SESSION_SETTLE_MS,
        sleepMs: (Long) -> Unit = ::sleepQuietly,
        onSessionOpened: () -> Unit = {},
    ): HandshakeResult {
        require(sessionId != 0) { "sessionId must be non-zero for Mode 2 handshake" }

        if (probeDeviceInfo) {
            try {
                val info = execute(
                    code = SonyPtpCodes.GET_DEVICE_INFO,
                    params = IntArray(0),
                    context = PtpErrorContext.HANDSHAKE,
                    collectData = true,
                )
                logger("[RT] 0x1001 GetDeviceInfo -> OK (${info.size}B)")
            } catch (e: RemoteException) {
                if (e.kind == RemoteErrorKind.USB_IO_ERROR || e.kind == RemoteErrorKind.DEVICE_DISCONNECTED) {
                    throw e
                }
                logger("[RT] 0x1001 GetDeviceInfo ignored (${e.codeHex ?: e.kind})")
                // Best-effort read-only probe: ignore non-fatal rejection and proceed to OpenSession.
            }
        }

        // CRITICAL: 0x9210(sessionId, 2) IS Sony's extended OpenSession.
        // NativeT.mod open_result() strictly requires IS_OPEN == 0 && GET_MODE == 0.
        // Never send standard 0x1002 OpenSession before 0x9210(sessionId, 2).
        var mode2Resp = executeRaw(
            code = SonyPtpCodes.SONY_OPEN_REMOTE_MODE,
            params = intArrayOf(sessionId, 2),
        )
        var mode2Code = mode2Resp.code and 0xFFFF
        logger("[RT] 0x9210 OpenRemoteMode(sid=$sessionId, mode=2) -> rc=${RemoteException.formatCodeHex(mode2Code)}")
        if (mode2Code == SonyPtpCodes.RC_SESSION_ALREADY_OPEN) {
            logger("[RT] 0x9210 returned 0x201E, attempting best-effort 0x1003 CloseSession and retry")
            closeSessionBestEffort()
            if (closeSessionSettleMs > 0L) {
                sleepMs(closeSessionSettleMs)
            }
            mode2Resp = executeRaw(
                code = SonyPtpCodes.SONY_OPEN_REMOTE_MODE,
                params = intArrayOf(sessionId, 2),
            )
            mode2Code = mode2Resp.code and 0xFFFF
            logger("[RT] 0x9210 retry OpenRemoteMode(sid=$sessionId, mode=2) -> rc=${RemoteException.formatCodeHex(mode2Code)}")
        } else if (mode2Code == SonyPtpCodes.RC_INVALID_PARAMETER) {
            // Android system MTP hosts (e.g. com.android.mtp/.MtpDocumentsService) may auto-issue
            // 0x1002 OpenSession on attach, setting camera IS_OPEN = 1 before CardPick connects.
            // NativeT.mod then passes 0x9210(sid, 2) through to stock firmware, returning 0x201D
            // instead of 0x201E. Close the stale session once, wait ~150 ms for the camera's
            // internal state machine to reset IS_OPEN -> 0, and retry ONLY if 0x1003 returned OK.
            logger("[RT] 0x9210 returned 0x201D, probing stale host session via best-effort 0x1003 CloseSession")
            val closeRc = closeSessionBestEffortReturningCode()
            if (closeRc == SonyPtpCodes.RC_OK) {
                if (closeSessionSettleMs > 0L) {
                    sleepMs(closeSessionSettleMs)
                }
                mode2Resp = executeRaw(
                    code = SonyPtpCodes.SONY_OPEN_REMOTE_MODE,
                    params = intArrayOf(sessionId, 2),
                )
                mode2Code = mode2Resp.code and 0xFFFF
                logger("[RT] 0x9210 retry after 0x1003 -> rc=${RemoteException.formatCodeHex(mode2Code)}")
            }
        }
        if (mode2Code != SonyPtpCodes.RC_OK) {
            throw mapResponseCode(mode2Code, PtpErrorContext.HANDSHAKE, SonyPtpCodes.SONY_OPEN_REMOTE_MODE)
        }
        onSessionOpened()

        executeOk(SonyPtpCodes.SONY_SDIO_CONNECT, intArrayOf(1, 0, 0), PtpErrorContext.HANDSHAKE)
        logger("[RT] 0x9201(1,0,0) -> OK")
        executeOk(SonyPtpCodes.SONY_SDIO_CONNECT, intArrayOf(2, 0, 0), PtpErrorContext.HANDSHAKE)
        logger("[RT] 0x9201(2,0,0) -> OK")

        var extVersion = SonyPtpCodes.EXT_INFO_VERSION_300
        val extPayload = try {
            execute(
                code = SonyPtpCodes.SONY_SDIO_GET_EXT_DEVICE_INFO,
                params = intArrayOf(SonyPtpCodes.EXT_INFO_VERSION_300),
                context = PtpErrorContext.HANDSHAKE,
                collectData = true,
            )
        } catch (e: RemoteException) {
            if (e.kind == RemoteErrorKind.USB_IO_ERROR || e.kind == RemoteErrorKind.DEVICE_DISCONNECTED) {
                throw e
            }
            logger("[RT] 0x9202(300) failed (${e.codeHex ?: e.kind}), falling back to 200")
            extVersion = SonyPtpCodes.EXT_INFO_VERSION_200
            execute(
                code = SonyPtpCodes.SONY_SDIO_GET_EXT_DEVICE_INFO,
                params = intArrayOf(SonyPtpCodes.EXT_INFO_VERSION_200),
                context = PtpErrorContext.HANDSHAKE,
                collectData = true,
            )
        }
        val extInfo = parseExtDeviceInfoOrNull(extPayload)
        val resolvedExtVersion = extInfo?.version ?: extVersion
        val hasNativeTProps = extInfo?.hasNativeTProperties ?: false
        logger("[RT] 0x9202(ver=$resolvedExtVersion) -> OK (${extPayload.size}B, hasNativeTProps=$hasNativeTProps)")

        executeOk(SonyPtpCodes.SONY_SDIO_CONNECT, intArrayOf(3, 0, 0), PtpErrorContext.HANDSHAKE)
        logger("[RT] 0x9201(3,0,0) -> OK")

        val allPropsPayload = execute(
            code = SonyPtpCodes.SONY_GET_ALL_EXT_DEVICE_PROP,
            params = IntArray(0),
            context = PtpErrorContext.HANDSHAKE,
            collectData = true,
        )
        val slotListAvailable = parseSlotListAvailability(allPropsPayload)
        logger("[RT] 0x9209 GetAllExtDeviceProp -> OK (${allPropsPayload.size}B, d1d4=$slotListAvailable)")

        var modelName = ""
        var firmwareVersion = ""
        var contentsTransferSupported = hasNativeTProps
        if (fetchDescription) {
            try {
                val desc = getDescription(SonyPtpCodes.RT_DESC_KIND_IMAGING)
                modelName = desc.modelName
                firmwareVersion = desc.firmwareVersion
                contentsTransferSupported = desc.contentsTransferSupported
                logger("[RT] 0x923A(2) -> model=$modelName fw=$firmwareVersion xfer=$contentsTransferSupported")
            } catch (e: RemoteException) {
                if (e.responseCode == SonyPtpCodes.RC_OPERATION_NOT_SUPPORTED) {
                    logger("[RT] 0x923A(2) unsupported (0x2005), fallback xfer=$hasNativeTProps")
                    contentsTransferSupported = hasNativeTProps
                } else {
                    throw e
                }
            }
        }

        return HandshakeResult(
            sessionId = sessionId,
            extVersion = resolvedExtVersion,
            hasNativeTProperties = hasNativeTProps,
            slotListAvailable = slotListAvailable,
            modelName = modelName,
            firmwareVersion = firmwareVersion,
            contentsTransferSupported = contentsTransferSupported,
        )
    }

    /**
     * Attempts to send `0x1003 CloseSession`, swallowing all errors for safe teardown.
     */
    fun closeSessionBestEffort() {
        closeSessionBestEffortReturningCode()
    }

    private fun closeSessionBestEffortReturningCode(): Int? {
        return try {
            val resp = transport.executeCommand(SonyPtpCodes.CLOSE_SESSION, IntArray(0))
            val rc = resp.code and 0xFFFF
            logger("[RT] 0x1003 CloseSession -> rc=${RemoteException.formatCodeHex(rc)}")
            rc
        } catch (t: Throwable) {
            logger("[RT] 0x1003 CloseSession ignored: ${t.message ?: t::class.java.simpleName}")
            // Best-effort close during teardown or stale-session probe.
            null
        }
    }

    /**
     * Fetches a single Live View frame via `0x1009 GetObject(0xFFFFC002)`.
     *
     * Throws [RemoteException] with [RemoteErrorKind.DEVICE_BUSY] on `0x2019` so the caller can
     * back off and retry. Returns `null` if the device returned `0x2001` with an empty or
     * non-JPEG payload.
     */
    fun getLiveViewFrame(clockMs: () -> Long = System::currentTimeMillis): RemoteLiveViewFrame? {
        val raw = execute(
            code = SonyPtpCodes.GET_OBJECT,
            params = intArrayOf(SonyPtpCodes.LIVE_VIEW_OBJECT_HANDLE),
            context = PtpErrorContext.LIVE_VIEW,
            collectData = true,
        )
        if (raw.isEmpty()) return null
        val jpeg = extractJpeg(raw) ?: return null
        val dims = parseJpegDimensions(jpeg)
        return RemoteLiveViewFrame(
            jpegBytes = jpeg,
            width = dims.width,
            height = dims.height,
            timestampMs = clockMs(),
        )
    }

    /**
     * Sends `0x9207 SonyControlDevice(propCode)` with a 2-byte little-endian `u16` data payload.
     */
    fun setControlProperty(propCode: Int, value: Int) {
        val resp = executeRaw(
            code = SonyPtpCodes.SONY_CONTROL_DEVICE,
            params = intArrayOf(propCode),
            dataOut = encodeU16Le(value),
        )
        val rc = resp.code and 0xFFFF
        if (rc != SonyPtpCodes.RC_OK) {
            throw mapResponseCode(rc, PtpErrorContext.SHUTTER, SonyPtpCodes.SONY_CONTROL_DEVICE)
        }
    }

    /**
     * Reads UTF-8 device or imaging XML description via `0x923A RT_DESC`.
     */
    fun getDescription(kind: Int = SonyPtpCodes.RT_DESC_KIND_IMAGING): RemoteDeviceDescription {
        val payload = execute(
            code = SonyPtpCodes.RT_DESC,
            params = intArrayOf(kind),
            context = PtpErrorContext.HANDSHAKE,
            collectData = true,
        )
        return parseImagingDescription(payload)
    }

    /**
     * Reads strictly increasing local timestamp cursors via `0x923B RT_DATES`.
     */
    fun getDates(slot: Int = SonyPtpCodes.RT_SLOT_1): LongArray {
        val payload = execute(
            code = SonyPtpCodes.RT_DATES,
            params = intArrayOf(slot),
            context = PtpErrorContext.CATALOG,
            collectData = true,
        )
        return parseDates(payload)
    }

    /**
     * Reads `ContentInfoList` records via `0x923C RT_INFO`.
     */
    fun getContentInfoList(
        cursorMs: Long = 0L,
        maxCount: Int = 0,
        slot: Int = SonyPtpCodes.RT_SLOT_1,
        useLocal: Boolean = true,
    ): ContentInfoListResult {
        val (cursorLo, cursorHi) = splitU64Le(cursorMs)
        val payload = execute(
            code = SonyPtpCodes.RT_INFO,
            params = intArrayOf(
                cursorLo,
                cursorHi,
                maxCount,
                slot,
                if (useLocal) 1 else 0,
            ),
            context = PtpErrorContext.CATALOG,
            collectData = true,
        )
        return parseContentInfoList(payload)
    }

    /**
     * Lists SD card contents by querying `0x923B` dates first and then fetching `0x923C` records.
     *
     * When [pageSize] is `0`, all records are fetched in a single `0x923C` request.
     * When [pageSize] is positive, pages are fetched using strictly increasing timestamp cursors.
     */
    fun listContents(
        slot: Int = SonyPtpCodes.RT_SLOT_1,
        useLocal: Boolean = true,
        pageSize: Int = 0,
    ): List<RemoteContentItem> {
        require(pageSize >= 0) { "pageSize must be >= 0" }
        val dates = getDates(slot)
        if (dates.isEmpty()) {
            logger("[RT] 0x923B dates=0 -> empty catalog")
            return emptyList()
        }

        if (pageSize == 0) {
            val items = getContentInfoList(
                cursorMs = 0L,
                maxCount = 0,
                slot = slot,
                useLocal = useLocal,
            ).items
            logger("[RT] 0x923B dates=${dates.size} -> 0x923C items=${items.size}")
            return items
        }

        val collected = ArrayList<RemoteContentItem>(dates.size)
        var cursor = 0L
        var hasCursor = false
        while (true) {
            val page = getContentInfoList(
                cursorMs = cursor,
                maxCount = pageSize,
                slot = slot,
                useLocal = useLocal,
            )
            if (page.items.isEmpty()) break
            collected.addAll(page.items)
            if (page.items.size < pageSize) break
            val last = page.items.last()
            val nextCursor = if (useLocal) last.createdLocalMs else last.createdUtcMs
            if (hasCursor && nextCursor <= cursor) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "Content catalog cursor did not advance (cursor=$cursor, next=$nextCursor)",
                )
            }
            cursor = nextCursor
            hasCursor = true
        }
        logger("[RT] 0x923B dates=${dates.size} -> 0x923C items=${collected.size} (paged=$pageSize)")
        return collected
    }

    /**
     * Fetches an embedded thumbnail (`which = 1`) or larger preview (`which = 2`) JPEG via `0x923E`.
     *
     * Returns `null` when the camera responds `0x2010` (no embedded thumbnail available).
     */
    fun getPreview(
        contentId: Long,
        fileId: Int,
        which: Int = SonyPtpCodes.RT_PREVIEW_THUMBNAIL,
    ): ByteArray? {
        val output = ByteArrayOutputStream()
        val resp = executeRaw(
            code = SonyPtpCodes.RT_PREVIEW,
            params = intArrayOf(contentId.toInt(), encodeFileSelector(fileId), which),
            onDataChunk = { buffer, offset, length ->
                if (length > 0) {
                    output.write(buffer, offset, length)
                }
            },
        )
        val rc = resp.code and 0xFFFF
        if (rc != SonyPtpCodes.RC_OK) {
            logger("[RT] 0x923E cid=$contentId fid=$fileId which=$which -> rc=${RemoteException.formatCodeHex(rc)}")
        }
        if (rc == SonyPtpCodes.RC_NO_THUMBNAIL_PRESENT) {
            return null
        }
        if (rc != SonyPtpCodes.RC_OK) {
            throw mapResponseCode(rc, PtpErrorContext.PREVIEW, SonyPtpCodes.RT_PREVIEW)
        }
        val bytes = output.toByteArray()
        if (bytes.isEmpty()) return null
        val jpeg = extractJpeg(bytes) ?: throw RemoteException(
            kind = RemoteErrorKind.PROTOCOL_ERROR,
            codeHex = RemoteException.formatCodeHex(rc),
            message = "Preview payload for contentId=$contentId did not contain a valid JPEG",
            responseCode = rc,
        )
        if (which == SonyPtpCodes.RT_PREVIEW_LARGE) {
            logger("[RT] 0x923E large preview cid=$contentId fid=$fileId -> OK (${jpeg.size}B)")
        }
        return jpeg
    }

    /**
     * Reads one byte range via `0x923D RT_DATA` and streams payload chunks directly to [onChunk].
     */
    fun readFileChunk(
        contentId: Long,
        fileId: Int,
        offset: Long,
        length: Int,
        onChunk: (buffer: ByteArray, offset: Int, length: Int) -> Unit,
    ): FileChunkResult {
        require(offset >= 0L) { "offset must be >= 0" }
        require(length > 0) { "length must be > 0" }

        val (offLo, offHi) = splitU64Le(offset)
        var bytesRead = 0L
        val resp = executeRaw(
            code = SonyPtpCodes.RT_DATA,
            params = intArrayOf(
                contentId.toInt(),
                encodeFileSelector(fileId),
                offLo,
                offHi,
                length,
            ),
            onDataChunk = { buffer, chunkOffset, chunkLength ->
                if (chunkLength > 0) {
                    val nextTotal = bytesRead + chunkLength.toLong()
                    if (nextTotal > length.toLong()) {
                        throw RemoteException(
                            kind = RemoteErrorKind.PROTOCOL_ERROR,
                            message = "RT_DATA returned more bytes ($nextTotal) than requested ($length)",
                        )
                    }
                    onChunk(buffer, chunkOffset, chunkLength)
                    bytesRead = nextTotal
                }
            },
        )
        val rc = resp.code and 0xFFFF
        if (rc != SonyPtpCodes.RC_OK) {
            throw mapResponseCode(rc, PtpErrorContext.TRANSFER, SonyPtpCodes.RT_DATA)
        }
        val modifiedUtcMs = if (resp.params.size >= 2) {
            combineU64Le(resp.params[0], resp.params[1])
        } else {
            null
        }
        return FileChunkResult(bytesRead = bytesRead, modifiedUtcMs = modifiedUtcMs)
    }

    /**
     * Downloads an entire file using chunked `0x923D RT_DATA` reads without buffering the full
     * file in memory. Verifies monotonic progress, detects mid-transfer file modification via
     * the `modifiedUtcMs` response stamp, and guards against zero-byte stalls or size overflows.
     */
    fun downloadFile(
        item: RemoteContentItem,
        file: RemoteFileEntry,
        chunkSizeBytes: Int = SonyPtpCodes.DEFAULT_DOWNLOAD_CHUNK_BYTES,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit = { _, _ -> },
        onChunk: (buffer: ByteArray, offset: Int, length: Int) -> Unit,
    ) {
        require(chunkSizeBytes > 0) { "chunkSizeBytes must be > 0" }
        val totalBytes = file.sizeBytes
        if (totalBytes < 0L) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                message = "Invalid negative file size: $totalBytes",
            )
        }
        if (totalBytes == 0L) {
            onProgress(0L, 0L)
            return
        }

        var downloaded = 0L
        var expectedStamp: Long? = null
        logger("[RT] 0x923D download start ${file.fileName} (cid=${item.contentId}, fid=${file.fileId}, size=$totalBytes, chunk=$chunkSizeBytes)")
        while (downloaded < totalBytes) {
            val remaining = totalBytes - downloaded
            val requestLen = minOf(remaining, chunkSizeBytes.toLong()).toInt()
            var chunkForwarded = 0L
            val result = readFileChunk(
                contentId = item.contentId,
                fileId = file.fileId,
                offset = downloaded,
                length = requestLen,
                onChunk = { buffer, offset, length ->
                    val candidateTotal = downloaded + chunkForwarded + length.toLong()
                    if (candidateTotal > totalBytes) {
                        throw RemoteException(
                            kind = RemoteErrorKind.PROTOCOL_ERROR,
                            message = "File download exceeded expected size ($candidateTotal > $totalBytes)",
                        )
                    }
                    onChunk(buffer, offset, length)
                    chunkForwarded += length.toLong()
                },
            )
            if (result.bytesRead <= 0L) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "Unexpected zero-byte RT_DATA response at offset=$downloaded of $totalBytes",
                )
            }
            if (result.modifiedUtcMs != null) {
                val previous = expectedStamp
                if (previous == null) {
                    expectedStamp = result.modifiedUtcMs
                } else if (previous != result.modifiedUtcMs) {
                    throw RemoteException(
                        kind = RemoteErrorKind.ITEM_INVALIDATED,
                        message = "文件在传输过程中已发生变更（stamp $previous -> ${result.modifiedUtcMs}），请刷新目录后重试",
                    )
                }
            }
            downloaded += result.bytesRead
            onProgress(downloaded, totalBytes)
        }
        logger("[RT] 0x923D download done ${file.fileName} ($downloaded/$totalBytes B)")
    }

    private fun executeOk(code: Int, params: IntArray, context: PtpErrorContext) {
        val resp = executeRaw(code = code, params = params)
        val rc = resp.code and 0xFFFF
        if (rc != SonyPtpCodes.RC_OK) {
            throw mapResponseCode(rc, context, code)
        }
    }

    private fun execute(
        code: Int,
        params: IntArray,
        context: PtpErrorContext,
        collectData: Boolean,
    ): ByteArray {
        val output = if (collectData) ByteArrayOutputStream() else null
        val resp = executeRaw(
            code = code,
            params = params,
            onDataChunk = if (output != null) {
                { buffer, offset, length ->
                    if (length > 0) {
                        output.write(buffer, offset, length)
                    }
                }
            } else {
                null
            },
        )
        val rc = resp.code and 0xFFFF
        if (rc != SonyPtpCodes.RC_OK) {
            throw mapResponseCode(rc, context, code)
        }
        return output?.toByteArray() ?: EMPTY_BYTES
    }

    private fun executeRaw(
        code: Int,
        params: IntArray = IntArray(0),
        dataOut: ByteArray? = null,
        onDataChunk: ((buffer: ByteArray, offset: Int, length: Int) -> Unit)? = null,
    ): PtpResponse {
        return try {
            transport.executeCommand(
                code = code,
                params = params,
                dataOut = dataOut,
                onDataChunk = onDataChunk,
            )
        } catch (e: RemoteException) {
            throw e
        } catch (e: IOException) {
            throw RemoteException(
                kind = RemoteErrorKind.USB_IO_ERROR,
                message = "USB 传输异常（${RemoteException.formatCodeHex(code)}）：${e.message ?: "I/O 错误"}",
                cause = e,
            )
        }
    }

    companion object {
        private val EMPTY_BYTES = ByteArray(0)
        private const val MAX_DATES_COUNT = 65_536L
        private const val MAX_FILES_PER_RECORD = 16L
        private const val MAX_PATH_BYTES = 4_096L
        private const val MAX_EXT_CODES = 8_192L
        private const val D1D4_V2_SIZE = 13
        private const val D1D4_V3_SIZE = 15
        private const val TIME_PROP_SIZE = 47
        private const val TAIL_V2_SIZE = D1D4_V2_SIZE + TIME_PROP_SIZE * 2 // 107
        private const val TAIL_V3_SIZE = D1D4_V3_SIZE + TIME_PROP_SIZE * 2 // 109

        /** Reads an unsigned 16-bit little-endian integer. */
        fun readU16Le(data: ByteArray, offset: Int): Int {
            return (data[offset].toInt() and 0xFF) or
                ((data[offset + 1].toInt() and 0xFF) shl 8)
        }

        /** Reads an unsigned 32-bit little-endian integer into a non-negative [Long]. */
        fun readU32Le(data: ByteArray, offset: Int): Long {
            return (data[offset].toLong() and 0xFFL) or
                ((data[offset + 1].toLong() and 0xFFL) shl 8) or
                ((data[offset + 2].toLong() and 0xFFL) shl 16) or
                ((data[offset + 3].toLong() and 0xFFL) shl 24)
        }

        /** Reads a signed 32-bit little-endian integer. */
        fun readI32Le(data: ByteArray, offset: Int): Int {
            return (data[offset].toInt() and 0xFF) or
                ((data[offset + 1].toInt() and 0xFF) shl 8) or
                ((data[offset + 2].toInt() and 0xFF) shl 16) or
                ((data[offset + 3].toInt() and 0xFF) shl 24)
        }

        /** Reads a 64-bit little-endian integer. */
        fun readU64Le(data: ByteArray, offset: Int): Long {
            val lo = readU32Le(data, offset)
            val hi = readU32Le(data, offset + 4)
            return lo or (hi shl 32)
        }

        /** Reads an unsigned 16-bit big-endian integer (for JPEG markers and SOF dimensions). */
        fun readU16Be(data: ByteArray, offset: Int): Int {
            return ((data[offset].toInt() and 0xFF) shl 8) or
                (data[offset + 1].toInt() and 0xFF)
        }

        /** Encodes a 16-bit unsigned value into a 2-byte little-endian array (for `0x9207` control data). */
        fun encodeU16Le(value: Int): ByteArray = byteArrayOf(
            (value and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte(),
        )

        /** Encodes the `NativeT.mod` file selector parameter `(0x0100 << 16) | fileId`. */
        fun encodeFileSelector(fileId: Int): Int {
            return SonyPtpCodes.RT_FILE_SELECTOR_PREFIX or (fileId and 0xFFFF)
        }

        /** Splits a 64-bit integer into `(low32, high32)` little-endian PTP parameter words. */
        fun splitU64Le(value: Long): Pair<Int, Int> {
            return (value and 0xFFFF_FFFFL).toInt() to (value ushr 32).toInt()
        }

        /** Combines `(low32, high32)` little-endian PTP parameter words into a 64-bit integer. */
        fun combineU64Le(lo: Int, hi: Int): Long {
            return (lo.toLong() and 0xFFFF_FFFFL) or ((hi.toLong() and 0xFFFF_FFFFL) shl 32)
        }

        /**
         * Maps a raw 16-bit PTP response code to a typed [RemoteException] with Chinese user guidance
         * for Sony Remote Transfer (Mode 2). Always preserves the raw uppercase hex response code.
         */
        fun mapResponseCode(
            code: Int,
            context: PtpErrorContext = PtpErrorContext.GENERAL,
            operationCode: Int? = null,
        ): RemoteException {
            val normalized = code and 0xFFFF
            val codeHex = RemoteException.formatCodeHex(normalized)
            val opSuffix = operationCode?.let { "（操作码 ${RemoteException.formatCodeHex(it)}）" } ?: ""

            if (context == PtpErrorContext.HANDSHAKE) {
                return when (normalized) {
                    SonyPtpCodes.RC_SDK_MODE2_REJECTED,
                    SonyPtpCodes.RC_OPERATION_NOT_SUPPORTED,
                    SonyPtpCodes.RC_INVALID_PARAMETER,
                    -> RemoteException(
                        kind = RemoteErrorKind.MODE2_NOT_ENABLED,
                        codeHex = codeHex,
                        message = "未能开启 Mode 2（$codeHex）$opSuffix：请先拔掉 USB 线，在相机上打开并关闭一次 MENU，确认 Mods → Remote T (USB) 为 ON 后再重连。",
                        responseCode = normalized,
                    )

                    SonyPtpCodes.RC_DEVICE_BUSY -> RemoteException(
                        kind = RemoteErrorKind.DEVICE_BUSY,
                        codeHex = codeHex,
                        message = "相机正忙（$codeHex）$opSuffix，请稍后重试。",
                        responseCode = normalized,
                    )

                    SonyPtpCodes.RC_STORE_NOT_AVAILABLE -> RemoteException(
                        kind = RemoteErrorKind.NO_STORAGE_CARD,
                        codeHex = codeHex,
                        message = "未检测到 SD 卡（$codeHex）$opSuffix。",
                        responseCode = normalized,
                    )

                    SonyPtpCodes.RC_ACCESS_DENIED -> RemoteException(
                        kind = RemoteErrorKind.ACCESS_DENIED,
                        codeHex = codeHex,
                        message = "相机拒绝访问（$codeHex）$opSuffix。",
                        responseCode = normalized,
                    )

                    SonyPtpCodes.RC_SESSION_NOT_OPEN -> RemoteException(
                        kind = RemoteErrorKind.SESSION_CLOSED,
                        codeHex = codeHex,
                        message = "会话尚未打开或已关闭（$codeHex）$opSuffix。",
                        responseCode = normalized,
                    )

                    else -> RemoteException(
                        kind = RemoteErrorKind.UNKNOWN,
                        codeHex = codeHex,
                        message = "Mode 2 握手失败（$codeHex）$opSuffix。",
                        responseCode = normalized,
                    )
                }
            }

            return when (normalized) {
                SonyPtpCodes.RC_DEVICE_BUSY -> if (context == PtpErrorContext.CATALOG) {
                    RemoteException(
                        kind = RemoteErrorKind.CATALOG_LIMIT_OR_BUSY,
                        codeHex = codeHex,
                        message = "无法读取目录（$codeHex）$opSuffix：SD 卡可能超过 NativeT.mod 的 2,048 文件上限（RAW+JPG 算 2 个），或存储卡正忙。",
                        responseCode = normalized,
                    )
                } else {
                    RemoteException(
                        kind = RemoteErrorKind.DEVICE_BUSY,
                        codeHex = codeHex,
                        message = "相机正忙（$codeHex）$opSuffix，将自动重试。",
                        responseCode = normalized,
                    )
                }

                SonyPtpCodes.RC_STORE_NOT_AVAILABLE -> RemoteException(
                    kind = RemoteErrorKind.NO_STORAGE_CARD,
                    codeHex = codeHex,
                    message = "未检测到 SD 卡（$codeHex）$opSuffix。",
                    responseCode = normalized,
                )

                SonyPtpCodes.RC_INVALID_OBJECT_HANDLE -> RemoteException(
                    kind = RemoteErrorKind.ITEM_INVALIDATED,
                    codeHex = codeHex,
                    message = "文件已变更或被删除（$codeHex）$opSuffix，请刷新目录。",
                    responseCode = normalized,
                )

                SonyPtpCodes.RC_NO_THUMBNAIL_PRESENT -> RemoteException(
                    kind = RemoteErrorKind.NO_THUMBNAIL,
                    codeHex = codeHex,
                    message = "该文件无内嵌缩略图（$codeHex）$opSuffix。",
                    responseCode = normalized,
                )

                SonyPtpCodes.RC_SESSION_NOT_OPEN -> RemoteException(
                    kind = RemoteErrorKind.SESSION_CLOSED,
                    codeHex = codeHex,
                    message = "会话已关闭（$codeHex）$opSuffix，请重新连接相机。",
                    responseCode = normalized,
                )

                SonyPtpCodes.RC_ACCESS_DENIED -> if (context == PtpErrorContext.LIVE_VIEW) {
                    RemoteException(
                        kind = RemoteErrorKind.DEVICE_BUSY,
                        codeHex = codeHex,
                        message = "实时监看暂未就绪（$codeHex）$opSuffix，将自动重试。",
                        responseCode = normalized,
                    )
                } else {
                    RemoteException(
                        kind = RemoteErrorKind.ACCESS_DENIED,
                        codeHex = codeHex,
                        message = "相机拒绝访问（$codeHex）$opSuffix。",
                        responseCode = normalized,
                    )
                }

                SonyPtpCodes.RC_OPERATION_NOT_SUPPORTED -> RemoteException(
                    kind = RemoteErrorKind.UNSUPPORTED_OPERATION,
                    codeHex = codeHex,
                    message = "相机不支持此操作（$codeHex）$opSuffix。",
                    responseCode = normalized,
                )

                SonyPtpCodes.RC_INVALID_PARAMETER,
                SonyPtpCodes.RC_PARAMETER_NOT_SUPPORTED,
                -> RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    codeHex = codeHex,
                    message = "协议参数错误（$codeHex）$opSuffix。",
                    responseCode = normalized,
                )

                else -> RemoteException(
                    kind = RemoteErrorKind.UNKNOWN,
                    codeHex = codeHex,
                    message = "相机返回未知错误（$codeHex）$opSuffix。",
                    responseCode = normalized,
                )
            }
        }

        /**
         * Parses `0x9202 SonySDIOGetExtDeviceInfo` payload:
         * `[u16 version][u32 propCount][u16[propCount]][u32 controlCount][u16[controlCount]]`.
         *
         * Matches `notifications.h` `extend_codes()` byte offsets (excluding the 12-byte PTP header).
         */
        fun parseExtDeviceInfo(payload: ByteArray): ExtDeviceInfoResult {
            if (payload.size < 10) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "ExtDeviceInfo payload too short: ${payload.size} bytes",
                )
            }
            val version = readU16Le(payload, 0)
            val propCount = readU32Le(payload, 2)
            if (propCount > MAX_EXT_CODES || 6L + propCount * 2L + 4L > payload.size.toLong()) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "ExtDeviceInfo property count out of bounds: $propCount (len=${payload.size})",
                )
            }
            val props = IntArray(propCount.toInt())
            var offset = 6
            for (i in props.indices) {
                props[i] = readU16Le(payload, offset)
                offset += 2
            }
            val controlCount = readU32Le(payload, offset)
            offset += 4
            if (controlCount > MAX_EXT_CODES || offset.toLong() + controlCount * 2L > payload.size.toLong()) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "ExtDeviceInfo control count out of bounds: $controlCount (len=${payload.size})",
                )
            }
            val controls = IntArray(controlCount.toInt())
            for (i in controls.indices) {
                controls[i] = readU16Le(payload, offset)
                offset += 2
            }
            return ExtDeviceInfoResult(
                version = version,
                propertyCodes = props,
                controlCodes = controls,
            )
        }

        private fun parseExtDeviceInfoOrNull(payload: ByteArray): ExtDeviceInfoResult? {
            return try {
                parseExtDeviceInfo(payload)
            } catch (_: RemoteException) {
                null
            }
        }

        /**
         * Parses the `NativeT.mod` appended property tail in `0x9209 GetAllExtDeviceProp`:
         * - `0xD1D4` (`u8` enum, 13 bytes for v2 or 15 bytes for v3)
         * - `0xD1D6` (`u64` range, 47 bytes)
         * - `0xE0D9` (`u64` range, 47 bytes)
         *
         * Returns `true`/`false` for slot list readiness, or `null` if the tail is not present.
         */
        fun parseSlotListAvailability(payload: ByteArray): Boolean? {
            return parseTailSlotAvailability(payload, v3 = true)
                ?: parseTailSlotAvailability(payload, v3 = false)
        }

        private fun parseTailSlotAvailability(payload: ByteArray, v3: Boolean): Boolean? {
            val tailSize = if (v3) TAIL_V3_SIZE else TAIL_V2_SIZE
            if (payload.size < tailSize) return null
            val start = payload.size - tailSize
            val d1d4Size = if (v3) D1D4_V3_SIZE else D1D4_V2_SIZE

            // Validate 0xD1D4 header and enum descriptor
            if (readU16Le(payload, start) != SonyPtpCodes.PROP_SLOT_LIST_AVAILABILITY) return null
            if (readU16Le(payload, start + 2) != 2) return null // UINT8
            if ((payload[start + 4].toInt() and 0xFF) != 0) return null // get (read-only)
            if ((payload[start + 5].toInt() and 0xFF) != 1) return null // enabled
            if ((payload[start + 6].toInt() and 0xFF) != 0) return null // factory default
            val currentValue = payload[start + 7].toInt() and 0xFF
            if (currentValue != 0 && currentValue != 1) return null
            if ((payload[start + 8].toInt() and 0xFF) != 2) return null // enum form
            if (readU16Le(payload, start + 9) != 2) return null // 2 enum entries
            if ((payload[start + 11].toInt() and 0xFF) != 0) return null
            if ((payload[start + 12].toInt() and 0xFF) != 1) return null
            if (v3 && readU16Le(payload, start + 13) != 0) return null

            // Validate trailing 0xD1D6 and 0xE0D9 UINT64 time descriptors
            val d1d6Offset = start + d1d4Size
            if (readU16Le(payload, d1d6Offset) != SonyPtpCodes.PROP_CATALOG_GENERATED_TIME) return null
            if (readU16Le(payload, d1d6Offset + 2) != 8) return null
            val e0d9Offset = d1d6Offset + TIME_PROP_SIZE
            if (readU16Le(payload, e0d9Offset) != SonyPtpCodes.PROP_CATALOG_UPDATED_TIME) return null
            if (readU16Le(payload, e0d9Offset + 2) != 8) return null

            return currentValue != 0
        }

        /**
         * Parses UTF-8 XML returned by `0x923A RT_DESC`.
         */
        fun parseImagingDescription(payload: ByteArray): RemoteDeviceDescription {
            val xml = payload.toString(Charsets.UTF_8)
            val modelName = extractXmlTag(xml, "X_ModelName")
                ?: extractXmlTag(xml, "friendlyName")
                ?: ""
            val firmwareVersion = extractXmlTag(xml, "X_FirmwareVersion") ?: ""
            val transferSupport = extractXmlTag(xml, "X_PTP_ContentsTransferSupport") ?: ""
            return RemoteDeviceDescription(
                modelName = modelName.trim(),
                firmwareVersion = firmwareVersion.trim(),
                contentsTransferSupported = transferSupport.trim().equals("Enable", ignoreCase = true),
                rawXml = xml,
            )
        }

        private fun extractXmlTag(xml: String, tagName: String): String? {
            val openTag = "<$tagName>"
            val closeTag = "</$tagName>"
            val start = xml.indexOf(openTag)
            if (start < 0) return null
            val valueStart = start + openTag.length
            val end = xml.indexOf(closeTag, startIndex = valueStart)
            if (end < 0) return null
            return xml.substring(valueStart, end)
        }

        /**
         * Parses `0x923B RT_DATES` payload: `[u32 count][u64 localMs * count]`.
         */
        fun parseDates(payload: ByteArray): LongArray {
            if (payload.size < 4) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "RT_DATES payload too short: ${payload.size} bytes",
                )
            }
            val count = readU32Le(payload, 0)
            if (count > MAX_DATES_COUNT) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "RT_DATES count exceeds sanity limit: $count",
                )
            }
            val expectedBytes = 4L + count * 8L
            if (expectedBytes != payload.size.toLong()) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "RT_DATES length mismatch: expected $expectedBytes bytes, got ${payload.size}",
                )
            }
            val result = LongArray(count.toInt())
            var offset = 4
            for (i in result.indices) {
                result[i] = readU64Le(payload, offset)
                offset += 8
            }
            return result
        }

        /**
         * Parses `0x923C ContentInfoList` exact binary format per `NativeT.mod` (`rt_core.h`):
         * - 148-byte fixed header
         * - `contentCount` variable-length records (`80`-byte header + `fileCount` * (`64 + pathLen`))
         */
        fun parseContentInfoList(payload: ByteArray): ContentInfoListResult {
            if (payload.size < SonyPtpCodes.CONTENT_INFO_HEADER_BYTES) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "ContentInfoList header truncated: ${payload.size} bytes",
                )
            }
            val version = readI32Le(payload, 0)
            val generatedMs = readU64Le(payload, 4)
            val identifier = decodeNullTerminatedAscii(payload, 12, 64)
            val dbDigest = readU32Le(payload, 76)
            val generatedMs2 = readU64Le(payload, 80)
            val slot = readI32Le(payload, 140)
            val contentCountLong = readU32Le(payload, 144)

            val remainingAfterHeader = (payload.size - SonyPtpCodes.CONTENT_INFO_HEADER_BYTES).toLong()
            if (contentCountLong > remainingAfterHeader / SonyPtpCodes.CONTENT_RECORD_HEADER_BYTES.toLong()) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "ContentInfoList contentCount=$contentCountLong exceeds payload size (${payload.size})",
                )
            }

            val contentCount = contentCountLong.toInt()
            val items = ArrayList<RemoteContentItem>(contentCount)
            var offset = SonyPtpCodes.CONTENT_INFO_HEADER_BYTES

            for (recordIdx in 0 until contentCount) {
                if (offset.toLong() + SonyPtpCodes.CONTENT_RECORD_HEADER_BYTES.toLong() > payload.size.toLong()) {
                    throw RemoteException(
                        kind = RemoteErrorKind.PROTOCOL_ERROR,
                        message = "ContentInfoList record $recordIdx header truncated at offset $offset",
                    )
                }
                val contentId = readU32Le(payload, offset + 4)
                val folderNum = readI32Le(payload, offset + 8)
                val fileNum = readI32Le(payload, offset + 12)
                val createdUtcMs = readU64Le(payload, offset + 28)
                val modifiedUtcMs = readU64Le(payload, offset + 36)
                val createdLocalMs = readU64Le(payload, offset + 44)
                val modifiedLocalMs = readU64Le(payload, offset + 52)
                val protectBit = readU32Le(payload, offset + 64)
                val fileCountLong = readU32Le(payload, offset + 76)
                offset += SonyPtpCodes.CONTENT_RECORD_HEADER_BYTES

                if (fileCountLong !in 1L..MAX_FILES_PER_RECORD) {
                    throw RemoteException(
                        kind = RemoteErrorKind.PROTOCOL_ERROR,
                        message = "ContentInfoList record $recordIdx has invalid fileCount=$fileCountLong",
                    )
                }

                val fileCount = fileCountLong.toInt()
                val files = ArrayList<RemoteFileEntry>(fileCount)
                for (fileIdx in 0 until fileCount) {
                    if (offset.toLong() + 8L > payload.size.toLong()) {
                        throw RemoteException(
                            kind = RemoteErrorKind.PROTOCOL_ERROR,
                            message = "FileInfo header truncated at offset $offset",
                        )
                    }
                    val fileId = readI32Le(payload, offset)
                    val pathLenLong = readU32Le(payload, offset + 4)
                    if (pathLenLong !in 1L..MAX_PATH_BYTES) {
                        throw RemoteException(
                            kind = RemoteErrorKind.PROTOCOL_ERROR,
                            message = "FileInfo has invalid pathLen=$pathLenLong at offset $offset",
                        )
                    }
                    val entryEnd = offset.toLong() + SonyPtpCodes.FILE_INFO_FIXED_BYTES.toLong() + pathLenLong
                    if (entryEnd > payload.size.toLong()) {
                        throw RemoteException(
                            kind = RemoteErrorKind.PROTOCOL_ERROR,
                            message = "FileInfo truncated at offset $offset (need $entryEnd, have ${payload.size})",
                        )
                    }
                    val pathLen = pathLenLong.toInt()
                    val path = decodeNullTerminatedAscii(payload, offset + 8, pathLen)
                    if (path.isEmpty()) {
                        throw RemoteException(
                            kind = RemoteErrorKind.PROTOCOL_ERROR,
                            message = "FileInfo path is empty at offset $offset",
                        )
                    }
                    val afterPath = offset + 8 + pathLen
                    val formatCode = readU32Le(payload, afterPath).toInt()
                    val sizeBytes = readU64Le(payload, afterPath + 4)
                    if (sizeBytes < 0L) {
                        throw RemoteException(
                            kind = RemoteErrorKind.PROTOCOL_ERROR,
                            message = "FileInfo has invalid negative sizeBytes=$sizeBytes for $path",
                        )
                    }
                    val kind = resolveFileKind(formatCode, path)
                    val fileName = path.substringAfterLast('/').substringAfterLast('\\')
                    files.add(
                        RemoteFileEntry(
                            fileId = fileId,
                            path = path,
                            fileName = fileName,
                            formatCode = formatCode,
                            sizeBytes = sizeBytes,
                            kind = kind,
                        ),
                    )
                    offset = entryEnd.toInt()
                }

                items.add(
                    RemoteContentItem(
                        contentId = contentId,
                        folderNum = folderNum,
                        fileNum = fileNum,
                        createdUtcMs = createdUtcMs,
                        modifiedUtcMs = modifiedUtcMs,
                        createdLocalMs = createdLocalMs,
                        modifiedLocalMs = modifiedLocalMs,
                        isProtected = (protectBit and 1L) != 0L,
                        files = files,
                    ),
                )
            }

            if (offset != payload.size) {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "ContentInfoList has trailing bytes: parsed $offset of ${payload.size}",
                )
            }

            val header = ContentInfoListHeader(
                version = version,
                generatedMs = generatedMs,
                identifier = identifier,
                dbDigest = dbDigest,
                generatedMs2 = generatedMs2,
                slot = slot,
                contentCount = contentCount,
            )
            return ContentInfoListResult(header = header, items = items)
        }

        private fun decodeNullTerminatedAscii(data: ByteArray, offset: Int, length: Int): String {
            var end = offset
            val limit = offset + length
            while (end < limit && data[end] != 0.toByte()) {
                end++
            }
            return String(data, offset, end - offset, Charsets.UTF_8)
        }

        private fun resolveFileKind(formatCode: Int, path: String): RemoteFileKind {
            return when (formatCode and 0xFFFF) {
                SonyPtpCodes.FORMAT_JPEG -> RemoteFileKind.JPEG
                SonyPtpCodes.FORMAT_RAW -> RemoteFileKind.RAW
                SonyPtpCodes.FORMAT_MP4 -> RemoteFileKind.MP4
                else -> when {
                    path.endsWith(".JPG", ignoreCase = true) ||
                        path.endsWith(".JPEG", ignoreCase = true) -> RemoteFileKind.JPEG
                    path.endsWith(".ARW", ignoreCase = true) -> RemoteFileKind.RAW
                    path.endsWith(".MP4", ignoreCase = true) -> RemoteFileKind.MP4
                    else -> throw RemoteException(
                        kind = RemoteErrorKind.PROTOCOL_ERROR,
                        codeHex = RemoteException.formatCodeHex(formatCode),
                        message = "Unsupported formatCode ${RemoteException.formatCodeHex(formatCode)} for $path",
                    )
                }
            }
        }

        /**
         * Extracts the outer JPEG slice from a Sony Live View or preview payload.
         *
         * Locates the first `0xFF 0xD8 0xFF` SOI marker (skipping Sony binary headers without
         * false matches) and the last `0xFF 0xD9` EOI marker scanning backwards from the end
         * (avoiding truncating at an embedded EXIF thumbnail's EOI or trailing padding).
         */
        fun extractJpeg(raw: ByteArray): ByteArray? {
            if (raw.size < 4) return null
            var start = -1
            for (i in 0 until raw.size - 2) {
                if ((raw[i].toInt() and 0xFF) == 0xFF &&
                    (raw[i + 1].toInt() and 0xFF) == 0xD8 &&
                    (raw[i + 2].toInt() and 0xFF) == 0xFF
                ) {
                    start = i
                    break
                }
            }
            if (start < 0) return null

            var end = -1
            for (i in raw.size - 2 downTo start + 2) {
                if ((raw[i].toInt() and 0xFF) == 0xFF &&
                    (raw[i + 1].toInt() and 0xFF) == 0xD9
                ) {
                    end = i
                    break
                }
            }
            if (end < 0) return null
            return raw.copyOfRange(start, end + 2)
        }

        /**
         * Parses width and height from JPEG SOF0/SOF1/SOF2 (`0xFFC0..0xFFC2`) markers.
         * Returns `JpegDimensions(0, 0)` if absent or malformed.
         */
        fun parseJpegDimensions(jpeg: ByteArray): JpegDimensions {
            if (jpeg.size < 4 ||
                (jpeg[0].toInt() and 0xFF) != 0xFF ||
                (jpeg[1].toInt() and 0xFF) != 0xD8
            ) {
                return JpegDimensions(0, 0)
            }
            var pos = 2
            while (pos < jpeg.size) {
                if ((jpeg[pos].toInt() and 0xFF) != 0xFF) return JpegDimensions(0, 0)
                while (pos < jpeg.size && (jpeg[pos].toInt() and 0xFF) == 0xFF) {
                    pos++
                }
                if (pos >= jpeg.size) return JpegDimensions(0, 0)
                val marker = jpeg[pos].toInt() and 0xFF
                pos++

                // Standalone markers without length field
                if (marker == 0x00 || marker == 0x01 || marker in 0xD0..0xD7 || marker == 0xD8) {
                    continue
                }
                // Stop at SOS or EOI
                if (marker == 0xDA || marker == 0xD9) {
                    return JpegDimensions(0, 0)
                }
                if (pos + 2 > jpeg.size) return JpegDimensions(0, 0)
                val segmentLength = readU16Be(jpeg, pos)
                if (segmentLength < 2 || pos + segmentLength > jpeg.size) {
                    return JpegDimensions(0, 0)
                }
                if (marker in 0xC0..0xC2 && segmentLength >= 7) {
                    val height = readU16Be(jpeg, pos + 3)
                    val width = readU16Be(jpeg, pos + 5)
                    return JpegDimensions(width = width, height = height)
                }
                pos += segmentLength
            }
            return JpegDimensions(0, 0)
        }

        /** Post-`0x1003 CloseSession` settle delay allowing the camera's USB state machine to reset `IS_OPEN -> 0`. */
        const val DEFAULT_CLOSE_SESSION_SETTLE_MS: Long = 150L

        private fun sleepQuietly(ms: Long) {
            if (ms <= 0L) return
            try {
                Thread.sleep(ms)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }
}
