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

data class CreatorFeedUiState(
    val posts: List<CreatorPost> = emptyList(),
    val nextOffset: String? = null,
    val hasNext: Boolean = false,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
    val subscriptionKnown: Boolean = false,
    val isSubscribed: Boolean = false,
    val isPinned: Boolean = false,
    val subscriptionError: String? = null,
    val creatorCoverUrl: String? = null
)

/** Lifecycle-aware state holder for one creator's mixed publication feed. */
class CreatorFeedViewModel(
    private val repository: CatalogRepository,
    private val blog: String,
    private val favorites: FavoriteCreatorsRepository? = null,
    private val creator: BoostyApiClient.Creator? = null
) : ViewModel() {
    private val _uiState = MutableStateFlow(CreatorFeedUiState())
    val uiState: StateFlow<CreatorFeedUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var statusJob: Job? = null
    private var failedOffset: String? = null
    private var subscriptionsSnapshot: List<BoostyApiClient.Creator>? = null
    private val requestedCursors = mutableSetOf<String>()

    init {
        refresh()
        refreshCreatorStatus()
    }

    fun refresh() {
        requestedCursors.clear()
        loadPage(offset = null, append = false)
    }

    fun refreshCreatorStatus() {
        val favoritesRepository = favorites ?: return
        val selectedCreator = creator ?: return
        statusJob?.cancel()
        _uiState.update { it.copy(subscriptionKnown = false, subscriptionError = null) }
        statusJob = viewModelScope.launch {
            try {
                val subscriptions = repository.loadSubscriptions()
                subscriptionsSnapshot = subscriptions
                val id = FavoriteCreatorsRepository.canonicalCreatorId(selectedCreator.blogUrl)
                val merged = favoritesRepository.mergeSubscriptions(subscriptions)
                val favorite = merged.firstOrNull { it.id == id }
                val cover = subscriptions.firstOrNull {
                    FavoriteCreatorsRepository.canonicalCreatorId(it.blogUrl) == id
                }?.coverUrl
                _uiState.update {
                    it.copy(
                        subscriptionKnown = true,
                        isSubscribed = favorite?.isSubscribed == true,
                        isPinned = favorite?.isPinned == true,
                        subscriptionError = null,
                        creatorCoverUrl = cover ?: it.creatorCoverUrl
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _uiState.update {
                    it.copy(
                        subscriptionKnown = false,
                        subscriptionError = failure.message ?: "Не удалось обновить статус автора"
                    )
                }
            }
        }
    }

    fun togglePin() {
        val favoritesRepository = favorites ?: return
        val selectedCreator = creator ?: return
        val state = _uiState.value
        val snapshot = subscriptionsSnapshot ?: return
        if (!state.subscriptionKnown || state.isSubscribed) return
        val id = FavoriteCreatorsRepository.canonicalCreatorId(selectedCreator.blogUrl)
        val isPinned = favoritesRepository.pinnedCreators().any { it.id == id }
        if (isPinned) favoritesRepository.unpin(id, snapshot)
        else favoritesRepository.pin(selectedCreator)
        val favorite = favoritesRepository.mergeSubscriptions(snapshot).firstOrNull { it.id == id }
        _uiState.update {
            it.copy(isPinned = favorite?.isPinned == true)
        }
    }

    fun retry() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || state.error == null) return
        loadPage(failedOffset, append = failedOffset != null)
    }

    fun loadNextPage() {
        val state = _uiState.value
        val cursor = state.nextOffset ?: return
        if (!state.hasNext || state.isLoading || state.isLoadingMore || cursor in requestedCursors) return
        requestedCursors += cursor
        loadPage(cursor, append = true)
    }

    private fun loadPage(offset: String?, append: Boolean) {
        loadJob?.cancel()
        failedOffset = null
        _uiState.update {
            it.copy(
                isLoading = !append,
                isLoadingMore = append,
                error = null
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val page = repository.loadCreatorPosts(blog, offset)
                val current = if (append) _uiState.value.posts else emptyList()
                val merged = (current + page.items).distinctBy { it.id }
                    .take(BoostyApiClient.MAX_PAGE_ITEMS)
                _uiState.update {
                    it.copy(
                        posts = merged,
                        nextOffset = page.nextOffset,
                        hasNext = page.hasNext && page.nextOffset != null &&
                            merged.size < BoostyApiClient.MAX_PAGE_ITEMS,
                        isLoading = false,
                        isLoadingMore = false,
                        error = null
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failedOffset = offset
                if (offset != null) requestedCursors.remove(offset)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = failure.message?.takeIf(String::isNotBlank)
                            ?: "Не удалось загрузить публикации автора"
                    )
                }
            }
        }
    }

    override fun onCleared() {
        loadJob?.cancel()
        statusJob?.cancel()
        super.onCleared()
    }
}

class CreatorFeedViewModelFactory(
    private val repository: CatalogRepository,
    private val blog: String,
    private val favorites: FavoriteCreatorsRepository? = null,
    private val creator: BoostyApiClient.Creator? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (!modelClass.isAssignableFrom(CreatorFeedViewModel::class.java)) {
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
        return CreatorFeedViewModel(repository, blog, favorites, creator) as T
    }
}
