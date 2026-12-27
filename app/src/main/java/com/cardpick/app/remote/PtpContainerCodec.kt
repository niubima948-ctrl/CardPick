package com.cardpick.app.remote

import kotlin.math.min

/**
 * Parsed 12-byte little-endian PTP USB Bulk container header.
 */
data class PtpContainerHeader(
    val totalLength: Long,
    val type: Int,
    val code: Int,
    val transactionId: Int,
) {
    /** Payload byte length excluding the 12-byte container header. */
    val payloadLength: Long
        get() = totalLength - PtpContainerCodec.HEADER_SIZE
}

/**
 * Pure Kotlin encoder/decoder for little-endian USB PTP Bulk containers.
 *
 * Zero Android dependencies so it can be tested directly on the JVM.
 */
object PtpContainerCodec {
    const val HEADER_SIZE: Int = 12
    const val MAX_PARAMS: Int = 5
    const val MAX_CONTROL_CONTAINER_SIZE: Int = HEADER_SIZE + MAX_PARAMS * 4

    const val TYPE_COMMAND: Int = 0x0001
    const val TYPE_DATA: Int = 0x0002
    const val TYPE_RESPONSE: Int = 0x0003
    const val TYPE_EVENT: Int = 0x0004

    const val OP_GET_DEVICE_INFO: Int = 0x1001
    const val OP_OPEN_SESSION: Int = 0x1002
    const val OP_CLOSE_SESSION: Int = 0x1003
    const val OP_SONY_OPEN_REMOTE_MODE: Int = 0x9210

    const val RESP_OK: Int = 0x2001
    const val RESP_SESSION_ALREADY_OPEN: Int = 0x201E

    const val DEFAULT_MAX_CONTAINER_BYTES: Long = 64L * 1024L * 1024L

    fun readU16Le(buffer: ByteArray, offset: Int): Int {
        return (buffer[offset].toInt() and 0xFF) or
            ((buffer[offset + 1].toInt() and 0xFF) shl 8)
    }

    fun readI32Le(buffer: ByteArray, offset: Int): Int {
        return (buffer[offset].toInt() and 0xFF) or
            ((buffer[offset + 1].toInt() and 0xFF) shl 8) or
            ((buffer[offset + 2].toInt() and 0xFF) shl 16) or
            ((buffer[offset + 3].toInt() and 0xFF) shl 24)
    }

    fun readU32Le(buffer: ByteArray, offset: Int): Long {
        return readI32Le(buffer, offset).toLong() and 0xFFFF_FFFFL
    }

    fun writeU16Le(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value and 0xFF).toByte()
        buffer[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    fun writeI32Le(buffer: ByteArray, offset: Int, value: Int) {
        buffer[offset] = (value and 0xFF).toByte()
        buffer[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buffer[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        buffer[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    fun encodeCommand(
        code: Int,
        transactionId: Int,
        params: IntArray = IntArray(0),
    ): ByteArray {
        require(code in 0..0xFFFF) { "PTP opcode out of 16-bit range: $code" }
        require(params.size <= MAX_PARAMS) { "PTP command supports at most $MAX_PARAMS parameters, got ${params.size}" }
        val totalLength = HEADER_SIZE + params.size * 4
        val out = ByteArray(totalLength)
        writeI32Le(out, 0, totalLength)
        writeU16Le(out, 4, TYPE_COMMAND)
        writeU16Le(out, 6, code)
        writeI32Le(out, 8, transactionId)
        for (i in params.indices) {
            writeI32Le(out, HEADER_SIZE + i * 4, params[i])
        }
        return out
    }

    fun encodeDataHeader(
        code: Int,
        transactionId: Int,
        payloadLength: Int,
        dest: ByteArray = ByteArray(HEADER_SIZE),
        destOffset: Int = 0,
    ): ByteArray {
        require(code in 0..0xFFFF) { "PTP opcode out of 16-bit range: $code" }
        require(payloadLength >= 0) { "PTP data payload length must be non-negative: $payloadLength" }
        val totalLength = HEADER_SIZE.toLong() + payloadLength.toLong()
        require(totalLength <= 0xFFFF_FFFFL) { "PTP data container exceeds uint32 length: $totalLength" }
        require(destOffset >= 0 && destOffset + HEADER_SIZE <= dest.size) {
            "Destination buffer too small for PTP data header"
        }
        writeI32Le(dest, destOffset, totalLength.toInt())
        writeU16Le(dest, destOffset + 4, TYPE_DATA)
        writeU16Le(dest, destOffset + 6, code)
        writeI32Le(dest, destOffset + 8, transactionId)
        return dest
    }

    fun encodeDataContainer(
        code: Int,
        transactionId: Int,
        payload: ByteArray,
        offset: Int = 0,
        length: Int = payload.size - offset,
    ): ByteArray {
        require(offset >= 0 && length >= 0 && offset <= payload.size - length) {
            "Invalid payload slice: offset=$offset, length=$length, size=${payload.size}"
        }
        val out = ByteArray(HEADER_SIZE + length)
        encodeDataHeader(code = code, transactionId = transactionId, payloadLength = length, dest = out, destOffset = 0)
        if (length > 0) {
            payload.copyInto(destination = out, destinationOffset = HEADER_SIZE, startIndex = offset, endIndex = offset + length)
        }
        return out
    }

    fun encodeResponse(
        code: Int,
        transactionId: Int,
        params: IntArray = IntArray(0),
    ): ByteArray {
        require(code in 0..0xFFFF) { "PTP response code out of 16-bit range: $code" }
        require(params.size <= MAX_PARAMS) { "PTP response supports at most $MAX_PARAMS parameters, got ${params.size}" }
        val totalLength = HEADER_SIZE + params.size * 4
        val out = ByteArray(totalLength)
        writeI32Le(out, 0, totalLength)
        writeU16Le(out, 4, TYPE_RESPONSE)
        writeU16Le(out, 6, code)
        writeI32Le(out, 8, transactionId)
        for (i in params.indices) {
            writeI32Le(out, HEADER_SIZE + i * 4, params[i])
        }
        return out
    }

    fun decodeHeader(
        buffer: ByteArray,
        offset: Int = 0,
        length: Int = buffer.size - offset,
        maxContainerBytes: Long = DEFAULT_MAX_CONTAINER_BYTES,
    ): PtpContainerHeader {
        require(offset >= 0 && length >= 0 && offset <= buffer.size - length) {
            "Invalid buffer slice: offset=$offset, length=$length, size=${buffer.size}"
        }
        if (length < HEADER_SIZE) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                message = "PTP container header truncated: got $length bytes, expected at least $HEADER_SIZE",
            )
        }
        val totalLength = readU32Le(buffer, offset)
        val type = readU16Le(buffer, offset + 4)
        val code = readU16Le(buffer, offset + 6)
        val txId = readI32Le(buffer, offset + 8)

        if (totalLength < HEADER_SIZE || totalLength > maxContainerBytes) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                codeHex = RemoteException.formatCodeHex(code),
                responseCode = code,
                message = "Invalid PTP container length $totalLength (limit $maxContainerBytes)",
            )
        }
        if (type !in TYPE_COMMAND..TYPE_EVENT) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                codeHex = RemoteException.formatCodeHex(code),
                responseCode = code,
                message = "Unknown PTP container type: $type",
            )
        }
        return PtpContainerHeader(
            totalLength = totalLength,
            type = type,
            code = code,
            transactionId = txId,
        )
    }

    fun decodeResponse(
        buffer: ByteArray,
        offset: Int = 0,
        length: Int = buffer.size - offset,
        expectedTransactionId: Int? = null,
    ): PtpResponse {
        val header = decodeHeader(
            buffer = buffer,
            offset = offset,
            length = length,
            maxContainerBytes = DEFAULT_MAX_CONTAINER_BYTES,
        )
        if (header.type != TYPE_RESPONSE) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                codeHex = RemoteException.formatCodeHex(header.code),
                responseCode = header.code,
                message = "Expected PTP Response container (3), got type ${header.type}",
            )
        }
        if (header.totalLength > length.toLong()) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                codeHex = RemoteException.formatCodeHex(header.code),
                responseCode = header.code,
                message = "Truncated PTP Response container: expected ${header.totalLength} bytes, got $length",
            )
        }
        val payloadLen = header.payloadLength
        if (payloadLen % 4L != 0L) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                codeHex = RemoteException.formatCodeHex(header.code),
                responseCode = header.code,
                message = "PTP Response payload length is not 4-byte aligned: $payloadLen",
            )
        }
        val paramCount = (payloadLen / 4L).toInt()
        if (paramCount > MAX_PARAMS) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                codeHex = RemoteException.formatCodeHex(header.code),
                responseCode = header.code,
                message = "PTP Response has too many parameters: $paramCount (max $MAX_PARAMS)",
            )
        }
        if (expectedTransactionId != null && header.transactionId != expectedTransactionId) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                codeHex = RemoteException.formatCodeHex(header.code),
                responseCode = header.code,
                message = "PTP Response transaction ID mismatch: expected $expectedTransactionId, got ${header.transactionId}",
            )
        }
        val params = IntArray(paramCount)
        for (i in 0 until paramCount) {
            params[i] = readI32Le(buffer, offset + HEADER_SIZE + i * 4)
        }
        return PtpResponse(
            code = header.code,
            transactionId = header.transactionId,
            params = params,
        )
    }

    /**
     * Returns `true` when an outbound Bulk transfer of [transferByteCount] bytes ends on an
     * exact [maxPacketSize] boundary and therefore requires a trailing zero-length packet (ZLP).
     */
    fun needsZeroLengthPacket(transferByteCount: Long, maxPacketSize: Int): Boolean {
        return transferByteCount > 0L && maxPacketSize > 0 && (transferByteCount % maxPacketSize.toLong()) == 0L
    }

    /**
     * Computes a Bulk IN read length that is a positive multiple of [maxPacketSize] (preventing
     * xHCI `-EOVERFLOW` babble errors) and bounded by [maxChunkSize] rounded down to a packet
     * multiple.
     */
    fun computeBulkInReadLength(
        remainingBytes: Long,
        maxPacketSize: Int,
        maxChunkSize: Int,
    ): Int {
        val pkt = if (maxPacketSize > 0) maxPacketSize else 512
        val effectiveMaxChunk = if (maxChunkSize >= pkt) {
            (maxChunkSize / pkt) * pkt
        } else {
            pkt
        }
        if (remainingBytes <= 0L) return pkt
        val packetsNeeded = ((remainingBytes + pkt.toLong() - 1L) / pkt.toLong())
        val alignedNeeded = packetsNeeded * pkt.toLong()
        return min(alignedNeeded, effectiveMaxChunk.toLong()).toInt()
    }
}

/**
 * Minimal synchronous Bulk pipe abstraction allowing [PtpBulkTransactionEngine] to be
 * thoroughly tested on the JVM without Android's `UsbDeviceConnection`.
 */
internal interface PtpBulkPipe {
    val maxPacketSizeOut: Int
    val maxPacketSizeIn: Int
    val maxChunkBytes: Int

    fun writeBulk(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Int): Int

    fun readBulk(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Int): Int

    fun isDeviceConnected(): Boolean = true
}

/**
 * Single-transaction synchronous PTP Bulk engine implementing:
 * `Command -> optional Data Out or streaming Data In -> Response`.
 *
 * Callers must serialize concurrent invocations (e.g., via `synchronized` or a `Mutex`).
 */
internal class PtpBulkTransactionEngine(
    private val pipe: PtpBulkPipe,
    private val commandTimeoutMs: Int = 5_000,
    private val dataTimeoutMs: Int = 15_000,
    private val maxContainerBytes: Long = PtpContainerCodec.DEFAULT_MAX_CONTAINER_BYTES,
    private val logger: (String) -> Unit = {},
) {
    @Volatile
    private var _lastResponseCode: Int = 0

    @Volatile
    private var _lastResponseParams: IntArray = IntArray(0)

    private var inSession: Boolean = false
    private var nextTransactionId: Int = 1

    private val effectiveReadBufSize: Int = maxOf(
        PtpContainerCodec.computeBulkInReadLength(
            remainingBytes = pipe.maxChunkBytes.toLong().coerceAtLeast(1L),
            maxPacketSize = pipe.maxPacketSizeIn,
            maxChunkSize = pipe.maxChunkBytes,
        ),
        pipe.maxPacketSizeIn.coerceAtLeast(512),
    )

    private val effectiveWriteChunkSize: Int = run {
        val pkt = if (pipe.maxPacketSizeOut > 0) pipe.maxPacketSizeOut else 512
        if (pipe.maxChunkBytes >= pkt) (pipe.maxChunkBytes / pkt) * pkt else pipe.maxChunkBytes.coerceAtLeast(PtpContainerCodec.HEADER_SIZE)
    }

    private val readBuf = ByteArray(effectiveReadBufSize)
    private val writeChunkBuf = ByteArray(maxOf(effectiveWriteChunkSize, PtpContainerCodec.MAX_CONTROL_CONTAINER_SIZE))
    private val emptyZlpBuf = ByteArray(0)

    val lastResponseCode: Int
        get() = _lastResponseCode

    val lastResponseParams: IntArray
        get() = _lastResponseParams.copyOf()

    fun executeCommand(
        code: Int,
        params: IntArray = IntArray(0),
        dataOut: ByteArray? = null,
        onDataChunk: ((buffer: ByteArray, offset: Int, length: Int) -> Unit)? = null,
    ): PtpResponse {
        val opCode = code and 0xFFFF
        if (params.size > PtpContainerCodec.MAX_PARAMS) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                codeHex = RemoteException.formatCodeHex(opCode),
                message = "Too many PTP command parameters: ${params.size} (max ${PtpContainerCodec.MAX_PARAMS})",
            )
        }

        val txId = allocateTransactionId(opCode)

        // 1. Command phase
        val commandBytes = PtpContainerCodec.encodeCommand(opCode, txId, params)
        writeAll(commandBytes, 0, commandBytes.size, commandTimeoutMs, "Command")
        if (PtpContainerCodec.needsZeroLengthPacket(commandBytes.size.toLong(), pipe.maxPacketSizeOut)) {
            sendZeroLengthPacket(commandTimeoutMs, "Command", txId)
        }

        // 2. Optional Data OUT phase
        if (dataOut != null) {
            writeDataOut(opCode, txId, dataOut)
        }

        // 3. Read first incoming container header (Data IN or Response)
        val spill = SpilloverBuffer()
        val headerBuf = ByteArray(PtpContainerCodec.HEADER_SIZE)
        val firstRead = readContainerHeader(headerBuf, spill, if (dataOut == null) dataTimeoutMs else commandTimeoutMs)
        val header = PtpContainerCodec.decodeHeader(
            buffer = headerBuf,
            offset = 0,
            length = PtpContainerCodec.HEADER_SIZE,
            maxContainerBytes = maxContainerBytes,
        )

        return when (header.type) {
            PtpContainerCodec.TYPE_RESPONSE -> {
                val response = readResponseAfterHeader(header, headerBuf, firstRead, spill, txId)
                recordResponse(opCode, response)
                response
            }

            PtpContainerCodec.TYPE_DATA -> {
                if (dataOut != null) {
                    throw RemoteException(
                        kind = RemoteErrorKind.PROTOCOL_ERROR,
                        codeHex = RemoteException.formatCodeHex(header.code),
                        responseCode = header.code,
                        message = "Unexpected PTP Data IN container after Data OUT phase",
                    )
                }
                if (header.transactionId != txId) {
                    throw RemoteException(
                        kind = RemoteErrorKind.PROTOCOL_ERROR,
                        codeHex = RemoteException.formatCodeHex(header.code),
                        responseCode = header.code,
                        message = "PTP Data transaction ID mismatch: expected $txId, got ${header.transactionId}",
                    )
                }
                if (header.code != opCode) {
                    throw RemoteException(
                        kind = RemoteErrorKind.PROTOCOL_ERROR,
                        codeHex = RemoteException.formatCodeHex(header.code),
                        responseCode = header.code,
                        message = "PTP Data opcode mismatch: expected ${RemoteException.formatCodeHex(opCode)}, got ${RemoteException.formatCodeHex(header.code)}",
                    )
                }

                val dataTruncated = streamDataInPayload(header.payloadLength, firstRead, spill, onDataChunk)

                // 4. Read Response container after Data IN
                val respHeaderBuf = ByteArray(PtpContainerCodec.HEADER_SIZE)
                val respFirstRead = readContainerHeader(respHeaderBuf, spill, commandTimeoutMs)
                val respHeader = PtpContainerCodec.decodeHeader(
                    buffer = respHeaderBuf,
                    offset = 0,
                    length = PtpContainerCodec.HEADER_SIZE,
                    maxContainerBytes = maxContainerBytes,
                )
                if (respHeader.type != PtpContainerCodec.TYPE_RESPONSE) {
                    throw RemoteException(
                        kind = RemoteErrorKind.PROTOCOL_ERROR,
                        codeHex = RemoteException.formatCodeHex(respHeader.code),
                        responseCode = respHeader.code,
                        message = "Expected PTP Response after Data IN, got container type ${respHeader.type}",
                    )
                }
                val response = readResponseAfterHeader(respHeader, respHeaderBuf, respFirstRead, spill, txId)
                recordResponse(opCode, response)

                if (dataTruncated && response.code == PtpContainerCodec.RESP_OK) {
                    throw RemoteException(
                        kind = RemoteErrorKind.PROTOCOL_ERROR,
                        codeHex = RemoteException.formatCodeHex(response.code),
                        responseCode = response.code,
                        message = "PTP Data IN phase was truncated despite OK response",
                    )
                }
                response
            }

            else -> {
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    codeHex = RemoteException.formatCodeHex(header.code),
                    responseCode = header.code,
                    message = "Unexpected PTP container type during transaction: ${header.type}",
                )
            }
        }
    }

    private fun allocateTransactionId(opCode: Int): Int {
        return when {
            opCode == PtpContainerCodec.OP_OPEN_SESSION ||
                (opCode == PtpContainerCodec.OP_SONY_OPEN_REMOTE_MODE && !inSession) -> {
                nextTransactionId = 1
                0
            }

            opCode == PtpContainerCodec.OP_GET_DEVICE_INFO && !inSession -> 0

            else -> {
                val txId = nextTransactionId
                val next = txId + 1
                nextTransactionId = if (next == 0) 1 else next
                txId
            }
        }
    }

    private fun recordResponse(opCode: Int, response: PtpResponse) {
        _lastResponseCode = response.code
        _lastResponseParams = response.params.copyOf()
        val respCode = response.code and 0xFFFF
        val isExpectedLiveViewBusy = opCode == 0x1009 && (respCode == 0x2019 || respCode == 0x200F)
        if (respCode != PtpContainerCodec.RESP_OK && !isExpectedLiveViewBusy) {
            logger(
                "[PTP] tx#${response.transactionId} op=${RemoteException.formatCodeHex(opCode)} " +
                    "resp=${RemoteException.formatCodeHex(respCode)} params=${response.params.contentToString()}",
            )
        }
        when (opCode) {
            PtpContainerCodec.OP_OPEN_SESSION,
            PtpContainerCodec.OP_SONY_OPEN_REMOTE_MODE,
            -> {
                if (response.code == PtpContainerCodec.RESP_OK ||
                    response.code == PtpContainerCodec.RESP_SESSION_ALREADY_OPEN
                ) {
                    inSession = true
                }
            }

            PtpContainerCodec.OP_CLOSE_SESSION -> {
                inSession = false
            }
        }
    }

    private fun writeDataOut(opCode: Int, txId: Int, dataOut: ByteArray) {
        val totalOut = PtpContainerCodec.HEADER_SIZE.toLong() + dataOut.size.toLong()
        val firstChunkCapacity = effectiveWriteChunkSize - PtpContainerCodec.HEADER_SIZE
        val firstPayloadLen = min(dataOut.size, firstChunkCapacity)

        PtpContainerCodec.encodeDataHeader(
            code = opCode,
            transactionId = txId,
            payloadLength = dataOut.size,
            dest = writeChunkBuf,
            destOffset = 0,
        )
        if (firstPayloadLen > 0) {
            dataOut.copyInto(
                destination = writeChunkBuf,
                destinationOffset = PtpContainerCodec.HEADER_SIZE,
                startIndex = 0,
                endIndex = firstPayloadLen,
            )
        }
        writeAll(writeChunkBuf, 0, PtpContainerCodec.HEADER_SIZE + firstPayloadLen, dataTimeoutMs, "Data OUT")

        if (firstPayloadLen < dataOut.size) {
            writeAll(dataOut, firstPayloadLen, dataOut.size - firstPayloadLen, dataTimeoutMs, "Data OUT")
        }

        if (PtpContainerCodec.needsZeroLengthPacket(totalOut, pipe.maxPacketSizeOut)) {
            sendZeroLengthPacket(dataTimeoutMs, "Data OUT", txId)
        }
    }

    private fun writeAll(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Int, phase: String) {
        var sent = 0
        while (sent < length) {
            val chunk = min(length - sent, effectiveWriteChunkSize)
            val rc = pipe.writeBulk(buffer, offset + sent, chunk, timeoutMs)
            if (rc < 0) {
                throwIoError("USB bulk write failed during $phase phase (rc=$rc)")
            }
            if (rc == 0) {
                throw RemoteException(
                    kind = RemoteErrorKind.USB_IO_ERROR,
                    message = "USB bulk write stalled (0 bytes sent) during $phase phase",
                )
            }
            sent += rc
        }
    }

    private fun sendZeroLengthPacket(timeoutMs: Int, phase: String, txId: Int) {
        logger("[PTP] tx#$txId ZLP OUT ($phase)")
        val rc = pipe.writeBulk(emptyZlpBuf, 0, 0, timeoutMs)
        if (rc < 0) {
            throwIoError("USB bulk ZLP write failed during $phase phase (rc=$rc)")
        }
    }

    private fun readContainerHeader(
        headerBuf: ByteArray,
        spill: SpilloverBuffer,
        timeoutMs: Int,
    ): HeaderReadResult {
        var filled = 0
        var zlpCount = 0
        var lastRawLen = 0
        var tailFromReadBuf = false
        var tailOffset = 0
        var tailLength = 0

        if (spill.available > 0) {
            val take = spill.consumeInto(headerBuf, 0, PtpContainerCodec.HEADER_SIZE)
            filled += take
        }

        while (filled < PtpContainerCodec.HEADER_SIZE) {
            val reqLen = PtpContainerCodec.computeBulkInReadLength(
                remainingBytes = (PtpContainerCodec.HEADER_SIZE - filled).toLong(),
                maxPacketSize = pipe.maxPacketSizeIn,
                maxChunkSize = pipe.maxChunkBytes,
            )
            val n = pipe.readBulk(readBuf, 0, reqLen, timeoutMs)
            if (n < 0) {
                throwIoError("USB bulk read failed while reading PTP container header (rc=$n)")
            }
            if (n == 0) {
                if (filled == 0 && zlpCount < MAX_LEADING_ZLPS) {
                    zlpCount++
                    if (zlpCount > 1) {
                        logger("[PTP] skipped leading ZLP #$zlpCount (header)")
                    }
                    continue
                }
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    message = "Unexpected zero-length packet while reading PTP container header (filled=$filled)",
                )
            }
            val take = min(n, PtpContainerCodec.HEADER_SIZE - filled)
            readBuf.copyInto(destination = headerBuf, destinationOffset = filled, startIndex = 0, endIndex = take)
            filled += take
            lastRawLen = n
            if (n > take) {
                tailFromReadBuf = true
                tailOffset = take
                tailLength = n - take
            }
        }

        return HeaderReadResult(
            lastRawReadLen = lastRawLen,
            tailFromReadBuf = tailFromReadBuf,
            tailOffset = tailOffset,
            tailLength = tailLength,
        )
    }

    private fun streamDataInPayload(
        totalPayloadLength: Long,
        firstRead: HeaderReadResult,
        spill: SpilloverBuffer,
        onDataChunk: ((buffer: ByteArray, offset: Int, length: Int) -> Unit)?,
    ): Boolean {
        var remaining = totalPayloadLength
        var dataTruncated = false
        val maxPkt = pipe.maxPacketSizeIn

        // First drain any leftover bytes that arrived in the same buffer as the header
        if (firstRead.tailFromReadBuf && firstRead.tailLength > 0) {
            val toDeliver = min(firstRead.tailLength.toLong(), remaining).toInt()
            if (toDeliver > 0) {
                onDataChunk?.invoke(readBuf, firstRead.tailOffset, toDeliver)
                remaining -= toDeliver.toLong()
            }
            if (firstRead.tailLength > toDeliver) {
                val extra = firstRead.tailLength - toDeliver
                logger("[PTP] dataIn spillover=${extra}B (after header)")
                spill.store(readBuf, firstRead.tailOffset + toDeliver, extra)
            } else if (remaining > 0L && maxPkt > 0 && (firstRead.lastRawReadLen % maxPkt) != 0) {
                logger("[PTP] dataIn truncated rem=$remaining lastRead=${firstRead.lastRawReadLen} mps=$maxPkt (after header)")
                dataTruncated = true
            }
        } else if (spill.available > 0) {
            val spillTake = min(spill.available.toLong(), remaining).toInt()
            if (spillTake > 0) {
                val slice = ByteArray(spillTake)
                spill.consumeInto(slice, 0, spillTake)
                onDataChunk?.invoke(slice, 0, spillTake)
                remaining -= spillTake.toLong()
            }
        } else if (remaining > 0L && firstRead.lastRawReadLen > 0 && maxPkt > 0 && (firstRead.lastRawReadLen % maxPkt) != 0) {
            logger("[PTP] dataIn truncated rem=$remaining lastRead=${firstRead.lastRawReadLen} mps=$maxPkt (header-only)")
            dataTruncated = true
        }

        while (remaining > 0L && !dataTruncated) {
            val reqLen = PtpContainerCodec.computeBulkInReadLength(
                remainingBytes = remaining,
                maxPacketSize = pipe.maxPacketSizeIn,
                maxChunkSize = pipe.maxChunkBytes,
            )
            val n = pipe.readBulk(readBuf, 0, reqLen, dataTimeoutMs)
            if (n < 0) {
                throwIoError("USB bulk read failed during Data IN phase (rc=$n)")
            }
            if (n == 0) {
                logger("[PTP] dataIn truncated rem=$remaining lastRead=0 mps=$maxPkt")
                dataTruncated = true
                break
            }
            val toDeliver = min(n.toLong(), remaining).toInt()
            if (toDeliver > 0) {
                onDataChunk?.invoke(readBuf, 0, toDeliver)
                remaining -= toDeliver.toLong()
            }
            if (n > toDeliver) {
                val extra = n - toDeliver
                logger("[PTP] dataIn spillover=${extra}B")
                spill.store(readBuf, toDeliver, extra)
                break
            }
            if (remaining > 0L && maxPkt > 0 && (n % maxPkt) != 0) {
                logger("[PTP] dataIn truncated rem=$remaining lastRead=$n mps=$maxPkt")
                dataTruncated = true
                break
            }
        }

        return dataTruncated
    }

    private fun readResponseAfterHeader(
        header: PtpContainerHeader,
        headerBuf: ByteArray,
        firstRead: HeaderReadResult,
        spill: SpilloverBuffer,
        expectedTxId: Int,
    ): PtpResponse {
        if (header.totalLength > PtpContainerCodec.MAX_CONTROL_CONTAINER_SIZE.toLong()) {
            throw RemoteException(
                kind = RemoteErrorKind.PROTOCOL_ERROR,
                codeHex = RemoteException.formatCodeHex(header.code),
                responseCode = header.code,
                message = "PTP Response container too large: ${header.totalLength} bytes",
            )
        }
        val expectedLen = header.totalLength.toInt()
        val respBuf = ByteArray(expectedLen)
        headerBuf.copyInto(destination = respBuf, destinationOffset = 0, startIndex = 0, endIndex = PtpContainerCodec.HEADER_SIZE)
        var filled = PtpContainerCodec.HEADER_SIZE

        if (firstRead.tailFromReadBuf && firstRead.tailLength > 0 && filled < expectedLen) {
            val take = min(firstRead.tailLength, expectedLen - filled)
            readBuf.copyInto(
                destination = respBuf,
                destinationOffset = filled,
                startIndex = firstRead.tailOffset,
                endIndex = firstRead.tailOffset + take,
            )
            filled += take
        } else if (spill.available > 0 && filled < expectedLen) {
            filled += spill.consumeInto(respBuf, filled, expectedLen - filled)
        }

        var zlpCount = 0
        while (filled < expectedLen) {
            val reqLen = PtpContainerCodec.computeBulkInReadLength(
                remainingBytes = (expectedLen - filled).toLong(),
                maxPacketSize = pipe.maxPacketSizeIn,
                maxChunkSize = pipe.maxChunkBytes,
            )
            val n = pipe.readBulk(readBuf, 0, reqLen, commandTimeoutMs)
            if (n < 0) {
                throwIoError("USB bulk read failed while reading PTP Response payload (rc=$n)")
            }
            if (n == 0) {
                if (zlpCount < MAX_LEADING_ZLPS) {
                    zlpCount++
                    if (zlpCount > 1) {
                        logger("[PTP] skipped leading ZLP #$zlpCount (response)")
                    }
                    continue
                }
                throw RemoteException(
                    kind = RemoteErrorKind.PROTOCOL_ERROR,
                    codeHex = RemoteException.formatCodeHex(header.code),
                    responseCode = header.code,
                    message = "Unexpected ZLP while reading PTP Response payload (filled=$filled/$expectedLen)",
                )
            }
            val take = min(n, expectedLen - filled)
            readBuf.copyInto(destination = respBuf, destinationOffset = filled, startIndex = 0, endIndex = take)
            filled += take
        }

        return PtpContainerCodec.decodeResponse(
            buffer = respBuf,
            offset = 0,
            length = expectedLen,
            expectedTransactionId = expectedTxId,
        )
    }

    private fun throwIoError(message: String): Nothing {
        val connected = pipe.isDeviceConnected()
        logger("[PTP] ioError connected=$connected: $message")
        val kind = if (connected) {
            RemoteErrorKind.USB_IO_ERROR
        } else {
            RemoteErrorKind.DEVICE_DISCONNECTED
        }
        throw RemoteException(kind = kind, message = message)
    }

    private data class HeaderReadResult(
        val lastRawReadLen: Int,
        val tailFromReadBuf: Boolean,
        val tailOffset: Int,
        val tailLength: Int,
    )

    private class SpilloverBuffer {
        private var data: ByteArray? = null
        private var offset: Int = 0
        private var length: Int = 0

        val available: Int
            get() = length

        fun store(src: ByteArray, srcOffset: Int, count: Int) {
            if (count <= 0) return
            val copy = ByteArray(count)
            src.copyInto(destination = copy, destinationOffset = 0, startIndex = srcOffset, endIndex = srcOffset + count)
            data = copy
            offset = 0
            length = count
        }

        fun consumeInto(dest: ByteArray, destOffset: Int, maxCount: Int): Int {
            val buf = data ?: return 0
            val take = min(length, maxCount)
            if (take <= 0) return 0
            buf.copyInto(destination = dest, destinationOffset = destOffset, startIndex = offset, endIndex = offset + take)
            offset += take
            length -= take
            if (length == 0) {
                data = null
                offset = 0
            }
            return take
        }
    }

    private companion object {
        const val MAX_LEADING_ZLPS = 2
    }
}
