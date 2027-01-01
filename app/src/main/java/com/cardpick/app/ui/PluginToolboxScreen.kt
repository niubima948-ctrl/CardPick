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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Usb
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import com.cardpick.app.data.A7cExperimentalModNotice
import com.cardpick.app.data.A7cExperimentalModSpec
import com.cardpick.app.data.A7cFirmwareChannel
import com.cardpick.app.data.A7cFirmwareDetectionResult
import com.cardpick.app.data.A7cFirmwareDetectionStatus
import com.cardpick.app.data.A7cFirmwareDetector
import com.cardpick.app.data.A7cModFingerprintClass
import com.cardpick.app.data.A7cModVersionComparison
import com.cardpick.app.data.A7cPluginUpdateParser
import com.cardpick.app.data.A7cModsBackupMeta
import com.cardpick.app.data.A7cOnlineZvcPack
import com.cardpick.app.data.A7cPluginCardSnapshot
import com.cardpick.app.data.A7cPluginProtocol
import com.cardpick.app.data.A7cReleaseWriteGate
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
    firmwareDetection: A7cFirmwareDetectionResult? = null,
    confirmedChannel: A7cFirmwareChannel? = null,
    pendingFirmwareConfirm: A7cFirmwareConfirmationRequest? = null,
    pendingOptionalSafetyAction: PendingOptionalModSafetyAction? = null,
    universalZvcPacks: List<A7cOnlineZvcPack> = emptyList(),
    hasAllFilesAccess: Boolean,
    isDirectDriveEnabled: Boolean = false,
    usbDirectEmptyStatus: UsbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
    usbDirectFailureReason: String? = null,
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
    experimentalModNotices: Map<String, A7cExperimentalModNotice> = emptyMap(),
    activeExperimentalModNotice: A7cExperimentalModNotice? = null,
    isLoadingExperimentalNotice: Boolean = false,
    assetLibraryScan: AssetLibraryScanResult?,
    isLoadingAssetLibrary: Boolean,
    storageScanState: StorageScanUiState = StorageScanUiState.Idle,
    safeCleanPhase: SafeCleanPhase = SafeCleanPhase.Idle,
    deleteLockedFilesOnClean: Boolean = false,
    isGlobalBusy: Boolean = false,
    isGlobalScanning: Boolean = false,
    isRunningDiagnostics: Boolean = false,
    topPadding: Dp,
    initialPluginTab: Int = 0,
    onRequestAllFilesAccess: () -> Unit,
    onPickDirectory: () -> Unit,
    onRefresh: () -> Unit,
    onRetryUsbDirect: () -> Unit = onRefresh,
    onSwitchToSystemMount: () -> Unit = {},
    onToggleSafeMode: (Boolean) -> Unit,
    onCreateMissingDirs: () -> Unit,
    onResolvePickedFileName: (Uri) -> String?,
    onCheckUpdate: () -> Unit,
    onConfirmMirrorChecksum: () -> Unit,
    onInstallRemoteUpdate: (Set<String>) -> Unit,
    onConfirmPluginUpdatePlan: (Set<String>) -> Unit,
    onDismissPluginUpdatePlan: () -> Unit,
    onOpenExperimentalModNotice: (A7cExperimentalModSpec) -> Unit = {},
    onDismissExperimentalModNotice: () -> Unit = {},
    onInstallExperimentalMod: (A7cExperimentalModNotice) -> Unit = {},
    onConfirmFirmwareChannel: (A7cFirmwareChannel) -> Unit = {},
    onDismissFirmwareConfirm: () -> Unit = {},
    onRequestManualFirmwareChannel: (A7cFirmwareChannel) -> Unit = {},
    onConfirmOptionalSafetyAction: () -> Unit = {},
    onDismissOptionalSafetyAction: () -> Unit = {},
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
    onStartStorageScan: (Boolean) -> Unit = {},
    onCancelStorageScan: () -> Unit = {},
    onToggleDeleteLockedFiles: (Boolean) -> Unit = {},
    onStartSafeCardClean: () -> Unit = {},
    onCancelSafeCardClean: () -> Unit = {},
    onDismissSafeCleanResult: () -> Unit = {},
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latestSnapshot by androidx.compose.runtime.rememberUpdatedState(snapshot)
    var selectedPluginTab by rememberSaveable { mutableIntStateOf(initialPluginTab) } // 0 = ZVC, 1 = SOUNDS, 2 = mods, 3 = Storage
    val isStorageViewActive = (snapshot.connectionStatus == PluginCardConnectionStatus.PLUGIN_CARD && selectedPluginTab == 3) ||
        snapshot.connectionStatus == PluginCardConnectionStatus.STANDARD_CARD
    DisposableEffect(isStorageViewActive, snapshot.connectionStatus, snapshot.volumeId, snapshot.channel) {
        if (isStorageViewActive) {
            onStartStorageScan(false)
        }
        onDispose {
            if (isStorageViewActive) {
                onCancelStorageScan()
            }
        }
    }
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
                        isDirectDriveEnabled = isDirectDriveEnabled,
                        usbDirectEmptyStatus = usbDirectEmptyStatus,
                        usbDirectFailureReason = usbDirectFailureReason,
                        isLoading = isLoading,
                        onRequestAllFilesAccess = onRequestAllFilesAccess,
                        onRefresh = onRefresh,
                        onPickDirectory = onPickDirectory,
                        onRetryUsbDirect = onRetryUsbDirect,
                        onSwitchToSystemMount = onSwitchToSystemMount,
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
                    StandardCardWithStorageView(
                        topPadding = topPadding,
                        snapshot = snapshot,
                        isLoading = isLoading,
                        storageScanState = storageScanState,
                        safeCleanPhase = safeCleanPhase,
                        deleteLockedFilesOnClean = deleteLockedFilesOnClean,
                        isGlobalBusy = isGlobalBusy,
                        isGlobalScanning = isGlobalScanning,
                        isRunningDiagnostics = isRunningDiagnostics,
                        onRefresh = {
                            onRefresh()
                            onStartStorageScan(true)
                        },
                        onPickDirectory = onPickDirectory,
                        onToggleDeleteLocked = onToggleDeleteLockedFiles,
                        onStartSafeClean = onStartSafeCardClean,
                        onCancelSafeClean = onCancelSafeCardClean,
                        onDismissCleanResult = onDismissSafeCleanResult
                    )
                }

                PluginCardConnectionStatus.PLUGIN_CARD -> {
                    PluginCardManagementContent(
                        topPadding = topPadding,
                        snapshot = snapshot,
                        firmwareDetection = firmwareDetection,
                        confirmedChannel = confirmedChannel,
                        universalZvcPacks = universalZvcPacks,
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
                        experimentalModNotices = experimentalModNotices,
                        selectedPluginTab = selectedPluginTab,
                        onSelectPluginTab = { selectedPluginTab = it },
                        selectedOptionalMods = selectedOptionalMods,
                        onToggleOptionalMod = onToggleOptionalMod,
                        onOpenExperimentalModNotice = onOpenExperimentalModNotice,
                        onRequestToggleSafeMode = { showSafeModeConfirm = true },
                        onDisableSafeMode = { onToggleSafeMode(false) },
                        onCreateMissingDirs = onCreateMissingDirs,
                        onCheckUpdate = onCheckUpdate,
                        onConfirmMirrorChecksum = onConfirmMirrorChecksum,
                        onInstallRemoteUpdate = onInstallRemoteUpdate,
                        onRequestManualFirmwareChannel = onRequestManualFirmwareChannel,
                        onRequestRollback = {
                            val backupNamesLower = backupMeta?.fileNames.orEmpty().map { it.lowercase() }.toSet()
                            val willDropOptional = backupMeta != null && snapshot.modFiles.any {
                                A7cPluginProtocol.isExperimentalMod(it.name) && it.name.lowercase() !in backupNamesLower
                            }
                            if (willDropOptional) {
                                // Go directly to ViewModel's mandatory optional-mod safety dialog (avoid double modal)
                                onRollbackMods()
                            } else {
                                showRollbackConfirm = true
                            }
                        },
                        onLaunchModImport = { modPickerLauncher.launch(arrayOf("*/*")) },
                        onRequestDeleteMod = { name ->
                            if (A7cPluginProtocol.isProtectedCoreMod(name)) {
                                onShowMessage(context.getString(R.string.plugin_core_protected_msg, name))
                            } else if (A7cPluginProtocol.isExperimentalMod(name)) {
                                // Go directly to ViewModel's mandatory optional-mod safety dialog (avoid double modal)
                                onDeleteMod(name)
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
                        },
                        storageScanState = storageScanState,
                        safeCleanPhase = safeCleanPhase,
                        deleteLockedFilesOnClean = deleteLockedFilesOnClean,
                        isGlobalBusy = isGlobalBusy,
                        isGlobalScanning = isGlobalScanning,
                        isRunningDiagnostics = isRunningDiagnostics,
                        onRescanStorage = { onStartStorageScan(true) },
                        onToggleDeleteLocked = onToggleDeleteLockedFiles,
                        onStartSafeClean = onStartSafeCardClean,
                        onCancelSafeClean = onCancelSafeCardClean,
                        onDismissCleanResult = onDismissSafeCleanResult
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
    activeExperimentalModNotice?.let { notice ->
        val cardMatch = snapshot.modFiles.firstOrNull {
            it.name.equals(notice.fileName, ignoreCase = true)
        }
        val isInstalled = cardMatch != null
        val isInstalledLatest = cardMatch != null && notice.matchesInstalledSha256(cardMatch.sha256)
        ExperimentalModNoticeBottomSheet(
            notice = notice,
            isLoadingNotice = isLoadingExperimentalNotice,
            isInstalled = isInstalled,
            isInstalledLatest = isInstalledLatest,
            isBusy = isBusy,
            onDismiss = onDismissExperimentalModNotice,
            onConfirmInstall = { onInstallExperimentalMod(notice) }
        )
    }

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

                    if (plan.baseUpgradeReminderText.isNotBlank()) {
                        val cardPickColors = LocalCardPickColors.current
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cardPickColors.amber.container,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = plan.baseUpgradeReminderText,
                                style = MaterialTheme.typography.bodySmall,
                                color = cardPickColors.amber.onContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (plan.optionalSoftSkinOnCard) {
                        val cardPickColors = LocalCardPickColors.current
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cardPickColors.amber.container,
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
                                    color = cardPickColors.amber.onContainer
                                )
                                Text(
                                    text = stringResource(R.string.plugin_update_softskin_warn),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cardPickColors.amber.onContainer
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
                                        color = cardPickColors.amber.onContainer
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
        val cardPickColors = LocalCardPickColors.current
        AlertDialog(
            onDismissRequest = { showSafeModeConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = if (isDisabling) MaterialTheme.colorScheme.primary else cardPickColors.amber.accent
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

    // First-time / card-swap / detection-change / manual firmware channel confirmation dialog
    pendingFirmwareConfirm?.let { req ->
        val cardPickColors = LocalCardPickColors.current
        val channel = req.candidateChannel
        val repoLabel = "${channel.repoOwner}/${channel.repoName}"
        val hintPart = req.detectedReleaseHint?.let {
            if (com.cardpick.app.data.AppStrings.isZh()) "（$it）" else " ($it)"
        }.orEmpty()
        AlertDialog(
            onDismissRequest = onDismissFirmwareConfirm,
            icon = {
                Icon(
                    imageVector = if (req.isManualSelection || req.isDetectionChanged) {
                        Icons.Rounded.WarningAmber
                    } else {
                        Icons.Rounded.VerifiedUser
                    },
                    contentDescription = null,
                    tint = if (req.isManualSelection || req.isDetectionChanged) {
                        cardPickColors.amber.accent
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.plugin_fw_confirm_title, channel.shortLabel))
                    if (req.isDetectionChanged) {
                        Surface(
                            shape = CircleShape,
                            color = cardPickColors.amber.container,
                            contentColor = cardPickColors.amber.onContainer
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_fw_confirm_changed_badge),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (req.isManualSelection) {
                            stringResource(
                                R.string.plugin_fw_confirm_body_manual,
                                channel.shortLabel,
                                channel.firmwareVersionText,
                                repoLabel
                            )
                        } else {
                            stringResource(
                                R.string.plugin_fw_confirm_body_auto,
                                channel.shortLabel,
                                hintPart,
                                channel.firmwareVersionText,
                                repoLabel
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (channel == A7cFirmwareChannel.FW_203) {
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(A7cFirmwareDetector.FW203_INSTALL_GUIDE_URL))
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_fw_pc_guide_btn),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onConfirmFirmwareChannel(channel) }) {
                    Text(stringResource(R.string.plugin_fw_confirm_btn, channel.shortLabel))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissFirmwareConfirm) {
                    Text(stringResource(R.string.plugin_fw_view_only_btn))
                }
            }
        )
    }

    // Mandatory safety confirmation before deleting or rolling back SoftSkin / OpenGate / NativeT (FW 2.00 & FW 2.03)
    pendingOptionalSafetyAction?.let { action ->
        AlertDialog(
            onDismissRequest = onDismissOptionalSafetyAction,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text(action.title) },
            text = {
                Text(
                    text = action.body,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmOptionalSafetyAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.plugin_optional_safety_confirm_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissOptionalSafetyAction) {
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
        val isNativeT = req.isMod && req.fileName.trim().equals("NativeT.mod", ignoreCase = true)
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            icon = {
                Icon(
                    imageVector = if (isSoftSkin || isNativeT) Icons.Rounded.WarningAmber else Icons.Rounded.DeleteOutline,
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
                    if (isSoftSkin || isNativeT) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(
                                    if (isSoftSkin) R.string.plugin_delete_softskin_warn else R.string.plugin_delete_nativet_warn
                                ),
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
    isDirectDriveEnabled: Boolean = false,
    usbDirectEmptyStatus: UsbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
    usbDirectFailureReason: String? = null,
    isLoading: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onRefresh: () -> Unit,
    onPickDirectory: () -> Unit,
    onRetryUsbDirect: () -> Unit = onRefresh,
    onSwitchToSystemMount: () -> Unit = {},
    onOpenSoundStudio: () -> Unit = {}
) {
    val cardPickColors = LocalCardPickColors.current
    if (isDirectDriveEnabled) {
        val isPermIssue = usbDirectEmptyStatus == UsbDirectEmptyStatus.PERMISSION_DENIED ||
            usbDirectEmptyStatus == UsbDirectEmptyStatus.PERMISSION_TIMEOUT
        val title = when (usbDirectEmptyStatus) {
            UsbDirectEmptyStatus.WAITING -> stringResource(R.string.empty_usb_direct_waiting_title)
            UsbDirectEmptyStatus.PERMISSION_DENIED,
            UsbDirectEmptyStatus.PERMISSION_TIMEOUT -> stringResource(R.string.empty_usb_direct_perm_title)
            UsbDirectEmptyStatus.FAILED -> stringResource(R.string.empty_usb_direct_failed_title)
        }
        val subtitle = when (usbDirectEmptyStatus) {
            UsbDirectEmptyStatus.WAITING -> stringResource(R.string.empty_usb_direct_waiting_sub)
            UsbDirectEmptyStatus.PERMISSION_DENIED -> stringResource(R.string.empty_usb_direct_denied_sub)
            UsbDirectEmptyStatus.PERMISSION_TIMEOUT -> stringResource(R.string.empty_usb_direct_timeout_sub)
            UsbDirectEmptyStatus.FAILED -> usbDirectFailureReason
                ?.takeIf { it.isNotBlank() }
                ?.let { stringResource(R.string.snack_usb_direct_failed, it) }
                ?: stringResource(R.string.empty_usb_direct_failed_sub)
        }
        ExpressiveEmptyStateScaffold(
            icon = Icons.Rounded.Usb,
            title = title,
            subtitle = subtitle,
            badgeContainerColor = cardPickColors.emerald.container,
            badgeContentColor = cardPickColors.emerald.onContainer,
            badgeHaloColor = cardPickColors.emerald.accent.copy(alpha = 0.14f),
            topPadding = topPadding,
            isLoading = isLoading,
            primaryLabel = stringResource(
                if (isPermIssue) R.string.action_retry_usb_permission else R.string.action_reconnect_usb_direct
            ),
            primaryIcon = Icons.Rounded.Refresh,
            onPrimaryClick = onRetryUsbDirect,
            secondaryLabel = stringResource(R.string.action_switch_to_system_mount),
            secondaryIcon = Icons.Rounded.SdCard,
            onSecondaryClick = onSwitchToSystemMount,
            tertiaryLabel = stringResource(R.string.sound_studio_entry_btn),
            tertiaryIcon = Icons.Rounded.GraphicEq,
            onTertiaryClick = onOpenSoundStudio
        )
        return
    }
    ExpressiveEmptyStateScaffold(
        icon = Icons.Rounded.Extension,
        title = stringResource(R.string.plugin_empty_title),
        subtitle = stringResource(R.string.plugin_empty_sub),
        badgeContainerColor = cardPickColors.emerald.container,
        badgeContentColor = cardPickColors.emerald.onContainer,
        badgeHaloColor = cardPickColors.emerald.accent.copy(alpha = 0.14f),
        topPadding = topPadding,
        isLoading = isLoading,
        primaryLabel = stringResource(
            if (hasAllFilesAccess) R.string.plugin_empty_refresh else R.string.plugin_empty_grant_all
        ),
        primaryIcon = if (hasAllFilesAccess) Icons.Rounded.Refresh else null,
        onPrimaryClick = if (hasAllFilesAccess) onRefresh else onRequestAllFilesAccess,
        secondaryLabel = stringResource(
            if (hasAllFilesAccess) R.string.plugin_empty_pick_root else R.string.plugin_empty_grant_root
        ),
        secondaryIcon = Icons.Rounded.FolderOpen,
        onSecondaryClick = onPickDirectory,
        tertiaryLabel = stringResource(R.string.sound_studio_entry_btn),
        tertiaryIcon = Icons.Rounded.GraphicEq,
        onTertiaryClick = onOpenSoundStudio
    )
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
    val cardPickColors = LocalCardPickColors.current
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
            color = cardPickColors.floatingCardSurface,
            border = cardPickColors.floatingCardBorder,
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

@Composable
private fun StandardCardWithStorageView(
    topPadding: Dp,
    snapshot: A7cPluginCardSnapshot,
    isLoading: Boolean,
    storageScanState: StorageScanUiState,
    safeCleanPhase: SafeCleanPhase,
    deleteLockedFilesOnClean: Boolean,
    isGlobalBusy: Boolean,
    isGlobalScanning: Boolean,
    isRunningDiagnostics: Boolean,
    onRefresh: () -> Unit,
    onPickDirectory: () -> Unit,
    onToggleDeleteLocked: (Boolean) -> Unit,
    onStartSafeClean: () -> Unit,
    onCancelSafeClean: () -> Unit,
    onDismissCleanResult: () -> Unit
) {
    val cardPickColors = LocalCardPickColors.current
    val isRefreshingStorage = isLoading || storageScanState is StorageScanUiState.Scanning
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
        item(key = "standard_card_header") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = cardPickColors.floatingCardSurface,
                border = cardPickColors.floatingCardBorder,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.SdCard,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.plugin_no_mods_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(
                                    R.string.plugin_no_mods_sub,
                                    snapshot.volumeLabel.ifBlank { stringResource(R.string.common_sd_card) }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            enabled = !isGlobalBusy && !isRunningDiagnostics && !isRefreshingStorage
                        ) {
                            if (isRefreshingStorage) {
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
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = onRefresh,
                            enabled = !isGlobalBusy && !isRunningDiagnostics && !isRefreshingStorage,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.common_refresh),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onPickDirectory,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_reselect_root_btn),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item(key = "standard_card_storage") {
            SdCardStorageWorkspace(
                scanState = storageScanState,
                safeCleanPhase = safeCleanPhase,
                deleteLockedFiles = deleteLockedFilesOnClean,
                isGlobalBusy = isGlobalBusy,
                isGlobalScanning = isGlobalScanning,
                isRunningDiagnostics = isRunningDiagnostics,
                onToggleDeleteLocked = onToggleDeleteLocked,
                onStartSafeClean = onStartSafeClean,
                onCancelSafeClean = onCancelSafeClean,
                onDismissCleanResult = onDismissCleanResult
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginCardManagementContent(
    topPadding: Dp,
    snapshot: A7cPluginCardSnapshot,
    firmwareDetection: A7cFirmwareDetectionResult?,
    confirmedChannel: A7cFirmwareChannel?,
    universalZvcPacks: List<A7cOnlineZvcPack>,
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
    experimentalModNotices: Map<String, A7cExperimentalModNotice>,
    selectedPluginTab: Int,
    onSelectPluginTab: (Int) -> Unit,
    selectedOptionalMods: Set<String>,
    onToggleOptionalMod: (String, Boolean) -> Unit,
    onOpenExperimentalModNotice: (A7cExperimentalModSpec) -> Unit,
    onRequestToggleSafeMode: () -> Unit,
    onDisableSafeMode: () -> Unit,
    onCreateMissingDirs: () -> Unit,
    onCheckUpdate: () -> Unit,
    onConfirmMirrorChecksum: () -> Unit,
    onInstallRemoteUpdate: (Set<String>) -> Unit,
    onRequestManualFirmwareChannel: (A7cFirmwareChannel) -> Unit,
    onRequestRollback: () -> Unit,
    onLaunchModImport: () -> Unit,
    onRequestDeleteMod: (String) -> Unit,
    onOpenAssetLibrary: (String) -> Unit,
    onOpenSoundStudio: () -> Unit,
    onLaunchMultiBinImport: (String) -> Unit,
    onInstallOnlineZvcPack: (A7cOnlineZvcPack) -> Unit,
    onUninstallOnlineZvcPack: (List<String>) -> Unit,
    onRequestRenameBin: (String, String, List<String>) -> Unit,
    onRequestDeleteBin: (String, String) -> Unit,
    storageScanState: StorageScanUiState,
    safeCleanPhase: SafeCleanPhase,
    deleteLockedFilesOnClean: Boolean,
    isGlobalBusy: Boolean,
    isGlobalScanning: Boolean,
    isRunningDiagnostics: Boolean,
    onRescanStorage: () -> Unit,
    onToggleDeleteLocked: (Boolean) -> Unit,
    onStartSafeClean: () -> Unit,
    onCancelSafeClean: () -> Unit,
    onDismissCleanResult: () -> Unit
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
                isLoading = isLoading || (selectedPluginTab == 3 && storageScanState is StorageScanUiState.Scanning),
                isBusy = isBusy || isGlobalBusy || isRunningDiagnostics,
                onRefresh = {
                    onRefresh()
                    if (selectedPluginTab == 3) {
                        onRescanStorage()
                    }
                },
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
                val cardPickColors = LocalCardPickColors.current
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cardPickColors.amber.container,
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
                            tint = cardPickColors.amber.onContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.plugin_dirs_missing_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = cardPickColors.amber.onContainer
                            )
                            Text(
                                text = stringResource(
                                    R.string.plugin_dirs_missing_sub,
                                    snapshot.missingRequiredDirs.joinToString(stringResource(R.string.common_list_separator)) { "$it/" }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = cardPickColors.amber.onContainer.copy(alpha = 0.9f),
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

        // 3. Flat M3 4-tab navigation bar (0 = Looks, 1 = Sounds, 2 = Mods, 3 = Storage)
        item(key = "plugin_flat_tabs") {
            PluginFlatTabBar(
                labels = listOf(
                    stringResource(R.string.plugin_tab_zvc),
                    stringResource(R.string.plugin_tab_sounds),
                    stringResource(R.string.plugin_tab_mods),
                    stringResource(R.string.plugin_tab_storage)
                ),
                selectedIndex = selectedPluginTab.coerceIn(0, 3),
                onSelect = onSelectPluginTab
            )
        }

        if (selectedPluginTab == 3) {
            item(key = "plugin_storage_workspace") {
                SdCardStorageWorkspace(
                    scanState = storageScanState,
                    safeCleanPhase = safeCleanPhase,
                    deleteLockedFiles = deleteLockedFilesOnClean,
                    isGlobalBusy = isGlobalBusy,
                    isGlobalScanning = isGlobalScanning,
                    isRunningDiagnostics = isRunningDiagnostics,
                    onToggleDeleteLocked = onToggleDeleteLocked,
                    onStartSafeClean = onStartSafeClean,
                    onCancelSafeClean = onCancelSafeClean,
                    onDismissCleanResult = onDismissCleanResult
                )
            }
        } else if (selectedPluginTab == 0 || selectedPluginTab == 1) {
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
                    if (isDirMissing) {
                        Text(
                            text = stringResource(R.string.plugin_dir_auto_create),
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalCardPickColors.current.amber.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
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
                val cardPickColors = LocalCardPickColors.current
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = cardPickColors.floatingCardSurface,
                    border = cardPickColors.floatingCardBorder,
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
                        universalZvcPacks = universalZvcPacks,
                        installedZvcFiles = snapshot.zvcFiles,
                        isChecksumMirrorConfirmed = isChecksumMirrorConfirmed,
                        isCheckingUpdate = isCheckingUpdate,
                        updateError = updateError,
                        isHardBlocked = firmwareDetection?.isHardBlocked == true,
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
            // Firmware channel status / conflict diagnostic banner
            if (firmwareDetection != null) {
                item(key = "mods_firmware_banner") {
                    FirmwareDetectionBanner(
                        detection = firmwareDetection,
                        confirmedChannel = confirmedChannel,
                        isBusy = isBusy,
                        onRequestManualChannel = onRequestManualFirmwareChannel
                    )
                }
            }

            item(key = "mods_toolbar") {
                val isHardBlocked = firmwareDetection?.isHardBlocked == true
                val isChannelUnconfirmed = firmwareDetection != null && confirmedChannel == null && !isHardBlocked
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        FilledTonalButton(
                            onClick = onCheckUpdate,
                            enabled = !isBusy && !isCheckingUpdate && !isHardBlocked,
                            shape = CircleShape,
                            colors = if (isChannelUnconfirmed) {
                                ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                ButtonDefaults.filledTonalButtonColors()
                            },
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
                            enabled = !isBusy && !isHardBlocked,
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
                                    tint = LocalCardPickColors.current.amber.accent,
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
                    val isBaseGateBlocked = remoteRelease.writeGate == A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED
                    val showEnPackBadge = remoteRelease.preferEnglishPackage &&
                        remoteRelease.coreModsAsset.name.lowercase().contains("-en")
                    val showZhVerifiedBadge = remoteRelease.isChineseOnlyVerified
                    val checksumShortSource = remoteRelease.checksumSourceLabel
                        .removePrefix("国内加速 (")
                        .removePrefix("Mirror (")
                        .removeSuffix(")")

                    val cardPickColors = LocalCardPickColors.current
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = cardPickColors.floatingCardSurface,
                        border = if (mirrorNeedsConfirm) {
                            BorderStroke(1.dp, cardPickColors.amber.accent.copy(alpha = 0.65f))
                        } else {
                            cardPickColors.floatingCardBorder
                                ?: BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        },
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
                                if (showZhVerifiedBadge) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ) {
                                        Text(
                                            text = stringResource(R.string.plugin_pkg_lang_zh_verified_badge),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = if (remoteRelease.isChecksumFromOfficialGitHub) {
                                        cardPickColors.emerald.container
                                    } else {
                                        cardPickColors.amber.container
                                    },
                                    contentColor = if (remoteRelease.isChecksumFromOfficialGitHub) {
                                        cardPickColors.emerald.onContainer
                                    } else {
                                        cardPickColors.amber.onContainer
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
                                    color = cardPickColors.amber.container,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.plugin_mirror_warning, checksumShortSource),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cardPickColors.amber.onContainer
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
                            } else if (isBaseGateBlocked) {
                                val ctx = LocalContext.current
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = remoteRelease.writeGateReason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        if (remoteRelease.releaseWebUrl.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    runCatching {
                                                        ctx.startActivity(
                                                            Intent(Intent.ACTION_VIEW, Uri.parse(remoteRelease.releaseWebUrl))
                                                        )
                                                    }
                                                },
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.plugin_fw_release_notes_btn),
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                            }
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
                                            cardPickColors.emerald.accent
                                        } else {
                                            cardPickColors.amber.accent
                                        }
                                    )
                                }

                                if (remoteRelease.optionalModEntries.isNotEmpty() &&
                                    remoteRelease.firmwareChannel != A7cFirmwareChannel.FW_203
                                ) {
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
                                                                        cardPickColors.amber.container
                                                                    } else {
                                                                        cardPickColors.emerald.container
                                                                    },
                                                                    contentColor = if (isOptUpdateAvailable) {
                                                                        cardPickColors.amber.onContainer
                                                                    } else {
                                                                        cardPickColors.emerald.onContainer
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
                                                            cardPickColors.amber.accent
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
                                                color = cardPickColors.amber.accent,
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

                                // Inline Notice-First Experimental / Optional Mods (channel-aware: FW 2.03 hides NativeT)
                                val preferEnglish = !com.cardpick.app.data.AppStrings.isZh()
                                val activeChannel = remoteRelease.firmwareChannel
                                val pendingExperimentalItems = A7cPluginUpdateParser.knownExperimentalModsFor(activeChannel).mapNotNull { spec ->
                                    val cachedNotice = experimentalModNotices[spec.id]?.takeIf {
                                        it.preferEnglish == preferEnglish && it.firmwareChannel == activeChannel
                                    }
                                    val effectiveNotice = cachedNotice ?: if (activeChannel == A7cFirmwareChannel.FW_203) {
                                        val optEntry = remoteRelease.optionalModEntries.firstOrNull {
                                            it.fileName.equals(spec.fileName, ignoreCase = true)
                                        }
                                        A7cPluginUpdateParser.buildFw203OptionalNotice(
                                            spec = spec,
                                            preferEnglish = preferEnglish,
                                            optionalEntry = optEntry
                                        )
                                    } else {
                                        A7cPluginUpdateParser.buildFallbackExperimentalNotice(spec, preferEnglish)
                                    }
                                    val cardMatch = snapshot.modFiles.firstOrNull {
                                        it.name.equals(spec.fileName, ignoreCase = true)
                                    }
                                    val isInstalledLatest = cardMatch != null &&
                                        effectiveNotice.matchesInstalledSha256(cardMatch.sha256)
                                    if (isInstalledLatest) {
                                        null
                                    } else {
                                        Triple(spec, effectiveNotice, cardMatch != null)
                                    }
                                }

                                if (pendingExperimentalItems.isNotEmpty()) {
                                    HorizontalDivider(
                                        thickness = 0.8.dp,
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Science,
                                                contentDescription = null,
                                                tint = cardPickColors.amber.accent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.plugin_exp_section_title),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        pendingExperimentalItems.forEachIndexed { idx, (spec, effectiveNotice, isUpdateAvailable) ->
                                            if (idx > 0) {
                                                HorizontalDivider(
                                                    thickness = 0.6.dp,
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                                                )
                                            }
                                            val title = resolveKnownModTitleRes(spec.fileName)?.let { stringResource(it) }
                                                ?: spec.fileName
                                            val sizeStr = formatPluginBytes(effectiveNotice.sizeBytes)
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable(enabled = !isBusy) {
                                                        onOpenExperimentalModNotice(spec)
                                                    }
                                                    .padding(vertical = 8.dp)
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                                ) {
                                                    Text(
                                                        text = title,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "${spec.fileName} · $sizeStr",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Surface(
                                                    shape = CircleShape,
                                                    color = if (isUpdateAvailable) {
                                                        cardPickColors.amber.container
                                                    } else {
                                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                                    },
                                                    contentColor = if (isUpdateAvailable) {
                                                        cardPickColors.amber.onContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant
                                                    }
                                                ) {
                                                    Text(
                                                        text = stringResource(
                                                            if (isUpdateAvailable) {
                                                                R.string.plugin_exp_status_update
                                                            } else {
                                                                R.string.plugin_exp_status_not_installed
                                                            }
                                                        ),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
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

            // Installed .mod list (single-layer surface, semantic titles, no timestamps)
            item(key = "mods_list_card") {
                val cardPickColors = LocalCardPickColors.current
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = cardPickColors.floatingCardSurface,
                    border = cardPickColors.floatingCardBorder,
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
                                val isExpMod = file.isSoftSkin || A7cPluginProtocol.isExperimentalMod(file.name)
                                PluginConsoleFileRow(
                                    primaryTitle = primaryTitle,
                                    subtitle = subtitle,
                                    rawFileName = file.name,
                                    badgeText = when {
                                        file.isProtectedCore -> stringResource(R.string.plugin_tag_core)
                                        !file.isFormatValid -> stringResource(R.string.plugin_tag_invalid)
                                        else -> null
                                    },
                                    isBadgeError = !file.isFormatValid,
                                    showExperimentalIcon = isExpMod,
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

            // Dual-repo non-commercial attribution & PC base-loader install boundary footer
            item(key = "mods_attribution_footer") {
                val ctx = LocalContext.current
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.plugin_attribution_footer),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (confirmedChannel == A7cFirmwareChannel.FW_203 ||
                        firmwareDetection?.status == A7cFirmwareDetectionStatus.LEGACY_V0X_NEEDS_PC
                    ) {
                        TextButton(
                            onClick = {
                                runCatching {
                                    ctx.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(A7cFirmwareDetector.FW203_INSTALL_GUIDE_URL))
                                    )
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_fw_pc_guide_btn),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FirmwareDetectionBanner(
    detection: A7cFirmwareDetectionResult,
    confirmedChannel: A7cFirmwareChannel?,
    isBusy: Boolean,
    onRequestManualChannel: (A7cFirmwareChannel) -> Unit
) {
    val ctx = LocalContext.current
    val cardPickColors = LocalCardPickColors.current
    when {
        detection.status == A7cFirmwareDetectionStatus.MIXED_CONFLICT ||
            detection.status == A7cFirmwareDetectionStatus.LEGACY_V0X_NEEDS_PC -> {
            val isMixed = detection.status == A7cFirmwareDetectionStatus.MIXED_CONFLICT
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isMixed) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    cardPickColors.amber.container
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                val fg = if (isMixed) MaterialTheme.colorScheme.onErrorContainer else cardPickColors.amber.onContainer
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(
                                if (isMixed) R.string.plugin_fw_banner_mixed_title
                                else R.string.plugin_fw_banner_legacy_title
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = fg
                        )
                    }
                    Text(
                        text = stringResource(
                            if (isMixed) R.string.plugin_fw_banner_mixed_desc
                            else R.string.plugin_fw_banner_legacy_desc
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = fg
                    )
                    if (detection.fileMatches.isNotEmpty()) {
                        val fw200Count = detection.fileMatches.count { it.classification == A7cModFingerprintClass.FW_200 }
                        val fw203Count = detection.fileMatches.count {
                            it.classification == A7cModFingerprintClass.FW_203_V1X ||
                                it.classification == A7cModFingerprintClass.FW_203_LEGACY_V0X
                        }
                        val hasCrossFwMix = fw200Count > 0 && fw203Count > 0
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            detection.fileMatches.forEach { m ->
                                val classLabel = stringResource(
                                    when (m.classification) {
                                        A7cModFingerprintClass.FW_200 -> R.string.plugin_fw_class_200
                                        A7cModFingerprintClass.FW_203_V1X -> R.string.plugin_fw_class_203
                                        A7cModFingerprintClass.FW_203_LEGACY_V0X -> R.string.plugin_fw_class_legacy
                                        A7cModFingerprintClass.FORBIDDEN_OPENGATE_CHECK -> R.string.plugin_fw_class_forbidden
                                        A7cModFingerprintClass.UNKNOWN -> R.string.plugin_fw_class_unknown
                                    }
                                )
                                val isConflictHighlight = isMixed && when (m.classification) {
                                    A7cModFingerprintClass.FORBIDDEN_OPENGATE_CHECK -> true
                                    A7cModFingerprintClass.FW_200 -> hasCrossFwMix && fw200Count <= fw203Count
                                    A7cModFingerprintClass.FW_203_V1X,
                                    A7cModFingerprintClass.FW_203_LEGACY_V0X -> hasCrossFwMix && fw203Count <= fw200Count
                                    A7cModFingerprintClass.UNKNOWN -> false
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = m.fileName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isConflictHighlight) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isConflictHighlight) fg else fg.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    if (isConflictHighlight) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        ) {
                                            Text(
                                                text = classLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = classLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            color = fg.copy(alpha = 0.85f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                ctx.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(A7cFirmwareDetector.FW203_INSTALL_GUIDE_URL))
                                )
                            }
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.plugin_fw_pc_guide_btn),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        detection.status == A7cFirmwareDetectionStatus.UNKNOWN_OR_EMPTY && confirmedChannel == null -> {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.plugin_fw_banner_unknown_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.plugin_fw_banner_unknown_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val selectColors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        FilledTonalButton(
                            onClick = { onRequestManualChannel(A7cFirmwareChannel.FW_200) },
                            enabled = !isBusy,
                            shape = CircleShape,
                            colors = selectColors,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_fw_select_200_btn),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                        FilledTonalButton(
                            onClick = { onRequestManualChannel(A7cFirmwareChannel.FW_203) },
                            enabled = !isBusy,
                            shape = CircleShape,
                            colors = selectColors,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_fw_select_203_btn),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        confirmedChannel != null -> {
            Surface(
                shape = CircleShape,
                color = cardPickColors.emerald.container,
                contentColor = cardPickColors.emerald.onContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        val hint = detection.detectedReleaseHint?.let { " · $it" }.orEmpty()
                        Text(
                            text = stringResource(R.string.plugin_fw_badge_confirmed, "${confirmedChannel.shortLabel}$hint"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        detection.recommendedChannel != null -> {
            val rec = detection.recommendedChannel
            Surface(
                shape = CircleShape,
                color = cardPickColors.amber.container,
                contentColor = cardPickColors.amber.onContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .clickable(enabled = !isBusy) { onRequestManualChannel(rec) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = stringResource(R.string.plugin_fw_badge_unconfirmed, rec.shortLabel),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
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
            val indicatorWidth = (tabWidth * 0.48f).coerceIn(24.dp, 48.dp)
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
                            softWrap = false,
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
    val cardPickColors = LocalCardPickColors.current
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
            cardPickColors.amber.accent
        else ->
            cardPickColors.emerald.accent
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cardPickColors.floatingCardSurface,
        border = cardPickColors.floatingCardBorder,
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
                                cardPickColors.amber.accent
                            } else {
                                cardPickColors.emerald.accent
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
                                cardPickColors.amber.accent
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            softWrap = false,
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
                                cardPickColors.amber.accent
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
                    color = cardPickColors.amber.container,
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
                            tint = cardPickColors.amber.onContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.plugin_safe_mode_active_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = cardPickColors.amber.onContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDisableSafeMode,
                            enabled = !isBusy
                        ) {
                            Text(
                                text = stringResource(R.string.plugin_safe_mode_disable_btn),
                                color = cardPickColors.amber.onContainer,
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
    universalZvcPacks: List<A7cOnlineZvcPack> = emptyList(),
    installedZvcFiles: List<PluginFileEntry>,
    isChecksumMirrorConfirmed: Boolean,
    isCheckingUpdate: Boolean,
    updateError: String? = null,
    isHardBlocked: Boolean = false,
    isBusy: Boolean,
    onCheckUpdate: () -> Unit,
    onConfirmMirrorChecksum: () -> Unit,
    onInstallPack: (A7cOnlineZvcPack) -> Unit,
    onUninstallPack: (List<String>) -> Unit
) {
    val cardPickColors = LocalCardPickColors.current
    val isFw203UniversalMode = remoteRelease?.firmwareChannel == A7cFirmwareChannel.FW_203 &&
        universalZvcPacks.isNotEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.plugin_online_packs_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isFw203UniversalMode) {
                    Surface(
                        shape = CircleShape,
                        color = cardPickColors.emerald.container,
                        contentColor = cardPickColors.emerald.onContainer
                    ) {
                        Text(
                            text = stringResource(R.string.plugin_zvc_universal_badge),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            TextButton(
                onClick = onCheckUpdate,
                enabled = !isBusy && !isCheckingUpdate && !isHardBlocked,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                if (isCheckingUpdate) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier.size(14.dp)
                    )
                } else {
                    Text(
                        text = stringResource(
                            if (remoteRelease == null) R.string.plugin_online_fetch_btn else R.string.common_refresh
                        ),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        if (updateError != null && remoteRelease == null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = updateError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cardPickColors.floatingCardSurface,
            border = cardPickColors.floatingCardBorder,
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
                        color = cardPickColors.amber.accent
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
                val packs = remember(release, universalZvcPacks) {
                    if (release.firmwareChannel == A7cFirmwareChannel.FW_203 && universalZvcPacks.isNotEmpty()) {
                        universalZvcPacks
                    } else {
                        release.buildOnlineZvcPacks()
                    }
                }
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
                                                color = cardPickColors.emerald.container,
                                                contentColor = cardPickColors.emerald.onContainer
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
    onDelete: () -> Unit,
    isBadgeWarning: Boolean = false,
    showExperimentalIcon: Boolean = false
) {
    val cardPickColors = LocalCardPickColors.current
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
                if (showExperimentalIcon) {
                    Icon(
                        imageVector = Icons.Rounded.Science,
                        contentDescription = stringResource(R.string.plugin_tag_exp),
                        tint = cardPickColors.amber.accent,
                        modifier = Modifier.size(15.dp)
                    )
                }
                if (!badgeText.isNullOrBlank()) {
                    val badgeContainer = when {
                        isBadgeError -> MaterialTheme.colorScheme.errorContainer
                        isBadgeWarning -> cardPickColors.amber.container
                        else -> cardPickColors.emerald.container
                    }
                    val badgeContent = when {
                        isBadgeError -> MaterialTheme.colorScheme.onErrorContainer
                        isBadgeWarning -> cardPickColors.amber.onContainer
                        else -> cardPickColors.emerald.onContainer
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeContainer,
                        contentColor = badgeContent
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
        "focusbracket.mod" -> R.string.plugin_mod_name_focus_bracket
        "rectally.mod" -> R.string.plugin_mod_name_rec_tally
        "histlevel.mod" -> R.string.plugin_mod_name_hist_level
        "gallerytouch.mod" -> R.string.plugin_mod_name_gallery_touch
        "nativet.mod" -> R.string.plugin_mod_name_native_t
        else -> null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExperimentalModNoticeBottomSheet(
    notice: A7cExperimentalModNotice,
    isLoadingNotice: Boolean,
    isInstalled: Boolean,
    isInstalledLatest: Boolean,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirmInstall: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        ExperimentalModNoticeSheetContent(
            notice = notice,
            isLoadingNotice = isLoadingNotice,
            isInstalled = isInstalled,
            isInstalledLatest = isInstalledLatest,
            isBusy = isBusy,
            onConfirmInstall = onConfirmInstall
        )
    }
}

@Composable
internal fun ExperimentalModNoticeSheetContent(
    notice: A7cExperimentalModNotice,
    isLoadingNotice: Boolean,
    isInstalled: Boolean,
    isInstalledLatest: Boolean,
    isBusy: Boolean,
    onConfirmInstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardPickColors = LocalCardPickColors.current
    val scrollState = rememberScrollState()
    var hasReachedBottom by remember(notice.id, notice.isFromOnlineReadme) { mutableStateOf(false) }
    val isAtBottom by remember(scrollState, notice.noticeBody) {
        derivedStateOf {
            scrollState.maxValue != Int.MAX_VALUE &&
                (scrollState.maxValue == 0 || scrollState.value >= (scrollState.maxValue - 24).coerceAtLeast(0))
        }
    }

    LaunchedEffect(isAtBottom, isLoadingNotice) {
        if (!isLoadingNotice && isAtBottom) {
            hasReachedBottom = true
        }
    }

    val modTitle = resolveKnownModTitleRes(notice.fileName)?.let { stringResource(it) } ?: notice.fileName
    val sourceText = when {
        isLoadingNotice -> stringResource(R.string.plugin_exp_sheet_loading)
        notice.isFromOnlineReadme && notice.isNoticeFromOfficialGitHub ->
            stringResource(R.string.plugin_exp_sheet_source_official)
        notice.isFromOnlineReadme -> {
            val cleanSource = notice.noticeSourceLabel
                .removePrefix("国内加速 (")
                .removePrefix("Mirror (")
                .removeSuffix(")")
            stringResource(R.string.plugin_exp_sheet_source_mirror, cleanSource)
        }
        else -> stringResource(R.string.plugin_exp_sheet_source_offline)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Badges row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = CircleShape,
                color = cardPickColors.amber.container,
                contentColor = cardPickColors.amber.onContainer
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.plugin_exp_sheet_badge),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Surface(
                shape = CircleShape,
                color = if (notice.isNoticeFromOfficialGitHub) {
                    cardPickColors.emerald.container
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                contentColor = if (notice.isNoticeFromOfficialGitHub) {
                    cardPickColors.emerald.onContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    if (isLoadingNotice) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(11.dp),
                            strokeWidth = 1.6.dp
                        )
                    } else if (notice.isNoticeFromOfficialGitHub) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = sourceText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Title + metadata
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = modTitle,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${notice.fileName} · ${formatPluginBytes(notice.sizeBytes)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Highlighted mandatory warning summary
        if (notice.warningSummary.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardPickColors.amber.container,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = cardPickColors.amber.onContainer,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp)
                    )
                    Text(
                        text = notice.warningSummary,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = cardPickColors.amber.onContainer
                    )
                }
            }
        }

        // Scrollable full notice body
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 340.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val paragraphs = remember(notice.noticeBody) {
                    notice.noticeBody.split('\n')
                }
                paragraphs.forEach { rawLine ->
                    val line = rawLine.trim()
                    if (line.isEmpty()) {
                        Spacer(Modifier.height(2.dp))
                    } else if (line.startsWith("【") && line.endsWith("】")) {
                        Text(
                            text = line.removePrefix("【").removeSuffix("】"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    } else if (line.startsWith("⚠ ")) {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = cardPickColors.amber.accent
                        )
                    } else {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        Button(
            onClick = onConfirmInstall,
            enabled = hasReachedBottom && !isBusy && !isLoadingNotice,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(
                imageVector = if (hasReachedBottom) Icons.Rounded.CloudDownload else Icons.Rounded.Lock,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(
                    when {
                        !hasReachedBottom -> R.string.plugin_exp_sheet_btn_locked
                        isInstalled && !isInstalledLatest -> R.string.plugin_exp_sheet_btn_update
                        isInstalled -> R.string.plugin_exp_sheet_btn_reinstall
                        else -> R.string.plugin_exp_sheet_btn_install
                    }
                ),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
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
