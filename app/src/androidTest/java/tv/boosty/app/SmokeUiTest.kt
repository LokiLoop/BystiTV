package tv.boosty.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibrarySmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComposeHistoryActivity>()

    @Test
    fun libraryTabsAreAvailable() {
        rule.onNodeWithText("БИБЛИОТЕКА").assertIsDisplayed()
        rule.onNodeWithText("Продолжить").assertIsDisplayed()
        rule.onNodeWithText("История").assertIsDisplayed()
        rule.onNodeWithText("Позже").assertIsDisplayed()
        rule.onNodeWithText("Избранное").assertIsDisplayed()
        rule.onNodeWithText("Очередь").assertIsDisplayed()
    }
}

@RunWith(AndroidJUnit4::class)
class SettingsSmokeTest {
    @get:Rule
    val rule = createAndroidComposeRule<BystiSettingsActivity>()

    @Test
    fun mainSettingsSectionsAreAvailable() {
        rule.onNodeWithText("ОСНОВНОЙ ЦВЕТ").assertIsDisplayed()
        rule.onNodeWithText("ФОН ПРИЛОЖЕНИЯ").assertIsDisplayed()
    }
}
