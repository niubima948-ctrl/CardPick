package com.cardpick.app.ui

import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.cardpick.app.CardPickTheme
import com.cardpick.app.data.A7cModVersionComparison
import com.cardpick.app.data.A7cPluginCardSnapshot
import com.cardpick.app.data.A7cPluginUpdateParser
import com.cardpick.app.data.A7cRemoteAsset
import com.cardpick.app.data.A7cRemoteRelease
import com.cardpick.app.data.AppSettings
import com.cardpick.app.data.PhotoFlag
import com.cardpick.app.data.PluginAccessChannel
import com.cardpick.app.data.PluginCardConnectionStatus
import com.cardpick.app.data.PluginFileEntry
import com.cardpick.app.data.RelatedFile
import com.cardpick.app.data.SdPhoto
import kotlinx.coroutines.flow.MutableSharedFlow
import java.io.File
import kotlin.math.abs

private data class SamplePalette(
    val skyTop: Color,
    val skyBottom: Color,
    val sunColor: Color,
    val farMountain: Color,
    val nearMountain: Color
)

private val SamplePalettes = listOf(
    SamplePalette(
        skyTop = Color(0xFF1F3B63),
        skyBottom = Color(0xFFE58F65),
        sunColor = Color(0xFFFFD88A),
        farMountain = Color(0xFF473A5A),
        nearMountain = Color(0xFF211C2D)
    ),
    SamplePalette(
        skyTop = Color(0xFF0E2A38),
        skyBottom = Color(0xFF4CA6A8),
        sunColor = Color(0xFFEAF7CF),
        farMountain = Color(0xFF224F5E),
        nearMountain = Color(0xFF112A34)
    ),
    SamplePalette(
        skyTop = Color(0xFF3E2448),
        skyBottom = Color(0xFFD96B78),
        sunColor = Color(0xFFFFC285),
        farMountain = Color(0xFF563457),
        nearMountain = Color(0xFF26162B)
    ),
    SamplePalette(
        skyTop = Color(0xFF1E3C2F),
        skyBottom = Color(0xFF9AC2A0),
        sunColor = Color(0xFFF6F2D4),
        farMountain = Color(0xFF335B4A),
        nearMountain = Color(0xFF172C24)
    ),
    SamplePalette(
        skyTop = Color(0xFF233252),
        skyBottom = Color(0xFF83A8D6),
        sunColor = Color(0xFFFFF1D0),
        farMountain = Color(0xFF3E557B),
        nearMountain = Color(0xFF1D2940)
    ),
    SamplePalette(
        skyTop = Color(0xFF4A2511),
        skyBottom = Color(0xFFE8A45C),
        sunColor = Color(0xFFFFE7A3),
        farMountain = Color(0xFF6B3E26),
        nearMountain = Color(0xFF2E1A11)
    )
)

@Composable
internal fun PreviewSamplePhotoArt(
    photo: SdPhoto,
    modifier: Modifier = Modifier
) {
    val idx = abs(photo.name.hashCode()) % SamplePalettes.size
    val palette = SamplePalettes[idx]
    val sunXFrac = 0.25f + (abs(photo.name.hashCode() / 7) % 50) / 100f

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(palette.skyTop, palette.skyBottom)
            )
        )

        val sunCenter = Offset(w * sunXFrac, h * 0.42f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    palette.sunColor.copy(alpha = 0.85f),
                    palette.sunColor.copy(alpha = 0.22f),
                    Color.Transparent
                ),
                center = sunCenter,
                radius = w * 0.34f
            ),
            radius = w * 0.34f,
            center = sunCenter
        )

        drawCircle(
            color = palette.sunColor,
            radius = w * 0.065f,
            center = sunCenter
        )

        val farRidge = Path().apply {
            moveTo(0f, h * 0.72f)
            lineTo(w * 0.22f, h * 0.56f)
            lineTo(w * 0.48f, h * 0.66f)
            lineTo(w * 0.76f, h * 0.50f)
            lineTo(w, h * 0.63f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(path = farRidge, color = palette.farMountain)

        val nearRidge = Path().apply {
            moveTo(0f, h * 0.84f)
            lineTo(w * 0.32f, h * 0.67f)
            lineTo(w * 0.62f, h * 0.78f)
            lineTo(w * 0.88f, h * 0.64f)
            lineTo(w, h * 0.74f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }
        drawPath(path = nearRidge, color = palette.nearMountain)
    }
}

private fun samplePreviewPhotos(): List<SdPhoto> {
    val now = System.currentTimeMillis()
    val dayMs = 24L * 60L * 60L * 1000L
    return listOf(
        SdPhoto(
            uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC04218.JPG"),
            name = "DSC04218.JPG",
            sizeBytes = 14_820_000L,
            lastModified = now - 3_600_000L,
            imported = false,
            relatedFiles = listOf(
                RelatedFile(
                    uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC04218.ARW"),
                    name = "DSC04218.ARW",
                    sizeBytes = 28_400_000L,
                    isRaw = true
                )
            ),
            rating = 5,
            flag = PhotoFlag.PICKED
        ),
        SdPhoto(
            uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC04217.JPG"),
            name = "DSC04217.JPG",
            sizeBytes = 13_240_000L,
            lastModified = now - 5_400_000L,
            imported = true,
            rating = 4,
            flag = PhotoFlag.PICKED
        ),
        SdPhoto(
            uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC04216.JPG"),
            name = "DSC04216.JPG",
            sizeBytes = 11_900_000L,
            lastModified = now - 7_200_000L,
            imported = false,
            rating = 0,
            flag = PhotoFlag.NONE
        ),
        SdPhoto(
            uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC04215.JPG"),
            name = "DSC04215.JPG",
            sizeBytes = 10_600_000L,
            lastModified = now - 9_000_000L,
            imported = false,
            rating = 2,
            flag = PhotoFlag.REJECTED
        ),
        SdPhoto(
            uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC04214.JPG"),
            name = "DSC04214.JPG",
            sizeBytes = 15_120_000L,
            lastModified = now - 10_800_000L,
            imported = false,
            rating = 3,
            flag = PhotoFlag.NONE
        ),
        SdPhoto(
            uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC04213.JPG"),
            name = "DSC04213.JPG",
            sizeBytes = 12_450_000L,
            lastModified = now - dayMs - 3_600_000L,
            imported = true,
            rating = 5,
            flag = PhotoFlag.PICKED
        ),
        SdPhoto(
            uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC04212.JPG"),
            name = "DSC04212.JPG",
            sizeBytes = 13_880_000L,
            lastModified = now - dayMs - 7_200_000L,
            imported = false,
            rating = 3,
            flag = PhotoFlag.NONE
        ),
        SdPhoto(
            uri = Uri.parse("file:///sdcard/DCIM/100MSDCF/DSC04211.JPG"),
            name = "DSC04211.JPG",
            sizeBytes = 11_760_000L,
            lastModified = now - dayMs - 10_800_000L,
            imported = false,
            rating = 0,
            flag = PhotoFlag.NONE
        )
    )
}

@Preview(
    name = "主选片页",
    showSystemUi = true,
    device = "id:pixel_8"
)
@Composable
fun MainGridScreenPreview() {
    val photos = remember { samplePreviewPhotos() }
    val state = remember(photos) {
        CardPickUiState(
            hasAllFilesAccess = true,
            autoDir = File("/storage/1234-5678/DCIM"),
            folderName = "SD 卡 · DCIM",
            allPhotos = photos,
            selectedKeys = setOf(photos[0].key, photos[4].key),
            settings = AppSettings(enableRatingTools = true)
        )
    }

    CardPickTheme {
        CardPickMainContent(state = state)
    }
}

private class FullScreenBottomModeProvider : PreviewParameterProvider<Boolean> {
    override val values: Sequence<Boolean> = sequenceOf(false, true)
}

@Preview(
    name = "全屏看图与评价底栏",
    showSystemUi = true,
    device = "id:pixel_8"
)
@Composable
fun FullScreenPreviewOverlayPreview(
    @PreviewParameter(FullScreenBottomModeProvider::class) ratingExpanded: Boolean
) {
    val photos = remember { samplePreviewPhotos() }
    val navFlow = remember { MutableSharedFlow<Int>() }

    CardPickTheme {
        FullScreenPreviewOverlay(
            photos = photos,
            initialIndex = 0,
            rootSize = IntSize(1080, 2400),
            lookupPhotoBounds = { null },
            lookupPhotoAspect = { 3f / 2f },
            onUpdatePhotoAspect = { _, _ -> },
            onHiddenGridPhotoChanged = {},
            selectedKeys = setOf(photos[0].key),
            isImporting = false,
            isDeleting = false,
            autoLoadOriginal = true,
            rotateLandscapeInPortrait = false,
            enableRatingTools = true,
            volumeNavigateEvents = navFlow,
            onToggleRotateLandscape = {},
            onSetRating = { _, _ -> },
            onToggleFlag = { _, _ -> },
            onToggleSelect = {},
            onImportSingle = { _, _ -> },
            onDeleteSingle = {},
            onShowMessage = {},
            onClose = {},
            initialRatingBarExpanded = ratingExpanded,
            initialOriginalReady = !ratingExpanded
        )
    }
}

@Preview(
    name = "插件页 · 实验性插件卡片",
    showSystemUi = true,
    device = "id:pixel_8",
    locale = "zh-rCN"
)
@Composable
fun PluginExperimentalModsPreview() {
    val openGateSpec = remember { A7cPluginUpdateParser.KNOWN_EXPERIMENTAL_MODS.first { it.id == "open_gate_32" } }
    val snapshot = remember {
        A7cPluginCardSnapshot(
            connectionStatus = PluginCardConnectionStatus.PLUGIN_CARD,
            channel = PluginAccessChannel.USB_DIRECT,
            volumeLabel = "SONY_A7C",
            modFiles = listOf(
                PluginFileEntry("OpenGate32.mod", 7_036L, 0L, sha256 = openGateSpec.defaultSha256Zh),
                PluginFileEntry("AspectCrop.mod", 30_003L, 0L, sha256 = "a".repeat(64)),
                PluginFileEntry("FocusBracket.mod", 35_738L, 0L, sha256 = "b".repeat(64)),
                PluginFileEntry("GalleryTouch.mod", 14_196L, 0L, sha256 = "c".repeat(64)),
                PluginFileEntry("HistLevel.mod", 4_403L, 0L, sha256 = "d".repeat(64)),
                PluginFileEntry("RecTally.mod", 6_144L, 0L, sha256 = "e".repeat(64)),
                PluginFileEntry("NativeT.mod", 16_864L, 0L, sha256 = "0".repeat(64))
            )
        )
    }
    val release = remember {
        A7cRemoteRelease(
            tagName = "v1.2.0",
            title = "Sony α7C FW 2.00 SD-Boot v1.2.0 (录制红框 / 直方图水平仪 / 回放双指缩放 / AspectCrop v1.3)",
            coreModsAsset = A7cRemoteAsset(
                name = "a7c-open-plugin-v1.2.0-sd-boot.zip",
                downloadUrl = "https://github.com/waisiwei17/sony-a7c-open-plugin/releases/download/v1.2.0/a7c-open-plugin-v1.2.0-sd-boot.zip",
                sha256 = "6db56204ce8901961a6a4c124d9695c4a0f7f5b734590cd1343878253a38f6be"
            ),
            sourceLabel = A7cPluginUpdateParser.OFFICIAL_GITHUB_SOURCE_LABEL,
            checksumSourceLabel = A7cPluginUpdateParser.OFFICIAL_GITHUB_SOURCE_LABEL,
            isChecksumFromOfficialGitHub = true,
            isSdBootPreloaded = true,
            sdBootDownloadSourceLabel = "国内加速 (gh-proxy.org)"
        )
    }
    val comparison = remember {
        A7cModVersionComparison(
            targetModNames = listOf("AspectCrop.mod", "FocusBracket.mod", "GalleryTouch.mod", "HistLevel.mod", "RecTally.mod"),
            modulesToUpdate = emptyList(),
            upToDateModules = listOf("AspectCrop.mod", "FocusBracket.mod", "GalleryTouch.mod", "HistLevel.mod", "RecTally.mod"),
            obsoleteExtraMods = emptyList(),
            optionalSoftSkinOnCard = false,
            isUpToDate = true
        )
    }

    CardPickTheme {
        PluginToolboxScreen(
            snapshot = snapshot,
            hasAllFilesAccess = true,
            isDirectDriveEnabled = true,
            isLoading = false,
            isBusy = false,
            busyLabel = "",
            remoteRelease = release,
            isCheckingUpdate = false,
            updateError = null,
            localRecordedTag = "v1.2.0",
            backupMeta = null,
            isChecksumMirrorConfirmed = true,
            modComparison = comparison,
            pendingUpdatePlan = null,
            assetLibraryScan = null,
            isLoadingAssetLibrary = false,
            topPadding = 28.dp,
            initialPluginTab = 2,
            onRequestAllFilesAccess = {},
            onPickDirectory = {},
            onRefresh = {},
            onToggleSafeMode = {},
            onCreateMissingDirs = {},
            onResolvePickedFileName = { null },
            onCheckUpdate = {},
            onConfirmMirrorChecksum = {},
            onInstallRemoteUpdate = {},
            onConfirmPluginUpdatePlan = {},
            onDismissPluginUpdatePlan = {},
            onRollbackMods = {},
            onInstallOnlineZvcPack = {},
            onUninstallOnlineZvcPack = {},
            onLoadAssetLibrary = {},
            onBindAssetLibraryTree = { _, _ -> },
            onResetAssetLibraryToDefault = {},
            onImportAssetLibraryItems = { _, _, _ -> },
            onImportBinsBatch = { _, _, _ -> },
            onImportMod = { _, _, _ -> },
            onDeleteMod = {},
            onImportBin = { _, _, _, _ -> },
            onRenameBin = { _, _, _ -> },
            onDeleteBin = { _, _ -> },
            onShowMessage = {}
        )
    }
}

@Preview(
    name = "实验性插件必读说明弹窗",
    showSystemUi = true,
    device = "id:pixel_8",
    locale = "zh-rCN"
)
@Composable
fun ExperimentalModNoticeSheetPreview() {
    val openGateSpec = remember { A7cPluginUpdateParser.KNOWN_EXPERIMENTAL_MODS.first { it.id == "open_gate_32" } }
    val notice = remember {
        A7cPluginUpdateParser.buildFallbackExperimentalNotice(openGateSpec, preferEnglish = false).copy(
            isFromOnlineReadme = true,
            isNoticeFromOfficialGitHub = true,
            noticeSourceLabel = A7cPluginUpdateParser.OFFICIAL_GITHUB_SOURCE_LABEL
        )
    }
    CardPickTheme {
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier.fillMaxSize()
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.padding(top = 48.dp)
            ) {
                ExperimentalModNoticeSheetContent(
                    notice = notice,
                    isLoadingNotice = false,
                    isInstalled = false,
                    isInstalledLatest = false,
                    isBusy = false,
                    onConfirmInstall = {},
                    modifier = Modifier.padding(top = 20.dp)
                )
            }
        }
    }
}
