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

data class SubscriptionsUiState(
    val creators: List<BoostyApiClient.Creator> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null
)

class SubscriptionsViewModel(
    private val repository: CatalogRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(SubscriptionsUiState())
    val uiState: StateFlow<SubscriptionsUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private var initialLoadStarted = false

    init {
        loadInitial()
    }

    fun loadInitial() {
        if (initialLoadStarted) return
        initialLoadStarted = true
        refresh()
    }

    fun refresh() {
        if (!repository.hasSession()) {
            loadJob?.cancel()
            _uiState.value = SubscriptionsUiState(
                isLoading = false,
                error = "Сначала войдите в Boosty через раздел «Главное»."
            )
            return
        }
        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = true, error = null) }
        loadJob = viewModelScope.launch {
            try {
                val creators = repository.loadSubscriptions()
                _uiState.value = SubscriptionsUiState(
                    creators = creators,
                    isLoading = false
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = failure.message?.takeIf(String::isNotBlank)
                            ?: "Не удалось загрузить подписки"
                    )
                }
            }
        }
    }

    override fun onCleared() {
        loadJob?.cancel()
        super.onCleared()
    }
}

class SubscriptionsViewModelFactory(
    private val repository: CatalogRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (!modelClass.isAssignableFrom(SubscriptionsViewModel::class.java)) {
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
        return SubscriptionsViewModel(repository) as T
    }
}
