package tv.boosty.app

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

class HistoryViewModelTest {

    @Test
    fun historyParserRestoresStreamQualityVariantsAndLegacyEntries() {
        val item = org.json.JSONObject()
            .put("id", "video-quality")
            .put("stream", "https://cdn.example.com/auto.m3u8")
            .put("streamCandidates", org.json.JSONArray()
                .put("https://cdn.example.com/auto.m3u8")
                .put("https://cdn.example.com/720.mp4"))
            .put("streamVariants", org.json.JSONArray()
                .put(org.json.JSONObject().put("label", "Авто (HLS)").put("url", "https://cdn.example.com/auto.m3u8"))
                .put(org.json.JSONObject().put("label", "720p").put("url", "https://cdn.example.com/720.mp4"))
                .put(org.json.JSONObject().put("label", "malicious").put("url", "http://example.com/bad.mp4")))

        val parsed = HistoryVideoParser.parse(item)!!

        assertEquals(
            listOf("Авто (HLS)", "720p"),
            parsed.streamVariants.map { it.label }
        )
        assertEquals(2, parsed.streamCandidates.size)
        assertEquals("https://cdn.example.com/auto.m3u8", parsed.streamUrl)

        val legacy = HistoryVideoParser.parse(
            org.json.JSONObject().put("id", "legacy").put("stream", "https://cdn.example.com/legacy.m3u8")
        )!!
        assertTrue(legacy.streamVariants.isEmpty())
        assertEquals(listOf("https://cdn.example.com/legacy.m3u8"), legacy.streamCandidates)
    }

    @Test
    fun normalizesLegacyPostIdToCanonicalBlogPostIdentity() {
        val legacy = JSONObject()
            .put("id", "post-42")
            .put("postId", "post-42")
            .put("blog", "creator")
            .put("stream", "https://cdn.example.com/video.m3u8")

        val parsed = requireNotNull(HistoryVideoParser.parse(legacy))

        assertEquals("creator:post-42", parsed.id)
        assertEquals("post-42", parsed.postId)
    }

    @Test
    fun preservesDistinctIdentityForAdditionalVideosInSamePost() {
        val item = JSONObject()
            .put("id", "creator:post-42:video:1")
            .put("postId", "post-42")
            .put("blog", "creator")
            .put("stream", "https://cdn.example.com/video.m3u8")

        val parsed = requireNotNull(HistoryVideoParser.parse(item))

        assertEquals("creator:post-42:video:1", parsed.id)
    }

    @Test
    fun loadsExistingHistoryEntries() = runTest {
        val video = testVideo("video-1")
        val repository = FakeHistoryRepository(listOf(video))
        val viewModel = HistoryViewModel(repository)

        assertEquals(listOf(video), viewModel.uiState.value.videos)
    }

    @Test
    fun clearRemovesHistoryAndRefreshesEmptyState() = runTest {
        val repository = FakeHistoryRepository(listOf(testVideo("video-1")))
        val viewModel = HistoryViewModel(repository)

        viewModel.clearHistory()

        assertTrue(repository.cleared)
        assertTrue(viewModel.uiState.value.videos.isEmpty())
    }

    @Test
    fun refreshReadsLatestRepositoryState() = runTest {
        val repository = FakeHistoryRepository(emptyList())
        val viewModel = HistoryViewModel(repository)
        repository.videos = listOf(testVideo("video-2"))

        viewModel.refresh()

        assertEquals("video-2", viewModel.uiState.value.videos.single().id)
    }

    @Test
    fun historyParserRestoresStreamQualityVariantsAndFallbacks() {
        val item = JSONObject()
            .put("id", "video-quality")
            .put("stream", "https://cdn.example.com/auto.m3u8")
            .put("streamCandidates", org.json.JSONArray()
                .put("https://cdn.example.com/auto.m3u8")
                .put("https://cdn.example.com/720.mp4"))
            .put("streamVariants", org.json.JSONArray()
                .put(JSONObject().put("label", "Авто (HLS)").put("url", "https://cdn.example.com/auto.m3u8"))
                .put(JSONObject().put("label", "720p").put("url", "https://cdn.example.com/720.mp4")))

        val video = requireNotNull(HistoryVideoParser.parse(item))

        assertEquals("video-quality", video.id)
        assertEquals(2, video.streamVariants.size)
        assertEquals("720p", video.streamVariants[1].label)
        assertEquals("https://cdn.example.com/720.mp4", video.streamVariants[1].url)
        assertEquals(2, video.streamCandidates.size)
    }

    @Test
    fun historyParserKeepsLegacyEntriesWithoutVariantMetadataReadable() {
        val item = JSONObject()
            .put("id", "legacy-video")
            .put("stream", "https://cdn.example.com/legacy.m3u8")

        val video = requireNotNull(HistoryVideoParser.parse(item))

        assertTrue(video.streamVariants.isEmpty())
        assertEquals(listOf("https://cdn.example.com/legacy.m3u8"), video.streamCandidates)
        assertEquals("https://cdn.example.com/legacy.m3u8", video.streamUrl)
    }

    private fun testVideo(id: String) = BoostyApiClient.Video(
        id = id,
        postId = "post-$id",
        blogUrl = "creator",
        creator = "Creator",
        title = "Title $id",
        description = "Description",
        preview = null,
        streamUrl = "https://example.com/video.m3u8",
        date = 1L,
        duration = null,
        access = null
    )
}

private class FakeHistoryRepository(
    var videos: List<BoostyApiClient.Video>
) : HistoryRepository {
    var cleared = false

    override fun load(): List<BoostyApiClient.Video> = videos

    override fun clear() {
        cleared = true
        videos = emptyList()
    }
}
