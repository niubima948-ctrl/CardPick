package com.cardpick.app.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cardpick.app.data.A7cModVersionComparison
import com.cardpick.app.data.A7cModsBackupMeta
import com.cardpick.app.data.A7cOnlineZvcPack
import com.cardpick.app.data.A7cPluginCardSnapshot
import com.cardpick.app.data.A7cPluginProtocol
import com.cardpick.app.data.A7cRemoteRelease
import com.cardpick.app.data.AssetLibraryItem
import com.cardpick.app.data.AssetLibraryScanResult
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
    onInstallRemoteUpdate: (Boolean) -> Unit,
    onConfirmPluginUpdatePlan: (Set<String>) -> Unit,
    onDismissPluginUpdatePlan: () -> Unit,
    onRollbackMods: () -> Unit,
    onInstallOnlineZvcPack: (A7cOnlineZvcPack) -> Unit,
    onUninstallOnlineZvcPack: (List<String>) -> Unit,
    onLoadAssetLibrary: (String) -> Unit,
    onBindAssetLibraryTree: (Uri, String) -> Unit,
    onResetAssetLibraryToDefault: (String) -> Unit,
    onImportAssetLibraryItems: (String, List<AssetLibraryItem>, Boolean) -> Unit,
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
    var selectedResourceTab by remember { mutableIntStateOf(0) } // 0 = ZVC, 1 = SOUNDS
    var pendingOverwrite by remember { mutableStateOf<PendingOverwriteImport?>(null) }
    var pendingBatchOverwrite by remember { mutableStateOf<PendingBatchBinOverwrite?>(null) }
    var pendingDelete by remember { mutableStateOf<PendingDeletePluginFile?>(null) }
    var pendingRename by remember { mutableStateOf<PendingRenameBinFile?>(null) }
    var showRollbackConfirm by remember { mutableStateOf(false) }
    var assetLibrarySheetDir by remember { mutableStateOf<String?>(null) }

    val modPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val pickedName = onResolvePickedFileName(uri).orEmpty()
        val validated = A7cPluginProtocol.validateModFileName(pickedName)
        validated.onFailure { err ->
            onShowMessage(err.message ?: "请选择有效的 .mod 插件文件")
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

    var activeBinImportDir by remember { mutableStateOf(A7cPluginProtocol.ZVC_DIR) }
    val multiBinPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val targetDir = activeBinImportDir
        val validEntries = mutableListOf<Pair<Uri, String>>()
        val rejected = mutableListOf<String>()
        for (uri in uris) {
            val pickedName = onResolvePickedFileName(uri).orEmpty()
            val validated = A7cPluginProtocol.validateBinImportFileName(pickedName)
            validated.onSuccess { validName ->
                validEntries.add(uri to validName)
            }.onFailure {
                rejected.add(pickedName.ifBlank { "未知文件" })
            }
        }
        if (validEntries.isEmpty()) {
            onShowMessage("所选文件中没有有效的 .bin 文件")
            return@rememberLauncherForActivityResult
        }
        if (rejected.isNotEmpty()) {
            onShowMessage("已忽略 ${rejected.size} 个非 .bin 文件")
        }

        val existingLower = (if (targetDir == A7cPluginProtocol.ZVC_DIR) snapshot.zvcFiles else snapshot.soundFiles)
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(top = topPadding)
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
                        hasAllFilesAccess = hasAllFilesAccess,
                        isLoading = isLoading,
                        onRequestAllFilesAccess = onRequestAllFilesAccess,
                        onRefresh = onRefresh,
                        onPickDirectory = onPickDirectory
                    )
                }

                PluginCardConnectionStatus.SAF_SUBDIR_NEED_ROOT -> {
                    PluginStatusNoticeView(
                        icon = Icons.Rounded.FolderOpen,
                        title = "需授权 SD 卡根目录",
                        subtitle = "当前仅授权「${snapshot.safGrantedName ?: "子目录"}」，插件目录位于 SD 卡根目录。",
                        channelBadge = snapshot.channel.label,
                        primaryLabel = "授权根目录",
                        onPrimaryClick = onPickDirectory,
                        secondaryLabel = "刷新",
                        onSecondaryClick = onRefresh
                    )
                }

                PluginCardConnectionStatus.STANDARD_CARD -> {
                    PluginStatusNoticeView(
                        icon = Icons.Rounded.SdCard,
                        title = "未发现 mods/ 目录",
                        subtitle = "已连接「${snapshot.volumeLabel.ifBlank { "SD 卡" }}」，已保持只读以保护普通卡。",
                        channelBadge = snapshot.channel.label,
                        primaryLabel = "刷新",
                        onPrimaryClick = onRefresh,
                        secondaryLabel = "重选根目录",
                        onSecondaryClick = onPickDirectory
                    )
                }

                PluginCardConnectionStatus.PLUGIN_CARD -> {
                    PluginCardManagementContent(
                        snapshot = snapshot,
                        isBusy = isBusy,
                        busyLabel = busyLabel,
                        remoteRelease = remoteRelease,
                        isCheckingUpdate = isCheckingUpdate,
                        updateError = updateError,
                        localRecordedTag = localRecordedTag,
                        backupMeta = backupMeta,
                        isChecksumMirrorConfirmed = isChecksumMirrorConfirmed,
                        modComparison = modComparison,
                        selectedResourceTab = selectedResourceTab,
                        onSelectResourceTab = { selectedResourceTab = it },
                        onToggleSafeMode = onToggleSafeMode,
                        onCreateMissingDirs = onCreateMissingDirs,
                        onCheckUpdate = onCheckUpdate,
                        onConfirmMirrorChecksum = onConfirmMirrorChecksum,
                        onInstallRemoteUpdate = onInstallRemoteUpdate,
                        onRequestRollback = { showRollbackConfirm = true },
                        onLaunchModImport = { modPickerLauncher.launch(arrayOf("*/*")) },
                        onRequestDeleteMod = { name ->
                            if (A7cPluginProtocol.isProtectedCoreMod(name)) {
                                onShowMessage("「$name」为核心模块，受保护不可删除")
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
            title = { Text("确认更新至 ${plan.tagName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "本次将写入 ${plan.modulesToUpdate.size} 个模块，写卡前会自动备份当前 SD:/mods/（${plan.willBackupCurrentCount} 个文件）至手机以便随时回滚。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (plan.obsoleteExtraMods.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Text(
                            text = "检测到不在新版包中的多余旧 .mod（默认保留，可按需勾选一并清理）：",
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
                                    text = "检测到可选「柔肤菜单模块（实验）」(SoftSkinMenu.mod)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "默认保留不清理。若勾选一并移除，请务必先在相机原厂菜单将柔肤效果设回「关」，否则设置会残留在机身。",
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
                                        text = "一并移除 SoftSkinMenu.mod（已在相机关闭柔肤）",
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
                    Text("确认更新")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissPluginUpdatePlan) {
                    Text("取消")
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
            "未知时间"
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
            title = { Text("回滚至上一版备份？") },
            text = {
                Text(
                    text = "将从手机本地备份恢复 ${backupMeta.fileCount} 个 .mod（备份时间：$timeStr，共 ${formatPluginBytes(backupMeta.totalBytes)}），并清理备份中不存在的新增模块。\n\n回滚完成后请拔电池冷启动以生效。",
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
                    Text("确认回滚")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRollbackConfirm = false }) {
                    Text("取消")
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
            title = { Text(if (req.isMod) "覆盖升级插件？" else "覆盖同名文件？") },
            text = {
                Text(
                    text = "SD:/${req.targetDirName}/ 中已存在「${req.fileName}」，是否覆盖写入新版本？",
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
                    Text("覆盖写入")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOverwrite = null }) {
                    Text("取消")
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
            title = { Text("批量覆盖同名文件？") },
            text = {
                val preview = req.conflictNames.take(5).joinToString("、")
                val more = if (req.conflictNames.size > 5) " 等 ${req.conflictNames.size} 个文件" else ""
                Text(
                    text = "SD:/${req.targetDirName}/ 中已存在 $preview$more，是否覆盖写入全部所选文件？",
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
                    Text("全部覆盖写入")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBatchOverwrite = null }) {
                    Text("取消")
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
                    when {
                        isSoftSkin -> "删除柔肤菜单模块（实验）？"
                        req.isMod -> "删除插件文件？"
                        else -> "删除资源文件？"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "将从 SD:/${req.targetDirName}/ 永久删除「${req.fileName}」，此操作不可撤销。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (isSoftSkin) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "重要提示：移除 SoftSkinMenu.mod 前，请务必先在相机原厂菜单将「柔肤效果」设回「关」，否则柔肤设置会残留在机身。",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (req.isMod) {
                        Text(
                            text = "删除后需拔电池冷启动生效，且 mods/ 为空时本卡将不再被识别为插件卡。",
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
                    Text(if (isSoftSkin) "已关闭柔肤，确认删除" else "删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("取消")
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
            title = { Text("重命名 ${req.targetDirName}/ 文件") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        singleLine = true,
                        label = { Text("文件名") },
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
                                Text("将保存为 $previewName")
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
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRename = null }) {
                    Text("取消")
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
                        text = if (targetDirName == A7cPluginProtocol.ZVC_DIR) {
                            "手机滤镜素材库"
                        } else {
                            "手机快门音素材库"
                        },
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
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新素材库", modifier = Modifier.size(20.dp))
                    }
                    OutlinedButton(
                        onClick = onPickLibraryTree,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (scanResult?.isBound == true) "换目录" else "绑定目录",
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
                    Text("恢复默认 Documents/CardPick/ 目录", style = MaterialTheme.typography.labelSmall)
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(strokeCap = StrokeCap.Round, modifier = Modifier.size(30.dp))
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
                                "请绑定存放 .bin 的手机目录（推荐 Documents/CardPick/）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(onClick = onPickLibraryTree, shape = CircleShape) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("选择素材库目录")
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
                        text = scanResult.statusHint.ifBlank { "当前目录下暂无 .bin 文件" },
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
                        text = "共 ${items.size} 个 .bin（可用 ${validItems.size} 个）",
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
                            Text(if (allValidSelected) "取消全选" else "全选可用")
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
                            "请勾选要写入 SD 卡的文件"
                        } else {
                            "批量写入所选 ${selectedIds.size} 个文件到 SD:/$targetDirName/"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PluginNoCardEmptyView(
    hasAllFilesAccess: Boolean,
    isLoading: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onRefresh: () -> Unit,
    onPickDirectory: () -> Unit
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
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .size(width = 90.dp, height = 100.dp)
                    .graphicsLayer {
                        translationY = floatY
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.size(34.dp)
                        )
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
            text = "未检测到插件卡",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(10.dp))

        Text(
            text = "插入含 mods/ 的 SD 卡以管理插件、滤镜与快门音",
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
                Text("开启全部文件访问")
            }
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(
                onClick = onPickDirectory,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("手动授权 SD 卡根目录")
            }
        } else {
            Button(
                onClick = onRefresh,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("刷新检测")
            }
            Spacer(Modifier.height(12.dp))
            TextButton(
                onClick = onPickDirectory,
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("手动选择 SD 卡根目录")
            }
        }

        Spacer(Modifier.weight(1.25f))
    }
}

@Composable
private fun PluginStatusNoticeView(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    channelBadge: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String,
    onSecondaryClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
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
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginCardManagementContent(
    snapshot: A7cPluginCardSnapshot,
    isBusy: Boolean,
    busyLabel: String,
    remoteRelease: A7cRemoteRelease?,
    isCheckingUpdate: Boolean,
    updateError: String?,
    localRecordedTag: String?,
    backupMeta: A7cModsBackupMeta?,
    isChecksumMirrorConfirmed: Boolean,
    modComparison: A7cModVersionComparison?,
    selectedResourceTab: Int,
    onSelectResourceTab: (Int) -> Unit,
    onToggleSafeMode: (Boolean) -> Unit,
    onCreateMissingDirs: () -> Unit,
    onCheckUpdate: () -> Unit,
    onConfirmMirrorChecksum: () -> Unit,
    onInstallRemoteUpdate: (Boolean) -> Unit,
    onRequestRollback: () -> Unit,
    onLaunchModImport: () -> Unit,
    onRequestDeleteMod: (String) -> Unit,
    onOpenAssetLibrary: (String) -> Unit,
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
            top = 8.dp,
            bottom = 32.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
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
                            text = busyLabel.ifBlank { "正在写入 SD 卡…" },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        LinearProgressIndicator(
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Hero status card + A7C_OFF switch + directory integrity check
        item(key = "plugin_status_card") {
            val statusBg = if (snapshot.isSafeModeEnabled) {
                MaterialTheme.colorScheme.tertiaryContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer
            }
            val statusFg = if (snapshot.isSafeModeEnabled) {
                MaterialTheme.colorScheme.onTertiaryContainer
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            }

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = snapshot.volumeLabel.ifBlank { "SD 卡" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            val channelMeta = buildString {
                                append(snapshot.channel.label)
                                if (!localRecordedTag.isNullOrBlank()) {
                                    append(" · 本地记录 $localRecordedTag")
                                }
                            }
                            Text(
                                text = channelMeta,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Surface(
                            shape = CircleShape,
                            color = statusBg,
                            contentColor = statusFg
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = if (snapshot.isSafeModeEnabled) {
                                        Icons.Rounded.Shield
                                    } else {
                                        Icons.Rounded.CheckCircle
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (snapshot.isSafeModeEnabled) "原厂模式" else "插件已启用",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "原厂安全模式",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "写入 A7C_OFF，拔电池冷启动后跳过插件",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = snapshot.isSafeModeEnabled,
                            enabled = !isBusy,
                            onCheckedChange = onToggleSafeMode
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    if (snapshot.missingRequiredDirs.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "目录完整",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "已就绪：CROP/ · SOUNDS/ · ZVC/",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "缺少插件目录",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "缺失：${snapshot.missingRequiredDirs.joinToString("、") { "$it/" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            FilledTonalButton(
                                onClick = onCreateMissingDirs,
                                enabled = !isBusy,
                                shape = CircleShape,
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("一键创建缺失目录")
                            }
                        }
                    }
                }
            }
        }

        // mods/ .mod plugin list, online update, trust chain, backup & rollback
        item(key = "plugin_mods_card") {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "插件模块 · ${snapshot.modFiles.size}/${A7cPluginProtocol.MAX_MOD_COUNT}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "SD:/mods/ · ${formatPluginBytes(snapshot.totalModsBytes)} / 600 KB",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = onCheckUpdate,
                                enabled = !isBusy && !isCheckingUpdate,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                if (isCheckingUpdate) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        strokeCap = StrokeCap.Round,
                                        modifier = Modifier.size(15.dp)
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudDownload,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isCheckingUpdate) "检测中" else "检查更新",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }

                            OutlinedButton(
                                onClick = onLaunchModImport,
                                enabled = !isBusy,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("本地", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    // Rollback banner when phone-local backup exists for this SD card
                    if (backupMeta != null) {
                        val backupTimeStr = if (backupMeta.createdAtMillis > 0L) {
                            Instant.ofEpochMilli(backupMeta.createdAtMillis)
                                .atZone(ZoneId.systemDefault())
                                .format(PluginDateFormatter)
                        } else {
                            ""
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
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
                                            text = "已保留手机端备份（${backupMeta.fileCount} 个 .mod）",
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
                                    Text("回滚上一版")
                                }
                            }
                        }
                    }

                    // Error banner
                    AnimatedVisibility(
                        visible = updateError != null,
                        enter = expandVertically(tween(220, easing = PluginEmphasizedDecelerate)) + fadeIn(tween(180)),
                        exit = shrinkVertically(tween(160, easing = PluginEmphasizedAccelerate)) + fadeOut(tween(120))
                    ) {
                        val errText = updateError ?: return@AnimatedVisibility
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = errText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = onCheckUpdate,
                                    enabled = !isBusy && !isCheckingUpdate
                                ) {
                                    Text("重试")
                                }
                            }
                        }
                    }

                    // Online Update Panel with checksum trust chain & per-file SHA-256 diff status
                    AnimatedVisibility(
                        visible = remoteRelease != null,
                        enter = expandVertically(tween(240, easing = PluginEmphasizedDecelerate)) + fadeIn(tween(200)),
                        exit = shrinkVertically(tween(180, easing = PluginEmphasizedAccelerate)) + fadeOut(tween(140))
                    ) {
                        val release = remoteRelease ?: return@AnimatedVisibility
                        var includeSoftSkin by remember(release.tagName) { mutableStateOf(false) }
                        val mirrorNeedsConfirm = !release.isChecksumFromOfficialGitHub && !isChecksumMirrorConfirmed
                        val isAlreadyLatest = modComparison?.isUpToDate == true && !includeSoftSkin
                        val checksumShortSource = release.checksumSourceLabel
                            .removePrefix("国内加速 (").removeSuffix(")")

                        Surface(
                            shape = RoundedCornerShape(18.dp),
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
                                            text = release.tagName,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = if (release.isChecksumFromOfficialGitHub) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.tertiaryContainer
                                        },
                                        contentColor = if (release.isChecksumFromOfficialGitHub) {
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
                                                imageVector = if (release.isChecksumFromOfficialGitHub) {
                                                    Icons.Rounded.VerifiedUser
                                                } else {
                                                    Icons.Rounded.WarningAmber
                                                },
                                                contentDescription = null,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = if (release.isChecksumFromOfficialGitHub) {
                                                    "官方直连校验"
                                                } else {
                                                    "镜像校验 · $checksumShortSource"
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
                                    text = release.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                // Mirror trust warning gate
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
                                                text = "GitHub 官方校验清单连接超时，当前 SHA256SUMS.txt 来自第三方镜像（$checksumShortSource）。第三方镜像存在同时替换清单与压缩包的理论风险，请确认是否继续。",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onTertiaryContainer
                                            )
                                            Button(
                                                onClick = onConfirmMirrorChecksum,
                                                enabled = !isBusy && !isCheckingUpdate,
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                            ) {
                                                Text("信任该镜像并比对版本", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                } else {
                                    // SHA-256 comparison status summary
                                    modComparison?.let { comp ->
                                        val diffSummary = when {
                                            comp.isUpToDate -> "已通过 SHA-256 逐文件比对：SD 卡全部核心模块已是最新"
                                            else -> "SHA-256 比对：可更新 ${comp.modulesToUpdate.size} 个模块（${comp.modulesToUpdate.joinToString("、")}）"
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

                                    if (release.optionalSoftSkinAsset != null) {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable(enabled = !isBusy) {
                                                        includeSoftSkin = !includeSoftSkin
                                                    }
                                            ) {
                                                Checkbox(
                                                    checked = includeSoftSkin,
                                                    enabled = !isBusy,
                                                    onCheckedChange = { includeSoftSkin = it }
                                                )
                                                Text(
                                                    text = "含柔肤菜单模块（实验）(SoftSkinMenu.mod)",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            AnimatedVisibility(visible = includeSoftSkin) {
                                                Text(
                                                    text = "提示：首次开启需退回取景再重开菜单；移除前务必先在原厂菜单把柔肤设回关。",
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
                                        val dlNote = if (release.sdBootDownloadSourceLabel.isNotBlank()) {
                                            "包源：${release.sdBootDownloadSourceLabel.removePrefix("国内加速 (").removeSuffix(")")}"
                                        } else {
                                            "更新前自动备份"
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
                                            onClick = { onInstallRemoteUpdate(includeSoftSkin) },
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
                                                text = if (isAlreadyLatest) "已是最新" else "一键更新",
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (snapshot.modFiles.isEmpty()) {
                        Text(
                            text = "mods/ 目录下暂无 .mod 文件，点击右上角可从手机本地导入。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            snapshot.modFiles.forEach { file ->
                                PluginFileRow(
                                    entry = file,
                                    showDate = true,
                                    badgeText = when {
                                        file.isProtectedCore -> "核心"
                                        file.isSoftSkin -> "实验"
                                        !file.isFormatValid -> "异常"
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

        // ZVC/ Look packs & SOUNDS/ shutter sounds (with phone asset library + online ZVC packs)
        item(key = "plugin_resources_card") {
            val isZvc = selectedResourceTab == 0
            val activeDirName = if (isZvc) A7cPluginProtocol.ZVC_DIR else A7cPluginProtocol.SOUNDS_DIR
            val activeFiles = if (isZvc) snapshot.zvcFiles else snapshot.soundFiles
            val isDirMissing = snapshot.missingRequiredDirs.any { it.equals(activeDirName, ignoreCase = true) }

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "滤镜包与快门音",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SegmentedButton(
                            selected = isZvc,
                            onClick = { onSelectResourceTab(0) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        ) {
                            Text(
                                text = "滤镜包 (${snapshot.zvcFiles.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SegmentedButton(
                            selected = !isZvc,
                            onClick = { onSelectResourceTab(1) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        ) {
                            Text(
                                text = "快门音 (${snapshot.soundFiles.size})",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SD:/$activeDirName/",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isDirMissing) {
                                Text(
                                    text = "目录尚未创建，导入时将自动新建",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { onOpenAssetLibrary(activeDirName) },
                                enabled = !isBusy,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.LibraryBooks, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("素材库", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = { onLaunchMultiBinImport(activeDirName) },
                                enabled = !isBusy,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(2.dp))
                                Text("多选", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    if (activeFiles.isEmpty()) {
                        Text(
                            text = if (isZvc) {
                                "ZVC/ 目录下暂无扩展滤镜 .bin 文件，可从手机素材库或在线滤镜包导入。"
                            } else {
                                "SOUNDS/ 目录下暂无自定义快门音 .bin 文件，可从手机素材库批量导入。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    } else {
                        val existingNames = activeFiles.map { it.name }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeFiles.forEach { file ->
                                PluginFileRow(
                                    entry = file,
                                    showDate = false,
                                    badgeText = when {
                                        isZvc && file.hasZvLookHeader -> "ZVLOOK01"
                                        !file.isFormatValid -> "异常"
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

                    // Online ZVC look packs section (only on ZVC tab)
                    if (isZvc) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        OnlineZvcPacksSection(
                            remoteRelease = remoteRelease,
                            installedZvcFiles = snapshot.zvcFiles,
                            isChecksumMirrorConfirmed = isChecksumMirrorConfirmed,
                            isCheckingUpdate = isCheckingUpdate,
                            isBusy = isBusy,
                            onCheckUpdate = onCheckUpdate,
                            onInstallPack = onInstallOnlineZvcPack,
                            onUninstallPack = onUninstallOnlineZvcPack
                        )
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
    onInstallPack: (A7cOnlineZvcPack) -> Unit,
    onUninstallPack: (List<String>) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "在线滤镜包",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            TextButton(
                onClick = onCheckUpdate,
                enabled = !isBusy && !isCheckingUpdate,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (remoteRelease == null) "拉取在线列表" else "刷新列表",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        val release = remoteRelease
        if (release == null) {
            Text(
                text = "点击「拉取在线列表」自动获取官方随包扩展滤镜及后续发布的 a7c-zvc-pack-*.zip 在线滤镜包。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        if (!release.isChecksumFromOfficialGitHub && !isChecksumMirrorConfirmed) {
            Text(
                text = "校验清单来自第三方镜像，请先在上方「插件模块」区域确认信任该镜像后再加载在线滤镜包。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary
            )
            return
        }

        val packs = remember(release) { release.buildOnlineZvcPacks() }
        if (packs.isEmpty()) {
            Text(
                text = "当前版本 ${release.tagName} 暂无可用在线滤镜包，上游发布新包后将自动列出。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return
        }

        val installedLower = remember(installedZvcFiles) {
            installedZvcFiles.map { it.name.lowercase() }.toSet()
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            packs.forEach { pack ->
                val isInstalled = pack.knownFileNames.isNotEmpty() &&
                    pack.knownFileNames.all { it.lowercase() in installedLower }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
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
                                            text = "已安装",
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
                                maxLines = 1,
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
                                    text = "卸载",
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
                                text = if (isInstalled) "替换" else "安装",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PluginFileRow(
    entry: PluginFileEntry,
    showDate: Boolean,
    badgeText: String?,
    isBadgeError: Boolean,
    isBusy: Boolean,
    isDeleteProtected: Boolean,
    onRename: (() -> Unit)?,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = entry.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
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
                val sizeStr = formatPluginBytes(entry.sizeBytes)
                val meta = if (showDate && entry.lastModifiedMillis > 0L) {
                    val dateStr = Instant.ofEpochMilli(entry.lastModifiedMillis)
                        .atZone(ZoneId.systemDefault())
                        .format(PluginDateFormatter)
                    "$sizeStr · $dateStr"
                } else {
                    sizeStr
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (onRename != null) {
                IconButton(
                    onClick = onRename,
                    enabled = !isBusy
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "重命名 ${entry.name}",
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
                        contentDescription = "核心模块受保护",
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
                        contentDescription = "删除 ${entry.name}",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

private fun formatPluginBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
