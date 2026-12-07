package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStateReducerTest {
    @Test
    fun updatesVisualSettingsWithoutChangingPlayerSelection() {
        val initial = SettingsUiState(
            accentColor = 0xFFFF7539.toInt(),
            backgroundStyle = "standard",
            backgroundOverlay = "dark",
            useExternalPlayer = true,
            externalPlayerPackage = "com.example.player"
        )

        val updated = SettingsStateReducer.setAccentColor(initial, 0xFF2878FF.toInt())
            .let { SettingsStateReducer.setBackgroundStyle(it, "aurora") }
            .let { SettingsStateReducer.setBackgroundOverlay(it, "light") }

        assertEquals(0xFF2878FF.toInt(), updated.accentColor)
        assertEquals("aurora", updated.backgroundStyle)
        assertEquals("light", updated.backgroundOverlay)
        assertTrue(updated.useExternalPlayer)
        assertEquals("com.example.player", updated.externalPlayerPackage)
    }

    @Test
    fun selectingBuiltInPlayerClearsExternalPackage() {
        val initial = SettingsUiState(
            useExternalPlayer = true,
            externalPlayerPackage = "com.example.player"
        )

        val updated = SettingsStateReducer.selectBuiltInPlayer(initial)

        assertFalse(updated.useExternalPlayer)
        assertNull(updated.externalPlayerPackage)
    }

    @Test
    fun selectingAskEveryTimeEnablesExternalModeWithoutPinnedPackage() {
        val initial = SettingsUiState(
            useExternalPlayer = true,
            externalPlayerPackage = "com.example.player"
        )

        val updated = SettingsStateReducer.selectAskEveryTime(initial)

        assertTrue(updated.useExternalPlayer)
        assertNull(updated.externalPlayerPackage)
    }

    @Test
    fun selectingExternalPlayerStoresItsPackage() {
        val updated = SettingsStateReducer.selectExternalPlayer(
            SettingsUiState(),
            "com.example.player"
        )

        assertTrue(updated.useExternalPlayer)
        assertEquals("com.example.player", updated.externalPlayerPackage)
    }
}
