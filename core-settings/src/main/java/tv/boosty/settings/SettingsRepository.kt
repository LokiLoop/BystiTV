package tv.boosty.settings

import android.content.Context
import android.content.SharedPreferences

/**
 * Small persistence boundary that keeps repository behavior testable without Android runtime.
 * Player mode is written as one operation to preserve the previous atomic preference update.
 */
internal interface SettingsPreferences {
    fun getInt(key: String, defaultValue: Int): Int
    fun putInt(key: String, value: Int)
    fun getString(key: String, defaultValue: String?): String?
    fun putString(key: String, value: String)
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
    fun putPlayerSelection(useExternalPlayer: Boolean, packageName: String?)
}

private class SharedPreferencesSettingsPreferences(
    private val preferences: SharedPreferences
) : SettingsPreferences {
    override fun getInt(key: String, defaultValue: Int): Int =
        preferences.getInt(key, defaultValue)

    override fun putInt(key: String, value: Int) {
        preferences.edit().putInt(key, value).apply()
    }

    override fun getString(key: String, defaultValue: String?): String? =
        preferences.getString(key, defaultValue)

    override fun putString(key: String, value: String) {
        preferences.edit().putString(key, value).apply()
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        preferences.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        preferences.edit().putBoolean(key, value).apply()
    }

    override fun putPlayerSelection(useExternalPlayer: Boolean, packageName: String?) {
        preferences.edit().apply {
            putBoolean(SettingsRepository.KEY_USE_EXTERNAL_PLAYER, useExternalPlayer)
            if (packageName == null) {
                remove(SettingsRepository.KEY_EXTERNAL_PLAYER_PACKAGE)
            } else {
                putString(SettingsRepository.KEY_EXTERNAL_PLAYER_PACKAGE, packageName)
            }
        }.apply()
    }
}

/**
 * Single source of truth for user-facing application settings.
 *
 * Existing preference file and keys are intentionally preserved for backward compatibility.
 */
class SettingsRepository internal constructor(
    private val preferences: SettingsPreferences
) {
    constructor(context: Context) : this(
        SharedPreferencesSettingsPreferences(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        )
    )

    fun accentColor(defaultValue: Int): Int =
        preferences.getInt(KEY_ACCENT, defaultValue)

    fun setAccentColor(value: Int) {
        preferences.putInt(KEY_ACCENT, value)
    }

    fun backgroundStyle(): String =
        preferences.getString(KEY_BACKGROUND, DEFAULT_BACKGROUND) ?: DEFAULT_BACKGROUND

    fun setBackgroundStyle(value: String) {
        preferences.putString(KEY_BACKGROUND, value)
    }

    fun backgroundOverlay(): String? =
        preferences.getString(KEY_BACKGROUND_OVERLAY, null)

    fun setBackgroundOverlay(value: String) {
        preferences.putString(KEY_BACKGROUND_OVERLAY, value)
    }

    /** Whole-app background palette id (see [BystiBackgroundTheme]). */
    fun appTheme(): String =
        preferences.getString(KEY_APP_THEME, DEFAULT_APP_THEME) ?: DEFAULT_APP_THEME

    fun setAppTheme(value: String) {
        preferences.putString(KEY_APP_THEME, value)
    }

    /** Card scale in percent, 80..130. Stored as Int to keep the existing preference boundary. */
    fun cardScalePercent(): Int =
        preferences.getInt(KEY_CARD_SCALE, DEFAULT_CARD_SCALE).coerceIn(MIN_CARD_SCALE, MAX_CARD_SCALE)

    fun setCardScalePercent(value: Int) {
        preferences.putInt(KEY_CARD_SCALE, value.coerceIn(MIN_CARD_SCALE, MAX_CARD_SCALE))
    }


    fun language(): String =
        preferences.getString(KEY_LANGUAGE, "ru")?.takeIf { it == "en" } ?: "ru"

    fun setLanguage(value: String) {
        preferences.putString(KEY_LANGUAGE, if (value == "en") "en" else "ru")
    }

    /** Privacy switches. Defaults preserve the previous always-on behaviour. */
    fun recordHistory(): Boolean =
        preferences.getBoolean(KEY_RECORD_HISTORY, true)

    fun setRecordHistory(value: Boolean) {
        preferences.putBoolean(KEY_RECORD_HISTORY, value)
    }

    fun recordProgress(): Boolean =
        preferences.getBoolean(KEY_RECORD_PROGRESS, true)

    fun setRecordProgress(value: Boolean) {
        preferences.putBoolean(KEY_RECORD_PROGRESS, value)
    }

    fun useExternalPlayer(): Boolean =
        preferences.getBoolean(KEY_USE_EXTERNAL_PLAYER, false)

    fun externalPlayerPackage(): String? =
        preferences.getString(KEY_EXTERNAL_PLAYER_PACKAGE, null)

    fun selectBuiltInPlayer() {
        preferences.putPlayerSelection(useExternalPlayer = false, packageName = null)
    }

    fun selectAskEveryTime() {
        preferences.putPlayerSelection(useExternalPlayer = true, packageName = null)
    }

    fun selectExternalPlayer(packageName: String) {
        preferences.putPlayerSelection(useExternalPlayer = true, packageName = packageName)
    }

    /** Comma-separated sidebar section ids in user order. Empty/null means default. */
    fun sidebarSections(): String? = preferences.getString(KEY_SIDEBAR_SECTIONS, null)

    fun setSidebarSections(value: String) {
        preferences.putString(KEY_SIDEBAR_SECTIONS, value)
    }

    /** Compact sidebar: icons-only, fixed narrow width (no animation). */
    fun sidebarCompact(): Boolean = preferences.getBoolean(KEY_SIDEBAR_COMPACT, false)

    fun setSidebarCompact(value: Boolean) {
        preferences.putBoolean(KEY_SIDEBAR_COMPACT, value)
    }

    companion object {
        const val PREFS_NAME = "boosty_tv_preferences"
        const val KEY_ACCENT = "accent_color"
        const val KEY_BACKGROUND = "background_style"
        const val KEY_BACKGROUND_OVERLAY = "background_overlay"
        const val KEY_USE_EXTERNAL_PLAYER = "use_external_player"
        const val KEY_EXTERNAL_PLAYER_PACKAGE = "external_player_package"
        const val KEY_APP_THEME = "app_theme"
        const val KEY_CARD_SCALE = "card_scale_percent"
        const val KEY_RECORD_HISTORY = "record_history_v1"
        const val KEY_RECORD_PROGRESS = "record_progress_v1"
        const val KEY_LANGUAGE = "ui_language"
        const val KEY_SIDEBAR_SECTIONS = "sidebar_sections_v1"
        const val KEY_SIDEBAR_COMPACT = "sidebar_compact_v1"
        const val DEFAULT_BACKGROUND = "standard"
        const val DEFAULT_APP_THEME = "obsidian"
        const val DEFAULT_CARD_SCALE = 100
        const val MIN_CARD_SCALE = 90
        const val MAX_CARD_SCALE = 120
        const val DEFAULT_ACCENT = -1 // Caller supplies the legacy Boosty default.
    }
}
