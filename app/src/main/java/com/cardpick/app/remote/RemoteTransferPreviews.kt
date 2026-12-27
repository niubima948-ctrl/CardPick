package com.cardpick.app.remote

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import com.cardpick.app.CardPickTheme
import com.cardpick.app.data.AppSettings
import com.cardpick.app.data.PhotoFlag
import com.cardpick.app.data.SdPhoto
import com.cardpick.app.ui.CardPickMainContent
import com.cardpick.app.ui.CardPickUiState
import com.cardpick.app.ui.SettingsScreen
import java.io.File

private data class RemoteSamplePalette(
    val skyTop: Int,
    val skyBottom: Int,
    val sun: Int,
    val farRidge: Int,
    val nearRidge: Int,
)

private val RemoteSamplePalettes = listOf(
    RemoteSamplePalette(0xFF1F3B63.toInt(), 0xFFE58F65.toInt(), 0xFFFFD88A.toInt(), 0xFF473A5A.toInt(), 0xFF211C2D.toInt()),
    RemoteSamplePalette(0xFF0E2A38.toInt(), 0xFF4CA6A8.toInt(), 0xFFEAF7CF.toInt(), 0xFF224F5E.toInt(), 0xFF112A34.toInt()),
    RemoteSamplePalette(0xFF3E2448.toInt(), 0xFFD96B78.toInt(), 0xFFFFC285.toInt(), 0xFF563457.toInt(), 0xFF26162B.toInt()),
    RemoteSamplePalette(0xFF1E3C2F.toInt(), 0xFF9AC2A0.toInt(), 0xFFF6F2D4.toInt(), 0xFF335B4A.toInt(), 0xFF172C24.toInt()),
    RemoteSamplePalette(0xFF233252.toInt(), 0xFF83A8D6.toInt(), 0xFFFFF1D0.toInt(), 0xFF3E557B.toInt(), 0xFF1D2940.toInt()),
    RemoteSamplePalette(0xFF4A2511.toInt(), 0xFFE8A45C.toInt(), 0xFFFFE7A3.toInt(), 0xFF6B3E26.toInt(), 0xFF2E1A11.toInt()),
)

private fun createSampleLandscapeBitmap(
    width: Int,
    height: Int,
    paletteIndex: Int,
    sunXFrac: Float = 0.62f,
): ImageBitmap {
    val palette = RemoteSamplePalettes[paletteIndex % RemoteSamplePalettes.size]
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val w = width.toFloat()
    val h = height.toFloat()

    val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, 0f, h, palette.skyTop, palette.skyBottom, Shader.TileMode.CLAMP)
    }
    canvas.drawRect(0f, 0f, w, h, skyPaint)

    val cx = w * sunXFrac
    val cy = h * 0.40f
    val glowRadius = w * 0.36f
    val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            cx,
            cy,
            glowRadius,
            intArrayOf(palette.sun, (palette.sun and 0x00FFFFFF) or 0x38000000, 0x00000000),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawCircle(cx, cy, glowRadius, glowPaint)

    val sunPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.sun }
    canvas.drawCircle(cx, cy, w * 0.06f, sunPaint)

    val farPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.farRidge }
    val farPath = Path().apply {
        moveTo(0f, h * 0.72f)
        lineTo(w * 0.24f, h * 0.54f)
        lineTo(w * 0.50f, h * 0.66f)
        lineTo(w * 0.78f, h * 0.48f)
        lineTo(w, h * 0.62f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    canvas.drawPath(farPath, farPaint)

    val nearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.nearRidge }
    val nearPath = Path().apply {
        moveTo(0f, h * 0.85f)
        lineTo(w * 0.30f, h * 0.68f)
        lineTo(w * 0.62f, h * 0.79f)
        lineTo(w * 0.88f, h * 0.64f)
        lineTo(w, h * 0.75f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    canvas.drawPath(nearPath, nearPaint)

    return bmp.asImageBitmap()
}

private val SampleSonyDevice = RemoteCameraDevice(
    deviceName = "/dev/bus/usb/001/002",
    vendorId = RemoteUsbConstants.SONY_VENDOR_ID,
    productId = 0x0D2B,
    interfaceId = 0,
    displayName = "Sony ILCE-7C",
)

private fun sampleRemoteContents(): List<RemoteContentItem> {
    val now = 1_798_290_000_000L
    return listOf(
        RemoteContentItem(
            contentId = 1001L,
            folderNum = 100,
            fileNum = 2224,
            createdUtcMs = now - 120_000L,
            modifiedUtcMs = now - 120_000L,
            createdLocalMs = now - 120_000L,
            modifiedLocalMs = now - 120_000L,
            isProtected = false,
            files = listOf(
                RemoteFileEntry(1, "/DCIM/100MSDCF/DSC02224.JPG", "DSC02224.JPG", 0x3801, 11_440_000L, RemoteFileKind.JPEG),
                RemoteFileEntry(2, "/DCIM/100MSDCF/DSC02224.ARW", "DSC02224.ARW", 0xB101, 25_600_000L, RemoteFileKind.RAW),
            ),
        ),
        RemoteContentItem(
            contentId = 1002L,
            folderNum = 100,
            fileNum = 2223,
            createdUtcMs = now - 240_000L,
            modifiedUtcMs = now - 240_000L,
            createdLocalMs = now - 240_000L,
            modifiedLocalMs = now - 240_000L,
            isProtected = false,
            files = listOf(
                RemoteFileEntry(1, "/DCIM/100MSDCF/DSC02223.JPG", "DSC02223.JPG", 0x3801, 9_210_000L, RemoteFileKind.JPEG),
            ),
        ),
        RemoteContentItem(
            contentId = 1003L,
            folderNum = 100,
            fileNum = 2222,
            createdUtcMs = now - 360_000L,
            modifiedUtcMs = now - 360_000L,
            createdLocalMs = now - 360_000L,
            modifiedLocalMs = now - 360_000L,
            isProtected = false,
            files = listOf(
                RemoteFileEntry(1, "/DCIM/100MSDCF/DSC02222.ARW", "DSC02222.ARW", 0xB101, 24_900_000L, RemoteFileKind.RAW),
            ),
        ),
        RemoteContentItem(
            contentId = 1004L,
            folderNum = 100,
            fileNum = 2221,
            createdUtcMs = now - 480_000L,
            modifiedUtcMs = now - 480_000L,
            createdLocalMs = now - 480_000L,
            modifiedLocalMs = now - 480_000L,
            isProtected = false,
            files = listOf(
                RemoteFileEntry(1, "/PRIVATE/M4ROOT/CLIP/C0018.MP4", "C0018.MP4", 0xB982, 86_400_000L, RemoteFileKind.MP4),
            ),
        ),
        RemoteContentItem(
            contentId = 1005L,
            folderNum = 100,
            fileNum = 2220,
            createdUtcMs = now - 600_000L,
            modifiedUtcMs = now - 600_000L,
            createdLocalMs = now - 600_000L,
            modifiedLocalMs = now - 600_000L,
            isProtected = false,
            files = listOf(
                RemoteFileEntry(1, "/DCIM/100MSDCF/DSC02220.JPG", "DSC02220.JPG", 0x3801, 10_820_000L, RemoteFileKind.JPEG),
                RemoteFileEntry(2, "/DCIM/100MSDCF/DSC02220.ARW", "DSC02220.ARW", 0xB101, 26_100_000L, RemoteFileKind.RAW),
            ),
        ),
        RemoteContentItem(
            contentId = 1006L,
            folderNum = 100,
            fileNum = 2219,
            createdUtcMs = now - 720_000L,
            modifiedUtcMs = now - 720_000L,
            createdLocalMs = now - 720_000L,
            modifiedLocalMs = now - 720_000L,
            isProtected = false,
            files = listOf(
                RemoteFileEntry(1, "/DCIM/100MSDCF/DSC02219.JPG", "DSC02219.JPG", 0x3801, 8_750_000L, RemoteFileKind.JPEG),
            ),
        ),
    )
}

/**
 * 1. 与原界面连接点：设置页根目录（分组 1「连接与存储」新增「USB 联机监看（实验）」入口）
 */
@Preview(name = "设置页入口·浅色", showSystemUi = true, device = "id:pixel_8")
@Preview(
    name = "设置页入口·深色",
    showSystemUi = true,
    device = "id:pixel_8",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SettingsRemoteEntryPreview() {
    CardPickTheme {
        SettingsScreen(
            settings = AppSettings(enableUsbDirectDrive = true),
            folderName = "SD 卡 · DCIM",
            hasSource = true,
            isUsbDirectActive = true,
            hasAllFilesAccess = true,
            cacheSizeBytes = 128L * 1024L * 1024L,
            onRefreshCacheSize = {},
            onClearCache = {},
            onPickDirectory = {},
            onRequestAllFilesAccess = {},
            onUpdateSettings = {},
        )
    }
}

enum class RemoteIdleScenario {
    NO_CAMERA,
    DETECTED_WITH_MODE2_ERROR,
    CONNECTING,
}

class RemoteIdleScenarioProvider : PreviewParameterProvider<RemoteIdleScenario> {
    override val values: Sequence<RemoteIdleScenario> = RemoteIdleScenario.entries.asSequence()
}

/**
 * 2. 新增界面 · 未连接 / 异常引导 / 连接中 状态
 */
@Preview(name = "联机监看·连接态", showSystemUi = true, device = "id:pixel_8")
@Composable
fun RemoteTransferConnectionStatesPreview(
    @PreviewParameter(RemoteIdleScenarioProvider::class) scenario: RemoteIdleScenario,
) {
    val uiState = when (scenario) {
        RemoteIdleScenario.NO_CAMERA -> RemoteTransferUiState(
            detectedDevice = null,
            sessionState = RemoteSessionState.Idle,
        )

        RemoteIdleScenario.DETECTED_WITH_MODE2_ERROR -> RemoteTransferUiState(
            detectedDevice = SampleSonyDevice,
            sessionState = RemoteSessionState.Error(
                kind = RemoteErrorKind.MODE2_NOT_ENABLED,
                codeHex = "0x8219",
                message = "Mode 2 not armed",
            ),
            errorBanner = RemoteErrorGuide.buildBanner(
                kind = RemoteErrorKind.MODE2_NOT_ENABLED,
                codeHex = "0x8219",
            ),
        )

        RemoteIdleScenario.CONNECTING -> RemoteTransferUiState(
            detectedDevice = SampleSonyDevice,
            sessionState = RemoteSessionState.Connecting(
                device = SampleSonyDevice,
                stage = "正在建立 Mode 2 会话 (0x9210)…",
            ),
        )
    }

    CardPickTheme {
        RemoteTransferContent(
            uiState = uiState,
            errorBanner = uiState.errorBanner,
            onBack = {},
            onConnect = {},
            onDisconnect = {},
            onDismissErrorBanner = {},
            onToggleLiveViewPaused = {},
            onTriggerShutter = {},
            onRefreshCatalog = {},
            onCancelExport = {},
            onClearExportState = {},
            getCachedThumbnail = { null },
            onRequestThumbnail = {},
            onOpenFullscreenPreview = {},
            getCachedPreview = { null },
            onCloseFullscreenPreview = {},
            onExportPrimaryJpeg = {},
        )
    }
}

enum class MonitorRedesignScenario {
    STATE1_LIVE_VIEW,
    STATE2_PHOTO_ZOOM_EXPORTING,
    STATE2_PHOTO_ZOOM_EXPORTED_HD,
    STATE3_GRID_3COL,
}

class MonitorRedesignScenarioProvider : PreviewParameterProvider<MonitorRedesignScenario> {
    override val values: Sequence<MonitorRedesignScenario> = MonitorRedesignScenario.entries.asSequence()
}

/**
 * 3. 重构后 · 横屏全屏暗房监看页三态（状态1实时监看 / 状态2大图放大+左上小窗+导入进度环 / 状态3三列网格+快滑轨）
 */
@Preview(
    name = "横屏监看·三态",
    showSystemUi = false,
    device = "spec:width=891dp,height=411dp,dpi=420",
)
@Composable
fun RemoteMonitorLandscapeStatesPreview(
    @PreviewParameter(MonitorRedesignScenarioProvider::class) scenario: MonitorRedesignScenario,
) {
    val contents = remember {
        val base = sampleRemoteContents()
        base + base.mapIndexed { idx, item ->
            item.copy(contentId = 2000L + idx)
        }
    }
    val liveViewBitmap = remember { createSampleLandscapeBitmap(600, 400, paletteIndex = 0, sunXFrac = 0.64f) }
    val thumbBitmaps = remember(contents) {
        contents.mapIndexedNotNull { idx, item ->
            if (item.primaryVideo != null) null
            else item.contentId to createSampleLandscapeBitmap(300, 200, paletteIndex = idx, sunXFrac = 0.28f + (idx % 5) * 0.12f)
        }.toMap()
    }
    val mode = when (scenario) {
        MonitorRedesignScenario.STATE1_LIVE_VIEW -> RemoteMonitorMode.LIVE_VIEW
        MonitorRedesignScenario.STATE2_PHOTO_ZOOM_EXPORTING,
        MonitorRedesignScenario.STATE2_PHOTO_ZOOM_EXPORTED_HD,
        -> RemoteMonitorMode.PHOTO_ZOOM
        MonitorRedesignScenario.STATE3_GRID_3COL -> RemoteMonitorMode.GRID_3COL
    }
    val activeIdx = when (scenario) {
        MonitorRedesignScenario.STATE2_PHOTO_ZOOM_EXPORTED_HD -> 1
        else -> 0
    }
    val exportedIds = when (scenario) {
        MonitorRedesignScenario.STATE2_PHOTO_ZOOM_EXPORTED_HD -> setOf(1001L, 1002L, 1005L)
        MonitorRedesignScenario.STATE2_PHOTO_ZOOM_EXPORTING -> setOf(1005L)
        else -> setOf(1001L, 1005L)
    }
    val exportState = when (scenario) {
        MonitorRedesignScenario.STATE2_PHOTO_ZOOM_EXPORTING -> RemoteExportUiState.Exporting(
            contentId = contents[0].contentId,
            fileName = "DSC02224.JPG",
            bytesDownloaded = 6_840_000L,
            totalBytes = 11_440_000L,
        )
        else -> RemoteExportUiState.Idle
    }
    val uiState = remember(contents, scenario) {
        RemoteTransferUiState(
            detectedDevice = SampleSonyDevice,
            sessionState = RemoteSessionState.Ready(
                device = SampleSonyDevice,
                modelName = "ILCE-7C",
                firmwareVersion = "2.00",
                contentsTransferSupported = true,
            ),
            liveViewFrame = RemoteLiveViewFrame(
                jpegBytes = byteArrayOf(1),
                width = 1024,
                height = 680,
                timestampMs = 1_798_290_000_000L,
            ),
            liveViewFps = 28.4f,
            contents = contents,
            noThumbnailContentIds = setOf(1004L, 2003L),
            exportedContentIds = exportedIds,
            exportState = exportState,
        )
    }

    CardPickTheme {
        RemoteTransferContent(
            uiState = uiState,
            errorBanner = null,
            onBack = {},
            onConnect = {},
            onDisconnect = {},
            onDismissErrorBanner = {},
            onToggleLiveViewPaused = {},
            onTriggerShutter = {},
            onRefreshCatalog = {},
            onCancelExport = {},
            onClearExportState = {},
            getCachedThumbnail = { null },
            onRequestThumbnail = {},
            onOpenFullscreenPreview = {},
            getCachedPreview = { null },
            onCloseFullscreenPreview = {},
            onExportPrimaryJpeg = {},
            hasCachedHdPreview = {
                scenario == MonitorRedesignScenario.STATE2_PHOTO_ZOOM_EXPORTED_HD &&
                    it.contentId in exportedIds
            },
            initialMonitorMode = mode,
            previewActiveIndex = activeIdx,
            previewLiveViewBitmap = liveViewBitmap,
            previewThumbnailBitmap = { thumbBitmaps[it.contentId] },
            previewFullscreenBitmap = { thumbBitmaps[it.contentId] },
        )
    }
}

enum class RemoteOverlayScenario {
    READY_TO_EXPORT,
    EXPORTING_PROGRESS,
    RAW_ONLY_DISABLED,
}

class RemoteOverlayScenarioProvider : PreviewParameterProvider<RemoteOverlayScenario> {
    override val values: Sequence<RemoteOverlayScenario> = RemoteOverlayScenario.entries.asSequence()
}

/**
 * 4. 新增界面 · 全屏大图预览叠层（可导出 JPG / 导出进度条 / 仅 RAW 禁用导出）
 */
@Preview(name = "联机监看·全屏预览", showSystemUi = true, device = "id:pixel_8")
@Composable
fun RemoteTransferFullscreenOverlayPreview(
    @PreviewParameter(RemoteOverlayScenarioProvider::class) scenario: RemoteOverlayScenario,
) {
    val contents = remember { sampleRemoteContents() }
    val previewItem = when (scenario) {
        RemoteOverlayScenario.READY_TO_EXPORT -> contents[0]
        RemoteOverlayScenario.EXPORTING_PROGRESS -> contents[1]
        RemoteOverlayScenario.RAW_ONLY_DISABLED -> contents[2]
    }
    val previewBitmap = remember(scenario) {
        createSampleLandscapeBitmap(600, 400, paletteIndex = scenario.ordinal + 1, sunXFrac = 0.56f)
    }
    val exportState = when (scenario) {
        RemoteOverlayScenario.EXPORTING_PROGRESS -> RemoteExportUiState.Exporting(
            contentId = previewItem.contentId,
            fileName = "DSC02223.JPG",
            bytesDownloaded = 6_420_000L,
            totalBytes = 9_210_000L,
        )

        else -> RemoteExportUiState.Idle
    }
    val uiState = RemoteTransferUiState(
        detectedDevice = SampleSonyDevice,
        sessionState = RemoteSessionState.Ready(
            device = SampleSonyDevice,
            modelName = "ILCE-7C",
            firmwareVersion = "2.00",
        ),
        contents = contents,
        fullscreenPreviewItem = previewItem,
        exportState = exportState,
    )

    CardPickTheme {
        RemoteTransferContent(
            uiState = uiState,
            errorBanner = null,
            onBack = {},
            onConnect = {},
            onDisconnect = {},
            onDismissErrorBanner = {},
            onToggleLiveViewPaused = {},
            onTriggerShutter = {},
            onRefreshCatalog = {},
            onCancelExport = {},
            onClearExportState = {},
            getCachedThumbnail = { null },
            onRequestThumbnail = {},
            onOpenFullscreenPreview = {},
            getCachedPreview = { null },
            onCloseFullscreenPreview = {},
            onExportPrimaryJpeg = {},
            previewFullscreenBitmap = { previewBitmap },
        )
    }
}

enum class BottomDockRemoteScenario {
    DETACHED_BASELINE,
    ATTACHED_SPLIT_BUBBLE,
    CONNECTING_ORBITAL_RING,
    ERROR_CENTERED_DIALOG,
}

class BottomDockRemoteScenarioProvider : PreviewParameterProvider<BottomDockRemoteScenario> {
    override val values: Sequence<BottomDockRemoteScenario> = BottomDockRemoteScenario.entries.asSequence()
}

private fun sampleMainPhotosForDockPreview(): List<SdPhoto> {
    val now = 1_798_290_000_000L
    return List(6) { idx ->
        SdPhoto(
            uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC0222${6 - idx}.JPG"),
            name = "DSC0222${6 - idx}.JPG",
            sizeBytes = 12_400_000L,
            lastModified = now - idx * 3_600_000L,
            imported = idx == 0,
            rating = if (idx == 0) 5 else 0,
            flag = if (idx == 0) PhotoFlag.PICKED else PhotoFlag.NONE,
        )
    }
}

/**
 * 5. 新入口 · 底部三连胶囊向左分裂出圆形相机气泡（未插相机 / 分裂闪烁态 / 连接中变速粒子环 / 居中错误弹窗）
 */
@Preview(name = "底部入口·浅色", showSystemUi = true, device = "id:pixel_8")
@Preview(
    name = "底部入口·深色",
    showSystemUi = true,
    device = "id:pixel_8",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun BottomDockRemoteBubblePreview(
    @PreviewParameter(BottomDockRemoteScenarioProvider::class) scenario: BottomDockRemoteScenario,
) {
    val photos = remember { sampleMainPhotosForDockPreview() }
    val state = remember(photos) {
        CardPickUiState(
            hasAllFilesAccess = true,
            autoDir = File("/storage/1234-5678/DCIM"),
            folderName = "SD 卡 · DCIM",
            allPhotos = photos,
            settings = AppSettings(enableRatingTools = true),
        )
    }
    val errorBanner = if (scenario == BottomDockRemoteScenario.ERROR_CENTERED_DIALOG) {
        RemoteErrorGuide.buildBanner(
            kind = RemoteErrorKind.MODE2_NOT_ENABLED,
            codeHex = "0x8219",
        )
    } else {
        null
    }

    CardPickTheme {
        CardPickMainContent(
            state = state,
            remoteCameraDetected = scenario != BottomDockRemoteScenario.DETACHED_BASELINE,
            isRemoteCameraConnecting = scenario == BottomDockRemoteScenario.CONNECTING_ORBITAL_RING,
            remoteErrorDialogBanner = errorBanner,
            remotePreviewRingProgress = if (scenario == BottomDockRemoteScenario.CONNECTING_ORBITAL_RING) 0.38f else null,
            remotePreviewEntryFlashAlpha = if (scenario == BottomDockRemoteScenario.ATTACHED_SPLIT_BUBBLE) 0.72f else 0f,
        )
    }
}
