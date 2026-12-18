package com.cardpick.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cardpick.app.data.AppSettings
import com.cardpick.app.data.AppThemeMode
import com.cardpick.app.data.BurstDetectionMode
import com.cardpick.app.data.FocusPointDisplayMode
import com.cardpick.app.data.OtgHealthLevel
import com.cardpick.app.data.OtgHealthMode
import com.cardpick.app.data.OtgHealthRecord
import com.cardpick.app.data.PortraitWeightPreset
import com.cardpick.app.data.UsbDirectWriteMode
import com.cardpick.app.data.UsbProbeMode
import com.cardpick.app.data.VolumeKeyAction
import java.util.Locale

private val SettingsEaseOut = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val SettingsEaseIn = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    folderName: String,
    hasSource: Boolean,
    isUsbDirectActive: Boolean = false,
    isSyncingXmp: Boolean = false,
    unsyncedXmpCount: Int = 0,
    stagedDeleteCount: Int = 0,
    pendingCommitSummary: String = "",
    hasAllFilesAccess: Boolean,
    cacheSizeBytes: Long,
    onRefreshCacheSize: () -> Unit,
    onClearCache: () -> Unit,
    onSyncRatingsToCardXmp: () -> Unit = {},
    onPickDirectory: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onUpdateSettings: (AppSettings) -> Unit,
    isRunningDiagnostics: Boolean = false,
    diagProgress: String = "",
    diagReport: String = "",
    onRunDiagnostics: () -> Unit = {},
    onRunUsbRawProbe: (UsbProbeMode) -> Unit = {},
    onCancelDiagnostics: () -> Unit = {},
    otgHealthState: OtgHealthUiState = OtgHealthUiState.Idle,
    lastOtgHealthRecord: OtgHealthRecord? = null,
    onRunOtgHealthCheck: (OtgHealthMode) -> Unit = {},
    onCancelOtgHealthCheck: () -> Unit = {},
    onResetOtgHealthState: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onClose: () -> Unit
) {
    LaunchedEffect(Unit) {
        onRefreshCacheSize()
    }

    var showThemeDialog by remember { mutableStateOf(false) }
    var showUsbWriteModeDialog by remember { mutableStateOf(false) }
    var showMirrorDialog by remember { mutableStateOf(false) }
    var showFocusPointDialog by remember { mutableStateOf(false) }
    var showBurstModeDialog by remember { mutableStateOf(false) }
    var showBurstWeightsDialog by remember { mutableStateOf(false) }
    var showDiagDialog by remember { mutableStateOf(false) }
    var showUsbProbeDialog by remember { mutableStateOf(false) }
    var showOtgHealthSheet by remember { mutableStateOf(false) }
    var developerDiagUnlocked by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }
    var lastVersionTapMs by remember { mutableLongStateOf(0L) }

    val clipboardManager = LocalClipboardManager.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeTopAppBar(
                title = {
                    Text(
                        text = "设置",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                scrollBehavior = scrollBehavior
            )
        },
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 4.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "section_storage") {
                SettingsSection(title = "存储与连接") {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Usb,
                        title = "USB 直连",
                        subtitle = if (isUsbDirectActive) {
                            "已连接 · 正在直读"
                        } else {
                            "系统读卡异常时开启，防掉盘"
                        },
                        checked = settings.enableUsbDirectDrive,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(enableUsbDirectDrive = it))
                        }
                    )
                    AnimatedVisibility(
                        visible = settings.enableUsbDirectDrive || developerDiagUnlocked,
                        enter = expandVertically(tween(240, easing = SettingsEaseOut)) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(180, easing = SettingsEaseIn)) + fadeOut(tween(140))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsCardDivider()
                            SettingsActionRow(
                                icon = Icons.Rounded.Tune,
                                title = "直连写入模式",
                                subtitle = settings.usbDirectWriteMode.label,
                                onClick = { showUsbWriteModeDialog = true }
                            )
                        }
                    }
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Speed,
                        title = "检测读卡稳定性",
                        subtitle = lastOtgHealthRecord?.formatSummary() ?: "检测系统读卡是否需要直连",
                        isLoading = otgHealthState is OtgHealthUiState.Running,
                        onClick = { showOtgHealthSheet = true }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = "照片目录",
                        subtitle = if (hasSource && folderName.isNotBlank()) {
                            "当前：$folderName"
                        } else {
                            "选择 SD 卡或本机文件夹"
                        },
                        onClick = {
                            onClose()
                            onPickDirectory()
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.SdCard,
                        title = "全部文件权限",
                        subtitle = if (hasAllFilesAccess) {
                            "已授权 · 插卡自动识别"
                        } else {
                            "未授权 · 前往系统设置开启"
                        },
                        onClick = onRequestAllFilesAccess
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.DeleteSweep,
                        title = "联动删除 RAW",
                        subtitle = "删 JPG 时同步清理同名 RAW 与 .xmp",
                        checked = settings.linkedDeleteRelated,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(linkedDeleteRelated = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = "本地缓存",
                        subtitle = if (cacheSizeBytes > 0L) {
                            "已占用 ${formatCacheSize(cacheSizeBytes)} · 轻点清空"
                        } else {
                            "当前无缓存"
                        },
                        onClick = onClearCache
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.CloudDownload,
                        title = "插件更新源",
                        subtitle = if (settings.githubMirrorPrefix.isBlank()) {
                            "校验官方直连 · 下载自动加速"
                        } else {
                            settings.githubMirrorPrefix
                        },
                        onClick = { showMirrorDialog = true }
                    )
                }
            }

            item(key = "section_viewer") {
                SettingsSection(title = "显示与预览") {
                    SettingsActionRow(
                        icon = Icons.Rounded.DarkMode,
                        title = "主题外观",
                        subtitle = settings.themeMode.label,
                        onClick = { showThemeDialog = true }
                    )
                    SettingsCardDivider()
                    SettingsGridColumnsRow(
                        columns = settings.safeGridColumns,
                        onSelectColumns = { cols ->
                            onUpdateSettings(settings.copy(gridColumns = cols))
                        }
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.ScreenRotation,
                        title = "横图竖屏铺满",
                        subtitle = "竖屏看横图自动旋转 90°",
                        checked = settings.rotateLandscapeInPortrait,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(rotateLandscapeInPortrait = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.HighQuality,
                        title = "停留加载原图",
                        subtitle = "关闭后仅在放大时加载",
                        checked = settings.autoLoadOriginal,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(autoLoadOriginal = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.CenterFocusWeak,
                        title = "对焦点显示",
                        subtitle = "${settings.focusPointDisplayMode.label} · 轻点 1:1 验焦",
                        onClick = { showFocusPointDialog = true }
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        title = "音量键切图",
                        subtitle = "全屏时用音量键切换上下张",
                        checked = settings.volumeKeyAction == VolumeKeyAction.NAVIGATE,
                        onCheckedChange = { enabled ->
                            onUpdateSettings(
                                settings.copy(
                                    volumeKeyAction = if (enabled) VolumeKeyAction.NAVIGATE else VolumeKeyAction.NONE
                                )
                            )
                        }
                    )
                }
            }

            item(key = "section_rating") {
                SettingsSection(title = "选片与连拍") {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.StarOutline,
                        title = "评价与星级栏",
                        subtitle = "全屏底部显示星级与选取/弃用",
                        checked = settings.enableRatingTools,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(enableRatingTools = it))
                        }
                    )
                    AnimatedVisibility(
                        visible = settings.enableRatingTools,
                        enter = expandVertically(tween(240, easing = SettingsEaseOut)) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(180, easing = SettingsEaseIn)) + fadeOut(tween(140))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsCardDivider()
                            SettingsSwitchRow(
                                icon = Icons.Rounded.Bolt,
                                title = "一键评星",
                                subtitle = if (settings.enableQuickOneTapRating) {
                                    "单击打 ${settings.quickRatingStar}★，长按展开细选"
                                } else {
                                    "单击星标直接打固定星级，无需二次点选"
                                },
                                checked = settings.enableQuickOneTapRating,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(enableQuickOneTapRating = it))
                                }
                            )
                            AnimatedVisibility(
                                visible = settings.enableQuickOneTapRating,
                                enter = expandVertically(tween(240, easing = SettingsEaseOut)) + fadeIn(tween(200)),
                                exit = shrinkVertically(tween(180, easing = SettingsEaseIn)) + fadeOut(tween(140))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsCardDivider()
                                    QuickRatingStarSection(
                                        selectedStar = settings.quickRatingStar,
                                        onSelectStar = { star ->
                                            onUpdateSettings(settings.copy(quickRatingStar = star.coerceIn(1, 5)))
                                        }
                                    )
                                }
                            }
                            SettingsCardDivider()
                            SettingsSwitchRow(
                                icon = Icons.Rounded.SkipNext,
                                title = "评星后切下一张",
                                subtitle = "打星后自动翻页，清零时停留",
                                checked = settings.autoAdvanceAfterRating,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(autoAdvanceAfterRating = it))
                                }
                            )
                            SettingsCardDivider()
                            SettingsSwitchRow(
                                icon = Icons.AutoMirrored.Rounded.CompareArrows,
                                title = "对比栏选取/弃用",
                                subtitle = "双图对比参数栏显示快捷标记图标",
                                checked = settings.showCompareFlagActions,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(showCompareFlagActions = it))
                                }
                            )
                        }
                    }
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Description,
                        title = "写入 .xmp",
                        subtitle = when {
                            isUsbDirectActive && settings.usbDirectWriteMode != UsbDirectWriteMode.HANDOFF_ONLY ->
                                "USB 直连校验直写，评星自动落盘"
                            isUsbDirectActive ->
                                "USB 直连暂存本地，可随时一键写回"
                            else ->
                                "兼容 Lightroom 与 Bridge"
                        },
                        checked = settings.syncRatingToXmp,
                        enabled = settings.enableRatingTools,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(syncRatingToXmp = it))
                        }
                    )
                    AnimatedVisibility(
                        visible = isUsbDirectActive && (settings.enableRatingTools || stagedDeleteCount > 0),
                        enter = expandVertically(tween(240, easing = SettingsEaseOut)) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(180, easing = SettingsEaseIn)) + fadeOut(tween(140))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsCardDivider()
                            SettingsActionRow(
                                icon = Icons.Rounded.Sync,
                                title = when {
                                    isSyncingXmp -> "正在提交到 SD 卡…"
                                    stagedDeleteCount > 0 -> "提交待写回变更"
                                    else -> "立即写回 .xmp"
                                },
                                subtitle = when {
                                    isSyncingXmp -> "正在切换存储通道写入，请勿拔卡"
                                    pendingCommitSummary.isNotBlank() -> "$pendingCommitSummary，提交后恢复直连"
                                    unsyncedXmpCount > 0 -> "$unsyncedXmpCount 项待同步，写回后恢复直连"
                                    else -> "将已评价照片写入 SD 卡 .xmp"
                                },
                                isLoading = isSyncingXmp,
                                onClick = { if (!isSyncingXmp) onSyncRatingsToCardXmp() }
                            )
                        }
                    }
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Layers,
                        title = "连拍折叠",
                        subtitle = "同组连拍叠放为 ×N 卡片",
                        checked = settings.enableBurstStacking,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(enableBurstStacking = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.BurstMode,
                        title = "连拍识别模式",
                        subtitle = settings.burstDetectionMode.label,
                        onClick = { showBurstModeDialog = true }
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "连拍智能推荐",
                        subtitle = "离线评估睁眼、神态与清晰度",
                        checked = settings.enableBurstAutoScoring,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(enableBurstAutoScoring = it))
                        }
                    )
                    AnimatedVisibility(
                        visible = settings.enableBurstAutoScoring,
                        enter = expandVertically(tween(240, easing = SettingsEaseOut)) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(180, easing = SettingsEaseIn)) + fadeOut(tween(140))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsCardDivider()
                            val refineTag = if (settings.enableBurstOriginalEyeRefine) " · 1:1 精算开" else ""
                            SettingsActionRow(
                                icon = Icons.Rounded.Tune,
                                title = "人像评估偏好",
                                subtitle = "${settings.portraitScoringWeights.summaryText()}$refineTag",
                                onClick = { showBurstWeightsDialog = true }
                            )
                        }
                    }
                }
            }

            item(key = "section_about") {
                SettingsSection(title = "关于") {
                    SettingsInfoRow(
                        icon = Icons.Rounded.Info,
                        title = "CardPick v2.6.1",
                        subtitle = "极速选片 · 无损导入 · A7C 插件",
                        onClick = {
                            val now = System.currentTimeMillis()
                            if (now - lastVersionTapMs > 1500L) {
                                versionTapCount = 1
                            } else {
                                versionTapCount += 1
                            }
                            lastVersionTapMs = now
                            if (!developerDiagUnlocked) {
                                val remaining = 5 - versionTapCount
                                when {
                                    remaining <= 0 -> {
                                        developerDiagUnlocked = true
                                        versionTapCount = 0
                                        onShowMessage("已展开开发者诊断")
                                    }
                                    remaining <= 2 -> {
                                        onShowMessage("再点 $remaining 次展开诊断")
                                    }
                                }
                            }
                        }
                    )
                }
            }

            if (developerDiagUnlocked) {
                item(key = "section_dev_diag") {
                    SettingsSection(title = "开发者诊断") {
                        SettingsActionRow(
                            icon = Icons.Rounded.BugReport,
                            title = "OTG 读写诊断",
                            subtitle = "执行 4 项对照测试并导出日志",
                            onClick = {
                                showDiagDialog = true
                                if (!isRunningDiagnostics && diagReport.isBlank()) {
                                    onRunDiagnostics()
                                }
                            }
                        )
                        SettingsCardDivider()
                        SettingsActionRow(
                            icon = Icons.Rounded.Usb,
                            title = "USB 直连压测",
                            subtitle = "只读校验吞吐与长时稳定性",
                            onClick = { showUsbProbeDialog = true }
                        )
                        SettingsCardDivider()
                        SettingsActionRow(
                            icon = Icons.Rounded.Close,
                            title = "隐藏诊断",
                            subtitle = "连点版本号 5 次可重新展开",
                            onClick = {
                                developerDiagUnlocked = false
                                versionTapCount = 0
                            }
                        )
                    }
                }
            }
        }
    }

    if (showOtgHealthSheet) {
        OtgHealthCheckBottomSheet(
            state = otgHealthState,
            directDriveEnabled = settings.enableUsbDirectDrive,
            onStartCheck = { mode -> onRunOtgHealthCheck(mode) },
            onCancelCheck = { onCancelOtgHealthCheck() },
            onEnableDirectDrive = {
                if (!settings.enableUsbDirectDrive) {
                    onUpdateSettings(settings.copy(enableUsbDirectDrive = true))
                }
                showOtgHealthSheet = false
                onResetOtgHealthState()
            },
            onRequestAllFilesAccess = {
                showOtgHealthSheet = false
                onResetOtgHealthState()
                onRequestAllFilesAccess()
            },
            onDismiss = {
                showOtgHealthSheet = false
                onResetOtgHealthState()
            }
        )
    }

    if (showUsbWriteModeDialog) {
        AlertDialog(
            onDismissRequest = { showUsbWriteModeDialog = false },
            title = { Text("直连写入模式", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    UsbDirectWriteMode.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings(settings.copy(usbDirectWriteMode = option))
                                    showUsbWriteModeDialog = false
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = settings.usbDirectWriteMode == option,
                                onClick = {
                                    onUpdateSettings(settings.copy(usbDirectWriteMode = option))
                                    showUsbWriteModeDialog = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "提示：直连校验直写已通过全链路写后回读校验，免系统交接弹窗与全部文件权限；若遇冷门读卡器不兼容可切回「仅系统交接写入」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showUsbWriteModeDialog = false }) {
                    Text("完成")
                }
            }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text("主题外观", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AppThemeMode.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings(settings.copy(themeMode = option))
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = settings.themeMode == option,
                                onClick = {
                                    onUpdateSettings(settings.copy(themeMode = option))
                                    showThemeDialog = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text("完成")
                }
            }
        )
    }

    if (showFocusPointDialog) {
        AlertDialog(
            onDismissRequest = { showFocusPointDialog = false },
            title = { Text("对焦点显示", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FocusPointDisplayMode.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings(settings.copy(focusPointDisplayMode = option))
                                    showFocusPointDialog = false
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = settings.focusPointDisplayMode == option,
                                onClick = {
                                    onUpdateSettings(settings.copy(focusPointDisplayMode = option))
                                    showFocusPointDialog = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFocusPointDialog = false }) {
                    Text("完成")
                }
            }
        )
    }

    if (showBurstModeDialog) {
        AlertDialog(
            onDismissRequest = { showBurstModeDialog = false },
            title = { Text("连拍识别模式", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BurstDetectionMode.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings(settings.copy(burstDetectionMode = option))
                                    showBurstModeDialog = false
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = settings.burstDetectionMode == option,
                                onClick = {
                                    onUpdateSettings(settings.copy(burstDetectionMode = option))
                                    showBurstModeDialog = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = option.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBurstModeDialog = false }) {
                    Text("完成")
                }
            }
        )
    }

    if (showBurstWeightsDialog) {
        AlertDialog(
            onDismissRequest = { showBurstWeightsDialog = false },
            title = { Text("人像评估偏好", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    BurstScoringWeightsSection(
                        settings = settings,
                        onUpdateSettings = onUpdateSettings
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onUpdateSettings(
                                    settings.copy(enableBurstOriginalEyeRefine = !settings.enableBurstOriginalEyeRefine)
                                )
                            }
                            .padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "原图眼部精算",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "展开连拍时解码候选 1:1 眼部切片复核跑焦",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = settings.enableBurstOriginalEyeRefine,
                            onCheckedChange = {
                                onUpdateSettings(settings.copy(enableBurstOriginalEyeRefine = it))
                            }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBurstWeightsDialog = false }) {
                    Text("完成")
                }
            }
        )
    }

    if (showMirrorDialog) {
        var draftMirror by remember(settings.githubMirrorPrefix) {
            mutableStateOf(settings.githubMirrorPrefix)
        }
        AlertDialog(
            onDismissRequest = { showMirrorDialog = false },
            title = { Text("插件更新源", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "SHA256SUMS 校验清单优先直连 GitHub 官方，压缩包下载自动轮询加速节点；可填写自定义代理前缀。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = draftMirror,
                        onValueChange = { draftMirror = it },
                        singleLine = true,
                        label = { Text("加速前缀（留空自动）") },
                        placeholder = { Text("https://gh-proxy.org/") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateSettings(settings.copy(githubMirrorPrefix = draftMirror.trim()))
                        showMirrorDialog = false
                    }
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onUpdateSettings(settings.copy(githubMirrorPrefix = ""))
                        showMirrorDialog = false
                    }
                ) {
                    Text("恢复自动")
                }
            }
        )
    }

    if (showDiagDialog) {
        AlertDialog(
            onDismissRequest = { if (!isRunningDiagnostics) showDiagDialog = false },
            title = { Text("OTG 读写诊断", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isRunningDiagnostics) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                strokeCap = StrokeCap.Round
                            )
                            Text(
                                text = diagProgress.ifBlank { "正在测试 OTG 读写…" },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else if (diagReport.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(280.dp)
                        ) {
                            Text(
                                text = diagReport,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            )
                        }
                    } else {
                        Text(
                            text = "对当前 SD 卡执行 4 项读写对照测试并导出底层日志。",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                if (diagReport.isNotBlank() && !isRunningDiagnostics) {
                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(diagReport))
                            onShowMessage("已复制诊断报告")
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("复制")
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!isRunningDiagnostics) {
                        TextButton(onClick = onRunDiagnostics) {
                            Text("重测")
                        }
                        TextButton(onClick = { showDiagDialog = false }) {
                            Text("关闭")
                        }
                    }
                }
            }
        )
    }

    if (showUsbProbeDialog) {
        AlertDialog(
            onDismissRequest = { if (!isRunningDiagnostics) showUsbProbeDialog = false },
            title = { Text("USB 直连压测", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isRunningDiagnostics) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                strokeCap = StrokeCap.Round
                            )
                            Text(
                                text = diagProgress.ifBlank { "压测运行中…" },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        Text(
                            text = "只读接管 USB 读卡器，执行 512MB 逐字节校验或 4 分钟保活测。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            FilledTonalButton(
                                onClick = { onRunUsbRawProbe(UsbProbeMode.QUICK) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("512MB 校验", fontSize = 12.sp)
                            }
                            Button(
                                onClick = { onRunUsbRawProbe(UsbProbeMode.ENDURANCE_4M) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("4 分钟保活", fontSize = 12.sp)
                            }
                        }
                        if (diagReport.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                            ) {
                                Text(
                                    text = diagReport,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    modifier = Modifier
                                        .verticalScroll(rememberScrollState())
                                        .padding(10.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (isRunningDiagnostics) {
                    TextButton(onClick = onCancelDiagnostics) {
                        Text("停止")
                    }
                } else if (diagReport.isNotBlank()) {
                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(diagReport))
                            onShowMessage("已复制压测报告")
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("复制")
                    }
                }
            },
            dismissButton = {
                if (!isRunningDiagnostics) {
                    TextButton(onClick = { showUsbProbeDialog = false }) {
                        Text("关闭")
                    }
                }
            }
        )
    }
}

@Composable
private fun SettingsGridColumnsRow(
    columns: Int,
    onSelectColumns: (Int) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.GridView,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "网格列数",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "调整选片预览密度",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(3, 4).forEach { col ->
                val selected = columns == col
                FilterChip(
                    selected = selected,
                    onClick = { onSelectColumns(col) },
                    label = {
                        Text(
                            text = "${col} 列",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
        )
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsCardDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
        modifier = Modifier.padding(start = 56.dp, end = 16.dp)
    )
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isLoading: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isLoading, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                strokeCap = StrokeCap.Round
            )
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SettingsInfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatCacheSize(bytes: Long): String {
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1024.0 -> String.format(Locale.US, "%.2f GB", mb / 1024.0)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}

@Composable
private fun QuickRatingStarSection(
    selectedStar: Int,
    onSelectStar: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "默认一键星级",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            for (star in 1..5) {
                val isSelected = selectedStar == star
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectStar(star) },
                    label = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$star",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun BurstScoringWeightsSection(
    settings: AppSettings,
    onUpdateSettings: (AppSettings) -> Unit
) {
    val weights = settings.portraitScoringWeights
    val sharpPct = (weights.normalizedSharpness * 100f).toInt()
    val eyesPct = (weights.normalizedEyesOpen * 100f).toInt()
    val exprPct = (100 - sharpPct - eyesPct).coerceAtLeast(0)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            PortraitWeightPreset.entries.forEach { preset ->
                val selected = preset.matches(
                    settings.burstWeightSharpness,
                    settings.burstWeightEyesOpen,
                    settings.burstWeightExpression
                )
                FilterChip(
                    selected = selected,
                    onClick = {
                        onUpdateSettings(
                            settings.copy(
                                burstWeightSharpness = preset.sharpness,
                                burstWeightEyesOpen = preset.eyesOpen,
                                burstWeightExpression = preset.expression
                            )
                        )
                    },
                    label = {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                )
            }
        }
        WeightSliderRow(
            label = "清晰度",
            percentText = "$sharpPct%",
            value = settings.burstWeightSharpness,
            onValueChange = { v ->
                onUpdateSettings(settings.copy(burstWeightSharpness = v))
            }
        )
        WeightSliderRow(
            label = "睁眼",
            percentText = "$eyesPct%",
            value = settings.burstWeightEyesOpen,
            onValueChange = { v ->
                onUpdateSettings(settings.copy(burstWeightEyesOpen = v))
            }
        )
        WeightSliderRow(
            label = "神态",
            percentText = "$exprPct%",
            value = settings.burstWeightExpression,
            onValueChange = { v ->
                onUpdateSettings(settings.copy(burstWeightExpression = v))
            }
        )
    }
}

@Composable
private fun WeightSliderRow(
    label: String,
    percentText: String,
    value: Int,
    onValueChange: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = percentText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.toInt().coerceIn(0, 100)) },
            valueRange = 0f..100f,
            steps = 19,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OtgHealthCheckBottomSheet(
    state: OtgHealthUiState,
    directDriveEnabled: Boolean,
    onStartCheck: (OtgHealthMode) -> Unit,
    onCancelCheck: () -> Unit,
    onEnableDirectDrive: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = {
            if (state is OtgHealthUiState.Running) {
                onCancelCheck()
            }
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
        ) {
            when (state) {
                OtgHealthUiState.Idle -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "检测读卡稳定性",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "测试系统默认读卡通道的挂载与读写稳定性，全程只读，不会改动卡内文件。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        onClick = { onStartCheck(OtgHealthMode.QUICK) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "快速检测（约 20 秒 · 推荐）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "挂载耗时 + 120 MB 顺序/随机读取 + 数据完整校验",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        onClick = { onStartCheck(OtgHealthMode.DEEP) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "深度检测（约 4 分钟）",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "持续 4 分钟交叉校验，覆盖长时掉盘与静默坏块",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                is OtgHealthUiState.Running -> {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "正在${state.mode.label}…",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "请保持读卡器连接，全程只读不写卡。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LinearProgressIndicator(
                            progress = { (state.percent / 100f).coerceIn(0f, 1f) },
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "${state.percent}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(onClick = onCancelCheck) {
                            Text("取消检测")
                        }
                    }
                }

                is OtgHealthUiState.Done -> {
                    val verdict = state.verdict
                    val (icon, tint, title, headline) = when (verdict.level) {
                        OtgHealthLevel.SEVERE -> Quadruple(
                            Icons.Rounded.ErrorOutline,
                            MaterialTheme.colorScheme.error,
                            "读卡存在异常",
                            "系统读卡存在掉盘或数据异常，建议开启 USB 直连。"
                        )
                        OtgHealthLevel.MILD -> Quadruple(
                            Icons.Rounded.WarningAmber,
                            MaterialTheme.colorScheme.tertiary,
                            "读卡有明显卡顿",
                            "系统读卡基本可用，但有明显卡顿；如选片发卡，可开启 USB 直连。"
                        )
                        OtgHealthLevel.QUICK_PASS -> Quadruple(
                            Icons.Rounded.CheckCircle,
                            MaterialTheme.colorScheme.primary,
                            "暂未发现问题",
                            "暂未发现问题。长时间选片如遇掉盘，可运行深度检测。"
                        )
                        OtgHealthLevel.GOOD -> Quadruple(
                            Icons.Rounded.CheckCircle,
                            MaterialTheme.colorScheme.primary,
                            "系统读卡稳定",
                            "系统读卡稳定，保持关闭 USB 直连即可。"
                        )
                        OtgHealthLevel.NO_SAMPLE -> Quadruple(
                            Icons.Rounded.Info,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            "未找到测试照片",
                            "仅完成挂载检查，插入有照片的卡后可完整检测。"
                        )
                        OtgHealthLevel.NO_PERMISSION -> Quadruple(
                            Icons.Rounded.Info,
                            MaterialTheme.colorScheme.tertiary,
                            "缺少存储权限",
                            "请先授予全部文件访问权限，再检测系统读卡稳定性。"
                        )
                        OtgHealthLevel.NO_DEVICE -> Quadruple(
                            Icons.Rounded.Usb,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            "未连接读卡器",
                            "未检测到已连接的 USB 读卡器或相机，请插卡后重试。"
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Text(
                        text = headline,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (verdict.reasons.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                verdict.reasons.forEach { reason ->
                                    Text(
                                        text = "• $reason",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (state.switchedFromDirectNote) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "注：刚从直连切换，建议重新插卡后再测一次以获得冷插卡结果。",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else if (state.switchedFromDirectNote) {
                        Text(
                            text = "刚从直连切换，建议重新插卡后再测一次以获得冷插卡结果。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        when (verdict.level) {
                            OtgHealthLevel.SEVERE -> {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (directDriveEnabled) "关闭" else "暂不开启")
                                }
                                Button(
                                    onClick = onEnableDirectDrive,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (directDriveEnabled) "保持开启" else "开启直连")
                                }
                            }
                            OtgHealthLevel.MILD -> {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("保持关闭")
                                }
                                Button(
                                    onClick = onEnableDirectDrive,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (directDriveEnabled) "保持开启" else "开启直连")
                                }
                            }
                            OtgHealthLevel.QUICK_PASS -> {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("完成")
                                }
                                FilledTonalButton(
                                    onClick = { onStartCheck(OtgHealthMode.DEEP) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("深度检测")
                                }
                            }
                            OtgHealthLevel.NO_PERMISSION -> {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("取消")
                                }
                                Button(
                                    onClick = onRequestAllFilesAccess,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("前往授权")
                                }
                            }
                            OtgHealthLevel.NO_DEVICE -> {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("关闭")
                                }
                                FilledTonalButton(
                                    onClick = { onStartCheck(OtgHealthMode.QUICK) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("重试")
                                }
                            }
                            OtgHealthLevel.GOOD, OtgHealthLevel.NO_SAMPLE -> {
                                Button(
                                    onClick = onDismiss,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("完成")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
