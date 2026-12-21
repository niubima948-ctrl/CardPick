package com.cardpick.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cardpick.app.FeatureFlags
import com.cardpick.app.R
import com.cardpick.app.data.AppLanguage
import com.cardpick.app.data.AppReleaseInfo
import com.cardpick.app.data.AppSettings
import com.cardpick.app.data.AppUpdateParser
import java.util.Locale
import com.cardpick.app.data.BurstDetectionMode
import com.cardpick.app.data.FocusPointDisplayMode
import com.cardpick.app.data.OtgHealthLevel
import com.cardpick.app.data.OtgHealthMode
import com.cardpick.app.data.PortraitWeightPreset
import com.cardpick.app.data.UsbDirectWriteMode
import com.cardpick.app.data.UsbProbeMode

/**
 * Single mutually-exclusive modal state for SettingsScreen.
 * Prevents overlapping sheets/dialogs and preserves active modal across configuration changes.
 */
internal sealed interface SettingsModal {
    val key: String

    data object Language : SettingsModal { override val key = "language" }
    data object UsbWriteMode : SettingsModal { override val key = "usb_write_mode" }
    data object PluginMirror : SettingsModal { override val key = "plugin_mirror" }
    data object FocusPoint : SettingsModal { override val key = "focus_point" }
    data object BurstMode : SettingsModal { override val key = "burst_mode" }
    data object BurstWeights : SettingsModal { override val key = "burst_weights" }
    data object OtgHealth : SettingsModal { override val key = "otg_health" }
    data object OtgDiag : SettingsModal { override val key = "otg_diag" }
    data object UsbProbe : SettingsModal { override val key = "usb_probe" }

    companion object {
        val Saver: Saver<SettingsModal?, String> = Saver(
            save = { it?.key.orEmpty() },
            restore = { saved ->
                when (saved) {
                    Language.key -> Language
                    UsbWriteMode.key -> UsbWriteMode
                    PluginMirror.key -> PluginMirror
                    FocusPoint.key -> FocusPoint
                    BurstMode.key -> BurstMode
                    BurstWeights.key -> BurstWeights
                    OtgHealth.key -> OtgHealth
                    OtgDiag.key -> OtgDiag
                    UsbProbe.key -> UsbProbe
                    else -> null
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsModalHost(
    activeModal: SettingsModal?,
    settings: AppSettings,
    currentLanguage: AppLanguage,
    isRunningDiagnostics: Boolean,
    diagProgress: String,
    diagReport: String,
    diagReportKind: DiagReportKind,
    otgHealthState: OtgHealthUiState,
    onUpdateSettings: (AppSettings) -> Unit,
    onChangeLanguage: (AppLanguage) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onRunUsbRawProbe: (UsbProbeMode) -> Unit,
    onCancelDiagnostics: () -> Unit,
    onRunOtgHealthCheck: (OtgHealthMode) -> Unit,
    onCancelOtgHealthCheck: () -> Unit,
    onResetOtgHealthState: () -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (activeModal == null) return

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val clipboardManager = LocalClipboardManager.current

    when (activeModal) {
        SettingsModal.Language -> {
            ExpressiveSelectionBottomSheet(
                title = stringResource(R.string.settings_language_title),
                options = AppLanguage.entries,
                selected = currentLanguage,
                labelOf = { context.getString(it.labelRes) },
                descriptionOf = { null },
                onSelect = { lang ->
                    onDismiss()
                    if (lang != currentLanguage) {
                        onChangeLanguage(lang)
                    }
                },
                onDismiss = onDismiss
            )
        }

        SettingsModal.UsbWriteMode -> {
            ExpressiveSelectionBottomSheet(
                title = stringResource(R.string.settings_direct_write_mode_title),
                options = UsbDirectWriteMode.entries,
                selected = settings.usbDirectWriteMode,
                labelOf = { context.getString(it.labelRes) },
                descriptionOf = { context.getString(it.descriptionRes) },
                footnote = stringResource(R.string.settings_direct_write_footnote),
                onSelect = { option ->
                    onUpdateSettings(settings.copy(usbDirectWriteMode = option))
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }

        SettingsModal.FocusPoint -> {
            ExpressiveSelectionBottomSheet(
                title = stringResource(R.string.settings_focus_point_title),
                options = FocusPointDisplayMode.entries,
                selected = settings.focusPointDisplayMode,
                labelOf = { context.getString(it.labelRes) },
                descriptionOf = { context.getString(it.descriptionRes) },
                onSelect = { option ->
                    onUpdateSettings(settings.copy(focusPointDisplayMode = option))
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }

        SettingsModal.BurstMode -> {
            ExpressiveSelectionBottomSheet(
                title = stringResource(R.string.settings_burst_mode_title),
                options = BurstDetectionMode.entries,
                selected = settings.burstDetectionMode,
                labelOf = { context.getString(it.labelRes) },
                descriptionOf = { context.getString(it.descriptionRes) },
                onSelect = { option ->
                    onUpdateSettings(settings.copy(burstDetectionMode = option))
                    onDismiss()
                },
                onDismiss = onDismiss
            )
        }

        SettingsModal.BurstWeights -> {
            if (!FeatureFlags.ENABLE_AI_SCORING) return
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                sheetState = sheetState,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_portrait_pref_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    BurstScoringWeightsSection(
                        settings = settings,
                        onUpdateSettings = onUpdateSettings
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateSettings(
                                        settings.copy(enableBurstOriginalEyeRefine = !settings.enableBurstOriginalEyeRefine)
                                    )
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_portrait_refine_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.settings_portrait_refine_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = settings.enableBurstOriginalEyeRefine,
                                onCheckedChange = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateSettings(settings.copy(enableBurstOriginalEyeRefine = it))
                                }
                            )
                        }
                    }
                    Button(
                        onClick = onDismiss,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(stringResource(R.string.common_done), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        SettingsModal.PluginMirror -> {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            var draftMirror by remember(settings.githubMirrorPrefix) {
                mutableStateOf(settings.githubMirrorPrefix)
            }
            ModalBottomSheet(
                onDismissRequest = onDismiss,
                sheetState = sheetState,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_plugin_mirror_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_plugin_mirror_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = draftMirror,
                        onValueChange = { draftMirror = it },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        label = { Text(stringResource(R.string.settings_plugin_mirror_hint)) },
                        placeholder = { Text("https://gh-proxy.org/") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = {
                                onUpdateSettings(settings.copy(githubMirrorPrefix = ""))
                                onDismiss()
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Text(stringResource(R.string.settings_plugin_mirror_reset))
                        }
                        Button(
                            onClick = {
                                onUpdateSettings(settings.copy(githubMirrorPrefix = draftMirror.trim()))
                                onDismiss()
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Text(stringResource(R.string.common_save), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        SettingsModal.OtgHealth -> {
            OtgHealthCheckBottomSheet(
                state = otgHealthState,
                directDriveEnabled = settings.enableUsbDirectDrive,
                onStartCheck = { mode -> onRunOtgHealthCheck(mode) },
                onCancelCheck = { onCancelOtgHealthCheck() },
                onEnableDirectDrive = {
                    if (!settings.enableUsbDirectDrive) {
                        onUpdateSettings(settings.copy(enableUsbDirectDrive = true))
                    }
                    onDismiss()
                    onResetOtgHealthState()
                },
                onRequestAllFilesAccess = {
                    onDismiss()
                    onResetOtgHealthState()
                    onRequestAllFilesAccess()
                },
                onDismiss = {
                    onDismiss()
                    onResetOtgHealthState()
                }
            )
        }

        SettingsModal.OtgDiag -> {
            val isOtgRunning = isRunningDiagnostics && diagReportKind == DiagReportKind.OTG_BENCHMARK
            val isOtherRunning = isRunningDiagnostics && diagReportKind != DiagReportKind.OTG_BENCHMARK
            val otgReport = if (diagReportKind == DiagReportKind.OTG_BENCHMARK) diagReport else ""

            AlertDialog(
                onDismissRequest = { if (!isOtgRunning) onDismiss() },
                title = {
                    Text(
                        text = stringResource(R.string.settings_otg_diag_title),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        when {
                            isOtgRunning -> {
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
                                        text = diagProgress.ifBlank { stringResource(R.string.settings_otg_diag_running) },
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            isOtherRunning -> {
                                Text(
                                    text = stringResource(R.string.settings_diag_other_running),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            otgReport.isNotBlank() -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(280.dp)
                                ) {
                                    Text(
                                        text = otgReport,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        modifier = Modifier
                                            .verticalScroll(rememberScrollState())
                                            .padding(10.dp)
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = stringResource(R.string.settings_otg_diag_idle),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    when {
                        isOtgRunning -> {
                            TextButton(onClick = onCancelDiagnostics) {
                                Text(stringResource(R.string.common_stop))
                            }
                        }
                        isOtherRunning -> {
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.common_close))
                            }
                        }
                        otgReport.isNotBlank() -> {
                            Button(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(otgReport))
                                    onShowMessage(context.getString(R.string.settings_otg_diag_copied))
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.common_copy))
                            }
                        }
                        else -> {
                            Button(onClick = onRunDiagnostics) {
                                Text(stringResource(R.string.settings_otg_diag_start))
                            }
                        }
                    }
                },
                dismissButton = {
                    if (!isOtgRunning && !isOtherRunning) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (otgReport.isNotBlank()) {
                                TextButton(onClick = onRunDiagnostics) {
                                    Text(stringResource(R.string.settings_otg_diag_rerun))
                                }
                            }
                            TextButton(onClick = onDismiss) {
                                Text(stringResource(R.string.common_close))
                            }
                        }
                    }
                }
            )
        }

        SettingsModal.UsbProbe -> {
            val isProbeRunning = isRunningDiagnostics && diagReportKind == DiagReportKind.USB_RAW_PROBE
            val isOtherRunning = isRunningDiagnostics && diagReportKind != DiagReportKind.USB_RAW_PROBE
            val probeReport = if (diagReportKind == DiagReportKind.USB_RAW_PROBE) diagReport else ""

            AlertDialog(
                onDismissRequest = { if (!isProbeRunning) onDismiss() },
                title = {
                    Text(
                        text = stringResource(R.string.settings_usb_stress_title),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        when {
                            isProbeRunning -> {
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
                                        text = diagProgress.ifBlank { stringResource(R.string.settings_usb_stress_running) },
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = if (isOtherRunning) {
                                        stringResource(R.string.settings_diag_other_running)
                                    } else {
                                        stringResource(R.string.settings_usb_stress_idle)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    FilledTonalButton(
                                        onClick = { onRunUsbRawProbe(UsbProbeMode.QUICK) },
                                        enabled = !isOtherRunning,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(stringResource(R.string.settings_usb_stress_512mb), fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = { onRunUsbRawProbe(UsbProbeMode.ENDURANCE_4M) },
                                        enabled = !isOtherRunning,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(stringResource(R.string.settings_usb_stress_4min), fontSize = 12.sp)
                                    }
                                }
                                if (probeReport.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(240.dp)
                                    ) {
                                        Text(
                                            text = probeReport,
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
                    }
                },
                confirmButton = {
                    if (isProbeRunning) {
                        TextButton(onClick = onCancelDiagnostics) {
                            Text(stringResource(R.string.common_stop))
                        }
                    } else if (probeReport.isNotBlank() && !isOtherRunning) {
                        Button(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(probeReport))
                                onShowMessage(context.getString(R.string.settings_usb_stress_copied))
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.common_copy))
                        }
                    }
                },
                dismissButton = {
                    if (!isProbeRunning) {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.common_close))
                        }
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> ExpressiveSelectionBottomSheet(
    title: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    descriptionOf: (T) -> String?,
    footnote: String? = null,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEach { option ->
                    val isSelected = option == selected
                    val desc = descriptionOf(option)
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(option)
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = if (isSelected) {
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        } else {
                            null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = labelOf(option),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                                if (!desc.isNullOrBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                            if (isSelected) {
                                Spacer(Modifier.width(12.dp))
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = stringResource(R.string.common_selected),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
            if (!footnote.isNullOrBlank()) {
                Text(
                    text = footnote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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
                            text = stringResource(preset.labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                )
            }
        }
        WeightSliderRow(
            label = stringResource(R.string.settings_weight_sharpness),
            percentText = "$sharpPct%",
            value = settings.burstWeightSharpness,
            onValueChange = { v ->
                onUpdateSettings(settings.copy(burstWeightSharpness = v))
            }
        )
        WeightSliderRow(
            label = stringResource(R.string.settings_weight_eyes),
            percentText = "$eyesPct%",
            value = settings.burstWeightEyesOpen,
            onValueChange = { v ->
                onUpdateSettings(settings.copy(burstWeightEyesOpen = v))
            }
        )
        WeightSliderRow(
            label = stringResource(R.string.settings_weight_expression),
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
                            text = stringResource(R.string.settings_otg_health_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.otg_health_sheet_desc),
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
                                    text = stringResource(R.string.otg_health_quick_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.otg_health_quick_desc),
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
                                    text = stringResource(R.string.otg_health_deep_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.otg_health_deep_desc),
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
                            text = stringResource(R.string.otg_health_running_title, stringResource(state.mode.labelRes)),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.otg_health_running_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExpressiveLinearWavyProgress(
                            progress = (state.percent / 100f).coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth()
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
                            Text(stringResource(R.string.otg_health_cancel_test))
                        }
                    }
                }

                is OtgHealthUiState.Done -> {
                    val verdict = state.verdict
                    val (icon, tint, title, headline) = when (verdict.level) {
                        OtgHealthLevel.SEVERE -> Quadruple(
                            Icons.Rounded.ErrorOutline,
                            MaterialTheme.colorScheme.error,
                            stringResource(R.string.otg_health_res_severe_title),
                            stringResource(R.string.otg_health_res_severe_body)
                        )
                        OtgHealthLevel.MILD -> Quadruple(
                            Icons.Rounded.WarningAmber,
                            MaterialTheme.colorScheme.tertiary,
                            stringResource(R.string.otg_health_res_mild_title),
                            stringResource(R.string.otg_health_res_mild_body)
                        )
                        OtgHealthLevel.QUICK_PASS -> Quadruple(
                            Icons.Rounded.CheckCircle,
                            MaterialTheme.colorScheme.primary,
                            stringResource(R.string.otg_health_res_quick_pass_title),
                            stringResource(R.string.otg_health_res_quick_pass_body)
                        )
                        OtgHealthLevel.GOOD -> Quadruple(
                            Icons.Rounded.CheckCircle,
                            MaterialTheme.colorScheme.primary,
                            stringResource(R.string.otg_health_res_good_title),
                            stringResource(R.string.otg_health_res_good_body)
                        )
                        OtgHealthLevel.NO_SAMPLE -> Quadruple(
                            Icons.Rounded.Info,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            stringResource(R.string.otg_health_res_no_sample_title),
                            stringResource(R.string.otg_health_res_no_sample_body)
                        )
                        OtgHealthLevel.NO_PERMISSION -> Quadruple(
                            Icons.Rounded.Info,
                            MaterialTheme.colorScheme.tertiary,
                            stringResource(R.string.otg_health_res_no_perm_title),
                            stringResource(R.string.otg_health_res_no_perm_body)
                        )
                        OtgHealthLevel.NO_DEVICE -> Quadruple(
                            Icons.Rounded.Usb,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            stringResource(R.string.otg_health_res_no_device_title),
                            stringResource(R.string.otg_health_res_no_device_body)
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
                                        text = stringResource(R.string.otg_health_cold_replug_note),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else if (state.switchedFromDirectNote) {
                        Text(
                            text = stringResource(R.string.otg_health_cold_replug_note),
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
                                    Text(if (directDriveEnabled) stringResource(R.string.common_close) else stringResource(R.string.otg_health_btn_not_now))
                                }
                                Button(
                                    onClick = onEnableDirectDrive,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (directDriveEnabled) stringResource(R.string.otg_health_btn_keep_on) else stringResource(R.string.otg_health_btn_enable_direct))
                                }
                            }
                            OtgHealthLevel.MILD -> {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.otg_health_btn_keep_off))
                                }
                                Button(
                                    onClick = onEnableDirectDrive,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (directDriveEnabled) stringResource(R.string.otg_health_btn_keep_on) else stringResource(R.string.otg_health_btn_enable_direct))
                                }
                            }
                            OtgHealthLevel.QUICK_PASS -> {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.common_done))
                                }
                                FilledTonalButton(
                                    onClick = { onStartCheck(OtgHealthMode.DEEP) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.otg_health_mode_deep))
                                }
                            }
                            OtgHealthLevel.NO_PERMISSION -> {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.common_cancel))
                                }
                                Button(
                                    onClick = onRequestAllFilesAccess,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.otg_health_btn_grant))
                                }
                            }
                            OtgHealthLevel.NO_DEVICE -> {
                                OutlinedButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.common_close))
                                }
                                FilledTonalButton(
                                    onClick = { onStartCheck(OtgHealthMode.QUICK) },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(stringResource(R.string.common_retry))
                                }
                            }
                            OtgHealthLevel.GOOD, OtgHealthLevel.NO_SAMPLE -> {
                                Button(
                                    onClick = onDismiss,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(stringResource(R.string.common_done))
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

@Composable
internal fun AppUpdateDialog(
    updateState: AppUpdateUiState,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onRequestInstall: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onRetryCheck: () -> Unit,
    onIgnoreVersion: () -> Unit,
    onDismiss: () -> Unit
) {
    val stage = updateState.stage
    val isDownloading = updateState.isDownloading
    val release = updateState.availableRelease ?: when (stage) {
        is AppUpdateStage.Available -> stage.release
        is AppUpdateStage.Downloading -> stage.release
        is AppUpdateStage.Verifying -> stage.release
        is AppUpdateStage.ReadyToInstall -> stage.release
        is AppUpdateStage.AwaitingInstallPermission -> stage.release
        is AppUpdateStage.SecurityBlocked -> stage.release
        is AppUpdateStage.Error -> stage.release
        else -> null
    }

    val titleText = when (stage) {
        is AppUpdateStage.Checking -> stringResource(R.string.app_update_dialog_title_checking)
        is AppUpdateStage.Downloading, is AppUpdateStage.Verifying -> stringResource(R.string.app_update_dialog_title_downloading)
        is AppUpdateStage.ReadyToInstall -> stringResource(R.string.app_update_dialog_title_ready)
        is AppUpdateStage.AwaitingInstallPermission -> stringResource(R.string.app_update_dialog_title_permission)
        is AppUpdateStage.SecurityBlocked -> stringResource(R.string.app_update_dialog_title_blocked)
        is AppUpdateStage.Error -> stringResource(R.string.app_update_dialog_title_error)
        else -> stringResource(R.string.app_update_dialog_title)
    }

    val icon = when (stage) {
        is AppUpdateStage.ReadyToInstall -> Icons.Rounded.VerifiedUser
        is AppUpdateStage.AwaitingInstallPermission -> Icons.Rounded.WarningAmber
        is AppUpdateStage.SecurityBlocked, is AppUpdateStage.Error -> Icons.Rounded.ErrorOutline
        else -> Icons.Rounded.SystemUpdate
    }

    AlertDialog(
        onDismissRequest = { if (!isDownloading) onDismiss() },
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when (stage) {
                    is AppUpdateStage.SecurityBlocked, is AppUpdateStage.Error -> MaterialTheme.colorScheme.error
                    is AppUpdateStage.AwaitingInstallPermission -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.primary
                }
            )
        },
        title = {
            Text(
                text = titleText,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (release != null) {
                    AppUpdateReleaseHeader(release = release)
                }

                when (stage) {
                    is AppUpdateStage.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                strokeCap = StrokeCap.Round
                            )
                            Text(
                                text = stringResource(R.string.settings_check_update_sub_checking),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }

                    is AppUpdateStage.Available -> {
                        AppUpdateNotesBox(body = stage.release.body)
                    }

                    is AppUpdateStage.Downloading -> {
                        val hasTotal = stage.totalBytes > 0L
                        val fraction = if (hasTotal) {
                            (stage.downloadedBytes.toFloat() / stage.totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        if (hasTotal) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                            )
                            Text(
                                text = stringResource(
                                    R.string.app_update_progress_label,
                                    formatApkSize(stage.downloadedBytes),
                                    formatApkSize(stage.totalBytes),
                                    (fraction * 100f).toInt().coerceIn(0, 100)
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            LinearProgressIndicator(
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                            )
                            Text(
                                text = stringResource(
                                    R.string.app_update_progress_indeterminate,
                                    formatApkSize(stage.downloadedBytes)
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (stage.sourceLabel.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.app_update_source_label, stage.sourceLabel),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    is AppUpdateStage.Verifying -> {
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
                                text = stringResource(R.string.app_update_verifying),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    is AppUpdateStage.ReadyToInstall -> {
                        val shortHash = stage.release.resolvedSha256.orEmpty().take(12)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(
                                        R.string.app_update_verified_badge,
                                        if (shortHash.isNotEmpty()) shortHash else "OK"
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        if (stage.justGrantedPermission) {
                            Text(
                                text = stringResource(R.string.app_update_permission_granted_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        AppUpdateNotesBox(body = stage.release.body)
                    }

                    is AppUpdateStage.AwaitingInstallPermission -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.app_update_permission_guide),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    is AppUpdateStage.SecurityBlocked -> {
                        val msgRes = when (stage.reason) {
                            AppUpdateSecurityReason.MISSING_CHECKSUM -> R.string.app_update_err_missing_sha
                            AppUpdateSecurityReason.CHECKSUM_MISMATCH -> R.string.app_update_err_sha_mismatch
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(msgRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    is AppUpdateStage.Error -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stage.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    AppUpdateStage.Idle -> Unit
                }
            }
        },
        confirmButton = {
            when (stage) {
                is AppUpdateStage.Available -> {
                    Button(onClick = onStartDownload) {
                        Text(stringResource(R.string.app_update_btn_download))
                    }
                }
                is AppUpdateStage.Downloading -> {
                    TextButton(onClick = onCancelDownload) {
                        Text(stringResource(R.string.app_update_btn_cancel_download))
                    }
                }
                is AppUpdateStage.ReadyToInstall -> {
                    Button(onClick = onRequestInstall) {
                        Text(
                            stringResource(
                                if (stage.justGrantedPermission) R.string.app_update_btn_continue_install
                                else R.string.app_update_btn_install
                            )
                        )
                    }
                }
                is AppUpdateStage.AwaitingInstallPermission -> {
                    Button(onClick = onOpenPermissionSettings) {
                        Text(stringResource(R.string.app_update_permission_open_settings))
                    }
                }
                is AppUpdateStage.Error -> {
                    Button(
                        onClick = if (stage.release != null) onStartDownload else onRetryCheck
                    ) {
                        Text(stringResource(R.string.app_update_btn_retry))
                    }
                }
                is AppUpdateStage.SecurityBlocked -> {
                    if (stage.reason == AppUpdateSecurityReason.CHECKSUM_MISMATCH) {
                        Button(onClick = onStartDownload) {
                            Text(stringResource(R.string.app_update_btn_retry))
                        }
                    } else {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.common_close))
                        }
                    }
                }
                is AppUpdateStage.Checking, is AppUpdateStage.Verifying, AppUpdateStage.Idle -> Unit
            }
        },
        dismissButton = {
            when (stage) {
                is AppUpdateStage.Available -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (updateState.isSilentTrigger) {
                            TextButton(onClick = onIgnoreVersion) {
                                Text(stringResource(R.string.app_update_btn_ignore))
                            }
                        }
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.app_update_btn_later))
                        }
                    }
                }
                is AppUpdateStage.ReadyToInstall,
                is AppUpdateStage.AwaitingInstallPermission,
                is AppUpdateStage.Error -> {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.app_update_btn_later))
                    }
                }
                is AppUpdateStage.SecurityBlocked -> {
                    if (stage.reason == AppUpdateSecurityReason.CHECKSUM_MISMATCH) {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.common_close))
                        }
                    }
                }
                is AppUpdateStage.Checking, is AppUpdateStage.Downloading, is AppUpdateStage.Verifying, AppUpdateStage.Idle -> Unit
            }
        }
    )
}

@Composable
private fun AppUpdateReleaseHeader(release: AppReleaseInfo) {
    val dateStr = AppUpdateParser.formatPublishedDate(release.publishedAt)
    val metaParts = buildList {
        if (dateStr.isNotBlank()) {
            add(stringResource(R.string.app_update_meta_published, dateStr))
        }
        if (release.apkAsset.sizeBytes > 0L) {
            add(stringResource(R.string.app_update_meta_size, formatApkSize(release.apkAsset.sizeBytes)))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = release.tagName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            if (release.title.isNotBlank() && release.title != release.tagName) {
                Text(
                    text = release.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
        if (metaParts.isNotEmpty()) {
            Text(
                text = metaParts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AppUpdateNotesBox(body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.app_update_release_notes_label),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 200.dp)
        ) {
            Text(
                text = body.trim().ifBlank { stringResource(R.string.app_update_release_notes_empty) },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp)
            )
        }
    }
}

private fun formatApkSize(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
}
