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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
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
import com.cardpick.app.data.BurstDetectionMode
import com.cardpick.app.data.FocusPointDisplayMode
import com.cardpick.app.data.PortraitWeightPreset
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
    onShowMessage: (String) -> Unit = {},
    onClose: () -> Unit
) {
    LaunchedEffect(Unit) {
        onRefreshCacheSize()
    }

    var showVolumeDialog by remember { mutableStateOf(false) }
    var showMirrorDialog by remember { mutableStateOf(false) }
    var showFocusPointDialog by remember { mutableStateOf(false) }
    var showBurstModeDialog by remember { mutableStateOf(false) }
    var showDiagDialog by remember { mutableStateOf(false) }
    var showUsbProbeDialog by remember { mutableStateOf(false) }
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
                SettingsSection(title = "照片来源与存储") {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Usb,
                        title = "USB 高速直连",
                        subtitle = if (isUsbDirectActive) {
                            "已连接 · 直读读卡器与相机，浏览更稳防掉盘"
                        } else {
                            "推荐开启 · 插卡或直连相机时更流畅稳定"
                        },
                        checked = settings.enableUsbDirectDrive,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(enableUsbDirectDrive = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = "切换照片目录",
                        subtitle = if (hasSource && folderName.isNotBlank()) {
                            "当前：$folderName"
                        } else {
                            "手动选择 SD 卡或本机文件夹"
                        },
                        onClick = {
                            onClose()
                            onPickDirectory()
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.SdCard,
                        title = "全部文件访问权限",
                        subtitle = if (hasAllFilesAccess) {
                            "已开启 · 插卡自动识别 DCIM 目录"
                        } else {
                            "未开启 · 点击前往系统设置授权"
                        },
                        onClick = onRequestAllFilesAccess
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.DeleteSweep,
                        title = "联动删除 RAW 与伴生文件",
                        subtitle = "删除 JPG 时一并清理同名的 RAW 与 .xmp 文件",
                        checked = settings.linkedDeleteRelated,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(linkedDeleteRelated = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = "清理本地缓存",
                        subtitle = if (cacheSizeBytes > 0L) {
                            "已占用 ${formatCacheSize(cacheSizeBytes)} · 点击清空缩略图与原图缓存"
                        } else {
                            "当前无本地缓存"
                        },
                        onClick = onClearCache
                    )
                }
            }

            item(key = "section_viewer") {
                SettingsSection(title = "看图与预览") {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.ScreenRotation,
                        title = "横图竖屏铺满",
                        subtitle = "竖屏浏览横图时自动旋转 90° 铺满画面",
                        checked = settings.rotateLandscapeInPortrait,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(rotateLandscapeInPortrait = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.HighQuality,
                        title = "停留自动加载原图",
                        subtitle = "全屏停留时自动载入高清原图，关闭后仅在放大时加载",
                        checked = settings.autoLoadOriginal,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(autoLoadOriginal = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.CenterFocusWeak,
                        title = "对焦点显示",
                        subtitle = "${settings.focusPointDisplayMode.label} · 轻点对焦框可 1:1 放大验焦",
                        onClick = { showFocusPointDialog = true }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        title = "音量键快捷操作",
                        subtitle = settings.volumeKeyAction.label,
                        onClick = { showVolumeDialog = true }
                    )
                }
            }

            item(key = "section_rating") {
                SettingsSection(title = "选片与评价") {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.StarOutline,
                        title = "星级与选取/弃用栏",
                        subtitle = "在全屏预览底部显示 1–5 星及选取/弃用快捷操作",
                        checked = settings.enableRatingTools,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(enableRatingTools = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.AutoMirrored.Rounded.CompareArrows,
                        title = "对比栏显示选取/弃用图标",
                        subtitle = "在双图对比参数栏星标旁显示快捷选取与弃用按钮",
                        checked = settings.showCompareFlagActions,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(showCompareFlagActions = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.BurstMode,
                        title = "连拍组识别模式",
                        subtitle = "${settings.burstDetectionMode.label} · ${
                            if (settings.burstDetectionMode == BurstDetectionMode.STRICT_BURST_ONLY)
                                "仅整理相机真连拍，排除快手单拍"
                            else
                                "极短时间内的单手快拍也归为连拍组"
                        }",
                        onClick = { showBurstModeDialog = true }
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Layers,
                        title = "网格连拍折叠",
                        subtitle = "将同组连拍折叠为 ×N 叠片卡片，可随时切回平铺浏览",
                        checked = settings.enableBurstStacking,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(enableBurstStacking = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "连拍自动评估",
                        subtitle = "离线识别睁眼、神态与眼部清晰度并推荐最佳张，关闭时默认展示首张",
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
                            BurstScoringWeightsSection(
                                settings = settings,
                                onUpdateSettings = onUpdateSettings
                            )
                            SettingsCardDivider()
                            SettingsSwitchRow(
                                icon = Icons.Rounded.CenterFocusStrong,
                                title = "原图眼部精算",
                                subtitle = "点开连拍组时对前 2–3 张决赛候选解码眼部 1:1 原像素切片复核微跑焦",
                                checked = settings.enableBurstOriginalEyeRefine,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(enableBurstOriginalEyeRefine = it))
                                }
                            )
                        }
                    }
                    SettingsCardDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Description,
                        title = "评价写入 SD 卡 (.xmp)",
                        subtitle = if (isUsbDirectActive) {
                            "USB 直连期间先存本地，可一键安全写回标准 Adobe .xmp"
                        } else {
                            "生成标准 Adobe .xmp，Lightroom 与 Bridge 可直接识别"
                        },
                        checked = settings.syncRatingToXmp,
                        enabled = settings.enableRatingTools,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(syncRatingToXmp = it))
                        }
                    )
                    AnimatedVisibility(
                        visible = isUsbDirectActive && settings.enableRatingTools,
                        enter = expandVertically(tween(240, easing = SettingsEaseOut)) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(180, easing = SettingsEaseIn)) + fadeOut(tween(140))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsCardDivider()
                            SettingsActionRow(
                                icon = Icons.Rounded.Sync,
                                title = if (isSyncingXmp) "正在写回 .xmp 到 SD 卡…" else "将评价写回 SD 卡 (.xmp)",
                                subtitle = when {
                                    isSyncingXmp -> "正在安全切换存储通道并写入，请勿拔卡"
                                    unsyncedXmpCount > 0 -> "有 $unsyncedXmpCount 项新评价待同步，写回后自动恢复高速直连"
                                    else -> "将已标记的星级与旗标写回 SD 卡标准 .xmp 文件"
                                },
                                isLoading = isSyncingXmp,
                                onClick = { if (!isSyncingXmp) onSyncRatingsToCardXmp() }
                            )
                        }
                    }
                }
            }

            item(key = "section_plugin_network") {
                SettingsSection(title = "A7C 插件在线更新") {
                    SettingsActionRow(
                        icon = Icons.Rounded.CloudDownload,
                        title = "GitHub 加速源前缀",
                        subtitle = if (settings.githubMirrorPrefix.isBlank()) {
                            "自动（内置国内加速节点 + 官方直连回退）"
                        } else {
                            settings.githubMirrorPrefix
                        },
                        onClick = { showMirrorDialog = true }
                    )
                }
            }

            item(key = "section_about") {
                SettingsSection(title = "关于") {
                    SettingsInfoRow(
                        icon = Icons.Rounded.Info,
                        title = "导片 v2.5.1",
                        subtitle = "专为移动选片打造 · 极速看图、无损导入与 .xmp 协同",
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
                                        onShowMessage("已展开开发者诊断工具")
                                    }
                                    remaining <= 2 -> {
                                        onShowMessage("再点 $remaining 次展开诊断工具")
                                    }
                                }
                            }
                        }
                    )
                }
            }

            item(key = "section_dev_diag") {
                AnimatedVisibility(
                    visible = developerDiagUnlocked,
                    enter = expandVertically(tween(260, easing = SettingsEaseOut)) +
                        fadeIn(tween(220, easing = SettingsEaseOut)),
                    exit = shrinkVertically(tween(200, easing = SettingsEaseIn)) +
                        fadeOut(tween(150, easing = SettingsEaseIn))
                ) {
                    SettingsSection(title = "开发者诊断") {
                        SettingsActionRow(
                            icon = Icons.Rounded.BugReport,
                            title = "OTG 读写诊断",
                            subtitle = "执行 4 项读写对照测试并导出底层挂载日志",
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
                            title = "USB 直驱链路压测",
                            subtitle = "只读校验读卡器高速直连的吞吐与长时稳定性",
                            onClick = { showUsbProbeDialog = true }
                        )
                        SettingsCardDivider()
                        SettingsActionRow(
                            icon = Icons.Rounded.Close,
                            title = "隐藏诊断工具",
                            subtitle = "收起调试入口，后续可连点版本号 5 次重新展开",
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
            title = { Text("连拍组识别模式", fontWeight = FontWeight.SemiBold) },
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

    if (showMirrorDialog) {
        var draftMirror by remember(settings.githubMirrorPrefix) {
            mutableStateOf(settings.githubMirrorPrefix)
        }
        AlertDialog(
            onDismissRequest = { showMirrorDialog = false },
            title = { Text("GitHub 加速源前缀", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "留空将自动轮询内置国内加速节点与官方直连；如需指定自建或第三方代理，请填写前缀（如 https://ghfast.top/）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = draftMirror,
                        onValueChange = { draftMirror = it },
                        singleLine = true,
                        label = { Text("加速前缀（留空为自动）") },
                        placeholder = { Text("https://ghfast.top/") },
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

    if (showVolumeDialog) {
        AlertDialog(
            onDismissRequest = { showVolumeDialog = false },
            title = { Text("音量键快捷操作", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VolumeKeyAction.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings(settings.copy(volumeKeyAction = option))
                                    showVolumeDialog = false
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            RadioButton(
                                selected = settings.volumeKeyAction == option,
                                onClick = {
                                    onUpdateSettings(settings.copy(volumeKeyAction = option))
                                    showVolumeDialog = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showVolumeDialog = false }) {
                    Text("完成")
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
                            text = "点击「重新测试」将对当前 SD 卡执行 64KB 顺序读、16KB 限速读、同文件 3 次重读与 MPF Seek 对照测试，并附带实时异常日志。",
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
                            onShowMessage("诊断报告已复制到剪贴板")
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("复制报告")
                    }
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!isRunningDiagnostics) {
                        TextButton(onClick = onRunDiagnostics) {
                            Text("重新测试")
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
            title = { Text("USB 直驱链路压测", fontWeight = FontWeight.SemiBold) },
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
                                text = diagProgress.ifBlank { "正在运行 USB 直驱压测…" },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        Text(
                            text = "只读接管 USB 读卡器或相机，执行 512MB 逐字节零错校验或 4 分钟长时保活耐力测。",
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
                                Text("512MB 校验测速", fontSize = 12.sp)
                            }
                            Button(
                                onClick = { onRunUsbRawProbe(UsbProbeMode.ENDURANCE_4M) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("4 分钟保活测", fontSize = 12.sp)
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
                        Text("停止测试")
                    }
                } else if (diagReport.isNotBlank()) {
                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(diagReport))
                            onShowMessage("USB 压测报告已复制到剪贴板")
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("复制报告")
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
private fun BurstScoringWeightsSection(
    settings: AppSettings,
    onUpdateSettings: (AppSettings) -> Unit
) {
    val weights = settings.portraitScoringWeights
    val sharpPct = (weights.normalizedSharpness * 100f).toInt()
    val eyesPct = (weights.normalizedEyesOpen * 100f).toInt()
    val exprPct = (100 - sharpPct - eyesPct).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "自定义打分权重",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "按拍摄题材自由分配三项权重，调整后即时重算推荐排序",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                )
            }
        }
        WeightSliderRow(
            label = "清晰度（眼部 / 主体锐度）",
            percentText = "$sharpPct%",
            value = settings.burstWeightSharpness,
            onValueChange = { v ->
                onUpdateSettings(settings.copy(burstWeightSharpness = v))
            }
        )
        WeightSliderRow(
            label = "睁眼防闭眼",
            percentText = "$eyesPct%",
            value = settings.burstWeightEyesOpen,
            onValueChange = { v ->
                onUpdateSettings(settings.copy(burstWeightEyesOpen = v))
            }
        )
        WeightSliderRow(
            label = "表情神态",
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
            onValueChange = { onValueChange((it / 5f).toInt() * 5) },
            valueRange = 0f..100f,
            steps = 19,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
