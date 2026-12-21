package com.cardpick.app.data

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.annotation.StringRes
import com.cardpick.app.R
import java.util.Locale

enum class AppLanguage(
    val id: String,
    val languageTag: String?,
    @StringRes val labelRes: Int
) {
    SYSTEM("system", null, R.string.language_follow_system),
    ZH_CN("zh-CN", "zh-CN", R.string.language_zh_cn),
    EN("en", "en", R.string.language_en);

    fun toLocale(): Locale? = when (this) {
        SYSTEM -> null
        ZH_CN -> Locale.SIMPLIFIED_CHINESE
        EN -> Locale.ENGLISH
    }

    companion object {
        fun fromId(id: String?): AppLanguage {
            return entries.firstOrNull { it.id == id } ?: SYSTEM
        }

        fun fromLanguageTag(tag: String?): AppLanguage {
            if (tag.isNullOrBlank()) return SYSTEM
            val lower = tag.lowercase(Locale.US)
            return when {
                lower.startsWith("zh") -> ZH_CN
                lower.startsWith("en") -> EN
                else -> SYSTEM
            }
        }
    }
}

object AppLocaleHelper {
    private const val PREFS_NAME = "cardpick_prefs"
    private const val KEY_APP_LANGUAGE = "app_language"

    private data class CachedLocaleContext(
        val baseLocaleTag: String,
        val overrideLanguage: AppLanguage,
        val context: Context,
        val isZh: Boolean
    )

    @Volatile
    private var cachedSelectedLanguage: AppLanguage? = null

    @Volatile
    private var cachedLocaleContext: CachedLocaleContext? = null

    fun invalidateCache() {
        cachedSelectedLanguage = null
        cachedLocaleContext = null
    }

    fun getCurrentLanguage(context: Context): AppLanguage {
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = context.getSystemService(LocaleManager::class.java)
            val locales = lm?.applicationLocales
            if (locales == null || locales.isEmpty) {
                AppLanguage.SYSTEM
            } else {
                AppLanguage.fromLanguageTag(locales[0]?.toLanguageTag())
            }
        } else {
            val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.id)
            AppLanguage.fromId(saved)
        }
        if (cachedSelectedLanguage != resolved) {
            cachedSelectedLanguage = resolved
            cachedLocaleContext = null
        }
        return resolved
    }

    fun applyLanguage(activity: Activity, language: AppLanguage) {
        activity.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_LANGUAGE, language.id)
            .apply()

        cachedSelectedLanguage = language
        cachedLocaleContext = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val lm = activity.getSystemService(LocaleManager::class.java)
            lm?.applicationLocales = when (language) {
                AppLanguage.SYSTEM -> LocaleList.getEmptyLocaleList()
                AppLanguage.ZH_CN -> LocaleList.forLanguageTags("zh-CN")
                AppLanguage.EN -> LocaleList.forLanguageTags("en")
            }
        } else {
            val targetLocale = language.toLocale() ?: Locale.getDefault()
            Locale.setDefault(targetLocale)
            activity.recreate()
        }
    }

    fun wrapContext(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return base
        }
        val saved = base.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.id)
        val language = AppLanguage.fromId(saved)
        cachedSelectedLanguage = language
        val locale = language.toLocale() ?: return base
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    private fun resolveCached(context: Context): CachedLocaleContext {
        val appCtx = context.applicationContext ?: context
        val baseLocale = appCtx.resources.configuration.locales[0] ?: Locale.getDefault()
        val baseLocaleTag = baseLocale.toLanguageTag()
        val overrideLanguage = cachedSelectedLanguage ?: getCurrentLanguage(appCtx)

        val existing = cachedLocaleContext
        if (existing != null &&
            existing.overrideLanguage == overrideLanguage &&
            existing.baseLocaleTag == baseLocaleTag
        ) {
            return existing
        }

        val targetLocale = overrideLanguage.toLocale()
        val resolvedContext = if (targetLocale != null &&
            !baseLocale.language.equals(targetLocale.language, ignoreCase = true)
        ) {
            val config = Configuration(appCtx.resources.configuration)
            config.setLocale(targetLocale)
            config.setLocales(LocaleList(targetLocale))
            appCtx.createConfigurationContext(config)
        } else {
            appCtx
        }

        val effectiveLocale = targetLocale ?: baseLocale
        val entry = CachedLocaleContext(
            baseLocaleTag = baseLocaleTag,
            overrideLanguage = overrideLanguage,
            context = resolvedContext,
            isZh = effectiveLocale.language.equals("zh", ignoreCase = true)
        )
        cachedLocaleContext = entry
        return entry
    }

    fun localizedContext(context: Context): Context = resolveCached(context).context

    fun isZhLocale(context: Context?): Boolean {
        if (context == null) return true
        return resolveCached(context).isZh
    }
}

object AppStrings {
    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        AppLocaleHelper.invalidateCache()
    }

    fun get(@StringRes resId: Int, fallback: String): String {
        val ctx = appContext ?: return fallback
        return runCatching {
            AppLocaleHelper.localizedContext(ctx).getString(resId)
        }.getOrDefault(fallback)
    }

    fun get(@StringRes resId: Int, fallback: String, vararg args: Any): String {
        val ctx = appContext
        if (ctx != null) {
            val resolved = runCatching {
                AppLocaleHelper.localizedContext(ctx).getString(resId, *args)
            }.getOrNull()
            if (resolved != null) return resolved
        }
        return if (args.isEmpty()) {
            fallback
        } else {
            runCatching { String.format(Locale.US, fallback, *args) }.getOrDefault(fallback)
        }
    }

    fun isZh(): Boolean = AppLocaleHelper.isZhLocale(appContext)
}
