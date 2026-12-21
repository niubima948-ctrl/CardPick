package com.cardpick.app.ui

import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cardpick.app.R
import com.cardpick.app.data.A7cModVersionComparison
import com.cardpick.app.data.A7cModsBackupMeta
import com.cardpick.app.data.A7cOnlineZvcPack
import com.cardpick.app.data.A7cPluginCardSnapshot
import com.cardpick.app.data.A7cPluginProtocol
import com.cardpick.app.data.A7cRemoteRelease
import com.cardpick.app.data.AssetLibraryItem
import com.cardpick.app.data.AssetLibraryScanResult
import com.cardpick.app.data.AssetLibraryWriteResult
import com.cardpick.app.data.PluginCardConnectionStatus
import com.cardpick.app.data.PluginFileEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PluginEmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val PluginEmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
private val PluginDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private data class PendingOverwriteImport(
    val sourceUri: Uri,
    val fileName: String,
    val targetDirName: String,
    val isMod: Boolean
)

private data class PendingBatchBinOverwrite(
    val targetDirName: String,
    val sourceEntries: List<Pair<Uri, String>> = emptyList(),
    val libraryItems: List<AssetLibraryItem> = emptyList(),
    val conflictNames: List<String>
)

private data class PendingDeletePluginFile(
    val fileName: String,
    val targetDirName: String,
    val isMod: Boolean
)

private data class PendingRenameBinFile(
    val targetDirName: String,
    val oldName: String,
    val existingNames: List<String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PluginToolboxScreen(
    snapshot: A7cPluginCardSnapshot,
    hasAllFilesAccess: Boolean,
    isLoading: Boolean,
    isBusy: Boolean,
    busyLabel: String,
    remoteRelease: A7cRemoteRelease?,
    isCheckingUpdate: Boolean,
    updateError: String?,
    localRecordedTag: String?,
    backupMeta: A7cModsBackupMeta?,
    isChecksumMirrorConfirmed: Boolean,
    modComparison: A7cModVersionComparison?,
    pendingUpdatePlan: PendingPluginUpdatePlan?,
    assetLibraryScan: AssetLibraryScanResult?,
    isLoadingAssetLibrary: Boolean,
    topPadding: Dp,
    onRequestAllFilesAccess: () -> Unit,
    onPickDirectory: () -> Unit,
    onRefresh: () -> Unit,
    onToggleSafeMode: (Boolean) -> Unit,
    onCreateMissingDirs: () -> Unit,
    onResolvePickedFileName: (Uri) -> String?,
    onCheckUpdate: () -> Unit,
    onConfirmMirrorChecksum: () -> Unit,
    onInstallRemoteUpdate: (Set<String>) -> Unit,
    onConfirmPluginUpdatePlan: (Set<String>) -> Unit,
    onDismissPluginUpdatePlan: () -> Unit,
    onRollbackMods: () -> Unit,
    onInstallOnlineZvcPack: (A7cOnlineZvcPack) -> Unit,
    onUninstallOnlineZvcPack: (List<String>) -> Unit,
    onLoadAssetLibrary: (String) -> Unit,
    onBindAssetLibraryTree: (Uri, String) -> Unit,
    onResetAssetLibraryToDefault: (String) -> Unit,
    onImportAssetLibraryItems: (String, List<AssetLibraryItem>, Boolean) -> Unit,
    onSaveConvertedSoundToLibrary: suspend (String, ByteArray) -> Result<AssetLibraryWriteResult> = { _, _ ->
        Result.failure(UnsupportedOperationException("Not wired"))
    },
    onWriteConvertedSoundToSdCard: (String, ByteArray, Boolean) -> Unit = { _, _, _ -> },
    onImportBinsBatch: (String, List<Pair<Uri, String>>, Boolean) -> Unit,
    onImportMod: (Uri, String, Boolean) -> Unit,
    onDeleteMod: (String) -> Unit,
    onImportBin: (String, Uri, String, Boolean) -> Unit,
    onRenameBin: (String, String, String) -> Unit,
    onDeleteBin: (String, String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latestSnapshot by androidx.compose.runtime.rememberUpdatedState(snapshot)
    var selectedPluginTab by rememberSaveable { mutableIntStateOf(0) } // 0 = ZVC, 1 = SOUNDS, 2 = mods
    var selectedOptionalModsCsv by rememberSaveable(remoteRelease?.tagName) { mutableStateOf("") }
    val selectedOptionalMods = remember(selectedOptionalModsCsv) {
        selectedOptionalModsCsv
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }
    val onToggleOptionalMod: (String, Boolean) -> Unit = { modName, checked ->
        val next = selectedOptionalMods.toMutableSet()
        if (checked) next.add(modName) else next.remove(modName)
        selectedOptionalModsCsv = next.joinToString(",")
    }
    var showSafeModeConfirm by remember { mutableStateOf(false) }
    var pendingOverwrite by remember { mutableStateOf<PendingOverwriteImport?>(null) }
    var pendingBatchOverwrite by remember { mutableStateOf<PendingBatchBinOverwrite?>(null) }
    var pendingDelete by remember { mutableStateOf<PendingDeletePluginFile?>(null) }
    var pendingRename by remember { mutableStateOf<PendingRenameBinFile?>(null) }
    var showRollbackConfirm by remember { mutableStateOf(false) }
    var assetLibrarySheetDir by rememberSaveable { mutableStateOf<String?>(null) }
    var showSoundStudioSheet by rememberSaveable { mutableStateOf(false) }

    val modPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pickedName = onResolvePickedFileName(uri).orEmpty()
        val validated = A7cPluginProtocol.validateModFileName(pickedName)
        validated.onFailure { err ->
            onShowMessage(err.message ?: context.getString(R.string.plugin_pick_valid_mod))
        }.onSuccess { validName ->
            val exists = snapshot.modFiles.any { it.name.equals(validName, ignoreCase = true) }
            if (exists) {
                pendingOverwrite = PendingOverwriteImport(
                    sourceUri = uri,
                    fileName = validName,
                    targetDirName = A7cPluginProtocol.MODS_DIR,
                    isMod = true
                )
            } else {
                onImportMod(uri, validName, false)
            }
        }
    }

    var activeBinImportDir by rememberSaveable { mutableStateOf(A7cPluginProtocol.ZVC_DIR) }
    val multiBinPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val targetDir = activeBinImportDir
        scope.launch {
            val (validEntries, rejected) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val valid = mutableListOf<Pair<Uri, String>>()
                val rej = mutableListOf<String>()
                for (uri in uris) {
                    val pickedName = onResolvePickedFileName(uri).orEmpty()
                    val validated = A7cPluginProtocol.validateBinImportFileName(pickedName)
                    validated.onSuccess { validName ->
                        valid.add(uri to validName)
                    }.onFailure {
                        rej.add(pickedName.ifBlank { context.getString(R.string.common_unknown_file) })
                    }
                }
                valid to rej
            }
            if (validEntries.isEmpty()) {
                onShowMessage(context.getString(R.string.plugin_pick_no_valid_bin))
                return@launch
            }
            if (rejected.isNotEmpty()) {
                onShowMessage(context.getString(R.string.plugin_pick_ignored_non_bin, rejected.size))
            }

            val currentSnap = latestSnapshot
            val existingLower = (if (targetDir == A7cPluginProtocol.ZVC_DIR) currentSnap.zvcFiles else currentSnap.soundFiles)
                .map { it.name.lowercase() }
                .toSet()
            val conflicts = validEntries.map { it.second }.filter { it.lowercase() in existingLower }
            if (conflicts.isNotEmpty()) {
                if (validEntries.size == 1) {
                    pendingOverwrite = PendingOverwriteImport(
                        sourceUri = validEntries.first().first,
                        fileName = validEntries.first().second,
                        targetDirName = targetDir,
                        isMod = false
                    )
                } else {
                    pendingBatchOverwrite = PendingBatchBinOverwrite(
                        targetDirName = targetDir,
                        sourceEntries = validEntries,
                        conflictNames = conflicts
                    )
                }
            } else if (validEntries.size == 1) {
                onImportBin(targetDir, validEntries.first().first, validEntries.first().second, false)
            } else {
                onImportBinsBatch(targetDir, validEntries, false)
            }
        }
    }

    val assetLibraryTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(treeUri, flags) }
            .onFailure {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
        val dir = assetLibrarySheetDir ?: A7cPluginProtocol.ZVC_DIR
        onBindAssetLibraryTree(treeUri, dir)
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val statusBarFadeBrush = remember(surfaceColor) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to surfaceColor,
                0.35f to surfaceColor.copy(alpha = 0.80f),
                0.72f to surfaceColor.copy(alpha = 0.28f),
                1.00f to Color.Transparent
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceColor)
    ) {
        AnimatedContent(
            targetState = snapshot.connectionStatus,
            transitionSpec = {
                (fadeIn(tween(240, easing = PluginEmphasizedDecelerate)) +
                    scaleIn(
                        initialScale = 0.98f,
                        animationSpec = tween(240, easing = PluginEmphasizedDecelerate)
                    )) togetherWith
                    fadeOut(tween(160, easing = PluginEmphasizedAccelerate))
            },
            label = "pluginCardStage",
            modifier = Modifier.fillMaxSize()
        ) { status ->
            when (status) {
                PluginCardConnectionStatus.NO_CARD -> {
                    PluginNoCardEmptyView(
                        topPadding = topPadding,
                        hasAllFilesAccess = hasAllFilesAccess,
                        isLoading = isLoading,
                        onRequestAllFilesAccess = onRequestAllFilesAccess,
                        onRefresh = onRefresh,
                        onPickDirectory = onPickDirectory,
                        onOpenSoundStudio = { showSoundStudioSheet = true }
                    )
                }

                PluginCardConnectionStatus.SAF_SUBDIR_NEED_ROOT -> {
                    PluginStatusNoticeView(
                        topPadding = topPadding,
                        icon = Icons.Rounded.FolderOpen,
                        title = stringResource(R.string.plugin_need_root_title),
                        subtitle = stringResource(
                            R.string.plugin_need_root_sub,
                            snapshot.safGrantedName ?: stringResource(R.string.plugin_need_root_subfolder)
                        ),
                        channelBadge = snapshot.channel.label,
                        primaryLabel = stringResource(R.string.plugin_grant_root_btn),
                        onPrimaryClick = onPickDirectory,
                        secondaryLabel = stringResource(R.string.common_refresh),
                        onSecondaryClick = onRefresh,
                        onOpenSoundStudio = { showSoundStudioSheet = true }
                    )
                }

                PluginCardConnectionStatus.STANDARD_CARD -> {
                    PluginStatusNoticeView(
                        topPadding = topPadding,
                        icon = Icons.Rounded.SdCard,
                        title = stringResource(R.string.plugin_no_mods_title),
                        subtitle = stringResource(
                            R.string.plugin_no_mods_sub,
                            snapshot.volumeLabel.ifBlank { stringResource(R.string.common_sd_card) }
                        ),
                        channelBadge = snapshot.channel.label,
                        primaryLabel = stringResource(R.string.common_refresh),
                        onPrimaryClick = onRefresh,
                        secondaryLabel = stringResource(R.string.plugin_reselect_root_btn),
                        onSecondaryClick = onPickDirectory,
                        onOpenSoundStudio = { showSoundStudioSheet = true }
                    )
                }

                PluginCardConnectionStatus.PLUGIN_CARD -> {
                    PluginCardManagementContent(
                        topPadding = topPadding,
                        snapshot = snapshot,
                        isLoading = isLoading,
                        isBusy = isBusy,
                        onRefresh = onRefresh,
                        busyLabel = busyLabel,
                        remoteRelease = remoteRelease,
                        isCheckingUpdate = isCheckingUpdate,
                        updateError = updateError,
                        localRecordedTag = localRecordedTag,
                        backupMeta = backupMeta,
                        isChecksumMirrorConfirmed = isChecksumMirrorConfirmed,
                        modComparison = modComparison,
                        selectedPluginTab = selectedPluginTab,
                        onSelectPluginTab = { selectedPluginTab = it },
                        selectedOptionalMods = selectedOptionalMods,
                        onToggleOptionalMod = onToggleOptionalMod,
                        onRequestToggleSafeMode = { showSafeModeConfirm = true },
                        onDisableSafeMode = { onToggleSafeMode(false) },
                        onCreateMissingDirs = onCreateMissingDirs,
                        onCheckUpdate = onCheckUpdate,
                        onConfirmMirrorChecksum = onConfirmMirrorChecksum,
                        onInstallRemoteUpdate = onInstallRemoteUpdate,
                        onRequestRollback = { showRollbackConfirm = true },
                        onLaunchModImport = { modPickerLauncher.launch(arrayOf("*/*")) },
                        onRequestDeleteMod = { name ->
                            if (A7cPluginProtocol.isProtectedCoreMod(name)) {
                                onShowMessage(context.getString(R.string.plugin_core_protected_msg, name))
                            } else {
                                pendingDelete = PendingDeletePluginFile(
                                    fileName = name,
                                    targetDirName = A7cPluginProtocol.MODS_DIR,
                                    isMod = true
                                )
                            }
                        },
                        onOpenAssetLibrary = { targetDir ->
                            assetLibrarySheetDir = targetDir
                            onLoadAssetLibrary(targetDir)
                        },
                        onOpenSoundStudio = { showSoundStudioSheet = true },
                        onLaunchMultiBinImport = { targetDir ->
                            activeBinImportDir = targetDir
                            multiBinPickerLauncher.launch(arrayOf("*/*"))
                        },
                        onInstallOnlineZvcPack = onInstallOnlineZvcPack,
                        onUninstallOnlineZvcPack = onUninstallOnlineZvcPack,
                        onRequestRenameBin = { targetDir, oldName, existingNames ->
                            pendingRename = PendingRenameBinFile(
                                targetDirName = targetDir,
                                oldName = oldName,
                                existingNames = existingNames
                            )
                        },
                        onRequestDeleteBin = { targetDir, name ->
                            pendingDelete = PendingDeletePluginFile(
                                fileName = name,
                                targetDirName = targetDir,
                                isMod = false
                            )
                        }
                    )
                }
            }
        }

        // Status bar scrim overlay: prevents scrolled content from colliding with status bar icons
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topPadding)
                    .background(surfaceColor)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(statusBarFadeBrush)
            )
        }
    }

    // Shutter Sound Studio modal bottom sheet
    if (showSoundStudioSheet) {
        ShutterSoundStudioSheet(
            snapshot = snapshot,
            isPluginBusy = isBusy,
            pluginBusyLabel = busyLabel,
            onResolvePickedFileName = onResolvePickedFileName,
            onSaveToLibrary = onSaveConvertedSoundToLibrary,
            onWriteToSdCard = onWriteConvertedSoundToSdCard,
            onShowMessage = onShowMessage,
            onDismiss = { showSoundStudioSheet = false }
        )
    }

    // Asset Library bottom sheet for batch importing .bin files from phone Documents/CardPick/{ZVC,SOUNDS} or SAF tree
    assetLibrarySheetDir?.let { targetDir ->
        AssetLibraryBottomSheet(
            targetDirName = targetDir,
            hasAllFilesAccess = hasAllFilesAccess,
            scanResult = assetLibraryScan?.takeIf { it.targetDirName.equals(targetDir, ignoreCase = true) },
            isLoading = isLoadingAssetLibrary,
            isBusy = isBusy,
            onDismiss = { assetLibrarySheetDir = null },
            onRefresh = { onLoadAssetLibrary(targetDir) },
            onPickLibraryTree = { assetLibraryTreeLauncher.launch(null) },
            onResetToDefault = { onResetAssetLibraryToDefault(targetDir) },
            onConfirmImport = { selectedItems ->
                assetLibrarySheetDir = null
                val existingLower = (if (targetDir == A7cPluginProtocol.ZVC_DIR) snapshot.zvcFiles else snapshot.soundFiles)
                    .map { it.name.lowercase() }
                    .toSet()
                val conflicts = selectedItems.map { it.name }.filter { it.lowercase() in existingLower }
                if (conflicts.isNotEmpty()) {
                    pendingBatchOverwrite = PendingBatchBinOverwrite(
                        targetDirName = targetDir,
                        libraryItems = selectedItems,
                        conflictNames = conflicts
                    )
                } else {
                    onImportAssetLibraryItems(targetDir, selectedItems, false)
                }
            }
        )
    }

    // Update summary & obsolete .mod cleanup confirmation dialog
    pendingUpdatePlan?.let { plan ->
        var selectedObsolete by remember(plan) { mutableStateOf(emptySet<String>()) }
        var deleteSoftSkin by remember(plan) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = onDismissPluginUpdatePlan,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.plugin_update_dialog_title, plan.tagName)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(
                            R.string.plugin_update_dialog_body,
                            plan.modulesToUpdate.size,
                            plan.willBackupCurrentCount
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (plan.obsoleteExtraMods.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Text(
                            text = stringResource(R.string.plugin_update_extra_mods_hint),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            plan.obsoleteExtraMods.forEach { modName ->
                                val checked = modName in selectedObsolete
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedObsolete = if (checked) {
                                                selectedObsolete - modName
                                            } else {
                                                selectedObsolete + modName
                                            }
                                        }
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { c ->
                                            selectedObsolete = if (c) selectedObsolete + modName else selectedObsolete - modName
                                        }
                                    )
                                    Text(
                                        text = modName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    if (plan.optionalSoftSkinOnCard) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.plugin_update_softskin_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = stringResource(R.string.plugin_update_softskin_warn),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { deleteSoftSkin = !deleteSoftSkin }
                                ) {
                                    Checkbox(
                                        checked = deleteSoftSkin,
                                        onCheckedChange = { deleteSoftSkin = it }
                                    )
                                    Text(
                                        text = stringResource(R.string.plugin_update_softskin_check),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val finalDeletes = buildSet {
                            addAll(selectedObsolete)
                            if (deleteSoftSkin) add(A7cPluginProtocol.SOFT_SKIN_MOD_NAME)
                        }
                        onConfirmPluginUpdatePlan(finalDeletes)
                    }
                ) {
                    Text(stringResource(R.string.plugin_update_confirm_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissPluginUpdatePlan) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // Stock Safe Mode (A7C_OFF) confirmation dialog
    if (showSafeModeConfirm) {
        val isDisabling = snapshot.isSafeModeEnabled
        AlertDialog(
            onDismissRequest = { showSafeModeConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = if (isDisabling) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                )
            },
            title = {
                Text(
                    stringResource(
                        if (isDisabling) R.string.plugin_safe_mode_disable_title else R.string.plugin_safe_mode_enable_title
                    )
                )
            },
            text = {
                Text(
                    text = stringResource(
                        if (isDisabling) R.string.plugin_safe_mode_disable_body else R.string.plugin_safe_mode_enable_body
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSafeModeConfirm = false
                        onToggleSafeMode(!isDisabling)
                    }
                ) {
                    Text(
                        stringResource(
                            if (isDisabling) R.string.plugin_safe_mode_disable_confirm else R.string.plugin_safe_mode_enable_confirm
                        )
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showSafeModeConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // Rollback confirmation dialog
    if (showRollbackConfirm && backupMeta != null) {
        val timeStr = if (backupMeta.createdAtMillis > 0L) {
            Instant.ofEpochMilli(backupMeta.createdAtMillis)
                .atZone(ZoneId.systemDefault())
                .format(PluginDateFormatter)
        } else {
            stringResource(R.string.common_unknown_time)
        }
        AlertDialog(
            onDismissRequest = { showRollbackConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.plugin_rollback_title)) },
            text = {
                Text(
                    text = stringResource(
                        R.string.plugin_rollback_body,
                        backupMeta.fileCount,
                        timeStr,
                        formatPluginBytes(backupMeta.totalBytes)
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRollbackConfirm = false
                        onRollbackMods()
                    }
                ) {
                    Text(stringResource(R.string.plugin_rollback_confirm_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRollbackConfirm = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // Single file overwrite confirmation dialog (.mod or .bin)
    pendingOverwrite?.let { req ->
        AlertDialog(
            onDismissRequest = { pendingOverwrite = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.UploadFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(if (req.isMod) R.string.plugin_overwrite_mod_title else R.string.plugin_overwrite_file_title)) },
            text = {
                Text(
                    text = stringResource(R.string.plugin_overwrite_body, req.targetDirName, req.fileName),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingOverwrite = null
                        if (req.isMod) {
                            onImportMod(req.sourceUri, req.fileName, true)
                        } else {
                            onImportBin(req.targetDirName, req.sourceUri, req.fileName, true)
                        }
                    }
                ) {
                    Text(stringResource(R.string.plugin_overwrite_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOverwrite = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // Batch .bin overwrite confirmation dialog
    pendingBatchOverwrite?.let { req ->
        AlertDialog(
            onDismissRequest = { pendingBatchOverwrite = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.UploadFile,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.plugin_batch_overwrite_title)) },
            text = {
                val preview = req.conflictNames.take(5).joinToString(stringResource(R.string.common_list_separator))
                val more = if (req.conflictNames.size > 5) {
                    stringResource(R.string.plugin_batch_overwrite_more, req.conflictNames.size)
                } else {
                    ""
                }
                Text(
                    text = stringResource(R.string.plugin_batch_overwrite_body, req.targetDirName, preview, more),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingBatchOverwrite = null
                        if (req.libraryItems.isNotEmpty()) {
                            onImportAssetLibraryItems(req.targetDirName, req.libraryItems, true)
                        } else if (req.sourceEntries.isNotEmpty()) {
                            onImportBinsBatch(req.targetDirName, req.sourceEntries, true)
                        }
                    }
                ) {
                    Text(stringResource(R.string.plugin_batch_overwrite_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBatchOverwrite = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // Delete confirmation dialog (.mod or .bin) with SoftSkin & cold-boot warnings
    pendingDelete?.let { req ->
        val isSoftSkin = req.isMod && A7cPluginProtocol.isSoftSkinMod(req.fileName)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            icon = {
                Icon(
                    imageVector = if (isSoftSkin) Icons.Rounded.WarningAmber else Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    stringResource(
                        when {
                            isSoftSkin -> R.string.plugin_delete_softskin_title
                            req.isMod -> R.string.plugin_delete_mod_title
                            else -> R.string.plugin_delete_asset_title
                        }
                    )
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.plugin_delete_body, req.targetDirName, req.fileName),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (isSoftSkin) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_delete_softskin_warn),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (req.isMod) {
                        Text(
                            text = stringResource(R.string.plugin_delete_mod_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDelete = null
                        if (req.isMod) {
                            onDeleteMod(req.fileName)
                        } else {
                            onDeleteBin(req.targetDirName, req.fileName)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(if (isSoftSkin) R.string.plugin_delete_softskin_btn else R.string.common_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    // Rename dialog (.bin in ZVC/ or SOUNDS/)
    pendingRename?.let { req ->
        var inputText by remember(req.oldName) {
            mutableStateOf(
                if (req.oldName.lowercase().endsWith(".bin")) {
                    req.oldName.dropLast(4)
                } else {
                    req.oldName
                }
            )
        }
        val validation = remember(inputText, req) {
            A7cPluginProtocol.normalizeBinRename(
                rawInput = inputText,
                existingNames = req.existingNames,
                currentName = req.oldName
            )
        }
        val previewName = validation.getOrNull()
        val errorMessage = validation.exceptionOrNull()?.message

        AlertDialog(
            onDismissRequest = { pendingRename = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.plugin_rename_title, req.targetDirName)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.plugin_rename_label)) },
                        suffix = {
                            if (!inputText.trim().lowercase().endsWith(".bin")) {
                                Text(".bin")
                            }
                        },
                        isError = errorMessage != null,
                        supportingText = {
                            if (errorMessage != null) {
                                Text(errorMessage)
                            } else if (previewName != null) {
                                Text(stringResource(R.string.plugin_rename_preview, previewName))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = validation.isSuccess && previewName != req.oldName,
                    onClick = {
                        pendingRename = null
                        onRenameBin(req.targetDirName, req.oldName, inputText)
                    }
                ) {
                    Text(stringResource(R.string.common_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRename = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssetLibraryBottomSheet(
    targetDirName: String,
    hasAllFilesAccess: Boolean,
    scanResult: AssetLibraryScanResult?,
    isLoading: Boolean,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onPickLibraryTree: () -> Unit,
    onResetToDefault: () -> Unit,
    onConfirmImport: (List<AssetLibraryItem>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedIds by remember(targetDirName, scanResult) { mutableStateOf(emptySet<String>()) }
    val items = scanResult?.items.orEmpty()
    val validItems = remember(items) { items.filter { it.isFormatValid } }
    val allValidSelected = validItems.isNotEmpty() && validItems.all { it.id in selectedIds }

    LaunchedEffect(targetDirName) {
        selectedIds = emptySet()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (targetDirName == A7cPluginProtocol.ZVC_DIR) {
                                R.string.plugin_lib_zvc_title
                            } else {
                                R.string.plugin_lib_sounds_title
                            }
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = scanResult?.displayPath ?: "Documents/CardPick/$targetDirName/",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.plugin_lib_refresh_cd),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    OutlinedButton(
                        onClick = onPickLibraryTree,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                if (scanResult?.isBound == true) R.string.plugin_lib_change_dir else R.string.plugin_lib_bind_dir
                            ),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (scanResult?.isUsingCustomSaf == true && hasAllFilesAccess) {
                TextButton(
                    onClick = onResetToDefault,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) {
                    Text(stringResource(R.string.plugin_lib_reset_default), style = MaterialTheme.typography.labelSmall)
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ExpressiveWavyLoadingIndicator(size = 40.dp)
                }
            } else if (scanResult == null || !scanResult.isBound) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = scanResult?.statusHint.orEmpty().ifBlank {
                                stringResource(R.string.plugin_lib_bind_prompt)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(onClick = onPickLibraryTree, shape = CircleShape) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.plugin_lib_choose_btn))
                        }
                    }
                }
            } else if (items.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = scanResult.statusHint.ifBlank { stringResource(R.string.plugin_lib_empty_dir) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.plugin_lib_count, items.size, validItems.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (validItems.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                selectedIds = if (allValidSelected) {
                                    emptySet()
                                } else {
                                    validItems.map { it.id }.toSet()
                                }
                            }
                        ) {
                            Text(
                                stringResource(
                                    if (allValidSelected) R.string.common_deselect_all else R.string.plugin_lib_select_valid
                                )
                            )
                        }
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        val checked = item.id in selectedIds
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = item.isFormatValid) {
                                    selectedIds = if (checked) selectedIds - item.id else selectedIds + item.id
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    enabled = item.isFormatValid,
                                    onCheckedChange = { c ->
                                        if (item.isFormatValid) {
                                            selectedIds = if (c) selectedIds + item.id else selectedIds - item.id
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = if (item.isFormatValid) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatPluginBytes(item.sizeBytes)} · ${item.formatNote}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (item.isFormatValid) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        val chosen = items.filter { it.id in selectedIds && it.isFormatValid }
                        if (chosen.isNotEmpty()) {
                            onConfirmImport(chosen)
                        }
                    },
                    enabled = !isBusy && selectedIds.isNotEmpty(),
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (selectedIds.isEmpty()) {
                            stringResource(R.string.plugin_lib_pick_prompt)
                        } else {
                            stringResource(R.string.plugin_lib_write_btn, selectedIds.size, targetDirName)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginNoCardEmptyView(
    topPadding: Dp,
    hasAllFilesAccess: Boolean,
    isLoading: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onRefresh: () -> Unit,
    onPickDirectory: () -> Unit,
    onOpenSoundStudio: () -> Unit = {}
) {
    val motion = rememberInfiniteTransition(label = "pluginEmptyMotion")
    val backTilt by motion.animateFloat(
        initialValue = -13.0f,
        targetValue = -9.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pluginBackTilt"
    )
    val midTilt by motion.animateFloat(
        initialValue = 7.0f,
        targetValue = 10.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pluginMidTilt"
    )
    val floatY by motion.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pluginFloatY"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(top = topPadding)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(0.75f))

        Box(
            modifier = Modifier.size(164.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .size(width = 88.dp, height = 98.dp)
                    .graphicsLayer {
                        rotationZ = backTilt
                        translationX = -10f
                        translationY = floatY * 0.5f
                    }
            ) {}

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier
                    .size(width = 88.dp, height = 98.dp)
                    .graphicsLayer {
                        rotationZ = midTilt
                        translationX = 10f
                        translationY = -floatY * 0.5f
                    }
            ) {}

            Surface(
                shape = ExpressiveSoftBurstShape(lobes = 10, depthFraction = 0.08f),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .size(106.dp)
                    .graphicsLayer {
                        translationY = floatY
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isLoading) {
                        ExpressiveWavyLoadingIndicator(size = 44.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        Text(
            text = stringResource(R.string.plugin_empty_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.plugin_empty_sub),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(Modifier.height(28.dp))

        if (!hasAllFilesAccess) {
            Button(
                onClick = onRequestAllFilesAccess,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
            ) {
                Text(stringResource(R.string.plugin_empty_grant_all))
            }
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(
                onClick = onPickDirectory,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.plugin_empty_grant_root))
            }
        } else {
            Button(
                onClick = onRefresh,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.plugin_empty_refresh))
            }
            Spacer(Modifier.height(12.dp))
            TextButton(
                onClick = onPickDirectory,
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.plugin_empty_pick_root))
            }
        }

        Spacer(Modifier.height(10.dp))

        OutlinedButton(
            onClick = onOpenSoundStudio,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
        ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.sound_studio_entry_btn))
        }

        Spacer(Modifier.weight(1.25f))
    }
}

@Composable
private fun PluginStatusNoticeView(
    topPadding: Dp,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    channelBadge: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String,
    onSecondaryClick: () -> Unit,
    onOpenSoundStudio: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(top = topPadding)
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = channelBadge,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                Spacer(Modifier.height(14.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(22.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onPrimaryClick,
                        shape = CircleShape
                    ) {
                        Text(primaryLabel)
                    }
                    OutlinedButton(
                        onClick = onSecondaryClick,
                        shape = CircleShape
                    ) {
                        Text(secondaryLabel)
                    }
                }

                Spacer(Modifier.height(8.dp))

                TextButton(
                    onClick = onOpenSoundStudio,
                    shape = CircleShape
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.sound_studio_entry_btn))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginCardManagementContent(
    topPadding: Dp,
    snapshot: A7cPluginCardSnapshot,
    isLoading: Boolean,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    busyLabel: String,
    remoteRelease: A7cRemoteRelease?,
    isCheckingUpdate: Boolean,
    updateError: String?,
    localRecordedTag: String?,
    backupMeta: A7cModsBackupMeta?,
    isChecksumMirrorConfirmed: Boolean,
    modComparison: A7cModVersionComparison?,
    selectedPluginTab: Int,
    onSelectPluginTab: (Int) -> Unit,
    selectedOptionalMods: Set<String>,
    onToggleOptionalMod: (String, Boolean) -> Unit,
    onRequestToggleSafeMode: () -> Unit,
    onDisableSafeMode: () -> Unit,
    onCreateMissingDirs: () -> Unit,
    onCheckUpdate: () -> Unit,
    onConfirmMirrorChecksum: () -> Unit,
    onInstallRemoteUpdate: (Set<String>) -> Unit,
    onRequestRollback: () -> Unit,
    onLaunchModImport: () -> Unit,
    onRequestDeleteMod: (String) -> Unit,
    onOpenAssetLibrary: (String) -> Unit,
    onOpenSoundStudio: () -> Unit,
    onLaunchMultiBinImport: (String) -> Unit,
    onInstallOnlineZvcPack: (A7cOnlineZvcPack) -> Unit,
    onUninstallOnlineZvcPack: (List<String>) -> Unit,
    onRequestRenameBin: (String, String, List<String>) -> Unit,
    onRequestDeleteBin: (String, String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topPadding + 10.dp,
            bottom = 108.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        // 1. Compact status summary card (channel + active/stock status + budget bar + direct shield toggle)
        item(key = "plugin_status_summary") {
            PluginStatusSummaryCard(
                snapshot = snapshot,
                localRecordedTag = localRecordedTag,
                isLoading = isLoading,
                isBusy = isBusy,
                onRefresh = onRefresh,
                onRequestToggleSafeMode = onRequestToggleSafeMode,
                onDisableSafeMode = onDisableSafeMode
            )
        }

        if (isBusy) {
            item(key = "plugin_busy_banner") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = busyLabel.ifBlank { stringResource(R.string.plugin_writing_default) },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        ExpressiveLinearWavyProgress(
                            progress = null,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            trackColor = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.18f),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // 2. Conditional directory alert (hidden completely when CROP/SOUNDS/ZVC are healthy)
        if (snapshot.missingRequiredDirs.isNotEmpty()) {
            item(key = "plugin_missing_dirs_alert") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.plugin_dirs_missing_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = stringResource(
                                    R.string.plugin_dirs_missing_sub,
                                    snapshot.missingRequiredDirs.joinToString(stringResource(R.string.common_list_separator)) { "$it/" }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.9f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FilledTonalButton(
                            onClick = onCreateMissingDirs,
                            enabled = !isBusy,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_dirs_fix_btn),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 3. Flat M3 3-tab navigation bar (0 = Looks, 1 = Sounds, 2 = Plugins)
        item(key = "plugin_flat_tabs") {
            PluginFlatTabBar(
                labels = listOf(
                    stringResource(R.string.plugin_tab_zvc, snapshot.zvcFiles.size),
                    stringResource(R.string.plugin_tab_sounds, snapshot.soundFiles.size),
                    stringResource(R.string.plugin_tab_mods, snapshot.modFiles.size)
                ),
                selectedIndex = selectedPluginTab.coerceIn(0, 2),
                onSelect = onSelectPluginTab
            )
        }

        if (selectedPluginTab == 0 || selectedPluginTab == 1) {
            // === Tab 0: Looks (ZVC/) | Tab 1: Shutter Sounds (SOUNDS/) ===
            val isZvc = selectedPluginTab == 0
            val activeDirName = if (isZvc) A7cPluginProtocol.ZVC_DIR else A7cPluginProtocol.SOUNDS_DIR
            val activeFiles = if (isZvc) snapshot.zvcFiles else snapshot.soundFiles
            val isDirMissing = snapshot.missingRequiredDirs.any { it.equals(activeDirName, ignoreCase = true) }

            item(key = "assets_toolbar") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SD:/$activeDirName/",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        if (isDirMissing) {
                            Text(
                                text = stringResource(R.string.plugin_dir_auto_create),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilledTonalButton(
                            onClick = { onOpenAssetLibrary(activeDirName) },
                            enabled = !isBusy,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.LibraryBooks,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.plugin_btn_library),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { onLaunchMultiBinImport(activeDirName) },
                            enabled = !isBusy,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.plugin_btn_import_files),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!isZvc) {
                        Button(
                            onClick = onOpenSoundStudio,
                            enabled = !isBusy,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 42.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.sound_studio_entry_btn),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            item(key = "assets_list_card") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (activeFiles.isEmpty()) {
                        Text(
                            text = stringResource(if (isZvc) R.string.plugin_zvc_empty else R.string.plugin_sounds_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp)
                        )
                    } else {
                        val existingNames = activeFiles.map { it.name }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            activeFiles.forEachIndexed { index, file ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        thickness = 0.8.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                                val displayTitle = formatAssetDisplayName(file.name)
                                val sizeStr = formatPluginBytes(file.sizeBytes)
                                val subtitle = if (!displayTitle.equals(file.name, ignoreCase = false)) {
                                    "${file.name} · $sizeStr"
                                } else {
                                    sizeStr
                                }
                                PluginConsoleFileRow(
                                    primaryTitle = displayTitle,
                                    subtitle = subtitle,
                                    rawFileName = file.name,
                                    badgeText = when {
                                        isZvc && file.hasZvLookHeader -> "ZVLOOK01"
                                        !file.isFormatValid -> stringResource(R.string.plugin_tag_invalid)
                                        else -> null
                                    },
                                    isBadgeError = !file.isFormatValid,
                                    isBusy = isBusy,
                                    isDeleteProtected = false,
                                    onRename = {
                                        onRequestRenameBin(activeDirName, file.name, existingNames)
                                    },
                                    onDelete = {
                                        onRequestDeleteBin(activeDirName, file.name)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (isZvc) {
                item(key = "assets_online_zvc_section") {
                    OnlineZvcPacksSection(
                        remoteRelease = remoteRelease,
                        installedZvcFiles = snapshot.zvcFiles,
                        isChecksumMirrorConfirmed = isChecksumMirrorConfirmed,
                        isCheckingUpdate = isCheckingUpdate,
                        isBusy = isBusy,
                        onCheckUpdate = onCheckUpdate,
                        onConfirmMirrorChecksum = onConfirmMirrorChecksum,
                        onInstallPack = onInstallOnlineZvcPack,
                        onUninstallPack = onUninstallOnlineZvcPack
                    )
                }
            }
        } else {
            // === Tab 2: Plugin Modules (.mod) ===
            item(key = "mods_toolbar") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SD:/mods/",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(
                                R.string.plugin_mods_budget_short,
                                snapshot.modFiles.size,
                                A7cPluginProtocol.MAX_MOD_COUNT,
                                formatPluginBytes(snapshot.totalModsBytes)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilledTonalButton(
                            onClick = onCheckUpdate,
                            enabled = !isBusy && !isCheckingUpdate,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                        ) {
                            if (isCheckingUpdate) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (isCheckingUpdate) R.string.plugin_checking_update else R.string.plugin_check_update
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onLaunchModImport,
                            enabled = !isBusy,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.plugin_local_import),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Rollback banner when phone-local backup exists for this SD card
            if (backupMeta != null) {
                item(key = "mods_backup_banner") {
                    val backupTimeStr = if (backupMeta.createdAtMillis > 0L) {
                        Instant.ofEpochMilli(backupMeta.createdAtMillis)
                            .atZone(ZoneId.systemDefault())
                            .format(PluginDateFormatter)
                    } else {
                        ""
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.plugin_backup_banner, backupMeta.fileCount),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (backupTimeStr.isNotBlank()) {
                                        Text(
                                            text = backupTimeStr,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            TextButton(
                                onClick = onRequestRollback,
                                enabled = !isBusy
                            ) {
                                Text(stringResource(R.string.plugin_rollback_btn))
                            }
                        }
                    }
                }
            }

            // Error banner
            if (updateError != null) {
                item(key = "mods_update_error") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = updateError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onCheckUpdate,
                                enabled = !isBusy && !isCheckingUpdate
                            ) {
                                Text(stringResource(R.string.common_retry))
                            }
                        }
                    }
                }
            }

            // Online Update Panel with checksum trust chain & per-file SHA-256 diff status
            if (remoteRelease != null) {
                item(key = "mods_remote_release_panel") {
                    val mirrorNeedsConfirm = !remoteRelease.isChecksumFromOfficialGitHub && !isChecksumMirrorConfirmed
                    val hasPendingOptionalInstall = selectedOptionalMods.any { selName ->
                        val optEntry = remoteRelease.optionalModEntries.firstOrNull {
                            it.fileName.equals(selName, ignoreCase = true)
                        }
                        val cardMatch = snapshot.modFiles.firstOrNull {
                            it.name.equals(selName, ignoreCase = true)
                        }
                        optEntry == null ||
                            cardMatch == null ||
                            cardMatch.sha256.isEmpty() ||
                            !cardMatch.sha256.equals(optEntry.sha256, ignoreCase = true)
                    }
                    val isAlreadyLatest = modComparison?.isUpToDate == true && !hasPendingOptionalInstall
                    val showEnPackBadge = remoteRelease.preferEnglishPackage &&
                        remoteRelease.coreModsAsset.name.lowercase().contains("-en")
                    val checksumShortSource = remoteRelease.checksumSourceLabel
                        .removePrefix("国内加速 (")
                        .removePrefix("Mirror (")
                        .removeSuffix(")")

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(
                            1.dp,
                            if (mirrorNeedsConfirm) {
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ) {
                                    Text(
                                        text = remoteRelease.tagName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                if (showEnPackBadge) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ) {
                                        Text(
                                            text = stringResource(R.string.plugin_pkg_lang_en_badge),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (remoteRelease.isChecksumFromOfficialGitHub) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    },
                                    contentColor = if (remoteRelease.isChecksumFromOfficialGitHub) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (remoteRelease.isChecksumFromOfficialGitHub) {
                                                Icons.Rounded.VerifiedUser
                                            } else {
                                                Icons.Rounded.WarningAmber
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (remoteRelease.isChecksumFromOfficialGitHub) {
                                                stringResource(R.string.plugin_checksum_official)
                                            } else {
                                                stringResource(R.string.plugin_checksum_mirror, checksumShortSource)
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Text(
                                text = remoteRelease.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            if (mirrorNeedsConfirm) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.plugin_mirror_warning, checksumShortSource),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                        Button(
                                            onClick = onConfirmMirrorChecksum,
                                            enabled = !isBusy && !isCheckingUpdate,
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                stringResource(R.string.plugin_mirror_trust_btn),
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }
                                }
                            } else {
                                modComparison?.let { comp ->
                                    val diffSummary = if (comp.isUpToDate) {
                                        stringResource(R.string.plugin_compare_uptodate)
                                    } else {
                                        stringResource(
                                            R.string.plugin_compare_available,
                                            comp.modulesToUpdate.size,
                                            comp.modulesToUpdate.joinToString(stringResource(R.string.common_list_separator))
                                        )
                                    }
                                    Text(
                                        text = diffSummary,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (comp.isUpToDate) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        }
                                    )
                                }

                                if (remoteRelease.optionalModEntries.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = stringResource(R.string.plugin_optional_mods_section),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                                        )
                                        remoteRelease.optionalModEntries.forEach { optMod ->
                                            val checked = optMod.fileName in selectedOptionalMods
                                            val installedMatch = snapshot.modFiles.firstOrNull {
                                                it.name.equals(optMod.fileName, ignoreCase = true)
                                            }
                                            val isOptInstalled = installedMatch != null &&
                                                installedMatch.sha256.equals(optMod.sha256, ignoreCase = true)
                                            val isOptUpdateAvailable = installedMatch != null && !isOptInstalled
                                            val title = resolveKnownModTitleRes(optMod.fileName)?.let {
                                                stringResource(it)
                                            } ?: optMod.fileName
                                            val hintRes = when {
                                                optMod.isSoftSkin -> R.string.plugin_softskin_opt_hint
                                                optMod.fileName.equals("OpenGate32.mod", ignoreCase = true) ->
                                                    R.string.plugin_opengate_opt_hint
                                                else -> null
                                            }

                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable(enabled = !isBusy) {
                                                            onToggleOptionalMod(optMod.fileName, !checked)
                                                        }
                                                ) {
                                                    Checkbox(
                                                        checked = checked,
                                                        enabled = !isBusy,
                                                        onCheckedChange = { c ->
                                                            onToggleOptionalMod(optMod.fileName, c)
                                                        }
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Text(
                                                                text = title,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                fontWeight = FontWeight.Medium,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f, fill = false)
                                                            )
                                                            if (isOptInstalled || isOptUpdateAvailable) {
                                                                Surface(
                                                                    shape = RoundedCornerShape(6.dp),
                                                                    color = if (isOptUpdateAvailable) {
                                                                        MaterialTheme.colorScheme.tertiaryContainer
                                                                    } else {
                                                                        MaterialTheme.colorScheme.primaryContainer
                                                                    },
                                                                    contentColor = if (isOptUpdateAvailable) {
                                                                        MaterialTheme.colorScheme.onTertiaryContainer
                                                                    } else {
                                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                                    }
                                                                ) {
                                                                    Text(
                                                                        text = stringResource(
                                                                            if (isOptUpdateAvailable) {
                                                                                R.string.plugin_opt_mod_update_tag
                                                                            } else {
                                                                                R.string.plugin_pack_installed
                                                                            }
                                                                        ),
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Text(
                                                            text = "${optMod.fileName} · ${formatPluginBytes(optMod.sizeBytes)}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                AnimatedVisibility(visible = checked && hintRes != null) {
                                                    Text(
                                                        text = stringResource(hintRes ?: R.string.plugin_softskin_opt_hint),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (optMod.isSoftSkin) {
                                                            MaterialTheme.colorScheme.tertiary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        modifier = Modifier.padding(start = 48.dp, bottom = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else if (remoteRelease.optionalModsAsset != null &&
                                    remoteRelease.optionalModsAsset.name.lowercase().contains("soft-skin")
                                ) {
                                    val softName = A7cPluginProtocol.SOFT_SKIN_MOD_NAME
                                    val softChecked = softName in selectedOptionalMods
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = !isBusy) {
                                                    onToggleOptionalMod(softName, !softChecked)
                                                }
                                        ) {
                                            Checkbox(
                                                checked = softChecked,
                                                enabled = !isBusy,
                                                onCheckedChange = { c ->
                                                    onToggleOptionalMod(softName, c)
                                                }
                                            )
                                            Text(
                                                text = stringResource(R.string.plugin_softskin_opt_title),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        AnimatedVisibility(visible = softChecked) {
                                            Text(
                                                text = stringResource(R.string.plugin_softskin_opt_hint),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.tertiary,
                                                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val dlNote = if (remoteRelease.sdBootDownloadSourceLabel.isNotBlank()) {
                                        val cleanSource = remoteRelease.sdBootDownloadSourceLabel
                                            .removePrefix("国内加速 (")
                                            .removePrefix("Mirror (")
                                            .removeSuffix(")")
                                        stringResource(R.string.plugin_source_label, cleanSource)
                                    } else {
                                        stringResource(R.string.plugin_auto_backup_badge)
                                    }
                                    Text(
                                        text = dlNote,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = { onInstallRemoteUpdate(selectedOptionalMods) },
                                        enabled = !isBusy && !isAlreadyLatest,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isAlreadyLatest) Icons.Rounded.CheckCircle else Icons.Rounded.CloudDownload,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(
                                                if (isAlreadyLatest) R.string.plugin_btn_uptodate else R.string.plugin_btn_update_now
                                            ),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Installed .mod list (single-layer surface, semantic titles, no timestamps)
            item(key = "mods_list_card") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (snapshot.modFiles.isEmpty()) {
                        Text(
                            text = stringResource(R.string.plugin_mods_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp)
                        )
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            snapshot.modFiles.forEachIndexed { index, file ->
                                if (index > 0) {
                                    HorizontalDivider(
                                        thickness = 0.8.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                                val knownTitle = resolveKnownModTitleRes(file.name)?.let { stringResource(it) }
                                val primaryTitle = knownTitle ?: file.name
                                val sizeStr = formatPluginBytes(file.sizeBytes)
                                val subtitle = if (knownTitle != null) {
                                    "${file.name} · $sizeStr"
                                } else {
                                    sizeStr
                                }
                                PluginConsoleFileRow(
                                    primaryTitle = primaryTitle,
                                    subtitle = subtitle,
                                    rawFileName = file.name,
                                    badgeText = when {
                                        file.isProtectedCore -> stringResource(R.string.plugin_tag_core)
                                        file.isSoftSkin -> stringResource(R.string.plugin_tag_exp)
                                        !file.isFormatValid -> stringResource(R.string.plugin_tag_invalid)
                                        else -> null
                                    },
                                    isBadgeError = !file.isFormatValid,
                                    isBusy = isBusy,
                                    isDeleteProtected = file.isProtectedCore,
                                    onRename = null,
                                    onDelete = { onRequestDeleteMod(file.name) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginFlatTabBar(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Column(modifier = modifier.fillMaxWidth()) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val count = labels.size.coerceAtLeast(1)
            val tabWidth = maxWidth / count
            val indicatorWidth = (tabWidth * 0.44f).coerceIn(28.dp, 56.dp)
            val indicatorOffset by animateDpAsState(
                targetValue = tabWidth * selectedIndex + (tabWidth - indicatorWidth) / 2,
                animationSpec = ExpressiveMotion.SpatialDpFast,
                label = "pluginFlatTabOffset"
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                labels.forEachIndexed { index, label ->
                    val selected = index == selectedIndex
                    val textColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = ExpressiveMotion.EffectsColor,
                        label = "pluginFlatTabColor_$index"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(index)
                                }
                            }
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = indicatorOffset)
                    .width(indicatorWidth)
                    .height(3.dp)
                    .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)
        )
    }
}

@Composable
private fun PluginStatusSummaryCard(
    snapshot: A7cPluginCardSnapshot,
    localRecordedTag: String?,
    isLoading: Boolean,
    isBusy: Boolean,
    onRefresh: () -> Unit,
    onRequestToggleSafeMode: () -> Unit,
    onDisableSafeMode: () -> Unit
) {
    val rawBudgetFraction = remember(snapshot.totalModsBytes, snapshot.modFiles.size) {
        computeModsBudgetFraction(snapshot.totalModsBytes, snapshot.modFiles.size)
    }
    val animatedBudget by animateFloatAsState(
        targetValue = rawBudgetFraction,
        animationSpec = ExpressiveMotion.SpatialDefault,
        label = "pluginBudgetProgress"
    )
    val barColor = when {
        rawBudgetFraction >= 0.95f || snapshot.modFiles.size >= A7cPluginProtocol.MAX_MOD_COUNT ->
            MaterialTheme.colorScheme.error
        rawBudgetFraction >= 0.80f || snapshot.modFiles.size >= 14 ->
            MaterialTheme.colorScheme.tertiary
        else ->
            MaterialTheme.colorScheme.primary
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (snapshot.isSafeModeEnabled) {
                                Icons.Rounded.Shield
                            } else {
                                Icons.Rounded.CheckCircle
                            },
                            contentDescription = null,
                            tint = if (snapshot.isSafeModeEnabled) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.plugin_status_summary_line,
                                snapshot.channel.label,
                                stringResource(
                                    if (snapshot.isSafeModeEnabled) R.string.plugin_mode_stock else R.string.plugin_mode_active
                                )
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (snapshot.isSafeModeEnabled) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val budgetText = stringResource(
                        R.string.plugin_status_budget_line,
                        snapshot.modFiles.size,
                        A7cPluginProtocol.MAX_MOD_COUNT,
                        formatPluginBytes(snapshot.totalModsBytes)
                    )
                    val metaLine = if (!localRecordedTag.isNullOrBlank()) {
                        "$budgetText · $localRecordedTag"
                    } else {
                        budgetText
                    }
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isBusy && !isLoading
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.plugin_refresh_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onRequestToggleSafeMode,
                        enabled = !isBusy
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = stringResource(R.string.plugin_safe_mode_cd),
                            tint = if (snapshot.isSafeModeEnabled) {
                                MaterialTheme.colorScheme.tertiary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Slim plugin memory/slot budget bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedBudget.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(barColor)
                )
            }

            // Prominent alert banner when Stock Safe Mode (A7C_OFF) is enabled
            AnimatedVisibility(
                visible = snapshot.isSafeModeEnabled,
                enter = expandVertically(tween(220, easing = PluginEmphasizedDecelerate)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(160, easing = PluginEmphasizedAccelerate)) + fadeOut(tween(120))
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.plugin_safe_mode_active_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDisableSafeMode,
                            enabled = !isBusy
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_safe_mode_disable_btn),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineZvcPacksSection(
    remoteRelease: A7cRemoteRelease?,
    installedZvcFiles: List<PluginFileEntry>,
    isChecksumMirrorConfirmed: Boolean,
    isCheckingUpdate: Boolean,
    isBusy: Boolean,
    onCheckUpdate: () -> Unit,
    onConfirmMirrorChecksum: () -> Unit,
    onInstallPack: (A7cOnlineZvcPack) -> Unit,
    onUninstallPack: (List<String>) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.plugin_online_packs_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            TextButton(
                onClick = onCheckUpdate,
                enabled = !isBusy && !isCheckingUpdate,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(
                        if (remoteRelease == null) R.string.plugin_online_fetch_btn else R.string.common_refresh
                    ),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            val release = remoteRelease
            if (release == null) {
                Text(
                    text = stringResource(R.string.plugin_online_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)
                )
            } else if (!release.isChecksumFromOfficialGitHub && !isChecksumMirrorConfirmed) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.plugin_online_mirror_gate),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    FilledTonalButton(
                        onClick = onConfirmMirrorChecksum,
                        enabled = !isBusy && !isCheckingUpdate,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.plugin_mirror_trust_btn),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            } else {
                val packs = remember(release) { release.buildOnlineZvcPacks() }
                if (packs.isEmpty()) {
                    Text(
                        text = stringResource(R.string.plugin_online_none, release.tagName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)
                    )
                } else {
                    val installedLower = remember(installedZvcFiles) {
                        installedZvcFiles.map { it.name.lowercase() }.toSet()
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        packs.forEachIndexed { index, pack ->
                            if (index > 0) {
                                HorizontalDivider(
                                    thickness = 0.8.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f),
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                            }
                            val isInstalled = pack.knownFileNames.isNotEmpty() &&
                                pack.knownFileNames.all { it.lowercase() in installedLower }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = pack.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isInstalled) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.plugin_pack_installed),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    val sizeNote = if (pack.sizeBytes > 0L) " · ${formatPluginBytes(pack.sizeBytes)}" else ""
                                    Text(
                                        text = "${pack.description}$sizeNote",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (isInstalled && pack.knownFileNames.isNotEmpty()) {
                                    TextButton(
                                        onClick = { onUninstallPack(pack.knownFileNames) },
                                        enabled = !isBusy,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.plugin_pack_uninstall),
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }

                                FilledTonalButton(
                                    onClick = { onInstallPack(pack) },
                                    enabled = !isBusy,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = stringResource(if (isInstalled) R.string.plugin_pack_replace else R.string.plugin_pack_install),
                                        style = MaterialTheme.typography.labelMedium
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

@Composable
private fun PluginConsoleFileRow(
    primaryTitle: String,
    subtitle: String,
    rawFileName: String,
    badgeText: String?,
    isBadgeError: Boolean,
    isBusy: Boolean,
    isDeleteProtected: Boolean,
    onRename: (() -> Unit)?,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = primaryTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!badgeText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isBadgeError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        contentColor = if (isBadgeError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        }
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.width(4.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onRename != null) {
                IconButton(
                    onClick = onRename,
                    enabled = !isBusy
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.plugin_rename_cd, rawFileName),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            if (isDeleteProtected) {
                IconButton(
                    onClick = onDelete,
                    enabled = !isBusy
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = stringResource(R.string.plugin_core_protected_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                IconButton(
                    onClick = onDelete,
                    enabled = !isBusy
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.plugin_delete_cd, rawFileName),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@StringRes
internal fun resolveKnownModTitleRes(fileName: String): Int? {
    return when (fileName.trim().lowercase(Locale.ROOT)) {
        "aspectcrop.mod" -> R.string.plugin_mod_name_aspect_crop
        "lookpicker.mod" -> R.string.plugin_mod_name_look_picker
        "menutouchfull.mod" -> R.string.plugin_mod_name_menu_touch_full
        "screencal.mod" -> R.string.plugin_mod_name_screen_cal
        "shuttersound.mod" -> R.string.plugin_mod_name_shutter_sound
        "softskinmenu.mod" -> R.string.plugin_mod_name_soft_skin_menu
        "rearlcd60fps.mod" -> R.string.plugin_mod_name_rear_lcd_60fps
        "opengate32.mod" -> R.string.plugin_mod_name_open_gate_32
        else -> null
    }
}

internal fun formatAssetDisplayName(fileName: String): String {
    val trimmed = fileName.trim()
    val withoutExt = if (trimmed.lowercase(Locale.ROOT).endsWith(".bin")) {
        trimmed.dropLast(4)
    } else {
        trimmed
    }
    val cleaned = withoutExt
        .replace('_', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
    return cleaned.ifBlank { trimmed }
}

internal fun computeModsBudgetFraction(totalBytes: Long, modCount: Int): Float {
    val byteRatio = totalBytes.coerceAtLeast(0L).toFloat() / A7cPluginProtocol.MAX_MODS_TOTAL_BYTES.toFloat()
    val countRatio = modCount.coerceAtLeast(0).toFloat() / A7cPluginProtocol.MAX_MOD_COUNT.toFloat()
    return maxOf(byteRatio, countRatio).coerceIn(0f, 1f)
}

private fun formatPluginBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
