package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class A7cLookLogTest {

    private val realDeviceSample = """
        # a7c_look_log_v1
        # ts_local	event	pack	slot	look_name	strength	c	h	s	f	sat
        2026-12-19T01:15:17	BOOT	builtin	0	Stock	0	0	0	0	0	0
        2026-12-19T01:15:21	APPLY	builtin	5	Sony FL2	100	0	0	0	0	0
        2026-12-19T01:16:42	APPLY	builtin	7	Sony IN	100	0	0	0	0	0
        2026-12-19T01:17:06	APPLY	builtin	4	Sony FL	100	-2	3	-1	4	2
    """.trimIndent()

    @Test
    fun parseTsv_realDeviceSamples_parsesAllFourRowsAndMatchesPhotos() {
        val entries = A7cLookLogParser.parseTsv(realDeviceSample)
        assertEquals(4, entries.size)

        // DSC01984.JPG @ 2026:12:19 01:16:51 -> Sony IN
        val m1 = A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 01:16:51")
        assertNotNull(m1)
        assertEquals("Sony IN", m1!!.lookName)
        assertEquals("IN", m1.watermarkTitle)
        assertEquals(LookBrand.SONY, m1.brand)
        assertEquals(9L, m1.elapsedSeconds)

        // DSC01985.JPG @ 2026:12:19 01:17:09 -> Sony FL with 6-axis params
        val m2 = A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 01:17:09")
        assertNotNull(m2)
        assertEquals("Sony FL", m2!!.lookName)
        assertEquals(100, m2.entry.strength)
        assertEquals(-2, m2.entry.contrast)
        assertEquals(3, m2.entry.highlights)
        assertEquals(-1, m2.entry.shadows)
        assertEquals(4, m2.entry.fade)
        assertEquals(2, m2.entry.saturation)
    }

    @Test
    fun matchByExifDateTime_enforcesFourHourStaleWindowBoundary() {
        val entries = A7cLookLogParser.parseTsv(realDeviceSample)

        // Exactly 4 hours after 01:17:06 -> 05:17:06 is still valid (inclusive)
        val exactBoundary = A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 05:17:06")
        assertNotNull(exactBoundary)
        assertEquals(4L * 3600L, exactBoundary!!.elapsedSeconds)

        // 4 hours + 1 second -> 05:17:07 treated as Stock / no filter
        val stale = A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 05:17:07")
        assertNull(stale)
    }

    @Test
    fun matchByExifDateTime_beforeFirstRowOrAfterBootOrOff_returnsNull() {
        val tsv = """
            2026-12-19T10:00:00	BOOT	builtin	0	Stock	0	0	0	0	0	0
            2026-12-19T10:05:00	APPLY	fuji.bin	2	Classic Chrome	80	1	-2	1	0	-1
            2026-12-19T10:15:00	OFF	builtin	0	Stock	0	0	0	0	0	0
            2026-12-19T10:20:00	APPLY	kodak.bin	3	Kodak Portra 400	90	0	0	0	2	1
            2026-12-19T10:30:00	BOOT	builtin	0	Stock	0	0	0	0	0	0
        """.trimIndent()
        val entries = A7cLookLogParser.parseTsv(tsv)

        // Earlier than first row (e.g. after 64 KiB truncation)
        assertNull(A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 09:59:59"))
        // Between BOOT and APPLY
        assertNull(A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 10:02:00"))
        // Active Fuji look
        val fuji = A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 10:10:00")
        assertNotNull(fuji)
        assertEquals(LookBrand.FUJIFILM, fuji!!.brand)
        assertEquals("Classic Chrome", fuji.watermarkTitle)
        assertEquals("fuji.bin", fuji.entry.pack)
        // After OFF
        assertNull(A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 10:16:00"))
        // Active Kodak look
        val kodak = A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 10:25:00")
        assertNotNull(kodak)
        assertEquals(LookBrand.KODAK, kodak!!.brand)
        assertEquals("Portra 400", kodak.watermarkTitle)
        // After second BOOT
        assertNull(A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 10:31:00"))
    }

    @Test
    fun parseTsv_ignoresAbnormalClockAndMalformedLines() {
        val tsv = """
            0000-00-00T00:00:00	APPLY	builtin	5	Sony FL2	100	0	0	0	0	0
            bad_line_without_tabs
            2026-12-19T12:00:00	APPLY	builtin	5	Sony FL3	100	0	0	0	0	0
            2026-12-19T12:00:00	APPLY	builtin	6	Ricoh Positive Film	90	0	0	0	0	0
        """.trimIndent()
        val entries = A7cLookLogParser.parseTsv(tsv)
        assertEquals(2, entries.size)

        // Same-second tie-break: later line in file wins
        val match = A7cLookLogParser.matchByExifDateTime(entries, "2026:12:19 12:00:00")
        assertNotNull(match)
        assertEquals("Ricoh Positive Film", match!!.lookName)
        assertEquals("Positive Film", match.watermarkTitle)
        assertEquals(LookBrand.RICOH, match.brand)

        // Abnormal photo EXIF clock returns null
        assertNull(A7cLookLogParser.matchByExifDateTime(entries, "0000:00:00 00:00:00"))
    }

    @Test
    fun matchByLastModifiedMillis_matchesInLocalZone() {
        val entries = A7cLookLogParser.parseTsv(realDeviceSample)
        val zone = ZoneId.of("Asia/Shanghai")
        val millis = LocalDateTime.of(2026, 12, 19, 1, 16, 51).atZone(zone).toInstant().toEpochMilli()
        val match = A7cLookLogParser.matchByLastModifiedMillis(entries, millis, zoneId = zone)
        assertNotNull(match)
        assertEquals("Sony IN", match!!.lookName)
        assertEquals(false, match.matchedByExif)
    }

    @Test
    fun resolveFilesystemTimestampZone_calibratesAndroidUtcSystemMountAndPreservesUsbDirect() {
        val entries = A7cLookLogParser.parseTsv(realDeviceSample)
        val shanghai = ZoneId.of("Asia/Shanghai")
        val lastLogWallTime = LocalDateTime.of(2026, 12, 19, 1, 17, 6)
        val photoWallTime = LocalDateTime.of(2026, 12, 19, 1, 16, 51)

        // System mount (Linux exfat/vfat UTC): kernel treats camera wall clock as UTC epoch
        val sysLogMtime = lastLogWallTime.toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        val sysPhotoMtime = photoWallTime.toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        val sysSnapshot = A7cLookLogSnapshot("saf:content://tree", 512L, sysLogMtime, entries)
        val sysZone = sysSnapshot.resolveFilesystemTimestampZone(systemZone = shanghai)
        assertEquals(java.time.ZoneOffset.UTC, sysZone)

        // Without calibration, +8h drift exceeds 4h stale window -> null; with calibration -> Sony IN
        assertNull(A7cLookLogParser.matchByLastModifiedMillis(entries, sysPhotoMtime, zoneId = shanghai))
        val sysMatch = A7cLookLogParser.matchByLastModifiedMillis(entries, sysPhotoMtime, zoneId = sysZone)
        assertNotNull(sysMatch)
        assertEquals("Sony IN", sysMatch!!.lookName)

        // USB Direct: UsbFileSystem parses camera wall clock in systemZone -> stays in systemZone
        val usbLogMtime = lastLogWallTime.atZone(shanghai).toInstant().toEpochMilli()
        val usbPhotoMtime = photoWallTime.atZone(shanghai).toInstant().toEpochMilli()
        val usbSnapshot = A7cLookLogSnapshot("usbdirect:vol1", 512L, usbLogMtime, entries)
        val usbZone = usbSnapshot.resolveFilesystemTimestampZone(systemZone = shanghai)
        assertEquals(shanghai, usbZone)
        val usbMatch = A7cLookLogParser.matchByLastModifiedMillis(entries, usbPhotoMtime, zoneId = usbZone)
        assertNotNull(usbMatch)
        assertEquals("Sony IN", usbMatch!!.lookName)

        // Unrelated mtime (e.g. copied days later on PC) safely falls back to systemZone
        val staleLogMtime = lastLogWallTime.plusDays(3).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        val staleSnapshot = A7cLookLogSnapshot("file:/storage/1234", 512L, staleLogMtime, entries)
        assertEquals(shanghai, staleSnapshot.resolveFilesystemTimestampZone(systemZone = shanghai))
    }

    @Test
    fun resolveForCamera_stripsRedundantMakePrefix() {
        val (brand1, model1) = LookBrand.resolveForCamera("SONY", "ILCE-7C")
        assertEquals(LookBrand.SONY, brand1)
        assertEquals("ILCE-7C", model1)

        val (brand2, model2) = LookBrand.resolveForCamera("FUJIFILM", "FUJIFILM X-T5")
        assertEquals(LookBrand.FUJIFILM, brand2)
        assertEquals("X-T5", model2)

        val (brand3, model3) = LookBrand.resolveForCamera("OLYMPUS CORPORATION", "E-M1MarkII")
        assertEquals(LookBrand.OLYMPUS, brand3)
        assertEquals("E-M1MarkII", model3)
    }

    @Test
    fun resolveForLookName_matchesChineseOutdoorSamplesFromAuthor() {
        assertEquals(LookBrand.SONY, LookBrand.resolveForLookName("Sony FL3"))
        assertEquals(LookBrand.FUJIFILM, LookBrand.resolveForLookName("经典正片 CC"))
        assertEquals(LookBrand.RICOH, LookBrand.resolveForLookName("理光正片"))
        assertEquals("正片", LookBrand.stripRedundantBrandPrefix("理光正片", LookBrand.RICOH))
    }

    @Test
    fun leadingPrefixRegexes_areAndroidIcuCompatible_andStripEnglishAndChinese() {
        val quantizedBoundary = Regex("""\\b[?*+]""")
        for ((regex, _) in LookBrand.LEADING_PREFIXES) {
            org.junit.Assert.assertFalse(
                "Android ICU forbids quantized word boundary in: ${regex.pattern}",
                quantizedBoundary.containsMatchIn(regex.pattern)
            )
        }
        assertEquals("FL3", LookBrand.stripRedundantBrandPrefix("Sony FL3", LookBrand.SONY))
        assertEquals("胶片", LookBrand.stripRedundantBrandPrefix("索尼：胶片", LookBrand.SONY))
        assertEquals("Classic Chrome", LookBrand.stripRedundantBrandPrefix("Fuji Classic Chrome", LookBrand.FUJIFILM))
        assertEquals("经典正片", LookBrand.stripRedundantBrandPrefix("富士经典正片", LookBrand.FUJIFILM))
        assertEquals("OM-1", LookBrand.stripRedundantBrandPrefix("OM System OM-1", LookBrand.OLYMPUS))
    }

    @Test
    fun resolveBrand_coversAllBuiltinSlotsAndChineseFujiRicohNames() {
        // Builtin slot ranges: 1..8 Sony, 9..16 Fujifilm, 17..18 Ricoh
        assertEquals(LookBrand.SONY, LookBrand.resolveForEntry("builtin", 4, "FL"))
        assertEquals(LookBrand.SONY, LookBrand.resolveForEntry("builtin", 8, "SH"))
        assertEquals(LookBrand.FUJIFILM, LookBrand.resolveForEntry("builtin", 9, "经典正片 CC"))
        assertEquals(LookBrand.FUJIFILM, LookBrand.resolveForEntry("builtin", 14, "高反差人像 Hi"))
        assertEquals(LookBrand.FUJIFILM, LookBrand.resolveForEntry("builtin", 15, "标准人像 Std"))
        assertEquals(LookBrand.RICOH, LookBrand.resolveForEntry("builtin", 17, "正片"))
        assertEquals(LookBrand.RICOH, LookBrand.resolveForEntry("builtin", 18, "负片"))

        // Custom .bin packs (name-based fallback without builtin slot)
        assertEquals(LookBrand.FUJIFILM, LookBrand.resolveForEntry("custom.bin", 3, "高反差人像 Hi"))
        assertEquals(LookBrand.FUJIFILM, LookBrand.resolveForEntry("custom.bin", 4, "标准人像 Std"))
        assertEquals(LookBrand.FUJIFILM, LookBrand.resolveForEntry("custom.bin", 5, "艳丽反转片"))
        assertEquals(LookBrand.RICOH, LookBrand.resolveForEntry("custom.bin", 6, "正片"))
        assertEquals(LookBrand.RICOH, LookBrand.resolveForEntry("custom.bin", 7, "GR_Positive"))
    }

    @Test
    fun customPackBrandPrefix_longestMatchDedup_separatorCleanup_andEmptyFallback() {
        fun resolvePair(pack: String, slot: Int, name: String): Pair<LookBrand, String> {
            val brand = LookBrand.resolveForEntry(pack, slot, name)
            val title = LookBrand.stripRedundantBrandPrefix(name, brand)
            return brand to title
        }

        // Longest-match-first: Fujifilm before Fuji, case-insensitive, underscore/hyphen/space cleanup
        assertEquals(LookBrand.FUJIFILM to "Classic_Chrome", resolvePair("user.bin", 1, "Fujifilm_Classic_Chrome"))
        assertEquals(LookBrand.FUJIFILM to "Velvia", resolvePair("user.bin", 1, "FUJIFILM - Velvia"))
        assertEquals(LookBrand.FUJIFILM to "Astia", resolvePair("user.bin", 1, "fuji_Astia"))
        assertEquals(LookBrand.FUJIFILM to "Provia", resolvePair("user.bin", 1, "Fuji__Provia"))
        assertEquals(LookBrand.FUJIFILM to "NC", resolvePair("user.bin", 1, "fujifilm  NC"))

        // Other required brands: Ricoh, Kodak, Hasselblad, Sony
        assertEquals(LookBrand.RICOH to "Positive", resolvePair("user.bin", 2, "Ricoh_Positive"))
        assertEquals(LookBrand.RICOH to "GR_Positive", resolvePair("user.bin", 2, "RICOH_GR_Positive"))
        assertEquals(LookBrand.RICOH to "GR_Negative", resolvePair("user.bin", 2, "GR_Negative"))
        assertEquals(LookBrand.RICOH to "GR_Soft", resolvePair("user.bin", 2, "GR_Soft"))
        assertEquals(LookBrand.RICOH to "GR_鲜艳", resolvePair("user.bin", 2, "GR_鲜艳"))
        assertEquals(LookBrand.KODAK to "Portra_400", resolvePair("user.bin", 3, "kodak_Portra_400"))
        assertEquals(LookBrand.KODAK to "Gold 200", resolvePair("user.bin", 3, "KODAK - Gold 200"))
        assertEquals(LookBrand.HASSELBLAD to "HNCS", resolvePair("user.bin", 4, "Hasselblad_HNCS"))
        assertEquals(LookBrand.HASSELBLAD to "Natural", resolvePair("user.bin", 4, "hasselblad-Natural"))
        assertEquals(LookBrand.SONY to "CustomLook", resolvePair("user.bin", 5, "sony_CustomLook"))
        assertEquals(LookBrand.SONY to "FL2_Warm", resolvePair("user.bin", 5, "Sony_FL2_Warm"))

        // Pure brand name fallback must never output empty string
        assertEquals(LookBrand.FUJIFILM to "Fujifilm", resolvePair("user.bin", 1, "Fujifilm"))
        assertEquals(LookBrand.FUJIFILM to "fuji", resolvePair("user.bin", 1, "fuji"))
        assertEquals(LookBrand.RICOH to "Ricoh", resolvePair("user.bin", 2, "Ricoh"))
        assertEquals(LookBrand.KODAK to "Kodak", resolvePair("user.bin", 3, "Kodak"))
        assertEquals(LookBrand.HASSELBLAD to "Hasselblad", resolvePair("user.bin", 4, "Hasselblad"))
        assertEquals(LookBrand.SONY to "Sony", resolvePair("user.bin", 5, "Sony"))
        assertEquals(LookBrand.FUJIFILM to "富士", resolvePair("user.bin", 1, "富士"))
        assertEquals(LookBrand.FUJIFILM to "Fuji_", resolvePair("user.bin", 1, "Fuji_"))

        // Do not falsely match unrelated words starting with a brand stem
        assertEquals(LookBrand.SONY to "Fujian_Tea", resolvePair("other.bin", 1, "Fujian_Tea"))
    }

    @Test
    fun a7cExtra11_mapsSlots1To6Sony_andSlots7To11Ricoh_withoutAffectingOtherPacks() {
        val sonyCases = listOf(
            1 to "FL2_Warm",
            2 to "FL3_Warm",
            3 to "VV",
            4 to "VV2",
            5 to "BW",
            6 to "SE"
        )
        for ((slot, name) in sonyCases) {
            val match = A7cLookMatch(
                entry = A7cLookLogEntry("2026-12-22T01:00:00", 100L, A7cLookEventType.APPLY, "a7c_extra_11.bin", slot, name, 100, 0, 0, 0, 0, 0),
                elapsedSeconds = 5L,
                matchedByExif = true
            )
            assertEquals("slot $slot $name brand", LookBrand.SONY, match.brand)
            assertEquals("slot $slot $name title EN", name, match.resolveWatermarkTitle(WatermarkLookNameLanguage.ENGLISH))
            assertEquals("slot $slot $name title ZH", name, match.resolveWatermarkTitle(WatermarkLookNameLanguage.CHINESE))
        }

        val ricohCases = listOf(
            7 to "GR_Positive",
            8 to "GR_Negative",
            9 to "GR_Mono",
            10 to "GR_HiBW",
            11 to "GR_Retro"
        )
        for ((slot, name) in ricohCases) {
            val match = A7cLookMatch(
                entry = A7cLookLogEntry("2026-12-22T01:00:00", 100L, A7cLookEventType.APPLY, "a7c_extra_11.bin", slot, name, 100, 0, 0, 0, 0, 0),
                elapsedSeconds = 5L,
                matchedByExif = true
            )
            assertEquals("slot $slot $name brand", LookBrand.RICOH, match.brand)
            // Must keep GR_ series identifier intact
            assertEquals("slot $slot $name title", name, match.resolveWatermarkTitle(WatermarkLookNameLanguage.ENGLISH))
            assertEquals("slot $slot $name title", name, match.resolveWatermarkTitle(WatermarkLookNameLanguage.CHINESE))
        }

        // Other path formats of a7c_extra_11 also resolve safely, while unrelated custom packs do not
        assertEquals(LookBrand.RICOH, LookBrand.resolveForEntry("ZVC/A7C_EXTRA_11.BIN", 9, "Custom9"))
        assertEquals(LookBrand.SONY, LookBrand.resolveForEntry("my_other_pack.bin", 9, "Custom9"))
        assertEquals(LookBrand.SONY, LookBrand.resolveForEntry("a7c_extra_11_clone.bin", 9, "Custom9"))
        assertEquals(LookBrand.FUJIFILM, LookBrand.resolveForEntry("a7c_extra_11.bin", 9, "Fujifilm_Classic"))
    }

    @Test
    fun builtinCatalog_mapsAll18SlotsInBothEnglishAndChinese_defaultingToEnglish() {
        val expected = listOf(
            Triple(1, LookBrand.SONY, "标准 ST" to "ST"),
            Triple(2, LookBrand.SONY, "人像 PT" to "PT"),
            Triple(3, LookBrand.SONY, "中性 NT" to "NT"),
            Triple(4, LookBrand.SONY, "胶片 FL" to "FL"),
            Triple(5, LookBrand.SONY, "胶片2 FL2" to "FL2"),
            Triple(6, LookBrand.SONY, "胶片3 FL3" to "FL3"),
            Triple(7, LookBrand.SONY, "哑光 IN" to "IN"),
            Triple(8, LookBrand.SONY, "柔和高调 SH" to "SH"),
            Triple(9, LookBrand.FUJIFILM, "经典正片 CC" to "Classic Chrome"),
            Triple(10, LookBrand.FUJIFILM, "经典负片 NC" to "Classic Neg."),
            Triple(11, LookBrand.FUJIFILM, "怀旧负片 NN" to "Nostalgic Neg."),
            Triple(12, LookBrand.FUJIFILM, "柔和反转片" to "Astia"),
            Triple(13, LookBrand.FUJIFILM, "艳丽反转片" to "Velvia"),
            Triple(14, LookBrand.FUJIFILM, "高反差人像 Hi" to "PRO Neg. Hi"),
            Triple(15, LookBrand.FUJIFILM, "标准人像 Std" to "PRO Neg. Std"),
            Triple(16, LookBrand.FUJIFILM, "标准反转片" to "Provia"),
            Triple(17, LookBrand.RICOH, "正片" to "Positive Film"),
            Triple(18, LookBrand.RICOH, "负片" to "Negative Film")
        )
        assertEquals(18, BuiltinLookCatalog.ALL.size)
        for ((slot, expectedBrand, names) in expected) {
            val (zhName, enName) = names
            val spec = BuiltinLookCatalog.findBySlot(slot)
            assertNotNull("Missing slot $slot", spec)
            assertEquals("slot $slot brand", expectedBrand, spec!!.brand)
            assertEquals("slot $slot zh", zhName, spec.chineseName)
            assertEquals("slot $slot en", enName, spec.englishName)

            val matchFromZh = A7cLookMatch(
                entry = A7cLookLogEntry("2026-12-22T01:00:00", 100L, A7cLookEventType.APPLY, "builtin", slot, zhName, 100, 0, 0, 0, 0, 0),
                elapsedSeconds = 1L,
                matchedByExif = true
            )
            assertEquals(expectedBrand, matchFromZh.brand)
            assertEquals("default title should be English for slot $slot", enName, matchFromZh.watermarkTitle)
            assertEquals(enName, matchFromZh.resolveWatermarkTitle(WatermarkLookNameLanguage.ENGLISH))
            assertEquals(zhName, matchFromZh.resolveWatermarkTitle(WatermarkLookNameLanguage.CHINESE))

            // Single source of truth via WatermarkInfoBuilder
            val infoEn = WatermarkInfoBuilder.build(matchFromZh, null, 0L, WatermarkLookNameLanguage.ENGLISH)
            val infoZh = WatermarkInfoBuilder.build(matchFromZh, null, 0L, WatermarkLookNameLanguage.CHINESE)
            assertEquals(expectedBrand, infoEn.brand)
            assertEquals(enName, infoEn.title)
            assertEquals(expectedBrand, infoZh.brand)
            assertEquals(zhName, infoZh.title)

            // Same slot resolved from English log name also round-trips to Chinese
            val matchFromEn = A7cLookMatch(
                entry = A7cLookLogEntry("2026-12-22T01:00:00", 100L, A7cLookEventType.APPLY, "builtin", slot, enName, 100, 0, 0, 0, 0, 0),
                elapsedSeconds = 1L,
                matchedByExif = true
            )
            assertEquals(zhName, matchFromEn.resolveWatermarkTitle(WatermarkLookNameLanguage.CHINESE))
            assertEquals(enName, matchFromEn.resolveWatermarkTitle(WatermarkLookNameLanguage.ENGLISH))
        }

        // Settings preview sample uses single source of truth and flips immediately between EN and ZH
        val previewEn = WatermarkInfoBuilder.buildSettingsPreviewSample(WatermarkLookNameLanguage.ENGLISH)
        val previewZh = WatermarkInfoBuilder.buildSettingsPreviewSample(WatermarkLookNameLanguage.CHINESE)
        assertEquals(LookBrand.FUJIFILM, previewEn.brand)
        assertEquals("Classic Chrome", previewEn.title)
        assertEquals(LookBrand.FUJIFILM, previewZh.brand)
        assertEquals("经典正片 CC", previewZh.title)

        // Custom pack with same Chinese look name is NOT rewritten by the built-in 1-18 language switch
        val customMatch = A7cLookMatch(
            entry = A7cLookLogEntry("2026-12-22T01:00:00", 100L, A7cLookEventType.APPLY, "custom.bin", 9, "经典正片 CC", 100, 0, 0, 0, 0, 0),
            elapsedSeconds = 1L,
            matchedByExif = true
        )
        assertEquals("经典正片 CC", customMatch.resolveWatermarkTitle(WatermarkLookNameLanguage.ENGLISH))
    }
}
