package com.cardpick.app.data

import android.content.Context
import androidx.annotation.StringRes
import com.cardpick.app.R
import org.json.JSONObject

enum class AppThemeMode(
    val id: String,
    @StringRes val labelRes: Int,
    private val defaultLabel: String
) {
    SYSTEM("system", R.string.theme_system_full, "Follow System"),
    LIGHT("light", R.string.theme_light, "Light"),
    DARK("dark", R.string.theme_dark, "Dark");

    val label: String get() = AppStrings.get(labelRes, defaultLabel)

    companion object {
        fun fromId(id: String?): AppThemeMode {
            return entries.firstOrNull { it.id == id } ?: SYSTEM
        }
    }
}

enum class BurstDetectionMode(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    private val defaultLabel: String,
    private val defaultDescription: String
) {
    STRICT_BURST_ONLY(
        id = "strict_burst",
        labelRes = R.string.burst_mode_strict,
        descriptionRes = R.string.burst_mode_strict_desc,
        defaultLabel = "Burst Mode Only",
        defaultDescription = "Group only by camera burst drive metadata, excluding rapid single shots"
    ),
    INCLUDE_RAPID_SINGLE(
        id = "include_rapid_single",
        labelRes = R.string.burst_mode_rapid,
        descriptionRes = R.string.burst_mode_rapid_desc,
        defaultLabel = "Include Rapid Singles",
        defaultDescription = "Also group consecutive single shots taken moments apart"
    );

    val label: String get() = AppStrings.get(labelRes, defaultLabel)
    val description: String get() = AppStrings.get(descriptionRes, defaultDescription)

    companion object {
        fun fromId(id: String?): BurstDetectionMode {
            return entries.firstOrNull { it.id == id } ?: STRICT_BURST_ONLY
        }
    }
}

enum class PortraitWeightPreset(
    val id: String,
    @StringRes val labelRes: Int,
    private val defaultLabel: String,
    val sharpness: Int,
    val eyesOpen: Int,
    val expression: Int
) {
    PORTRAIT_BALANCED("portrait_balanced", R.string.portrait_preset_balanced, "Balanced", 45, 35, 20),
    CANDID_EXPRESSION("candid_expression", R.string.portrait_preset_candid, "Candid", 35, 30, 35),
    PURE_SHARPNESS("pure_sharpness", R.string.portrait_preset_sharpness, "Sharpness", 80, 15, 5);

    val label: String get() = AppStrings.get(labelRes, defaultLabel)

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
        return if (preset != null) {
            AppStrings.get(R.string.portrait_preset_summary, "${preset.label} ($s/$e/$x)", preset.label, s, e, x)
        } else {
            AppStrings.get(R.string.portrait_preset_custom, "Custom (%1\$d/%2\$d/%3\$d)", s, e, x)
        }
    }
}

enum class FocusPointDisplayMode(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    private val defaultLabel: String,
    private val defaultDescription: String
) {
    OFF("off", R.string.focus_mode_off, R.string.focus_mode_off_desc, "Off", "Never show focus box in full-screen"),
    ALWAYS("always", R.string.focus_mode_always, R.string.focus_mode_always_desc, "Always", "Visible at 1x fit, fades out when zoomed"),
    BREATHING("breathing", R.string.focus_mode_breathing, R.string.focus_mode_breathing_desc, "Pulse", "Briefly pulses when switching photos or showing controls");

    val label: String get() = AppStrings.get(labelRes, defaultLabel)
    val description: String get() = AppStrings.get(descriptionRes, defaultDescription)

    companion object {
        fun fromId(id: String?): FocusPointDisplayMode {
            return entries.firstOrNull { it.id == id } ?: BREATHING
        }
    }
}

enum class WatermarkStyle(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    private val defaultLabel: String,
    private val defaultDescription: String
) {
    MINIMAL_PILL(
        id = "minimal_pill",
        labelRes = R.string.wm_style_minimal_pill,
        descriptionRes = R.string.wm_style_minimal_pill_desc,
        defaultLabel = "Minimal Pill",
        defaultDescription = "Compact top-left pill; auto-hides when no look is applied"
    ),
    FLOATING_CENTER(
        id = "floating_center",
        labelRes = R.string.wm_style_floating_center,
        descriptionRes = R.string.wm_style_floating_center_desc,
        defaultLabel = "Floating Center",
        defaultDescription = "Centered brand and look at the bottom without obscuring the frame"
    ),
    GALLERY_FRAME(
        id = "gallery_frame",
        labelRes = R.string.wm_style_gallery_frame,
        descriptionRes = R.string.wm_style_gallery_frame_desc,
        defaultLabel = "Gallery Frame",
        defaultDescription = "Classic white border with top brand mark, italic title, and EXIF"
    ),
    DUAL_CORNER(
        id = "dual_corner",
        labelRes = R.string.wm_style_dual_corner,
        descriptionRes = R.string.wm_style_dual_corner_desc,
        defaultLabel = "Dual Corner",
        defaultDescription = "Brand & EXIF at bottom-left, timestamp at bottom-right, no dark vignette"
    ),
    AMBIENT_FRAME(
        id = "ambient_frame",
        labelRes = R.string.wm_style_ambient_frame,
        descriptionRes = R.string.wm_style_ambient_frame_desc,
        defaultLabel = "Ambient Frame",
        defaultDescription = "Soft ambient glow backdrop with rounded frame and single-line badge"
    ),
    OFF(
        id = "off",
        labelRes = R.string.wm_style_off,
        descriptionRes = R.string.wm_style_off_desc,
        defaultLabel = "Off",
        defaultDescription = "Hide watermark in full-screen preview"
    );

    val label: String get() = AppStrings.get(labelRes, defaultLabel)
    val description: String get() = AppStrings.get(descriptionRes, defaultDescription)

    val isExportable: Boolean get() = this != MINIMAL_PILL && this != OFF

    companion object {
        val EXPORT_STYLES: List<WatermarkStyle> = listOf(
            FLOATING_CENTER,
            GALLERY_FRAME,
            DUAL_CORNER,
            AMBIENT_FRAME
        )

        fun fromId(id: String?): WatermarkStyle {
            return entries.firstOrNull { it.id == id } ?: MINIMAL_PILL
        }
    }
}

enum class WatermarkExportMode(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    private val defaultLabel: String,
    private val defaultDescription: String
) {
    WATERMARK_ONLY(
        id = "watermark_only",
        labelRes = R.string.wm_export_only,
        descriptionRes = R.string.wm_export_only_desc,
        defaultLabel = "Watermark only",
        defaultDescription = "Adds _WM suffix in the same album; keeps originals"
    ),
    ORIGINAL_AND_WATERMARK(
        id = "original_and_watermark",
        labelRes = R.string.wm_export_both,
        descriptionRes = R.string.wm_export_both_desc,
        defaultLabel = "Original + WM",
        defaultDescription = "Imports lossless original plus a _WM copy"
    ),
    WATERMARK_SUBFOLDER(
        id = "watermark_subfolder",
        labelRes = R.string.wm_export_subfolder,
        descriptionRes = R.string.wm_export_subfolder_desc,
        defaultLabel = "WM subfolder",
        defaultDescription = "Saves watermarked copies to CardPick/Watermark"
    );

    val label: String get() = AppStrings.get(labelRes, defaultLabel)
    val description: String get() = AppStrings.get(descriptionRes, defaultDescription)

    companion object {
        fun fromId(id: String?): WatermarkExportMode {
            return entries.firstOrNull { it.id == id } ?: WATERMARK_ONLY
        }
    }
}

enum class WatermarkExportResolution(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    private val defaultLabel: String,
    private val defaultDescription: String,
    val maxLongEdgePx: Int?
) {
    ORIGINAL(
        id = "original",
        labelRes = R.string.wm_res_original,
        descriptionRes = R.string.wm_res_original_desc,
        defaultLabel = "Original",
        defaultDescription = "Full resolution 95% JPG for maximum detail",
        maxLongEdgePx = null
    ),
    LIMIT_4K(
        id = "limit_4k",
        labelRes = R.string.wm_res_4k,
        descriptionRes = R.string.wm_res_4k_desc,
        defaultLabel = "4K Lite",
        defaultDescription = "Caps long edge at 4096px for smaller files and faster sharing",
        maxLongEdgePx = 4096
    );

    val label: String get() = AppStrings.get(labelRes, defaultLabel)
    val description: String get() = AppStrings.get(descriptionRes, defaultDescription)

    companion object {
        fun fromId(id: String?): WatermarkExportResolution {
            return entries.firstOrNull { it.id == id } ?: ORIGINAL
        }
    }
}

enum class WatermarkLookNameLanguage(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    private val defaultLabel: String,
    private val defaultDescription: String
) {
    ENGLISH(
        id = "english",
        labelRes = R.string.wm_look_lang_en,
        descriptionRes = R.string.wm_look_lang_en_desc,
        defaultLabel = "English",
        defaultDescription = "Use original English names for built-in 1-18 looks"
    ),
    CHINESE(
        id = "chinese",
        labelRes = R.string.wm_look_lang_zh,
        descriptionRes = R.string.wm_look_lang_zh_desc,
        defaultLabel = "Chinese",
        defaultDescription = "Use Chinese names for built-in 1-18 looks"
    );

    val label: String get() = AppStrings.get(labelRes, defaultLabel)
    val description: String get() = AppStrings.get(descriptionRes, defaultDescription)

    companion object {
        fun fromId(id: String?): WatermarkLookNameLanguage {
            return entries.firstOrNull { it.id == id } ?: ENGLISH
        }
    }
}

enum class VolumeKeyAction(
    val id: String,
    @StringRes val labelRes: Int,
    private val defaultLabel: String
) {
    NONE("none", R.string.vol_action_none, "Off"),
    NAVIGATE("navigate", R.string.vol_action_navigate, "Previous / Next");

    val label: String get() = AppStrings.get(labelRes, defaultLabel)

    companion object {
        fun fromId(id: String?): VolumeKeyAction {
            return entries.firstOrNull { it.id == id } ?: NONE
        }
    }
}

enum class UsbDirectWriteMode(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    private val defaultLabel: String,
    private val defaultDescription: String
) {
    ALL_VERIFIED(
        id = "all_verified",
        labelRes = R.string.usb_write_all,
        descriptionRes = R.string.usb_write_all_desc,
        defaultLabel = "Verified Direct (Rec.)",
        defaultDescription = "Read-back verified direct writes on USB 2.0/3.0 without system prompts"
    ),
    USB2_ONLY(
        id = "usb2_only",
        labelRes = R.string.usb_write_usb2,
        descriptionRes = R.string.usb_write_usb2_desc,
        defaultLabel = "USB 2.0 Direct Only",
        defaultDescription = "Direct writes for cameras and USB 2.0 readers; system mount for USB 3.0"
    ),
    HANDOFF_ONLY(
        id = "handoff_only",
        labelRes = R.string.usb_write_handoff,
        descriptionRes = R.string.usb_write_handoff_desc,
        defaultLabel = "System Mount (Compat)",
        defaultDescription = "Uses system mount for writing ratings, deleting, and plugin management"
    );

    val label: String get() = AppStrings.get(labelRes, defaultLabel)
    val description: String get() = AppStrings.get(descriptionRes, defaultDescription)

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

enum class ImportFilter(
    @StringRes val labelRes: Int,
    private val defaultLabel: String
) {
    ALL(R.string.filter_import_all, "All"),
    NOT_IMPORTED(R.string.filter_import_not_imported, "Unimported"),
    IMPORTED(R.string.filter_import_imported, "Imported");

    val label: String get() = AppStrings.get(labelRes, defaultLabel)
}

enum class FlagFilter(
    @StringRes val labelRes: Int,
    private val defaultLabel: String
) {
    ALL(R.string.filter_flag_all, "All"),
    PICKED(R.string.filter_flag_picked, "Picked"),
    REJECTED(R.string.filter_flag_rejected, "Rejected");

    val label: String get() = AppStrings.get(labelRes, defaultLabel)
}

fun formatSelectedStarsSummary(stars: Set<Int>): String {
    val sorted = stars.filter { it in 1..5 }.sorted()
    if (sorted.isEmpty()) return ""
    if (sorted.size == 1) return "${sorted.first()}★"
    val isContiguous = sorted.last() - sorted.first() + 1 == sorted.size
    return if (isContiguous) {
        "${sorted.first()}–${sorted.last()}★"
    } else {
        val sep = AppStrings.get(R.string.common_list_separator, ", ")
        sorted.joinToString(sep) { "${it}★" }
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
    val watermarkPreviewStyle: WatermarkStyle = WatermarkStyle.MINIMAL_PILL,
    val watermarkExportMode: WatermarkExportMode = WatermarkExportMode.WATERMARK_ONLY,
    val watermarkExportResolution: WatermarkExportResolution = WatermarkExportResolution.ORIGINAL,
    val watermarkLookNameLanguage: WatermarkLookNameLanguage = WatermarkLookNameLanguage.ENGLISH,
    val githubMirrorPrefix: String = "",
    val autoCheckAppUpdates: Boolean = true,
    val keepScreenOn: Boolean = false,
    val enableHapticFeedback: Boolean = true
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
        private const val KEY_WATERMARK_PREVIEW_STYLE = "setting_watermark_preview_style"
        private const val KEY_WATERMARK_EXPORT_MODE = "setting_watermark_export_mode"
        private const val KEY_WATERMARK_EXPORT_RESOLUTION = "setting_watermark_export_resolution"
        private const val KEY_WATERMARK_LOOK_NAME_LANGUAGE = "setting_watermark_look_name_language"
        private const val KEY_GITHUB_MIRROR_PREFIX = "setting_github_mirror_prefix"
        private const val KEY_AUTO_CHECK_APP_UPDATES = "setting_auto_check_app_updates"
        private const val KEY_LAST_APP_UPDATE_CHECK_MS = "app_update_last_check_ms"
        private const val KEY_IGNORED_APP_UPDATE_TAG = "app_update_ignored_tag"
        private const val KEY_KEEP_SCREEN_ON = "setting_keep_screen_on"
        private const val KEY_ENABLE_HAPTIC_FEEDBACK = "setting_enable_haptic_feedback"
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
            watermarkPreviewStyle = WatermarkStyle.fromId(prefs.getString(KEY_WATERMARK_PREVIEW_STYLE, null)),
            watermarkExportMode = WatermarkExportMode.fromId(prefs.getString(KEY_WATERMARK_EXPORT_MODE, null)),
            watermarkExportResolution = WatermarkExportResolution.fromId(prefs.getString(KEY_WATERMARK_EXPORT_RESOLUTION, null)),
            watermarkLookNameLanguage = WatermarkLookNameLanguage.fromId(prefs.getString(KEY_WATERMARK_LOOK_NAME_LANGUAGE, null)),
            githubMirrorPrefix = prefs.getString(KEY_GITHUB_MIRROR_PREFIX, "") ?: "",
            autoCheckAppUpdates = prefs.getBoolean(KEY_AUTO_CHECK_APP_UPDATES, true),
            keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false),
            enableHapticFeedback = prefs.getBoolean(KEY_ENABLE_HAPTIC_FEEDBACK, true)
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
            .putString(KEY_WATERMARK_PREVIEW_STYLE, settings.watermarkPreviewStyle.id)
            .putString(KEY_WATERMARK_EXPORT_MODE, settings.watermarkExportMode.id)
            .putString(KEY_WATERMARK_EXPORT_RESOLUTION, settings.watermarkExportResolution.id)
            .putString(KEY_WATERMARK_LOOK_NAME_LANGUAGE, settings.watermarkLookNameLanguage.id)
            .putString(KEY_GITHUB_MIRROR_PREFIX, settings.githubMirrorPrefix.trim())
            .putBoolean(KEY_AUTO_CHECK_APP_UPDATES, settings.autoCheckAppUpdates)
            .putBoolean(KEY_KEEP_SCREEN_ON, settings.keepScreenOn)
            .putBoolean(KEY_ENABLE_HAPTIC_FEEDBACK, settings.enableHapticFeedback)
            .apply()
    }

    fun getLastAppUpdateCheckMs(): Long {
        return prefs.getLong(KEY_LAST_APP_UPDATE_CHECK_MS, 0L)
    }

    fun setLastAppUpdateCheckMs(timestampMs: Long) {
        prefs.edit().putLong(KEY_LAST_APP_UPDATE_CHECK_MS, timestampMs).apply()
    }

    fun getIgnoredAppUpdateTag(): String {
        return prefs.getString(KEY_IGNORED_APP_UPDATE_TAG, "") ?: ""
    }

    fun setIgnoredAppUpdateTag(tag: String) {
        prefs.edit().putString(KEY_IGNORED_APP_UPDATE_TAG, tag.trim()).apply()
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
