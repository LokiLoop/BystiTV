package tv.boosty.app

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionLevelsViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsLevelsAndSelectsFirstAvailableLevel() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeSubscriptionRepository().apply {
            levels = listOf(level("basic"), level("pro"))
        }
        val viewModel = SubscriptionLevelsViewModel(repository, FavoriteCreatorsRepository(MemorySubscriptionPins()), "creator")
        advanceUntilIdle()

        assertEquals(listOf("basic", "pro"), viewModel.uiState.value.levels.map { it.id })
        assertEquals("basic", viewModel.uiState.value.selectedLevelId)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun verifiesOnlyAgainstTheCurrentServerSubscriptionSnapshot() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeSubscriptionRepository().apply {
            levels = listOf(level("basic"))
            subscriptions = emptyList()
        }
        val viewModel = SubscriptionLevelsViewModel(repository, FavoriteCreatorsRepository(MemorySubscriptionPins()), "creator")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.subscriptionKnown)
        assertFalse(viewModel.uiState.value.isSubscribed)

        repository.subscriptions = listOf(BoostyApiClient.Creator("creator", "Author", null, null))
        viewModel.verifySubscription()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSubscribed)
    }

    @Test
    fun verificationFailureDoesNotPretendThatPaymentSucceeded() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeSubscriptionRepository().apply {
            levels = listOf(level("basic"))
            subscriptionFailure = true
        }
        val viewModel = SubscriptionLevelsViewModel(repository, FavoriteCreatorsRepository(MemorySubscriptionPins()), "creator")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSubscribed)
        assertFalse(viewModel.uiState.value.subscriptionKnown)
        assertNotNull(viewModel.uiState.value.verificationError)
    }

    @Test
    fun failedRefreshInvalidatesPreviouslyConfirmedSubscriptionSnapshot() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeSubscriptionRepository().apply {
            levels = listOf(level("basic"))
            subscriptions = listOf(BoostyApiClient.Creator("creator", "Author", null, null))
        }
        val viewModel = SubscriptionLevelsViewModel(repository, FavoriteCreatorsRepository(MemorySubscriptionPins()), "creator")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.subscriptionKnown)
        assertTrue(viewModel.uiState.value.isSubscribed)

        repository.subscriptionFailure = true
        viewModel.verifySubscription()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.subscriptionKnown)
        assertNotNull(viewModel.uiState.value.verificationError)
    }

    @Test
    fun keepsExistingPinWhenCreatorBecomesSubscribed() = runTest(mainDispatcherRule.dispatcher) {
        val pins = MemorySubscriptionPins()
        val favoriteRepository = FavoriteCreatorsRepository(pins)
        favoriteRepository.pin(BoostyApiClient.Creator("creator", "Author", null, null))
        val repository = FakeSubscriptionRepository().apply {
            levels = listOf(level("basic"))
            subscriptions = listOf(BoostyApiClient.Creator("creator", "Author", null, null))
        }
        val viewModel = SubscriptionLevelsViewModel(repository, favoriteRepository, "creator")
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isSubscribed)
        assertTrue(viewModel.uiState.value.isPinned)
        assertTrue(favoriteRepository.pinnedCreators().any { it.id == "creator" })
    }

    private fun level(id: String) = CreatorSubscriptionLevel(id, id, 5.0, mapOf("USD" to 5.0), "", false, null)
}

private class MemorySubscriptionPins : PinnedCreatorsDataSource {
    private var values = emptyList<FavoriteCreator>()
    override fun readAll(): List<FavoriteCreator> = values
    override fun writeAll(creators: List<FavoriteCreator>) { values = creators }
}

private class FakeSubscriptionRepository : CatalogRepository {
    var levels: List<CreatorSubscriptionLevel> = emptyList()
    var subscriptions: List<BoostyApiClient.Creator> = emptyList()
    var subscriptionFailure = false

    override fun hasSession(): Boolean = true
    override suspend fun loadFeed(offset: String?): BoostyApiClient.PostPage = error("Not used")
    override suspend fun loadSubscriptionLevels(blog: String): List<CreatorSubscriptionLevel> = levels
    override suspend fun loadSubscriptions(): List<BoostyApiClient.Creator> {
        if (subscriptionFailure) error("Temporary network failure")
        return subscriptions
    }
}
