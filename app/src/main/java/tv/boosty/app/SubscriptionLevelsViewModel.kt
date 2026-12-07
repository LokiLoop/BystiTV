package tv.boosty.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SubscriptionLevelsUiState(
    val levels: List<CreatorSubscriptionLevel> = emptyList(),
    val selectedLevelId: String? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    val isCheckingSubscription: Boolean = true,
    val subscriptionKnown: Boolean = false,
    val isSubscribed: Boolean = false,
    val isPinned: Boolean = false,
    val verificationError: String? = null
)

class SubscriptionLevelsViewModel(
    private val repository: CatalogRepository,
    private val favorites: FavoriteCreatorsRepository,
    private val blog: String
) : ViewModel() {
    private val creatorId = FavoriteCreatorsRepository.canonicalCreatorId(blog)
    private val _uiState = MutableStateFlow(SubscriptionLevelsUiState())
    val uiState: StateFlow<SubscriptionLevelsUiState> = _uiState.asStateFlow()

    private var levelsJob: Job? = null
    private var verificationJob: Job? = null

    init {
        loadLevels()
        verifySubscription()
    }

    fun loadLevels() {
        levelsJob?.cancel()
        _uiState.update { it.copy(isLoading = true, error = null) }
        levelsJob = viewModelScope.launch {
            try {
                val levels = repository.loadSubscriptionLevels(blog)
                _uiState.update {
                    it.copy(
                        levels = levels,
                        selectedLevelId = it.selectedLevelId?.takeIf { id -> levels.any { level -> level.id == id } }
                            ?: levels.firstOrNull()?.id,
                        isLoading = false,
                        error = null
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = failure.message?.takeIf(String::isNotBlank)
                            ?: "Не удалось загрузить уровни подписки"
                    )
                }
            }
        }
    }

    fun selectLevel(levelId: String) {
        if (_uiState.value.levels.none { it.id == levelId }) return
        _uiState.update { it.copy(selectedLevelId = levelId) }
    }

    fun verifySubscription() {
        verificationJob?.cancel()
        _uiState.update {
            it.copy(isCheckingSubscription = true, subscriptionKnown = false, verificationError = null)
        }
        verificationJob = viewModelScope.launch {
            try {
                val subscriptions = repository.loadSubscriptions()
                val merged = favorites.mergeSubscriptions(subscriptions)
                val favorite = merged.firstOrNull { it.id == creatorId }
                _uiState.update {
                    it.copy(
                        isCheckingSubscription = false,
                        subscriptionKnown = true,
                        isSubscribed = favorite?.isSubscribed == true,
                        isPinned = favorite?.isPinned == true,
                        verificationError = null
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _uiState.update {
                    it.copy(
                        isCheckingSubscription = false,
                        subscriptionKnown = false,
                        verificationError = failure.message?.takeIf(String::isNotBlank)
                            ?: "Не удалось проверить подписку"
                    )
                }
            }
        }
    }

    override fun onCleared() {
        levelsJob?.cancel()
        verificationJob?.cancel()
        super.onCleared()
    }
}

class SubscriptionLevelsViewModelFactory(
    private val repository: CatalogRepository,
    private val favorites: FavoriteCreatorsRepository,
    private val blog: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (!modelClass.isAssignableFrom(SubscriptionLevelsViewModel::class.java)) {
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
        return SubscriptionLevelsViewModel(repository, favorites, blog) as T
    }
}
