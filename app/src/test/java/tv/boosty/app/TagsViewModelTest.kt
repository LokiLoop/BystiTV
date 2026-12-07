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
class TagsViewModelTest {
    @get:Rule
    val mainDispatcherRule = TagsMainDispatcherRule()

    @Test
    fun loadsCachedOrFreshTagsForLastOpenedCreator() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeTagsRepository()
        val viewModel = TagsViewModel(repository)
        advanceUntilIdle()

        assertEquals("sample-author", viewModel.uiState.value.blog)
        assertEquals("Sample Author", viewModel.uiState.value.creatorName)
        assertEquals(listOf("tag-1"), viewModel.uiState.value.tags.map { it.id })
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun refreshUsesFreshData() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeTagsRepository().apply {
            results += result
            results += TagsLoadResult(
                blog = "sample-author",
                creatorName = "Sample Author",
                tags = listOf(BoostyApiClient.Tag("tag-2", "Fresh")),
                fromCache = false
            )
        }
        val viewModel = TagsViewModel(repository)
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf("tag-2"), viewModel.uiState.value.tags.map { it.id })
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun missingSessionShowsLoginErrorWithoutLoadingTags() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeTagsRepository().apply { sessionAvailable = false }
        val viewModel = TagsViewModel(repository)
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(0, repository.loadCount)
    }

    @Test
    fun missingLastCreatorShowsSubscriptionsPrompt() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeTagsRepository().apply {
            result = TagsLoadResult(null, null, emptyList(), false)
        }
        val viewModel = TagsViewModel(repository)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.needsCreator)
        assertEquals(null, viewModel.uiState.value.error)
    }

    private class FakeTagsRepository : TagsRepository {
        var sessionAvailable = true
        var loadCount = 0
        var result = TagsLoadResult(
            "sample-author",
            "Sample Author",
            listOf(BoostyApiClient.Tag("tag-1", "Technology")),
            fromCache = true
        )
        val results = mutableListOf<TagsLoadResult>()

        override fun hasSession() = sessionAvailable

        override suspend fun loadTags(forceRefresh: Boolean): TagsLoadResult {
            loadCount++
            return if (results.isNotEmpty()) results.removeAt(0) else result
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TagsMainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher()
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
