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
class CatalogViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsFirstPageOnCreation() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCatalogRepository().apply {
            pages[null] = page("video-1", nextOffset = "page-2", hasNext = true)
        }

        val viewModel = CatalogViewModel(repository)
        advanceUntilIdle()

        assertEquals(listOf("video-1"), viewModel.uiState.value.videos.map { it.id })
        assertEquals(0, viewModel.uiState.value.page)
        assertTrue(viewModel.uiState.value.hasNext)
        assertFalse(viewModel.uiState.value.isLoading)
    }

    @Test
    fun nextAndPreviousPageUseTheirOwnOffsets() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCatalogRepository().apply {
            pages[null] = page("video-1", nextOffset = "page-2", hasNext = true)
            pages["page-2"] = page("video-2", nextOffset = null, hasNext = false)
        }
        val viewModel = CatalogViewModel(repository)
        advanceUntilIdle()

        viewModel.loadNextPage()
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.page)
        assertEquals("video-2", viewModel.uiState.value.videos.single().id)

        viewModel.loadPreviousPage()
        advanceUntilIdle()
        assertEquals(0, viewModel.uiState.value.page)
        assertEquals("video-1", viewModel.uiState.value.videos.single().id)
    }

    @Test
    fun creatorModeLoadsAuthorPostsInsteadOfGlobalFeed() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCatalogRepository().apply {
            creatorPages["sample-author" to null] = page("creator-video", null, false)
        }
        val viewModel = CatalogViewModel(repository, creatorBlog = "sample-author")
        advanceUntilIdle()

        assertEquals(listOf("creator-video"), viewModel.uiState.value.videos.map { it.id })
        assertEquals(listOf("sample-author"), repository.creatorRequests.map { it.first })
        assertEquals(0, repository.requestCount)
    }

    @Test
    fun tagModeLoadsOnlySelectedAuthorsTag() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCatalogRepository().apply {
            taggedPages[Triple("sample-author", "tag-42", null)] = page("tagged-video", null, false)
        }
        val viewModel = CatalogViewModel(repository, creatorBlog = "sample-author", tagId = "tag-42")
        advanceUntilIdle()

        assertEquals(listOf("tagged-video"), viewModel.uiState.value.videos.map { it.id })
        assertEquals(listOf(Triple("sample-author", "tag-42", null)), repository.taggedRequests)
        assertTrue(repository.creatorRequests.isEmpty())
        assertEquals(0, repository.requestCount)
    }

    @Test
    fun retryRecoversAfterRepositoryFailure() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCatalogRepository().apply {
            pages[null] = page("video-1", nextOffset = null, hasNext = false)
            failuresRemaining = 1
        }
        val viewModel = CatalogViewModel(repository)
        advanceUntilIdle()

        assertNotNull(viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLoading)

        viewModel.retry()
        advanceUntilIdle()

        assertEquals("video-1", viewModel.uiState.value.videos.single().id)
        assertEquals(null, viewModel.uiState.value.error)
    }

    @Test
    fun missingSessionShowsLoginMessageWithoutRequest() = runTest(mainDispatcherRule.dispatcher) {
        val repository = FakeCatalogRepository().apply { sessionAvailable = false }
        val viewModel = CatalogViewModel(repository)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertNotNull(viewModel.uiState.value.error)
        assertEquals(0, repository.requestCount)
    }

    private fun page(id: String, nextOffset: String?, hasNext: Boolean) =
        BoostyApiClient.PostPage(
            items = listOf(video(id)),
            nextOffset = nextOffset,
            hasNext = hasNext
        )

    private fun video(id: String) = BoostyApiClient.Video(
        id = id,
        postId = "post-$id",
        blogUrl = "creator",
        creator = "Creator",
        title = "Title $id",
        description = "Description",
        preview = null,
        streamUrl = null,
        date = 1L,
        duration = null,
        access = null
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher()
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

private class FakeCatalogRepository : CatalogRepository {
    var sessionAvailable = true
    var failuresRemaining = 0
    var requestCount = 0
    val pages = mutableMapOf<String?, BoostyApiClient.PostPage>()
    val creatorPages = mutableMapOf<Pair<String, String?>, BoostyApiClient.PostPage>()
    val creatorRequests = mutableListOf<Pair<String, String?>>()
    val taggedPages = mutableMapOf<Triple<String, String, String?>, BoostyApiClient.PostPage>()
    val taggedRequests = mutableListOf<Triple<String, String, String?>>()

    override fun hasSession(): Boolean = sessionAvailable

    override suspend fun loadCreatorFeed(blog: String, offset: String?): BoostyApiClient.PostPage {
        creatorRequests += blog to offset
        return creatorPages[blog to offset] ?: error("Unexpected creator page: $blog / $offset")
    }

    override suspend fun loadTaggedCreatorFeed(blog: String, tagId: String, offset: String?): BoostyApiClient.PostPage {
        val key = Triple(blog, tagId, offset)
        taggedRequests += key
        return taggedPages[key] ?: error("Unexpected tagged page: $key")
    }

    override suspend fun loadFeed(offset: String?): BoostyApiClient.PostPage {
        requestCount++
        if (failuresRemaining > 0) {
            failuresRemaining--
            throw IllegalStateException("Network error")
        }
        return pages[offset] ?: error("Unexpected offset: $offset")
    }
}
