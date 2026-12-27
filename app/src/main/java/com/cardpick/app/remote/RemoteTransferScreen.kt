package com.cardpick.app.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ImageNotSupported
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Basic, clean Material 3 screen for Phase 1 USB Remote Transfer (Mode 2).
 * Complex M3 Expressive motion and bilingual string polish are intentionally deferred
 * to post-PR UI refinement per CardPick Issue #1.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteTransferScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RemoteTransferViewModel = viewModel(
        factory = RemoteTransferViewModel.factory(LocalContext.current),
    ),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    DisposableEffect(viewModel) {
        viewModel.startDiscovery()
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                viewModel.onExitScreen()
            }
        }
    }

    BackHandler(enabled = uiState.fullscreenPreviewItem != null) {
        viewModel.closeFullscreenPreview()
    }

    val errorBanner = uiState.errorBanner ?: (uiState.sessionState as? RemoteSessionState.Error)?.let { err ->
        RemoteErrorGuide.buildBanner(err.kind, err.codeHex, err.message)
    }

    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "USB 联机监看（实验）",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                viewModel.onExitScreen()
                                onBack()
                            },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = innerPadding.calculateTopPadding() + 12.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "connection_card", span = { GridItemSpan(maxLineSpan) }) {
                    ConnectionStatusCard(
                        detectedDevice = uiState.detectedDevice,
                        sessionState = uiState.sessionState,
                        onConnect = viewModel::connect,
                        onDisconnect = viewModel::disconnect,
                    )
                }

                if (errorBanner != null) {
                    item(key = "error_banner", span = { GridItemSpan(maxLineSpan) }) {
                        ErrorGuidanceBanner(
                            banner = errorBanner,
                            onDismiss = viewModel::dismissErrorBanner,
                        )
                    }
                }

                if (uiState.sessionState is RemoteSessionState.Ready) {
                    item(key = "live_view_panel", span = { GridItemSpan(maxLineSpan) }) {
                        LiveViewControlCard(
                            frame = uiState.liveViewFrame,
                            fps = uiState.liveViewFps,
                            isPaused = uiState.isLiveViewPaused,
                            isTriggeringShutter = uiState.isTriggeringShutter,
                            statusMessage = uiState.statusMessage,
                            onTogglePause = viewModel::toggleLiveViewPaused,
                            onTriggerShutter = viewModel::triggerShutter,
                            onRefreshCatalog = viewModel::refreshContents,
                        )
                    }
                }

                if (uiState.exportState !is RemoteExportUiState.Idle) {
                    item(key = "export_card", span = { GridItemSpan(maxLineSpan) }) {
                        ExportStatusCard(
                            exportState = uiState.exportState,
                            onCancel = viewModel::cancelExport,
                            onDismiss = viewModel::clearExportState,
                        )
                    }
                }

                if (uiState.sessionState is RemoteSessionState.Ready) {
                    item(key = "catalog_header", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 4.dp),
                        ) {
                            Text(
                                text = "存储卡照片 (${uiState.contents.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            if (uiState.isLoadingContents) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    if (uiState.contents.isEmpty() && !uiState.isLoadingContents) {
                        item(key = "catalog_empty", span = { GridItemSpan(maxLineSpan) }) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "暂无可显示的照片或视频，可点击「刷新目录」重试。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    } else {
                        items(
                            items = uiState.contents,
                            key = { it.contentId },
                        ) { item ->
                            val cachedBytes = remember(item.contentId, uiState.thumbnailCacheVersion) {
                                viewModel.getCachedThumbnail(item)
                            }
                            LaunchedEffect(item.contentId) {
                                viewModel.requestThumbnail(item)
                            }
                            RemoteThumbnailTile(
                                item = item,
                                thumbnailBytes = cachedBytes,
                                hasNoThumbnail = item.contentId in uiState.noThumbnailContentIds,
                                isExported = item.contentId in uiState.exportedContentIds,
                                onClick = { viewModel.openFullscreenPreview(item) },
                            )
                        }
                    }
                }
            }
        }

        val previewItem = uiState.fullscreenPreviewItem
        if (previewItem != null) {
            val previewBytes = remember(previewItem.contentId, uiState.previewCacheVersion) {
                viewModel.getCachedPreview(previewItem)
            }
            val thumbFallback = remember(previewItem.contentId, uiState.thumbnailCacheVersion) {
                viewModel.getCachedThumbnail(previewItem)
            }
            FullscreenPreviewOverlay(
                item = previewItem,
                previewBytes = previewBytes ?: thumbFallback,
                isLoadingPreview = uiState.isLoadingFullscreenPreview && previewBytes == null,
                exportState = uiState.exportState,
                onClose = viewModel::closeFullscreenPreview,
                onExportJpeg = { viewModel.exportPrimaryJpeg(previewItem) },
                onCancelExport = viewModel::cancelExport,
            )
        }
    }
}

@Composable
private fun ConnectionStatusCard(
    detectedDevice: RemoteCameraDevice?,
    sessionState: RemoteSessionState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Usb,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = detectedDevice?.displayName ?: "未检测到 Sony 相机",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val detailText = if (detectedDevice != null) {
                        val vid = String.format(Locale.US, "0x%04X", detectedDevice.vendorId and 0xFFFF)
                        val pid = String.format(Locale.US, "0x%04X", detectedDevice.productId and 0xFFFF)
                        "VID $vid · PID $pid"
                    } else {
                        "请使用 C-to-C 线连接 Sony α7C（仅在点击连接后请求授权）"
                    }
                    Text(
                        text = detailText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val stateText = when (sessionState) {
                RemoteSessionState.Idle -> "状态：未连接"
                is RemoteSessionState.Connecting -> "状态：${sessionState.stage.ifBlank { "连接中…" }}"
                is RemoteSessionState.Ready -> {
                    val model = sessionState.modelName.ifBlank { "ILCE-7C" }
                    val fw = sessionState.firmwareVersion.takeIf { it.isNotBlank() }?.let { " (FW $it)" }.orEmpty()
                    "状态：已连接 $model$fw"
                }
                is RemoteSessionState.Error -> {
                    val code = sessionState.codeHex?.let { " [$it]" }.orEmpty()
                    "状态：连接异常$code"
                }
            }
            Text(
                text = stateText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Text(
                text = "提示：请在相机「电脑遥控功能 → 静态影像保存目的地」设为「仅限相机」，避免联机拍照卡在机内缓冲。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (sessionState) {
                    is RemoteSessionState.Ready -> {
                        OutlinedButton(onClick = onDisconnect) {
                            Text("断开连接")
                        }
                    }

                    is RemoteSessionState.Connecting -> {
                        Button(onClick = {}, enabled = false) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("连接中…")
                        }
                        TextButton(onClick = onDisconnect) {
                            Text("取消")
                        }
                    }

                    else -> {
                        Button(
                            onClick = onConnect,
                            enabled = detectedDevice != null,
                        ) {
                            Text("连接相机")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorGuidanceBanner(
    banner: RemoteErrorBanner,
    onDismiss: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = banner.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (!banner.codeHex.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = banner.codeHex,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Text(
                text = banner.guidance,
                style = MaterialTheme.typography.bodySmall,
            )
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = "知道了",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveViewControlCard(
    frame: RemoteLiveViewFrame?,
    fps: Float,
    isPaused: Boolean,
    isTriggeringShutter: Boolean,
    statusMessage: String?,
    onTogglePause: () -> Unit,
    onTriggerShutter: () -> Unit,
    onRefreshCatalog: () -> Unit,
) {
    var bitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    val frameBytes = frame?.jpegBytes

    LaunchedEffect(frameBytes) {
        if (frameBytes == null || frameBytes.isEmpty()) {
            bitmap = null
        } else {
            val decoded = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(frameBytes, 0, frameBytes.size)?.asImageBitmap()
            }
            if (decoded != null) {
                bitmap = decoded
            }
        }
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 2f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
            ) {
                val activeBitmap = bitmap
                if (activeBitmap != null) {
                    Image(
                        bitmap = activeBitmap,
                        contentDescription = "实时监看画面",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = if (isPaused) "监看已暂停" else "等待实时监看画面…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }

                val overlayText = when {
                    isPaused -> "监看已暂停"
                    frame != null -> {
                        val res = if (frame.width > 0 && frame.height > 0) {
                            "${frame.width}×${frame.height}"
                        } else {
                            "Live View"
                        }
                        String.format(Locale.US, "%s · %.1f FPS", res, fps)
                    }
                    else -> "等待帧数据"
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                ) {
                    Text(
                        text = overlayText,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onTriggerShutter,
                    enabled = !isTriggeringShutter,
                    modifier = Modifier.weight(1f),
                ) {
                    if (isTriggeringShutter) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("拍照")
                }

                FilledTonalButton(onClick = onTogglePause) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPaused) "恢复" else "暂停")
                }

                FilledTonalButton(onClick = onRefreshCatalog) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("刷新")
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ExportStatusCard(
    exportState: RemoteExportUiState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val containerColor = when (exportState) {
        is RemoteExportUiState.Failed -> MaterialTheme.colorScheme.errorContainer
        is RemoteExportUiState.Success -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when (exportState) {
        is RemoteExportUiState.Failed -> MaterialTheme.colorScheme.onErrorContainer
        is RemoteExportUiState.Success -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            when (exportState) {
                RemoteExportUiState.Idle -> Unit
                is RemoteExportUiState.Exporting -> {
                    val progress = if (exportState.totalBytes > 0L) {
                        (exportState.bytesDownloaded.toFloat() / exportState.totalBytes.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "正在导出 ${exportState.fileName}",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onCancel) {
                            Text("取消")
                        }
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "${formatByteSize(exportState.bytesDownloaded)} / ${formatByteSize(exportState.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                is RemoteExportUiState.Success -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "已导出 ${exportState.fileName}（${formatByteSize(exportState.bytesWritten)}）",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismiss) {
                            Text("关闭")
                        }
                    }
                }

                is RemoteExportUiState.Failed -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "导出失败：${exportState.fileName} — ${exportState.banner.guidance}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismiss) {
                            Text("关闭")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteThumbnailTile(
    item: RemoteContentItem,
    thumbnailBytes: ByteArray?,
    hasNoThumbnail: Boolean,
    isExported: Boolean,
    onClick: () -> Unit,
) {
    var bitmap by remember(item.contentId) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(thumbnailBytes) {
        bitmap = if (thumbnailBytes == null || thumbnailBytes.isEmpty()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(thumbnailBytes, 0, thumbnailBytes.size)?.asImageBitmap()
            }
        }
    }

    val badgeLabel = when {
        item.primaryRaw != null && item.primaryJpeg != null -> "RAW+JPG"
        item.primaryRaw != null -> "RAW"
        item.primaryVideo != null -> "MP4"
        item.primaryJpeg != null -> "JPG"
        else -> ""
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
    ) {
        val activeBitmap = bitmap
        when {
            activeBitmap != null -> {
                Image(
                    bitmap = activeBitmap,
                    contentDescription = item.displayFile?.fileName ?: "缩略图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            hasNoThumbnail -> {
                Icon(
                    imageVector = if (item.primaryVideo != null) {
                        Icons.Rounded.Videocam
                    } else {
                        Icons.Rounded.ImageNotSupported
                    },
                    contentDescription = "无缩略图",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            else -> {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (badgeLabel.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp),
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }

        if (isExported) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "已导出",
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(18.dp),
            )
        }
    }
}

@Composable
private fun FullscreenPreviewOverlay(
    item: RemoteContentItem,
    previewBytes: ByteArray?,
    isLoadingPreview: Boolean,
    exportState: RemoteExportUiState,
    onClose: () -> Unit,
    onExportJpeg: () -> Unit,
    onCancelExport: () -> Unit,
) {
    var bitmap by remember(item.contentId) { mutableStateOf<ImageBitmap?>(null) }
    var scale by remember(item.contentId) { mutableFloatStateOf(1f) }
    var offset by remember(item.contentId) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(previewBytes) {
        if (previewBytes != null && previewBytes.isNotEmpty()) {
            val decoded = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(previewBytes, 0, previewBytes.size)?.asImageBitmap()
            }
            if (decoded != null) {
                bitmap = decoded
            }
        }
    }

    val targetFile = item.primaryJpeg ?: item.displayFile
    val exportingThis = (exportState as? RemoteExportUiState.Exporting)
        ?.takeIf { it.contentId == item.contentId }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(item.contentId) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        },
                    )
                }
                .pointerInput(item.contentId) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 5f)
                        scale = nextScale
                        offset = if (nextScale > 1.01f) {
                            offset + pan
                        } else {
                            Offset.Zero
                        }
                    }
                },
        ) {
            val activeBitmap = bitmap
            if (activeBitmap != null) {
                Image(
                    bitmap = activeBitmap,
                    contentDescription = targetFile?.fileName ?: "预览图",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            } else if (!isLoadingPreview) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.ImageNotSupported,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "暂无预览图",
                        color = Color.White.copy(alpha = 0.7f),
                    )
                }
            }

            if (isLoadingPreview) {
                CircularProgressIndicator(color = Color.White)
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.56f))
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "关闭预览",
                    tint = Color.White,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = targetFile?.fileName ?: "预览",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (targetFile != null) {
                    Text(
                        text = formatByteSize(targetFile.sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                    )
                }
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.64f))
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            if (exportingThis != null) {
                val progress = if (exportingThis.totalBytes > 0L) {
                    (exportingThis.bytesDownloaded.toFloat() / exportingThis.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "导出中：${formatByteSize(exportingThis.bytesDownloaded)} / ${formatByteSize(exportingThis.totalBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCancelExport) {
                        Text("取消", color = Color.White)
                    }
                }
            } else {
                Button(
                    onClick = onExportJpeg,
                    enabled = item.primaryJpeg != null && exportState !is RemoteExportUiState.Exporting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (item.primaryJpeg != null) "导出 JPG 至相册" else "仅支持导出 JPG",
                    )
                }
            }
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
