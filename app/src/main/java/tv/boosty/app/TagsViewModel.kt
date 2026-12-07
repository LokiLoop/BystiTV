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

data class TagsUiState(
    val blog: String? = null,
    val creatorName: String? = null,
    val tags: List<BoostyApiClient.Tag> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null,
    val warning: String? = null,
    val needsCreator: Boolean = false
)

class TagsViewModel(private val repository: TagsRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(TagsUiState())
    val uiState: StateFlow<TagsUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null

    init {
        load(forceRefresh = false)
    }

    fun refresh() = load(forceRefresh = true)
    fun retry() = load(forceRefresh = false)

    private fun load(forceRefresh: Boolean) {
        if (_uiState.value.isLoading && loadJob?.isActive == true) return
        if (!repository.hasSession()) {
            _uiState.update {
                it.copy(isLoading = false, error = "Сначала войдите в Boosty через раздел «Главное».")
            }
            return
        }
        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = true, error = null, warning = null) }
        loadJob = viewModelScope.launch {
            try {
                val result = repository.loadTags(forceRefresh)
                _uiState.value = TagsUiState(
                    blog = result.blog,
                    creatorName = result.creatorName,
                    tags = result.tags,
                    isLoading = false,
                    warning = result.warning,
                    needsCreator = result.blog == null
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = failure.message?.takeIf(String::isNotBlank)
                            ?: "Не удалось загрузить теги."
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

class TagsViewModelFactory(
    private val repository: TagsRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (!modelClass.isAssignableFrom(TagsViewModel::class.java)) {
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
        return TagsViewModel(repository) as T
    }
}
