package com.cardpick.app.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteTransferViewModelTest {

    private lateinit var testDispatcher: TestDispatcher

    @Before
    fun setUp() {
        testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun passiveDiscoveryExposesDeviceWithoutRequestingPermission() = runTest(testDispatcher) {
        val discovery = FakeDiscovery()
        val vm = createViewModel(discovery = discovery)

        vm.startDiscovery()
        discovery.emitDevice(sampleDevice)
        runCurrent()

        assertEquals(sampleDevice, vm.uiState.value.detectedDevice)
        assertEquals(0, discovery.requestPermissionCalls)
        assertEquals(RemoteSessionState.Idle, vm.uiState.value.sessionState)

        vm.onExitScreen()
        assertEquals(1, discovery.stopCalls)
    }

    @Test
    fun connectRequestsPermissionAndDenialSurfacesErrorWithoutCreatingClient() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(
            initialDevice = sampleDevice,
            hasPerm = false,
            grantOnRequest = false,
        )
        var factoryCalls = 0
        val vm = createViewModel(
            discovery = discovery,
            clientFactory = {
                factoryCalls++
                FakeClient()
            },
        )

        vm.startDiscovery()
        runCurrent()
        assertEquals(0, discovery.requestPermissionCalls)

        vm.connect()
        runCurrent()

        assertEquals(1, discovery.requestPermissionCalls)
        assertEquals(0, factoryCalls)
        val state = vm.uiState.value.sessionState
        assertTrue(state is RemoteSessionState.Error)
        assertEquals(RemoteErrorKind.PERMISSION_DENIED, (state as RemoteSessionState.Error).kind)
        assertEquals(RemoteErrorKind.PERMISSION_DENIED, vm.uiState.value.errorBanner?.kind)

        vm.onExitScreen()
    }

    @Test
    fun connectSuccessTransitionsToReadyAndSortsCatalogNewestFirst() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val oldest = sampleItem(contentId = 1L, createdLocalMs = 1_000L, modifiedLocalMs = 1_000L)
        val tieLowId = sampleItem(contentId = 2L, createdLocalMs = 5_000L, modifiedLocalMs = 5_000L)
        val tieHighId = sampleItem(contentId = 9L, createdLocalMs = 5_000L, modifiedLocalMs = 5_000L)
        val tieNewerModified = sampleItem(contentId = 3L, createdLocalMs = 5_000L, modifiedLocalMs = 8_000L)
        val newest = sampleItem(contentId = 4L, createdLocalMs = 9_000L, modifiedLocalMs = 9_000L)

        val client = FakeClient(
            contents = listOf(oldest, tieLowId, newest, tieHighId, tieNewerModified),
        )
        val vm = createViewModel(discovery = discovery, clientFactory = { client })

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()

        val state = vm.uiState.value
        assertTrue(state.sessionState is RemoteSessionState.Ready)
        assertEquals(
            listOf(4L, 3L, 9L, 2L, 1L),
            state.contents.map { it.contentId },
        )

        vm.onExitScreen()
    }

    @Test
    fun connectMode2FailureSurfacesRawHexCodeAndMenuGuidanceAndClosesClient() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val client = FakeClient(
            connectError = RemoteException(
                kind = RemoteErrorKind.MODE2_NOT_ENABLED,
                codeHex = "0x8219",
                message = "Mode 2 not enabled",
            ),
        )
        val vm = createViewModel(discovery = discovery, clientFactory = { client })

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()

        val state = vm.uiState.value
        assertTrue(state.sessionState is RemoteSessionState.Error)
        val err = state.sessionState as RemoteSessionState.Error
        assertEquals(RemoteErrorKind.MODE2_NOT_ENABLED, err.kind)
        assertEquals("0x8219", err.codeHex)
        val banner = state.errorBanner
        assertNotNull(banner)
        assertEquals("0x8219", banner!!.codeHex)
        assertTrue(banner.guidance.contains("MENU"))
        assertTrue(banner.guidance.contains("Remote T (USB)"))
        assertTrue(banner.guidance.contains("0x8219"))
        assertEquals(1, client.closeCalls)

        vm.onExitScreen()
        runCurrent()
    }

    @Test
    fun catalogLimitErrorSurfaces2048GuidanceWithoutDisconnecting() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val client = FakeClient(
            listContentsError = RemoteException(
                kind = RemoteErrorKind.CATALOG_LIMIT_OR_BUSY,
                codeHex = "0x2019",
                message = "Catalog busy or >2048",
            ),
        )
        val vm = createViewModel(discovery = discovery, clientFactory = { client })

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()

        val state = vm.uiState.value
        assertTrue(state.sessionState is RemoteSessionState.Ready)
        assertEquals(0, client.closeCalls)
        val banner = state.errorBanner
        assertNotNull(banner)
        assertEquals("0x2019", banner!!.codeHex)
        assertTrue(banner.guidance.contains("2,048"))

        vm.onExitScreen()
    }

    @Test
    fun liveViewUpdatesFramesComputesFpsAndRetriesBusyWithoutDisconnecting() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        var nowMs = 0L
        val frameBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0xFF.toByte(), 0xD9.toByte())
        val outcomes = ArrayDeque<Result<RemoteLiveViewFrame?>>().apply {
            addLast(Result.success(RemoteLiveViewFrame(frameBytes, 1024, 680, 0L)))
            addLast(
                Result.failure(
                    RemoteException(RemoteErrorKind.DEVICE_BUSY, codeHex = "0x2019", message = "Busy"),
                ),
            )
            addLast(Result.success(RemoteLiveViewFrame(frameBytes, 1024, 680, 100L)))
            addLast(Result.success(RemoteLiveViewFrame(frameBytes, 1024, 680, 200L)))
        }
        val client = FakeClient(
            liveViewProvider = {
                outcomes.removeFirstOrNull()?.getOrThrow()
            },
        )
        val vm = createViewModel(
            discovery = discovery,
            clientFactory = { client },
            clockMs = { nowMs },
            liveViewIntervalMs = 50L,
            liveViewBusyBackoffMs = 50L,
        )

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()
        assertNotNull(vm.uiState.value.liveViewFrame)
        assertEquals(0f, vm.uiState.value.liveViewFps, 0.001f)

        // Frame 2 throws DEVICE_BUSY -> session remains Ready
        nowMs = 50L
        advanceTimeBy(50L)
        runCurrent()
        assertTrue(vm.uiState.value.sessionState is RemoteSessionState.Ready)
        assertNull(vm.uiState.value.errorBanner)

        // Frame 3 arrives at t=100ms (2 frames over 100ms -> 10 FPS)
        nowMs = 100L
        advanceTimeBy(50L)
        runCurrent()
        assertEquals(10f, vm.uiState.value.liveViewFps, 0.1f)

        // Frame 4 arrives at t=200ms (3 frames over 200ms -> 10 FPS)
        nowMs = 200L
        advanceTimeBy(50L)
        runCurrent()
        assertEquals(10f, vm.uiState.value.liveViewFps, 0.1f)
        assertTrue(vm.uiState.value.sessionState is RemoteSessionState.Ready)

        vm.onExitScreen()
    }

    @Test
    fun triggerShutterRefreshesCatalogOnSuccessAndResetsFlagOnError() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val client = FakeClient()
        val vm = createViewModel(
            discovery = discovery,
            clientFactory = { client },
            postShutterRefreshDelayMs = 100L,
        )

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()
        assertEquals(1, client.listContentsCalls)

        vm.triggerShutter()
        runCurrent()
        assertEquals(1, client.triggerShutterCalls)
        assertFalse(vm.uiState.value.isTriggeringShutter)

        advanceTimeBy(100L)
        runCurrent()
        assertEquals(2, client.listContentsCalls)

        client.shutterError = RemoteException(RemoteErrorKind.DEVICE_BUSY, codeHex = "0x2019", message = "Busy")
        vm.triggerShutter()
        runCurrent()
        assertFalse(vm.uiState.value.isTriggeringShutter)
        assertEquals(RemoteErrorKind.DEVICE_BUSY, vm.uiState.value.errorBanner?.kind)

        vm.onExitScreen()
    }

    @Test
    fun byteArrayLruCacheEvictsEldestAndThumbnailErrorsBehavePerSpec() = runTest(testDispatcher) {
        val cache = ByteArrayLruCache(maxBytes = 10)
        assertTrue(cache.put("a", ByteArray(4) { 1 }))
        assertTrue(cache.put("b", ByteArray(4) { 2 }))
        assertNotNull(cache.get("a")) // touch "a" so "b" is eldest
        assertTrue(cache.put("c", ByteArray(4) { 3 }))
        assertNull(cache.get("b"))
        assertNotNull(cache.get("a"))
        assertNotNull(cache.get("c"))
        assertEquals(8, cache.sizeBytes())
        assertFalse(cache.put("oversized", ByteArray(20)))
        assertEquals(8, cache.sizeBytes())

        val noThumbItem = sampleItem(contentId = 10L, createdLocalMs = 2_000L)
        val invalidatedItem = sampleItem(contentId = 20L, createdLocalMs = 3_000L)
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val client = FakeClient(
            contents = listOf(noThumbItem, invalidatedItem),
            thumbnailProvider = { item, _ ->
                when (item.contentId) {
                    10L -> throw RemoteException(RemoteErrorKind.NO_THUMBNAIL, codeHex = "0x2010", message = "No thumb")
                    20L -> throw RemoteException(RemoteErrorKind.ITEM_INVALIDATED, codeHex = "0x2009", message = "Gone")
                    else -> null
                }
            },
        )
        val vm = createViewModel(discovery = discovery, clientFactory = { client })

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()
        assertEquals(1, client.listContentsCalls)

        vm.requestThumbnail(noThumbItem)
        runCurrent()
        assertTrue(10L in vm.uiState.value.noThumbnailContentIds)
        assertNull(vm.uiState.value.errorBanner)

        vm.requestThumbnail(invalidatedItem)
        runCurrent()
        assertEquals(2, client.listContentsCalls)

        vm.onExitScreen()
    }

    @Test
    fun fullscreenPreviewPausesLiveViewAndPreservesExplicitUserPause() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val rawEntry = RemoteFileEntry(2, "A:/DCIM/100MSDCF/DSC00007.ARW", "DSC00007.ARW", 0xB101, 24_000_000L, RemoteFileKind.RAW)
        val jpegEntry = RemoteFileEntry(1, "A:/DCIM/100MSDCF/DSC00007.JPG", "DSC00007.JPG", 0x3801, 5_000_000L, RemoteFileKind.JPEG)
        val item = sampleItem(contentId = 7L, createdLocalMs = 3_000L, files = listOf(jpegEntry, rawEntry))
        val previewBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x05, 0xFF.toByte(), 0xD9.toByte())
        val client = FakeClient(
            contents = listOf(item),
            thumbnailProvider = { _, large -> if (large) previewBytes else null },
        )
        val vm = createViewModel(discovery = discovery, clientFactory = { client })

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()
        client.pauseHistory.clear()

        vm.openFullscreenPreview(item)
        runCurrent()
        assertTrue(vm.uiState.value.isLiveViewPaused)
        assertEquals(listOf(true), client.pauseHistory)
        assertEquals(listOf(2 to true), client.thumbnailCalls.map { it.first.fileId to it.second })
        assertArrayEquals(previewBytes, vm.getCachedPreview(item))

        vm.closeFullscreenPreview()
        runCurrent()
        assertFalse(vm.uiState.value.isLiveViewPaused)
        assertEquals(listOf(true, false), client.pauseHistory)

        // If user explicitly paused before preview, closing preview keeps Live View paused.
        vm.setUserLiveViewPaused(true)
        vm.openFullscreenPreview(item)
        runCurrent()
        vm.closeFullscreenPreview()
        runCurrent()
        assertTrue(vm.uiState.value.isUserLiveViewPaused)
        assertTrue(vm.uiState.value.isLiveViewPaused)
        assertEquals(true, client.pauseHistory.last())

        vm.onExitScreen()
        runCurrent()
    }

    @Test
    fun openFullscreenPreviewUsesPrimaryRawLargePreviewForRawPlusJpegPair() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val jpegEntry = RemoteFileEntry(1, "A:/DCIM/100MSDCF/DSC00011.JPG", "DSC00011.JPG", 0x3801, 4_000_000L, RemoteFileKind.JPEG)
        val rawEntry = RemoteFileEntry(2, "A:/DCIM/100MSDCF/DSC00011.ARW", "DSC00011.ARW", 0xB101, 26_000_000L, RemoteFileKind.RAW)
        val pairItem = sampleItem(contentId = 11L, createdLocalMs = 10_000L, files = listOf(jpegEntry, rawEntry))
        val largeBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x09, 0xFF.toByte(), 0xD9.toByte())
        val client = FakeClient(
            contents = listOf(pairItem),
            thumbnailProvider = { _, large -> if (large) largeBytes else null },
        )
        val vm = createViewModel(discovery = discovery, clientFactory = { client })

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()

        vm.openFullscreenPreview(pairItem)
        runCurrent()

        assertEquals(1, client.thumbnailCalls.size)
        val (requestedFile, useLarge) = client.thumbnailCalls.single()
        assertEquals(rawEntry.fileId, requestedFile.fileId)
        assertEquals(RemoteFileKind.RAW, requestedFile.kind)
        assertTrue(useLarge)
        assertArrayEquals(largeBytes, vm.getCachedPreview(pairItem))
        assertFalse(vm.uiState.value.isLoadingFullscreenPreview)

        vm.onExitScreen()
        runCurrent()
    }

    @Test
    fun openFullscreenPreviewLargePreview2010DoesNotPolluteNoThumbnailSet() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val rawThrows2010 = sampleItem(
            contentId = 21L,
            createdLocalMs = 20_000L,
            files = listOf(
                RemoteFileEntry(2, "A:/DCIM/100MSDCF/DSC00021.ARW", "DSC00021.ARW", 0xB101, 25_000_000L, RemoteFileKind.RAW),
            ),
        )
        val rawReturnsNull = sampleItem(
            contentId = 22L,
            createdLocalMs = 19_000L,
            files = listOf(
                RemoteFileEntry(2, "A:/DCIM/100MSDCF/DSC00022.ARW", "DSC00022.ARW", 0xB101, 25_000_000L, RemoteFileKind.RAW),
            ),
        )
        val client = FakeClient(
            contents = listOf(rawThrows2010, rawReturnsNull),
            thumbnailProvider = { item, large ->
                if (large && item.contentId == 21L) {
                    throw RemoteException(RemoteErrorKind.NO_THUMBNAIL, codeHex = "0x2010", message = "No large preview")
                }
                null
            },
        )
        val vm = createViewModel(discovery = discovery, clientFactory = { client })

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()

        vm.openFullscreenPreview(rawThrows2010)
        runCurrent()
        assertFalse(21L in vm.uiState.value.noThumbnailContentIds)
        assertFalse(vm.uiState.value.isLoadingFullscreenPreview)
        assertNull(vm.uiState.value.errorBanner)

        vm.openFullscreenPreview(rawReturnsNull)
        runCurrent()
        assertFalse(22L in vm.uiState.value.noThumbnailContentIds)
        assertFalse(vm.uiState.value.isLoadingFullscreenPreview)
        assertNull(vm.uiState.value.errorBanner)

        vm.onExitScreen()
        runCurrent()
    }

    @Test
    fun openFullscreenPreviewForPureJpegUsesWhich1AndReusesThumbnailCache() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val uncachedJpeg = sampleItem(contentId = 31L, createdLocalMs = 30_000L)
        val cachedJpeg = sampleItem(contentId = 32L, createdLocalMs = 29_000L)
        val thumb31 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x31, 0xFF.toByte(), 0xD9.toByte())
        val thumb32 = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x32, 0xFF.toByte(), 0xD9.toByte())
        val client = FakeClient(
            contents = listOf(uncachedJpeg, cachedJpeg),
            thumbnailProvider = { item, large ->
                if (large) {
                    throw RemoteException(RemoteErrorKind.NO_THUMBNAIL, codeHex = "0x2010", message = "JPEG which=2 unsupported")
                }
                when (item.contentId) {
                    31L -> thumb31
                    32L -> thumb32
                    else -> null
                }
            },
        )
        val vm = createViewModel(discovery = discovery, clientFactory = { client })

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()

        // Uncached pure JPEG requests which=1 (never which=2)
        vm.openFullscreenPreview(uncachedJpeg)
        runCurrent()
        assertEquals(1, client.thumbnailCalls.size)
        assertEquals(1 to false, client.thumbnailCalls[0].first.fileId to client.thumbnailCalls[0].second)
        assertArrayEquals(thumb31, vm.getCachedPreview(uncachedJpeg))
        assertArrayEquals(thumb31, vm.getCachedThumbnail(uncachedJpeg))
        assertFalse(31L in vm.uiState.value.noThumbnailContentIds)

        // Pre-cached pure JPEG reuses thumbnail cache with 0 extra fetchThumbnail calls
        client.thumbnailCalls.clear()
        vm.requestThumbnail(cachedJpeg)
        runCurrent()
        assertEquals(1, client.thumbnailCalls.size)
        client.thumbnailCalls.clear()

        vm.openFullscreenPreview(cachedJpeg)
        runCurrent()
        assertEquals(0, client.thumbnailCalls.size)
        assertArrayEquals(thumb32, vm.getCachedPreview(cachedJpeg))
        assertFalse(vm.uiState.value.isLoadingFullscreenPreview)

        vm.onExitScreen()
        runCurrent()
    }

    @Test
    fun connectOpensUsbClientOnIoDispatcherNotMain() = runTest(testDispatcher) {
        val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "test-usb-io-thread")
        }
        val ioDispatcher = ioExecutor.asCoroutineDispatcher()
        val mainThreadName = Thread.currentThread().name
        val factoryThreadName = AtomicReference<String?>(null)
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val client = FakeClient()
        val vm = RemoteTransferViewModel(
            discovery = discovery,
            clientFactory = {
                factoryThreadName.set(Thread.currentThread().name)
                client
            },
            exporter = FakeExporter(),
            ioDispatcher = ioDispatcher,
        )

        try {
            vm.startDiscovery()
            runCurrent()
            vm.connect()
            withTimeout(2_000L) {
                while (factoryThreadName.get() == null || vm.uiState.value.sessionState !is RemoteSessionState.Ready) {
                    runCurrent()
                    Thread.yield()
                }
            }
            val actualThread = factoryThreadName.get()
            assertNotNull(actualThread)
            assertTrue(
                "Expected clientFactory to run on test-usb-io-thread, got $actualThread",
                actualThread!!.startsWith("test-usb-io-thread"),
            )
            assertTrue(actualThread != mainThreadName)
        } finally {
            vm.onExitScreen()
            runCurrent()
            ioExecutor.shutdown()
        }
    }

    @Test
    fun exportPrimaryJpegStreamsChunksReportsProgressAndHandlesFailures() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 4, 0xFF.toByte(), 0xD9.toByte())
        val jpegItem = sampleItem(
            contentId = 100L,
            createdLocalMs = 10_000L,
            files = listOf(
                RemoteFileEntry(1, "A:/DCIM/100MSDCF/DSC00001.JPG", "DSC00001.JPG", 0x3801, jpegBytes.size.toLong(), RemoteFileKind.JPEG),
            ),
        )
        val rawOnlyItem = sampleItem(
            contentId = 101L,
            createdLocalMs = 9_000L,
            files = listOf(
                RemoteFileEntry(2, "A:/DCIM/100MSDCF/DSC00002.ARW", "DSC00002.ARW", 0xB101, 24_000_000L, RemoteFileKind.RAW),
            ),
        )
        val client = FakeClient(
            contents = listOf(jpegItem, rawOnlyItem),
            downloadBytes = jpegBytes,
        )
        val exporter = FakeExporter()
        val vm = createViewModel(
            discovery = discovery,
            clientFactory = { client },
            exporter = exporter,
        )

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()

        vm.exportPrimaryJpeg(jpegItem)
        runCurrent()
        assertArrayEquals(jpegBytes, exporter.lastWrittenBytes)
        assertTrue(100L in vm.uiState.value.exportedContentIds)
        val success = vm.uiState.value.exportState
        assertTrue(success is RemoteExportUiState.Success)
        assertEquals(jpegBytes.size.toLong(), (success as RemoteExportUiState.Success).bytesWritten)

        // Non-JPEG item fails gracefully
        vm.exportPrimaryJpeg(rawOnlyItem)
        runCurrent()
        assertTrue(vm.uiState.value.exportState is RemoteExportUiState.Failed)
        assertEquals(
            RemoteErrorKind.UNSUPPORTED_OPERATION,
            (vm.uiState.value.exportState as RemoteExportUiState.Failed).banner.kind,
        )

        // Mid-stream download failure surfaces Failed
        client.downloadError = RemoteException(RemoteErrorKind.USB_IO_ERROR, codeHex = "0x2002", message = "IO fail")
        vm.exportPrimaryJpeg(jpegItem)
        runCurrent()
        val failed = vm.uiState.value.exportState
        assertTrue(failed is RemoteExportUiState.Failed)
        assertEquals(RemoteErrorKind.USB_IO_ERROR, (failed as RemoteExportUiState.Failed).banner.kind)
        assertEquals(1, client.closeCalls)

        vm.onExitScreen()
    }

    @Test
    fun usbDetachAndExitStrictlyCloseClientAndStopDiscovery() = runTest(testDispatcher) {
        val discovery = FakeDiscovery(initialDevice = sampleDevice)
        val client = FakeClient()
        val vm = createViewModel(discovery = discovery, clientFactory = { client })

        vm.startDiscovery()
        runCurrent()
        vm.connect()
        runCurrent()
        assertTrue(vm.uiState.value.sessionState is RemoteSessionState.Ready)

        // Detach closes client and surfaces disconnected banner
        discovery.emitDevice(null)
        runCurrent()
        assertEquals(1, client.closeCalls)
        assertEquals(RemoteSessionState.Idle, vm.uiState.value.sessionState)
        assertEquals(RemoteErrorKind.DEVICE_DISCONNECTED, vm.uiState.value.errorBanner?.kind)

        // Reconnect and exit screen stops discovery and closes new client
        val secondClient = FakeClient()
        val vm2 = createViewModel(discovery = discovery, clientFactory = { secondClient })
        discovery.emitDevice(sampleDevice)
        vm2.startDiscovery()
        runCurrent()
        vm2.connect()
        runCurrent()
        vm2.onExitScreen()
        runCurrent()
        assertEquals(1, secondClient.closeCalls)
        assertEquals(1, discovery.stopCalls)
        assertEquals(RemoteSessionState.Idle, vm2.uiState.value.sessionState)
    }

    @Test
    fun sanitizeJpegFileNameHandlesPathsExtensionsAndBlankNames() {
        assertEquals(
            "DSC00001.JPG",
            RemoteGalleryExporter.sanitizeJpegFileName("A:/DCIM/100MSDCF/DSC00001.JPG"),
        )
        assertEquals(
            "DSC00002.jpeg",
            RemoteGalleryExporter.sanitizeJpegFileName("C:\\DCIM\\DSC00002.jpeg"),
        )
        assertEquals(
            "CAPTURE_01.JPG",
            RemoteGalleryExporter.sanitizeJpegFileName("CAPTURE:01"),
        )
        assertEquals(
            "IMG_123456.JPG",
            RemoteGalleryExporter.sanitizeJpegFileName("   ", fallbackTimestampMs = 123456L),
        )
    }

    private fun createViewModel(
        discovery: RemoteCameraDiscovery,
        clientFactory: RemoteCameraClientFactory = { FakeClient() },
        exporter: RemotePhotoExporter = FakeExporter(),
        clockMs: () -> Long = { 1_000L },
        liveViewIntervalMs: Long = 33L,
        liveViewBusyBackoffMs: Long = 150L,
        postShutterRefreshDelayMs: Long = 350L,
    ): RemoteTransferViewModel = RemoteTransferViewModel(
        discovery = discovery,
        clientFactory = clientFactory,
        exporter = exporter,
        ioDispatcher = testDispatcher,
        clockMs = clockMs,
        liveViewIntervalMs = liveViewIntervalMs,
        liveViewBusyBackoffMs = liveViewBusyBackoffMs,
        postShutterRefreshDelayMs = postShutterRefreshDelayMs,
    )

    private class FakeDiscovery(
        initialDevice: RemoteCameraDevice? = null,
        private val hasPerm: Boolean = true,
        private val grantOnRequest: Boolean = true,
    ) : RemoteCameraDiscovery {
        private val _cameraDevice = MutableStateFlow(initialDevice)
        override val cameraDevice: StateFlow<RemoteCameraDevice?> = _cameraDevice.asStateFlow()
        var startCalls = 0
        var stopCalls = 0
        var requestPermissionCalls = 0

        fun emitDevice(device: RemoteCameraDevice?) {
            _cameraDevice.value = device
        }

        override fun start() {
            startCalls++
        }

        override fun stop() {
            stopCalls++
        }

        override fun hasPermission(device: RemoteCameraDevice): Boolean = hasPerm

        override suspend fun requestPermission(device: RemoteCameraDevice): Boolean {
            requestPermissionCalls++
            return grantOnRequest
        }
    }

    private class FakeClient(
        private val connectError: RemoteException? = null,
        private val contents: List<RemoteContentItem> = emptyList(),
        private val listContentsError: RemoteException? = null,
        private val liveViewProvider: () -> RemoteLiveViewFrame? = { null },
        private val thumbnailProvider: (RemoteContentItem, Boolean) -> ByteArray? = { _, _ -> null },
        private val downloadBytes: ByteArray = ByteArray(0),
    ) : RemoteCameraClient {
        private val _sessionState = MutableStateFlow<RemoteSessionState>(RemoteSessionState.Idle)
        override val sessionState: StateFlow<RemoteSessionState> = _sessionState.asStateFlow()

        var closeCalls = 0
        var listContentsCalls = 0
        var triggerShutterCalls = 0
        var shutterError: RemoteException? = null
        var downloadError: RemoteException? = null
        val pauseHistory = mutableListOf<Boolean>()
        val thumbnailLargeFlags = mutableListOf<Boolean>()
        val thumbnailCalls = mutableListOf<Pair<RemoteFileEntry, Boolean>>()

        override suspend fun connect(): RemoteSessionState.Ready {
            connectError?.let { throw it }
            val ready = RemoteSessionState.Ready(
                device = sampleDevice,
                modelName = "ILCE-7C",
                firmwareVersion = "2.00",
            )
            _sessionState.value = ready
            return ready
        }

        override suspend fun fetchLiveViewFrame(): RemoteLiveViewFrame? = liveViewProvider()

        override fun setLiveViewPaused(paused: Boolean) {
            pauseHistory.add(paused)
        }

        override suspend fun triggerShutter() {
            triggerShutterCalls++
            shutterError?.let { throw it }
        }

        override suspend fun listContents(): List<RemoteContentItem> {
            listContentsCalls++
            listContentsError?.let { throw it }
            return contents
        }

        override suspend fun fetchThumbnail(
            item: RemoteContentItem,
            file: RemoteFileEntry,
            useLargePreview: Boolean,
        ): ByteArray? {
            thumbnailLargeFlags.add(useLargePreview)
            thumbnailCalls.add(file to useLargePreview)
            return thumbnailProvider(item, useLargePreview)
        }

        override suspend fun downloadFile(
            item: RemoteContentItem,
            file: RemoteFileEntry,
            onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
            onChunk: (buffer: ByteArray, offset: Int, length: Int) -> Unit,
        ) {
            downloadError?.let { throw it }
            if (downloadBytes.isEmpty()) return
            val mid = (downloadBytes.size / 2).coerceAtLeast(1)
            onChunk(downloadBytes, 0, mid)
            onProgress(mid.toLong(), downloadBytes.size.toLong())
            if (mid < downloadBytes.size) {
                onChunk(downloadBytes, mid, downloadBytes.size - mid)
                onProgress(downloadBytes.size.toLong(), downloadBytes.size.toLong())
            }
        }

        override fun close() {
            closeCalls++
            _sessionState.value = RemoteSessionState.Idle
        }
    }

    private class FakeExporter : RemotePhotoExporter {
        var lastWrittenBytes: ByteArray = ByteArray(0)

        override suspend fun exportJpeg(
            fileName: String,
            expectedSizeBytes: Long,
            writer: suspend (writeChunk: (buffer: ByteArray, offset: Int, length: Int) -> Unit) -> Unit,
        ): RemoteExportResult {
            val out = ByteArrayOutputStream()
            writer { buffer, offset, length ->
                out.write(buffer, offset, length)
            }
            lastWrittenBytes = out.toByteArray()
            return RemoteExportResult(
                displayName = RemoteGalleryExporter.sanitizeJpegFileName(fileName),
                bytesWritten = lastWrittenBytes.size.toLong(),
                relativePath = RemoteGalleryExporter.ALBUM_RELATIVE_PATH,
            )
        }
    }

    companion object {
        private val sampleDevice = RemoteCameraDevice(
            deviceName = "/dev/bus/usb/001/002",
            vendorId = 0x054C,
            productId = 0x0D9E,
            interfaceId = 0,
            displayName = "ILCE-7C",
        )

        private fun sampleItem(
            contentId: Long,
            createdLocalMs: Long,
            modifiedLocalMs: Long = createdLocalMs,
            files: List<RemoteFileEntry> = listOf(
                RemoteFileEntry(
                    fileId = 1,
                    path = "A:/DCIM/100MSDCF/DSC0000$contentId.JPG",
                    fileName = "DSC0000$contentId.JPG",
                    formatCode = 0x3801,
                    sizeBytes = 1024L,
                    kind = RemoteFileKind.JPEG,
                ),
            ),
        ): RemoteContentItem = RemoteContentItem(
            contentId = contentId,
            folderNum = 100,
            fileNum = contentId.toInt(),
            createdUtcMs = createdLocalMs,
            modifiedUtcMs = modifiedLocalMs,
            createdLocalMs = createdLocalMs,
            modifiedLocalMs = modifiedLocalMs,
            isProtected = false,
            files = files,
        )
    }
}
