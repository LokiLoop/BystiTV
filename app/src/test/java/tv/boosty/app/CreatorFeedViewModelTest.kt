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
class CreatorFeedViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsMixedPostsOnCreation() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCreatorFeedRepository().apply {
            pages[null] = creatorPage("text-post", "image-post", next = "cursor-2")
        }
        val viewModel = CreatorFeedViewModel(repository, "creator")
        advanceUntilIdle()

        assertEquals(listOf("text-post", "image-post"), viewModel.uiState.value.posts.map { it.id })
        assertTrue(viewModel.uiState.value.hasNext)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun nextPageAppendsAndDeduplicatesPosts() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCreatorFeedRepository().apply {
            pages[null] = creatorPage("post-1", "post-2", next = "cursor-2")
            pages["cursor-2"] = creatorPage("post-2", "post-3", next = null)
        }
        val viewModel = CreatorFeedViewModel(repository, "creator")
        advanceUntilIdle()

        viewModel.loadNextPage()
        advanceUntilIdle()

        assertEquals(listOf("post-1", "post-2", "post-3"), viewModel.uiState.value.posts.map { it.id })
        assertFalse(viewModel.uiState.value.hasNext)
        assertEquals(listOf(null, "cursor-2"), repository.requests)
    }

    @Test
    fun failedPageCanBeRetriedWithoutLosingLoadedPosts() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCreatorFeedRepository().apply {
            pages[null] = creatorPage("post-1", next = "cursor-2")
            pages["cursor-2"] = creatorPage("post-2")
            failures["cursor-2"] = 1
        }
        val viewModel = CreatorFeedViewModel(repository, "creator")
        advanceUntilIdle()

        viewModel.loadNextPage()
        advanceUntilIdle()
        assertNotNull(viewModel.uiState.value.error)
        assertEquals(listOf("post-1"), viewModel.uiState.value.posts.map { it.id })

        viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf("post-1", "post-2"), viewModel.uiState.value.posts.map { it.id })
        assertEquals(null, viewModel.uiState.value.error)
    }

    @Test
    fun refreshReplacesTheFeed() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCreatorFeedRepository().apply {
            pages[null] = creatorPage("old-post")
        }
        val viewModel = CreatorFeedViewModel(repository, "creator")
        advanceUntilIdle()

        repository.pages[null] = creatorPage("new-post")
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf("new-post"), viewModel.uiState.value.posts.map { it.id })
    }
}

private class FakeCreatorFeedRepository : CatalogRepository {
    val pages = mutableMapOf<String?, CreatorPostPage>()
    val failures = mutableMapOf<String?, Int>()
    val requests = mutableListOf<String?>()

    override fun hasSession(): Boolean = true
    override suspend fun loadFeed(offset: String?): BoostyApiClient.PostPage =
        error("Global feed is not used")

    override suspend fun loadCreatorPosts(blog: String, offset: String?): CreatorPostPage {
        requests += offset
        val remaining = failures[offset] ?: 0
        if (remaining > 0) {
            failures[offset] = remaining - 1
            error("Temporary network error")
        }
        return pages[offset] ?: error("Unexpected cursor: $offset")
    }
}

private fun creatorPage(vararg ids: String, next: String? = null) = CreatorPostPage(
    items = ids.map { id ->
        CreatorPost(
            id = id,
            blogUrl = "creator",
            authorName = "Author",
            title = id,
            createdAtSeconds = null,
            access = CreatorPostAccess.AVAILABLE,
            requiredLevelId = null,
            requiredLevelName = null,
            kind = CreatorPostKind.TEXT,
            blocks = listOf(CreatorPostBlock.Text("Text for $id"))
        )
    },
    nextOffset = next,
    hasNext = next != null
)
