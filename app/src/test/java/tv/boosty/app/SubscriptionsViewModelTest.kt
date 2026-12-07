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
class SubscriptionsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsCreatorsOnCreation() = runTest(mainDispatcherRule.dispatcher) {
        val creators = listOf(
            BoostyApiClient.Creator("creator-one", "Creator One", null, null),
            BoostyApiClient.Creator("creator-two", "Creator Two", "https://example.com/avatar.jpg", null)
        )
        val repository = FakeSubscriptionsRepository(creators)
        val viewModel = SubscriptionsViewModel(repository)
        advanceUntilIdle()

        assertEquals(creators, viewModel.uiState.value.creators)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(1, repository.requestCount)
    }

    @Test
    fun retryLoadsCreatorsAfterFailure() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeSubscriptionsRepository(
            creators = listOf(BoostyApiClient.Creator("creator", "Creator", null, null)),
            failuresRemaining = 1
        )
        val viewModel = SubscriptionsViewModel(repository)
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.error)
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("Creator", viewModel.uiState.value.creators.single().name)
        assertTrue(viewModel.uiState.value.error == null)
    }

    @Test
    fun missingSessionDoesNotRequestSubscriptions() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeSubscriptionsRepository(emptyList(), sessionAvailable = false)
        val viewModel = SubscriptionsViewModel(repository)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertNotNull(viewModel.uiState.value.error)
        assertEquals(0, repository.requestCount)
    }
}

private class FakeSubscriptionsRepository(
    private val creators: List<BoostyApiClient.Creator>,
    private var failuresRemaining: Int = 0,
    private val sessionAvailable: Boolean = true
) : CatalogRepository {
    var requestCount = 0

    override fun hasSession(): Boolean = sessionAvailable

    override suspend fun loadFeed(offset: String?): BoostyApiClient.PostPage =
        error("Feed is not used in subscriptions tests")

    override suspend fun loadSubscriptions(): List<BoostyApiClient.Creator> {
        requestCount++
        if (failuresRemaining > 0) {
            failuresRemaining--
            error("Network error")
        }
        return creators
    }
}
