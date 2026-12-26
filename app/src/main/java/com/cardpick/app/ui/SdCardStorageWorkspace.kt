package com.cardpick.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.cardpick.app.R
import com.cardpick.app.data.SdCardSafeCleanCore
import com.cardpick.app.data.SdSafeCleanStage
import com.cardpick.app.data.SdStorageScanResult
import kotlinx.coroutines.delay

internal data class StorageBarFractions(
    val media: Float,
    val picked: Float,
    val plugin: Float,
    val system: Float
) {
    val usedSum: Float get() = media + picked + plugin + system
}

/**
 * Pure proportional calculation for the horizontal segmented capacity bar.
 * Guarantees sum <= 1f and gives tiny non-zero buckets a subtle visible sliver.
 */
internal fun computeStorageBarFractions(result: SdStorageScanResult): StorageBarFractions {
    val mediaBytes = result.mediaBucket.totalBytes.coerceAtLeast(0L)
    val pickedBytes = result.pickedBucket.totalBytes.coerceAtLeast(0L)
    val pluginBytes = if (result.isPluginCard) result.pluginBucket.totalBytes.coerceAtLeast(0L) else 0L
    val systemBytes = result.systemOtherDisplayBytes.coerceAtLeast(0L)

    val denom = when {
        result.totalCapacityBytes != null && result.totalCapacityBytes > 0L -> result.totalCapacityBytes.toDouble()
        else -> (mediaBytes + pickedBytes + pluginBytes + systemBytes + (result.availableBytes ?: 0L))
            .coerceAtLeast(1L)
            .toDouble()
    }

    val minSliver = 0.014f
    fun raw(b: Long): Float = if (b <= 0L) 0f else (b.toDouble() / denom).toFloat().coerceIn(minSliver, 1f)

    var m = raw(mediaBytes)
    var p = raw(pickedBytes)
    var pl = raw(pluginBytes)
    var s = raw(systemBytes)
    val sum = m + p + pl + s
    if (sum > 1f) {
        val scale = 1f / sum
        m *= scale
        p *= scale
        pl *= scale
        s *= scale
    }
    return StorageBarFractions(media = m, picked = p, plugin = pl, system = s)
}

@Composable
internal fun SdCardStorageWorkspace(
    scanState: StorageScanUiState,
    safeCleanPhase: SafeCleanPhase,
    deleteLockedFiles: Boolean,
    isGlobalBusy: Boolean,
    isGlobalScanning: Boolean,
    isRunningDiagnostics: Boolean,
    onToggleDeleteLocked: (Boolean) -> Unit,
    onStartSafeClean: () -> Unit,
    onCancelSafeClean: () -> Unit,
    onDismissCleanResult: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showConfirmDialog by remember { mutableStateOf(false) }

    val readyResult = (scanState as? StorageScanUiState.Ready)?.result
    val canTriggerClean = readyResult != null &&
        !readyResult.isWriteProtected &&
        readyResult.effectiveDeletableFileCount(deleteLockedFiles) > 0 &&
        !isGlobalBusy &&
        !isGlobalScanning &&
        !isRunningDiagnostics

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
    ) {
        // Block 1: Merged Capacity Overview + Breakdown Card
        StorageCapacityAndBreakdownCard(
            scanState = scanState
        )

        // Block 2: Compact Notices & Safe Clean Options
        if (readyResult != null) {
            StorageOptionsSection(
                result = readyResult,
                deleteLockedFiles = deleteLockedFiles,
                isBusy = isGlobalBusy,
                onToggleDeleteLocked = onToggleDeleteLocked
            )

            // Block 3: Destructive Safe Clean CTA
            if (readyResult.isWriteProtected) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.storage_readonly_card_warn),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            val deletableCount = readyResult.effectiveDeletableFileCount(deleteLockedFiles)
            val deletableBytes = readyResult.effectiveDeletableBytes(deleteLockedFiles)
            val buttonLabel = if (deletableCount > 0) {
                stringResource(R.string.storage_clean_cta, SdCardSafeCleanCore.formatStorageSize(deletableBytes))
            } else {
                stringResource(R.string.storage_clean_empty_cta)
            }

            Button(
                onClick = { showConfirmDialog = true },
                enabled = canTriggerClean,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = buttonLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if ((isGlobalBusy || isGlobalScanning || isRunningDiagnostics) && safeCleanPhase !is SafeCleanPhase.Running) {
                Text(
                    text = stringResource(R.string.storage_clean_busy_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
        }
    }

    // 3-second countdown confirmation dialog
    if (showConfirmDialog && readyResult != null) {
        SafeCleanConfirmDialog(
            result = readyResult,
            deleteLockedFiles = deleteLockedFiles,
            onDismiss = { showConfirmDialog = false },
            onConfirm = {
                showConfirmDialog = false
                onStartSafeClean()
            }
        )
    }

    // Non-dismissible deterministic progress dialog
    when (safeCleanPhase) {
        is SafeCleanPhase.Running -> {
            SafeCleanProgressDialog(
                phase = safeCleanPhase,
                onCancel = onCancelSafeClean
            )
        }

        is SafeCleanPhase.Finished -> {
            SafeCleanResultDialog(
                phase = safeCleanPhase,
                onDismiss = onDismissCleanResult
            )
        }

        SafeCleanPhase.Idle -> Unit
    }
}

@Composable
private fun StorageCapacityAndBreakdownCard(
    scanState: StorageScanUiState
) {
    val cardPickColors = LocalCardPickColors.current
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cardPickColors.floatingCardSurface,
        border = cardPickColors.floatingCardBorder,
        modifier = Modifier.fillMaxWidth()
    ) {
        when (scanState) {
            StorageScanUiState.Idle,
            StorageScanUiState.Scanning -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.5.dp,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.storage_scanning_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            is StorageScanUiState.Error -> {
                Text(
                    text = scanState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)
                )
            }

            is StorageScanUiState.Ready -> {
                val result = scanState.result
                val used = result.usedCapacityBytes
                val total = result.totalCapacityBytes
                val avail = result.availableBytes

                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (total != null && used != null && avail != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Text(
                                    text = stringResource(
                                        R.string.storage_capacity_used_total,
                                        SdCardSafeCleanCore.formatStorageSize(used),
                                        SdCardSafeCleanCore.formatStorageSize(total)
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(
                                        R.string.storage_capacity_available,
                                        SdCardSafeCleanCore.formatStorageSize(avail)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (avail != null) {
                            Text(
                                text = stringResource(
                                    R.string.storage_capacity_degraded_avail,
                                    SdCardSafeCleanCore.formatStorageSize(avail),
                                    SdCardSafeCleanCore.formatStorageSize(result.scannedTotalBytes)
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    R.string.storage_capacity_degraded_scanned,
                                    SdCardSafeCleanCore.formatStorageSize(result.scannedTotalBytes)
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // Horizontal segmented capacity bar
                        val fractions = remember(result) { computeStorageBarFractions(result) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        ) {
                            if (fractions.media > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(fractions.media)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                            if (fractions.picked > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(fractions.picked)
                                        .fillMaxHeight()
                                        .background(cardPickColors.amber.accent)
                                )
                            }
                            if (fractions.plugin > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(fractions.plugin)
                                        .fillMaxHeight()
                                        .background(cardPickColors.emerald.accent)
                                )
                            }
                            if (fractions.system > 0f) {
                                Box(
                                    modifier = Modifier
                                        .weight(fractions.system)
                                        .fillMaxHeight()
                                        .background(MaterialTheme.colorScheme.outline)
                                )
                            }
                            val freeWeight = (1f - fractions.usedSum).coerceAtLeast(0f)
                            if (freeWeight > 0f) {
                                Spacer(modifier = Modifier.weight(freeWeight))
                            }
                        }
                    }

                    HorizontalDivider(
                        thickness = 0.8.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    StorageBucketRow(
                        dotColor = MaterialTheme.colorScheme.primary,
                        title = stringResource(R.string.storage_bucket_media),
                        value = stringResource(
                            R.string.storage_bucket_meta,
                            result.mediaBucket.fileCount,
                            SdCardSafeCleanCore.formatStorageSize(result.mediaBucket.totalBytes)
                        )
                    )
                    if (result.pickedBucket.fileCount > 0) {
                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        StorageBucketRow(
                            dotColor = cardPickColors.amber.accent,
                            title = stringResource(R.string.storage_bucket_picked),
                            value = stringResource(
                                R.string.storage_bucket_meta,
                                result.pickedBucket.fileCount,
                                SdCardSafeCleanCore.formatStorageSize(result.pickedBucket.totalBytes)
                            )
                        )
                    }
                    if (result.isPluginCard) {
                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                        StorageBucketRow(
                            dotColor = cardPickColors.emerald.accent,
                            title = stringResource(R.string.storage_bucket_plugin),
                            value = stringResource(
                                R.string.storage_bucket_meta,
                                result.pluginBucket.fileCount,
                                SdCardSafeCleanCore.formatStorageSize(result.pluginBucket.totalBytes)
                            )
                        )
                    }
                    HorizontalDivider(
                        thickness = 0.8.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    StorageBucketRow(
                        dotColor = MaterialTheme.colorScheme.outline,
                        title = stringResource(R.string.storage_bucket_system),
                        value = stringResource(
                            R.string.storage_bucket_meta_system,
                            SdCardSafeCleanCore.formatStorageSize(result.systemOtherDisplayBytes)
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageOptionsSection(
    result: SdStorageScanResult,
    deleteLockedFiles: Boolean,
    isBusy: Boolean,
    onToggleDeleteLocked: (Boolean) -> Unit
) {
    val cardPickColors = LocalCardPickColors.current

    // Single-line protection card (PLUGIN_CARD) vs Standard card amber card (STANDARD_CARD)
    if (result.isPluginCard) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardPickColors.emerald.container,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = cardPickColors.emerald.onContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.storage_whitelist_title),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = cardPickColors.emerald.onContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardPickColors.amber.container,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = cardPickColors.amber.onContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.storage_standard_card_warn_title),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = cardPickColors.amber.onContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    // Card Favorites warning card (only when non-empty, single-line)
    if (result.pickedBucket.fileCount > 0) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardPickColors.amber.container,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = cardPickColors.amber.onContainer,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(
                        R.string.storage_picked_warn_title,
                        result.pickedBucket.fileCount,
                        SdCardSafeCleanCore.formatStorageSize(result.pickedBucket.totalBytes)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = cardPickColors.amber.onContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    // Camera-locked files toggle row (shown only when locked files exist)
    if (result.totalLockedFileCount > 0) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cardPickColors.floatingCardSurface,
            border = cardPickColors.floatingCardBorder,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = cardPickColors.amber.accent,
                    modifier = Modifier.size(20.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.storage_locked_toggle_title),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            R.string.storage_locked_toggle_meta,
                            result.totalLockedFileCount,
                            SdCardSafeCleanCore.formatStorageSize(result.totalLockedBytes)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = deleteLockedFiles,
                    enabled = !isBusy,
                    onCheckedChange = onToggleDeleteLocked
                )
            }
        }
    }
}

@Composable
private fun StorageBucketRow(
    dotColor: Color,
    title: String,
    value: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SafeCleanConfirmDialog(
    result: SdStorageScanResult,
    deleteLockedFiles: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    var secondsLeft by remember { mutableIntStateOf(3) }
    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1_000L)
            secondsLeft--
        }
    }

    val deleteCount = result.effectiveDeletableFileCount(deleteLockedFiles)
    val deleteBytes = result.effectiveDeletableBytes(deleteLockedFiles)
    val cardPickColors = LocalCardPickColors.current

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteSweep,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text(stringResource(R.string.storage_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(
                        R.string.storage_confirm_summary,
                        SdCardSafeCleanCore.formatStorageSize(deleteBytes),
                        deleteCount
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (result.pickedBucket.fileCount > 0) {
                    Text(
                        text = stringResource(
                            R.string.storage_confirm_picked_warn,
                            result.pickedBucket.fileCount,
                            SdCardSafeCleanCore.formatStorageSize(result.pickedBucket.totalBytes)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = cardPickColors.amber.accent
                    )
                }
                if (result.totalLockedFileCount > 0) {
                    Text(
                        text = stringResource(
                            if (deleteLockedFiles) R.string.storage_confirm_locked_delete
                            else R.string.storage_confirm_locked_skip,
                            result.totalLockedFileCount
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (deleteLockedFiles) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(
                        if (result.isPluginCard) R.string.storage_confirm_whitelist_note
                        else R.string.storage_confirm_standard_note
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (result.isPluginCard) cardPickColors.emerald.accent else cardPickColors.amber.accent
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = secondsLeft == 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(
                    if (secondsLeft > 0) {
                        stringResource(R.string.storage_confirm_btn_countdown, secondsLeft)
                    } else {
                        stringResource(R.string.storage_confirm_btn)
                    }
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
private fun SafeCleanProgressDialog(
    phase: SafeCleanPhase.Running,
    onCancel: () -> Unit
) {
    val p = phase.progress
    val fraction = if (p.totalFiles > 0) {
        (p.deletedFiles.toFloat() / p.totalFiles.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val stageText = when (p.stage) {
        SdSafeCleanStage.PREPARING -> stringResource(R.string.storage_progress_stage_preparing)
        SdSafeCleanStage.CLEANING -> stringResource(R.string.storage_progress_stage_cleaning, p.currentRootName.ifBlank { "SD" })
        SdSafeCleanStage.SYNCING -> stringResource(R.string.storage_progress_stage_syncing)
        SdSafeCleanStage.CANCELLING -> stringResource(R.string.storage_progress_stage_cancelling)
    }

    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteSweep,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text(stringResource(R.string.storage_progress_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stageText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(
                        R.string.storage_progress_count,
                        p.deletedFiles,
                        p.totalFiles,
                        SdCardSafeCleanCore.formatStorageSize(p.freedBytes)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.storage_progress_keep_connected),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onCancel,
                enabled = !phase.isCancelling
            ) {
                Text(stringResource(R.string.storage_progress_cancel_btn))
            }
        }
    )
}

@Composable
private fun SafeCleanResultDialog(
    phase: SafeCleanPhase.Finished,
    onDismiss: () -> Unit
) {
    val r = phase.result
    val titleRes = when {
        r.cancelled -> R.string.storage_result_title_cancelled
        r.failedFiles > 0 -> R.string.storage_result_title_partial
        else -> R.string.storage_result_title_done
    }
    val cardPickColors = LocalCardPickColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (r.failedFiles > 0 || r.cancelled) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = when {
                    r.failedFiles > 0 -> MaterialTheme.colorScheme.error
                    r.cancelled -> cardPickColors.amber.accent
                    else -> cardPickColors.emerald.accent
                }
            )
        },
        title = { Text(stringResource(titleRes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.storage_result_freed, SdCardSafeCleanCore.formatStorageSize(r.freedBytes)),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.storage_result_deleted, r.deletedFiles),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (r.skippedLockedFiles > 0) {
                    Text(
                        text = stringResource(R.string.storage_result_skipped_locked, r.skippedLockedFiles),
                        style = MaterialTheme.typography.bodySmall,
                        color = cardPickColors.amber.accent
                    )
                }
                if (r.failedFiles > 0) {
                    Text(
                        text = stringResource(R.string.storage_result_failed, r.failedFiles),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (!r.errorMessage.isNullOrBlank()) {
                    Text(
                        text = r.errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(R.string.storage_result_done_btn))
            }
        }
    )
}
