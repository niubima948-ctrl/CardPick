package com.cardpick.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cardpick.app.R
import com.cardpick.app.data.A7cAudioDecodeMath
import com.cardpick.app.data.A7cAudioFileDecoder
import com.cardpick.app.data.A7cPluginCardSnapshot
import com.cardpick.app.data.A7cShutterSoundCodec
import com.cardpick.app.data.AssetLibraryWriteResult
import com.cardpick.app.data.AudioPreviewSource
import com.cardpick.app.data.DecodedAudioFile
import com.cardpick.app.data.PcmAudioInput
import com.cardpick.app.data.PcmAudioPreviewPlayer
import com.cardpick.app.data.PluginCardConnectionStatus
import com.cardpick.app.data.ShutterSoundEncodeConfig
import com.cardpick.app.data.ShutterSoundEncodeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin helper math for the Shutter Sound Studio waveform, trim range clamping,
 * default window selection, and slot-prefix filename updates.
 */
object ShutterSoundStudioMath {

    const val MAX_CAMERA_DURATION_MS = 1188
    const val MIN_SELECTION_DURATION_MS = 40
    const val DEFAULT_WAVEFORM_BUCKETS = 96
    val SLOT_PREFIX_SUGGESTIONS: List<String> = listOf("01_", "02_", "03_")

    private val EXISTING_SLOT_PREFIX_REGEX = Regex("^\\d{2}_+")

    /**
     * Extracts a lightweight symmetric peak envelope (`0f..1f`) across [bucketCount] buckets
     * from interleaved signed 16-bit PCM without allocating large intermediate buffers.
     */
    fun extractWaveformPeaks(
        pcm: PcmAudioInput,
        bucketCount: Int = DEFAULT_WAVEFORM_BUCKETS,
        normalize: Boolean = true
    ): FloatArray {
        val safeBuckets = bucketCount.coerceIn(8, 256)
        val totalFrames = pcm.frameCount
        val ch = pcm.channelCount.coerceAtLeast(1)
        if (totalFrames <= 0 || pcm.samples.isEmpty()) {
            return FloatArray(safeBuckets)
        }

        val peaks = FloatArray(safeBuckets)
        var maxPeak = 0f
        for (b in 0 until safeBuckets) {
            val startFrame = ((b.toLong() * totalFrames) / safeBuckets).toInt()
                .coerceIn(0, totalFrames - 1)
            val endFrame = max(
                startFrame + 1,
                (((b + 1).toLong() * totalFrames) / safeBuckets).toInt().coerceAtMost(totalFrames)
            )
            var bucketMax = 0
            for (f in startFrame until endFrame) {
                val base = f * ch
                for (c in 0 until ch) {
                    val v = abs(pcm.samples[base + c].toInt())
                    if (v > bucketMax) bucketMax = v
                }
            }
            val amp = (bucketMax / 32768f).coerceIn(0f, 1f)
            peaks[b] = amp
            if (amp > maxPeak) maxPeak = amp
        }

        if (normalize && maxPeak > 1e-4f) {
            val inv = 1f / maxPeak
            for (i in peaks.indices) {
                peaks[i] = (peaks[i] * inv).coerceIn(0f, 1f)
            }
        }
        return peaks
    }

    /**
     * Clamps `[startMs, endMs]` strictly within `[0, totalDurationMs]` while guaranteeing a
     * minimum span of [minSpanMs] (or `totalDurationMs` for very short clips).
     */
    fun clampTrimRangeMs(
        startMs: Int,
        endMs: Int,
        totalDurationMs: Int,
        minSpanMs: Int = MIN_SELECTION_DURATION_MS
    ): IntRange {
        val safeTotal = totalDurationMs.coerceAtLeast(1)
        val effectiveMin = min(safeTotal, minSpanMs.coerceAtLeast(1))
        var s = min(startMs, endMs).coerceIn(0, safeTotal)
        var e = max(startMs, endMs).coerceIn(0, safeTotal)
        if (e - s < effectiveMin) {
            if (s + effectiveMin <= safeTotal) {
                e = s + effectiveMin
            } else {
                e = safeTotal
                s = (e - effectiveMin).coerceAtLeast(0)
            }
        }
        return s..e
    }

    /**
     * Computes a sensible initial trim range after decoding:
     * starts at the leading-silence onset (when enabled) and defaults to at most [MAX_CAMERA_DURATION_MS].
     */
    fun computeDefaultTrimRangeMs(
        pcm: PcmAudioInput,
        trimLeadingSilence: Boolean = true
    ): IntRange {
        val totalMs = ceil(pcm.durationMs).toInt().coerceAtLeast(1)
        if (totalMs <= MAX_CAMERA_DURATION_MS) {
            return 0..totalMs
        }
        val onsetMs = if (trimLeadingSilence && pcm.sampleRate > 0 && pcm.frameCount > 0) {
            val mono = A7cShutterSoundCodec.mixToMono(pcm.samples, pcm.channelCount)
            val detected = A7cShutterSoundCodec.detectOnsetMs(mono, pcm.sampleRate)
            if (totalMs - detected >= MIN_SELECTION_DURATION_MS) detected else 0
        } else {
            0
        }
        val start = onsetMs.coerceIn(0, (totalMs - MIN_SELECTION_DURATION_MS).coerceAtLeast(0))
        val end = (start + MAX_CAMERA_DURATION_MS).coerceAtMost(totalMs)
        return clampTrimRangeMs(start, end, totalMs)
    }

    /**
     * Prepends or replaces a two-digit slot prefix (e.g. `"01_"`, `"02_"`, `"03_"`) while
     * keeping the `.bin` extension and respecting [A7cShutterSoundCodec.MAX_SOUND_FILENAME_LENGTH].
     */
    fun applySlotPrefixToFileName(currentInput: String, slotPrefix: String): String {
        val cleanPrefix = slotPrefix.trim()
        val trimmed = currentInput.trim()
        val rawStem = if (trimmed.lowercase(Locale.ROOT).endsWith(A7cShutterSoundCodec.SOUND_FILE_EXTENSION)) {
            trimmed.dropLast(A7cShutterSoundCodec.SOUND_FILE_EXTENSION.length)
        } else {
            trimmed
        }
        val withoutOldSlot = EXISTING_SLOT_PREFIX_REGEX.replace(rawStem, "")
            .trim('_')
            .ifBlank { A7cShutterSoundCodec.DEFAULT_FILENAME_STEM }
        val maxStemLen = (
            A7cShutterSoundCodec.MAX_SOUND_FILENAME_LENGTH -
                cleanPrefix.length -
                A7cShutterSoundCodec.SOUND_FILE_EXTENSION.length
            ).coerceAtLeast(1)
        return "$cleanPrefix${withoutOldSlot.take(maxStemLen)}${A7cShutterSoundCodec.SOUND_FILE_EXTENSION}"
    }
}

private data class SoundStudioInlineFeedback(
    val message: String,
    val isError: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShutterSoundStudioSheet(
    snapshot: A7cPluginCardSnapshot,
    isPluginBusy: Boolean,
    pluginBusyLabel: String,
    onResolvePickedFileName: (Uri) -> String?,
    onSaveToLibrary: suspend (String, ByteArray) -> Result<AssetLibraryWriteResult>,
    onWriteToSdCard: (String, ByteArray, Boolean) -> Unit,
    onShowMessage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()

    val previewPlayer = remember { PcmAudioPreviewPlayer() }
    var activePreviewSource by remember { mutableStateOf(AudioPreviewSource.NONE) }

    DisposableEffect(previewPlayer) {
        onDispose {
            previewPlayer.release()
        }
    }

    var selectedAudioUri by remember { mutableStateOf<Uri?>(null) }
    var pickNonce by remember { mutableIntStateOf(0) }
    var isDecoding by remember { mutableStateOf(false) }
    var decodeError by remember { mutableStateOf<String?>(null) }
    var decodedAudio by remember { mutableStateOf<DecodedAudioFile?>(null) }
    var waveformPeaks by remember { mutableStateOf(FloatArray(0)) }

    var trimStartMs by remember { mutableIntStateOf(0) }
    var trimEndMs by remember { mutableIntStateOf(ShutterSoundStudioMath.MAX_CAMERA_DURATION_MS) }
    var trimLeadingSilence by remember { mutableStateOf(true) }

    var isEncoding by remember { mutableStateOf(false) }
    var encodeResult by remember { mutableStateOf<ShutterSoundEncodeResult?>(null) }
    var encodeError by remember { mutableStateOf<String?>(null) }

    var outputFileNameInput by remember { mutableStateOf("") }
    var isSavingToLibrary by remember { mutableStateOf(false) }
    var inlineFeedback by remember { mutableStateOf<SoundStudioInlineFeedback?>(null) }
    var pendingOverwriteSdName by remember { mutableStateOf<String?>(null) }

    val stopPreview: () -> Unit = {
        previewPlayer.stop()
        activePreviewSource = AudioPreviewSource.NONE
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        stopPreview()
        inlineFeedback = null
        selectedAudioUri = uri
        pickNonce++
    }

    // Decode picked audio file off the main thread (strictly capped at 10 seconds)
    LaunchedEffect(selectedAudioUri, pickNonce) {
        val uri = selectedAudioUri ?: return@LaunchedEffect
        stopPreview()
        isDecoding = true
        decodeError = null
        encodeError = null
        encodeResult = null
        inlineFeedback = null
        try {
            val resolvedName = withContext(Dispatchers.IO) {
                onResolvePickedFileName(uri)?.takeIf { it.isNotBlank() }
            }
            val result = A7cAudioFileDecoder.decode(context, uri, resolvedName)
            result.onSuccess { decoded ->
                val peaks = withContext(Dispatchers.Default) {
                    ShutterSoundStudioMath.extractWaveformPeaks(decoded.pcm)
                }
                val defaultRange = withContext(Dispatchers.Default) {
                    ShutterSoundStudioMath.computeDefaultTrimRangeMs(
                        pcm = decoded.pcm,
                        trimLeadingSilence = trimLeadingSilence
                    )
                }
                decodedAudio = decoded
                waveformPeaks = peaks
                trimStartMs = defaultRange.first
                trimEndMs = defaultRange.last
                outputFileNameInput = A7cShutterSoundCodec.sanitizeSoundFileName(decoded.displayName)
                decodeError = null
            }.onFailure { err ->
                decodedAudio = null
                waveformPeaks = FloatArray(0)
                decodeError = err.message ?: context.getString(R.string.sound_studio_err_corrupt_or_empty)
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            isDecoding = false
        }
    }

    // Debounced ADPCM encoding whenever trim range or silence-trim switch changes
    LaunchedEffect(decodedAudio, trimStartMs, trimEndMs, trimLeadingSilence) {
        val audio = decodedAudio ?: run {
            encodeResult = null
            encodeError = null
            isEncoding = false
            return@LaunchedEffect
        }
        stopPreview()
        isEncoding = true
        encodeError = null
        try {
            delay(120L)
            val totalMs = ceil(audio.decodedDurationMs).toInt().coerceAtLeast(1)
            val clamped = ShutterSoundStudioMath.clampTrimRangeMs(trimStartMs, trimEndMs, totalMs)
            val result = withContext(Dispatchers.Default) {
                A7cShutterSoundCodec.encode(
                    input = audio.pcm,
                    config = ShutterSoundEncodeConfig(
                        startMs = clamped.first,
                        endMs = clamped.last,
                        trimLeadingSilence = trimLeadingSilence
                    )
                )
            }
            encodeResult = result
            encodeError = null
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            encodeResult = null
            encodeError = context.getString(
                R.string.sound_studio_err_encode_failed,
                t.message ?: t.javaClass.simpleName
            )
        } finally {
            isEncoding = false
        }
    }

    val fileNameValidation = remember(outputFileNameInput) {
        A7cShutterSoundCodec.validateAndNormalizeSoundFileName(outputFileNameInput)
    }
    val normalizedFileName = fileNameValidation.getOrNull()

    val isSdCardWritable = snapshot.connectionStatus == PluginCardConnectionStatus.PLUGIN_CARD && !isPluginBusy
    val sdUnavailableReason = when {
        isPluginBusy -> pluginBusyLabel.ifBlank { stringResource(R.string.sound_studio_sd_busy) }
        snapshot.connectionStatus == PluginCardConnectionStatus.NO_CARD ->
            stringResource(R.string.sound_studio_sd_unavailable_no_card)
        snapshot.connectionStatus == PluginCardConnectionStatus.SAF_SUBDIR_NEED_ROOT ->
            stringResource(R.string.sound_studio_sd_unavailable_need_root)
        snapshot.connectionStatus == PluginCardConnectionStatus.STANDARD_CARD ->
            stringResource(R.string.sound_studio_sd_unavailable_not_plugin)
        else -> null
    }

    val canOutput = encodeResult != null && normalizedFileName != null && !isDecoding && !isEncoding

    ModalBottomSheet(
        onDismissRequest = {
            stopPreview()
            onDismiss()
        },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.sound_studio_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.sound_studio_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = {
                        stopPreview()
                        onDismiss()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.sound_studio_close_cd)
                    )
                }
            }

            // (a) Audio picker card
            val currentAudio = decodedAudio
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isDecoding) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            ExpressiveWavyLoadingIndicator(size = 32.dp)
                            Text(
                                text = stringResource(R.string.sound_studio_decoding),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (currentAudio == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AudioFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = stringResource(R.string.sound_studio_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.sound_studio_empty_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                                shape = CircleShape
                            ) {
                                Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.sound_studio_pick_btn))
                            }
                        }
                    } else {
                        val formatBadge = A7cAudioDecodeMath.formatMimeBadge(
                            mimeType = currentAudio.mimeType,
                            fileName = currentAudio.displayName
                        )
                        val loadedDurationStr = formatDurationSeconds(currentAudio.decodedDurationMs)
                        val metaLine = when (currentAudio.pcm.channelCount) {
                            1 -> stringResource(
                                R.string.sound_studio_meta_mono,
                                formatBadge,
                                currentAudio.pcm.sampleRate,
                                loadedDurationStr
                            )
                            2 -> stringResource(
                                R.string.sound_studio_meta_stereo,
                                formatBadge,
                                currentAudio.pcm.sampleRate,
                                loadedDurationStr
                            )
                            else -> stringResource(
                                R.string.sound_studio_meta_multi,
                                formatBadge,
                                currentAudio.pcm.sampleRate,
                                currentAudio.pcm.channelCount,
                                loadedDurationStr
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AudioFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentAudio.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.sound_studio_change_btn),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }

                        if (currentAudio.wasSourceTruncatedForDecode) {
                            val cardPickColors = LocalCardPickColors.current
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cardPickColors.amber.container,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = cardPickColors.amber.onContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.sound_studio_truncated_10s_banner),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cardPickColors.amber.onContainer
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = decodeError != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = decodeError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Editing workbench (shown once audio is decoded)
            if (currentAudio != null) {
                val cardPickColors = LocalCardPickColors.current
                val totalMs = ceil(currentAudio.decodedDurationMs).toInt().coerceAtLeast(1)
                val clampedRange = ShutterSoundStudioMath.clampTrimRangeMs(trimStartMs, trimEndMs, totalMs)
                val spanMs = clampedRange.last - clampedRange.first
                val effectiveSpanMs = encodeResult?.let {
                    (it.effectiveEndMs - it.effectiveStartMs).coerceAtLeast(0)
                } ?: spanMs
                val exceedsCameraLimit = encodeResult?.wasTruncated == true ||
                    spanMs > ShutterSoundStudioMath.MAX_CAMERA_DURATION_MS

                // (b) Waveform & trim section
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.sound_studio_trim_section),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.sound_studio_limit_ref),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (exceedsCameraLimit) {
                                    cardPickColors.amber.accent
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        SoundWaveformCanvas(
                            peaks = waveformPeaks,
                            totalDurationMs = totalMs,
                            startMs = clampedRange.first,
                            endMs = clampedRange.last,
                            effectiveStartMs = encodeResult?.effectiveStartMs ?: clampedRange.first,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(84.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        )

                        RangeSlider(
                            value = clampedRange.first.toFloat()..clampedRange.last.toFloat(),
                            onValueChange = { range ->
                                stopPreview()
                                val next = ShutterSoundStudioMath.clampTrimRangeMs(
                                    startMs = range.start.roundToInt(),
                                    endMs = range.endInclusive.roundToInt(),
                                    totalDurationMs = totalMs
                                )
                                trimStartMs = next.first
                                trimEndMs = next.last
                            },
                            valueRange = 0f..totalMs.toFloat(),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${clampedRange.first} ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(R.string.sound_studio_selected_span, spanMs),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (exceedsCameraLimit) {
                                    cardPickColors.amber.accent
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            Text(
                                text = "${clampedRange.last} ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(
                            visible = exceedsCameraLimit,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cardPickColors.amber.container,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = cardPickColors.amber.onContainer,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.sound_studio_over_limit_warn),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cardPickColors.amber.onContainer
                                    )
                                }
                            }
                        }
                    }
                }

                // (c) Processing options & live encoding status capsule
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.sound_studio_trim_silence_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val trimmedMs = encodeResult?.leadingSilenceTrimmedMs ?: 0
                                if (trimLeadingSilence && encodeResult != null) {
                                    Text(
                                        text = if (trimmedMs > 0) {
                                            stringResource(R.string.sound_studio_trim_silence_trimmed, trimmedMs)
                                        } else {
                                            stringResource(R.string.sound_studio_trim_silence_none)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = trimLeadingSilence,
                                onCheckedChange = { checked ->
                                    stopPreview()
                                    trimLeadingSilence = checked
                                }
                            )
                        }

                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                        )

                        // Real-time encoding status capsule
                        val encoded = encodeResult
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                encodeError != null -> MaterialTheme.colorScheme.errorContainer
                                !isEncoding && encoded != null -> cardPickColors.emerald.container
                                else -> MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isEncoding) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        strokeCap = StrokeCap.Round,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.sound_studio_encoding),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else if (encodeError != null) {
                                Text(
                                    text = encodeError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            } else if (encoded != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.sound_studio_status_size,
                                            formatBytesKb(encoded.byteCount),
                                            formatBytesKb(A7cShutterSoundCodec.MAX_BYTES),
                                            encoded.durationMs.roundToInt()
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = cardPickColors.emerald.onContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (encoded.paddedFor512Alignment) {
                                            StatusMiniBadge(
                                                text = stringResource(R.string.sound_studio_badge_512_pad),
                                                containerColor = cardPickColors.slate.container,
                                                contentColor = cardPickColors.slate.onContainer
                                            )
                                        }
                                        if (encoded.wasTruncated || effectiveSpanMs > ShutterSoundStudioMath.MAX_CAMERA_DURATION_MS) {
                                            StatusMiniBadge(
                                                text = stringResource(R.string.sound_studio_badge_truncated),
                                                containerColor = cardPickColors.amber.container,
                                                contentColor = cardPickColors.amber.onContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // (d) Dual preview buttons (Original Slice vs Sony SDS ADPCM .bin)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val isPlayingOrig = activePreviewSource == AudioPreviewSource.ORIGINAL_SLICE
                    val isPlayingBin = activePreviewSource == AudioPreviewSource.ENCODED_BIN

                    OutlinedButton(
                        onClick = {
                            if (isPlayingOrig) {
                                stopPreview()
                            } else {
                                activePreviewSource = AudioPreviewSource.ORIGINAL_SLICE
                                previewPlayer.playOriginalSlice(
                                    input = currentAudio.pcm,
                                    startMs = clampedRange.first,
                                    endMs = clampedRange.last,
                                    onCompleted = { activePreviewSource = AudioPreviewSource.NONE },
                                    onError = { err ->
                                        activePreviewSource = AudioPreviewSource.NONE
                                        inlineFeedback = SoundStudioInlineFeedback(err, isError = true)
                                    }
                                )
                            }
                        },
                        enabled = !isDecoding,
                        shape = CircleShape,
                        colors = if (isPlayingOrig) {
                            ButtonDefaults.outlinedButtonColors(
                                containerColor = cardPickColors.emerald.container,
                                contentColor = cardPickColors.emerald.onContainer
                            )
                        } else {
                            ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isPlayingOrig) cardPickColors.emerald.accent else MaterialTheme.colorScheme.outlineVariant
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isPlayingOrig) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                if (isPlayingOrig) R.string.sound_studio_preview_stop else R.string.sound_studio_preview_orig
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    FilledTonalButton(
                        onClick = {
                            val binBytes = encodeResult?.bytes ?: return@FilledTonalButton
                            if (isPlayingBin) {
                                stopPreview()
                            } else {
                                activePreviewSource = AudioPreviewSource.ENCODED_BIN
                                previewPlayer.playEncodedBin(
                                    binBytes = binBytes,
                                    sampleRate = encodeResult?.sampleRate ?: A7cShutterSoundCodec.DEFAULT_SAMPLE_RATE,
                                    onCompleted = { activePreviewSource = AudioPreviewSource.NONE },
                                    onError = { err ->
                                        activePreviewSource = AudioPreviewSource.NONE
                                        inlineFeedback = SoundStudioInlineFeedback(err, isError = true)
                                    }
                                )
                            }
                        },
                        enabled = encodeResult != null && !isEncoding,
                        shape = CircleShape,
                        colors = if (isPlayingBin) {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = cardPickColors.emerald.container,
                                contentColor = cardPickColors.emerald.onContainer
                            )
                        } else {
                            ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (isPlayingBin) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                if (isPlayingBin) R.string.sound_studio_preview_stop else R.string.sound_studio_preview_bin
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // (e) Output filename & quick slot prefix chips
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = outputFileNameInput,
                        onValueChange = {
                            outputFileNameInput = it
                            inlineFeedback = null
                        },
                        singleLine = true,
                        label = { Text(stringResource(R.string.sound_studio_filename_label)) },
                        isError = outputFileNameInput.isNotBlank() && fileNameValidation.isFailure,
                        supportingText = {
                            if (fileNameValidation.isFailure) {
                                Text(stringResource(R.string.sound_studio_filename_rule_err))
                            } else if (normalizedFileName != null) {
                                Text(stringResource(R.string.sound_studio_filename_preview, normalizedFileName))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.sound_studio_slot_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        ShutterSoundStudioMath.SLOT_PREFIX_SUGGESTIONS.forEach { prefix ->
                            val isSelected = outputFileNameInput.trim().startsWith(prefix)
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    outputFileNameInput = ShutterSoundStudioMath.applySlotPrefixToFileName(
                                        currentInput = outputFileNameInput,
                                        slotPrefix = prefix
                                    )
                                    inlineFeedback = null
                                },
                                label = {
                                    Text(
                                        text = prefix,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            )
                        }
                    }
                }

                // Inline save / error feedback inside the sheet
                AnimatedVisibility(visible = inlineFeedback != null) {
                    val fb = inlineFeedback
                    if (fb != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (fb.isError) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                cardPickColors.emerald.container
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (fb.isError) {
                                        Icons.Rounded.WarningAmber
                                    } else {
                                        Icons.Rounded.CheckCircle
                                    },
                                    contentDescription = null,
                                    tint = if (fb.isError) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        cardPickColors.emerald.onContainer
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = fb.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (fb.isError) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        cardPickColors.emerald.onContainer
                                    }
                                )
                            }
                        }
                    }
                }

                // (f) Dual persistence buttons: Local Library & SD Card SOUNDS/
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val bytes = encodeResult?.bytes ?: return@OutlinedButton
                                val fileName = normalizedFileName ?: return@OutlinedButton
                                if (isSavingToLibrary) return@OutlinedButton
                                stopPreview()
                                scope.launch {
                                    isSavingToLibrary = true
                                    inlineFeedback = null
                                    val res = onSaveToLibrary(fileName, bytes)
                                    isSavingToLibrary = false
                                    res.onSuccess { saved ->
                                        val msg = context.getString(
                                            if (saved.overwritten) {
                                                R.string.sound_studio_lib_overwrote
                                            } else {
                                                R.string.sound_studio_lib_saved
                                            },
                                            saved.displayPath,
                                            saved.fileName
                                        )
                                        inlineFeedback = SoundStudioInlineFeedback(msg, isError = false)
                                        onShowMessage(msg)
                                    }.onFailure { err ->
                                        val msg = err.message ?: context.getString(
                                            R.string.sound_studio_lib_err_io,
                                            err.javaClass.simpleName
                                        )
                                        inlineFeedback = SoundStudioInlineFeedback(msg, isError = true)
                                    }
                                }
                            },
                            enabled = canOutput && !isSavingToLibrary,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isSavingToLibrary) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(
                                    if (isSavingToLibrary) {
                                        R.string.sound_studio_saving_lib
                                    } else {
                                        R.string.sound_studio_save_lib_btn
                                    }
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = {
                                val bytes = encodeResult?.bytes ?: return@Button
                                val fileName = normalizedFileName ?: return@Button
                                stopPreview()
                                val existsOnCard = snapshot.soundFiles.any {
                                    it.name.equals(fileName, ignoreCase = true)
                                }
                                if (existsOnCard) {
                                    pendingOverwriteSdName = fileName
                                } else {
                                    onWriteToSdCard(fileName, bytes, false)
                                    onDismiss()
                                }
                            },
                            enabled = canOutput && isSdCardWritable && !isSavingToLibrary,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.SdCard, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.sound_studio_write_sd_btn),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (!sdUnavailableReason.isNullOrBlank()) {
                        Text(
                            text = sdUnavailableReason,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    pendingOverwriteSdName?.let { existingName ->
        AlertDialog(
            onDismissRequest = { pendingOverwriteSdName = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.SdCard,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.sound_studio_overwrite_sd_title)) },
            text = {
                Text(
                    text = stringResource(R.string.sound_studio_overwrite_sd_body, existingName),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingOverwriteSdName = null
                        val bytes = encodeResult?.bytes ?: return@Button
                        onWriteToSdCard(existingName, bytes, true)
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.plugin_overwrite_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingOverwriteSdName = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@Composable
private fun SoundWaveformCanvas(
    peaks: FloatArray,
    totalDurationMs: Int,
    startMs: Int,
    endMs: Int,
    effectiveStartMs: Int,
    modifier: Modifier = Modifier
) {
    val cardPickColors = LocalCardPickColors.current
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val selectionBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.36f)
    val trimmedBg = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.14f)
    val truncatedColor = cardPickColors.amber.accent.copy(alpha = 0.70f)
    val limitLineColor = cardPickColors.amber.accent

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || totalDurationMs <= 0) return@Canvas

        val safeTotal = totalDurationMs.toFloat()
        val selStartX = (startMs / safeTotal).coerceIn(0f, 1f) * w
        val selEndX = (endMs / safeTotal).coerceIn(0f, 1f) * w
        val effStartX = (effectiveStartMs / safeTotal).coerceIn(0f, 1f) * w
        val limitX = ((effectiveStartMs + ShutterSoundStudioMath.MAX_CAMERA_DURATION_MS) / safeTotal)
            .coerceIn(0f, 1f) * w
        val showLimitLine = (endMs - effectiveStartMs) > ShutterSoundStudioMath.MAX_CAMERA_DURATION_MS

        // Highlight active trim window
        if (selEndX > selStartX) {
            drawRect(
                color = selectionBg,
                topLeft = Offset(selStartX, 0f),
                size = Size(selEndX - selStartX, h)
            )
        }

        // Shade leading silence trimmed region inside selection
        if (effStartX > selStartX + 1f && effStartX <= selEndX) {
            drawRect(
                color = trimmedBg,
                topLeft = Offset(selStartX, 0f),
                size = Size(effStartX - selStartX, h)
            )
        }

        // Draw symmetric peak bars
        val n = peaks.size
        if (n > 0) {
            val step = w / n.toFloat()
            val barW = (step * 0.62f).coerceAtLeast(1.5f)
            val centerY = h / 2f
            val maxHalfH = h * 0.42f
            val minHalfH = 1.5f
            for (i in 0 until n) {
                val barCenterX = (i + 0.5f) * step
                val halfH = max(minHalfH, peaks[i].coerceIn(0f, 1f) * maxHalfH)
                val barColor = when {
                    barCenterX < effStartX || barCenterX > selEndX -> inactiveColor
                    showLimitLine && barCenterX > limitX -> truncatedColor
                    else -> activeColor
                }
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(barCenterX - barW / 2f, centerY - halfH),
                    size = Size(barW, halfH * 2f),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
        }

        // Draw dashed 1188 ms camera ceiling reference line when selection exceeds it
        if (showLimitLine && limitX in 2f..(w - 2f)) {
            drawLine(
                color = limitLineColor,
                start = Offset(limitX, 0f),
                end = Offset(limitX, h),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            )
        }
    }
}

@Composable
private fun StatusMiniBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun formatDurationSeconds(durationMs: Double): String {
    return if (durationMs < 1000.0) {
        "${durationMs.roundToInt()} ms"
    } else {
        String.format(Locale.US, "%.2f s", durationMs / 1000.0)
    }
}

private fun formatBytesKb(bytes: Int): String {
    return String.format(Locale.US, "%.1f KB", bytes / 1024.0)
}
