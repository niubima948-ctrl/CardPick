package com.cardpick.app.data

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.cardpick.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.min
import kotlin.math.roundToInt

enum class AudioDecodeFailureReason {
    CANNOT_OPEN_URI,
    NO_AUDIO_TRACK,
    DRM_OR_UNSUPPORTED,
    CORRUPT_OR_EMPTY
}

class AudioDecodeException(
    val reason: AudioDecodeFailureReason,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

data class DecodedAudioFile(
    val pcm: PcmAudioInput,
    val displayName: String,
    val mimeType: String,
    val sourceDurationMs: Long?,
    val decodedDurationMs: Double,
    val wasSourceTruncatedForDecode: Boolean,
    val detectedPcmEncoding: Int
)

/**
 * Pure-Kotlin helper math for [A7cAudioFileDecoder] so core truncation, PCM conversion,
 * and formatting logic can be covered directly by JVM unit tests without Android stubs.
 */
object A7cAudioDecodeMath {

    const val MAX_DECODE_DURATION_MS = 10_000L
    const val MAX_TOTAL_PCM_SAMPLES = 24_000_000

    // Mirror android.media.AudioFormat constants for pure JVM testability
    const val PCM_ENCODING_16BIT = 2
    const val PCM_ENCODING_8BIT = 3
    const val PCM_ENCODING_FLOAT = 4
    const val PCM_ENCODING_24BIT_PACKED = 21
    const val PCM_ENCODING_32BIT = 22

    /**
     * Computes the strict maximum number of interleaved PCM samples allowed for decoding
     * within [maxDurationMs], aligned to [channelCount] frame boundaries and capped at
     * [MAX_TOTAL_PCM_SAMPLES].
     */
    fun computeMaxDecodedSamples(
        sampleRate: Int,
        channelCount: Int,
        maxDurationMs: Long = MAX_DECODE_DURATION_MS
    ): Int {
        if (sampleRate <= 0 || channelCount <= 0 || maxDurationMs <= 0L) return 0
        val framesForDuration = (sampleRate.toLong() * maxDurationMs) / 1000L
        val safeChannels = channelCount.toLong()
        val maxFramesByHardCap = MAX_TOTAL_PCM_SAMPLES.toLong() / safeChannels
        val effectiveFrames = min(framesForDuration, maxFramesByHardCap).coerceAtLeast(0L)
        return (effectiveFrames * safeChannels).toInt()
    }

    /**
     * Quantizes a single IEEE-754 float PCM sample (expected in `[-1f, 1f]`) into
     * signed 16-bit PCM with proper NaN/Infinity/out-of-range clamping.
     */
    fun floatSampleToPcm16(sample: Float): Short {
        if (sample.isNaN()) return 0
        if (sample <= -1.0f) return Short.MIN_VALUE
        if (sample >= 1.0f) return Short.MAX_VALUE
        return if (sample < 0f) {
            (sample.toDouble() * 32768.0).roundToInt().coerceIn(-32768, 32767).toShort()
        } else {
            (sample.toDouble() * 32767.0).roundToInt().coerceIn(-32768, 32767).toShort()
        }
    }

    /**
     * Converts raw little-endian PCM bytes in [bytes] (`offset until offset + length`)
     * into signed 16-bit PCM shorts, stopping at [maxOutputShorts].
     */
    fun convertPcmBytesToShorts(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        pcmEncoding: Int,
        maxOutputShorts: Int
    ): ShortArray {
        if (length <= 0 || maxOutputShorts <= 0) return ShortArray(0)
        val safeOffset = offset.coerceIn(0, bytes.size)
        val safeLength = length.coerceIn(0, bytes.size - safeOffset)
        if (safeLength <= 0) return ShortArray(0)

        return when (pcmEncoding) {
            PCM_ENCODING_FLOAT -> {
                val count = min(safeLength / 4, maxOutputShorts)
                val out = ShortArray(count)
                for (i in 0 until count) {
                    val p = safeOffset + i * 4
                    val bits = (bytes[p].toInt() and 0xFF) or
                        ((bytes[p + 1].toInt() and 0xFF) shl 8) or
                        ((bytes[p + 2].toInt() and 0xFF) shl 16) or
                        ((bytes[p + 3].toInt() and 0xFF) shl 24)
                    out[i] = floatSampleToPcm16(Float.fromBits(bits))
                }
                out
            }

            PCM_ENCODING_8BIT -> {
                val count = min(safeLength, maxOutputShorts)
                val out = ShortArray(count)
                for (i in 0 until count) {
                    val unsigned = bytes[safeOffset + i].toInt() and 0xFF
                    out[i] = ((unsigned - 128) shl 8).coerceIn(-32768, 32767).toShort()
                }
                out
            }

            PCM_ENCODING_24BIT_PACKED -> {
                val count = min(safeLength / 3, maxOutputShorts)
                val out = ShortArray(count)
                for (i in 0 until count) {
                    val p = safeOffset + i * 3
                    var s24 = (bytes[p].toInt() and 0xFF) or
                        ((bytes[p + 1].toInt() and 0xFF) shl 8) or
                        ((bytes[p + 2].toInt() and 0xFF) shl 16)
                    if ((s24 and 0x800000) != 0) s24 = s24 or -0x1000000
                    out[i] = (s24 shr 8).coerceIn(-32768, 32767).toShort()
                }
                out
            }

            PCM_ENCODING_32BIT -> {
                val count = min(safeLength / 4, maxOutputShorts)
                val out = ShortArray(count)
                for (i in 0 until count) {
                    val p = safeOffset + i * 4
                    val s32 = (bytes[p].toInt() and 0xFF) or
                        ((bytes[p + 1].toInt() and 0xFF) shl 8) or
                        ((bytes[p + 2].toInt() and 0xFF) shl 16) or
                        ((bytes[p + 3].toInt() and 0xFF) shl 24)
                    out[i] = (s32 shr 16).coerceIn(-32768, 32767).toShort()
                }
                out
            }

            else -> {
                // Default: ENCODING_PCM_16BIT little-endian
                val count = min(safeLength / 2, maxOutputShorts)
                val out = ShortArray(count)
                for (i in 0 until count) {
                    val p = safeOffset + i * 2
                    val s16 = (bytes[p].toInt() and 0xFF) or
                        ((bytes[p + 1].toInt() and 0xFF) shl 8)
                    out[i] = s16.toShort()
                }
                out
            }
        }
    }

    fun bytesPerSampleForEncoding(pcmEncoding: Int): Int = when (pcmEncoding) {
        PCM_ENCODING_FLOAT, PCM_ENCODING_32BIT -> 4
        PCM_ENCODING_24BIT_PACKED -> 3
        PCM_ENCODING_8BIT -> 1
        else -> 2
    }

    fun alignToFrameBoundary(sampleCount: Int, channelCount: Int): Int {
        if (sampleCount <= 0 || channelCount <= 0) return 0
        return (sampleCount / channelCount) * channelCount
    }

    fun formatMimeBadge(mimeType: String, fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").uppercase(Locale.US)
        val mime = mimeType.lowercase(Locale.US)
        return when {
            mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
            mime.contains("mp4a") || mime.contains("aac") -> if (ext == "M4A") "M4A" else "AAC"
            mime.contains("flac") -> "FLAC"
            mime.contains("vorbis") -> "OGG"
            mime.contains("opus") -> "OPUS"
            mime.contains("raw") -> if (ext == "WAV" || ext == "WAVE") "WAV" else "PCM"
            mime.contains("amr") -> "AMR"
            ext.isNotBlank() && ext.length <= 5 -> ext
            else -> "AUDIO"
        }
    }
}

/**
 * Pure Android native (`MediaExtractor` + `MediaCodec`) audio decoder with zero third-party
 * dependencies and a strict 10-second decode ceiling (`MAX_DECODE_DURATION_MS = 10_000L`).
 */
object A7cAudioFileDecoder {

    private const val DECODE_TIMEOUT_US = 10_000L
    private const val MAX_IDLE_CYCLES_AFTER_EOS = 2_000
    private const val RAW_FALLBACK_BUFFER_BYTES = 64 * 1024

    suspend fun decode(
        context: Context,
        uri: Uri,
        displayName: String? = null
    ): Result<DecodedAudioFile> = withContext(Dispatchers.IO) {
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        var afd: AssetFileDescriptor? = null

        try {
            extractor = MediaExtractor()
            val openedDirect = runCatching {
                extractor.setDataSource(context, uri, null)
            }.isSuccess
            if (!openedDirect) {
                afd = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
                    ?: throw AudioDecodeException(
                        AudioDecodeFailureReason.CANNOT_OPEN_URI,
                        AppStrings.get(R.string.sound_studio_err_open_file, "Cannot open the selected audio file.")
                    )
                if (afd.declaredLength >= 0L) {
                    extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.declaredLength)
                } else {
                    extractor.setDataSource(afd.fileDescriptor)
                }
            }

            // Pick the first audio track
            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            var mimeType = ""
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/", ignoreCase = true)) {
                    trackIndex = i
                    trackFormat = fmt
                    mimeType = mime
                    break
                }
            }

            if (trackIndex < 0 || trackFormat == null) {
                throw AudioDecodeException(
                    AudioDecodeFailureReason.NO_AUDIO_TRACK,
                    AppStrings.get(R.string.sound_studio_err_no_audio_track, "No playable audio track was found in this file.")
                )
            }

            extractor.selectTrack(trackIndex)

            // Reject DRM-protected content cleanly
            val hasDrm = runCatching { extractor.drmInitData != null }.getOrDefault(false)
            if (hasDrm) {
                throw AudioDecodeException(
                    AudioDecodeFailureReason.DRM_OR_UNSUPPORTED,
                    AppStrings.get(
                        R.string.sound_studio_err_drm_or_unsupported,
                        "This audio format is DRM-protected or not supported on this device."
                    )
                )
            }

            val sourceDurationMs: Long? = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                runCatching { trackFormat.getLong(MediaFormat.KEY_DURATION) / 1000L }
                    .getOrNull()
                    ?.takeIf { it > 0L }
            } else {
                null
            }

            var currentSampleRate = readIntOrDefault(trackFormat, MediaFormat.KEY_SAMPLE_RATE, 0)
            var currentChannelCount = readIntOrDefault(trackFormat, MediaFormat.KEY_CHANNEL_COUNT, 0)
            var currentPcmEncoding = readIntOrDefault(
                trackFormat,
                MediaFormat.KEY_PCM_ENCODING,
                AudioFormat.ENCODING_PCM_16BIT
            )

            val resolvedName = displayName?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "audio" }

            // Attempt MediaCodec creation; fall back to direct raw PCM read for audio/raw if OEM lacks decoder
            val decoderResult = runCatching {
                MediaCodec.createDecoderByType(mimeType).also { dec ->
                    dec.configure(trackFormat, null, null, 0)
                    dec.start()
                }
            }

            val accumulator = ShortAccumulator()
            var inputDone = false
            var outputDone = false
            var hitDecodeCap = false
            var bufferHadExcess = false

            if (decoderResult.isFailure) {
                if (mimeType.equals(MediaFormat.MIMETYPE_AUDIO_RAW, ignoreCase = true) &&
                    currentSampleRate > 0 && currentChannelCount > 0
                ) {
                    val maxSamples = A7cAudioDecodeMath.computeMaxDecodedSamples(
                        sampleRate = currentSampleRate,
                        channelCount = currentChannelCount
                    )
                    val readBuf = ByteBuffer.allocateDirect(RAW_FALLBACK_BUFFER_BYTES)
                    var scratch = ByteArray(RAW_FALLBACK_BUFFER_BYTES)
                    while (true) {
                        coroutineContext.ensureActive()
                        readBuf.clear()
                        val sampleSize = extractor.readSampleData(readBuf, 0)
                        if (sampleSize < 0) {
                            inputDone = true
                            outputDone = true
                            break
                        }
                        if (sampleSize > scratch.size) {
                            scratch = ByteArray(sampleSize)
                        }
                        readBuf.position(0)
                        readBuf.limit(sampleSize)
                        readBuf.get(scratch, 0, sampleSize)

                        val remaining = maxSamples - accumulator.size
                        val bytesPerSample = A7cAudioDecodeMath.bytesPerSampleForEncoding(currentPcmEncoding)
                        val availableSamples = sampleSize / bytesPerSample
                        if (remaining <= 0) {
                            hitDecodeCap = true
                            bufferHadExcess = availableSamples > 0
                            break
                        }
                        val chunk = A7cAudioDecodeMath.convertPcmBytesToShorts(
                            bytes = scratch,
                            offset = 0,
                            length = sampleSize,
                            pcmEncoding = currentPcmEncoding,
                            maxOutputShorts = remaining
                        )
                        accumulator.append(chunk)
                        if (availableSamples > remaining || accumulator.size >= maxSamples) {
                            hitDecodeCap = true
                            bufferHadExcess = availableSamples > remaining
                            if (extractor.advance()) {
                                bufferHadExcess = true
                            } else {
                                inputDone = true
                                outputDone = true
                            }
                            break
                        }
                        if (!extractor.advance()) {
                            inputDone = true
                            outputDone = true
                            break
                        }
                    }
                } else {
                    throw AudioDecodeException(
                        AudioDecodeFailureReason.DRM_OR_UNSUPPORTED,
                        AppStrings.get(
                            R.string.sound_studio_err_drm_or_unsupported,
                            "This audio format is DRM-protected or not supported on this device."
                        ),
                        decoderResult.exceptionOrNull()
                    )
                }
            } else {
                codec = decoderResult.getOrThrow()
                val bufferInfo = MediaCodec.BufferInfo()
                var maxDecodedSamples = A7cAudioDecodeMath.computeMaxDecodedSamples(
                    sampleRate = currentSampleRate,
                    channelCount = currentChannelCount
                )
                var scratch = ByteArray(0)
                var idleCyclesAfterEos = 0

                while (!outputDone && !hitDecodeCap) {
                    coroutineContext.ensureActive()

                    if (!inputDone) {
                        val inIndex = codec.dequeueInputBuffer(DECODE_TIMEOUT_US)
                        if (inIndex >= 0) {
                            val inBuf = codec.getInputBuffer(inIndex)
                            if (inBuf != null) {
                                inBuf.clear()
                                val readSize = extractor.readSampleData(inBuf, 0)
                                if (readSize < 0) {
                                    codec.queueInputBuffer(
                                        inIndex,
                                        0,
                                        0,
                                        0L,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                                    codec.queueInputBuffer(inIndex, 0, readSize, ptsUs, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIndex = codec.dequeueOutputBuffer(bufferInfo, DECODE_TIMEOUT_US)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (inputDone) {
                                idleCyclesAfterEos++
                                if (idleCyclesAfterEos >= MAX_IDLE_CYCLES_AFTER_EOS) {
                                    break
                                }
                            }
                        }

                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            val newRate = readIntOrDefault(outFmt, MediaFormat.KEY_SAMPLE_RATE, currentSampleRate)
                            val newCh = readIntOrDefault(outFmt, MediaFormat.KEY_CHANNEL_COUNT, currentChannelCount)
                            val newEnc = readIntOrDefault(outFmt, MediaFormat.KEY_PCM_ENCODING, currentPcmEncoding)
                            if (newRate > 0) currentSampleRate = newRate
                            if (newCh > 0) currentChannelCount = newCh
                            currentPcmEncoding = newEnc
                            maxDecodedSamples = A7cAudioDecodeMath.computeMaxDecodedSamples(
                                sampleRate = currentSampleRate,
                                channelCount = currentChannelCount
                            )
                            if (maxDecodedSamples > 0 && accumulator.size >= maxDecodedSamples) {
                                if (accumulator.size > maxDecodedSamples) {
                                    accumulator.truncateTo(maxDecodedSamples)
                                    bufferHadExcess = true
                                }
                                hitDecodeCap = true
                            }
                        }

                        outIndex >= 0 -> {
                            idleCyclesAfterEos = 0
                            try {
                                val outBuf = codec.getOutputBuffer(outIndex)
                                if (outBuf != null && bufferInfo.size > 0) {
                                    if (currentSampleRate <= 0 || currentChannelCount <= 0) {
                                        val outFmt = runCatching { codec.outputFormat }.getOrNull()
                                        if (outFmt != null) {
                                            currentSampleRate = readIntOrDefault(
                                                outFmt,
                                                MediaFormat.KEY_SAMPLE_RATE,
                                                currentSampleRate
                                            )
                                            currentChannelCount = readIntOrDefault(
                                                outFmt,
                                                MediaFormat.KEY_CHANNEL_COUNT,
                                                currentChannelCount
                                            )
                                            currentPcmEncoding = readIntOrDefault(
                                                outFmt,
                                                MediaFormat.KEY_PCM_ENCODING,
                                                currentPcmEncoding
                                            )
                                            maxDecodedSamples = A7cAudioDecodeMath.computeMaxDecodedSamples(
                                                sampleRate = currentSampleRate,
                                                channelCount = currentChannelCount
                                            )
                                        }
                                    }

                                    if (maxDecodedSamples <= 0) {
                                        throw AudioDecodeException(
                                            AudioDecodeFailureReason.CORRUPT_OR_EMPTY,
                                            AppStrings.get(
                                                R.string.sound_studio_err_corrupt_or_empty,
                                                "Audio file is empty, corrupted, or could not be decoded."
                                            )
                                        )
                                    }

                                    val bytesPerSample = A7cAudioDecodeMath.bytesPerSampleForEncoding(currentPcmEncoding)
                                    val availableSamples = bufferInfo.size / bytesPerSample
                                    val remaining = maxDecodedSamples - accumulator.size

                                    if (remaining <= 0) {
                                        hitDecodeCap = true
                                        bufferHadExcess = availableSamples > 0
                                    } else {
                                        if (scratch.size < bufferInfo.size) {
                                            scratch = ByteArray(bufferInfo.size)
                                        }
                                        outBuf.position(bufferInfo.offset)
                                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                        outBuf.get(scratch, 0, bufferInfo.size)

                                        val converted = A7cAudioDecodeMath.convertPcmBytesToShorts(
                                            bytes = scratch,
                                            offset = 0,
                                            length = bufferInfo.size,
                                            pcmEncoding = currentPcmEncoding,
                                            maxOutputShorts = remaining
                                        )
                                        accumulator.append(converted)

                                        if (availableSamples > remaining) {
                                            hitDecodeCap = true
                                            bufferHadExcess = true
                                        } else if (accumulator.size >= maxDecodedSamples) {
                                            hitDecodeCap = true
                                        }
                                    }
                                }

                                if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    outputDone = true
                                }
                            } finally {
                                codec.releaseOutputBuffer(outIndex, false)
                            }
                        }
                    }
                }
            }

            if (currentSampleRate <= 0 || currentChannelCount <= 0) {
                throw AudioDecodeException(
                    AudioDecodeFailureReason.CORRUPT_OR_EMPTY,
                    AppStrings.get(
                        R.string.sound_studio_err_corrupt_or_empty,
                        "Audio file is empty, corrupted, or could not be decoded."
                    )
                )
            }

            val alignedCount = A7cAudioDecodeMath.alignToFrameBoundary(
                sampleCount = accumulator.size,
                channelCount = currentChannelCount
            )
            if (alignedCount <= 0) {
                throw AudioDecodeException(
                    AudioDecodeFailureReason.CORRUPT_OR_EMPTY,
                    AppStrings.get(
                        R.string.sound_studio_err_corrupt_or_empty,
                        "Audio file is empty, corrupted, or could not be decoded."
                    )
                )
            }

            val pcmSamples = accumulator.toShortArray(alignedCount)
            val pcmInput = PcmAudioInput(
                samples = pcmSamples,
                sampleRate = currentSampleRate,
                channelCount = currentChannelCount
            )
            val wasTruncated = (hitDecodeCap && (!outputDone || bufferHadExcess || !inputDone)) ||
                (sourceDurationMs != null && sourceDurationMs > A7cAudioDecodeMath.MAX_DECODE_DURATION_MS + 50L)

            Result.success(
                DecodedAudioFile(
                    pcm = pcmInput,
                    displayName = resolvedName,
                    mimeType = mimeType,
                    sourceDurationMs = sourceDurationMs,
                    decodedDurationMs = pcmInput.durationMs,
                    wasSourceTruncatedForDecode = wasTruncated,
                    detectedPcmEncoding = currentPcmEncoding
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (ade: AudioDecodeException) {
            Result.failure(ade)
        } catch (ce: MediaCodec.CryptoException) {
            Result.failure(
                AudioDecodeException(
                    AudioDecodeFailureReason.DRM_OR_UNSUPPORTED,
                    AppStrings.get(
                        R.string.sound_studio_err_drm_or_unsupported,
                        "This audio format is DRM-protected or not supported on this device."
                    ),
                    ce
                )
            )
        } catch (t: Throwable) {
            Result.failure(
                AudioDecodeException(
                    AudioDecodeFailureReason.CORRUPT_OR_EMPTY,
                    AppStrings.get(
                        R.string.sound_studio_err_corrupt_or_empty,
                        "Audio file is empty, corrupted, or could not be decoded."
                    ),
                    t
                )
            )
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor?.release() }
            runCatching { afd?.close() }
        }
    }

    private fun readIntOrDefault(format: MediaFormat, key: String, defaultValue: Int): Int {
        if (!format.containsKey(key)) return defaultValue
        return runCatching { format.getInteger(key) }.getOrDefault(defaultValue)
    }

    private class ShortAccumulator(initialCapacity: Int = 32_768) {
        private var buffer = ShortArray(initialCapacity.coerceAtLeast(1024))
        var size: Int = 0
            private set

        fun append(chunk: ShortArray) {
            if (chunk.isEmpty()) return
            ensureCapacity(size + chunk.size)
            System.arraycopy(chunk, 0, buffer, size, chunk.size)
            size += chunk.size
        }

        fun truncateTo(newSize: Int) {
            size = newSize.coerceIn(0, size)
        }

        fun toShortArray(exactSize: Int): ShortArray {
            val count = exactSize.coerceIn(0, size)
            return buffer.copyOf(count)
        }

        private fun ensureCapacity(minCapacity: Int) {
            if (minCapacity <= buffer.size) return
            val doubled = if (buffer.size <= Int.MAX_VALUE / 2) buffer.size * 2 else Int.MAX_VALUE
            val newCap = maxOf(doubled, minCapacity)
            buffer = buffer.copyOf(newCap)
        }
    }
}
