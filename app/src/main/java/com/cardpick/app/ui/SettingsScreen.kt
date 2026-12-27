package com.cardpick.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import com.cardpick.app.FeatureFlags
import com.cardpick.app.remote.RemoteTransferScreen
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.CenterFocusWeak
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.compose.ui.zIndex
import com.cardpick.app.R
import com.cardpick.app.data.AppLanguage
import com.cardpick.app.data.AppSettings
import com.cardpick.app.data.AppThemeMode
import com.cardpick.app.data.OtgHealthMode
import com.cardpick.app.data.OtgHealthRecord
import com.cardpick.app.data.UsbProbeMode
import com.cardpick.app.data.VolumeKeyAction
import com.cardpick.app.data.WatermarkExportMode
import com.cardpick.app.data.WatermarkExportResolution
import com.cardpick.app.data.WatermarkLookNameLanguage
import com.cardpick.app.data.WatermarkStyle
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val SettingsEaseOut = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val SettingsEaseIn = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

private enum class SettingsSubPage {
    PREVIEW_GESTURES,
    RATING_XMP,
    BURST_AI,
    WATERMARK_EXPORT,
    APPEARANCE_EXPERIENCE,
    ADVANCED_DIAGNOSTICS,
    ABOUT,
    USB_REMOTE_TRANSFER
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    folderName: String,
    hasSource: Boolean,
    isUsbDirectActive: Boolean = false,
    hasAllFilesAccess: Boolean,
    cacheSizeBytes: Long,
    onRefreshCacheSize: () -> Unit,
    onClearCache: () -> Unit,
    onPickDirectory: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onUpdateSettings: (AppSettings) -> Unit,
    isRunningDiagnostics: Boolean = false,
    diagProgress: String = "",
    diagReport: String = "",
    diagReportKind: DiagReportKind = DiagReportKind.NONE,
    onRunDiagnostics: () -> Unit = {},
    onRunUsbRawProbe: (UsbProbeMode) -> Unit = {},
    onCancelDiagnostics: () -> Unit = {},
    otgHealthState: OtgHealthUiState = OtgHealthUiState.Idle,
    lastOtgHealthRecord: OtgHealthRecord? = null,
    onRunOtgHealthCheck: (OtgHealthMode) -> Unit = {},
    onCancelOtgHealthCheck: () -> Unit = {},
    onResetOtgHealthState: () -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    currentLanguage: AppLanguage = AppLanguage.SYSTEM,
    onChangeLanguage: (AppLanguage) -> Unit = {},
    appUpdateState: AppUpdateUiState = AppUpdateUiState(),
    onCheckAppUpdate: () -> Unit = {},
    onOpenAppUpdateDialog: () -> Unit = {},
    onSubPageActiveChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) {
        onRefreshCacheSize()
    }

    var activeSubPage by rememberSaveable { mutableStateOf<SettingsSubPage?>(null) }
    var activeModal by rememberSaveable(stateSaver = SettingsModal.Saver) { mutableStateOf(null) }
    val rootListState = rememberLazyListState()

    var displayedSubPage by remember { mutableStateOf<SettingsSubPage?>(activeSubPage) }
    val subPageProgress = remember { Animatable(if (activeSubPage != null) 1f else 0f) }
    var subPageBackProgress by remember { mutableFloatStateOf(0f) }
    var subPageBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_RIGHT) }
    var subPageReboundJob by remember { mutableStateOf<Job?>(null) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(activeSubPage) {
        onSubPageActiveChanged(activeSubPage != null)
        if (activeSubPage != null) {
            subPageReboundJob?.cancel()
            subPageBackProgress = 0f
            displayedSubPage = activeSubPage
            subPageProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = 460f
                )
            )
        } else if (displayedSubPage != null) {
            subPageProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 200, easing = SettingsEaseIn)
            )
            displayedSubPage = null
            subPageBackProgress = 0f
        }
    }
    DisposableEffect(Unit) {
        onDispose { onSubPageActiveChanged(false) }
    }

    LaunchedEffect(appUpdateState.showDialog) {
        if (appUpdateState.showDialog) {
            activeModal = null
        }
    }

    val context = LocalContext.current
    val appVersionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "2.6.1" }
    }

    PredictiveBackHandler(enabled = activeSubPage != null && activeModal == null) { progressFlow ->
        subPageReboundJob?.cancel()
        try {
            progressFlow.collect { backEvent ->
                subPageBackEdge = backEvent.swipeEdge
                subPageBackProgress = backEvent.progress.coerceIn(0f, 1f)
            }
            activeSubPage = null
        } catch (_: CancellationException) {
            val startP = subPageBackProgress
            subPageReboundJob = scope.launch {
                val rebound = Animatable(startP)
                rebound.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ) {
                    subPageBackProgress = value
                }
            }
        }
    }

    val rootInteractionBlocker = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Layer 0: Always-mounted root settings list (preserves exact scroll position across subpage visits)
        SettingsRootPage(
            settings = settings,
            folderName = folderName,
            hasSource = hasSource,
            isUsbDirectActive = isUsbDirectActive,
            hasAllFilesAccess = hasAllFilesAccess,
            cacheSizeBytes = cacheSizeBytes,
            isRunningDiagnostics = isRunningDiagnostics,
            otgHealthState = otgHealthState,
            lastOtgHealthRecord = lastOtgHealthRecord,
            currentLanguage = currentLanguage,
            appVersionName = appVersionName,
            hasAvailableUpdate = appUpdateState.hasAvailableUpdate,
            availableUpdateTag = appUpdateState.availableRelease?.tagName.orEmpty(),
            listState = rootListState,
            onUpdateSettings = onUpdateSettings,
            onPickDirectory = onPickDirectory,
            onClearCache = onClearCache,
            onOpenSubPage = { activeSubPage = it },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val openP = subPageProgress.value.coerceIn(0f, 1f)
                    val backP = subPageBackProgress.coerceIn(0f, 1f)
                    val coverP = (openP * (1f - backP * 0.75f)).coerceIn(0f, 1f)
                    if (coverP > 0.001f) {
                        translationX = -size.width * 0.14f * coverP
                    }
                }
        )

        if (displayedSubPage != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val openP = subPageProgress.value.coerceIn(0f, 1f)
                        val backP = subPageBackProgress.coerceIn(0f, 1f)
                        alpha = (openP * (1f - backP * 0.75f)).coerceIn(0f, 1f)
                    }
                    .background(Color.Black.copy(alpha = 0.20f))
                    .then(
                        if (activeSubPage != null) {
                            Modifier.clickable(
                                interactionSource = rootInteractionBlocker,
                                indication = null,
                                onClick = {}
                            )
                        } else {
                            Modifier
                        }
                    )
            )
        }

        // Layer 1: Solid opaque subpage overlay (zero fade ghosting + finger-following predictive back)
        val page = displayedSubPage
        if (page != null) {
            val pageModifier = Modifier
                .fillMaxSize()
                .zIndex(2f)
                .graphicsLayer {
                    val openP = subPageProgress.value.coerceIn(0f, 1f)
                    val backP = subPageBackProgress.coerceIn(0f, 1f)
                    alpha = 1f
                    if (backP <= 0.001f) {
                        translationX = size.width * (1f - openP)
                        scaleX = 1f
                        scaleY = 1f
                        shadowElevation = if (openP in 0.01f..0.99f) 12.dp.toPx() else 0f
                    } else {
                        val edgeSign = if (subPageBackEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                        val exitT = (1f - openP).coerceIn(0f, 1f)
                        val dragScale = lerpFloat(1f, 0.88f, backP)
                        val dragTx = edgeSign * size.width * 0.10f * backP
                        val curScale = lerpFloat(dragScale, 0.84f, exitT)
                        val curTx = lerpFloat(dragTx, edgeSign * size.width * 1.05f, exitT)
                        val curCorner = (28f * maxOf(backP, exitT)).dp
                        scaleX = curScale
                        scaleY = curScale
                        translationX = curTx
                        shadowElevation = 18.dp.toPx() * maxOf(backP, 1f - exitT)
                        shape = RoundedCornerShape(curCorner)
                        clip = true
                    }
                }
                .background(MaterialTheme.colorScheme.surface)

            when (page) {

            SettingsSubPage.PREVIEW_GESTURES -> {
                SettingsSubPageScaffold(
                    title = stringResource(R.string.settings_entry_preview_gestures),
                    onBack = { activeSubPage = null },
                    modifier = pageModifier
                ) {
                    item(key = "preview_gestures_card") {
                        SettingsSectionCard {
                            SettingsSwitchRow(
                                icon = Icons.Rounded.ScreenRotation,
                                title = stringResource(R.string.settings_rotate_landscape_title),
                                subtitle = stringResource(R.string.settings_rotate_landscape_sub),
                                checked = settings.rotateLandscapeInPortrait,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(rotateLandscapeInPortrait = it))
                                }
                            )
                            SettingsCardDivider()
                            SettingsSwitchRow(
                                icon = Icons.Rounded.HighQuality,
                                title = stringResource(R.string.settings_auto_load_original_title),
                                subtitle = stringResource(R.string.settings_auto_load_original_sub),
                                checked = settings.autoLoadOriginal,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(autoLoadOriginal = it))
                                }
                            )
                            SettingsCardDivider()
                            SettingsActionRow(
                                icon = Icons.Rounded.CenterFocusWeak,
                                title = stringResource(R.string.settings_focus_point_title),
                                subtitle = stringResource(
                                    R.string.settings_focus_point_sub,
                                    stringResource(settings.focusPointDisplayMode.labelRes)
                                ),
                                onClick = { activeModal = SettingsModal.FocusPoint }
                            )
                            SettingsCardDivider()
                            SettingsSwitchRow(
                                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                                title = stringResource(R.string.settings_volume_nav_title),
                                subtitle = stringResource(R.string.settings_volume_nav_sub),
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
                }
            }

            SettingsSubPage.RATING_XMP -> {
                SettingsSubPageScaffold(
                    title = stringResource(R.string.settings_entry_rating_xmp),
                    onBack = { activeSubPage = null },
                    modifier = pageModifier
                ) {
                    item(key = "rating_xmp_card") {
                        SettingsSectionCard {
                            SettingsSwitchRow(
                                icon = Icons.Rounded.StarOutline,
                                title = stringResource(R.string.settings_rating_bar_title),
                                subtitle = stringResource(R.string.settings_rating_bar_sub),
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
                                        title = stringResource(R.string.settings_quick_rate_title),
                                        subtitle = if (settings.enableQuickOneTapRating) {
                                            stringResource(R.string.settings_quick_rate_on_sub, settings.quickRatingStar)
                                        } else {
                                            stringResource(R.string.settings_quick_rate_off_sub, settings.quickRatingStar)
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
                                        title = stringResource(R.string.settings_auto_advance_title),
                                        subtitle = stringResource(R.string.settings_auto_advance_sub),
                                        checked = settings.autoAdvanceAfterRating,
                                        onCheckedChange = {
                                            onUpdateSettings(settings.copy(autoAdvanceAfterRating = it))
                                        }
                                    )
                                    SettingsCardDivider()
                                    SettingsSwitchRow(
                                        icon = Icons.AutoMirrored.Rounded.CompareArrows,
                                        title = stringResource(R.string.settings_compare_flags_title),
                                        subtitle = stringResource(R.string.settings_compare_flags_sub),
                                        checked = settings.showCompareFlagActions,
                                        onCheckedChange = {
                                            onUpdateSettings(settings.copy(showCompareFlagActions = it))
                                        }
                                    )
                                    SettingsCardDivider()
                                    SettingsSwitchRow(
                                        icon = Icons.Rounded.Description,
                                        title = stringResource(R.string.settings_write_xmp_title),
                                        subtitle = stringResource(R.string.settings_write_xmp_compat_sub),
                                        checked = settings.syncRatingToXmp,
                                        onCheckedChange = {
                                            onUpdateSettings(settings.copy(syncRatingToXmp = it))
                                        }
                                    )
                                }
                            }
                        }
                    }
                    item(key = "rating_delete_safety_card") {
                        SettingsSection(title = stringResource(R.string.settings_sub_rating_delete_section)) {
                            SettingsSwitchRow(
                                icon = Icons.Rounded.DeleteSweep,
                                title = stringResource(R.string.settings_delete_raw_title),
                                subtitle = stringResource(R.string.settings_delete_raw_sub),
                                checked = settings.linkedDeleteRelated,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(linkedDeleteRelated = it))
                                }
                            )
                        }
                    }
                }
            }

            SettingsSubPage.BURST_AI -> {
                SettingsSubPageScaffold(
                    title = stringResource(
                        if (FeatureFlags.ENABLE_AI_SCORING) R.string.settings_entry_burst_ai
                        else R.string.settings_burst_fold_title
                    ),
                    onBack = { activeSubPage = null },
                    modifier = pageModifier
                ) {
                    item(key = "burst_ai_card") {
                        SettingsSectionCard {
                            SettingsSwitchRow(
                                icon = Icons.Rounded.Layers,
                                title = stringResource(R.string.settings_burst_fold_title),
                                subtitle = stringResource(R.string.settings_burst_fold_sub),
                                checked = settings.enableBurstStacking,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(enableBurstStacking = it))
                                }
                            )
                            AnimatedVisibility(
                                visible = settings.enableBurstStacking,
                                enter = expandVertically(tween(240, easing = SettingsEaseOut)) + fadeIn(tween(200)),
                                exit = shrinkVertically(tween(180, easing = SettingsEaseIn)) + fadeOut(tween(140))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    SettingsCardDivider()
                                    SettingsActionRow(
                                        icon = Icons.Rounded.BurstMode,
                                        title = stringResource(R.string.settings_burst_mode_title),
                                        subtitle = stringResource(settings.burstDetectionMode.labelRes),
                                        onClick = { activeModal = SettingsModal.BurstMode }
                                    )
                                    if (FeatureFlags.ENABLE_AI_SCORING) {
                                        SettingsCardDivider()
                                        SettingsSwitchRow(
                                            icon = Icons.Rounded.AutoAwesome,
                                            title = stringResource(R.string.settings_burst_recommend_title),
                                            subtitle = stringResource(R.string.settings_burst_recommend_sub),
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
                                                val refineTag = if (settings.enableBurstOriginalEyeRefine) {
                                                    stringResource(R.string.settings_portrait_refine_tag)
                                                } else {
                                                    ""
                                                }
                                                SettingsActionRow(
                                                    icon = Icons.Rounded.Tune,
                                                    title = stringResource(R.string.settings_portrait_pref_title),
                                                    subtitle = "${settings.portraitScoringWeights.summaryText()}$refineTag",
                                                    onClick = { activeModal = SettingsModal.BurstWeights }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SettingsSubPage.WATERMARK_EXPORT -> {
                val listState = rememberLazyListState()
                val isScrolled by remember {
                    derivedStateOf {
                        listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8
                    }
                }
                Column(
                    modifier = pageModifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    SettingsSubPageHeaderBar(
                        title = stringResource(R.string.settings_entry_watermark_export),
                        isElevated = isScrolled,
                        onBack = { activeSubPage = null }
                    )
                    // Pinned live WYSIWYG watermark preview card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_sub_wm_live_preview),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
                        )
                        LiveWatermarkPreviewCard(
                            style = settings.watermarkPreviewStyle,
                            exportMode = settings.watermarkExportMode,
                            resolution = settings.watermarkExportResolution,
                            lookNameLanguage = settings.watermarkLookNameLanguage
                        )
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                    )
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 14.dp,
                            bottom = 28.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        item(key = "wm_style_picker") {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_wm_preview_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 16.dp)
                                )
                                WatermarkStyle.entries.chunked(2).forEach { rowItems ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        rowItems.forEach { style ->
                                            WatermarkStylePreviewCard(
                                                style = style,
                                                selected = settings.watermarkPreviewStyle == style,
                                                onClick = {
                                                    onUpdateSettings(settings.copy(watermarkPreviewStyle = style))
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.settings_wm_preview_sheet_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                        }

                        item(key = "wm_export_options") {
                            val haptic = LocalHapticFeedback.current
                            SettingsSection(title = stringResource(R.string.settings_sub_wm_export_section)) {
                                WatermarkExportMode.entries.forEachIndexed { idx, mode ->
                                    if (idx > 0) SettingsCardDivider()
                                    val selected = settings.watermarkExportMode == mode
                                    SettingsItemRow(
                                        icon = Icons.Rounded.SaveAlt,
                                        title = stringResource(mode.labelRes),
                                        subtitle = stringResource(mode.descriptionRes),
                                        activeBadge = selected,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdateSettings(settings.copy(watermarkExportMode = mode))
                                        },
                                        trailingContent = if (selected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.CheckCircle,
                                                    contentDescription = stringResource(R.string.common_selected),
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        } else {
                                            null
                                        }
                                    )
                                }
                                SettingsCardDivider()
                                val resOrig = stringResource(WatermarkExportResolution.ORIGINAL.labelRes)
                                val res4k = stringResource(WatermarkExportResolution.LIMIT_4K.labelRes)
                                val resOptions = remember(resOrig, res4k) {
                                    listOf(
                                        ExpressiveConnectedOption(label = resOrig),
                                        ExpressiveConnectedOption(label = res4k)
                                    )
                                }
                                SettingsItemRow(
                                    icon = Icons.Rounded.PhotoSizeSelectLarge,
                                    title = stringResource(R.string.settings_wm_export_res_title),
                                    subtitle = stringResource(settings.watermarkExportResolution.descriptionRes),
                                    trailingContent = {
                                        ExpressiveConnectedButtonGroup(
                                            options = resOptions,
                                            selectedIndex = if (settings.watermarkExportResolution == WatermarkExportResolution.LIMIT_4K) 1 else 0,
                                            onSelect = { idx ->
                                                val next = if (idx == 1) {
                                                    WatermarkExportResolution.LIMIT_4K
                                                } else {
                                                    WatermarkExportResolution.ORIGINAL
                                                }
                                                onUpdateSettings(settings.copy(watermarkExportResolution = next))
                                            },
                                            modifier = Modifier.width(164.dp)
                                        )
                                    }
                                )
                                SettingsCardDivider()
                                val langEn = stringResource(WatermarkLookNameLanguage.ENGLISH.labelRes)
                                val langZh = stringResource(WatermarkLookNameLanguage.CHINESE.labelRes)
                                val lookLangOptions = remember(langEn, langZh) {
                                    listOf(
                                        ExpressiveConnectedOption(label = langEn),
                                        ExpressiveConnectedOption(label = langZh)
                                    )
                                }
                                SettingsItemRow(
                                    icon = Icons.Rounded.Language,
                                    title = stringResource(R.string.settings_wm_look_lang_title),
                                    subtitle = stringResource(settings.watermarkLookNameLanguage.descriptionRes),
                                    trailingContent = {
                                        ExpressiveConnectedButtonGroup(
                                            options = lookLangOptions,
                                            selectedIndex = if (settings.watermarkLookNameLanguage == WatermarkLookNameLanguage.CHINESE) 1 else 0,
                                            onSelect = { idx ->
                                                val next = if (idx == 1) {
                                                    WatermarkLookNameLanguage.CHINESE
                                                } else {
                                                    WatermarkLookNameLanguage.ENGLISH
                                                }
                                                onUpdateSettings(settings.copy(watermarkLookNameLanguage = next))
                                            },
                                            modifier = Modifier.width(164.dp)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            SettingsSubPage.APPEARANCE_EXPERIENCE -> {
                SettingsSubPageScaffold(
                    title = stringResource(R.string.settings_entry_appearance_exp),
                    onBack = { activeSubPage = null },
                    modifier = pageModifier
                ) {
                    item(key = "appearance_experience_card") {
                        SettingsSectionCard {
                            SettingsActionRow(
                                icon = Icons.Rounded.Language,
                                title = stringResource(R.string.settings_language_title),
                                subtitle = stringResource(currentLanguage.labelRes),
                                onClick = { activeModal = SettingsModal.Language }
                            )
                            SettingsCardDivider()
                            SettingsSwitchRow(
                                icon = Icons.Rounded.BrightnessHigh,
                                title = stringResource(R.string.settings_keep_screen_on_title),
                                subtitle = stringResource(R.string.settings_keep_screen_on_sub),
                                checked = settings.keepScreenOn,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(keepScreenOn = it))
                                }
                            )
                            SettingsCardDivider()
                            SettingsSwitchRow(
                                icon = Icons.Rounded.Vibration,
                                title = stringResource(R.string.settings_haptic_title),
                                subtitle = stringResource(R.string.settings_haptic_sub),
                                checked = settings.enableHapticFeedback,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(enableHapticFeedback = it))
                                }
                            )
                        }
                    }
                }
            }

            SettingsSubPage.ADVANCED_DIAGNOSTICS -> {
                val isOtgHealthRunning = otgHealthState is OtgHealthUiState.Running
                val isOtgBenchRunning = isRunningDiagnostics && diagReportKind == DiagReportKind.OTG_BENCHMARK
                val isUsbProbeRunning = isRunningDiagnostics && diagReportKind == DiagReportKind.USB_RAW_PROBE

                SettingsSubPageScaffold(
                    title = stringResource(R.string.settings_advanced_title),
                    onBack = { activeSubPage = null },
                    modifier = pageModifier
                ) {
                    item(key = "adv_storage_card") {
                        SettingsSection(title = stringResource(R.string.settings_sub_adv_storage_section)) {
                            SettingsActionRow(
                                icon = Icons.Rounded.CloudDownload,
                                title = stringResource(R.string.settings_plugin_mirror_title),
                                subtitle = if (settings.githubMirrorPrefix.isBlank()) {
                                    stringResource(R.string.settings_plugin_mirror_auto_sub)
                                } else {
                                    settings.githubMirrorPrefix
                                },
                                onClick = { activeModal = SettingsModal.PluginMirror }
                            )
                            SettingsCardDivider()
                            SettingsActionRow(
                                icon = Icons.Rounded.SdCard,
                                title = stringResource(R.string.settings_all_files_title),
                                subtitle = if (hasAllFilesAccess) {
                                    stringResource(R.string.settings_all_files_granted_sub)
                                } else {
                                    stringResource(R.string.settings_all_files_open_sub)
                                },
                                highlightBadge = !hasAllFilesAccess,
                                onClick = onRequestAllFilesAccess
                            )
                        }
                    }

                    item(key = "adv_diagnostics_card") {
                        SettingsSection(title = stringResource(R.string.settings_sub_adv_diag_section)) {
                            SettingsActionRow(
                                icon = Icons.Rounded.Speed,
                                title = stringResource(R.string.settings_otg_health_title),
                                subtitle = when {
                                    isOtgHealthRunning -> stringResource(R.string.settings_summary_otg_health_running)
                                    lastOtgHealthRecord != null -> lastOtgHealthRecord.formatSummary()
                                    else -> stringResource(R.string.settings_otg_health_default_sub)
                                },
                                isLoading = isOtgHealthRunning,
                                clickableWhileLoading = true,
                                onClick = { activeModal = SettingsModal.OtgHealth }
                            )
                            SettingsCardDivider()
                            SettingsActionRow(
                                icon = Icons.Rounded.BugReport,
                                title = stringResource(R.string.settings_otg_diag_title),
                                subtitle = if (isOtgBenchRunning) {
                                    diagProgress.ifBlank { stringResource(R.string.settings_otg_diag_running) }
                                } else {
                                    stringResource(R.string.settings_otg_diag_sub)
                                },
                                isLoading = isOtgBenchRunning,
                                clickableWhileLoading = true,
                                onClick = {
                                    activeModal = SettingsModal.OtgDiag
                                    val hasOwnReport = diagReportKind == DiagReportKind.OTG_BENCHMARK && diagReport.isNotBlank()
                                    if (!isRunningDiagnostics && !hasOwnReport) {
                                        onRunDiagnostics()
                                    }
                                }
                            )
                            SettingsCardDivider()
                            SettingsActionRow(
                                icon = Icons.Rounded.Usb,
                                title = stringResource(R.string.settings_usb_stress_title),
                                subtitle = if (isUsbProbeRunning) {
                                    diagProgress.ifBlank { stringResource(R.string.settings_usb_stress_running) }
                                } else {
                                    stringResource(R.string.settings_usb_stress_sub)
                                },
                                isLoading = isUsbProbeRunning,
                                clickableWhileLoading = true,
                                onClick = { activeModal = SettingsModal.UsbProbe }
                            )
                        }
                    }
                }
            }

            SettingsSubPage.ABOUT -> {
                SettingsSubPageScaffold(
                    title = stringResource(R.string.settings_about_title),
                    onBack = { activeSubPage = null },
                    modifier = pageModifier
                ) {
                    item(key = "about_identity") {
                        val cardPickColors = LocalCardPickColors.current
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = cardPickColors.floatingCardSurface,
                            border = cardPickColors.floatingCardBorder,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(cardPickColors.slate.container)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = cardPickColors.slate.onContainer,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = cardPickColors.slate.container
                                ) {
                                    Text(
                                        text = stringResource(R.string.settings_about_version_label, appVersionName),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cardPickColors.slate.onContainer,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.settings_about_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    item(key = "about_updates") {
                        val updateStage = appUpdateState.stage
                        val updateRowSubtitle = when (updateStage) {
                            is AppUpdateStage.Checking ->
                                stringResource(R.string.settings_check_update_sub_checking)
                            is AppUpdateStage.Downloading, is AppUpdateStage.Verifying ->
                                stringResource(
                                    R.string.settings_check_update_sub_downloading,
                                    appUpdateState.availableRelease?.tagName.orEmpty()
                                )
                            is AppUpdateStage.ReadyToInstall ->
                                stringResource(R.string.settings_check_update_sub_ready, updateStage.release.tagName)
                            is AppUpdateStage.AwaitingInstallPermission ->
                                stringResource(R.string.settings_check_update_sub_ready, updateStage.release.tagName)
                            else -> {
                                val avail = appUpdateState.availableRelease
                                if (avail != null) {
                                    stringResource(R.string.settings_check_update_sub_available, avail.tagName)
                                } else {
                                    stringResource(R.string.settings_check_update_sub_current, appVersionName)
                                }
                            }
                        }
                        val cardPickColors = LocalCardPickColors.current
                        SettingsSection(title = stringResource(R.string.settings_about_updates_section)) {
                            SettingsActionRow(
                                icon = Icons.Rounded.SystemUpdate,
                                title = stringResource(R.string.settings_check_update_title),
                                subtitle = updateRowSubtitle,
                                isLoading = appUpdateState.isChecking || appUpdateState.isDownloading,
                                clickableWhileLoading = appUpdateState.isDownloading,
                                badgeContainerColor = cardPickColors.slate.container,
                                badgeContentColor = cardPickColors.slate.onContainer,
                                showErrorDot = appUpdateState.hasAvailableUpdate,
                                subtitleColor = if (appUpdateState.hasAvailableUpdate) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    null
                                },
                                onClick = {
                                    if (appUpdateState.hasAvailableUpdate || appUpdateState.isDownloading) {
                                        onOpenAppUpdateDialog()
                                    } else {
                                        onCheckAppUpdate()
                                    }
                                }
                            )
                            SettingsCardDivider()
                            SettingsSwitchRow(
                                icon = Icons.Rounded.Sync,
                                title = stringResource(R.string.settings_auto_check_updates_title),
                                subtitle = stringResource(R.string.settings_auto_check_updates_sub),
                                checked = settings.autoCheckAppUpdates,
                                onCheckedChange = {
                                    onUpdateSettings(settings.copy(autoCheckAppUpdates = it))
                                }
                            )
                        }
                    }

                    item(key = "about_highlights") {
                        SettingsSection(title = stringResource(R.string.settings_about_highlights_title)) {
                            SettingsItemRow(
                                icon = Icons.Rounded.Usb,
                                title = stringResource(R.string.settings_about_feat_usb),
                                subtitle = stringResource(R.string.settings_usb_direct_title)
                            )
                            SettingsCardDivider()
                            SettingsItemRow(
                                icon = if (FeatureFlags.ENABLE_AI_SCORING) Icons.Rounded.AutoAwesome else Icons.Rounded.Layers,
                                title = stringResource(
                                    if (FeatureFlags.ENABLE_AI_SCORING) R.string.settings_about_feat_burst
                                    else R.string.settings_burst_fold_sub
                                ),
                                subtitle = stringResource(
                                    if (FeatureFlags.ENABLE_AI_SCORING) R.string.settings_entry_burst_ai
                                    else R.string.settings_burst_fold_title
                                )
                            )
                            SettingsCardDivider()
                            SettingsItemRow(
                                icon = Icons.Rounded.Extension,
                                title = stringResource(R.string.settings_about_feat_plugin),
                                subtitle = stringResource(R.string.nav_plugins)
                            )
                            SettingsCardDivider()
                            SettingsItemRow(
                                icon = Icons.Rounded.Palette,
                                title = stringResource(R.string.settings_about_feat_watermark),
                                subtitle = stringResource(R.string.settings_entry_watermark_export)
                            )
                        }
                    }

                    item(key = "about_license") {
                        SettingsSectionCard {
                            SettingsItemRow(
                                icon = Icons.Rounded.Description,
                                title = stringResource(R.string.settings_about_license_title),
                                subtitle = stringResource(R.string.settings_about_license_value)
                            )
                        }
                    }
                }
            }

            SettingsSubPage.USB_REMOTE_TRANSFER -> {
                if (FeatureFlags.ENABLE_USB_REMOTE_TRANSFER) {
                    RemoteTransferScreen(
                        onBack = { activeSubPage = null },
                        keepDiscoveryOnExit = true,
                        disconnectOnExit = true,
                        modifier = pageModifier
                    )
                }
            }
            }
        }
    }

    SettingsModalHost(
        activeModal = activeModal,
        settings = settings,
        currentLanguage = currentLanguage,
        isRunningDiagnostics = isRunningDiagnostics,
        diagProgress = diagProgress,
        diagReport = diagReport,
        diagReportKind = diagReportKind,
        otgHealthState = otgHealthState,
        onUpdateSettings = onUpdateSettings,
        onChangeLanguage = onChangeLanguage,
        onRequestAllFilesAccess = onRequestAllFilesAccess,
        onRunDiagnostics = onRunDiagnostics,
        onRunUsbRawProbe = onRunUsbRawProbe,
        onCancelDiagnostics = onCancelDiagnostics,
        onRunOtgHealthCheck = onRunOtgHealthCheck,
        onCancelOtgHealthCheck = onCancelOtgHealthCheck,
        onResetOtgHealthState = onResetOtgHealthState,
        onShowMessage = onShowMessage,
        onDismiss = { activeModal = null }
    )
}

@Composable
private fun SettingsRootPage(
    settings: AppSettings,
    folderName: String,
    hasSource: Boolean,
    isUsbDirectActive: Boolean,
    hasAllFilesAccess: Boolean,
    cacheSizeBytes: Long,
    isRunningDiagnostics: Boolean,
    otgHealthState: OtgHealthUiState,
    lastOtgHealthRecord: OtgHealthRecord?,
    currentLanguage: AppLanguage,
    appVersionName: String,
    hasAvailableUpdate: Boolean,
    availableUpdateTag: String,
    listState: LazyListState,
    onUpdateSettings: (AppSettings) -> Unit,
    onPickDirectory: () -> Unit,
    onClearCache: () -> Unit,
    onOpenSubPage: (SettingsSubPage) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val cardPickColors = LocalCardPickColors.current
    val statusBarTop = WindowInsets.statusBars.union(WindowInsets.displayCutout)
        .asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val surfaceColor = MaterialTheme.colorScheme.surface
    val statusBarFadeBrush = remember(surfaceColor) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to surfaceColor,
                0.38f to surfaceColor.copy(alpha = 0.85f),
                0.74f to surfaceColor.copy(alpha = 0.30f),
                1.00f to Color.Transparent
            )
        )
    }

    val sep = stringResource(R.string.settings_summary_sep)

    // Dynamic concise subtitles for every root entry row
    val previewSummary = buildList {
        add(stringResource(R.string.settings_summary_focus_prefix, stringResource(settings.focusPointDisplayMode.labelRes)))
        if (settings.rotateLandscapeInPortrait) add(stringResource(R.string.settings_summary_rotate_landscape))
        if (settings.autoLoadOriginal) add(stringResource(R.string.settings_summary_auto_original))
        if (settings.volumeKeyAction == VolumeKeyAction.NAVIGATE) add(stringResource(R.string.settings_summary_volume_nav))
    }.joinToString(sep)

    val ratingSummary = buildList {
        if (!settings.enableRatingTools) {
            add(stringResource(R.string.settings_summary_rating_off))
        } else {
            if (settings.enableQuickOneTapRating) {
                add(stringResource(R.string.settings_summary_quick_star, settings.quickRatingStar))
            } else {
                add(stringResource(R.string.settings_summary_rating_on))
            }
            if (settings.syncRatingToXmp) add(stringResource(R.string.settings_summary_xmp_on))
        }
        add(
            if (settings.linkedDeleteRelated) {
                stringResource(R.string.settings_summary_delete_raw_on)
            } else {
                stringResource(R.string.settings_summary_delete_raw_off)
            }
        )
    }.joinToString(sep)

    val burstSummary = if (!settings.enableBurstStacking) {
        stringResource(R.string.settings_summary_burst_off)
    } else {
        buildList {
            add(stringResource(settings.burstDetectionMode.labelRes))
            if (FeatureFlags.ENABLE_AI_SCORING) {
                add(
                    if (settings.enableBurstAutoScoring) {
                        stringResource(R.string.settings_summary_burst_ai_on)
                    } else {
                        stringResource(R.string.settings_summary_burst_ai_off)
                    }
                )
                if (settings.enableBurstAutoScoring && settings.enableBurstOriginalEyeRefine) {
                    add(stringResource(R.string.settings_portrait_refine_title))
                }
            }
        }.joinToString(sep)
    }

    val watermarkSummary = listOf(
        stringResource(settings.watermarkPreviewStyle.labelRes),
        stringResource(settings.watermarkExportMode.labelRes),
        stringResource(settings.watermarkExportResolution.labelRes),
        stringResource(settings.watermarkLookNameLanguage.labelRes)
    ).joinToString(sep)

    val appearanceSummary = buildList {
        add(stringResource(currentLanguage.labelRes))
        if (settings.keepScreenOn) add(stringResource(R.string.settings_summary_keep_screen_on))
        add(
            if (settings.enableHapticFeedback) {
                stringResource(R.string.settings_summary_haptic_on)
            } else {
                stringResource(R.string.settings_summary_haptic_off)
            }
        )
    }.joinToString(sep)

    val isDiagBusy = otgHealthState is OtgHealthUiState.Running || isRunningDiagnostics
    val advancedSummary = when {
        otgHealthState is OtgHealthUiState.Running -> stringResource(R.string.settings_summary_otg_health_running)
        isRunningDiagnostics -> stringResource(R.string.settings_summary_diag_running)
        else -> buildList {
            if (!hasAllFilesAccess && !settings.enableUsbDirectDrive) {
                add(stringResource(R.string.settings_summary_all_files_missing))
            }
            if (lastOtgHealthRecord != null) {
                add(lastOtgHealthRecord.formatSummary())
            }
        }.ifEmpty {
            listOf(stringResource(R.string.settings_summary_advanced_default))
        }.joinToString(sep)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceColor)
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = statusBarTop + 12.dp,
                bottom = navBarBottom + 132.dp
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Scrollable quick header: USB connection status pill + 3-segment theme capsule
            item(key = "settings_quick_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                // P1-10: do not leave Settings tab when launching directory picker
                                onPickDirectory()
                            },
                            shape = CircleShape,
                            color = when {
                                isUsbDirectActive -> cardPickColors.emerald.container
                                hasSource -> cardPickColors.slate.container
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            contentColor = when {
                                isUsbDirectActive -> cardPickColors.emerald.onContainer
                                hasSource -> cardPickColors.slate.onContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isUsbDirectActive) Icons.Rounded.Usb else Icons.Rounded.SdCard,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = when {
                                        isUsbDirectActive -> stringResource(R.string.settings_source_usb_direct)
                                        hasSource && folderName.isNotBlank() -> folderName
                                        else -> stringResource(R.string.settings_source_pick_folder)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    val themeOptions = listOf(
                        ExpressiveNavDestination(stringResource(R.string.theme_system), Icons.Rounded.BrightnessAuto),
                        ExpressiveNavDestination(stringResource(R.string.theme_light), Icons.Rounded.LightMode),
                        ExpressiveNavDestination(stringResource(R.string.theme_dark), Icons.Rounded.DarkMode)
                    )
                    val currentThemeIdx = when (settings.themeMode) {
                        AppThemeMode.SYSTEM -> 0
                        AppThemeMode.LIGHT -> 1
                        AppThemeMode.DARK -> 2
                    }
                    ExpressiveExpandingCapsuleGroup(
                        options = themeOptions,
                        selectedIndex = currentThemeIdx,
                        onSelect = { idx ->
                            val nextMode = when (idx) {
                                0 -> AppThemeMode.SYSTEM
                                1 -> AppThemeMode.LIGHT
                                else -> AppThemeMode.DARK
                            }
                            onUpdateSettings(settings.copy(themeMode = nextMode))
                        }
                    )
                }
            }

            // Group 1: 连接与存储 (3 rows) — Camera Blue icon badges
            item(key = "group_connection") {
                val g1Bg = MaterialTheme.colorScheme.primaryContainer
                val g1Fg = MaterialTheme.colorScheme.onPrimaryContainer
                SettingsSection(title = stringResource(R.string.settings_section_connection)) {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Usb,
                        title = stringResource(R.string.settings_usb_direct_title),
                        subtitle = when {
                            isUsbDirectActive -> stringResource(R.string.settings_usb_direct_on_sub)
                            settings.enableUsbDirectDrive -> stringResource(R.string.settings_usb_direct_waiting_sub)
                            else -> stringResource(R.string.settings_usb_direct_off_sub)
                        },
                        checked = settings.enableUsbDirectDrive,
                        badgeContainerColor = g1Bg,
                        badgeContentColor = g1Fg,
                        onCheckedChange = {
                            onUpdateSettings(settings.copy(enableUsbDirectDrive = it))
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.FolderOpen,
                        title = stringResource(R.string.settings_photo_folder_title),
                        subtitle = if (hasSource && folderName.isNotBlank()) {
                            stringResource(R.string.settings_photo_folder_current, folderName)
                        } else {
                            stringResource(R.string.settings_photo_folder_empty)
                        },
                        badgeContainerColor = g1Bg,
                        badgeContentColor = g1Fg,
                        // P1-10: do not leave Settings tab when launching directory picker
                        onClick = onPickDirectory
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.CleaningServices,
                        title = stringResource(R.string.settings_cache_title),
                        subtitle = if (cacheSizeBytes > 0L) {
                            stringResource(R.string.settings_cache_used, formatCacheSize(cacheSizeBytes))
                        } else {
                            stringResource(R.string.settings_cache_empty)
                        },
                        enabled = cacheSizeBytes > 0L,
                        badgeContainerColor = g1Bg,
                        badgeContentColor = g1Fg,
                        onClick = onClearCache
                    )
                    if (FeatureFlags.ENABLE_USB_REMOTE_TRANSFER) {
                        SettingsCardDivider()
                        SettingsActionRow(
                            icon = Icons.Rounded.Usb,
                            title = "USB 联机监看（实验）",
                            subtitle = "Sony α7C Mode 2 实时监看与传图",
                            badgeContainerColor = g1Bg,
                            badgeContentColor = g1Fg,
                            onClick = { onOpenSubPage(SettingsSubPage.USB_REMOTE_TRANSFER) }
                        )
                    }
                }
            }

            // Group 2: 选片与预览 (4 rows) — Emerald icon badges
            item(key = "group_culling") {
                val g2Bg = cardPickColors.emerald.container
                val g2Fg = cardPickColors.emerald.onContainer
                SettingsSection(title = stringResource(R.string.settings_section_culling)) {
                    SettingsGridColumnsRow(
                        columns = settings.safeGridColumns,
                        badgeContainerColor = g2Bg,
                        badgeContentColor = g2Fg,
                        onSelectColumns = { cols ->
                            onUpdateSettings(settings.copy(gridColumns = cols))
                        }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.CenterFocusWeak,
                        title = stringResource(R.string.settings_entry_preview_gestures),
                        subtitle = previewSummary,
                        badgeContainerColor = g2Bg,
                        badgeContentColor = g2Fg,
                        onClick = { onOpenSubPage(SettingsSubPage.PREVIEW_GESTURES) }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.StarOutline,
                        title = stringResource(R.string.settings_entry_rating_xmp),
                        subtitle = ratingSummary,
                        badgeContainerColor = g2Bg,
                        badgeContentColor = g2Fg,
                        onClick = { onOpenSubPage(SettingsSubPage.RATING_XMP) }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Layers,
                        title = stringResource(
                            if (FeatureFlags.ENABLE_AI_SCORING) R.string.settings_entry_burst_ai
                            else R.string.settings_burst_fold_title
                        ),
                        subtitle = burstSummary,
                        badgeContainerColor = g2Bg,
                        badgeContentColor = g2Fg,
                        onClick = { onOpenSubPage(SettingsSubPage.BURST_AI) }
                    )
                }
            }

            // Group 3: 水印与导出 (1 row) — Amber icon badge
            item(key = "group_watermark") {
                val g3Bg = cardPickColors.amber.container
                val g3Fg = cardPickColors.amber.onContainer
                SettingsSection(title = stringResource(R.string.settings_section_watermark)) {
                    SettingsActionRow(
                        icon = Icons.Rounded.AutoAwesome,
                        title = stringResource(R.string.settings_entry_watermark_export),
                        subtitle = watermarkSummary,
                        badgeContainerColor = g3Bg,
                        badgeContentColor = g3Fg,
                        onClick = { onOpenSubPage(SettingsSubPage.WATERMARK_EXPORT) }
                    )
                }
            }

            // Group 4: 通用与高级 (3 rows) — Neutral Slate icon badges (vermilion dot & prompt only on update)
            item(key = "group_general_advanced") {
                val g4Bg = cardPickColors.slate.container
                val g4Fg = cardPickColors.slate.onContainer
                SettingsSection(title = stringResource(R.string.settings_section_general_advanced)) {
                    SettingsActionRow(
                        icon = Icons.Rounded.Language,
                        title = stringResource(R.string.settings_entry_appearance_exp),
                        subtitle = appearanceSummary,
                        badgeContainerColor = g4Bg,
                        badgeContentColor = g4Fg,
                        onClick = { onOpenSubPage(SettingsSubPage.APPEARANCE_EXPERIENCE) }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Build,
                        title = stringResource(R.string.settings_advanced_title),
                        subtitle = advancedSummary,
                        highlightBadge = !hasAllFilesAccess && !settings.enableUsbDirectDrive && !isDiagBusy,
                        badgeContainerColor = g4Bg,
                        badgeContentColor = g4Fg,
                        isLoading = isDiagBusy,
                        clickableWhileLoading = true,
                        onClick = { onOpenSubPage(SettingsSubPage.ADVANCED_DIAGNOSTICS) }
                    )
                    SettingsCardDivider()
                    SettingsActionRow(
                        icon = Icons.Rounded.Info,
                        title = stringResource(R.string.settings_entry_about_version, appVersionName),
                        subtitle = if (hasAvailableUpdate && availableUpdateTag.isNotBlank()) {
                            stringResource(R.string.app_update_new_version_found, availableUpdateTag)
                        } else {
                            stringResource(R.string.settings_about_sub)
                        },
                        badgeContainerColor = g4Bg,
                        badgeContentColor = g4Fg,
                        showErrorDot = hasAvailableUpdate,
                        subtitleColor = if (hasAvailableUpdate) MaterialTheme.colorScheme.error else null,
                        onClick = { onOpenSubPage(SettingsSubPage.ABOUT) }
                    )
                }
            }
        }

        // Status bar scrim overlay (zero body height): prevents scrolling items from colliding with status bar icons
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .zIndex(2f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(statusBarTop + 4.dp)
                    .background(surfaceColor)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .background(statusBarFadeBrush)
            )
        }
    }
}

@Composable
private fun SettingsSubPageScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit
) {
    val isScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8
        }
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        SettingsSubPageHeaderBar(
            title = title,
            isElevated = isScrolled,
            onBack = onBack
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding(),
            content = content
        )
    }
}

@Composable
private fun SettingsSubPageHeaderBar(
    title: String,
    isElevated: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val headerBg by animateColorAsState(
        targetValue = if (isElevated) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = ExpressiveMotion.EffectsColor,
        label = "settingsSubHeaderBg"
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(headerBg)
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.common_back),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, bottom = 10.dp)
        )
        SettingsSectionCard(content = content)
    }
}

@Composable
private fun SettingsSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val cardPickColors = LocalCardPickColors.current
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cardPickColors.floatingCardSurface,
        border = cardPickColors.floatingCardBorder,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SettingsCardDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        modifier = modifier.padding(horizontal = 16.dp)
    )
}

@Composable
private fun SettingsExpressiveIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    containerColor: Color? = null,
    contentColor: Color? = null,
    showErrorDot: Boolean = false
) {
    val targetBg = containerColor
        ?: if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val targetFg = contentColor
        ?: if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val bgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = ExpressiveMotion.EffectsColor,
        label = "settingsBadgeBg"
    )
    val fgColor by animateColorAsState(
        targetValue = targetFg,
        animationSpec = ExpressiveMotion.EffectsColor,
        label = "settingsBadgeFg"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (active) 1.08f else 1.0f,
        animationSpec = ExpressiveMotion.SpatialFast,
        label = "settingsBadgeScale"
    )
    Box(modifier = modifier.size(40.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
                .clip(RoundedCornerShape(14.dp))
                .background(bgColor)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(20.dp)
            )
        }
        if (showErrorDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(LocalCardPickColors.current.floatingCardSurface)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error)
            )
        }
    }
}

/**
 * Single unified settings row skeleton shared across switches, navigation entries,
 * info rows, and inline segmented controls.
 */
@Composable
private fun SettingsItemRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    activeBadge: Boolean = false,
    badgeContainerColor: Color? = null,
    badgeContentColor: Color? = null,
    showErrorDot: Boolean = false,
    subtitleColor: Color? = null,
    enabled: Boolean = true,
    clickable: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .then(
                if (onClick != null) {
                    Modifier.clickable(enabled = enabled && clickable) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        SettingsExpressiveIconBadge(
            icon = icon,
            active = activeBadge,
            containerColor = badgeContainerColor,
            contentColor = badgeContentColor,
            showErrorDot = showErrorDot
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor ?: MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(12.dp))
            trailingContent()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    badgeContainerColor: Color? = null,
    badgeContentColor: Color? = null,
    enabled: Boolean = true
) {
    val haptic = LocalHapticFeedback.current
    SettingsItemRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        activeBadge = checked,
        badgeContainerColor = badgeContainerColor,
        badgeContentColor = badgeContentColor,
        enabled = enabled,
        onClick = { onCheckedChange(!checked) },
        modifier = modifier,
        trailingContent = {
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange(it)
                }
            )
        }
    )
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    clickableWhileLoading: Boolean = false,
    highlightBadge: Boolean = false,
    badgeContainerColor: Color? = null,
    badgeContentColor: Color? = null,
    showErrorDot: Boolean = false,
    subtitleColor: Color? = null
) {
    val trailing: (@Composable () -> Unit)? = when {
        isLoading -> {
            { ExpressiveWavyLoadingIndicator(size = 24.dp) }
        }
        enabled -> {
            {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        else -> null
    }
    SettingsItemRow(
        icon = icon,
        title = title,
        subtitle = subtitle,
        activeBadge = highlightBadge,
        badgeContainerColor = badgeContainerColor,
        badgeContentColor = badgeContentColor,
        showErrorDot = showErrorDot,
        subtitleColor = subtitleColor,
        enabled = enabled,
        clickable = !isLoading || clickableWhileLoading,
        onClick = onClick,
        trailingContent = trailing,
        modifier = modifier
    )
}

@Composable
private fun SettingsGridColumnsRow(
    columns: Int,
    onSelectColumns: (Int) -> Unit,
    modifier: Modifier = Modifier,
    badgeContainerColor: Color? = null,
    badgeContentColor: Color? = null
) {
    val label3 = stringResource(R.string.settings_grid_3cols)
    val label4 = stringResource(R.string.settings_grid_4cols)
    val colOptions = remember(label3, label4) {
        listOf(
            ExpressiveConnectedOption(label = label3),
            ExpressiveConnectedOption(label = label4)
        )
    }
    SettingsItemRow(
        icon = Icons.Rounded.GridView,
        title = stringResource(R.string.settings_grid_columns_title),
        subtitle = stringResource(R.string.settings_grid_columns_sub),
        badgeContainerColor = badgeContainerColor,
        badgeContentColor = badgeContentColor,
        modifier = modifier,
        trailingContent = {
            ExpressiveConnectedButtonGroup(
                options = colOptions,
                selectedIndex = if (columns == 4) 1 else 0,
                onSelect = { idx -> onSelectColumns(if (idx == 1) 4 else 3) },
                modifier = Modifier.width(144.dp)
            )
        }
    )
}

@Composable
private fun QuickRatingStarSection(
    selectedStar: Int,
    onSelectStar: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_quick_rate_default_star),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        val starOptions = remember {
            (1..5).map { star -> ExpressiveConnectedOption(label = "${star}★") }
        }
        ExpressiveConnectedButtonGroup(
            options = starOptions,
            selectedIndex = (selectedStar - 1).coerceIn(0, 4),
            onSelect = { idx -> onSelectStar(idx + 1) }
        )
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
