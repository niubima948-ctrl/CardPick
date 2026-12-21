package com.cardpick.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class A7cShutterSoundCodecTest {

    companion object {
        private fun sha256Hex(bytes: ByteArray): String {
            return MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }
        }

        private fun hexToBytes(hex: String): ByteArray {
            require(hex.length % 2 == 0)
            return ByteArray(hex.length / 2) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }

        private fun makeStereoSineWithSilence(
            sampleRate: Int,
            silenceMs: Int,
            toneMs: Int,
            freqHz: Double = 1000.0,
            leftAmp: Double = 0.70,
            rightAmp: Double = 0.50
        ): ShortArray {
            val silenceFrames = (sampleRate * silenceMs) / 1000
            val toneFrames = (sampleRate * toneMs) / 1000
            val totalFrames = silenceFrames + toneFrames
            val pcm = ShortArray(totalFrames * 2)
            for (i in 0 until toneFrames) {
                val s = sin(2.0 * PI * freqHz * i.toDouble() / sampleRate.toDouble())
                val l = (s * leftAmp * 32767.0).roundToInt().coerceIn(-32768, 32767)
                val r = (s * rightAmp * 32767.0).roundToInt().coerceIn(-32768, 32767)
                val idx = (silenceFrames + i) * 2
                pcm[idx] = l.toShort()
                pcm[idx + 1] = r.toShort()
            }
            return pcm
        }

        private fun makeMonoSine(
            sampleRate: Int,
            durationMs: Int,
            freqHz: Double,
            amplitude: Double = 0.8
        ): ShortArray {
            val frames = (sampleRate * durationMs) / 1000
            return ShortArray(frames) { i ->
                val s = sin(2.0 * PI * freqHz * i.toDouble() / sampleRate.toDouble())
                (s * amplitude * 32767.0).roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }

        private fun computeSnrDb(reference: FloatArray, actual: FloatArray, count: Int): Double {
            var sigPow = 0.0
            var errPow = 0.0
            for (i in 0 until count) {
                val r = reference[i].toDouble()
                val e = r - actual[i].toDouble()
                sigPow += r * r
                errPow += e * e
            }
            if (errPow == 0.0) return Double.POSITIVE_INFINITY
            return 10.0 * log10(sigPow / errPow)
        }
    }

    @Test
    fun protocolConstants_matchA7cPluginProtocol() {
        assertEquals(A7cPluginProtocol.SOUND_FRAME_BYTES, A7cShutterSoundCodec.BLOCK_BYTES)
        assertEquals(A7cPluginProtocol.MAX_SOUND_BYTES, A7cShutterSoundCodec.MAX_BYTES)
        assertEquals(32, A7cShutterSoundCodec.BLOCK_BYTES)
        assertEquals(31, A7cShutterSoundCodec.SAMPLES_PER_FRAME)
        assertEquals(920, A7cShutterSoundCodec.MAX_FRAMES)
        assertEquals(28_520, A7cShutterSoundCodec.MAX_SAMPLES)
    }

    @Test
    fun goldenMatch_authorHtmlVec93_bitExactBytesAndDecode() {
        // Generated directly from waisiwei17/sony-a7c-open-plugin
        // release/v0.3-sd-boot/a7c_sound_studio.html @ 95303bcb99a60547490505a40faf3dcfb2942a50
        val expectedHex =
            "160076766c5d462b0deed0b6a092898b93a4b9d5f312304a606f76756d5d462b" +
                "160deed0b6a0918a8b93a3bad5f312304a606f76756d5d462b0deed0b6a0918a" +
                "168b93a3bad5f312304a606f76756d5d462b0deed0b6a0918a8b93a3bad5f312"
        val expectedSha = "bc6b2b182cc3e712e37acf992ee54b05219c2e8ac9bc542ad621ff1d129cee0d"
        val expectedDecFirst8 = shortArrayOf(0, 7552, 14632, 20629, 25291, 28190, 29180, 28188)

        val vec = FloatArray(93) { i ->
            (sin(2.0 * PI * 1000.0 * i / 24000.0) * 0.8912509).toFloat()
        }
        val encoded = A7cShutterSoundCodec.encodeMonoFloatSdsFrames(vec, avoid512Alignment = true)
        assertEquals(96, encoded.size)
        assertEquals(expectedSha, sha256Hex(encoded))
        assertArrayEquals(hexToBytes(expectedHex), encoded)
        assertTrue(A7cPluginProtocol.validateSoundBinContent(encoded, "golden.bin").isSuccess)

        val decoded = A7cShutterSoundCodec.decodeToPcm16(encoded)
        assertEquals(93, decoded.pcm16.size)
        assertArrayEquals(expectedDecFirst8, decoded.pcm16.copyOf(8))
    }

    @Test
    fun goldenMatch_authorHtml512ByteBoundaryPadding_bitExact() {
        val vec512 = FloatArray(16 * 31) { i ->
            (sin(2.0 * PI * 1000.0 * i / 24000.0) * 0.8).toFloat()
        }

        val padded = A7cShutterSoundCodec.encodeMonoFloatSdsFrames(vec512, avoid512Alignment = true)
        assertEquals(544, padded.size)
        assertEquals(
            "2edd1411f590de17a83c6e5f34a825b955043dce6b748702b238bc4e7243ae24",
            sha256Hex(padded)
        )
        // Extra 17th frame must be all zeros (mode=0, sh=0, 31 zero residuals)
        assertTrue(padded.copyOfRange(512, 544).all { it == 0.toByte() })

        val unpadded = A7cShutterSoundCodec.encodeMonoFloatSdsFrames(vec512, avoid512Alignment = false)
        assertEquals(512, unpadded.size)
        assertEquals(
            "f97f5b198bc2542c02f252f4c664a57028df0940ee11447a074d6fc62066d041",
            sha256Hex(unpadded)
        )
    }

    @Test
    fun goldenMatch_authorHtmlFullPipeline24kStereoWithSilence_bitExact() {
        val pcm24 = makeStereoSineWithSilence(sampleRate = 24_000, silenceMs = 100, toneMs = 300, freqHz = 1000.0)
        val result = A7cShutterSoundCodec.encode(
            input = PcmAudioInput(samples = pcm24, sampleRate = 24_000, channelCount = 2),
            config = ShutterSoundEncodeConfig(
                outputSampleRate = 24_000,
                trimLeadingSilence = true,
                targetPeakDb = -1.0,
                fadeOutMs = 5,
                avoid512Alignment = true
            )
        )
        assertEquals(96, result.effectiveStartMs)
        assertEquals(96, result.leadingSilenceTrimmedMs)
        assertEquals(7552, result.byteCount)
        assertEquals(236, result.frameCount)
        assertFalse(result.wasTruncated)
        assertEquals(
            "82dca0c3d791c7a0af3160de6789ede5730d87833a146b60762209c3a0b120f8",
            sha256Hex(result.bytes)
        )
        assertTrue(A7cPluginProtocol.validateSoundBinContent(result.bytes, "01_cal.bin").isSuccess)
    }

    @Test
    fun encode_48kStereo1kHzWithLeadingSilence_highFidelityAndMatchesSpec() {
        val pcm48 = makeStereoSineWithSilence(sampleRate = 48_000, silenceMs = 100, toneMs = 300, freqHz = 1000.0)
        val result = A7cShutterSoundCodec.encode(
            input = PcmAudioInput(samples = pcm48, sampleRate = 48_000, channelCount = 2),
            config = ShutterSoundEncodeConfig(
                outputSampleRate = 24_000,
                trimLeadingSilence = true,
                targetPeakDb = -1.0,
                fadeOutMs = 5,
                avoid512Alignment = true
            )
        )

        assertEquals(96, result.effectiveStartMs)
        assertEquals(96, result.leadingSilenceTrimmedMs)
        assertEquals(7552, result.byteCount)
        assertEquals(236, result.frameCount)
        assertFalse(result.wasTruncated)
        assertTrue(result.byteCount % 512 != 0)
        assertTrue(A7cPluginProtocol.validateSoundBinContent(result.bytes, "01_test.bin").isSuccess)

        // Verify decoded 1 kHz tone fidelity in the steady-state region (skipping 4ms pre-roll and 5ms fade-out)
        val decoded = A7cShutterSoundCodec.decodeToFloat(result.bytes)
        val preRollSamples = (4 * 24_000) / 1000 // 96 samples
        val steadyStart = preRollSamples + 240
        val steadyEnd = result.audioSampleCount - 240
        val targetAmp = Math.pow(10.0, -1.0 / 20.0).toFloat()
        val refSteady = FloatArray(steadyEnd - steadyStart) { idx ->
            val toneIdx = steadyStart + idx - preRollSamples
            (sin(2.0 * PI * 1000.0 * toneIdx.toDouble() / 24_000.0) * targetAmp).toFloat()
        }
        val actualSteady = decoded.copyOfRange(steadyStart, steadyEnd)
        val snrDb = computeSnrDb(refSteady, actualSteady, refSteady.size)
        assertTrue("Expected steady-state 1kHz SNR > 45 dB, got $snrDb dB", snrDb > 45.0)

        // Tail sample must be faded near zero
        assertTrue(abs(decoded[result.audioSampleCount - 1]) < 0.02f)
    }

    @Test
    fun encode_supportsCommonSampleRatesMonoAndStereo() {
        val rates = listOf(48_000, 44_100, 24_000, 16_000, 8_000)
        for (rate in rates) {
            for (channels in listOf(1, 2)) {
                val samples = if (channels == 1) {
                    makeMonoSine(rate, durationMs = 250, freqHz = 800.0, amplitude = 0.6)
                } else {
                    makeStereoSineWithSilence(rate, silenceMs = 0, toneMs = 250, freqHz = 800.0)
                }
                val res = A7cShutterSoundCodec.encode(
                    input = PcmAudioInput(samples, rate, channels),
                    config = ShutterSoundEncodeConfig(trimLeadingSilence = false)
                )
                assertEquals(24_000, res.sampleRate)
                assertEquals(0, res.byteCount % A7cShutterSoundCodec.BLOCK_BYTES)
                assertTrue(res.byteCount in 32..A7cShutterSoundCodec.MAX_BYTES)
                assertTrue(res.byteCount % 512 != 0)
                assertTrue(
                    "Invalid .bin for rate=$rate ch=$channels",
                    A7cPluginProtocol.validateSoundBinContent(res.bytes, "r_${rate}_c_$channels.bin").isSuccess
                )
                // Expected duration ~250ms (+ padding to 31-sample frame / 512 guard)
                assertTrue(
                    "Unexpected duration ${res.durationMs}ms for rate=$rate ch=$channels",
                    res.durationMs in 245.0..260.0
                )
            }
        }
    }

    @Test
    fun resampleMono_downsamplingSuppressesAliasingAboveNyquist() {
        // 18 kHz sine @ 48 kHz is above the 12 kHz Nyquist of 24 kHz.
        // Naive point-dropping would alias it to 6 kHz at 0 dB (RMS ~0.707).
        // Windowed-sinc low-pass filter must crush it below -55 dB (RMS < 0.0015).
        val srcRate = 48_000
        val dstRate = 24_000
        val n = srcRate / 4 // 250 ms
        val highFreq = FloatArray(n) { i ->
            sin(2.0 * PI * 18_000.0 * i.toDouble() / srcRate.toDouble()).toFloat()
        }

        val resampled = A7cShutterSoundCodec.resampleMono(highFreq, srcRate, dstRate)
        // Measure interior RMS (skip 200 edge samples for filter transient)
        var sumSq = 0.0
        val start = 200
        val end = resampled.size - 200
        for (i in start until end) {
            val v = resampled[i].toDouble()
            sumSq += v * v
        }
        val rms = sqrt(sumSq / (end - start))
        val attenuationDb = 20.0 * log10(rms / (1.0 / sqrt(2.0)))
        assertTrue(
            "Expected aliasing attenuation < -55 dB, got $attenuationDb dB (rms=$rms)",
            attenuationDb < -55.0
        )
    }

    @Test
    fun mixToMono_multiChannelFullScaleNeverClips() {
        val fullScaleQuad = ShortArray(4 * 100) { Short.MAX_VALUE }
        val monoPos = A7cShutterSoundCodec.mixToMono(fullScaleQuad, channelCount = 4)
        assertEquals(100, monoPos.size)
        assertTrue(monoPos.all { it in 0.999f..1.0f })

        val fullScaleMin = ShortArray(2 * 100) { Short.MIN_VALUE }
        val monoNeg = A7cShutterSoundCodec.mixToMono(fullScaleMin, channelCount = 2)
        assertTrue(monoNeg.all { it == -1.0f })
    }

    @Test
    fun slicing_respectsStartEndAndProtectsOutOfRangeBounds() {
        val pcm = makeMonoSine(sampleRate = 24_000, durationMs = 500, freqHz = 1000.0)
        val input = PcmAudioInput(pcm, 24_000, 1)

        // Exact sub-range [100ms, 300ms] -> 200ms audio
        val sub = A7cShutterSoundCodec.encode(
            input,
            ShutterSoundEncodeConfig(startMs = 100, endMs = 300, trimLeadingSilence = false)
        )
        assertEquals(100, sub.effectiveStartMs)
        assertEquals(4800, sub.audioSampleCount)
        assertEquals(300, sub.effectiveEndMs)

        // Negative start and huge end clamped cleanly without exception
        val clamped = A7cShutterSoundCodec.encode(
            input,
            ShutterSoundEncodeConfig(startMs = -200, endMs = 99_999, trimLeadingSilence = false)
        )
        assertEquals(0, clamped.effectiveStartMs)
        assertEquals(12_000, clamped.audioSampleCount)

        // startMs beyond audio duration clamps safely to last sample
        val beyondStart = A7cShutterSoundCodec.encode(
            input,
            ShutterSoundEncodeConfig(startMs = 9_999, endMs = null, trimLeadingSilence = false)
        )
        assertEquals(1, beyondStart.audioSampleCount)
        assertEquals(32, beyondStart.byteCount)

        // endMs < startMs must fail fast
        val invalidRange = runCatching {
            A7cShutterSoundCodec.encode(input, ShutterSoundEncodeConfig(startMs = 300, endMs = 100))
        }
        assertTrue(invalidRange.isFailure)
    }

    @Test
    fun leadingSilenceTrim_handlesAllSilenceAndUltraShortAudioSafely() {
        // 1. All-silence input: no crash, no NaN, valid silent .bin
        val pureSilence = ShortArray(24_000 / 5) // 200 ms of zeros
        val silentRes = A7cShutterSoundCodec.encode(
            PcmAudioInput(pureSilence, 24_000, 1),
            ShutterSoundEncodeConfig(trimLeadingSilence = true)
        )
        assertEquals(0, silentRes.leadingSilenceTrimmedMs)
        assertEquals(1.0, silentRes.appliedGainLinear, 1e-9)
        assertEquals(0f, silentRes.peakBeforeNormalize, 0f)
        assertTrue(silentRes.bytes.all { it == 0.toByte() })
        assertTrue(A7cPluginProtocol.validateSoundBinContent(silentRes.bytes, "silence.bin").isSuccess)

        // 2. Ultra-short 25ms clip (10ms silence + 15ms tone): safety guard (< 40ms) keeps whole clip
        val shortPcm = ShortArray((24_000 * 25) / 1000)
        val silenceSamples = (24_000 * 10) / 1000
        for (i in silenceSamples until shortPcm.size) {
            shortPcm[i] = (sin(2.0 * PI * 1000.0 * i / 24_000.0) * 20_000).roundToInt().toShort()
        }
        val shortRes = A7cShutterSoundCodec.encode(
            PcmAudioInput(shortPcm, 24_000, 1),
            ShutterSoundEncodeConfig(trimLeadingSilence = true)
        )
        assertEquals(0, shortRes.leadingSilenceTrimmedMs)
        assertEquals(shortPcm.size, shortRes.audioSampleCount)

        // 3. Very late transient (500ms silence + 15ms click at end): guard prevents collapsing to < 40ms
        val lateClick = ShortArray((24_000 * 515) / 1000)
        val clickStart = (24_000 * 500) / 1000
        for (i in clickStart until lateClick.size) {
            lateClick[i] = 24_000.toShort()
        }
        val lateRes = A7cShutterSoundCodec.encode(
            PcmAudioInput(lateClick, 24_000, 1),
            ShutterSoundEncodeConfig(trimLeadingSilence = true)
        )
        assertEquals(0, lateRes.leadingSilenceTrimmedMs)
        assertEquals(lateClick.size, lateRes.audioSampleCount)
    }

    @Test
    fun overLengthInput_truncatesToCameraHardLimitAndFadesTail() {
        // 3 seconds @ 48 kHz stereo -> must cap at MAX_SAMPLES (28,520) / MAX_BYTES (29,440)
        val longPcm = makeStereoSineWithSilence(sampleRate = 48_000, silenceMs = 0, toneMs = 3000, freqHz = 1000.0)
        val res = A7cShutterSoundCodec.encode(
            PcmAudioInput(longPcm, 48_000, 2),
            ShutterSoundEncodeConfig(trimLeadingSilence = false, fadeOutMs = 5, avoid512Alignment = true)
        )
        assertTrue(res.wasTruncated)
        assertEquals(A7cShutterSoundCodec.MAX_SAMPLES, res.audioSampleCount)
        assertEquals(A7cShutterSoundCodec.MAX_FRAMES, res.frameCount)
        assertEquals(A7cShutterSoundCodec.MAX_BYTES, res.byteCount)
        assertFalse(res.paddedFor512Alignment) // 29,440 % 512 == 256 != 0
        assertTrue(A7cPluginProtocol.validateSoundBinContent(res.bytes, "long.bin").isSuccess)

        // Tail must fade smoothly to near zero even after truncation
        val decoded = A7cShutterSoundCodec.decodeToPcm16(res.bytes)
        assertEquals(A7cShutterSoundCodec.MAX_SAMPLES, decoded.pcm16.size)
        assertTrue(abs(decoded.pcm16.last().toInt()) < 512)
    }

    @Test
    fun avoid512At912Frames_neverExceedsMaxSoundBytes() {
        // 912 frames = 29,184 B = 57 * 512 B -> avoid512 appends 1 zero frame -> 913 frames = 29,216 B <= 29,440 B
        val samples912 = ShortArray(912 * A7cShutterSoundCodec.SAMPLES_PER_FRAME) { i ->
            (sin(2.0 * PI * 1000.0 * i / 24_000.0) * 16_000).roundToInt().toShort()
        }
        val res = A7cShutterSoundCodec.encode(
            PcmAudioInput(samples912, 24_000, 1),
            ShutterSoundEncodeConfig(trimLeadingSilence = false, avoid512Alignment = true)
        )
        assertFalse(res.wasTruncated)
        assertTrue(res.paddedFor512Alignment)
        assertEquals(913, res.frameCount)
        assertEquals(29_216, res.byteCount)
        assertTrue(res.byteCount <= A7cShutterSoundCodec.MAX_BYTES)
        assertTrue(res.byteCount % 512 != 0)
        assertTrue(A7cPluginProtocol.validateSoundBinContent(res.bytes, "pad912.bin").isSuccess)
    }

    @Test
    fun roundTrip_shutterTransientEnvelope_preservesWaveformAndRejectsCorruptBin() {
        // Synthetic shutter-click-like damped multi-harmonic burst (180 ms @ 24 kHz)
        val n = (24_000 * 180) / 1000
        val rawFloat = FloatArray(n) { i ->
            val t = i.toDouble() / 24_000.0
            val env = exp(-t * 28.0)
            val sig = 0.65 * sin(2.0 * PI * 1400.0 * t) +
                0.25 * sin(2.0 * PI * 3200.0 * t) +
                0.10 * sin(2.0 * PI * 650.0 * t)
            (env * sig).toFloat()
        }
        val pcm16 = ShortArray(n) { i ->
            (rawFloat[i] * 28_000f).roundToInt().coerceIn(-32768, 32767).toShort()
        }

        val encoded = A7cShutterSoundCodec.encode(
            PcmAudioInput(pcm16, 24_000, 1),
            ShutterSoundEncodeConfig(
                trimLeadingSilence = false,
                targetPeakDb = null,
                fadeOutMs = 0,
                avoid512Alignment = false
            )
        )
        val decoded = A7cShutterSoundCodec.decodeToPcm16(encoded.bytes)
        assertEquals(encoded.frameCount, decoded.frameCount)
        assertEquals(encoded.encodedSampleCount, decoded.pcm16.size)

        val refNorm = FloatArray(n) { pcm16[it] / 32768.0f }
        val decNorm = FloatArray(n) { decoded.pcm16[it] / 32768.0f }
        val snrDb = computeSnrDb(refNorm, decNorm, n)
        assertTrue("Expected round-trip SNR > 40 dB, got $snrDb dB", snrDb > 40.0)

        // Decoder must reject empty, unaligned, and oversized payloads
        assertTrue(runCatching { A7cShutterSoundCodec.decodeToPcm16(ByteArray(0)) }.isFailure)
        assertTrue(runCatching { A7cShutterSoundCodec.decodeToPcm16(ByteArray(33)) }.isFailure)
        assertTrue(
            runCatching {
                A7cShutterSoundCodec.decodeToPcm16(ByteArray(A7cShutterSoundCodec.MAX_BYTES + 32))
            }.isFailure
        )
    }

    @Test
    fun fileNameSanitizationAndValidation_enforcesSoundsRules() {
        // Sanitization matches a7c_sound_studio.html sanitizeStem
        assertEquals(
            "01_Leica_M6.bin",
            A7cShutterSoundCodec.sanitizeSoundFileName("Leica M6 (快门).mp3", slotPrefix = "01_")
        )
        assertEquals(
            "shutter.bin",
            A7cShutterSoundCodec.sanitizeSoundFileName("   .wav")
        )
        assertEquals(
            "02_01234567890123456789.bin",
            A7cShutterSoundCodec.sanitizeSoundFileName("01234567890123456789012345.mp3", slotPrefix = "02_")
        )
        assertEquals(
            "click_fast.bin",
            A7cShutterSoundCodec.sanitizeSoundFileName("C:\\Users\\test\\click fast.flac")
        )

        // Strict validation: auto-append & unify lowercase .bin
        val ok1 = A7cShutterSoundCodec.validateAndNormalizeSoundFileName("01_leica_m6")
        assertEquals("01_leica_m6.bin", ok1.getOrNull())
        assertTrue(A7cPluginProtocol.validateBinImportFileName(ok1.getOrThrow()).isSuccess)

        val ok2 = A7cShutterSoundCodec.validateAndNormalizeSoundFileName("  SHUTTER-PRO.BIN  ")
        assertEquals("SHUTTER-PRO.bin", ok2.getOrNull())
        assertTrue(A7cPluginProtocol.validateBinImportFileName(ok2.getOrThrow()).isSuccess)

        // Reject empty, illegal FAT chars, path traversal, spaces, dots in stem, non-ASCII, too long
        val badNames = listOf(
            "",
            "   ",
            ".bin",
            ".BIN",
            "../evil.bin",
            "dir/sound.bin",
            "dir\\sound.bin",
            "bad:name.bin",
            "bad*name.bin",
            "bad?name.bin",
            "two words.bin",
            "foo.bar.bin",
            "徕卡快门.bin",
            "a".repeat(61) + ".bin"
        )
        for (bad in badNames) {
            assertTrue(
                "Expected '$bad' to be rejected",
                A7cShutterSoundCodec.validateAndNormalizeSoundFileName(bad).isFailure
            )
        }
    }
}
