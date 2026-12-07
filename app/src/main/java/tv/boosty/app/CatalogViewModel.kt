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

data class CatalogFeedUiState(
    val videos: List<BoostyApiClient.Video> = emptyList(),
    val nextOffset: String? = null,
    /** Offset required to load each page; index zero is always null. */
    val pageOffsets: List<String?> = listOf(null),
    val page: Int = 0,
    val hasNext: Boolean = false,
    val isLoading: Boolean = true,
    val error: String? = null,
    val requestedOffset: String? = null,
    val requestedPage: Int = 0
)

class CatalogViewModel(
    private val repository: CatalogRepository,
    private val creatorBlog: String? = null,
    private val tagId: String? = null
) : ViewModel() {
    private val _uiState = MutableStateFlow(CatalogFeedUiState())
    val uiState: StateFlow<CatalogFeedUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var initialLoadStarted = false

    init {
        loadInitial()
    }

    fun loadInitial() {
        if (initialLoadStarted) return
        initialLoadStarted = true

        if (!repository.hasSession()) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    error = "Сначала войдите в Boosty через раздел «Главное»."
                )
            }
            return
        }
        loadPage(offset = null, targetPage = 0, offsets = listOf(null))
    }

    fun retry() {
        val state = _uiState.value
        if (state.isLoading || state.error == null) return
        loadPage(state.requestedOffset, state.requestedPage, state.pageOffsets)
    }

    fun loadNextPage() {
        val state = _uiState.value
        if (state.isLoading || !state.hasNext) return
        val offset = state.nextOffset ?: return
        val targetPage = state.page + 1
        val offsets = state.pageOffsets.take(targetPage) + offset
        loadPage(offset, targetPage, offsets)
    }

    fun loadPreviousPage() {
        val state = _uiState.value
        if (state.isLoading || state.page <= 0) return
        val targetPage = state.page - 1
        if (targetPage !in state.pageOffsets.indices) return
        val offset = state.pageOffsets[targetPage]
        loadPage(offset, targetPage, state.pageOffsets)
    }

    fun refresh() {
        if (!repository.hasSession()) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    error = "Сначала войдите в Boosty через раздел «Главное»."
                )
            }
            return
        }
        loadPage(offset = null, targetPage = 0, offsets = listOf(null))
    }

    private fun loadPage(
        offset: String?,
        targetPage: Int,
        offsets: List<String?>
    ) {
        loadJob?.cancel()
        _uiState.update {
            it.copy(
                isLoading = true,
                error = null,
                requestedOffset = offset,
                requestedPage = targetPage,
                pageOffsets = offsets
            )
        }

        loadJob = viewModelScope.launch {
            try {
                val result = creatorBlog?.takeIf(String::isNotBlank)?.let { blog ->
                    tagId?.takeIf(String::isNotBlank)?.let { selectedTag ->
                        repository.loadTaggedCreatorFeed(blog, selectedTag, offset)
                    } ?: repository.loadCreatorFeed(blog, offset)
                } ?: repository.loadFeed(offset)
                _uiState.update {
                    it.copy(
                        videos = result.items,
                        nextOffset = result.nextOffset,
                        hasNext = result.hasNext,
                        page = targetPage,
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
                            ?: "Не удалось загрузить видео"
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

class CatalogViewModelFactory(
    private val repository: CatalogRepository,
    private val creatorBlog: String? = null,
    private val tagId: String? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (!modelClass.isAssignableFrom(CatalogViewModel::class.java)) {
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
        return CatalogViewModel(repository, creatorBlog, tagId) as T
    }
}
