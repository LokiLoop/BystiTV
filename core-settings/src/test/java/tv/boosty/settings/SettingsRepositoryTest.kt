package tv.boosty.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {
    @Test
    fun readsLegacyDefaultsWhenNoValuesHaveBeenStored() {
        val repository = SettingsRepository(InMemorySettingsPreferences())

        assertEquals(0xFF123456.toInt(), repository.accentColor(0xFF123456.toInt()))
        assertEquals(SettingsRepository.DEFAULT_BACKGROUND, repository.backgroundStyle())
        assertNull(repository.backgroundOverlay())
        assertFalse(repository.useExternalPlayer())
        assertNull(repository.externalPlayerPackage())
    }

    @Test
    fun persistsVisualSettingsUsingExistingPreferenceKeys() {
        val preferences = InMemorySettingsPreferences()
        val repository = SettingsRepository(preferences)

        repository.setAccentColor(0xFF2878FF.toInt())
        repository.setBackgroundStyle("aurora")
        repository.setBackgroundOverlay("light")

        assertEquals(0xFF2878FF.toInt(), preferences.values[SettingsRepository.KEY_ACCENT])
        assertEquals("aurora", preferences.values[SettingsRepository.KEY_BACKGROUND])
        assertEquals("light", preferences.values[SettingsRepository.KEY_BACKGROUND_OVERLAY])
        assertEquals(0xFF2878FF.toInt(), repository.accentColor(0))
        assertEquals("aurora", repository.backgroundStyle())
        assertEquals("light", repository.backgroundOverlay())
    }

    @Test
    fun builtInPlayerSelectionDisablesExternalPlayerAndRemovesOldPackage() {
        val preferences = InMemorySettingsPreferences().apply {
            values[SettingsRepository.KEY_USE_EXTERNAL_PLAYER] = true
            values[SettingsRepository.KEY_EXTERNAL_PLAYER_PACKAGE] = "com.example.player"
        }
        val repository = SettingsRepository(preferences)

        repository.selectBuiltInPlayer()

        assertFalse(repository.useExternalPlayer())
        assertNull(repository.externalPlayerPackage())
        assertFalse(preferences.values.containsKey(SettingsRepository.KEY_EXTERNAL_PLAYER_PACKAGE))
    }

    @Test
    fun askEveryTimeEnablesExternalModeWithoutKeepingPinnedPackage() {
        val preferences = InMemorySettingsPreferences().apply {
            values[SettingsRepository.KEY_EXTERNAL_PLAYER_PACKAGE] = "com.example.player"
        }
        val repository = SettingsRepository(preferences)

        repository.selectAskEveryTime()

        assertTrue(repository.useExternalPlayer())
        assertNull(repository.externalPlayerPackage())
        assertFalse(preferences.values.containsKey(SettingsRepository.KEY_EXTERNAL_PLAYER_PACKAGE))
    }

    @Test
    fun selectingExternalPlayerPersistsModeAndPackageTogether() {
        val preferences = InMemorySettingsPreferences()
        val repository = SettingsRepository(preferences)

        repository.selectExternalPlayer("com.example.player")

        assertTrue(repository.useExternalPlayer())
        assertEquals("com.example.player", repository.externalPlayerPackage())
    }

    @Test
    fun privacySwitchesDefaultToRecordingAndPersist() {
        val preferences = InMemorySettingsPreferences()
        val repository = SettingsRepository(preferences)

        assertTrue(repository.recordHistory())
        assertTrue(repository.recordProgress())

        repository.setRecordHistory(false)
        repository.setRecordProgress(false)

        assertFalse(repository.recordHistory())
        assertFalse(repository.recordProgress())
        assertEquals(false, preferences.values[SettingsRepository.KEY_RECORD_HISTORY])
        assertEquals(false, preferences.values[SettingsRepository.KEY_RECORD_PROGRESS])
    }

    @Test
    fun languageDefaultsToRussianAndPersistsEnglish() {
        val preferences = InMemorySettingsPreferences()
        val repository = SettingsRepository(preferences)

        assertEquals("ru", repository.language())
        repository.setLanguage("en")
        assertEquals("en", repository.language())
        assertEquals("en", preferences.values[SettingsRepository.KEY_LANGUAGE])
    }

    @Test
    fun sidebarSectionsDefaultToNullAndPersistCustomValue() {
        val preferences = InMemorySettingsPreferences()
        val repository = SettingsRepository(preferences)

        assertNull(repository.sidebarSections())

        repository.setSidebarSections("Home,Catalog,History,Settings")
        assertEquals("Home,Catalog,History,Settings", repository.sidebarSections())
        assertEquals("Home,Catalog,History,Settings", preferences.values[SettingsRepository.KEY_SIDEBAR_SECTIONS])
    }

    @Test
    fun sidebarCompactDefaultsToFalseAndPersists() {
        val preferences = InMemorySettingsPreferences()
        val repository = SettingsRepository(preferences)

        assertFalse(repository.sidebarCompact())

        repository.setSidebarCompact(true)
        assertTrue(repository.sidebarCompact())
        assertEquals(true, preferences.values[SettingsRepository.KEY_SIDEBAR_COMPACT])
    }
}

private class InMemorySettingsPreferences : SettingsPreferences {
    val values = mutableMapOf<String, Any>()

    override fun getInt(key: String, defaultValue: Int): Int =
        values[key] as? Int ?: defaultValue

    override fun putInt(key: String, value: Int) {
        values[key] = value
    }

    override fun getString(key: String, defaultValue: String?): String? =
        values[key] as? String ?: defaultValue

    override fun putString(key: String, value: String) {
        values[key] = value
    }

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        values[key] as? Boolean ?: defaultValue

    override fun putBoolean(key: String, value: Boolean) {
        values[key] = value
    }

    override fun putPlayerSelection(useExternalPlayer: Boolean, packageName: String?) {
        values[SettingsRepository.KEY_USE_EXTERNAL_PLAYER] = useExternalPlayer
        if (packageName == null) {
            values.remove(SettingsRepository.KEY_EXTERNAL_PLAYER_PACKAGE)
        } else {
            values[SettingsRepository.KEY_EXTERNAL_PLAYER_PACKAGE] = packageName
        }
    }
}
