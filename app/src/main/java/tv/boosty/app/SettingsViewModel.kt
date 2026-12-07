package tv.boosty.app

import tv.boosty.settings.SettingsRepository

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Observable snapshot of user-facing settings.
 * Values are initialized from the existing SharedPreferences keys, preserving upgrades.
 */
data class SettingsUiState(
    val accentColor: Int = DEFAULT_ACCENT_COLOR,
    val backgroundStyle: String = SettingsRepository.DEFAULT_BACKGROUND,
    val backgroundOverlay: String? = null,
    val useExternalPlayer: Boolean = false,
    val externalPlayerPackage: String? = null
) {
    companion object {
        const val DEFAULT_ACCENT_COLOR: Int = -1
    }
}

/**
 * Pure state transitions kept separate from Android persistence so they can be unit-tested.
 */
internal object SettingsStateReducer {
    fun setAccentColor(state: SettingsUiState, value: Int) =
        state.copy(accentColor = value)

    fun setBackgroundStyle(state: SettingsUiState, value: String) =
        state.copy(backgroundStyle = value)

    fun setBackgroundOverlay(state: SettingsUiState, value: String) =
        state.copy(backgroundOverlay = value)

    fun selectBuiltInPlayer(state: SettingsUiState) = state.copy(
        useExternalPlayer = false,
        externalPlayerPackage = null
    )

    fun selectAskEveryTime(state: SettingsUiState) = state.copy(
        useExternalPlayer = true,
        externalPlayerPackage = null
    )

    fun selectExternalPlayer(state: SettingsUiState, packageName: String) = state.copy(
        useExternalPlayer = true,
        externalPlayerPackage = packageName
    )
}

/**
 * Lifecycle-aware settings state holder.
 * SharedPreferences.apply() persists asynchronously; the in-memory state is updated immediately.
 */
class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private fun loadInitialState(): SettingsUiState = SettingsUiState(
        accentColor = repository.accentColor(android.graphics.Color.rgb(255, 92, 0)),
        backgroundStyle = repository.backgroundStyle(),
        backgroundOverlay = repository.backgroundOverlay(),
        useExternalPlayer = repository.useExternalPlayer(),
        externalPlayerPackage = repository.externalPlayerPackage()
    )

    fun accentColor(defaultValue: Int): Int =
        if (_uiState.value.accentColor == SettingsUiState.DEFAULT_ACCENT_COLOR) defaultValue
        else _uiState.value.accentColor

    fun setAccentColor(value: Int) {
        repository.setAccentColor(value)
        _uiState.value = SettingsStateReducer.setAccentColor(_uiState.value, value)
    }

    fun backgroundStyle(): String = _uiState.value.backgroundStyle

    fun setBackgroundStyle(value: String) {
        repository.setBackgroundStyle(value)
        _uiState.value = SettingsStateReducer.setBackgroundStyle(_uiState.value, value)
    }

    fun backgroundOverlay(): String? = _uiState.value.backgroundOverlay

    fun setBackgroundOverlay(value: String) {
        repository.setBackgroundOverlay(value)
        _uiState.value = SettingsStateReducer.setBackgroundOverlay(_uiState.value, value)
    }

    fun useExternalPlayer(): Boolean = _uiState.value.useExternalPlayer
    fun externalPlayerPackage(): String? = _uiState.value.externalPlayerPackage

    fun selectBuiltInPlayer() {
        repository.selectBuiltInPlayer()
        _uiState.value = SettingsStateReducer.selectBuiltInPlayer(_uiState.value)
    }

    fun selectAskEveryTime() {
        repository.selectAskEveryTime()
        _uiState.value = SettingsStateReducer.selectAskEveryTime(_uiState.value)
    }

    fun selectExternalPlayer(packageName: String) {
        repository.selectExternalPlayer(packageName)
        _uiState.value = SettingsStateReducer.selectExternalPlayer(_uiState.value, packageName)
    }
}
