package tv.boosty.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoostyPostParserTest {
    @Test
    fun parsesVideoMetadataDescriptionPreviewAndPreferredStream() {
        val posts = JSONArray().put(JSONObject()
            .put("id", "post-1")
            .put("title", "Тестовое видео")
            .put("createdAt", 1_700_000_000L)
            .put("hasAccess", true)
            .put("user", JSONObject().put("blogUrl", "https://boosty.to/creator/").put("name", "Автор"))
            .put("data", JSONArray()
                .put(JSONObject().put("type", "text").put("content", "Описание видео"))
                .put(JSONObject().put("type", "ok_video")
                    .put("vid", "9406049757917")
                    .put("defaultPreview", "https://cdn.example/preview.jpg")
                    .put("duration", 125)
                    .put("playerUrls", JSONArray()
                        .put(JSONObject().put("type", "low").put("url", "https://cdn.example/low.m3u8"))
                        .put(JSONObject().put("type", "full_hd").put("url", "https://cdn.example/full.mp4"))))))

        val video = BoostyPostParser.parse(posts).single()

        assertEquals("creator:post-1", video.id)
        assertEquals("post-1", video.postId)
        assertEquals("creator", video.blogUrl)
        assertEquals("Автор", video.creator)
        assertEquals("Тестовое видео", video.title)
        assertEquals("Описание видео", video.description)
        assertEquals("https://cdn.example/preview.jpg", video.preview)
        assertEquals("https://cdn.example/low.m3u8", video.streamUrl)
        assertEquals(
            listOf("https://cdn.example/low.m3u8", "https://cdn.example/full.mp4"),
            video.streamCandidates
        )
        assertEquals(125L, video.duration)
        assertEquals(1_700_000_000L, video.date)
        assertEquals("9406049757917", video.videoId)
    }

    @Test
    fun usesDefaultBlogAndFallbackFieldsWhenOptionalMetadataIsMissing() {
        val post = JSONObject()
            .put("intId", "legacy-id")
            .put("data", JSONArray().put(JSONObject().put("type", "video")))

        val video = BoostyPostParser.parse(JSONArray().put(post), "https://boosty.to/my-blog/posts").single()

        assertEquals("my-blog:legacy-id", video.id)
        assertEquals("legacy-id", video.postId)
        assertEquals("my-blog", video.blogUrl)
        assertEquals("my-blog", video.creator)
        assertEquals("Публикация", video.title)
        assertNull(video.preview)
        assertNull(video.streamUrl)
        assertNull(video.duration)
    }

    @Test
    fun neverExposesStreamUrlForLockedVideo() {
        val post = JSONObject()
            .put("id", "locked")
            .put("hasAccess", false)
            .put("user", JSONObject().put("blogUrl", "creator"))
            .put("data", JSONArray().put(JSONObject()
                .put("type", "ok_video")
                .put("url", "https://cdn.example/private.mp4")
                .put("playerUrls", JSONArray().put(JSONObject()
                    .put("type", "full_hd").put("url", "https://cdn.example/private-hd.mp4")))))

        val video = BoostyPostParser.parse(JSONArray().put(post)).single()

        assertNull(video.streamUrl)
        assertTrue(video.title == "Публикация")
    }

    @Test
    fun ignoresNonVideoPostsMalformedEntriesAndPostsWithoutBlog() {
        val posts = JSONArray()
            .put("not-an-object")
            .put(JSONObject().put("id", "text-only").put("user", JSONObject().put("blogUrl", "creator"))
                .put("data", JSONArray().put(JSONObject().put("type", "text").put("content", "Текст"))))
            .put(JSONObject().put("id", "no-blog").put("data", JSONArray().put(JSONObject().put("type", "video"))))
            .put(JSONObject().put("id", "video").put("user", JSONObject().put("blogUrl", "creator"))
                .put("data", JSONArray().put(JSONObject().put("type", "video"))))

        val videos = BoostyPostParser.parse(posts)

        assertEquals(1, videos.size)
        assertEquals("creator:video", videos.single().id)
    }

    @Test
    fun normalizesBlogUrlAndPreservesAccessLevel() {
        val post = JSONObject()
            .put("id", "level-video")
            .put("subscriptionLevel", JSONObject().put("name", "Подписчик"))
            .put("user", JSONObject().put("blogUrl", "https://boosty.to/creator/anything"))
            .put("data", JSONArray().put(JSONObject().put("type", "ok_video")))

        val video = BoostyPostParser.parse(JSONArray().put(post)).single()

        assertEquals("creator", video.blogUrl)
        assertEquals("Подписчик", video.access)
    }

    @Test
    fun treatsJsonNullTitleAsFallback() {
        val post = JSONObject()
            .put("id", "null-title")
            .put("title", JSONObject.NULL)
            .put("user", JSONObject().put("blogUrl", "creator"))
            .put("data", JSONArray().put(JSONObject().put("type", "video")))

        val video = BoostyPostParser.parse(JSONArray().put(post)).single()

        assertEquals("Публикация", video.title)
    }

    @Test
    fun treatsLiteralNullStringAsMissingTitle() {
        // Android's org.json returns the literal string "null" for JSON null values,
        // unlike the JVM implementation used by unit tests. Cover that shape explicitly.
        val post = JSONObject()
            .put("id", "literal-null-title")
            .put("title", "null")
            .put("user", JSONObject().put("blogUrl", "creator"))
            .put("data", JSONArray().put(JSONObject().put("type", "video")))

        val video = BoostyPostParser.parse(JSONArray().put(post)).single()

        assertEquals("Публикация", video.title)
    }

    @Test
    fun parsesFeedEnvelopeAndNextOffset() {
        val response = JSONObject()
            .put("data", JSONArray().put(videoPost("feed-1", "creator")))
            .put("extra", JSONObject().put("offset", "cursor-2").put("isLast", false))

        val page = BoostyPostPageParser.parse(response, onlyAllowed = false, defaultBlog = null, currentOffset = null)

        assertEquals(listOf("creator:feed-1"), page.items.map { it.id })
        assertEquals("cursor-2", page.nextOffset)
        assertTrue(page.hasNext)
    }

    @Test
    fun parsesOnlyAllowedNestedEnvelopeAndDeduplicatesPosts() {
        val post = videoPost("allowed-1", "creator")
        val response = JSONObject()
            .put("data", JSONObject().put("posts", JSONArray().put(post).put(post)))
            .put("extra", JSONObject().put("offset", "cursor-3").put("isLast", false))

        val page = BoostyPostPageParser.parse(response, onlyAllowed = true, defaultBlog = null, currentOffset = null)

        assertEquals(1, page.items.size)
        assertEquals("cursor-3", page.nextOffset)
        assertTrue(page.hasNext)
    }

    @Test
    fun stopsPaginationWhenLastPageOffsetIsMissingOrUnchanged() {
        val posts = JSONArray().put(videoPost("page-1", "creator"))
        val missingOffset = BoostyPostPageParser.parse(
            JSONObject().put("data", posts).put("extra", JSONObject().put("isLast", false)),
            onlyAllowed = false, defaultBlog = null, currentOffset = null
        )
        val unchangedOffset = BoostyPostPageParser.parse(
            JSONObject().put("data", posts).put("extra", JSONObject().put("offset", "same").put("isLast", false)),
            onlyAllowed = false, defaultBlog = null, currentOffset = "same"
        )
        val lastPage = BoostyPostPageParser.parse(
            JSONObject().put("data", posts).put("extra", JSONObject().put("offset", "end").put("isLast", true)),
            onlyAllowed = false, defaultBlog = null, currentOffset = null
        )

        assertFalse(missingOffset.hasNext)
        assertNull(missingOffset.nextOffset)
        assertFalse(unchangedOffset.hasNext)
        assertNull(unchangedOffset.nextOffset)
        assertFalse(lastPage.hasNext)
        assertNull(lastPage.nextOffset)
    }

    @Test
    fun doesNotAssumeAccessWhenHasAccessFieldIsMissing() {
        val post = JSONObject()
            .put("id", "unknown-access")
            .put("user", JSONObject().put("blogUrl", "creator"))
            .put("data", JSONArray().put(JSONObject()
                .put("type", "ok_video")
                .put("playerUrls", JSONArray().put(JSONObject()
                    .put("type", "full_hd")
                    .put("url", "https://cdn.example/private.mp4")))))

        val video = BoostyPostParser.parse(JSONArray().put(post)).single()

        assertNull(video.streamUrl)
        assertTrue(video.streamCandidates.isEmpty())
    }

    @Test
    fun prefersTeaserCoverOverDataImageAndVideoFrame() {
        val post = JSONObject().put("id", "cover-priority").put("hasAccess", true)
            .put("user", JSONObject().put("blogUrl", "creator"))
            .put("teaser", JSONArray().put(JSONObject().put("type", "image").put("url", "https://cdn.example/teaser.jpg")))
            .put("data", JSONArray()
                .put(JSONObject().put("type", "image").put("url", "https://cdn.example/data.jpg"))
                .put(JSONObject().put("type", "ok_video").put("preview", "https://cdn.example/custom.jpg").put("defaultPreview", "https://cdn.example/generated.jpg")))
        assertEquals("https://cdn.example/teaser.jpg", BoostyPostParser.parse(JSONArray().put(post)).single().preview)
    }

    @Test
    fun prefersDataImageThenCustomVideoPreviewOverDefaultFrame() {
        val dataPost = JSONObject().put("id", "data-cover").put("user", JSONObject().put("blogUrl", "creator"))
            .put("data", JSONArray()
                .put(JSONObject().put("type", "ok_video").put("customPreview", "https://cdn.example/custom.jpg").put("defaultPreview", "https://cdn.example/default.jpg"))
                .put(JSONObject().put("type", "image").put("url", "https://cdn.example/data.jpg")))
        val customPost = JSONObject().put("id", "custom-cover").put("user", JSONObject().put("blogUrl", "creator"))
            .put("data", JSONArray().put(JSONObject().put("type", "ok_video").put("customPreview", "https://cdn.example/custom.jpg").put("defaultPreview", "https://cdn.example/default.jpg")))
        assertEquals("https://cdn.example/data.jpg", BoostyPostParser.parse(JSONArray().put(dataPost)).single().preview)
        assertEquals("https://cdn.example/custom.jpg", BoostyPostParser.parse(JSONArray().put(customPost)).single().preview)
    }

    private fun videoPost(id: String, blog: String) = JSONObject()
        .put("id", id)
        .put("user", JSONObject().put("blogUrl", blog))
        .put("data", JSONArray().put(JSONObject().put("type", "video")))

}
