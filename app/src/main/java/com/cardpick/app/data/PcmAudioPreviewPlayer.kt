package com.cardpick.app.data

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.cardpick.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

enum class AudioPreviewSource {
    NONE,
    ORIGINAL_SLICE,
    ENCODED_BIN
}

/**
 * Pure-Kotlin helper functions for [PcmAudioPreviewPlayer], testable directly on the JVM.
 */
object PcmPreviewHelper {

    const val DEFAULT_TRAILING_PAD_MS = 40
    const val MIN_STREAM_BUFFER_BYTES = 8_192
    const val FALLBACK_SAMPLE_RATE = 48_000

    /**
     * Slices [input] to the `[startMs, endMs]` window with strict frame-boundary clamping.
     * Downmixes audio with more than 2 channels to mono for safe stereo/mono `AudioTrack` output.
     */
    fun slicePcmForPreview(
        input: PcmAudioInput,
        startMs: Int,
        endMs: Int
    ): PcmAudioInput {
        val safeRate = input.sampleRate.coerceAtLeast(1)
        val safeCh = input.channelCount.coerceAtLeast(1)
        val totalFrames = input.frameCount
        if (totalFrames <= 0) {
            return PcmAudioInput(ShortArray(0), safeRate, 1)
        }

        val clampedStartMs = startMs.coerceAtLeast(0)
        val clampedEndMs = endMs.coerceAtLeast(clampedStartMs)

        val startFrame = ((clampedStartMs.toLong() * safeRate) / 1000L)
            .toInt()
            .coerceIn(0, totalFrames - 1)
        val endFrame = ((clampedEndMs.toLong() * safeRate) / 1000L)
            .toInt()
            .coerceIn(startFrame + 1, totalFrames)

        val slicedSamples = input.samples.copyOfRange(startFrame * safeCh, endFrame * safeCh)
        return if (safeCh > 2) {
            val monoFloat = A7cShutterSoundCodec.mixToMono(slicedSamples, safeCh)
            val monoShort = ShortArray(monoFloat.size) { i ->
                val scaled = monoFloat[i].toDouble() * 32767.0
                floor(scaled + 0.5).toInt().coerceIn(-32768, 32767).toShort()
            }
            PcmAudioInput(monoShort, safeRate, 1)
        } else {
            PcmAudioInput(slicedSamples, safeRate, safeCh)
        }
    }

    /**
     * Appends short trailing zero silence so brief shutter clicks do not clip during HAL teardown.
     */
    fun appendSilencePad(
        samples: ShortArray,
        sampleRate: Int,
        channelCount: Int,
        padMs: Int = DEFAULT_TRAILING_PAD_MS
    ): ShortArray {
        if (sampleRate <= 0 || channelCount <= 0 || padMs <= 0) return samples
        val padFrames = ((sampleRate.toLong() * padMs) / 1000L).toInt().coerceAtLeast(0)
        val padSamples = padFrames * channelCount
        if (padSamples <= 0) return samples
        return samples.copyOf(samples.size + padSamples)
    }

    /**
     * Computes a frame-aligned `MODE_STREAM` buffer size: at least `maxOf(minBufBytes * 2, 8192)`,
     * rounded upward to a multiple of `channelCount * 2` (16-bit PCM frame bytes).
     */
    fun computeStreamBufferSizeBytes(minBufBytes: Int, channelCount: Int): Int {
        val frameBytes = channelCount.coerceAtLeast(1) * 2
        val raw = maxOf(minBufBytes.coerceAtLeast(0) * 2, MIN_STREAM_BUFFER_BYTES)
        return ((raw + frameBytes - 1) / frameBytes) * frameBytes
    }

    /**
     * Preview-only fallback resampler: mixes [input] to mono and resamples to [targetSampleRate]
     * (default `48_000 Hz`) so devices rejecting non-native sample rates can still preview smoothly.
     * Never modifies the `.bin` encoding pipeline.
     */
    fun resampleToMonoPcm16(
        input: PcmAudioInput,
        targetSampleRate: Int = FALLBACK_SAMPLE_RATE
    ): PcmAudioInput {
        val safeTargetRate = targetSampleRate.coerceAtLeast(1)
        if (input.frameCount <= 0 || input.sampleRate <= 0) {
            return PcmAudioInput(ShortArray(0), safeTargetRate, 1)
        }
        if (input.channelCount == 1 && input.sampleRate == safeTargetRate) {
            return input
        }
        val mono = A7cShutterSoundCodec.mixToMono(input.samples, input.channelCount.coerceAtLeast(1))
        val resampled = A7cShutterSoundCodec.resampleMono(
            input = mono,
            srcRate = input.sampleRate,
            dstRate = safeTargetRate
        )
        val converted = ShortArray(resampled.size) { i ->
            val scaled = resampled[i].toDouble() * 32767.0
            floor(scaled + 0.5).toInt().coerceIn(-32768, 32767).toShort()
        }
        return PcmAudioInput(converted, safeTargetRate, 1)
    }
}

/**
 * Lightweight single-channel `AudioTrack` preview player supporting both original PCM slices
 * and authentic 24 kHz Sony SDS ADPCM reconstructions (`A7cShutterSoundCodec.decodeToPcm16`).
 *
 * Uses unified `MODE_STREAM` + `PERFORMANCE_MODE_NONE` (avoiding `MODE_STATIC`'s
 * `STATE_NO_STATIC_DATA` pre-write state trap and vendor low-latency conflicts) with an automatic
 * 48 kHz mono preview fallback when the device HAL rejects non-native sample rates.
 */
class PcmAudioPreviewPlayer {

    companion object {
        private const val TAG = "PcmAudioPreviewPlayer"
        private const val STREAM_CHUNK_SHORTS = 4_096
    }

    private data class TrackInitAttempt(
        val track: AudioTrack?,
        val pcm: PcmAudioInput,
        val sampleRate: Int,
        val channelMask: Int,
        val minBufBytes: Int,
        val bufferSizeBytes: Int,
        val state: Int,
        val errorDetail: String?
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val playGeneration = AtomicLong(0L)
    private val lock = Any()

    private var activeJob: Job? = null
    private var activeTrack: AudioTrack? = null

    fun playOriginalSlice(
        input: PcmAudioInput,
        startMs: Int,
        endMs: Int,
        onCompleted: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        val myGen = stopAndNextGeneration()
        val job = scope.launch {
            try {
                val slice = PcmPreviewHelper.slicePcmForPreview(input, startMs, endMs)
                if (slice.frameCount <= 0) {
                    dispatchCompleted(myGen, onCompleted)
                    return@launch
                }
                playPcmBlocking(myGen, slice, onCompleted, onError)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Original slice preview failed", t)
                dispatchError(
                    myGen,
                    AppStrings.get(
                        R.string.sound_studio_err_playback_failed,
                        "Preview playback failed: %1\$s",
                        t.message ?: t.javaClass.simpleName
                    ),
                    onError
                )
            }
        }
        synchronized(lock) {
            if (playGeneration.get() == myGen) {
                activeJob = job
            } else {
                job.cancel()
            }
        }
    }

    fun playEncodedBin(
        binBytes: ByteArray,
        sampleRate: Int = A7cShutterSoundCodec.DEFAULT_SAMPLE_RATE,
        onCompleted: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        val myGen = stopAndNextGeneration()
        val job = scope.launch {
            try {
                val decoded = A7cShutterSoundCodec.decodeToPcm16(
                    binBytes = binBytes,
                    sampleRate = sampleRate,
                    enforceMaxBytes = true
                )
                if (decoded.pcm16.isEmpty()) {
                    dispatchCompleted(myGen, onCompleted)
                    return@launch
                }
                val pcm = PcmAudioInput(
                    samples = decoded.pcm16,
                    sampleRate = decoded.sampleRate,
                    channelCount = 1
                )
                playPcmBlocking(myGen, pcm, onCompleted, onError)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Encoded .bin preview failed", t)
                dispatchError(
                    myGen,
                    AppStrings.get(
                        R.string.sound_studio_err_playback_failed,
                        "Preview playback failed: %1\$s",
                        t.message ?: t.javaClass.simpleName
                    ),
                    onError
                )
            }
        }
        synchronized(lock) {
            if (playGeneration.get() == myGen) {
                activeJob = job
            } else {
                job.cancel()
            }
        }
    }

    fun stop() {
        stopAndNextGeneration()
    }

    fun release() {
        stopAndNextGeneration()
        scope.cancel()
    }

    private fun stopAndNextGeneration(): Long {
        val nextGen = playGeneration.incrementAndGet()
        val jobToCancel: Job?
        val trackToRelease: AudioTrack?
        synchronized(lock) {
            jobToCancel = activeJob
            activeJob = null
            trackToRelease = activeTrack
            activeTrack = null
        }
        jobToCancel?.cancel()
        releaseTrackQuietly(trackToRelease)
        return nextGen
    }

    private fun tryCreateStreamTrack(pcm: PcmAudioInput): TrackInitAttempt {
        val channelMask = if (pcm.channelCount >= 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }
        val minBufBytes = AudioTrack.getMinBufferSize(
            pcm.sampleRate,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBufBytes <= 0) {
            val detail = "sr=${pcm.sampleRate} chMask=$channelMask minBuf=$minBufBytes"
            Log.w(TAG, "getMinBufferSize failed: $detail")
            return TrackInitAttempt(
                track = null,
                pcm = pcm,
                sampleRate = pcm.sampleRate,
                channelMask = channelMask,
                minBufBytes = minBufBytes,
                bufferSizeBytes = 0,
                state = AudioTrack.STATE_UNINITIALIZED,
                errorDetail = detail
            )
        }

        val bufferSizeBytes = PcmPreviewHelper.computeStreamBufferSizeBytes(
            minBufBytes = minBufBytes,
            channelCount = pcm.channelCount
        )

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(pcm.sampleRate)
            .setChannelMask(channelMask)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

        return try {
            val track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_NONE)
                .setBufferSizeInBytes(bufferSizeBytes)
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                val state = track.state
                val detail = "sr=${pcm.sampleRate} chMask=$channelMask minBuf=$minBufBytes buf=$bufferSizeBytes state=$state"
                Log.w(TAG, "AudioTrack not initialized: $detail")
                releaseTrackQuietly(track)
                TrackInitAttempt(
                    track = null,
                    pcm = pcm,
                    sampleRate = pcm.sampleRate,
                    channelMask = channelMask,
                    minBufBytes = minBufBytes,
                    bufferSizeBytes = bufferSizeBytes,
                    state = state,
                    errorDetail = detail
                )
            } else {
                TrackInitAttempt(
                    track = track,
                    pcm = pcm,
                    sampleRate = pcm.sampleRate,
                    channelMask = channelMask,
                    minBufBytes = minBufBytes,
                    bufferSizeBytes = bufferSizeBytes,
                    state = track.state,
                    errorDetail = null
                )
            }
        } catch (t: Throwable) {
            val detail = "sr=${pcm.sampleRate} chMask=$channelMask minBuf=$minBufBytes buf=$bufferSizeBytes err=${t.javaClass.simpleName}"
            Log.w(TAG, "AudioTrack.Builder threw: $detail", t)
            TrackInitAttempt(
                track = null,
                pcm = pcm,
                sampleRate = pcm.sampleRate,
                channelMask = channelMask,
                minBufBytes = minBufBytes,
                bufferSizeBytes = bufferSizeBytes,
                state = AudioTrack.STATE_UNINITIALIZED,
                errorDetail = detail
            )
        }
    }

    private suspend fun playPcmBlocking(
        myGen: Long,
        rawPcm: PcmAudioInput,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (playGeneration.get() != myGen) return

        var attempt = tryCreateStreamTrack(rawPcm)

        // Preview-only fallback: resample to 48 kHz mono if device rejects original rate/channel config
        if (attempt.track == null &&
            (rawPcm.sampleRate != PcmPreviewHelper.FALLBACK_SAMPLE_RATE || rawPcm.channelCount != 1)
        ) {
            if (playGeneration.get() != myGen) return
            val fallbackPcm = PcmPreviewHelper.resampleToMonoPcm16(
                input = rawPcm,
                targetSampleRate = PcmPreviewHelper.FALLBACK_SAMPLE_RATE
            )
            if (fallbackPcm.frameCount > 0) {
                attempt = tryCreateStreamTrack(fallbackPcm)
            }
        }

        var track = attempt.track
        if (track == null) {
            val detail = attempt.errorDetail
                ?: "sr=${attempt.sampleRate} chMask=${attempt.channelMask} minBuf=${attempt.minBufBytes} state=${attempt.state}"
            Log.e(TAG, "AudioTrack init failed after fallback: $detail")
            dispatchError(
                myGen,
                AppStrings.get(
                    R.string.sound_studio_err_playback_failed,
                    "Preview playback failed: %1\$s",
                    "AudioTrack init failed ($detail)"
                ),
                onError
            )
            return
        }

        val pcm = attempt.pcm
        try {
            synchronized(lock) {
                if (playGeneration.get() != myGen) {
                    releaseTrackQuietly(track)
                    track = null
                    return
                }
                activeTrack = track
            }

            val padded = PcmPreviewHelper.appendSilencePad(
                samples = pcm.samples,
                sampleRate = pcm.sampleRate,
                channelCount = pcm.channelCount
            )
            val totalFrames = padded.size / pcm.channelCount.coerceAtLeast(1)
            val totalDurationMs = ceil(
                (totalFrames.toDouble() * 1000.0) / pcm.sampleRate.toDouble()
            ).toLong().coerceAtLeast(40L)

            val playStartMs = System.currentTimeMillis()
            track.play()

            var offset = 0
            while (coroutineScopeActive() && playGeneration.get() == myGen && offset < padded.size) {
                val count = min(STREAM_CHUNK_SHORTS, padded.size - offset)
                val written = track.write(padded, offset, count, AudioTrack.WRITE_BLOCKING)
                if (written < 0) {
                    throw IllegalStateException("AudioTrack stream write failed ($written)")
                }
                if (written == 0) {
                    delay(10L)
                } else {
                    offset += written
                }
            }

            if (!coroutineScopeActive() || playGeneration.get() != myGen) return

            // In MODE_STREAM, stop() signals AudioFlinger to drain remaining buffered samples cleanly
            runCatching { track.stop() }

            val drainMaxMs = totalDurationMs + 400L
            while (coroutineScopeActive() && playGeneration.get() == myGen) {
                val elapsed = System.currentTimeMillis() - playStartMs
                if (elapsed >= totalDurationMs + 100L) break
                val head = runCatching { track.playbackHeadPosition }.getOrDefault(totalFrames)
                if (elapsed >= totalDurationMs && head >= totalFrames) break
                if (elapsed >= drainMaxMs) break
                delay(20L)
            }

            dispatchCompleted(myGen, onCompleted)
        } finally {
            val shouldRelease = synchronized(lock) {
                if (activeTrack === track) {
                    activeTrack = null
                    true
                } else {
                    false
                }
            }
            if (shouldRelease) {
                releaseTrackQuietly(track)
            }
        }
    }

    private fun coroutineScopeActive(): Boolean = scope.coroutineContext[Job]?.isActive == true

    private suspend fun dispatchCompleted(myGen: Long, onCompleted: () -> Unit) {
        if (playGeneration.get() != myGen) return
        withContext(Dispatchers.Main.immediate) {
            if (playGeneration.get() == myGen) {
                onCompleted()
            }
        }
    }

    private suspend fun dispatchError(myGen: Long, message: String, onError: (String) -> Unit) {
        if (playGeneration.get() != myGen) return
        withContext(Dispatchers.Main.immediate) {
            if (playGeneration.get() == myGen) {
                onError(message)
            }
        }
    }

    private fun releaseTrackQuietly(track: AudioTrack?) {
        if (track == null) return
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
        }
        runCatching { track.stop() }
        runCatching { track.release() }
    }
}
