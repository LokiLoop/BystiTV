package tv.boosty.app

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule

@OptIn(ExperimentalCoroutinesApi::class)
class CreatorSearchViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()
    @Test
    fun remoteSearchIsDebouncedAndRequiresTwoCharacters() = runTest(mainDispatcherRule.dispatcher) {
        val repo = SearchFakeRepository()
        val vm = CreatorSearchViewModel(repo, FavoriteCreatorsRepository(MemoryPins()), RecentSearchStore(MemoryRecentSearches()))
        advanceUntilIdle()
        vm.setQuery("a")
        advanceTimeBy(1000)
        assertEquals(0, repo.searchCalls)
        vm.setQuery("ab")
        advanceTimeBy(449)
        assertEquals(0, repo.searchCalls)
        advanceTimeBy(1)
        advanceUntilIdle()
        assertEquals(1, repo.searchCalls)
        assertEquals("ab", repo.lastQuery)
        assertEquals("Author", vm.uiState.value.remoteCreators.single().name)
    }

    @Test
    fun nextPageUsesCursorAndDeduplicatesCreators() = runTest(mainDispatcherRule.dispatcher) {
        val repo = SearchFakeRepository()
        val vm = CreatorSearchViewModel(repo, FavoriteCreatorsRepository(MemoryPins()), RecentSearchStore(MemoryRecentSearches()))
        advanceUntilIdle()
        vm.setQuery("ab")
        advanceTimeBy(450)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.hasNext)
        vm.loadNextPage()
        advanceUntilIdle()
        assertEquals(listOf(null, "cursor-2"), repo.offsets)
        assertEquals(1, vm.uiState.value.remoteCreators.size)
        assertFalse(vm.uiState.value.hasNext)
    }

    @Test
    fun failedNextPageCanBeRetriedWithSameCursor() = runTest(mainDispatcherRule.dispatcher) {
        val repo = SearchFakeRepository(failNextCursorOnce = true)
        val vm = CreatorSearchViewModel(repo, FavoriteCreatorsRepository(MemoryPins()), RecentSearchStore(MemoryRecentSearches()))
        advanceUntilIdle()
        vm.setQuery("ab")
        advanceTimeBy(450)
        advanceUntilIdle()

        vm.loadNextPage()
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.error)
        assertTrue(vm.uiState.value.hasNext)
        assertFalse(vm.uiState.value.isLoadingMore)

        vm.loadNextPage()
        advanceUntilIdle()
        assertEquals(listOf(null, "cursor-2", "cursor-2"), repo.offsets)
        assertFalse(vm.uiState.value.hasNext)
        assertEquals(1, vm.uiState.value.remoteCreators.size)
    }

    @Test
    fun failedSubscriptionRefreshKeepsLocalPinsAndDisablesUnsafeUnpinState() = runTest(mainDispatcherRule.dispatcher) {
        val pins = MemoryPins()
        val favoriteRepository = FavoriteCreatorsRepository(pins)
        favoriteRepository.pin(BoostyApiClient.Creator("pinned-author", "Pinned", null, null))
        val repo = SearchFakeRepository(subscriptionFailure = true)
        val vm = CreatorSearchViewModel(repo, favoriteRepository, RecentSearchStore(MemoryRecentSearches()))
        advanceUntilIdle()

        assertNotNull(vm.uiState.value.subscriptionsError)
        assertEquals("pinned-author", vm.uiState.value.localCreators.single().id)
        assertFalse(vm.uiState.value.localCreators.single().isSubscribed)
        vm.togglePin(BoostyApiClient.Creator("pinned-author", "Pinned", null, null))
        assertEquals("pinned-author", favoriteRepository.pinnedCreators().single().id)
    }
}



private class MemoryRecentSearches : RecentSearchDataSource {
    private val items = mutableListOf<String>()
    override fun load(): List<String> = items.toList()
    override fun save(query: String) {
        val normalized = query.trim().take(80)
        if (normalized.isBlank()) return
        items.removeAll { it.equals(normalized, ignoreCase = true) }
        items.add(0, normalized)
        while (items.size > 8) items.removeAt(items.lastIndex)
    }
}

private class MemoryPins : PinnedCreatorsDataSource {
    private var values = emptyList<FavoriteCreator>()
    override fun readAll(): List<FavoriteCreator> = values
    override fun writeAll(creators: List<FavoriteCreator>) { values = creators }
}

private class SearchFakeRepository(
    private val subscriptionFailure: Boolean = false,
    private val failNextCursorOnce: Boolean = false
) : CatalogRepository {
    var searchCalls = 0
    var lastQuery = ""
    val offsets = mutableListOf<String?>()
    private var cursorFailurePending = failNextCursorOnce

    override fun hasSession(): Boolean = true
    override suspend fun loadFeed(offset: String?): BoostyApiClient.PostPage =
        error("Feed is not used")
    override suspend fun loadSubscriptions(): List<BoostyApiClient.Creator> {
        if (subscriptionFailure) error("Subscriptions unavailable")
        return listOf(BoostyApiClient.Creator("subscribed-author", "Subscribed", null, null))
    }
    override suspend fun searchCreators(query: String, offset: String?): CreatorSearchPage {
        searchCalls++
        lastQuery = query
        offsets += offset
        if (offset != null && cursorFailurePending) {
            cursorFailurePending = false
            error("Temporary page failure")
        }
        val creator = BoostyApiClient.Creator("https://boosty.to/author", "Author", null, null)
        return if (offset == null) CreatorSearchPage(listOf(creator), "cursor-2", true)
        else CreatorSearchPage(listOf(creator), "cursor-2", true)
    }
}
