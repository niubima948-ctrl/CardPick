package com.cardpick.app.data

import com.cardpick.app.ui.ShutterSoundStudioMath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class A7cShutterSoundStudioTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    // ── A7cAudioDecodeMath ───────────────────────────────────────────────────────────────

    @Test
    fun computeMaxDecodedSamples_enforces10sCeilingAndFrameAlignment() {
        assertEquals(960_000, A7cAudioDecodeMath.computeMaxDecodedSamples(48_000, 2))
        assertEquals(240_000, A7cAudioDecodeMath.computeMaxDecodedSamples(24_000, 1))
        assertEquals(882_000, A7cAudioDecodeMath.computeMaxDecodedSamples(44_100, 2))
        assertEquals(0, A7cAudioDecodeMath.computeMaxDecodedSamples(0, 2))
        assertEquals(0, A7cAudioDecodeMath.computeMaxDecodedSamples(48_000, 0))
        assertEquals(0, A7cAudioDecodeMath.computeMaxDecodedSamples(48_000, 2, maxDurationMs = -100L))

        // Absurdly large container metadata must still respect MAX_TOTAL_PCM_SAMPLES & frame alignment
        val capped = A7cAudioDecodeMath.computeMaxDecodedSamples(sampleRate = 1_000_000, channelCount = 6)
        assertTrue(capped <= A7cAudioDecodeMath.MAX_TOTAL_PCM_SAMPLES)
        assertEquals(0, capped % 6)
    }

    @Test
    fun floatSampleToPcm16_handlesBoundariesSpecialValuesAndMidScale() {
        assertEquals(0.toShort(), A7cAudioDecodeMath.floatSampleToPcm16(0f))
        assertEquals(0.toShort(), A7cAudioDecodeMath.floatSampleToPcm16(Float.NaN))
        assertEquals(Short.MAX_VALUE, A7cAudioDecodeMath.floatSampleToPcm16(1.0f))
        assertEquals(Short.MAX_VALUE, A7cAudioDecodeMath.floatSampleToPcm16(2.5f))
        assertEquals(Short.MAX_VALUE, A7cAudioDecodeMath.floatSampleToPcm16(Float.POSITIVE_INFINITY))
        assertEquals(Short.MIN_VALUE, A7cAudioDecodeMath.floatSampleToPcm16(-1.0f))
        assertEquals(Short.MIN_VALUE, A7cAudioDecodeMath.floatSampleToPcm16(-1.7f))
        assertEquals(Short.MIN_VALUE, A7cAudioDecodeMath.floatSampleToPcm16(Float.NEGATIVE_INFINITY))
        assertEquals(16_384.toShort(), A7cAudioDecodeMath.floatSampleToPcm16(0.5f))
        assertEquals((-16_384).toShort(), A7cAudioDecodeMath.floatSampleToPcm16(-0.5f))
    }

    @Test
    fun convertPcmBytesToShorts_converts16BitFloat8Bit24Bit32BitAndRespectsCap() {
        // 16-bit LE
        val pcm16Bytes = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putShort(0).putShort(1234).putShort(-5678).putShort(32767)
            .array()
        assertArrayEquals(
            shortArrayOf(0, 1234, -5678, 32767),
            A7cAudioDecodeMath.convertPcmBytesToShorts(
                pcm16Bytes, 0, pcm16Bytes.size, A7cAudioDecodeMath.PCM_ENCODING_16BIT, 10
            )
        )
        // Truncated by maxOutputShorts
        assertArrayEquals(
            shortArrayOf(0, 1234),
            A7cAudioDecodeMath.convertPcmBytesToShorts(
                pcm16Bytes, 0, pcm16Bytes.size, A7cAudioDecodeMath.PCM_ENCODING_16BIT, 2
            )
        )

        // 32-bit IEEE Float LE
        val floatBytes = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putFloat(-1.5f).putFloat(-0.5f).putFloat(Float.NaN).putFloat(1.0f)
            .array()
        assertArrayEquals(
            shortArrayOf(-32768, -16384, 0, 32767),
            A7cAudioDecodeMath.convertPcmBytesToShorts(
                floatBytes, 0, floatBytes.size, A7cAudioDecodeMath.PCM_ENCODING_FLOAT, 10
            )
        )

        // 8-bit unsigned
        val pcm8Bytes = byteArrayOf(0, 128.toByte(), 255.toByte())
        assertArrayEquals(
            shortArrayOf(-32768, 0, 32512),
            A7cAudioDecodeMath.convertPcmBytesToShorts(
                pcm8Bytes, 0, pcm8Bytes.size, A7cAudioDecodeMath.PCM_ENCODING_8BIT, 10
            )
        )

        // 24-bit packed LE: [0x00, 0x00, 0x40] -> 0x400000 >> 8 = 16384; [0x00, 0x00, 0xC0] -> -16384
        val pcm24Bytes = byteArrayOf(0x00, 0x00, 0x40, 0x00, 0x00, 0xC0.toByte())
        assertArrayEquals(
            shortArrayOf(16384, -16384),
            A7cAudioDecodeMath.convertPcmBytesToShorts(
                pcm24Bytes, 0, pcm24Bytes.size, A7cAudioDecodeMath.PCM_ENCODING_24BIT_PACKED, 10
            )
        )

        // 32-bit signed LE
        val pcm32Bytes = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x4000_0000)
            .putInt(-0x4000_0000)
            .array()
        assertArrayEquals(
            shortArrayOf(16384, -16384),
            A7cAudioDecodeMath.convertPcmBytesToShorts(
                pcm32Bytes, 0, pcm32Bytes.size, A7cAudioDecodeMath.PCM_ENCODING_32BIT, 10
            )
        )
    }

    @Test
    fun formatMimeBadge_mapsCommonAudioFormats() {
        assertEquals("MP3", A7cAudioDecodeMath.formatMimeBadge("audio/mpeg", "click.mp3"))
        assertEquals("M4A", A7cAudioDecodeMath.formatMimeBadge("audio/mp4a-latm", "shutter.m4a"))
        assertEquals("AAC", A7cAudioDecodeMath.formatMimeBadge("audio/mp4a-latm", "shutter.aac"))
        assertEquals("FLAC", A7cAudioDecodeMath.formatMimeBadge("audio/flac", "leica.flac"))
        assertEquals("OGG", A7cAudioDecodeMath.formatMimeBadge("audio/vorbis", "sfx.ogg"))
        assertEquals("OPUS", A7cAudioDecodeMath.formatMimeBadge("audio/opus", "sfx.opus"))
        assertEquals("WAV", A7cAudioDecodeMath.formatMimeBadge("audio/raw", "mech.wav"))
    }

    // ── PcmPreviewHelper ─────────────────────────────────────────────────────────────────

    @Test
    fun slicePcmForPreview_clampsBoundsAndDownmixesMultiChannel() {
        val sr = 1000
        val mono = PcmAudioInput(ShortArray(1000) { it.toShort() }, sampleRate = sr, channelCount = 1)
        val sliced = PcmPreviewHelper.slicePcmForPreview(mono, startMs = 200, endMs = 500)
        assertEquals(300, sliced.frameCount)
        assertEquals(200.toShort(), sliced.samples.first())
        assertEquals(499.toShort(), sliced.samples.last())

        // Inverted & out-of-range inputs are safely clamped
        val clamped = PcmPreviewHelper.slicePcmForPreview(mono, startMs = 1500, endMs = 200)
        assertEquals(1, clamped.frameCount)

        // 6-channel input is downmixed to mono for safe AudioTrack playback
        val sixCh = PcmAudioInput(ShortArray(60 * 6) { 10_000 }, sampleRate = sr, channelCount = 6)
        val downmixed = PcmPreviewHelper.slicePcmForPreview(sixCh, startMs = 0, endMs = 50)
        assertEquals(1, downmixed.channelCount)
        assertEquals(50, downmixed.frameCount)
        assertTrue(abs(downmixed.samples[0].toInt() - 10_000) <= 2)
    }

    @Test
    fun appendSilencePad_appendsZeroFrames() {
        val samples = shortArrayOf(100, -100, 200, -200)
        val padded = PcmPreviewHelper.appendSilencePad(samples, sampleRate = 1000, channelCount = 2, padMs = 40)
        assertEquals(4 + 40 * 2, padded.size)
        for (i in 4 until padded.size) {
            assertEquals(0.toShort(), padded[i])
        }
    }

    @Test
    fun computeStreamBufferSizeBytes_enforcesMinFloorDoubleMinBufAndFrameAlignment() {
        // Small minBufBytes floored to 8192
        assertEquals(8_192, PcmPreviewHelper.computeStreamBufferSizeBytes(minBufBytes = 1_024, channelCount = 1))
        assertEquals(8_192, PcmPreviewHelper.computeStreamBufferSizeBytes(minBufBytes = 0, channelCount = 2))
        assertEquals(8_192, PcmPreviewHelper.computeStreamBufferSizeBytes(minBufBytes = -512, channelCount = 2))
        // Large minBufBytes doubled and frame-aligned
        assertEquals(12_000, PcmPreviewHelper.computeStreamBufferSizeBytes(minBufBytes = 6_000, channelCount = 2))
        // Unaligned stereo: 4097 * 2 = 8194 -> rounded up to multiple of 4 (8196)
        val unalignedStereo = PcmPreviewHelper.computeStreamBufferSizeBytes(minBufBytes = 4_097, channelCount = 2)
        assertEquals(8_196, unalignedStereo)
        assertEquals(0, unalignedStereo % 4)
    }

    @Test
    fun resampleToMonoPcm16_resamples24kTo48kAndMixesStereoToMono() {
        // 24 kHz mono -> 48 kHz mono (~2x frames, signal preserved)
        val src24k = ShortArray(240) { i ->
            (sin(2.0 * PI * 1000.0 * i / 24_000.0) * 16_000).roundToInt().toShort()
        }
        val up = PcmPreviewHelper.resampleToMonoPcm16(
            PcmAudioInput(src24k, sampleRate = 24_000, channelCount = 1)
        )
        assertEquals(48_000, up.sampleRate)
        assertEquals(1, up.channelCount)
        assertTrue("Expected ~480 frames, got ${up.frameCount}", up.frameCount in 478..482)
        assertTrue(up.samples.maxOf { abs(it.toInt()) } > 10_000)

        // 44.1 kHz stereo -> 48 kHz mono
        val stereo44k = ShortArray(441 * 2) { 8_000 }
        val fallback = PcmPreviewHelper.resampleToMonoPcm16(
            PcmAudioInput(stereo44k, sampleRate = 44_100, channelCount = 2)
        )
        assertEquals(48_000, fallback.sampleRate)
        assertEquals(1, fallback.channelCount)
        assertEquals(480, fallback.frameCount)

        // Already 48 kHz mono -> unchanged identity
        val mono48k = PcmAudioInput(shortArrayOf(10, 20, -30), sampleRate = 48_000, channelCount = 1)
        val same = PcmPreviewHelper.resampleToMonoPcm16(mono48k)
        assertEquals(mono48k, same)
    }

    // ── ShutterSoundStudioMath ───────────────────────────────────────────────────────────

    @Test
    fun extractWaveformPeaks_handlesSilenceImpulseAndNormalization() {
        val silent = PcmAudioInput(ShortArray(2400), sampleRate = 24_000, channelCount = 1)
        val silentPeaks = ShutterSoundStudioMath.extractWaveformPeaks(silent, bucketCount = 32)
        assertEquals(32, silentPeaks.size)
        assertTrue(silentPeaks.all { it == 0f })

        val samples = ShortArray(1000)
        samples[500] = 16_384
        val impulse = PcmAudioInput(samples, sampleRate = 24_000, channelCount = 1)
        val normPeaks = ShutterSoundStudioMath.extractWaveformPeaks(impulse, bucketCount = 10, normalize = true)
        assertEquals(10, normPeaks.size)
        assertEquals(1.0f, normPeaks[5], 0.001f)
        assertEquals(0.0f, normPeaks[0], 0.001f)
    }

    @Test
    fun clampTrimRangeMs_enforcesMinSpanAndBounds() {
        assertEquals(0..40, ShutterSoundStudioMath.clampTrimRangeMs(-50, 10, totalDurationMs = 1000))
        assertEquals(960..1000, ShutterSoundStudioMath.clampTrimRangeMs(995, 1200, totalDurationMs = 1000))
        assertEquals(200..600, ShutterSoundStudioMath.clampTrimRangeMs(600, 200, totalDurationMs = 1000))
        assertEquals(0..25, ShutterSoundStudioMath.clampTrimRangeMs(0, 25, totalDurationMs = 25))
    }

    @Test
    fun computeDefaultTrimRangeMs_detectsOnsetAndCapsAtCameraLimit() {
        val sr = 24_000
        // 300 ms silence + 2000 ms sine wave = 2300 ms total
        val silenceFrames = (sr * 300) / 1000
        val toneFrames = (sr * 2000) / 1000
        val pcm = ShortArray(silenceFrames + toneFrames)
        for (i in 0 until toneFrames) {
            pcm[silenceFrames + i] = (sin(2.0 * PI * 1000.0 * i / sr) * 20_000).roundToInt().toShort()
        }
        val input = PcmAudioInput(pcm, sampleRate = sr, channelCount = 1)
        val range = ShutterSoundStudioMath.computeDefaultTrimRangeMs(input, trimLeadingSilence = true)
        assertTrue("Expected onset near 296ms, got ${range.first}", range.first in 290..302)
        assertEquals(ShutterSoundStudioMath.MAX_CAMERA_DURATION_MS, range.last - range.first)

        // Short audio selects entire clip
        val shortInput = PcmAudioInput(ShortArray(sr / 2), sampleRate = sr, channelCount = 1)
        assertEquals(0..500, ShutterSoundStudioMath.computeDefaultTrimRangeMs(shortInput))
    }

    @Test
    fun applySlotPrefixToFileName_addsOrReplacesSlotPrefixAndEnforcesMaxLength() {
        assertEquals("01_leica_m6.bin", ShutterSoundStudioMath.applySlotPrefixToFileName("leica_m6.bin", "01_"))
        assertEquals("02_leica_m6.bin", ShutterSoundStudioMath.applySlotPrefixToFileName("01_leica_m6.bin", "02_"))
        assertEquals("03_shutter.bin", ShutterSoundStudioMath.applySlotPrefixToFileName("  ", "03_"))
        val longName = "a".repeat(80) + ".bin"
        val prefixed = ShutterSoundStudioMath.applySlotPrefixToFileName(longName, "01_")
        assertTrue(prefixed.startsWith("01_"))
        assertTrue(prefixed.endsWith(".bin"))
        assertTrue(prefixed.length <= A7cShutterSoundCodec.MAX_SOUND_FILENAME_LENGTH)
    }

    // ── A7cAssetLibraryWriter ────────────────────────────────────────────────────────────

    @Test
    fun validateSoundBinPayload_acceptsValidAndRejectsInvalidInputs() {
        val validPayload = ByteArray(A7cPluginProtocol.SOUND_FRAME_BYTES * 2)
        val ok = A7cAssetLibraryWriter.validateSoundBinPayload("01_click.BIN", validPayload)
        assertTrue(ok.isSuccess)
        assertEquals("01_click.bin", ok.getOrNull())

        // Reject invalid filename
        assertTrue(A7cAssetLibraryWriter.validateSoundBinPayload("快门.bin", validPayload).isFailure)
        // Reject non-32-byte payload
        assertTrue(A7cAssetLibraryWriter.validateSoundBinPayload("01_click.bin", ByteArray(33)).isFailure)
        // Reject oversized payload
        assertTrue(
            A7cAssetLibraryWriter.validateSoundBinPayload(
                "01_click.bin",
                ByteArray(A7cPluginProtocol.MAX_SOUND_BYTES + 32)
            ).isFailure
        )
    }

    @Test
    fun writeFileAtomically_writesOverwritesCaseInsensitivelyAndCleansTempFiles() {
        val dir = tempFolder.newFolder("SOUNDS")
        val first = ByteArray(32) { 1 }
        val second = ByteArray(64) { 2 }

        val firstOverwrote = A7cAssetLibraryWriter.writeFileAtomically(dir, "01_Click.bin", first)
        assertFalse(firstOverwrote)
        assertTrue(File(dir, "01_Click.bin").exists())
        assertArrayEquals(first, File(dir, "01_Click.bin").readBytes())

        val secondOverwrote = A7cAssetLibraryWriter.writeFileAtomically(dir, "01_click.bin", second)
        assertTrue(secondOverwrote)
        assertArrayEquals(second, File(dir, "01_click.bin").readBytes())

        val leftovers = dir.listFiles().orEmpty().map { it.name }
        assertEquals(listOf("01_click.bin"), leftovers)
    }
}
