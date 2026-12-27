package com.cardpick.app.remote

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.ArrayDeque
import kotlin.math.min

class PtpContainerCodecTest {

    @Test
    fun encodeCommand_encodesZeroOneTwoAndFiveParamsIncludingHighBit() {
        val cmd0 = PtpContainerCodec.encodeCommand(0x1001, 0)
        assertEquals(12, cmd0.size)
        assertEquals(12L, PtpContainerCodec.readU32Le(cmd0, 0))
        assertEquals(PtpContainerCodec.TYPE_COMMAND, PtpContainerCodec.readU16Le(cmd0, 4))
        assertEquals(0x1001, PtpContainerCodec.readU16Le(cmd0, 6))
        assertEquals(0, PtpContainerCodec.readI32Le(cmd0, 8))

        val cmd1 = PtpContainerCodec.encodeCommand(0x1009, 7, intArrayOf(0xFFFFC002.toInt()))
        assertEquals(16, cmd1.size)
        assertEquals(16L, PtpContainerCodec.readU32Le(cmd1, 0))
        assertEquals(0xFFFFC002.toInt(), PtpContainerCodec.readI32Le(cmd1, 12))

        val cmd2 = PtpContainerCodec.encodeCommand(0x9210, 1, intArrayOf(1, 2))
        assertEquals(20, cmd2.size)
        assertEquals(1, PtpContainerCodec.readI32Le(cmd2, 12))
        assertEquals(2, PtpContainerCodec.readI32Le(cmd2, 16))

        val five = intArrayOf(0x80000001.toInt(), 0x01000002, 0x00010000, 0, 0x00040000)
        val cmd5 = PtpContainerCodec.encodeCommand(0x923D, 99, five)
        assertEquals(32, cmd5.size)
        for (i in five.indices) {
            assertEquals(five[i], PtpContainerCodec.readI32Le(cmd5, 12 + i * 4))
        }
    }

    @Test
    fun encodeCommand_rejectsTooManyParamsOrInvalidOpcode() {
        assertThrowsIllegalArgument {
            PtpContainerCodec.encodeCommand(0x1001, 1, IntArray(6))
        }
        assertThrowsIllegalArgument {
            PtpContainerCodec.encodeCommand(-1, 1)
        }
        assertThrowsIllegalArgument {
            PtpContainerCodec.encodeCommand(0x10000, 1)
        }
    }

    @Test
    fun encodeDataHeaderAndContainer_encodesEmptySmallAndSlicedPayloads() {
        val empty = PtpContainerCodec.encodeDataContainer(0x9207, 3, ByteArray(0))
        assertEquals(12, empty.size)
        assertEquals(12L, PtpContainerCodec.readU32Le(empty, 0))
        assertEquals(PtpContainerCodec.TYPE_DATA, PtpContainerCodec.readU16Le(empty, 4))
        assertEquals(0x9207, PtpContainerCodec.readU16Le(empty, 6))
        assertEquals(3, PtpContainerCodec.readI32Le(empty, 8))

        val s1Press = byteArrayOf(0x02, 0x00)
        val small = PtpContainerCodec.encodeDataContainer(0x9207, 4, s1Press)
        assertEquals(14, small.size)
        assertEquals(14L, PtpContainerCodec.readU32Le(small, 0))
        assertEquals(0x02.toByte(), small[12])
        assertEquals(0x00.toByte(), small[13])

        val source = byteArrayOf(9, 8, 1, 2, 3, 7)
        val sliced = PtpContainerCodec.encodeDataContainer(0x9207, 5, source, offset = 2, length = 3)
        assertEquals(15, sliced.size)
        assertArrayEquals(byteArrayOf(1, 2, 3), sliced.copyOfRange(12, 15))
    }

    @Test
    fun decodeResponse_decodesZeroTwoAndFiveParams() {
        val r0 = PtpContainerCodec.encodeResponse(0x2001, 1)
        val d0 = PtpContainerCodec.decodeResponse(r0, expectedTransactionId = 1)
        assertEquals(0x2001, d0.code)
        assertEquals(1, d0.transactionId)
        assertEquals(0, d0.params.size)

        val r2 = PtpContainerCodec.encodeResponse(0x2001, 42, intArrayOf(0x11223344, 0x55667788))
        val d2 = PtpContainerCodec.decodeResponse(r2, expectedTransactionId = 42)
        assertEquals(0x2001, d2.code)
        assertArrayEquals(intArrayOf(0x11223344, 0x55667788), d2.params)

        val r5 = PtpContainerCodec.encodeResponse(0x2019, 9, intArrayOf(1, 2, 3, 4, 5))
        val d5 = PtpContainerCodec.decodeResponse(r5, expectedTransactionId = 9)
        assertEquals(0x2019, d5.code)
        assertArrayEquals(intArrayOf(1, 2, 3, 4, 5), d5.params)
    }

    @Test
    fun decodeResponse_rejectsMalformedContainers() {
        // Truncated header (< 12)
        assertThrowsProtocolError { PtpContainerCodec.decodeResponse(ByteArray(11)) }

        // Declared length < 12
        val tooShort = ByteArray(12).also {
            PtpContainerCodec.writeI32Le(it, 0, 8)
            PtpContainerCodec.writeU16Le(it, 4, PtpContainerCodec.TYPE_RESPONSE)
            PtpContainerCodec.writeU16Le(it, 6, 0x2001)
        }
        assertThrowsProtocolError { PtpContainerCodec.decodeResponse(tooShort) }

        // Declared length exceeds buffer (truncated response)
        val truncated = ByteArray(12).also {
            PtpContainerCodec.writeI32Le(it, 0, 16)
            PtpContainerCodec.writeU16Le(it, 4, PtpContainerCodec.TYPE_RESPONSE)
            PtpContainerCodec.writeU16Le(it, 6, 0x2001)
        }
        assertThrowsProtocolError { PtpContainerCodec.decodeResponse(truncated) }

        // Non-4-byte aligned payload
        val unaligned = ByteArray(14).also {
            PtpContainerCodec.writeI32Le(it, 0, 14)
            PtpContainerCodec.writeU16Le(it, 4, PtpContainerCodec.TYPE_RESPONSE)
            PtpContainerCodec.writeU16Le(it, 6, 0x2001)
        }
        assertThrowsProtocolError { PtpContainerCodec.decodeResponse(unaligned) }

        // Too many params (> 5)
        val tooMany = ByteArray(36).also {
            PtpContainerCodec.writeI32Le(it, 0, 36)
            PtpContainerCodec.writeU16Le(it, 4, PtpContainerCodec.TYPE_RESPONSE)
            PtpContainerCodec.writeU16Le(it, 6, 0x2001)
        }
        assertThrowsProtocolError { PtpContainerCodec.decodeResponse(tooMany) }

        // Wrong container type
        val wrongType = PtpContainerCodec.encodeCommand(0x1001, 1)
        assertThrowsProtocolError { PtpContainerCodec.decodeResponse(wrongType) }

        // Unknown container type
        val unknownType = ByteArray(12).also {
            PtpContainerCodec.writeI32Le(it, 0, 12)
            PtpContainerCodec.writeU16Le(it, 4, 0x0009)
            PtpContainerCodec.writeU16Le(it, 6, 0x2001)
        }
        assertThrowsProtocolError { PtpContainerCodec.decodeResponse(unknownType) }

        // Overflow / exceeds maxContainerBytes
        val overflow = ByteArray(12).also {
            PtpContainerCodec.writeI32Le(it, 0, -1) // 0xFFFF_FFFF
            PtpContainerCodec.writeU16Le(it, 4, PtpContainerCodec.TYPE_RESPONSE)
            PtpContainerCodec.writeU16Le(it, 6, 0x2001)
        }
        assertThrowsProtocolError { PtpContainerCodec.decodeResponse(overflow) }

        // Transaction ID mismatch
        val mismatch = PtpContainerCodec.encodeResponse(0x2001, 5)
        assertThrowsProtocolError { PtpContainerCodec.decodeResponse(mismatch, expectedTransactionId = 6) }
    }

    @Test
    fun zlpAndBulkInReadLengthCalculations_matchUsbPacketBoundaries() {
        assertFalse(PtpContainerCodec.needsZeroLengthPacket(0, 512))
        assertFalse(PtpContainerCodec.needsZeroLengthPacket(12, 512))
        assertTrue(PtpContainerCodec.needsZeroLengthPacket(512, 512))
        assertTrue(PtpContainerCodec.needsZeroLengthPacket(1024, 512))
        assertFalse(PtpContainerCodec.needsZeroLengthPacket(512, 1024))
        assertTrue(PtpContainerCodec.needsZeroLengthPacket(1024, 1024))

        // USB 2.0 (512B packets, 16 KiB max chunk)
        assertEquals(512, PtpContainerCodec.computeBulkInReadLength(12, 512, 16 * 1024))
        assertEquals(512, PtpContainerCodec.computeBulkInReadLength(512, 512, 16 * 1024))
        assertEquals(1024, PtpContainerCodec.computeBulkInReadLength(513, 512, 16 * 1024))
        assertEquals(16 * 1024, PtpContainerCodec.computeBulkInReadLength(100_000, 512, 16 * 1024))

        // USB 3.0 (1024B packets, unaligned maxChunk rounded down)
        assertEquals(1024, PtpContainerCodec.computeBulkInReadLength(12, 1024, 16 * 1024))
        assertEquals(2048, PtpContainerCodec.computeBulkInReadLength(1025, 1024, 16 * 1024))
        assertEquals(15 * 1024, PtpContainerCodec.computeBulkInReadLength(50_000, 1024, 15 * 1024 + 500))
    }

    @Test
    fun engine_sequencesTransactionIdsAndProtectsLastResponseParams() {
        val pipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val engine = PtpBulkTransactionEngine(pipe)

        // 1. GetDeviceInfo before OpenSession uses txId = 0
        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 0, intArrayOf(100)))
        val rInfo = engine.executeCommand(PtpContainerCodec.OP_GET_DEVICE_INFO)
        assertEquals(0, rInfo.transactionId)
        assertEquals(0, PtpContainerCodec.readI32Le(pipe.writes[0], 8))

        // 2. OpenSession uses txId = 0 and resets sequence to 1
        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 0))
        val rOpen = engine.executeCommand(PtpContainerCodec.OP_OPEN_SESSION, intArrayOf(1))
        assertEquals(0, rOpen.transactionId)
        assertEquals(0, PtpContainerCodec.readI32Le(pipe.writes[1], 8))

        // 3. Subsequent commands increment txId: 1, 2
        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 1, intArrayOf(0xAAAA, 0xBBBB)))
        val r1 = engine.executeCommand(0x9210, intArrayOf(1, 2))
        assertEquals(1, r1.transactionId)
        assertEquals(1, PtpContainerCodec.readI32Le(pipe.writes[2], 8))
        assertEquals(0x2001, engine.lastResponseCode)
        val copyParams = engine.lastResponseParams
        assertArrayEquals(intArrayOf(0xAAAA, 0xBBBB), copyParams)
        copyParams[0] = 0 // mutate caller copy
        assertEquals(0xAAAA, engine.lastResponseParams[0])

        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 2))
        val r2 = engine.executeCommand(0x9209)
        assertEquals(2, r2.transactionId)
        assertEquals(2, PtpContainerCodec.readI32Le(pipe.writes[3], 8))

        // 4. CloseSession ends session; subsequent GetDeviceInfo uses txId = 3 (already incremented) or 0
        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 3))
        engine.executeCommand(PtpContainerCodec.OP_CLOSE_SESSION)
        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 0))
        val rInfoAfterClose = engine.executeCommand(PtpContainerCodec.OP_GET_DEVICE_INFO)
        assertEquals(0, rInfoAfterClose.transactionId)
    }

    @Test
    fun engine_sonyOpenRemoteModeWithoutOpenSessionUsesTxIdZeroAndStartsSession() {
        val pipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val engine = PtpBulkTransactionEngine(pipe)

        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 0))
        val rInfo = engine.executeCommand(PtpContainerCodec.OP_GET_DEVICE_INFO)
        assertEquals(0, rInfo.transactionId)
        assertEquals(0, PtpContainerCodec.readI32Le(pipe.writes[0], 8))

        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 0))
        val rMode2 = engine.executeCommand(PtpContainerCodec.OP_SONY_OPEN_REMOTE_MODE, intArrayOf(1, 2))
        assertEquals(0, rMode2.transactionId)
        assertEquals(0, PtpContainerCodec.readI32Le(pipe.writes[1], 8))

        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 1))
        val rConnect = engine.executeCommand(0x9201, intArrayOf(1, 0, 0))
        assertEquals(1, rConnect.transactionId)
        assertEquals(1, PtpContainerCodec.readI32Le(pipe.writes[2], 8))

        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 2))
        val rExt = engine.executeCommand(0x9202, intArrayOf(300))
        assertEquals(2, rExt.transactionId)
        assertEquals(2, PtpContainerCodec.readI32Le(pipe.writes[3], 8))
    }

    @Test
    fun engine_dataOut_handlesSmallExactMultipleZlpAndChunkingUnder16KiB() {
        // Small 2-byte SonyControlDevice (0x9207)
        val smallPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val smallEngine = PtpBulkTransactionEngine(smallPipe)
        smallPipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 1))
        smallEngine.executeCommand(0x9207, intArrayOf(0xD2C1), dataOut = byteArrayOf(0x02, 0x00))
        assertEquals(2, smallPipe.writes.size) // Command + Data (no ZLP)
        assertArrayEquals(
            PtpContainerCodec.encodeDataContainer(0x9207, 1, byteArrayOf(0x02, 0x00)),
            smallPipe.writes[1],
        )

        // Exact maxPacketSize multiple (12-byte header + 500-byte payload = 512 bytes) -> must emit ZLP
        val zlpPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val zlpEngine = PtpBulkTransactionEngine(zlpPipe)
        zlpPipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 1))
        zlpEngine.executeCommand(0x9207, intArrayOf(0xD2C1), dataOut = ByteArray(500) { it.toByte() })
        assertEquals(3, zlpPipe.writes.size) // Command + 512B Data + 0B ZLP
        assertEquals(512, zlpPipe.writes[1].size)
        assertEquals(0, zlpPipe.writes[2].size)

        // Large payload (> 16 KiB) must be split into URBs <= 16 KiB
        val chunkPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512, maxChunk = 16 * 1024)
        val chunkEngine = PtpBulkTransactionEngine(chunkPipe)
        val largePayload = ByteArray(40_000) { (it * 31 + 7).toByte() }
        chunkPipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 1))
        chunkEngine.executeCommand(0x9207, intArrayOf(0xD2C1), dataOut = largePayload)
        // Drop command write (index 0) and inspect Data OUT writes
        val dataWrites = chunkPipe.writes.drop(1)
        assertTrue(dataWrites.all { it.size <= 16 * 1024 })
        val reassembled = ByteArrayOutputStream().apply { dataWrites.forEach { write(it) } }.toByteArray()
        assertArrayEquals(PtpContainerCodec.encodeDataContainer(0x9207, 1, largePayload), reassembled)
    }

    @Test
    fun engine_dataIn_streamsMultiChunkPayloadAndParsesTwoParamResponse() {
        val pipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512, maxChunk = 16 * 1024)
        val engine = PtpBulkTransactionEngine(pipe)
        val payload = ByteArray(64 * 1024 + 123) { ((it * 13) xor 0x5A).toByte() }
        val dataContainer = PtpContainerCodec.encodeDataContainer(0x923D, 1, payload)

        // Enqueue in 512B packets to exercise multi-packet streaming
        var pos = 0
        while (pos < dataContainer.size) {
            val end = min(pos + 512, dataContainer.size)
            pipe.enqueueIn(dataContainer.copyOfRange(pos, end))
            pos = end
        }
        val stampLo = 0x12345678
        val stampHi = 0x00000193
        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 1, intArrayOf(stampLo, stampHi)))

        val collected = ByteArrayOutputStream()
        val resp = engine.executeCommand(
            code = 0x923D,
            params = intArrayOf(10, 0x01000001, 0, 0, payload.size),
            onDataChunk = { buf, off, len -> collected.write(buf, off, len) },
        )
        assertEquals(0x2001, resp.code)
        assertArrayEquals(intArrayOf(stampLo, stampHi), resp.params)
        assertArrayEquals(payload, collected.toByteArray())
        assertArrayEquals(intArrayOf(stampLo, stampHi), engine.lastResponseParams)
    }

    @Test
    fun engine_dataIn_handlesExactMultipleWithZlpAndSpilloverWithoutZlp() {
        // Case A: Exact 512B Data container WITH trailing 0-byte ZLP before Response
        val zlpPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val zlpEngine = PtpBulkTransactionEngine(zlpPipe)
        val payloadA = ByteArray(500) { (it + 1).toByte() }
        zlpPipe.enqueueIn(PtpContainerCodec.encodeDataContainer(0x923E, 1, payloadA))
        zlpPipe.enqueueIn(ByteArray(0)) // ZLP
        zlpPipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 1))

        val outA = ByteArrayOutputStream()
        val respA = zlpEngine.executeCommand(0x923E) { b, o, l -> outA.write(b, o, l) }
        assertEquals(0x2001, respA.code)
        assertArrayEquals(payloadA, outA.toByteArray())

        // Case B: Exact 512B Data container WITHOUT ZLP where Response arrives in same read buffer
        val spillPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val spillEngine = PtpBulkTransactionEngine(spillPipe)
        val payloadB = ByteArray(500) { (0xFF - it).toByte() }
        val combined = PtpContainerCodec.encodeDataContainer(0x923E, 1, payloadB) +
            PtpContainerCodec.encodeResponse(0x2001, 1, intArrayOf(77))
        spillPipe.enqueueIn(combined)

        val outB = ByteArrayOutputStream()
        val respB = spillEngine.executeCommand(0x923E) { b, o, l -> outB.write(b, o, l) }
        assertEquals(0x2001, respB.code)
        assertArrayEquals(intArrayOf(77), respB.params)
        assertArrayEquals(payloadB, outB.toByteArray())
    }

    @Test
    fun engine_dataIn_handlesHeaderOnlyContainer() {
        val pipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val engine = PtpBulkTransactionEngine(pipe)
        pipe.enqueueIn(PtpContainerCodec.encodeDataContainer(0x923E, 1, ByteArray(0)))
        pipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2010, 1))

        val out = ByteArrayOutputStream()
        val resp = engine.executeCommand(0x923E) { b, o, l -> out.write(b, o, l) }
        assertEquals(0x2010, resp.code)
        assertEquals(0, out.size())
    }

    @Test
    fun engine_dataIn_shortTruncatedDataPropagatesErrorOrRejectsOk() {
        // Mid-transfer failure (0x2009) must propagate raw response code
        val errPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val errEngine = PtpBulkTransactionEngine(errPipe)
        val declaredHeader = PtpContainerCodec.encodeDataHeader(0x923D, 1, payloadLength = 1024)
        errPipe.enqueueIn(declaredHeader + ByteArray(100) { 0x11 }) // short packet (112B < 512B)
        errPipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2009, 1))
        val errResp = errEngine.executeCommand(0x923D)
        assertEquals(0x2009, errResp.code)

        // Truncated data claiming 0x2001 OK must throw PROTOCOL_ERROR
        val badOkPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val badOkEngine = PtpBulkTransactionEngine(badOkPipe)
        badOkPipe.enqueueIn(declaredHeader + ByteArray(100) { 0x22 }) // short packet
        badOkPipe.enqueueIn(PtpContainerCodec.encodeResponse(0x2001, 1))
        try {
            badOkEngine.executeCommand(0x923D)
            fail("Expected RemoteException(PROTOCOL_ERROR) for truncated Data IN with OK response")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.PROTOCOL_ERROR, e.kind)
            assertEquals("0x2001", e.codeHex)
        }
    }

    @Test
    fun engine_classifiesIoDisconnectAndProtocolMismatches() {
        // Connected I/O failure -> USB_IO_ERROR
        val ioPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512, connected = true, failNextRead = true)
        val ioEngine = PtpBulkTransactionEngine(ioPipe)
        try {
            ioEngine.executeCommand(0x9209)
            fail("Expected USB_IO_ERROR")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.USB_IO_ERROR, e.kind)
        }

        // Disconnected I/O failure -> DEVICE_DISCONNECTED
        val discPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512, connected = false, failNextRead = true)
        val discEngine = PtpBulkTransactionEngine(discPipe)
        try {
            discEngine.executeCommand(0x9209)
            fail("Expected DEVICE_DISCONNECTED")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.DEVICE_DISCONNECTED, e.kind)
        }

        // Unexpected Data IN after Data OUT -> PROTOCOL_ERROR
        val dupPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val dupEngine = PtpBulkTransactionEngine(dupPipe)
        dupPipe.enqueueIn(PtpContainerCodec.encodeDataContainer(0x9207, 1, byteArrayOf(1, 2)))
        assertThrowsProtocolError {
            dupEngine.executeCommand(0x9207, dataOut = byteArrayOf(0x02, 0x00))
        }

        // Data IN txId mismatch -> PROTOCOL_ERROR
        val txPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val txEngine = PtpBulkTransactionEngine(txPipe)
        txPipe.enqueueIn(PtpContainerCodec.encodeDataContainer(0x923E, 99, ByteArray(4)))
        assertThrowsProtocolError { txEngine.executeCommand(0x923E) }

        // Data IN opcode mismatch -> PROTOCOL_ERROR
        val opPipe = FakeBulkPipe(maxPacketOut = 512, maxPacketIn = 512)
        val opEngine = PtpBulkTransactionEngine(opPipe)
        opPipe.enqueueIn(PtpContainerCodec.encodeDataContainer(0x9999, 1, ByteArray(4)))
        assertThrowsProtocolError { opEngine.executeCommand(0x923E) }
    }

    @Test
    fun detectorHelpers_filterSonyStillImageAndBuildDisplayName() {
        // Accepts Sony VID 0x054C + Still Image class 0x06 + Bulk IN & OUT
        assertTrue(RemoteCameraDetector.isSonyStillImageInterface(0x054C, 0x06, true, true))
        // Rejects Mass Storage class 0x08
        assertFalse(RemoteCameraDetector.isSonyStillImageInterface(0x054C, 0x08, true, true))
        // Rejects non-Sony VID
        assertFalse(RemoteCameraDetector.isSonyStillImageInterface(0x05E3, 0x06, true, true))
        // Rejects missing Bulk endpoint
        assertFalse(RemoteCameraDetector.isSonyStillImageInterface(0x054C, 0x06, true, false))
        assertFalse(RemoteCameraDetector.isSonyStillImageInterface(0x054C, 0x06, false, true))

        assertEquals("ILCE-7C", RemoteCameraDetector.buildDisplayName(" ILCE-7C ", "Sony", 0x0D6F))
        assertEquals("Sony PTP (0x0D6F)", RemoteCameraDetector.buildDisplayName("  ", "Sony", 0x0D6F))
        assertEquals("Sony Camera (0x0D6F)", RemoteCameraDetector.buildDisplayName(null, null, 0x0D6F))
    }

    private fun assertThrowsProtocolError(block: () -> Unit) {
        try {
            block()
            fail("Expected RemoteException(PROTOCOL_ERROR)")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.PROTOCOL_ERROR, e.kind)
        }
    }

    private fun assertThrowsIllegalArgument(block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    private class FakeBulkPipe(
        maxPacketOut: Int,
        maxPacketIn: Int,
        maxChunk: Int = 16 * 1024,
        private val connected: Boolean = true,
        private val failNextRead: Boolean = false,
    ) : PtpBulkPipe {
        override val maxPacketSizeOut: Int = maxPacketOut
        override val maxPacketSizeIn: Int = maxPacketIn
        override val maxChunkBytes: Int = maxChunk

        val writes = mutableListOf<ByteArray>()
        private val inQueue = ArrayDeque<ByteArray>()

        fun enqueueIn(packet: ByteArray) {
            inQueue.addLast(packet)
        }

        override fun writeBulk(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Int): Int {
            if (!connected) return -1
            writes.add(buffer.copyOfRange(offset, offset + length))
            return length
        }

        override fun readBulk(buffer: ByteArray, offset: Int, length: Int, timeoutMs: Int): Int {
            if (failNextRead || !connected) return -1
            val next = inQueue.pollFirst() ?: return -1
            if (next.isEmpty()) return 0
            val copyLen = min(next.size, length)
            next.copyInto(destination = buffer, destinationOffset = offset, startIndex = 0, endIndex = copyLen)
            if (copyLen < next.size) {
                inQueue.addFirst(next.copyOfRange(copyLen, next.size))
            }
            return copyLen
        }

        override fun isDeviceConnected(): Boolean = connected
    }
}
