package com.cardpick.app.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Event types defined by sony-a7c-open-plugin `a7c_look_log_v1` (`SD:/ZVC/LOOK_LOG.TSV`).
 */
enum class A7cLookEventType {
    BOOT,
    APPLY,
    OFF;

    companion object {
        fun parseOrNull(raw: String): A7cLookEventType? = when (raw.trim().uppercase()) {
            "BOOT" -> BOOT
            "APPLY" -> APPLY
            "OFF" -> OFF
            else -> null
        }
    }
}

/**
 * Official camera & film look brands supported with dedicated vector marks.
 */
enum class LookBrand(
    val displayName: String,
    /** Whether the vector icon carries intrinsic brand colors (e.g. Kodak 1971 yellow/red, Leica red dot). */
    val hasFixedColors: Boolean = false,
    /** Optical height normalization factor calibrated against visual centerline tests. */
    val opticalScale: Float = 1.0f
) {
    SONY("SONY", hasFixedColors = false, opticalScale = 0.92f),
    FUJIFILM("FUJIFILM", hasFixedColors = false, opticalScale = 1.04f),
    RICOH("RICOH", hasFixedColors = false, opticalScale = 0.96f),
    KODAK("KODAK", hasFixedColors = true, opticalScale = 1.18f),
    HASSELBLAD("HASSELBLAD", hasFixedColors = false, opticalScale = 1.06f),
    ARRI("ARRI", hasFixedColors = false, opticalScale = 1.04f),
    LEICA("LEICA", hasFixedColors = true, opticalScale = 1.24f),
    NIKON("NIKON", hasFixedColors = false, opticalScale = 1.02f),
    CANON("CANON", hasFixedColors = false, opticalScale = 1.00f),
    OLYMPUS("OLYMPUS", hasFixedColors = false, opticalScale = 0.96f),
    GENERIC("CAMERA", hasFixedColors = false, opticalScale = 1.0f);

    companion object {
        // Ordered longest-match-first within multi-alias brands (e.g. Fujifilm before Fuji, OM System before OM).
        // Uses (?=$|[\s\-_:：]) instead of \b because underscore `_` is a word char in Java/ICU regexes.
        internal val LEADING_PREFIXES: List<Pair<Regex, LookBrand>> = listOf(
            Regex("""^(?:hasselblad(?=$|[\s\-_:：])|哈苏)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to HASSELBLAD,
            Regex("""^(?:(?:fujifilm|fuji)(?=$|[\s\-_:：])|富士)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to FUJIFILM,
            Regex("""^(?:(?:om\s*system|olympus)(?=$|[\s\-_:：])|奥林巴斯)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to OLYMPUS,
            Regex("""^(?:ricoh(?=$|[\s\-_:：])|理光)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to RICOH,
            Regex("""^(?:kodak(?=$|[\s\-_:：])|柯达)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to KODAK,
            Regex("""^(?:leica(?=$|[\s\-_:：])|徕卡)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to LEICA,
            Regex("""^(?:nikon(?=$|[\s\-_:：])|尼康)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to NIKON,
            Regex("""^(?:canon(?=$|[\s\-_:：])|佳能)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to CANON,
            Regex("""^(?:sony(?=$|[\s\-_:：])|索尼)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to SONY,
            Regex("""^(?:arri(?=$|[\s\-_:：])|阿莱)[\s\-_:：]*""", RegexOption.IGNORE_CASE) to ARRI
        )

        private val FUJI_ABBREV_REGEX = Regex("""(?<![a-z0-9])(?:cc|nc|nn)(?![a-z0-9])""")
        private val SONY_SHORT_CODE_REGEX = Regex("""^(?:st|pt|nt|fl|fl2|fl3|in|sh|vv|vv2|bw|se)(?:[_\s-].*)?$""")
        private val RICOH_GR_PREFIX_REGEX = Regex("""^gr[_\s-]""", RegexOption.IGNORE_CASE)

        private const val EXTRA_11_PACK_BASENAME = "a7c_extra_11.bin"
        private const val EXTRA_11_PACK_STEM = "a7c_extra_11"

        private fun isExtra11Pack(pack: String): Boolean {
            val base = pack.trim().substringAfterLast('/').substringAfterLast('\\')
            return base.equals(EXTRA_11_PACK_BASENAME, ignoreCase = true) ||
                base.equals(EXTRA_11_PACK_STEM, ignoreCase = true)
        }

        internal fun matchLeadingBrandPrefix(lookName: String): Pair<Regex, LookBrand>? {
            val trimmed = lookName.trim()
            if (trimmed.isEmpty()) return null
            return LEADING_PREFIXES.firstOrNull { (regex, _) -> regex.containsMatchIn(trimmed) }
        }

        /**
         * Resolves brand with explicit leading brand prefix first, then look-name keywords
         * (including Ricoh `GR_` before generic Fuji tokens), then `a7c_extra_11.bin` slot range
         * (01-06 Sony, 07-11 Ricoh), then LookPicker's builtin slot range (01-08 Sony, 09-16 Fujifilm,
         * 17-18 Ricoh).
         */
        fun resolveForEntry(pack: String, slot: Int, lookName: String): LookBrand {
            resolveExplicitLookNameOrNull(lookName)?.let { return it }
            if (isExtra11Pack(pack)) {
                when (slot) {
                    in 1..6 -> return SONY
                    in 7..11 -> return RICOH
                }
            }
            if (pack.equals("builtin", ignoreCase = true)) {
                when (slot) {
                    in 1..8 -> return SONY
                    in 9..16 -> return FUJIFILM
                    in 17..18 -> return RICOH
                }
            }
            return SONY
        }

        fun resolveForLookName(lookName: String): LookBrand {
            val trimmed = lookName.trim()
            if (trimmed.isEmpty()) return GENERIC
            return resolveExplicitLookNameOrNull(trimmed) ?: SONY
        }

        private fun resolveExplicitLookNameOrNull(lookName: String): LookBrand? {
            val trimmed = lookName.trim()
            if (trimmed.isEmpty()) return null
            // 1. Explicit leading brand prefix (longest-match-first, case-insensitive, handles `_`/`-`/spaces)
            matchLeadingBrandPrefix(trimmed)?.let { return it.second }

            val lower = trimmed.lowercase()

            // 2. Non-brand series prefixes & exact short codes (checked before generic keyword substrings)
            if (RICOH_GR_PREFIX_REGEX.containsMatchIn(lower)) return RICOH
            if (SONY_SHORT_CODE_REGEX.matches(lower)) return SONY
            if (trimmed.contains("柔和高调") || lower.contains("soft highkey") || lower.contains("softhighkey")) return SONY

            // 3. Recognized camera/film look keywords
            return when {
                trimmed.contains("富士") ||
                    trimmed.contains("经典正片") ||
                    trimmed.contains("经典负片") ||
                    trimmed.contains("怀旧负片") ||
                    trimmed.contains("高反差人像") ||
                    trimmed.contains("标准人像") ||
                    trimmed.contains("柔和人像") ||
                    trimmed.contains("标准反转片") ||
                    trimmed.contains("艳丽反转片") ||
                    trimmed.contains("柔和反转片") ||
                    trimmed.contains("鲜艳") ||
                    trimmed.contains("柔和") ||
                    trimmed.contains("正片负冲") ||
                    lower.contains("classic chrome") ||
                    lower.contains("classicchrome") ||
                    lower.contains("classic neg") ||
                    lower.contains("classicneg") ||
                    lower.contains("nostalgic neg") ||
                    lower.contains("nostalgicneg") ||
                    lower.contains("reala ace") ||
                    lower.contains("realaace") ||
                    lower.contains("provia") ||
                    lower.contains("velvia") ||
                    lower.contains("astia") ||
                    lower.contains("pro neg") ||
                    lower.contains("proneghi") ||
                    lower.contains("pronegstd") ||
                    lower.contains("eterna") ||
                    lower.contains("acros") ||
                    lower.contains("bleach bypass") ||
                    FUJI_ABBREV_REGEX.containsMatchIn(lower) -> FUJIFILM
                trimmed.contains("理光") ||
                    trimmed == "正片" ||
                    trimmed == "负片" ||
                    trimmed.contains("高对比度黑白") ||
                    trimmed.contains("硬单色") ||
                    lower.contains("positive film") ||
                    lower.contains("negative film") ||
                    lower.contains("hi-contrast b&w") -> RICOH
                trimmed.contains("柯达") ||
                    lower.contains("portra") ||
                    lower.contains("ektar") ||
                    lower.contains("ektachrome") ||
                    lower.contains("gold 200") ||
                    lower.contains("ultramax") ||
                    lower.contains("colorplus") ||
                    lower.contains("tri-x") ||
                    lower.contains("vision3") ||
                    lower.contains("cinestill") -> KODAK
                trimmed.contains("哈苏") || lower.contains("hncs") -> HASSELBLAD
                trimmed.contains("阿莱") || lower.contains("alexa") || lower.contains("logc") -> ARRI
                trimmed.contains("徕卡") || lower.contains("monochrom") -> LEICA
                trimmed.contains("尼康") -> NIKON
                trimmed.contains("佳能") || lower.startsWith("eos ") -> CANON
                trimmed.contains("奥林巴斯") || lower.startsWith("om system") || lower.startsWith("om-") -> OLYMPUS
                else -> null
            }
        }

        /**
         * Strips a redundant leading brand word (and immediately following separators such as `_`,
         * `-`, whitespace, or colons) when the brand logo is rendered right next to the title.
         * Falls back to the original trimmed string if stripping would leave an empty name.
         * Non-brand series prefixes such as Ricoh `GR_` are intentionally preserved.
         */
        fun stripRedundantBrandPrefix(lookName: String, brand: LookBrand): String {
            val trimmed = lookName.trim()
            if (trimmed.isEmpty()) return ""
            for ((regex, b) in LEADING_PREFIXES) {
                if (b == brand && regex.containsMatchIn(trimmed)) {
                    val stripped = regex.replaceFirst(trimmed, "").trim()
                    return if (stripped.isNotEmpty()) stripped else trimmed
                }
            }
            return trimmed
        }

        /**
         * Resolves brand & clean display model from EXIF Make/Model for Stock / no-filter fallback.
         */
        fun resolveForCamera(make: String?, model: String?): Pair<LookBrand, String> {
            val rawMake = make?.trim().orEmpty()
            val rawModel = model?.trim().orEmpty()
            val combined = "$rawMake $rawModel".lowercase()

            val brand = when {
                combined.contains("sony") || rawModel.startsWith("ILCE", true) || rawModel.startsWith("ZV-", true) -> SONY
                combined.contains("fuji") -> FUJIFILM
                combined.contains("ricoh") -> RICOH
                combined.contains("kodak") -> KODAK
                combined.contains("hasselblad") -> HASSELBLAD
                combined.contains("arri") -> ARRI
                combined.contains("leica") -> LEICA
                combined.contains("nikon") -> NIKON
                combined.contains("canon") -> CANON
                combined.contains("olympus") || combined.contains("om digital") || combined.contains("om system") -> OLYMPUS
                else -> GENERIC
            }

            val baseLabel = when {
                rawModel.isNotEmpty() -> stripRedundantBrandPrefix(rawModel, brand)
                rawMake.isNotEmpty() -> rawMake
                else -> brand.displayName
            }
            return brand to baseLabel.ifBlank { brand.displayName }
        }
    }
}

/**
 * Authoritative bilingual catalog for LookPicker's built-in 1..18 creative looks.
 */
data class BuiltinLookSpec(
    val slot: Int,
    val brand: LookBrand,
    val chineseName: String,
    val englishName: String,
    val aliases: Set<String>
) {
    fun nameFor(language: WatermarkLookNameLanguage): String = when (language) {
        WatermarkLookNameLanguage.ENGLISH -> englishName
        WatermarkLookNameLanguage.CHINESE -> chineseName
    }
}

object BuiltinLookCatalog {
    val ALL: List<BuiltinLookSpec> = listOf(
        BuiltinLookSpec(1, LookBrand.SONY, "标准 ST", "ST", setOf("st", "standard", "标准", "标准 st")),
        BuiltinLookSpec(2, LookBrand.SONY, "人像 PT", "PT", setOf("pt", "portrait", "人像", "人像 pt")),
        BuiltinLookSpec(3, LookBrand.SONY, "中性 NT", "NT", setOf("nt", "neutral", "中性", "中性 nt")),
        BuiltinLookSpec(4, LookBrand.SONY, "胶片 FL", "FL", setOf("fl", "film", "胶片", "胶片 fl", "胶片1", "胶片 1")),
        BuiltinLookSpec(5, LookBrand.SONY, "胶片2 FL2", "FL2", setOf("fl2", "film2", "film 2", "胶片2", "胶片 2", "胶片2 fl2")),
        BuiltinLookSpec(6, LookBrand.SONY, "胶片3 FL3", "FL3", setOf("fl3", "film3", "film 3", "胶片3", "胶片 3", "胶片3 fl3")),
        BuiltinLookSpec(7, LookBrand.SONY, "哑光 IN", "IN", setOf("in", "instant", "哑光", "即时", "哑光 in")),
        BuiltinLookSpec(8, LookBrand.SONY, "柔和高调 SH", "SH", setOf("sh", "soft highkey", "softhighkey", "柔和高调", "柔和 sh", "柔和高调 sh")),
        BuiltinLookSpec(9, LookBrand.FUJIFILM, "经典正片 CC", "Classic Chrome", setOf("classic chrome", "classicchrome", "cc", "经典正片", "经典正片 cc")),
        BuiltinLookSpec(10, LookBrand.FUJIFILM, "经典负片 NC", "Classic Neg.", setOf("classic neg", "classic neg.", "classicneg", "classic negative", "nc", "经典负片", "经典负片 nc")),
        BuiltinLookSpec(11, LookBrand.FUJIFILM, "怀旧负片 NN", "Nostalgic Neg.", setOf("nostalgic neg", "nostalgic neg.", "nostalgicneg", "nostalgic negative", "nn", "怀旧负片", "怀旧负片 nn")),
        BuiltinLookSpec(12, LookBrand.FUJIFILM, "柔和反转片", "Astia", setOf("astia", "柔和反转片", "柔和反转", "柔和人像", "柔和", "soft")),
        BuiltinLookSpec(13, LookBrand.FUJIFILM, "艳丽反转片", "Velvia", setOf("velvia", "艳丽反转片", "艳丽反转", "鲜艳反转片", "鲜艳", "vivid")),
        BuiltinLookSpec(14, LookBrand.FUJIFILM, "高反差人像 Hi", "PRO Neg. Hi", setOf("pro neg. hi", "pro neg hi", "proneghi", "高反差人像", "高反差人像 hi", "专业负片高反差")),
        BuiltinLookSpec(15, LookBrand.FUJIFILM, "标准人像 Std", "PRO Neg. Std", setOf("pro neg. std", "pro neg std", "pronegstd", "标准人像", "标准人像 std", "专业负片标准")),
        BuiltinLookSpec(16, LookBrand.FUJIFILM, "标准反转片", "Provia", setOf("provia", "标准反转片", "标准反转")),
        BuiltinLookSpec(17, LookBrand.RICOH, "正片", "Positive Film", setOf("positive film", "positive", "正片", "gr正片", "gr 正片")),
        BuiltinLookSpec(18, LookBrand.RICOH, "负片", "Negative Film", setOf("negative film", "negative", "负片", "gr负片", "gr 负片"))
    )

    private val BY_SLOT: Map<Int, BuiltinLookSpec> = ALL.associateBy { it.slot }

    fun findBySlot(slot: Int): BuiltinLookSpec? = BY_SLOT[slot]

    fun resolveSpec(slot: Int, strippedName: String, brand: LookBrand): BuiltinLookSpec? {
        val norm = strippedName.trim().lowercase()
        if (norm.isEmpty()) {
            return BY_SLOT[slot]?.takeIf { it.brand == brand }
        }
        return ALL.firstOrNull { spec -> norm in spec.aliases }
    }

    fun resolveWatermarkTitle(
        pack: String,
        slot: Int,
        lookName: String,
        brand: LookBrand,
        language: WatermarkLookNameLanguage = WatermarkLookNameLanguage.ENGLISH
    ): String {
        val stripped = LookBrand.stripRedundantBrandPrefix(lookName, brand)
        if (pack.equals("builtin", ignoreCase = true)) {
            resolveSpec(slot, stripped, brand)?.let { spec ->
                return spec.nameFor(language)
            }
        }
        return stripped
    }
}

/**
 * Single parsed row of `SD:/ZVC/LOOK_LOG.TSV` (`a7c_look_log_v1`).
 */
data class A7cLookLogEntry(
    val tsLocal: String,
    val wallClockEpochSeconds: Long,
    val event: A7cLookEventType,
    val pack: String,
    val slot: Int,
    val lookName: String,
    val strength: Int,
    val contrast: Int,
    val highlights: Int,
    val shadows: Int,
    val fade: Int,
    val saturation: Int,
    val lineIndex: Int = 0
)

/**
 * Matched active creative look for a photo.
 */
data class A7cLookMatch(
    val entry: A7cLookLogEntry,
    val elapsedSeconds: Long,
    val matchedByExif: Boolean
) {
    val lookName: String get() = entry.lookName
    val brand: LookBrand get() = LookBrand.resolveForEntry(entry.pack, entry.slot, entry.lookName)
    val watermarkTitle: String get() = resolveWatermarkTitle(WatermarkLookNameLanguage.ENGLISH)
    val isBuiltin: Boolean get() = entry.pack.equals("builtin", ignoreCase = true)

    fun resolveWatermarkTitle(
        language: WatermarkLookNameLanguage = WatermarkLookNameLanguage.ENGLISH
    ): String = BuiltinLookCatalog.resolveWatermarkTitle(
        pack = entry.pack,
        slot = entry.slot,
        lookName = entry.lookName,
        brand = brand,
        language = language
    )
}

/**
 * Immutable parsed snapshot of a card's `LOOK_LOG.TSV`.
 */
data class A7cLookLogSnapshot(
    val volumeKey: String,
    val fileSize: Long,
    val fileModifiedMillis: Long,
    val entries: List<A7cLookLogEntry>
) {
    val distinctActiveLookNames: List<String> by lazy {
        entries.asSequence()
            .filter {
                it.event == A7cLookEventType.APPLY &&
                    it.slot != 0 &&
                    it.lookName.isNotBlank() &&
                    !it.lookName.equals("Stock", ignoreCase = true)
            }
            .map { it.lookName }
            .distinct()
            .toList()
    }

    val isEmpty: Boolean get() = entries.isEmpty()

    /**
     * Infers the effective [ZoneId] that maps this storage channel's filesystem `lastModifiedMillis`
     * back to the camera's local wall-clock time (`ts_local` in `LOOK_LOG.TSV`).
     *
     * Background: Android's kernel `exfat`/`vfat` (`vold`) typically mounts removable SD cards in
     * UTC, treating camera-written local FAT timestamps as UTC epoch millis (+8h drift in China),
     * whereas USB Direct parses them with `ZoneId.systemDefault()`. Comparing `LOOK_LOG.TSV`'s own
     * filesystem `fileModifiedMillis` against its latest `ts_local` entry calibrates the channel's
     * exact 15-minute-aligned offset without hardcoding OEM kernel behavior.
     */
    fun resolveFilesystemTimestampZone(systemZone: ZoneId = ZoneId.systemDefault()): ZoneId {
        if (entries.isEmpty() || fileModifiedMillis <= 0L) return systemZone
        val lastLogEpoch = entries.last().wallClockEpochSeconds
        val instant = Instant.ofEpochMilli(fileModifiedMillis)
        val localWallEpoch = instant.atZone(systemZone).toLocalDateTime().toEpochSecond(ZoneOffset.UTC)
        if (kotlin.math.abs(localWallEpoch - lastLogEpoch) <= FILESYSTEM_CLOCK_TOLERANCE_SECONDS) {
            return systemZone
        }
        val utcWallEpoch = instant.atZone(ZoneOffset.UTC).toLocalDateTime().toEpochSecond(ZoneOffset.UTC)
        val rawDelta = lastLogEpoch - utcWallEpoch
        val roundedQuarterHours = Math.round(rawDelta.toDouble() / 900.0).toInt()
        val candidateOffsetSeconds = roundedQuarterHours * 900
        if (candidateOffsetSeconds in MIN_ZONE_OFFSET_SECONDS..MAX_ZONE_OFFSET_SECONDS &&
            kotlin.math.abs(rawDelta - candidateOffsetSeconds) <= FILESYSTEM_CLOCK_TOLERANCE_SECONDS
        ) {
            return ZoneOffset.ofTotalSeconds(candidateOffsetSeconds)
        }
        return systemZone
    }

    companion object {
        private const val FILESYSTEM_CLOCK_TOLERANCE_SECONDS = 300L
        private const val MIN_ZONE_OFFSET_SECONDS = -14 * 3600
        private const val MAX_ZONE_OFFSET_SECONDS = 14 * 3600
    }
}

/**
 * Pure Kotlin parser & matcher for Sony α7C open plugin `a7c_look_log_v1`.
 *
 * Confirmed protocol boundaries (PR #8):
 * - Single file `SD:/ZVC/LOOK_LOG.TSV` (rotates by truncation at 64 KiB; no .OLD/.BAK).
 * - `BOOT` is written only when the filter panel is first opened after boot, not on cold power-on.
 * - Power-off does not write `OFF`. Therefore, CardPick enforces a configurable stale window
 *   ([DEFAULT_STALE_WINDOW_SECONDS] = 4 hours): any photo taken more than 4 hours after the last
 *   `APPLY` with no intervening event is treated as Stock / no filter.
 */
object A7cLookLogParser {

    /** 4-hour safeguard window for unlogged camera reboot into Stock mode. */
    const val DEFAULT_STALE_WINDOW_SECONDS: Long = 4L * 60L * 60L

    /** Safety ceiling for reading `LOOK_LOG.TSV` (plugin rotates at 64 KiB). */
    const val MAX_LOG_FILE_BYTES: Int = 256 * 1024

    private val WALL_CLOCK_REGEX = Regex(
        """^(\d{4})[-:](\d{2})[-:](\d{2})[T ](\d{2}):(\d{2}):(\d{2})"""
    )

    /**
     * Parses camera local wall-clock strings (`YYYY-MM-DDTHH:MM:SS` or EXIF `YYYY:MM:DD HH:MM:SS`)
     * into a UTC-normalized epoch-second integer so local wall-clock comparisons are timezone-invariant.
     * Returns null for abnormal camera clocks (e.g. `0000-00-00T00:00:00` or year < 2000).
     */
    fun parseWallClockEpochSeconds(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val match = WALL_CLOCK_REGEX.find(text) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        val second = match.groupValues[6].toIntOrNull() ?: return null
        if (year < 2000 || year > 2100) return null
        return runCatching {
            LocalDateTime.of(year, month, day, hour, minute, second).toEpochSecond(ZoneOffset.UTC)
        }.getOrNull()
    }

    /**
     * Normalizes EXIF `DateTimeOriginal` (`YYYY:MM:DD HH:MM:SS`) to `YYYY-MM-DDTHH:MM:SS`.
     */
    fun normalizeExifDateTime(exifDateTime: String?): String? {
        val text = exifDateTime?.trim().orEmpty()
        val match = WALL_CLOCK_REGEX.find(text) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        if (year < 2000 || year > 2100) return null
        return "${match.groupValues[1]}-${match.groupValues[2]}-${match.groupValues[3]}T" +
            "${match.groupValues[4]}:${match.groupValues[5]}:${match.groupValues[6]}"
    }

    /**
     * Parses UTF-8 TSV text into chronologically sorted [A7cLookLogEntry] rows.
     */
    fun parseTsv(content: String): List<A7cLookLogEntry> {
        if (content.isBlank()) return emptyList()
        val entries = ArrayList<A7cLookLogEntry>()
        val lines = content.lineSequence()
        var lineIndex = 0
        for (rawLine in lines) {
            lineIndex++
            val line = rawLine.trimEnd('\r').trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val cols = line.split('\t')
            if (cols.size < 11) continue
            val tsRaw = cols[0].trim()
            if (tsRaw.equals("ts_local", ignoreCase = true)) continue

            val epoch = parseWallClockEpochSeconds(tsRaw) ?: continue
            val event = A7cLookEventType.parseOrNull(cols[1]) ?: continue
            val pack = cols[2].trim()
            val slot = cols[3].trim().toIntOrNull() ?: continue
            val lookName = cols[4].trim()
            val strength = cols[5].trim().toIntOrNull() ?: 0
            val c = cols[6].trim().toIntOrNull() ?: 0
            val h = cols[7].trim().toIntOrNull() ?: 0
            val s = cols[8].trim().toIntOrNull() ?: 0
            val f = cols[9].trim().toIntOrNull() ?: 0
            val sat = cols[10].trim().toIntOrNull() ?: 0

            val normalizedTs = normalizeExifDateTime(tsRaw) ?: tsRaw
            entries.add(
                A7cLookLogEntry(
                    tsLocal = normalizedTs,
                    wallClockEpochSeconds = epoch,
                    event = event,
                    pack = pack,
                    slot = slot,
                    lookName = lookName,
                    strength = strength,
                    contrast = c,
                    highlights = h,
                    shadows = s,
                    fade = f,
                    saturation = sat,
                    lineIndex = lineIndex
                )
            )
        }
        entries.sortWith(compareBy<A7cLookLogEntry> { it.wallClockEpochSeconds }.thenBy { it.lineIndex })
        return entries
    }

    /**
     * Matches a photo's EXIF `DateTimeOriginal` against sorted [entries].
     * Returns null when unrecorded, Stock (`BOOT`/`OFF`/slot 0), abnormal clock, or > [staleWindowSeconds].
     */
    fun matchByExifDateTime(
        entries: List<A7cLookLogEntry>,
        exifDateTimeOriginal: String?,
        staleWindowSeconds: Long = DEFAULT_STALE_WINDOW_SECONDS
    ): A7cLookMatch? {
        val photoEpoch = parseWallClockEpochSeconds(exifDateTimeOriginal) ?: return null
        return matchByWallClockEpoch(
            entries = entries,
            photoWallClockEpochSeconds = photoEpoch,
            matchedByExif = true,
            staleWindowSeconds = staleWindowSeconds
        )
    }

    /**
     * Fallback matcher using filesystem `lastModifiedMillis` (interpreted in [zoneId]) when EXIF
     * has not been lazily decoded yet (e.g. grid-level "Filter by Look").
     */
    fun matchByLastModifiedMillis(
        entries: List<A7cLookLogEntry>,
        lastModifiedMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        staleWindowSeconds: Long = DEFAULT_STALE_WINDOW_SECONDS
    ): A7cLookMatch? {
        if (lastModifiedMillis <= 0L) return null
        val localDt = Instant.ofEpochMilli(lastModifiedMillis).atZone(zoneId).toLocalDateTime()
        if (localDt.year < 2000 || localDt.year > 2100) return null
        val photoEpoch = localDt.toEpochSecond(ZoneOffset.UTC)
        return matchByWallClockEpoch(
            entries = entries,
            photoWallClockEpochSeconds = photoEpoch,
            matchedByExif = false,
            staleWindowSeconds = staleWindowSeconds
        )
    }

    fun matchByWallClockEpoch(
        entries: List<A7cLookLogEntry>,
        photoWallClockEpochSeconds: Long,
        matchedByExif: Boolean = true,
        staleWindowSeconds: Long = DEFAULT_STALE_WINDOW_SECONDS
    ): A7cLookMatch? {
        if (entries.isEmpty()) return null

        // Upper-bound binary search: find last entry with wallClockEpochSeconds <= photoWallClockEpochSeconds
        var lo = 0
        var hi = entries.size - 1
        var bestIdx = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (entries[mid].wallClockEpochSeconds <= photoWallClockEpochSeconds) {
                bestIdx = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        if (bestIdx < 0) return null

        val entry = entries[bestIdx]
        if (entry.event != A7cLookEventType.APPLY) return null
        if (entry.slot == 0) return null
        if (entry.lookName.isBlank() || entry.lookName.equals("Stock", ignoreCase = true)) return null

        val elapsed = photoWallClockEpochSeconds - entry.wallClockEpochSeconds
        if (elapsed < 0L || elapsed > staleWindowSeconds) return null

        return A7cLookMatch(
            entry = entry,
            elapsedSeconds = elapsed,
            matchedByExif = matchedByExif
        )
    }
}
