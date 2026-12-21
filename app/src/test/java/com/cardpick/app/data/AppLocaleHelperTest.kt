package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppLocaleHelperTest {

    @Test
    fun fromId_parsesKnownValuesAndFallsBackToSystem() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromId("system"))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.fromId("zh-CN"))
        assertEquals(AppLanguage.EN, AppLanguage.fromId("en"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromId(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromId(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromId("ja-JP"))
    }

    @Test
    fun fromLanguageTag_handlesRegionalVariantsAndUnknowns() {
        assertEquals(AppLanguage.ZH_CN, AppLanguage.fromLanguageTag("zh-CN"))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.fromLanguageTag("zh-Hans-CN"))
        assertEquals(AppLanguage.ZH_CN, AppLanguage.fromLanguageTag("ZH_sg"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag("en"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag("en-US"))
        assertEquals(AppLanguage.EN, AppLanguage.fromLanguageTag("en-GB"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag("  "))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromLanguageTag("fr-FR"))
    }

    @Test
    fun toLocale_mapsProperly() {
        assertNull(AppLanguage.SYSTEM.toLocale())
        assertEquals(Locale.SIMPLIFIED_CHINESE, AppLanguage.ZH_CN.toLocale())
        assertEquals(Locale.ENGLISH, AppLanguage.EN.toLocale())
    }

    @Test
    fun appStrings_returnsFallbackSafelyOnPureJvmWithoutContext() {
        val plain = AppStrings.get(0, "回退文案")
        assertEquals("回退文案", plain)

        val formatted = AppStrings.get(0, "已导入 %1\$d 张", 5)
        assertEquals("已导入 5 张", formatted)

        assertTrue(AppStrings.isZh())
    }
}
