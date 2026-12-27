package com.cardpick.app.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class SonyRemoteProtocolTest {

    // -------------------------------------------------------------------------
    // 1. Handshake (Mode 2)
    // -------------------------------------------------------------------------

    @Test
    fun `mode2 handshake succeeds in exact sequence before any 0x9201`() {
        val fake = FakePtpTransport { call ->
            when (call.code) {
                SonyPtpCodes.GET_DEVICE_INFO -> FakeResult(SonyPtpCodes.RC_OK, byteArrayOf(1, 2, 3))
                SonyPtpCodes.SONY_OPEN_REMOTE_MODE -> FakeResult(SonyPtpCodes.RC_OK)
                SonyPtpCodes.SONY_SDIO_CONNECT -> FakeResult(SonyPtpCodes.RC_OK)
                SonyPtpCodes.SONY_SDIO_GET_EXT_DEVICE_INFO -> FakeResult(
                    SonyPtpCodes.RC_OK,
                    buildExtDeviceInfo(
                        version = 300,
                        props = intArrayOf(0xD200, 0xD1D4, 0xD1D6, 0xE0D9),
                        controls = intArrayOf(0xD2C1, 0xD2C2),
                    ),
                )
                SonyPtpCodes.SONY_GET_ALL_EXT_DEVICE_PROP -> FakeResult(
                    SonyPtpCodes.RC_OK,
                    buildAllExtProps(slotReady = true, v3 = true),
                )
                SonyPtpCodes.RT_DESC -> FakeResult(
                    SonyPtpCodes.RC_OK,
                    SAMPLE_IMAGING_XML.toByteArray(Charsets.UTF_8),
                )
                else -> error("Unexpected opcode 0x${call.code.toString(16)}")
            }
        }

        val result = SonyRemoteProtocol(fake).openMode2Session(sessionId = 1)
        assertEquals(1, result.sessionId)
        assertEquals(300, result.extVersion)
        assertTrue(result.hasNativeTProperties)
        assertEquals(true, result.slotListAvailable)
        assertEquals("ILCE-7C", result.modelName)
        assertEquals("2.00", result.firmwareVersion)
        assertTrue(result.contentsTransferSupported)

        val opSequence = fake.calls.map { it.code }
        assertEquals(
            listOf(
                SonyPtpCodes.GET_DEVICE_INFO,
                SonyPtpCodes.SONY_OPEN_REMOTE_MODE,
                SonyPtpCodes.SONY_SDIO_CONNECT,
                SonyPtpCodes.SONY_SDIO_CONNECT,
                SonyPtpCodes.SONY_SDIO_GET_EXT_DEVICE_INFO,
                SonyPtpCodes.SONY_SDIO_CONNECT,
                SonyPtpCodes.SONY_GET_ALL_EXT_DEVICE_PROP,
                SonyPtpCodes.RT_DESC,
            ),
            opSequence,
        )
        assertFalse(opSequence.contains(SonyPtpCodes.OPEN_SESSION))
        assertArrayEquals(intArrayOf(1, 2), fake.calls[1].params)
        assertArrayEquals(intArrayOf(1, 0, 0), fake.calls[2].params)
        assertArrayEquals(intArrayOf(2, 0, 0), fake.calls[3].params)
        assertArrayEquals(intArrayOf(300), fake.calls[4].params)
        assertArrayEquals(intArrayOf(3, 0, 0), fake.calls[5].params)
        assertArrayEquals(intArrayOf(2), fake.calls[7].params)
    }

    @Test
    fun `mode2 handshake accepts SessionAlreadyOpen and falls back 9202 from 300 to 200`() {
        var mode2Attempts = 0
        val fake = FakePtpTransport { call ->
            when (call.code) {
                SonyPtpCodes.GET_DEVICE_INFO -> FakeResult(SonyPtpCodes.RC_OPERATION_NOT_SUPPORTED)
                SonyPtpCodes.CLOSE_SESSION -> FakeResult(SonyPtpCodes.RC_OK)
                SonyPtpCodes.SONY_OPEN_REMOTE_MODE -> {
                    mode2Attempts++
                    if (mode2Attempts == 1) {
                        FakeResult(SonyPtpCodes.RC_SESSION_ALREADY_OPEN)
                    } else {
                        FakeResult(SonyPtpCodes.RC_OK)
                    }
                }
                SonyPtpCodes.SONY_SDIO_CONNECT -> FakeResult(SonyPtpCodes.RC_OK)
                SonyPtpCodes.SONY_SDIO_GET_EXT_DEVICE_INFO -> {
                    if (call.params.firstOrNull() == 300) {
                        FakeResult(SonyPtpCodes.RC_INVALID_PARAMETER)
                    } else {
                        FakeResult(
                            SonyPtpCodes.RC_OK,
                            buildExtDeviceInfo(
                                version = 200,
                                props = intArrayOf(0xD1D4, 0xD1D6, 0xE0D9),
                                controls = intArrayOf(0xD2C1),
                            ),
                        )
                    }
                }
                SonyPtpCodes.SONY_GET_ALL_EXT_DEVICE_PROP -> FakeResult(
                    SonyPtpCodes.RC_OK,
                    buildAllExtProps(slotReady = false, v3 = false),
                )
                SonyPtpCodes.RT_DESC -> FakeResult(SonyPtpCodes.RC_OPERATION_NOT_SUPPORTED)
                else -> error("Unexpected opcode 0x${call.code.toString(16)}")
            }
        }

        val result = SonyRemoteProtocol(fake).openMode2Session(sessionId = 7, sleepMs = {})
        assertEquals(2, mode2Attempts)
        assertEquals(1, fake.calls.count { it.code == SonyPtpCodes.CLOSE_SESSION })
        assertEquals(7, result.sessionId)
        assertEquals(200, result.extVersion)
        assertTrue(result.hasNativeTProperties)
        assertEquals(false, result.slotListAvailable)
        assertTrue(result.contentsTransferSupported)
    }

    @Test
    fun `mode2 handshake rejects 0x8219 0x2005 0x201D with MODE2_NOT_ENABLED and never sends 0x9201`() {
        for (rejectCode in listOf(0x8219, 0x2005, 0x201D)) {
            val fake = FakePtpTransport { call ->
                when (call.code) {
                    SonyPtpCodes.GET_DEVICE_INFO -> FakeResult(SonyPtpCodes.RC_OK)
                    SonyPtpCodes.SONY_OPEN_REMOTE_MODE -> FakeResult(rejectCode)
                    SonyPtpCodes.CLOSE_SESSION -> {
                        assertEquals(SonyPtpCodes.RC_INVALID_PARAMETER, rejectCode)
                        FakeResult(SonyPtpCodes.RC_SESSION_NOT_OPEN)
                    }
                    else -> throw AssertionError("Should not send 0x${call.code.toString(16)} after Mode 2 rejection")
                }
            }
            try {
                SonyRemoteProtocol(fake).openMode2Session()
                fail("Expected RemoteException for 0x${rejectCode.toString(16)}")
            } catch (e: RemoteException) {
                assertEquals(RemoteErrorKind.MODE2_NOT_ENABLED, e.kind)
                assertEquals(RemoteException.formatCodeHex(rejectCode), e.codeHex)
                assertTrue(e.message.contains("MENU"))
                assertTrue(e.message.contains("Remote T (USB)"))
            }
            assertFalse(fake.calls.any { it.code == SonyPtpCodes.SONY_SDIO_CONNECT })
            assertEquals(1, fake.calls.count { it.code == SonyPtpCodes.SONY_OPEN_REMOTE_MODE })
        }
    }

    @Test
    fun `mode2 handshake recovers from 0x201D when stale system MTP session closes via 0x1003`() {
        var mode2Attempts = 0
        val fake = FakePtpTransport { call ->
            when (call.code) {
                SonyPtpCodes.GET_DEVICE_INFO -> FakeResult(SonyPtpCodes.RC_OK, byteArrayOf(1, 2, 3))
                SonyPtpCodes.SONY_OPEN_REMOTE_MODE -> {
                    mode2Attempts++
                    if (mode2Attempts == 1) FakeResult(SonyPtpCodes.RC_INVALID_PARAMETER)
                    else FakeResult(SonyPtpCodes.RC_OK)
                }
                SonyPtpCodes.CLOSE_SESSION -> FakeResult(SonyPtpCodes.RC_OK)
                SonyPtpCodes.SONY_SDIO_CONNECT -> FakeResult(SonyPtpCodes.RC_OK)
                SonyPtpCodes.SONY_SDIO_GET_EXT_DEVICE_INFO -> FakeResult(
                    SonyPtpCodes.RC_OK,
                    buildExtDeviceInfo(300, intArrayOf(0xD1D4, 0xD1D6, 0xE0D9), intArrayOf()),
                )
                SonyPtpCodes.SONY_GET_ALL_EXT_DEVICE_PROP -> FakeResult(
                    SonyPtpCodes.RC_OK,
                    buildAllExtProps(slotReady = true, v3 = true),
                )
                SonyPtpCodes.RT_DESC -> FakeResult(
                    SonyPtpCodes.RC_OK,
                    SAMPLE_IMAGING_XML.toByteArray(Charsets.UTF_8),
                )
                else -> error("Unexpected opcode 0x${call.code.toString(16)}")
            }
        }

        val sleeps = mutableListOf<Long>()
        val result = SonyRemoteProtocol(fake).openMode2Session(
            sessionId = 1,
            sleepMs = { sleeps.add(it) },
        )
        assertEquals(2, mode2Attempts)
        assertEquals(1, fake.calls.count { it.code == SonyPtpCodes.CLOSE_SESSION })
        assertEquals(listOf(SonyRemoteProtocol.DEFAULT_CLOSE_SESSION_SETTLE_MS), sleeps)
        assertEquals("ILCE-7C", result.modelName)
        assertTrue(result.contentsTransferSupported)
    }

    @Test
    fun `mode2 handshake maps 0x2019 to DEVICE_BUSY and 0x2013 to NO_STORAGE_CARD`() {
        val busyFake = FakePtpTransport { call ->
            if (call.code == SonyPtpCodes.SONY_OPEN_REMOTE_MODE) FakeResult(0x2019)
            else FakeResult(SonyPtpCodes.RC_OK)
        }
        try {
            SonyRemoteProtocol(busyFake).openMode2Session(probeDeviceInfo = false)
            fail("Expected DEVICE_BUSY")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.DEVICE_BUSY, e.kind)
            assertEquals("0x2019", e.codeHex)
        }

        val noCardFake = FakePtpTransport { call ->
            if (call.code == SonyPtpCodes.SONY_OPEN_REMOTE_MODE) FakeResult(0x2013)
            else FakeResult(SonyPtpCodes.RC_OK)
        }
        try {
            SonyRemoteProtocol(noCardFake).openMode2Session(probeDeviceInfo = false)
            fail("Expected NO_STORAGE_CARD")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.NO_STORAGE_CARD, e.kind)
            assertEquals("0x2013", e.codeHex)
        }
    }

    // -------------------------------------------------------------------------
    // 2. Live View JPEG extraction, SOF parsing, and busy retry
    // -------------------------------------------------------------------------

    @Test
    fun `extractJpeg skips Sony header and preserves full JPEG past embedded EXIF thumbnail`() {
        val outerJpeg = buildSyntheticJpeg(
            width = 1024,
            height = 680,
            sofMarker = 0xC0,
            embeddedThumb = byteArrayOf(
                0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xDB.toByte(),
                0x00, 0x02, 0xFF.toByte(), 0xD9.toByte(),
            ),
        )
        // Prepend a Sony binary header containing a misleading 0xFF 0xD8 0x01 sequence
        val raw = byteArrayOf(0x00, 0x08, 0xFF.toByte(), 0xD8.toByte(), 0x01, 0x22) +
            outerJpeg +
            byteArrayOf(0x00, 0x00, 0x00)

        val extracted = SonyRemoteProtocol.extractJpeg(raw)
        assertNotNull(extracted)
        assertArrayEquals(outerJpeg, extracted)

        val dims = SonyRemoteProtocol.parseJpegDimensions(extracted!!)
        assertEquals(1024, dims.width)
        assertEquals(680, dims.height)
    }

    @Test
    fun `parseJpegDimensions supports SOF2 progressive JPEG and handles malformed inputs`() {
        val progressive = buildSyntheticJpeg(width = 640, height = 424, sofMarker = 0xC2)
        assertEquals(JpegDimensions(640, 424), SonyRemoteProtocol.parseJpegDimensions(progressive))
        assertEquals(JpegDimensions(0, 0), SonyRemoteProtocol.parseJpegDimensions(byteArrayOf(1, 2, 3)))
        assertNull(SonyRemoteProtocol.extractJpeg(byteArrayOf(0x00, 0x01, 0x02, 0x03)))
    }

    @Test
    fun `controller retries Live View on 0x2019 and empty frames without failing session`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val validJpeg = buildSyntheticJpeg(width = 800, height = 533, sofMarker = 0xC0)
        var liveViewCalls = 0
        val delays = mutableListOf<Long>()
        val fake = FakePtpTransport { call ->
            when (call.code) {
                SonyPtpCodes.OPEN_SESSION,
                SonyPtpCodes.SONY_OPEN_REMOTE_MODE,
                SonyPtpCodes.SONY_SDIO_CONNECT,
                -> FakeResult(SonyPtpCodes.RC_OK)
                SonyPtpCodes.GET_DEVICE_INFO -> FakeResult(SonyPtpCodes.RC_OK)
                SonyPtpCodes.SONY_SDIO_GET_EXT_DEVICE_INFO -> FakeResult(
                    SonyPtpCodes.RC_OK,
                    buildExtDeviceInfo(300, intArrayOf(0xD1D4, 0xD1D6, 0xE0D9), intArrayOf()),
                )
                SonyPtpCodes.SONY_GET_ALL_EXT_DEVICE_PROP -> FakeResult(
                    SonyPtpCodes.RC_OK,
                    buildAllExtProps(slotReady = true, v3 = true),
                )
                SonyPtpCodes.RT_DESC -> FakeResult(SonyPtpCodes.RC_OK, SAMPLE_IMAGING_XML.toByteArray())
                SonyPtpCodes.GET_OBJECT -> {
                    assertArrayEquals(intArrayOf(SonyPtpCodes.LIVE_VIEW_OBJECT_HANDLE), call.params)
                    liveViewCalls++
                    when (liveViewCalls) {
                        1 -> FakeResult(SonyPtpCodes.RC_DEVICE_BUSY)
                        2 -> FakeResult(SonyPtpCodes.RC_OK, ByteArray(0))
                        else -> FakeResult(SonyPtpCodes.RC_OK, validJpeg)
                    }
                }
                else -> FakeResult(SonyPtpCodes.RC_OK)
            }
        }
        val controller = RemoteSessionController(
            transport = fake,
            ioDispatcher = dispatcher,
            liveViewMaxBusyRetries = 3,
            liveViewBusyBackoffMs = 40L,
            clockMs = { 12345L },
            delayFn = { delays.add(it) },
        )
        controller.connect()
        val frame = controller.fetchLiveViewFrame()
        assertNotNull(frame)
        assertEquals(800, frame!!.width)
        assertEquals(533, frame.height)
        assertEquals(12345L, frame.timestampMs)
        assertEquals(listOf(40L, 40L), delays)
        assertTrue(controller.sessionState.value is RemoteSessionState.Ready)
    }

    @Test
    fun `controller returns null when Live View stays busy past retry limit`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fake = FakePtpTransport { call ->
            if (call.code == SonyPtpCodes.GET_OBJECT) FakeResult(SonyPtpCodes.RC_DEVICE_BUSY)
            else FakeResult(SonyPtpCodes.RC_OK)
        }
        val controller = RemoteSessionController(
            transport = fake,
            ioDispatcher = dispatcher,
            liveViewMaxBusyRetries = 2,
            liveViewBusyBackoffMs = 10L,
            delayFn = {},
        )
        assertNull(controller.fetchLiveViewFrame())
        assertEquals(3, fake.calls.count { it.code == SonyPtpCodes.GET_OBJECT })
    }

    @Test
    fun `live view maps 0x200F to transient DEVICE_BUSY retry while other contexts stay ACCESS_DENIED`() = runTest {
        val otherError = SonyRemoteProtocol.mapResponseCode(
            code = SonyPtpCodes.RC_ACCESS_DENIED,
            context = PtpErrorContext.CATALOG,
            operationCode = SonyPtpCodes.RT_INFO,
        )
        assertEquals(RemoteErrorKind.ACCESS_DENIED, otherError.kind)
        assertEquals("0x200F", otherError.codeHex)

        val dispatcher = StandardTestDispatcher(testScheduler)
        val validJpeg = buildSyntheticJpeg(width = 1024, height = 680, sofMarker = 0xC0)
        var liveViewCalls = 0
        val delays = mutableListOf<Long>()
        val fake = FakePtpTransport { call ->
            if (call.code == SonyPtpCodes.GET_OBJECT) {
                liveViewCalls++
                if (liveViewCalls == 1) FakeResult(SonyPtpCodes.RC_ACCESS_DENIED)
                else FakeResult(SonyPtpCodes.RC_OK, validJpeg)
            } else {
                FakeResult(SonyPtpCodes.RC_OK)
            }
        }
        val controller = RemoteSessionController(
            transport = fake,
            ioDispatcher = dispatcher,
            liveViewMaxBusyRetries = 2,
            liveViewBusyBackoffMs = 30L,
            delayFn = { delays.add(it) },
        )
        val frame = controller.fetchLiveViewFrame()
        assertNotNull(frame)
        assertEquals(1024, frame!!.width)
        assertEquals(680, frame.height)
        assertEquals(2, liveViewCalls)
        assertEquals(listOf(30L), delays)
    }

    // -------------------------------------------------------------------------
    // 3. Shutter (S1/S2 press & guaranteed release)
    // -------------------------------------------------------------------------

    @Test
    fun `triggerShutter sends S1 S2 down holds 120ms then releases S2 S1`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val delays = mutableListOf<Long>()
        val fake = FakePtpTransport { FakeResult(SonyPtpCodes.RC_OK) }
        val controller = RemoteSessionController(
            transport = fake,
            ioDispatcher = dispatcher,
            shutterHoldDurationMs = 120L,
            delayFn = { delays.add(it) },
        )

        controller.triggerShutter()
        assertEquals(listOf(250L, 120L), delays)
        val shutterCalls = fake.calls.map { it.params[0] to SonyRemoteProtocol.readU16Le(it.dataOut!!, 0) }
        assertEquals(
            listOf(
                SonyPtpCodes.PROP_SHUTTER_S1 to SonyPtpCodes.SHUTTER_DOWN,
                SonyPtpCodes.PROP_SHUTTER_S2 to SonyPtpCodes.SHUTTER_DOWN,
                SonyPtpCodes.PROP_SHUTTER_S2 to SonyPtpCodes.SHUTTER_UP,
                SonyPtpCodes.PROP_SHUTTER_S1 to SonyPtpCodes.SHUTTER_UP,
            ),
            shutterCalls,
        )
    }

    @Test
    fun `triggerShutter always releases S2 and S1 on S2 down failure and S2 up failure`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeDownFail = FakePtpTransport { call ->
            if (call.params[0] == SonyPtpCodes.PROP_SHUTTER_S2 &&
                SonyRemoteProtocol.readU16Le(call.dataOut!!, 0) == SonyPtpCodes.SHUTTER_DOWN
            ) {
                FakeResult(SonyPtpCodes.RC_DEVICE_BUSY)
            } else {
                FakeResult(SonyPtpCodes.RC_OK)
            }
        }
        val ctrl1 = RemoteSessionController(fakeDownFail, ioDispatcher = dispatcher, delayFn = {})
        try {
            ctrl1.triggerShutter()
            fail("Expected DEVICE_BUSY")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.DEVICE_BUSY, e.kind)
        }
        val seq1 = fakeDownFail.calls.map { it.params[0] to SonyRemoteProtocol.readU16Le(it.dataOut!!, 0) }
        assertEquals(
            listOf(
                SonyPtpCodes.PROP_SHUTTER_S1 to SonyPtpCodes.SHUTTER_DOWN,
                SonyPtpCodes.PROP_SHUTTER_S2 to SonyPtpCodes.SHUTTER_DOWN,
                SonyPtpCodes.PROP_SHUTTER_S2 to SonyPtpCodes.SHUTTER_UP,
                SonyPtpCodes.PROP_SHUTTER_S1 to SonyPtpCodes.SHUTTER_UP,
            ),
            seq1,
        )

        val fakeUpFail = FakePtpTransport { call ->
            if (call.params[0] == SonyPtpCodes.PROP_SHUTTER_S2 &&
                SonyRemoteProtocol.readU16Le(call.dataOut!!, 0) == SonyPtpCodes.SHUTTER_UP
            ) {
                FakeResult(SonyPtpCodes.RC_GENERAL_ERROR)
            } else {
                FakeResult(SonyPtpCodes.RC_OK)
            }
        }
        val ctrl2 = RemoteSessionController(fakeUpFail, ioDispatcher = dispatcher, delayFn = {})
        try {
            ctrl2.triggerShutter()
            fail("Expected release error from S2 UP")
        } catch (e: RemoteException) {
            assertEquals("0x2002", e.codeHex)
        }
        val lastCall = fakeUpFail.calls.last()
        assertEquals(SonyPtpCodes.PROP_SHUTTER_S1, lastCall.params[0])
        assertEquals(SonyPtpCodes.SHUTTER_UP, SonyRemoteProtocol.readU16Le(lastCall.dataOut!!, 0))
    }

    @Test
    fun `triggerShutter releases S2 and S1 even when cancelled during hold`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fake = FakePtpTransport { FakeResult(SonyPtpCodes.RC_OK) }
        val ctrl = RemoteSessionController(
            transport = fake,
            ioDispatcher = dispatcher,
            shutterFocusDelayMs = 0L,
            delayFn = { throw CancellationException("User cancelled") },
        )
        try {
            ctrl.triggerShutter()
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            // expected
        }
        val seq = fake.calls.map { it.params[0] to SonyRemoteProtocol.readU16Le(it.dataOut!!, 0) }
        assertEquals(
            listOf(
                SonyPtpCodes.PROP_SHUTTER_S1 to SonyPtpCodes.SHUTTER_DOWN,
                SonyPtpCodes.PROP_SHUTTER_S2 to SonyPtpCodes.SHUTTER_DOWN,
                SonyPtpCodes.PROP_SHUTTER_S2 to SonyPtpCodes.SHUTTER_UP,
                SonyPtpCodes.PROP_SHUTTER_S1 to SonyPtpCodes.SHUTTER_UP,
            ),
            seq,
        )
    }

    // -------------------------------------------------------------------------
    // 4. ContentInfoList (0x923B / 0x923C) & error mapping
    // -------------------------------------------------------------------------

    @Test
    fun `listContents parses paired RAW+JPG with bit-31 id, single JPG, and large MP4 across 37B chunks`() {
        val bit31Id = 0x9E37_79B1L
        val bigMp4Size = (1L shl 32) + 123_456L // > 4 GiB
        val infoPayload = buildContentInfoList(
            records = listOf(
                FakeRecord(
                    type = SonyPtpCodes.CONTENT_TYPE_PHOTO,
                    contentId = bit31Id,
                    folderNum = 100,
                    fileNum = 1,
                    createdUtcMs = 1_700_000_000_000L,
                    modifiedUtcMs = 1_700_000_002_000L,
                    createdLocalMs = 1_700_028_800_000L,
                    modifiedLocalMs = 1_700_028_802_000L,
                    isProtected = true,
                    files = listOf(
                        FakeFile(1, "B:/DCIM/100MSDCF/DSC00001.JPG", SonyPtpCodes.FORMAT_JPEG, 5_123_456L),
                        FakeFile(2, "B:/DCIM/100MSDCF/DSC00001.ARW", SonyPtpCodes.FORMAT_RAW, 28_654_321L),
                    ),
                ),
                FakeRecord(
                    type = SonyPtpCodes.CONTENT_TYPE_PHOTO,
                    contentId = 0x0012_3457L,
                    folderNum = 100,
                    fileNum = 2,
                    createdUtcMs = 1_700_000_010_000L,
                    modifiedUtcMs = 1_700_000_010_000L,
                    createdLocalMs = 1_700_028_810_000L,
                    modifiedLocalMs = 1_700_028_810_000L,
                    isProtected = false,
                    files = listOf(
                        FakeFile(1, "B:/DCIM/100MSDCF/DSC00002.JPG", SonyPtpCodes.FORMAT_JPEG, 4_000_000L),
                    ),
                ),
                FakeRecord(
                    type = SonyPtpCodes.CONTENT_TYPE_VIDEO,
                    contentId = 0x1234_5679L,
                    folderNum = 0,
                    fileNum = 0,
                    createdUtcMs = 1_700_000_020_000L,
                    modifiedUtcMs = 1_700_000_025_000L,
                    createdLocalMs = 1_700_028_820_000L,
                    modifiedLocalMs = 1_700_028_825_000L,
                    isProtected = false,
                    files = listOf(
                        FakeFile(1, "B:/PRIVATE/M4ROOT/CLIP/C0001.MP4", SonyPtpCodes.FORMAT_MP4, bigMp4Size),
                    ),
                ),
            ),
        )
        val datesPayload = buildDatesPayload(
            longArrayOf(1_700_028_800_000L, 1_700_028_810_000L, 1_700_028_820_000L),
        )
        val fake = FakePtpTransport(streamChunkSize = 37) { call ->
            when (call.code) {
                SonyPtpCodes.RT_DATES -> FakeResult(SonyPtpCodes.RC_OK, datesPayload)
                SonyPtpCodes.RT_INFO -> {
                    assertArrayEquals(intArrayOf(0, 0, 0, 1, 1), call.params)
                    FakeResult(SonyPtpCodes.RC_OK, infoPayload)
                }
                else -> error("Unexpected opcode 0x${call.code.toString(16)}")
            }
        }

        val items = SonyRemoteProtocol(fake).listContents()
        assertEquals(3, items.size)

        val pair = items[0]
        assertEquals(bit31Id, pair.contentId)
        assertTrue(pair.isProtected)
        assertEquals(100, pair.folderNum)
        assertEquals(1, pair.fileNum)
        assertEquals(2, pair.files.size)
        assertEquals("DSC00001.JPG", pair.primaryJpeg?.fileName)
        assertEquals(RemoteFileKind.JPEG, pair.primaryJpeg?.kind)
        assertEquals("DSC00001.ARW", pair.primaryRaw?.fileName)
        assertEquals(RemoteFileKind.RAW, pair.primaryRaw?.kind)

        val single = items[1]
        assertFalse(single.isProtected)
        assertEquals(1, single.files.size)
        assertEquals("DSC00002.JPG", single.displayFile?.fileName)

        val video = items[2]
        assertEquals(0, video.folderNum)
        assertEquals(0, video.fileNum)
        assertEquals(RemoteFileKind.MP4, video.primaryVideo?.kind)
        assertEquals("C0001.MP4", video.primaryVideo?.fileName)
        assertEquals(bigMp4Size, video.primaryVideo?.sizeBytes)
    }

    @Test
    fun `catalog error codes map to expected kinds`() {
        for ((code, expectedKind) in listOf(
            0x2019 to RemoteErrorKind.CATALOG_LIMIT_OR_BUSY,
            0x2013 to RemoteErrorKind.NO_STORAGE_CARD,
            0x2009 to RemoteErrorKind.ITEM_INVALIDATED,
        )) {
            val fake = FakePtpTransport { FakeResult(code) }
            try {
                SonyRemoteProtocol(fake).listContents()
                fail("Expected $expectedKind for 0x${code.toString(16)}")
            } catch (e: RemoteException) {
                assertEquals(expectedKind, e.kind)
                assertEquals(RemoteException.formatCodeHex(code), e.codeHex)
            }
        }
    }

    @Test
    fun `malformed RT_DATES and ContentInfoList payloads throw PROTOCOL_ERROR`() {
        // Truncated RT_DATES
        assertThrowsProtocolError { SonyRemoteProtocol.parseDates(byteArrayOf(1, 0)) }
        // RT_DATES length mismatch
        assertThrowsProtocolError { SonyRemoteProtocol.parseDates(byteArrayOf(2, 0, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8)) }
        // ContentInfoList < 148 bytes
        assertThrowsProtocolError { SonyRemoteProtocol.parseContentInfoList(ByteArray(100)) }
        // Huge contentCount
        val hugeCount = ByteArray(148)
        putU32Le(hugeCount, 144, 0x7FFF_FFFF)
        assertThrowsProtocolError { SonyRemoteProtocol.parseContentInfoList(hugeCount) }
        // Truncated record header
        val truncatedRecord = ByteArray(148 + 40)
        putU32Le(truncatedRecord, 144, 1)
        assertThrowsProtocolError { SonyRemoteProtocol.parseContentInfoList(truncatedRecord) }
        // fileCount == 0
        val zeroFiles = ByteArray(148 + 80)
        putU32Le(zeroFiles, 144, 1)
        putU32Le(zeroFiles, 148 + 76, 0)
        assertThrowsProtocolError { SonyRemoteProtocol.parseContentInfoList(zeroFiles) }
        // Huge pathLen
        val hugePath = ByteArray(148 + 80 + 64)
        putU32Le(hugePath, 144, 1)
        putU32Le(hugePath, 148 + 76, 1)
        putU32Le(hugePath, 148 + 80, 1)
        putU32Le(hugePath, 148 + 80 + 4, 10_000)
        assertThrowsProtocolError { SonyRemoteProtocol.parseContentInfoList(hugePath) }
    }

    // -------------------------------------------------------------------------
    // 5. Preview / Thumbnail (0x923E)
    // -------------------------------------------------------------------------

    @Test
    fun `getPreview handles which=1, which=2, 0x2010 null, and 0x2009 invalidated`() {
        val jpeg = buildSyntheticJpeg(160, 120, 0xC0)
        val contentId = 0x8000_1234L
        val fake = FakePtpTransport { call ->
            assertEquals(SonyPtpCodes.RT_PREVIEW, call.code)
            assertEquals(contentId.toInt(), call.params[0])
            assertEquals(0x0100_0002, call.params[1])
            when (call.params[2]) {
                1 -> FakeResult(SonyPtpCodes.RC_OK, jpeg)
                2 -> FakeResult(SonyPtpCodes.RC_NO_THUMBNAIL_PRESENT)
                else -> FakeResult(SonyPtpCodes.RC_INVALID_OBJECT_HANDLE)
            }
        }
        val proto = SonyRemoteProtocol(fake)
        assertArrayEquals(jpeg, proto.getPreview(contentId, fileId = 2, which = 1))
        assertNull(proto.getPreview(contentId, fileId = 2, which = 2))
        try {
            proto.getPreview(contentId, fileId = 2, which = 3)
            fail("Expected ITEM_INVALIDATED")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.ITEM_INVALIDATED, e.kind)
        }
    }

    // -------------------------------------------------------------------------
    // 6. Chunked Download (0x923D)
    // -------------------------------------------------------------------------

    @Test
    fun `downloadFile streams multiple chunks with monotonic progress and 64-bit offsets`() {
        val payload = ByteArray(1000) { (it * 7 + 3).toByte() }
        val item = RemoteContentItem(0x9000_0001L, 100, 1, 0L, 0L, 0L, 0L, false, emptyList())
        val file = RemoteFileEntry(2, "B:/DCIM/100MSDCF/DSC00001.ARW", "DSC00001.ARW", 0xB101, payload.size.toLong(), RemoteFileKind.RAW)
        val fake = FakePtpTransport(streamChunkSize = 97) { call ->
            assertEquals(SonyPtpCodes.RT_DATA, call.code)
            assertEquals(item.contentId.toInt(), call.params[0])
            assertEquals(0x0100_0002, call.params[1])
            val off = SonyRemoteProtocol.combineU64Le(call.params[2], call.params[3]).toInt()
            val len = call.params[4]
            val slice = payload.copyOfRange(off, (off + len).coerceAtMost(payload.size))
            FakeResult(SonyPtpCodes.RC_OK, slice, intArrayOf(0x11223344, 0x0000018B))
        }

        val collected = ByteArrayOutputStream()
        val progressSteps = mutableListOf<Long>()
        SonyRemoteProtocol(fake).downloadFile(
            item = item,
            file = file,
            chunkSizeBytes = 256,
            onProgress = { done, total ->
                assertEquals(payload.size.toLong(), total)
                progressSteps.add(done)
            },
            onChunk = { buf, off, len -> collected.write(buf, off, len) },
        )
        assertArrayEquals(payload, collected.toByteArray())
        assertEquals(listOf(256L, 512L, 768L, 1000L), progressSteps)

        // Verify >4 GiB offset encoding in readFileChunk
        val largeOffset = (1L shl 32) + 512L
        var capturedParams = IntArray(0)
        val offsetFake = FakePtpTransport { call ->
            capturedParams = call.params
            FakeResult(SonyPtpCodes.RC_OK, byteArrayOf(1, 2, 3, 4))
        }
        SonyRemoteProtocol(offsetFake).readFileChunk(item.contentId, 1, largeOffset, 4) { _, _, _ -> }
        assertEquals(512, capturedParams[2])
        assertEquals(1, capturedParams[3])
    }

    @Test
    fun `downloadFile detects mid-transfer stamp change, 0x2009, and zero-byte short read`() {
        val item = RemoteContentItem(1L, 100, 1, 0L, 0L, 0L, 0L, false, emptyList())
        val file = RemoteFileEntry(1, "B:/DCIM/100MSDCF/DSC00001.JPG", "DSC00001.JPG", 0x3801, 200L, RemoteFileKind.JPEG)

        // Stamp changes between chunk 1 and chunk 2
        var chunkIdx = 0
        val stampFake = FakePtpTransport {
            chunkIdx++
            val stampLo = if (chunkIdx == 1) 1000 else 2000
            FakeResult(SonyPtpCodes.RC_OK, ByteArray(100), intArrayOf(stampLo, 0))
        }
        try {
            SonyRemoteProtocol(stampFake).downloadFile(item, file, chunkSizeBytes = 100) { _, _, _ -> }
            fail("Expected ITEM_INVALIDATED on stamp change")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.ITEM_INVALIDATED, e.kind)
        }

        // 0x2009 mid-download
        var count2 = 0
        val goneFake = FakePtpTransport {
            count2++
            if (count2 == 1) FakeResult(SonyPtpCodes.RC_OK, ByteArray(100))
            else FakeResult(SonyPtpCodes.RC_INVALID_OBJECT_HANDLE)
        }
        try {
            SonyRemoteProtocol(goneFake).downloadFile(item, file, chunkSizeBytes = 100) { _, _, _ -> }
            fail("Expected ITEM_INVALIDATED on 0x2009")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.ITEM_INVALIDATED, e.kind)
        }

        // Zero-byte short read
        val zeroFake = FakePtpTransport { FakeResult(SonyPtpCodes.RC_OK, ByteArray(0)) }
        try {
            SonyRemoteProtocol(zeroFake).downloadFile(item, file, chunkSizeBytes = 100) { _, _, _ -> }
            fail("Expected PROTOCOL_ERROR on zero-byte chunk")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.PROTOCOL_ERROR, e.kind)
        }
    }

    // -------------------------------------------------------------------------
    // 7. RemoteSessionController serialization, pause/resume & teardown
    // -------------------------------------------------------------------------

    @Test
    fun `controller serializes concurrent calls, auto-pauses Live View, and preserves explicit pause`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val jpeg = buildSyntheticJpeg(320, 240, 0xC0)
        val datesPayload = buildDatesPayload(longArrayOf(100L))
        val infoPayload = buildContentInfoList(
            listOf(
                FakeRecord(
                    SonyPtpCodes.CONTENT_TYPE_PHOTO, 1L, 100, 1, 100L, 100L, 100L, 100L, false,
                    listOf(FakeFile(1, "B:/DCIM/100MSDCF/DSC00001.JPG", SonyPtpCodes.FORMAT_JPEG, 128L)),
                ),
            ),
        )
        val fake = FakePtpTransport { call ->
            when (call.code) {
                SonyPtpCodes.GET_OBJECT -> FakeResult(SonyPtpCodes.RC_OK, jpeg)
                SonyPtpCodes.RT_DATES -> FakeResult(SonyPtpCodes.RC_OK, datesPayload)
                SonyPtpCodes.RT_INFO -> FakeResult(SonyPtpCodes.RC_OK, infoPayload)
                SonyPtpCodes.RT_DATA -> FakeResult(SonyPtpCodes.RC_OK, ByteArray(128))
                else -> FakeResult(SonyPtpCodes.RC_OK)
            }
        }
        val controller = RemoteSessionController(fake, ioDispatcher = dispatcher, delayFn = {})

        val item = RemoteContentItem(1L, 100, 1, 100L, 100L, 100L, 100L, false, emptyList())
        val file = RemoteFileEntry(1, "B:/DCIM/100MSDCF/DSC00001.JPG", "DSC00001.JPG", 0x3801, 128L, RemoteFileKind.JPEG)

        val jobs = listOf(
            async { controller.fetchLiveViewFrame() },
            async { controller.listContents() },
            async { controller.downloadFile(item, file, onChunk = { _, _, _ -> }) },
            async { controller.triggerShutter() },
        )
        advanceUntilIdle()
        jobs.forEach { it.await() }
        assertEquals(1, fake.maxConcurrent)
        assertFalse(controller.isLiveViewPaused)

        // Explicit pause must survive a priority operation
        controller.setLiveViewPaused(true)
        assertTrue(controller.isLiveViewPaused)
        assertNull(controller.fetchLiveViewFrame())
        controller.listContents()
        assertTrue(controller.isLiveViewPaused)
        assertNull(controller.fetchLiveViewFrame())

        // Explicit resume re-enables Live View
        controller.setLiveViewPaused(false)
        assertFalse(controller.isLiveViewPaused)
        assertNotNull(controller.fetchLiveViewFrame())
    }

    @Test
    fun `controller close is idempotent, sends CloseSession before transport close even if CloseSession throws`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val order = mutableListOf<String>()
        val fake = FakePtpTransport(
            onClose = { order.add("transport.close") },
            handler = { call ->
                if (call.code == SonyPtpCodes.CLOSE_SESSION) {
                    order.add("CloseSession")
                    throw IOException("Cable unplugged")
                }
                FakeResult(SonyPtpCodes.RC_OK)
            },
        )
        val controller = RemoteSessionController(fake, ioDispatcher = dispatcher)
        controller.connect()
        controller.close()
        controller.close()

        assertEquals(listOf("CloseSession", "transport.close"), order)
        assertEquals(1, fake.closeCount.get())
        assertEquals(RemoteSessionState.Idle, controller.sessionState.value)
    }

    // -------------------------------------------------------------------------
    // Helpers & fakes
    // -------------------------------------------------------------------------

    private data class RecordedCall(
        val code: Int,
        val params: IntArray,
        val dataOut: ByteArray?,
    )

    private data class FakeResult(
        val responseCode: Int,
        val dataIn: ByteArray = ByteArray(0),
        val responseParams: IntArray = IntArray(0),
    )

    private class FakePtpTransport(
        private val streamChunkSize: Int = 64,
        private val onClose: () -> Unit = {},
        private val handler: (RecordedCall) -> FakeResult,
    ) : PtpTransport {
        val calls = mutableListOf<RecordedCall>()
        val closeCount = AtomicInteger(0)
        private val concurrent = AtomicInteger(0)
        @Volatile
        var maxConcurrent: Int = 0
            private set

        override var lastResponseCode: Int = 0
            private set
        override var lastResponseParams: IntArray = IntArray(0)
            private set

        override fun executeCommand(
            code: Int,
            params: IntArray,
            dataOut: ByteArray?,
            onDataChunk: ((buffer: ByteArray, offset: Int, length: Int) -> Unit)?,
        ): PtpResponse {
            val active = concurrent.incrementAndGet()
            if (active > maxConcurrent) maxConcurrent = active
            try {
                val call = RecordedCall(code, params.copyOf(), dataOut?.copyOf())
                calls.add(call)
                val result = handler(call)
                if (onDataChunk != null && result.dataIn.isNotEmpty()) {
                    var offset = 0
                    while (offset < result.dataIn.size) {
                        val take = minOf(streamChunkSize, result.dataIn.size - offset)
                        onDataChunk(result.dataIn, offset, take)
                        offset += take
                    }
                }
                lastResponseCode = result.responseCode and 0xFFFF
                lastResponseParams = result.responseParams.copyOf()
                return PtpResponse(
                    code = lastResponseCode,
                    transactionId = calls.size,
                    params = lastResponseParams.copyOf(),
                )
            } finally {
                concurrent.decrementAndGet()
            }
        }

        override fun close() {
            closeCount.incrementAndGet()
            onClose()
        }
    }

    private data class FakeFile(
        val fileId: Int,
        val path: String,
        val formatCode: Int,
        val sizeBytes: Long,
    )

    private data class FakeRecord(
        val type: Int,
        val contentId: Long,
        val folderNum: Int,
        val fileNum: Int,
        val createdUtcMs: Long,
        val modifiedUtcMs: Long,
        val createdLocalMs: Long,
        val modifiedLocalMs: Long,
        val isProtected: Boolean,
        val files: List<FakeFile>,
    )

    private fun buildExtDeviceInfo(version: Int, props: IntArray, controls: IntArray): ByteArray {
        val size = 2 + 4 + props.size * 2 + 4 + controls.size * 2
        val buf = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        buf.putShort(version.toShort())
        buf.putInt(props.size)
        props.forEach { buf.putShort(it.toShort()) }
        buf.putInt(controls.size)
        controls.forEach { buf.putShort(it.toShort()) }
        return buf.array()
    }

    private fun buildAllExtProps(slotReady: Boolean, v3: Boolean): ByteArray {
        val prefix = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(3)
            .putInt(0)
            .array()
        val d1d4 = ByteBuffer.allocate(if (v3) 15 else 13).order(ByteOrder.LITTLE_ENDIAN)
        d1d4.putShort(SonyPtpCodes.PROP_SLOT_LIST_AVAILABILITY.toShort())
        d1d4.putShort(2) // UINT8
        d1d4.put(0)
        d1d4.put(1)
        d1d4.put(0)
        d1d4.put(if (slotReady) 1 else 0)
        d1d4.put(2) // enum
        d1d4.putShort(2)
        d1d4.put(0)
        d1d4.put(1)
        if (v3) d1d4.putShort(0)

        fun timeProp(code: Int, value: Long): ByteArray {
            val b = ByteBuffer.allocate(47).order(ByteOrder.LITTLE_ENDIAN)
            b.putShort(code.toShort())
            b.putShort(8) // UINT64
            b.put(0)
            b.put(1)
            b.putLong(0L)
            b.putLong(value)
            b.put(1)
            b.putLong(0L)
            b.putLong(-1L)
            b.putLong(1L)
            return b.array()
        }

        return prefix +
            d1d4.array() +
            timeProp(SonyPtpCodes.PROP_CATALOG_GENERATED_TIME, 123456L) +
            timeProp(SonyPtpCodes.PROP_CATALOG_UPDATED_TIME, 123457L)
    }

    private fun buildDatesPayload(dates: LongArray): ByteArray {
        val buf = ByteBuffer.allocate(4 + dates.size * 8).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(dates.size)
        dates.forEach { buf.putLong(it) }
        return buf.array()
    }

    private fun buildContentInfoList(records: List<FakeRecord>): ByteArray {
        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(148).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(100)
        header.putLong(1_700_000_000_000L)
        header.put("ILCE-7C/SD1".toByteArray(Charsets.UTF_8))
        header.position(76)
        header.putInt(0x1234_5678)
        header.putLong(1_700_000_000_000L)
        header.position(140)
        header.putInt(1)
        header.putInt(records.size)
        out.write(header.array())

        for (rec in records) {
            val r = ByteBuffer.allocate(80).order(ByteOrder.LITTLE_ENDIAN)
            r.putInt(rec.type)
            r.putInt(rec.contentId.toInt())
            r.putInt(rec.folderNum)
            r.putInt(rec.fileNum)
            r.putInt(0)
            r.putInt(0)
            r.putInt(1)
            r.putLong(rec.createdUtcMs)
            r.putLong(rec.modifiedUtcMs)
            r.putLong(rec.createdLocalMs)
            r.putLong(rec.modifiedLocalMs)
            r.putInt(-1)
            r.putInt(if (rec.isProtected) 1 else 0)
            r.putInt(0)
            r.putInt(0)
            r.putInt(rec.files.size)
            out.write(r.array())

            for (f in rec.files) {
                val pathBytes = f.path.toByteArray(Charsets.UTF_8) + byteArrayOf(0)
                val fb = ByteBuffer.allocate(64 + pathBytes.size).order(ByteOrder.LITTLE_ENDIAN)
                fb.putInt(f.fileId)
                fb.putInt(pathBytes.size)
                fb.put(pathBytes)
                fb.putInt(f.formatCode)
                fb.putLong(f.sizeBytes)
                fb.put(ByteArray(32))
                fb.put(ByteArray(12))
                out.write(fb.array())
            }
        }
        return out.toByteArray()
    }

    private fun buildSyntheticJpeg(
        width: Int,
        height: Int,
        sofMarker: Int,
        embeddedThumb: ByteArray? = null,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        if (embeddedThumb != null) {
            val app1Len = 2 + embeddedThumb.size
            out.write(
                byteArrayOf(
                    0xFF.toByte(), 0xE1.toByte(),
                    ((app1Len ushr 8) and 0xFF).toByte(), (app1Len and 0xFF).toByte(),
                ),
            )
            out.write(embeddedThumb)
        }
        // SOFx segment: length=17 (3 components), precision=8, height, width
        out.write(
            byteArrayOf(
                0xFF.toByte(), sofMarker.toByte(),
                0x00, 0x11,
                0x08,
                ((height ushr 8) and 0xFF).toByte(), (height and 0xFF).toByte(),
                ((width ushr 8) and 0xFF).toByte(), (width and 0xFF).toByte(),
                0x03,
                0x01, 0x22, 0x00,
                0x02, 0x11, 0x01,
                0x03, 0x11, 0x01,
            ),
        )
        // SOS + dummy entropy data + EOI
        out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x04, 0x00, 0x00, 0xAA.toByte(), 0xFF.toByte(), 0xD9.toByte()))
        return out.toByteArray()
    }

    private fun putU32Le(dst: ByteArray, offset: Int, value: Int) {
        dst[offset] = (value and 0xFF).toByte()
        dst[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        dst[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        dst[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun assertThrowsProtocolError(block: () -> Unit) {
        try {
            block()
            fail("Expected PROTOCOL_ERROR")
        } catch (e: RemoteException) {
            assertEquals(RemoteErrorKind.PROTOCOL_ERROR, e.kind)
        }
    }

    private companion object {
        val SAMPLE_IMAGING_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <scpd><X_DigitalImagingDeviceInfo>
            <X_DeviceInfo><X_ModelName>ILCE-7C</X_ModelName>
            <X_FirmwareVersion>2.00</X_FirmwareVersion></X_DeviceInfo>
            <X_PTP_Information>
            <X_PTP_ContentsTransferSupport>Enable</X_PTP_ContentsTransferSupport>
            </X_PTP_Information></X_DigitalImagingDeviceInfo></scpd>
        """.trimIndent()
    }
}
