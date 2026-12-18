package com.cardpick.app.data

import android.content.Context
import org.json.JSONObject

enum class AppThemeMode(val id: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "浅色"),
    DARK("dark", "深色");

    companion object {
        fun fromId(id: String?): AppThemeMode {
            return entries.firstOrNull { it.id == id } ?: SYSTEM
        }
    }
}

enum class BurstDetectionMode(val id: String, val label: String, val description: String) {
    STRICT_BURST_ONLY(
        id = "strict_burst",
        label = "仅真连拍",
        description = "按相机连拍驱动模式归组，不合并快手单拍"
    ),
    INCLUDE_RAPID_SINGLE(
        id = "include_rapid_single",
        label = "含短间隔快拍",
        description = "短时间内连续单拍也归入同组便于对比"
    );

    companion object {
        fun fromId(id: String?): BurstDetectionMode {
            return entries.firstOrNull { it.id == id } ?: STRICT_BURST_ONLY
        }
    }
}

enum class PortraitWeightPreset(
    val id: String,
    val label: String,
    val sharpness: Int,
    val eyesOpen: Int,
    val expression: Int
) {
    PORTRAIT_BALANCED("portrait_balanced", "人像稳健", 45, 35, 20),
    CANDID_EXPRESSION("candid_expression", "抓拍神态", 35, 30, 35),
    PURE_SHARPNESS("pure_sharpness", "纯锐度", 80, 15, 5);

    fun matches(sharpnessWeight: Int, eyesOpenWeight: Int, expressionWeight: Int): Boolean {
        return sharpness == sharpnessWeight &&
            eyesOpen == eyesOpenWeight &&
            expression == expressionWeight
    }
}

data class PortraitScoringWeights(
    val sharpness: Int = PortraitWeightPreset.PORTRAIT_BALANCED.sharpness,
    val eyesOpen: Int = PortraitWeightPreset.PORTRAIT_BALANCED.eyesOpen,
    val expression: Int = PortraitWeightPreset.PORTRAIT_BALANCED.expression
) {
    val safeSharpness: Int get() = sharpness.coerceIn(0, 100)
    val safeEyesOpen: Int get() = eyesOpen.coerceIn(0, 100)
    val safeExpression: Int get() = expression.coerceIn(0, 100)

    val sum: Int get() = safeSharpness + safeEyesOpen + safeExpression

    val normalizedSharpness: Float
        get() = if (sum <= 0) 1f / 3f else safeSharpness.toFloat() / sum.toFloat()

    val normalizedEyesOpen: Float
        get() = if (sum <= 0) 1f / 3f else safeEyesOpen.toFloat() / sum.toFloat()

    val normalizedExpression: Float
        get() = if (sum <= 0) 1f / 3f else safeExpression.toFloat() / sum.toFloat()

    fun summaryText(): String {
        val s = (normalizedSharpness * 100f).toInt()
        val e = (normalizedEyesOpen * 100f).toInt()
        val x = (100 - s - e).coerceAtLeast(0)
        val preset = PortraitWeightPreset.entries.firstOrNull { it.matches(safeSharpness, safeEyesOpen, safeExpression) }
        return if (preset != null) "${preset.label} ($s/$e/$x)" else "自定义 ($s/$e/$x)"
    }
}

enum class FocusPointDisplayMode(val id: String, val label: String, val description: String) {
    OFF("off", "关闭", "全屏不显示对焦框"),
    ALWAYS("always", "常驻", "未缩放时常驻，放大自动淡出"),
    BREATHING("breathing", "呼吸显示", "切图或呼出工具栏时轻呼吸提示");

    companion object {
        fun fromId(id: String?): FocusPointDisplayMode {
            return entries.firstOrNull { it.id == id } ?: BREATHING
        }
    }
}

enum class VolumeKeyAction(val id: String, val label: String) {
    NONE("none", "关闭"),
    NAVIGATE("navigate", "切换上下张");

    companion object {
        fun fromId(id: String?): VolumeKeyAction {
            return entries.firstOrNull { it.id == id } ?: NONE
        }
    }
}

enum class UsbDirectWriteMode(val id: String, val label: String, val description: String) {
    ALL_VERIFIED(
        id = "all_verified",
        label = "全设备校验直写（默认）",
        description = "开启 USB 直连后，USB 2.0/3.0 均采用写后回读校验直写，免弹窗与全部文件权限"
    ),
    USB2_ONLY(
        id = "usb2_only",
        label = "仅 USB 2.0 直写",
        description = "相机直连与 USB 2.0 读卡器直写，USB 3.0 读卡器走系统交接"
    ),
    HANDOFF_ONLY(
        id = "handoff_only",
        label = "仅系统交接写入",
        description = "通过系统挂载完成写卡、删片与插件管理（兼容模式）"
    );

    fun allowsDirectWrite(isUsb2Connection: Boolean): Boolean = when (this) {
        HANDOFF_ONLY -> false
        USB2_ONLY -> isUsb2Connection
        ALL_VERIFIED -> true
    }

    companion object {
        fun fromId(id: String?): UsbDirectWriteMode {
            return entries.firstOrNull { it.id == id } ?: ALL_VERIFIED
        }
    }
}

enum class ImportFilter(val label: String) {
    ALL("全部"),
    NOT_IMPORTED("未导入"),
    IMPORTED("已导入")
}

enum class FlagFilter(val label: String) {
    ALL("全部"),
    PICKED("选取"),
    REJECTED("弃用")
}

fun formatSelectedStarsSummary(stars: Set<Int>): String {
    val sorted = stars.filter { it in 1..5 }.sorted()
    if (sorted.isEmpty()) return ""
    if (sorted.size == 1) return "${sorted.first()}★"
    val isContiguous = sorted.last() - sorted.first() + 1 == sorted.size
    return if (isContiguous) {
        "${sorted.first()}–${sorted.last()}★"
    } else {
        sorted.joinToString("、") { "${it}★" }
    }
}

fun computeQuickRatingTarget(currentRating: Int, defaultStar: Int): Int {
    return if (currentRating > 0) 0 else defaultStar.coerceIn(1, 5)
}

fun shouldAutoAdvanceAfterRating(
    previousRating: Int,
    nextRating: Int,
    autoAdvanceEnabled: Boolean
): Boolean {
    return autoAdvanceEnabled && nextRating > 0 && nextRating != previousRating
}

fun sanitizeGridColumns(columns: Int): Int = columns.coerceIn(3, 4)

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val gridColumns: Int = 3,
    val linkedDeleteRelated: Boolean = true,
    val rotateLandscapeInPortrait: Boolean = false,
    val autoLoadOriginal: Boolean = true,
    val enableRatingTools: Boolean = true,
    val enableQuickOneTapRating: Boolean = false,
    val quickRatingStar: Int = 5,
    val autoAdvanceAfterRating: Boolean = false,
    val showCompareFlagActions: Boolean = true,
    val burstDetectionMode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
    val enableBurstStacking: Boolean = true,
    val enableBurstAutoScoring: Boolean = true,
    val burstWeightSharpness: Int = PortraitWeightPreset.PORTRAIT_BALANCED.sharpness,
    val burstWeightEyesOpen: Int = PortraitWeightPreset.PORTRAIT_BALANCED.eyesOpen,
    val burstWeightExpression: Int = PortraitWeightPreset.PORTRAIT_BALANCED.expression,
    val enableBurstOriginalEyeRefine: Boolean = false,
    val syncRatingToXmp: Boolean = true,
    val enableUsbDirectDrive: Boolean = false,
    val usbDirectWriteMode: UsbDirectWriteMode = UsbDirectWriteMode.ALL_VERIFIED,
    val volumeKeyAction: VolumeKeyAction = VolumeKeyAction.NONE,
    val focusPointDisplayMode: FocusPointDisplayMode = FocusPointDisplayMode.BREATHING,
    val githubMirrorPrefix: String = ""
) {
    val safeGridColumns: Int get() = sanitizeGridColumns(gridColumns)

    val portraitScoringWeights: PortraitScoringWeights
        get() = PortraitScoringWeights(
            sharpness = burstWeightSharpness,
            eyesOpen = burstWeightEyesOpen,
            expression = burstWeightExpression
        )
}

class AppSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("cardpick_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_THEME_MODE = "setting_theme_mode"
        private const val KEY_GRID_COLUMNS = "setting_grid_columns"
        private const val KEY_LINKED_DELETE = "setting_linked_delete_related"
        private const val KEY_ROTATE_LANDSCAPE = "setting_rotate_landscape_in_portrait"
        private const val KEY_AUTO_LOAD_ORIGINAL = "setting_auto_load_original"
        private const val KEY_ENABLE_RATING_TOOLS = "setting_enable_rating_tools"
        private const val KEY_ENABLE_QUICK_ONE_TAP_RATING = "setting_enable_quick_one_tap_rating"
        private const val KEY_QUICK_RATING_STAR = "setting_quick_rating_star"
        private const val KEY_AUTO_ADVANCE_AFTER_RATING = "setting_auto_advance_after_rating"
        private const val KEY_SHOW_COMPARE_FLAG_ACTIONS = "setting_show_compare_flag_actions"
        private const val KEY_BURST_DETECTION_MODE = "setting_burst_detection_mode"
        private const val KEY_ENABLE_BURST_STACKING = "setting_enable_burst_stacking"
        private const val KEY_ENABLE_BURST_AUTO_SCORING = "setting_enable_burst_auto_scoring"
        private const val KEY_BURST_WEIGHT_SHARPNESS = "setting_burst_weight_sharpness"
        private const val KEY_BURST_WEIGHT_EYES_OPEN = "setting_burst_weight_eyes_open"
        private const val KEY_BURST_WEIGHT_EXPRESSION = "setting_burst_weight_expression"
        private const val KEY_ENABLE_BURST_ORIGINAL_EYE_REFINE = "setting_enable_burst_original_eye_refine"
        private const val KEY_SYNC_RATING_XMP = "setting_sync_rating_to_xmp"
        private const val KEY_ENABLE_USB_DIRECT = "setting_enable_usb_direct_drive"
        private const val KEY_USB_DIRECT_WRITE_MODE = "setting_usb_direct_write_mode"
        private const val KEY_VOLUME_KEY_ACTION = "setting_volume_key_action"
        private const val KEY_FOCUS_POINT_MODE = "setting_focus_point_display_mode"
        private const val KEY_GITHUB_MIRROR_PREFIX = "setting_github_mirror_prefix"
        private const val KEY_OTG_HEALTH_RECORDS = "otg_health_records_json"
        private const val MAX_STORED_HEALTH_RECORDS = 16
    }

    fun load(): AppSettings {
        return AppSettings(
            themeMode = AppThemeMode.fromId(prefs.getString(KEY_THEME_MODE, null)),
            gridColumns = sanitizeGridColumns(prefs.getInt(KEY_GRID_COLUMNS, 3)),
            linkedDeleteRelated = prefs.getBoolean(KEY_LINKED_DELETE, true),
            rotateLandscapeInPortrait = prefs.getBoolean(KEY_ROTATE_LANDSCAPE, false),
            autoLoadOriginal = prefs.getBoolean(KEY_AUTO_LOAD_ORIGINAL, true),
            enableRatingTools = prefs.getBoolean(KEY_ENABLE_RATING_TOOLS, true),
            enableQuickOneTapRating = prefs.getBoolean(KEY_ENABLE_QUICK_ONE_TAP_RATING, false),
            quickRatingStar = prefs.getInt(KEY_QUICK_RATING_STAR, 5).coerceIn(1, 5),
            autoAdvanceAfterRating = prefs.getBoolean(KEY_AUTO_ADVANCE_AFTER_RATING, false),
            showCompareFlagActions = prefs.getBoolean(KEY_SHOW_COMPARE_FLAG_ACTIONS, true),
            burstDetectionMode = BurstDetectionMode.fromId(prefs.getString(KEY_BURST_DETECTION_MODE, null)),
            enableBurstStacking = prefs.getBoolean(KEY_ENABLE_BURST_STACKING, true),
            enableBurstAutoScoring = prefs.getBoolean(KEY_ENABLE_BURST_AUTO_SCORING, true),
            burstWeightSharpness = prefs.getInt(
                KEY_BURST_WEIGHT_SHARPNESS,
                PortraitWeightPreset.PORTRAIT_BALANCED.sharpness
            ).coerceIn(0, 100),
            burstWeightEyesOpen = prefs.getInt(
                KEY_BURST_WEIGHT_EYES_OPEN,
                PortraitWeightPreset.PORTRAIT_BALANCED.eyesOpen
            ).coerceIn(0, 100),
            burstWeightExpression = prefs.getInt(
                KEY_BURST_WEIGHT_EXPRESSION,
                PortraitWeightPreset.PORTRAIT_BALANCED.expression
            ).coerceIn(0, 100),
            enableBurstOriginalEyeRefine = prefs.getBoolean(KEY_ENABLE_BURST_ORIGINAL_EYE_REFINE, false),
            syncRatingToXmp = prefs.getBoolean(KEY_SYNC_RATING_XMP, true),
            enableUsbDirectDrive = prefs.getBoolean(KEY_ENABLE_USB_DIRECT, false),
            usbDirectWriteMode = UsbDirectWriteMode.fromId(prefs.getString(KEY_USB_DIRECT_WRITE_MODE, null)),
            volumeKeyAction = VolumeKeyAction.fromId(prefs.getString(KEY_VOLUME_KEY_ACTION, null)),
            focusPointDisplayMode = FocusPointDisplayMode.fromId(prefs.getString(KEY_FOCUS_POINT_MODE, null)),
            githubMirrorPrefix = prefs.getString(KEY_GITHUB_MIRROR_PREFIX, "") ?: ""
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_THEME_MODE, settings.themeMode.id)
            .putInt(KEY_GRID_COLUMNS, settings.safeGridColumns)
            .putBoolean(KEY_LINKED_DELETE, settings.linkedDeleteRelated)
            .putBoolean(KEY_ROTATE_LANDSCAPE, settings.rotateLandscapeInPortrait)
            .putBoolean(KEY_AUTO_LOAD_ORIGINAL, settings.autoLoadOriginal)
            .putBoolean(KEY_ENABLE_RATING_TOOLS, settings.enableRatingTools)
            .putBoolean(KEY_ENABLE_QUICK_ONE_TAP_RATING, settings.enableQuickOneTapRating)
            .putInt(KEY_QUICK_RATING_STAR, settings.quickRatingStar.coerceIn(1, 5))
            .putBoolean(KEY_AUTO_ADVANCE_AFTER_RATING, settings.autoAdvanceAfterRating)
            .putBoolean(KEY_SHOW_COMPARE_FLAG_ACTIONS, settings.showCompareFlagActions)
            .putString(KEY_BURST_DETECTION_MODE, settings.burstDetectionMode.id)
            .putBoolean(KEY_ENABLE_BURST_STACKING, settings.enableBurstStacking)
            .putBoolean(KEY_ENABLE_BURST_AUTO_SCORING, settings.enableBurstAutoScoring)
            .putInt(KEY_BURST_WEIGHT_SHARPNESS, settings.burstWeightSharpness.coerceIn(0, 100))
            .putInt(KEY_BURST_WEIGHT_EYES_OPEN, settings.burstWeightEyesOpen.coerceIn(0, 100))
            .putInt(KEY_BURST_WEIGHT_EXPRESSION, settings.burstWeightExpression.coerceIn(0, 100))
            .putBoolean(KEY_ENABLE_BURST_ORIGINAL_EYE_REFINE, settings.enableBurstOriginalEyeRefine)
            .putBoolean(KEY_SYNC_RATING_XMP, settings.syncRatingToXmp)
            .putBoolean(KEY_ENABLE_USB_DIRECT, settings.enableUsbDirectDrive)
            .putString(KEY_USB_DIRECT_WRITE_MODE, settings.usbDirectWriteMode.id)
            .putString(KEY_VOLUME_KEY_ACTION, settings.volumeKeyAction.id)
            .putString(KEY_FOCUS_POINT_MODE, settings.focusPointDisplayMode.id)
            .putString(KEY_GITHUB_MIRROR_PREFIX, settings.githubMirrorPrefix.trim())
            .apply()
    }

    fun saveOtgHealthRecord(record: OtgHealthRecord) {
        val map = loadAllOtgHealthRecords().toMutableMap()
        val key = record.usbVidPid?.takeIf { it.isNotBlank() } ?: "default"
        map[key] = record
        // Retain at most MAX_STORED_HEALTH_RECORDS newest entries
        val trimmed = map.entries
            .sortedByDescending { it.value.timestampMs }
            .take(MAX_STORED_HEALTH_RECORDS)
        val root = JSONObject()
        for ((k, rec) in trimmed) {
            root.put(k, rec.toJsonObject())
        }
        prefs.edit().putString(KEY_OTG_HEALTH_RECORDS, root.toString()).apply()
    }

    fun getOtgHealthRecord(vidPid: String?): OtgHealthRecord? {
        val map = loadAllOtgHealthRecords()
        if (map.isEmpty()) return null
        if (!vidPid.isNullOrBlank()) {
            map[vidPid]?.let { return it }
        }
        return map.values.maxByOrNull { it.timestampMs }
    }

    private fun loadAllOtgHealthRecords(): Map<String, OtgHealthRecord> {
        val raw = prefs.getString(KEY_OTG_HEALTH_RECORDS, null) ?: return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = LinkedHashMap<String, OtgHealthRecord>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = root.optJSONObject(k) ?: continue
                val rec = OtgHealthRecord.fromJsonObject(obj) ?: continue
                result[k] = rec
            }
            result
        }.getOrDefault(emptyMap())
    }
}
