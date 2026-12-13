package com.cardpick.app.ui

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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.UploadFile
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cardpick.app.data.A7cPluginCardSnapshot
import com.cardpick.app.data.A7cPluginProtocol
import com.cardpick.app.data.A7cRemoteRelease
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
    topPadding: Dp,
    onRequestAllFilesAccess: () -> Unit,
    onPickDirectory: () -> Unit,
    onRefresh: () -> Unit,
    onToggleSafeMode: (Boolean) -> Unit,
    onCreateMissingDirs: () -> Unit,
    onResolvePickedFileName: (Uri) -> String?,
    onCheckUpdate: () -> Unit,
    onInstallRemoteUpdate: (Boolean) -> Unit,
    onImportMod: (Uri, String, Boolean) -> Unit,
    onDeleteMod: (String) -> Unit,
    onImportBin: (String, Uri, String, Boolean) -> Unit,
    onRenameBin: (String, String, String) -> Unit,
    onDeleteBin: (String, String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedResourceTab by remember { mutableIntStateOf(0) } // 0 = ZVC, 1 = SOUNDS
    var pendingOverwrite by remember { mutableStateOf<PendingOverwriteImport?>(null) }
    var pendingDelete by remember { mutableStateOf<PendingDeletePluginFile?>(null) }
    var pendingRename by remember { mutableStateOf<PendingRenameBinFile?>(null) }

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
    val binPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val targetDir = activeBinImportDir
        val pickedName = onResolvePickedFileName(uri).orEmpty()
        val validated = A7cPluginProtocol.validateBinImportFileName(pickedName)
        validated.onFailure { err ->
            onShowMessage(err.message ?: "请选择有效的 .bin 文件")
        }.onSuccess { validName ->
            val existingList = if (targetDir == A7cPluginProtocol.ZVC_DIR) {
                snapshot.zvcFiles
            } else {
                snapshot.soundFiles
            }
            val exists = existingList.any { it.name.equals(validName, ignoreCase = true) }
            if (exists) {
                pendingOverwrite = PendingOverwriteImport(
                    sourceUri = uri,
                    fileName = validName,
                    targetDirName = targetDir,
                    isMod = false
                )
            } else {
                onImportBin(targetDir, uri, validName, false)
            }
        }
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
                        title = "请授权 SD 卡根目录",
                        subtitle = "当前仅授权了「${snapshot.safGrantedName ?: "子目录"}」，而 A7C 插件目录（mods/、ZVC/、SOUNDS/、A7C_OFF）位于 SD 卡根目录。",
                        channelBadge = snapshot.channel.label,
                        primaryLabel = "授权 SD 卡根目录",
                        onPrimaryClick = onPickDirectory,
                        secondaryLabel = "刷新检测",
                        onSecondaryClick = onRefresh
                    )
                }

                PluginCardConnectionStatus.STANDARD_CARD -> {
                    PluginStatusNoticeView(
                        icon = Icons.Rounded.SdCard,
                        title = "未检测到 mods/ 插件目录",
                        subtitle = "已连接「${snapshot.volumeLabel.ifBlank { "SD 卡" }}」，但根目录未发现 mods/，已保持只读保护以避免误操作普通摄影卡。",
                        channelBadge = snapshot.channel.label,
                        primaryLabel = "刷新检测",
                        onPrimaryClick = onRefresh,
                        secondaryLabel = "重新授权根目录",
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
                        selectedResourceTab = selectedResourceTab,
                        onSelectResourceTab = { selectedResourceTab = it },
                        onToggleSafeMode = onToggleSafeMode,
                        onCreateMissingDirs = onCreateMissingDirs,
                        onCheckUpdate = onCheckUpdate,
                        onInstallRemoteUpdate = onInstallRemoteUpdate,
                        onLaunchModImport = { modPickerLauncher.launch(arrayOf("*/*")) },
                        onRequestDeleteMod = { name ->
                            pendingDelete = PendingDeletePluginFile(
                                fileName = name,
                                targetDirName = A7cPluginProtocol.MODS_DIR,
                                isMod = true
                            )
                        },
                        onLaunchBinImport = { targetDir ->
                            activeBinImportDir = targetDir
                            binPickerLauncher.launch(arrayOf("*/*"))
                        },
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

    // Overwrite confirmation dialog (.mod or .bin)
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

    // Delete confirmation dialog (.mod or .bin)
    pendingDelete?.let { req ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text(if (req.isMod) "删除插件文件？" else "删除资源文件？") },
            text = {
                Text(
                    text = "将从 SD:/${req.targetDirName}/ 永久删除「${req.fileName}」，此操作不可撤销。",
                    style = MaterialTheme.typography.bodyMedium
                )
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
                    Text("删除")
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
            text = "请插入 A7C 插件卡",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(10.dp))

        Text(
            text = "插入装有 mods/ 插件目录的 SD 卡，即可切换原厂安全模式并管理 .mod、ZVC 滤镜包与快门音。",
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
    selectedResourceTab: Int,
    onSelectResourceTab: (Int) -> Unit,
    onToggleSafeMode: (Boolean) -> Unit,
    onCreateMissingDirs: () -> Unit,
    onCheckUpdate: () -> Unit,
    onInstallRemoteUpdate: (Boolean) -> Unit,
    onLaunchModImport: () -> Unit,
    onRequestDeleteMod: (String) -> Unit,
    onLaunchBinImport: (String) -> Unit,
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
        // Busy status bar during Safe Write Handoff / I/O
        item(key = "plugin_busy_banner") {
            AnimatedVisibility(visible = isBusy) {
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
                            text = busyLabel.ifBlank { "正在安全写入 SD 卡…" },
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

        // Module B: Hero status card + A7C_OFF switch + directory integrity check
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
                    // Header: Volume & channel badge + live plugin status pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = snapshot.volumeLabel.ifBlank { "A7C 插件卡" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "通道：${snapshot.channel.label}",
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
                                    text = if (snapshot.isSafeModeEnabled) {
                                        "原厂安全模式 · A7C_OFF"
                                    } else {
                                        "插件已启用"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    // A7C_OFF Safe Mode Switch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "原厂安全模式 (A7C_OFF)",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "开启后在根目录写入空文件 A7C_OFF，相机将按原厂固件启动",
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

                    // Directory initialization row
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

        // Module B.3: mods/ .mod plugin list & hot-update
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "插件模块 · ${snapshot.modFiles.size}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "SD:/mods/",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("本地", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    // GitHub Online Update Panel (domestic mirror + SHA-256 verified)
                    if (updateError != null) {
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
                                    text = updateError,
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

                    if (remoteRelease != null) {
                        var includeSoftSkin by remember(remoteRelease.tagName) { mutableStateOf(false) }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                    Text(
                                        text = "GitHub 最新版 · SHA-256 校验",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Text(
                                    text = remoteRelease.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )

                                if (remoteRelease.optionalSoftSkinAsset != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Checkbox(
                                            checked = includeSoftSkin,
                                            enabled = !isBusy,
                                            onCheckedChange = { includeSoftSkin = it }
                                        )
                                        Text(
                                            text = "同时更新可选美肤模块 (SoftSkinMenu.mod)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = remoteRelease.sourceLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { onInstallRemoteUpdate(includeSoftSkin) },
                                        enabled = !isBusy,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CloudDownload,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("一键更新到 SD 卡")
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
                                    showZvLookBadge = false,
                                    isBusy = isBusy,
                                    onRename = null,
                                    onDelete = { onRequestDeleteMod(file.name) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Module C: ZVC/ Look packs & SOUNDS/ shutter sounds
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

                    // Tap-only Material 3 SegmentedButtonRow (zero horizontal swipe conflict with outer HorizontalPager)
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

                        FilledTonalButton(
                            onClick = { onLaunchBinImport(activeDirName) },
                            enabled = !isBusy,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("导入 .bin", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    if (activeFiles.isEmpty()) {
                        Text(
                            text = if (isZvc) {
                                "ZVC/ 目录下暂无扩展滤镜 .bin 文件。"
                            } else {
                                "SOUNDS/ 目录下暂无自定义快门音 .bin 文件。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    } else {
                        val existingNames = activeFiles.map { it.name }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            activeFiles.forEach { file ->
                                PluginFileRow(
                                    entry = file,
                                    showDate = false,
                                    showZvLookBadge = isZvc && file.hasZvLookHeader,
                                    isBusy = isBusy,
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
        }
    }
}

@Composable
private fun PluginFileRow(
    entry: PluginFileEntry,
    showDate: Boolean,
    showZvLookBadge: Boolean,
    isBusy: Boolean,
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
                    if (showZvLookBadge) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Text(
                                text = "ZVLOOK01",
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

private fun formatPluginBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
