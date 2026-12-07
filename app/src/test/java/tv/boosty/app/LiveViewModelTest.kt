package tv.boosty.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class LiveViewModelTest {
    @get:Rule
    val mainDispatcherRule = LiveMainDispatcherRule()

    @Test
    fun loadsCreatorsWithLiveStatus() = runTest(mainDispatcherRule.dispatcher) {
        val liveCreator = creator("live-author", "Live Author")
        val offlineCreator = creator("offline-author", "Offline Author")
        val repository = FakeLiveRepository().apply {
            creators = listOf(
                CreatorLiveInfo(offlineCreator, BoostyApiClient.LiveStatus(false, "", null, null)),
                CreatorLiveInfo(liveCreator, BoostyApiClient.LiveStatus(true, "Live now", "https://example.com/live.m3u8", null))
            )
        }
        val viewModel = LiveViewModel(repository)
        advanceUntilIdle()

        assertEquals(listOf("offline-author", "live-author"), viewModel.uiState.value.creators.map { it.creator.blogUrl })
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(null, viewModel.uiState.value.error)
    }

    @Test
    fun missingSessionShowsLoginErrorWithoutRequest() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeLiveRepository().apply { sessionAvailable = false }
        val viewModel = LiveViewModel(repository)
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(0, repository.loadCount)
    }

    @Test
    fun refreshReloadsLiveStatuses() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeLiveRepository()
        val viewModel = LiveViewModel(repository)
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(2, repository.loadCount)
        assertFalse(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.creators.isEmpty())
    }

    @Test
    fun repositoryFailureCanBeRetried() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeLiveRepository().apply { failuresRemaining = 1 }
        val viewModel = LiveViewModel(repository)
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.error)

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(null, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    private fun creator(blog: String, name: String) =
        BoostyApiClient.Creator(blog, name, null, null)

    private class FakeLiveRepository : LiveRepository {
        var sessionAvailable = true
        var loadCount = 0
        var failuresRemaining = 0
        var creators = emptyList<CreatorLiveInfo>()

        override fun hasSession() = sessionAvailable

        override suspend fun loadLiveCreators(): List<CreatorLiveInfo> {
            loadCount++
            if (failuresRemaining > 0) {
                failuresRemaining--
                error("Network unavailable")
            }
            return creators
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LiveMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher()
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
