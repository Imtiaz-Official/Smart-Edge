package com.imi.smartedge.sidebar.panel

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

object LocaleHelper {
    private const val PREFS_NAME = "side_panel_prefs"
    private const val KEY_LANGUAGE = "app_language"

    fun onAttach(context: Context): Context {
        val lang = getPersistedLanguage(context)
        return updateContextLocale(context, lang)
    }

    fun setLocale(context: Context, language: String): Context {
        persistLanguage(context, language)

        // 1. AndroidX / AppCompat official locale management (API 14-34)
        val appLocale = LocaleListCompat.forLanguageTags(language)
        AppCompatDelegate.setApplicationLocales(appLocale)

        // 2. Direct configuration update for non-Activity context & background services
        return updateContextLocale(context, language)
    }

    private val SUPPORTED_LANGUAGES = setOf(
        "en", "ru", "es", "pt", "fr", "de", "tr", "uk", "zh-CN", "ja", "bn", "hi", "id", "vi"
    )

    fun getLanguageDisplayName(language: String): String = when {
        language == "ru" -> "Русский"
        language == "es" -> "Español"
        language == "pt" -> "Português"
        language == "fr" -> "Français"
        language == "de" -> "Deutsch"
        language == "tr" -> "Türkçe"
        language == "uk" -> "Українська"
        language.startsWith("zh", ignoreCase = true) -> "简体中文"
        language == "ja" -> "日本語"
        language == "bn" -> "বাংলা"
        language == "hi" -> "हिन्दी"
        language == "id" || language == "in" -> "Bahasa Indonesia"
        language == "vi" -> "Tiếng Việt"
        else -> "English"
    }

    fun getPersistedLanguage(context: Context): String {
        // First check our unified preferences
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_LANGUAGE, null)
        if (!saved.isNullOrEmpty()) return saved

        // Fallback to legacy panel_prefs key if present from earlier migration
        val legacy = context.getSharedPreferences("panel_prefs", Context.MODE_PRIVATE)
            .getString("Locale.Helper.Selected.Language", null)
        if (!legacy.isNullOrEmpty()) {
            persistLanguage(context, legacy)
            return legacy
        }

        // Fallback to AppCompatDelegate if set
        val appLocales = AppCompatDelegate.getApplicationLocales()
        if (!appLocales.isEmpty) {
            val tag = appLocales.toLanguageTags()
            if (tag.isNotEmpty()) {
                val primary = tag.split(",")[0]
                return normalizeLanguageTag(primary)
            }
        }

        // Fallback to system locale if supported, else "en"
        val sysLang = normalizeSystemLocale(Locale.getDefault())
        return if (sysLang in SUPPORTED_LANGUAGES) sysLang else "en"
    }

    private fun normalizeLanguageTag(tag: String): String = when {
        tag.equals("in", ignoreCase = true) || tag.equals("id", ignoreCase = true) -> "id"
        tag.startsWith("zh", ignoreCase = true) -> "zh-CN"
        else -> tag
    }

    private fun normalizeSystemLocale(locale: Locale): String = when (locale.language) {
        "in", "id" -> "id"
        "zh" -> if (locale.country in setOf("TW", "HK", "MO") || locale.script == "Hant") "en" else "zh-CN"
        else -> locale.language
    }

    private fun persistLanguage(context: Context, language: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_LANGUAGE, language).apply()
    }

    fun resetToSystemDefault(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_LANGUAGE)
            .remove("Locale.Helper.Selected.Language")
            .commit()
        context.getSharedPreferences("panel_prefs", Context.MODE_PRIVATE).edit()
            .remove("Locale.Helper.Selected.Language")
            .commit()
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
    }

    fun updateContextLocale(context: Context, language: String): Context {
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)

        val res = context.resources
        val config = Configuration(res.configuration)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val localeList = LocaleList(locale)
            LocaleList.setDefault(localeList)
            config.setLocales(localeList)
        } else {
            @Suppress("DEPRECATION")
            config.locale = locale
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            config.setLayoutDirection(locale)
        }

        @Suppress("DEPRECATION")
        res.updateConfiguration(config, res.displayMetrics)

        return context.createConfigurationContext(config)
    }
}
