package com.cardpick.app.data

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin, zero-Android-dependency audio processing and Sony SDS ADPCM `.bin` codec
 * for Sony α7C FW 2.00 `ShutterSound.mod` (`SD:/SOUNDS/<name>.bin`).
 *
 * Protocol verified verbatim against upstream `waisiwei17/sony-a7c-open-plugin`
 * (`release/v0.3-sd-boot/a7c_sound_studio.html`, commit `95303bcb99a60547490505a40faf3dcfb2942a50`):
 * - Raw frame stream with no global header or footer.
 * - Fixed 32-byte frames (`BLOCK_BYTES = 32`), each encoding 31 mono samples (`SAMPLES_PER_FRAME = 31`).
 * - Frame header byte: `(mode << 4) | sh`, where `mode in 0..1`, `sh in 0..8`.
 *   - `mode = 0`: `pred = 0`
 *   - `mode = 1`: `pred = trunc((prev * 15) / 16)` (integer division toward zero)
 * - Frame payload bytes `1..31`: signed 8-bit quantized residuals `q in -128..127`.
 *   - Reconstructed sample: `rec = clamp(pred + (q << sh), -32768, 32767)`.
 * - Camera hard size limit: `29,440` bytes (`0x7300`, 920 frames, 28,520 samples, ~1188.3 ms @ 24 kHz).
 * - Compatibility guard (`avoid512Alignment`): if `(frameCount * 32) % 512 == 0`, appends 1 zero frame (32 B).
 */
data class PcmAudioInput(
    val samples: ShortArray,
    val sampleRate: Int,
    val channelCount: Int = 1
) {
    val frameCount: Int get() = if (channelCount > 0) samples.size / channelCount else 0
    val durationMs: Double get() = if (sampleRate > 0) (frameCount * 1000.0) / sampleRate else 0.0

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PcmAudioInput) return false
        return sampleRate == other.sampleRate &&
            channelCount == other.channelCount &&
            samples.contentEquals(other.samples)
    }

    override fun hashCode(): Int {
        var result = samples.contentHashCode()
        result = 31 * result + sampleRate
        result = 31 * result + channelCount
        return result
    }
}

data class ShutterSoundEncodeConfig(
    val outputSampleRate: Int = A7cShutterSoundCodec.DEFAULT_SAMPLE_RATE,
    val startMs: Int? = null,
    val endMs: Int? = null,
    val trimLeadingSilence: Boolean = true,
    val silenceThresholdDb: Double = A7cShutterSoundCodec.DEFAULT_ONSET_THRESHOLD_DB,
    val silencePreRollMs: Int = A7cShutterSoundCodec.DEFAULT_ONSET_PRE_ROLL_MS,
    val minRemainingAfterTrimMs: Int = A7cShutterSoundCodec.MIN_REMAINING_AFTER_TRIM_MS,
    val targetPeakDb: Double? = A7cShutterSoundCodec.DEFAULT_TARGET_PEAK_DB,
    val fadeOutMs: Int = A7cShutterSoundCodec.DEFAULT_FADE_OUT_MS,
    val avoid512Alignment: Boolean = true
)

data class ShutterSoundEncodeResult(
    val bytes: ByteArray,
    val sampleRate: Int,
    val frameCount: Int,
    val audioSampleCount: Int,
    val encodedSampleCount: Int,
    val durationMs: Double,
    val effectiveStartMs: Int,
    val effectiveEndMs: Int,
    val leadingSilenceTrimmedMs: Int,
    val wasTruncated: Boolean,
    val paddedFor512Alignment: Boolean,
    val appliedGainLinear: Double,
    val peakBeforeNormalize: Float
) {
    val byteCount: Int get() = bytes.size

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ShutterSoundEncodeResult) return false
        return bytes.contentEquals(other.bytes) &&
            sampleRate == other.sampleRate &&
            frameCount == other.frameCount &&
            audioSampleCount == other.audioSampleCount &&
            encodedSampleCount == other.encodedSampleCount &&
            durationMs == other.durationMs &&
            effectiveStartMs == other.effectiveStartMs &&
            effectiveEndMs == other.effectiveEndMs &&
            leadingSilenceTrimmedMs == other.leadingSilenceTrimmedMs &&
            wasTruncated == other.wasTruncated &&
            paddedFor512Alignment == other.paddedFor512Alignment &&
            appliedGainLinear == other.appliedGainLinear &&
            peakBeforeNormalize == other.peakBeforeNormalize
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + sampleRate
        result = 31 * result + frameCount
        result = 31 * result + audioSampleCount
        result = 31 * result + encodedSampleCount
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + effectiveStartMs
        result = 31 * result + effectiveEndMs
        result = 31 * result + leadingSilenceTrimmedMs
        result = 31 * result + wasTruncated.hashCode()
        result = 31 * result + paddedFor512Alignment.hashCode()
        result = 31 * result + appliedGainLinear.hashCode()
        result = 31 * result + peakBeforeNormalize.hashCode()
        return result
    }
}

data class ShutterSoundDecodeResult(
    val pcm16: ShortArray,
    val sampleRate: Int,
    val frameCount: Int,
    val durationMs: Double
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ShutterSoundDecodeResult) return false
        return pcm16.contentEquals(other.pcm16) &&
            sampleRate == other.sampleRate &&
            frameCount == other.frameCount &&
            durationMs == other.durationMs
    }

    override fun hashCode(): Int {
        var result = pcm16.contentHashCode()
        result = 31 * result + sampleRate
        result = 31 * result + frameCount
        result = 31 * result + durationMs.hashCode()
        return result
    }
}

object A7cShutterSoundCodec {

    const val DEFAULT_SAMPLE_RATE = 24_000
    val SUPPORTED_OUTPUT_SAMPLE_RATES: Set<Int> = setOf(16_000, 22_050, 24_000, 32_000)

    const val BLOCK_BYTES = 32
    const val SAMPLES_PER_FRAME = 31
    const val MAX_BYTES = 0x7300 // 29,440 bytes
    const val MAX_FRAMES = MAX_BYTES / BLOCK_BYTES // 920 frames
    const val MAX_SAMPLES = MAX_FRAMES * SAMPLES_PER_FRAME // 28,520 samples (~1188.3 ms @ 24 kHz)
    const val AVOID_512_MODULUS = 512

    const val DEFAULT_ONSET_THRESHOLD_DB = -50.0
    const val DEFAULT_ONSET_PRE_ROLL_MS = 4
    const val MIN_REMAINING_AFTER_TRIM_MS = 40
    const val DEFAULT_TARGET_PEAK_DB = -1.0
    const val DEFAULT_FADE_OUT_MS = 5

    const val DEFAULT_FILENAME_STEM = "shutter"
    const val MAX_SANITIZED_STEM_LENGTH = 20
    const val MAX_SOUND_FILENAME_LENGTH = 64
    const val SOUND_FILE_EXTENSION = ".bin"

    private const val SINC_HALF_ZERO_CROSSINGS = 16
    private const val SINC_CUTOFF_SCALE = 0.92

    private val NON_ASCII_STEM_REGEX = Regex("[^A-Za-z0-9_-]+")
    private val VALID_SOUND_STEM_REGEX = Regex("^[A-Za-z0-9_-]+$")
    private val STRIP_EXTENSION_REGEX = Regex("\\.[^.]+$")

    /**
     * Full processing pipeline from interleaved signed 16-bit PCM to camera-ready
     * Sony SDS ADPCM `.bin` bytes with complete metadata.
     */
    fun encode(
        input: PcmAudioInput,
        config: ShutterSoundEncodeConfig = ShutterSoundEncodeConfig()
    ): ShutterSoundEncodeResult {
        require(input.sampleRate > 0) { "Source sampleRate must be > 0, got ${input.sampleRate}" }
        require(input.channelCount >= 1) { "channelCount must be >= 1, got ${input.channelCount}" }
        require(config.outputSampleRate > 0) { "outputSampleRate must be > 0, got ${config.outputSampleRate}" }
        require(config.fadeOutMs >= 0) { "fadeOutMs must be >= 0, got ${config.fadeOutMs}" }
        require(config.silencePreRollMs >= 0) { "silencePreRollMs must be >= 0, got ${config.silencePreRollMs}" }
        require(config.minRemainingAfterTrimMs >= 0) {
            "minRemainingAfterTrimMs must be >= 0, got ${config.minRemainingAfterTrimMs}"
        }

        val totalFrames = input.frameCount
        require(totalFrames > 0) { "Input PCM audio has no complete frames" }

        if (config.startMs != null && config.endMs != null) {
            require(config.endMs >= config.startMs) {
                "endMs (${config.endMs}) must be >= startMs (${config.startMs})"
            }
        }

        val mono = mixToMono(input.samples, input.channelCount)
        val totalDurationMs = (mono.size * 1000.0) / input.sampleRate

        // 1. Boundary-safe [startMs, endMs] slicing
        val rawStartMs = (config.startMs ?: 0).coerceAtLeast(0)
        val baseStartSample = ((rawStartMs.toLong() * input.sampleRate) / 1000L)
            .toInt()
            .coerceIn(0, mono.size - 1)

        val baseEndSample = if (config.endMs != null) {
            val clampedEndMs = config.endMs.coerceAtLeast(0)
            val endIdx = ((clampedEndMs.toLong() * input.sampleRate) / 1000L)
                .toInt()
                .coerceIn(baseStartSample + 1, mono.size)
            endIdx
        } else {
            mono.size
        }

        val baseSlice = mono.copyOfRange(baseStartSample, baseEndSample)

        // 2. Optional leading silence trimming with safety guard against deleting valid/short audio
        var trimOffsetMs = 0
        val trimmedSlice = if (config.trimLeadingSilence) {
            val sliceDurationMs = floor((baseSlice.size * 1000.0) / input.sampleRate).toInt()
            val detectedMs = detectOnsetMs(
                mono = baseSlice,
                sampleRate = input.sampleRate,
                thresholdDb = config.silenceThresholdDb,
                preRollMs = config.silencePreRollMs
            )
            if (detectedMs > 0 && sliceDurationMs - detectedMs >= config.minRemainingAfterTrimMs) {
                val trimSample = ((detectedMs.toLong() * input.sampleRate) / 1000L)
                    .toInt()
                    .coerceIn(0, baseSlice.size - 1)
                trimOffsetMs = ((trimSample * 1000L) / input.sampleRate).toInt()
                baseSlice.copyOfRange(trimSample, baseSlice.size)
            } else {
                baseSlice
            }
        } else {
            baseSlice
        }

        val effectiveStartSample = baseStartSample + ((trimOffsetMs.toLong() * input.sampleRate) / 1000L).toInt()
        val effectiveStartMs = ((effectiveStartSample * 1000L) / input.sampleRate).toInt()

        // 3. Band-limited resampling & hard 920-frame / 28,520-sample ceiling
        val expectedOutSamples = max(
            1,
            ((trimmedSlice.size.toDouble() / input.sampleRate.toDouble()) * config.outputSampleRate.toDouble()).roundToInt()
        )
        val wasTruncated = expectedOutSamples > MAX_SAMPLES
        val working = resampleMono(
            input = trimmedSlice,
            srcRate = input.sampleRate,
            dstRate = config.outputSampleRate,
            maxOutputSamples = MAX_SAMPLES
        )

        val keptDurationMs = (working.size * 1000.0) / config.outputSampleRate
        val effectiveEndMs = min(
            ceil(totalDurationMs).toInt(),
            effectiveStartMs + keptDurationMs.roundToInt()
        )

        // 5. Peak normalization (matching a7c_sound_studio.html: targetPeakDb = -1.0 dB, silent audio untouched)
        var peak = 0f
        for (v in working) {
            val a = abs(v)
            if (a > peak) peak = a
        }
        val appliedGainLinear = if (config.targetPeakDb != null && peak > 0f) {
            val targetLinear = 10.0.pow(config.targetPeakDb / 20.0)
            val gain = targetLinear / peak.toDouble()
            for (i in working.indices) {
                working[i] = (working[i].toDouble() * gain).toFloat()
            }
            gain
        } else {
            1.0
        }

        // 6. Linear tail fade-out to prevent end-of-buffer click/pop (matching a7c_sound_studio.html)
        if (config.fadeOutMs > 0 && working.isNotEmpty()) {
            val fadeSamples = min(
                working.size,
                max(0, ((config.outputSampleRate.toLong() * config.fadeOutMs) / 1000L).toInt())
            )
            if (fadeSamples > 0) {
                val startFade = working.size - fadeSamples
                for (i in 0 until fadeSamples) {
                    val scale = 1.0 - (i + 1).toDouble() / fadeSamples.toDouble()
                    working[startFade + i] = (working[startFade + i].toDouble() * scale).toFloat()
                }
            }
        }

        // 7. Sony SDS ADPCM frame encoding with optional 512-byte sector-boundary avoidance
        val rawFrames = (working.size + SAMPLES_PER_FRAME - 1) / SAMPLES_PER_FRAME
        val padded512 = config.avoid512Alignment && ((rawFrames * BLOCK_BYTES) % AVOID_512_MODULUS == 0)
        val bytes = encodeMonoFloatSdsFrames(working, avoid512Alignment = config.avoid512Alignment)
        val totalOutFrames = bytes.size / BLOCK_BYTES
        val encodedSamples = totalOutFrames * SAMPLES_PER_FRAME
        val outDurationMs = (encodedSamples * 1000.0) / config.outputSampleRate

        return ShutterSoundEncodeResult(
            bytes = bytes,
            sampleRate = config.outputSampleRate,
            frameCount = totalOutFrames,
            audioSampleCount = working.size,
            encodedSampleCount = encodedSamples,
            durationMs = outDurationMs,
            effectiveStartMs = effectiveStartMs,
            effectiveEndMs = effectiveEndMs,
            leadingSilenceTrimmedMs = trimOffsetMs,
            wasTruncated = wasTruncated,
            paddedFor512Alignment = padded512,
            appliedGainLinear = appliedGainLinear,
            peakBeforeNormalize = peak
        )
    }

    /**
     * Mixes interleaved signed 16-bit PCM into normalized mono `FloatArray` in `[-1.0, 1.0]`.
     * Averages across channels so multi-channel summation can never clip.
     */
    fun mixToMono(samples: ShortArray, channelCount: Int): FloatArray {
        require(channelCount >= 1) { "channelCount must be >= 1, got $channelCount" }
        val frameCount = samples.size / channelCount
        val out = FloatArray(frameCount)
        if (channelCount == 1) {
            for (i in 0 until frameCount) {
                out[i] = (samples[i].toDouble() / 32768.0).toFloat()
            }
        } else {
            val invScale = 1.0 / (32768.0 * channelCount.toDouble())
            for (frame in 0 until frameCount) {
                val base = frame * channelCount
                var sum = 0.0
                for (ch in 0 until channelCount) {
                    sum += samples[base + ch].toDouble()
                }
                out[frame] = (sum * invScale).toFloat()
            }
        }
        return out
    }

    /**
     * Detects leading silence end offset in milliseconds, matching `a7c_sound_studio.html`:
     * finds the first sample strictly exceeding `10^(thresholdDb / 20)` and subtracts `preRollMs`.
     * Returns `0` if the entire signal is at or below the threshold.
     */
    fun detectOnsetMs(
        mono: FloatArray,
        sampleRate: Int,
        thresholdDb: Double = DEFAULT_ONSET_THRESHOLD_DB,
        preRollMs: Int = DEFAULT_ONSET_PRE_ROLL_MS
    ): Int {
        require(sampleRate > 0) { "sampleRate must be > 0, got $sampleRate" }
        val threshold = 10.0.pow(thresholdDb / 20.0)
        for (i in mono.indices) {
            if (abs(mono[i].toDouble()) > threshold) {
                val onsetMs = floor((i.toDouble() * 1000.0) / sampleRate.toDouble()).toInt()
                return max(0, onsetMs - preRollMs.coerceAtLeast(0))
            }
        }
        return 0
    }

    /**
     * High-quality band-limited mono resampler using a Blackman-windowed sinc FIR kernel.
     * - Exact copy when `srcRate == dstRate` (zero filter coloration).
     * - On downsampling, places the low-pass cutoff at `0.92 * (dstRate / 2)` to suppress aliasing
     *   by > 65 dB instead of point-dropping.
     * - Normalizes kernel weights per sample so DC gain stays exact at buffer boundaries.
     */
    fun resampleMono(
        input: FloatArray,
        srcRate: Int,
        dstRate: Int,
        maxOutputSamples: Int = Int.MAX_VALUE
    ): FloatArray {
        require(srcRate > 0) { "srcRate must be > 0, got $srcRate" }
        require(dstRate > 0) { "dstRate must be > 0, got $dstRate" }
        require(maxOutputSamples > 0) { "maxOutputSamples must be > 0, got $maxOutputSamples" }
        if (input.isEmpty()) return FloatArray(0)
        if (srcRate == dstRate) return input.copyOf(min(input.size, maxOutputSamples))

        val fullOutLen = max(1, ((input.size.toDouble() / srcRate.toDouble()) * dstRate.toDouble()).roundToInt())
        val outLen = min(fullOutLen, maxOutputSamples)
        val out = FloatArray(outLen)

        val ratio = dstRate.toDouble() / srcRate.toDouble()
        val cutoff = min(1.0, ratio) * SINC_CUTOFF_SCALE
        val halfRadius = ceil(SINC_HALF_ZERO_CROSSINGS.toDouble() / cutoff).toInt().coerceAtLeast(4)
        val halfRadiusD = halfRadius.toDouble()
        val invRatio = srcRate.toDouble() / dstRate.toDouble()
        val lastIdx = input.size - 1

        for (n in 0 until outLen) {
            val srcPos = n.toDouble() * invRatio
            val kStart = max(0, floor(srcPos - halfRadiusD).toInt())
            val kEnd = min(lastIdx, ceil(srcPos + halfRadiusD).toInt())

            var acc = 0.0
            var weightSum = 0.0
            for (k in kStart..kEnd) {
                val dist = srcPos - k.toDouble()
                val normDist = abs(dist) / halfRadiusD
                if (normDist >= 1.0) continue

                // Blackman window: w(u) = 0.42 + 0.5 * cos(pi * u) + 0.08 * cos(2 * pi * u), u in [0, 1]
                val piU = PI * normDist
                val window = 0.42 + 0.5 * cos(piU) + 0.08 * cos(2.0 * piU)

                // Low-pass sinc kernel: cutoff * sinc(cutoff * dist)
                val x = cutoff * dist
                val sinc = if (abs(x) < 1e-12) 1.0 else sin(PI * x) / (PI * x)
                val weight = cutoff * sinc * window

                acc += input[k].toDouble() * weight
                weightSum += weight
            }

            val sample = if (abs(weightSum) > 1e-12) acc / weightSum else 0.0
            out[n] = sample.toFloat()
        }
        return out
    }

    /**
     * Bit-exact port of `encodeSonySds(floatSamples, avoid512)` from `a7c_sound_studio.html`.
     * Encodes normalized float samples (expected in `[-1.0, 1.0]`, clamped to `[-32767, 32767]`)
     * into 32-byte Sony SDS ADPCM frames via exhaustive optimal `(mode, sh)` search per frame.
     */
    fun encodeMonoFloatSdsFrames(
        floatSamples: FloatArray,
        avoid512Alignment: Boolean = true
    ): ByteArray {
        require(floatSamples.isNotEmpty()) { "floatSamples must not be empty" }
        val nFrames = (floatSamples.size + SAMPLES_PER_FRAME - 1) / SAMPLES_PER_FRAME
        val totalSamples = nFrames * SAMPLES_PER_FRAME
        val pcm16 = ShortArray(totalSamples)
        for (i in floatSamples.indices) {
            val scaled = floatSamples[i].toDouble() * 32767.0
            val rounded = if (scaled.isFinite()) floor(scaled + 0.5).toInt() else 0
            pcm16[i] = rounded.coerceIn(-32767, 32767).toShort()
        }
        return encodePcm16SdsFrames(pcm16, avoid512Alignment = avoid512Alignment)
    }

    /**
     * Encodes mono signed 16-bit PCM directly into 32-byte Sony SDS ADPCM frames.
     * Input shorter than a multiple of 31 samples is zero-padded to the frame boundary.
     */
    fun encodePcm16SdsFrames(
        pcm16Input: ShortArray,
        avoid512Alignment: Boolean = true
    ): ByteArray {
        require(pcm16Input.isNotEmpty()) { "pcm16Input must not be empty" }
        val nFrames = (pcm16Input.size + SAMPLES_PER_FRAME - 1) / SAMPLES_PER_FRAME
        val totalSamples = nFrames * SAMPLES_PER_FRAME
        val pcm16 = if (pcm16Input.size == totalSamples) {
            pcm16Input
        } else {
            pcm16Input.copyOf(totalSamples)
        }

        val needExtraPad = avoid512Alignment && ((nFrames * BLOCK_BYTES) % AVOID_512_MODULUS == 0)
        val out = ByteArray((nFrames + if (needExtraPad) 1 else 0) * BLOCK_BYTES)

        var prev = 0
        val cand = ByteArray(BLOCK_BYTES)
        val best = ByteArray(BLOCK_BYTES)

        for (f in 0 until nFrames) {
            val base = f * SAMPLES_PER_FRAME
            var allZero = (prev == 0)
            if (allZero) {
                for (j in 0 until SAMPLES_PER_FRAME) {
                    if (pcm16[base + j].toInt() != 0) {
                        allZero = false
                        break
                    }
                }
            }
            if (allZero) continue

            var bestErr = Long.MAX_VALUE
            var bestPrev = prev

            for (mode in 0..1) {
                for (sh in 0..8) {
                    var p = prev
                    var err = 0L
                    cand[0] = ((mode shl 4) or sh).toByte()
                    val half = if (sh > 0) (1 shl (sh - 1)) else 0

                    for (j in 0 until SAMPLES_PER_FRAME) {
                        val target = pcm16[base + j].toInt()
                        val pred = if (mode == 0) 0 else (p * 15) / 16
                        val diff = target - pred
                        var q = if (sh == 0) {
                            diff
                        } else if (diff >= 0) {
                            (diff + half) shr sh
                        } else {
                            -((-diff + half) shr sh)
                        }
                        if (q < -128) q = -128 else if (q > 127) q = 127

                        var rec = pred + (q shl sh)
                        if (rec < -32768) rec = -32768 else if (rec > 32767) rec = 32767

                        val d = (target - rec).toLong()
                        err += d * d
                        cand[1 + j] = (q and 0xFF).toByte()
                        p = rec
                    }

                    if (err < bestErr) {
                        bestErr = err
                        bestPrev = p
                        System.arraycopy(cand, 0, best, 0, BLOCK_BYTES)
                    }
                }
            }

            System.arraycopy(best, 0, out, f * BLOCK_BYTES, BLOCK_BYTES)
            prev = bestPrev
        }

        return out
    }

    /**
     * Reverse-decodes Sony SDS ADPCM `.bin` bytes into signed 16-bit mono PCM for local playback
     * preview (`AudioTrack` in Step 3B) and round-trip verification.
     */
    fun decodeToPcm16(
        binBytes: ByteArray,
        sampleRate: Int = DEFAULT_SAMPLE_RATE,
        enforceMaxBytes: Boolean = true
    ): ShutterSoundDecodeResult {
        require(sampleRate > 0) { "sampleRate must be > 0, got $sampleRate" }
        require(binBytes.isNotEmpty()) { "Sound .bin payload must not be empty" }
        require(binBytes.size % BLOCK_BYTES == 0) {
            "Sound .bin size (${binBytes.size}) must be a multiple of $BLOCK_BYTES bytes"
        }
        if (enforceMaxBytes) {
            require(binBytes.size <= MAX_BYTES) {
                "Sound .bin size (${binBytes.size}) exceeds camera hard limit ($MAX_BYTES bytes)"
            }
        }

        val frames = binBytes.size / BLOCK_BYTES
        val out = ShortArray(frames * SAMPLES_PER_FRAME)
        var prev = 0
        var idx = 0

        for (f in 0 until frames) {
            val off = f * BLOCK_BYTES
            val hdr = binBytes[off].toInt() and 0xFF
            val mode = (hdr ushr 4) and 0x0F
            val sh = hdr and 0x0F
            for (j in 1 until BLOCK_BYTES) {
                val q = binBytes[off + j].toInt() // sign-extended int8 (-128..127)
                val pred = if (mode == 0) 0 else (prev * 15) / 16
                val rec = (pred + (q shl sh)).coerceIn(-32768, 32767)
                out[idx++] = rec.toShort()
                prev = rec
            }
        }

        val durationMs = (out.size * 1000.0) / sampleRate.toDouble()
        return ShutterSoundDecodeResult(
            pcm16 = out,
            sampleRate = sampleRate,
            frameCount = frames,
            durationMs = durationMs
        )
    }

    /**
     * Reverse-decodes Sony SDS ADPCM `.bin` bytes into normalized mono floats (`rec / 32768.0f`),
     * matching `decodeSonySds` in `a7c_sound_studio.html`.
     */
    fun decodeToFloat(
        binBytes: ByteArray,
        enforceMaxBytes: Boolean = true
    ): FloatArray {
        val decoded = decodeToPcm16(binBytes, DEFAULT_SAMPLE_RATE, enforceMaxBytes)
        return FloatArray(decoded.pcm16.size) { i ->
            (decoded.pcm16[i].toDouble() / 32768.0).toFloat()
        }
    }

    /**
     * Sanitizes any arbitrary source audio filename (e.g. `"Leica M6 (快门).mp3"`) into a clean
     * camera-safe ASCII `SD:/SOUNDS/<name>.bin` filename, matching `a7c_sound_studio.html`'s
     * `sanitizeStem` rules (`[A-Za-z0-9_-]`, max 20-char stem, optional slot prefix like `"01_"`).
     */
    fun sanitizeSoundFileName(
        rawSourceName: String?,
        slotPrefix: String = ""
    ): String {
        val base = rawSourceName
            ?.trim()
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            .orEmpty()
        val withoutExt = STRIP_EXTENSION_REGEX.replace(base, "")
        val cleanedStem = NON_ASCII_STEM_REGEX.replace(withoutExt, "_")
            .trim('_')
            .ifEmpty { DEFAULT_FILENAME_STEM }
            .take(MAX_SANITIZED_STEM_LENGTH)

        val cleanedPrefix = NON_ASCII_STEM_REGEX.replace(slotPrefix.trim(), "_")
            .trimStart('_')
            .take(8)

        return "$cleanedPrefix$cleanedStem$SOUND_FILE_EXTENSION"
    }

    /**
     * Strictly validates and normalizes a user-edited `SD:/SOUNDS/` output filename:
     * - Auto-appends `.bin` if omitted, or unifies `.BIN`/`.Bin` to lowercase `.bin`.
     * - Rejects empty/blank names, path traversal (`..`, `/`, `\`), FAT-illegal chars,
     *   whitespace, dots in the stem, non-ASCII characters (for α7C OSD compatibility),
     *   and names exceeding [MAX_SOUND_FILENAME_LENGTH].
     */
    fun validateAndNormalizeSoundFileName(rawInput: String): Result<String> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Sound filename must not be empty"))
        }
        val stem = if (trimmed.lowercase().endsWith(SOUND_FILE_EXTENSION)) {
            trimmed.dropLast(SOUND_FILE_EXTENSION.length)
        } else {
            trimmed
        }
        if (stem.isEmpty()) {
            return Result.failure(IllegalArgumentException("Sound filename stem must not be empty"))
        }
        if (!VALID_SOUND_STEM_REGEX.matches(stem)) {
            return Result.failure(
                IllegalArgumentException(
                    "Sound filename must contain only ASCII letters, digits, '_' or '-' (got: $trimmed)"
                )
            )
        }
        val normalized = "$stem$SOUND_FILE_EXTENSION"
        if (normalized.length > MAX_SOUND_FILENAME_LENGTH) {
            return Result.failure(
                IllegalArgumentException(
                    "Sound filename exceeds $MAX_SOUND_FILENAME_LENGTH characters (got ${normalized.length})"
                )
            )
        }
        return Result.success(normalized)
    }
}
