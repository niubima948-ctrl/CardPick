package com.cardpick.app.data

import android.content.Context

enum class BurstDetectionMode(val id: String, val label: String, val description: String) {
    STRICT_BURST_ONLY(
        id = "strict_burst",
        label = "仅真连拍组",
        description = "通过相机快门驱动模式精准识别连拍，快速单拍不归入连拍组"
    ),
    INCLUDE_RAPID_SINGLE(
        id = "include_rapid_single",
        label = "含极短时间快拍",
        description = "除真连拍外，极短时间内连续按下的单张抓拍也归为同组便于对比"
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
}

enum class FocusPointDisplayMode(val id: String, val label: String, val description: String) {
    OFF("off", "关闭", "全屏看图时不显示对焦框"),
    ALWAYS("always", "常驻", "未缩放时常驻极细对焦框，缩放时自动淡出"),
    BREATHING("breathing", "呼吸显示", "切图或呼出工具栏时柔和呼吸提示后自动淡出");

    companion object {
        fun fromId(id: String?): FocusPointDisplayMode {
            return entries.firstOrNull { it.id == id } ?: BREATHING
        }
    }
}

enum class VolumeKeyAction(val id: String, val label: String) {
    NONE("none", "关闭（调节系统音量）"),
    NAVIGATE("navigate", "全屏切换上一张 / 下一张");

    companion object {
        fun fromId(id: String?): VolumeKeyAction {
            return entries.firstOrNull { it.id == id } ?: NONE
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

data class AppSettings(
    val linkedDeleteRelated: Boolean = true,
    val rotateLandscapeInPortrait: Boolean = false,
    val autoLoadOriginal: Boolean = true,
    val enableRatingTools: Boolean = true,
    val showCompareFlagActions: Boolean = true,
    val burstDetectionMode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
    val enableBurstStacking: Boolean = true,
    val enableBurstAutoScoring: Boolean = true,
    val burstWeightSharpness: Int = PortraitWeightPreset.PORTRAIT_BALANCED.sharpness,
    val burstWeightEyesOpen: Int = PortraitWeightPreset.PORTRAIT_BALANCED.eyesOpen,
    val burstWeightExpression: Int = PortraitWeightPreset.PORTRAIT_BALANCED.expression,
    val enableBurstOriginalEyeRefine: Boolean = false,
    val syncRatingToXmp: Boolean = true,
    val enableUsbDirectDrive: Boolean = true,
    val volumeKeyAction: VolumeKeyAction = VolumeKeyAction.NONE,
    val focusPointDisplayMode: FocusPointDisplayMode = FocusPointDisplayMode.BREATHING,
    val githubMirrorPrefix: String = ""
) {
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
        private const val KEY_LINKED_DELETE = "setting_linked_delete_related"
        private const val KEY_ROTATE_LANDSCAPE = "setting_rotate_landscape_in_portrait"
        private const val KEY_AUTO_LOAD_ORIGINAL = "setting_auto_load_original"
        private const val KEY_ENABLE_RATING_TOOLS = "setting_enable_rating_tools"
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
        private const val KEY_VOLUME_KEY_ACTION = "setting_volume_key_action"
        private const val KEY_FOCUS_POINT_MODE = "setting_focus_point_display_mode"
        private const val KEY_GITHUB_MIRROR_PREFIX = "setting_github_mirror_prefix"
    }

    fun load(): AppSettings {
        return AppSettings(
            linkedDeleteRelated = prefs.getBoolean(KEY_LINKED_DELETE, true),
            rotateLandscapeInPortrait = prefs.getBoolean(KEY_ROTATE_LANDSCAPE, false),
            autoLoadOriginal = prefs.getBoolean(KEY_AUTO_LOAD_ORIGINAL, true),
            enableRatingTools = prefs.getBoolean(KEY_ENABLE_RATING_TOOLS, true),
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
            enableUsbDirectDrive = prefs.getBoolean(KEY_ENABLE_USB_DIRECT, true),
            volumeKeyAction = VolumeKeyAction.fromId(prefs.getString(KEY_VOLUME_KEY_ACTION, null)),
            focusPointDisplayMode = FocusPointDisplayMode.fromId(prefs.getString(KEY_FOCUS_POINT_MODE, null)),
            githubMirrorPrefix = prefs.getString(KEY_GITHUB_MIRROR_PREFIX, "") ?: ""
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_LINKED_DELETE, settings.linkedDeleteRelated)
            .putBoolean(KEY_ROTATE_LANDSCAPE, settings.rotateLandscapeInPortrait)
            .putBoolean(KEY_AUTO_LOAD_ORIGINAL, settings.autoLoadOriginal)
            .putBoolean(KEY_ENABLE_RATING_TOOLS, settings.enableRatingTools)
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
            .putString(KEY_VOLUME_KEY_ACTION, settings.volumeKeyAction.id)
            .putString(KEY_FOCUS_POINT_MODE, settings.focusPointDisplayMode.id)
            .putString(KEY_GITHUB_MIRROR_PREFIX, settings.githubMirrorPrefix.trim())
            .apply()
    }
}
