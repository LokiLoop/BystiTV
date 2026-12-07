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

data class CommentsUiState(
    val comments: List<BoostyComment> = emptyList(),
    val nextOffset: Long? = null,
    val hasNext: Boolean = false,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: String? = null
)

class CommentsViewModel(
    private val repository: CatalogRepository,
    private val blog: String,
    private val postId: String
) : ViewModel() {
    private val _uiState = MutableStateFlow(CommentsUiState())
    val uiState: StateFlow<CommentsUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null
    private val requestedOffsets = mutableSetOf<Long>()

    init { refresh() }

    fun refresh() {
        requestedOffsets.clear()
        loadPage(null, false)
    }

    fun loadNextPage() {
        val state = _uiState.value
        val offset = state.nextOffset ?: return
        if (!state.hasNext || state.isLoading || state.isLoadingMore || offset in requestedOffsets) return
        requestedOffsets += offset
        loadPage(offset, true)
    }

    private fun loadPage(offset: Long?, append: Boolean) {
        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = !append, isLoadingMore = append, error = null) }
        loadJob = viewModelScope.launch {
            try {
                val page = repository.loadComments(blog, postId, offset)
                _uiState.update { current ->
                    val merged = (if (append) current.comments else emptyList()) + page.items
                    val unique = merged.distinctBy { it.id }
                    current.copy(
                        comments = unique,
                        nextOffset = page.nextOffset,
                        hasNext = page.hasNext && page.nextOffset != null,
                        isLoading = false,
                        isLoadingMore = false,
                        error = null
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (offset != null) requestedOffsets.remove(offset)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = failure.message?.takeIf(String::isNotBlank) ?: "Не удалось загрузить комментарии"
                    )
                }
            }
        }
    }
}

class CommentsViewModelFactory(
    private val repository: CatalogRepository,
    private val blog: String,
    private val postId: String
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (!modelClass.isAssignableFrom(CommentsViewModel::class.java)) error("Unknown ViewModel: ${modelClass.name}")
        return CommentsViewModel(repository, blog, postId) as T
    }
}
