package tv.boosty.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreatorPostPageParserTest {
    @Test
    fun parsesMixedPostBlocksWithoutDroppingNonVideoContent() {
        val page = CreatorPostPageParser.parse(
            JSONObject().put("data", JSONArray().put(
                JSONObject()
                    .put("id", "mixed-1")
                    .put("title", "Смешанная публикация")
                    .put("createdAt", 1_700_000_000L)
                    .put("hasAccess", true)
                    .put("user", JSONObject().put("blogUrl", "https://boosty.to/creator").put("name", "Автор"))
                    .put("data", JSONArray()
                        .put(JSONObject().put("type", "text").put("content", "Обычный текст"))
                        .put(JSONObject().put("type", "image").put("url", "https://cdn.example/image.jpg").put("width", 1280).put("height", 720))
                        .put(JSONObject().put("type", "ok_video")
                            .put("defaultPreview", "https://cdn.example/video-preview.jpg")
                            .put("duration", 90)
                            .put("playerUrls", JSONArray().put(JSONObject().put("type", "low").put("url", "https://cdn.example/video.m3u8"))))
                        .put(JSONObject().put("type", "audio_file").put("url", "https://cdn.example/audio.mp3").put("title", "Аудио"))
                        .put(JSONObject().put("type", "file").put("url", "https://cdn.example/file.pdf").put("title", "Документ").put("size", 1024))
                    )
            )),
            defaultBlog = "creator",
            currentOffset = null
        )

        val post = page.items.single()
        assertEquals("mixed-1", post.id)
        assertEquals("creator", post.blogUrl)
        assertEquals("Автор", post.authorName)
        assertEquals(CreatorPostAccess.AVAILABLE, post.access)
        assertEquals(CreatorPostKind.MIXED, post.kind)
        assertTrue(post.blocks.any { it is CreatorPostBlock.Text && it.value == "Обычный текст" })
        assertTrue(post.blocks.any { it is CreatorPostBlock.Image })
        val video = post.blocks.filterIsInstance<CreatorPostBlock.Video>().single()
        assertEquals("creator:mixed-1", video.mediaId)
        assertTrue(post.blocks.any { it is CreatorPostBlock.Audio })
        assertTrue(post.blocks.any { it is CreatorPostBlock.File })
    }

    @Test
    fun assignsIndependentStableIdsToMultipleVideoBlocksInOnePost() {
        val response = JSONObject().put("data", JSONArray().put(
            JSONObject()
                .put("id", "multi-video")
                .put("hasAccess", true)
                .put("user", JSONObject().put("blogUrl", "creator"))
                .put("data", JSONArray()
                    .put(JSONObject().put("type", "ok_video").put("playerUrls", JSONArray()))
                    .put(JSONObject().put("type", "text").put("content", "между видео"))
                    .put(JSONObject().put("type", "ok_video").put("playerUrls", JSONArray()))
                )
        ))

        val videos = CreatorPostPageParser.parse(response, "creator", null)
            .items.single().blocks.filterIsInstance<CreatorPostBlock.Video>()

        assertEquals(2, videos.size)
        assertEquals("creator:multi-video", videos[0].mediaId)
        assertEquals("creator:multi-video:video:1", videos[1].mediaId)
        assertTrue(videos[0].mediaId != videos[1].mediaId)
    }

    @Test
    fun doesNotExposeContentWhenAccessIsRestrictedOrUnknown() {
        val posts = JSONArray()
            .put(post("locked", false))
            .put(post("unknown", null))

        val page = CreatorPostPageParser.parse(
            JSONObject().put("data", posts),
            defaultBlog = "creator",
            currentOffset = null
        )

        assertEquals(CreatorPostAccess.RESTRICTED, page.items[0].access)
        assertEquals(CreatorPostAccess.UNKNOWN, page.items[1].access)
        assertTrue(page.items.all { it.blocks.isEmpty() })
        assertFalse(page.items.any { it.access == CreatorPostAccess.AVAILABLE })
    }

    @Test
    fun keepsOnlyHttpsMediaUrlsAndParsesCursor() {
        val response = JSONObject()
            .put("data", JSONArray().put(
                JSONObject()
                    .put("id", "post-1")
                    .put("hasAccess", true)
                    .put("user", JSONObject().put("blogUrl", "creator"))
                    .put("data", JSONArray()
                        .put(JSONObject().put("type", "image").put("url", "http://cdn.example/not-secure.jpg"))
                        .put(JSONObject().put("type", "image").put("url", "https://cdn.example/secure.jpg"))
                    )
            ))
            .put("extra", JSONObject().put("isLast", false).put("offset", "next-page"))

        val page = CreatorPostPageParser.parse(response, "creator", null)

        assertEquals("next-page", page.nextOffset)
        assertTrue(page.hasNext)
        val images = page.items.single().blocks.filterIsInstance<CreatorPostBlock.Image>()
        assertEquals(1, images.size)
        assertEquals("https://cdn.example/secure.jpg", images.single().url)
    }

    @Test
    fun deduplicatesPostsAndStopsOnMissingOrRepeatedCursor() {
        val post = post("same", true)
        val response = JSONObject()
            .put("data", JSONArray().put(post).put(post))
            .put("extra", JSONObject().put("isLast", false).put("offset", "same-cursor"))

        val page = CreatorPostPageParser.parse(response, "creator", "same-cursor")

        assertEquals(1, page.items.size)
        assertFalse(page.hasNext)
        assertEquals(null, page.nextOffset)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsMissingDataArrayInsteadOfReportingAnEmptyFeed() {
        CreatorPostPageParser.parse(JSONObject().put("extra", JSONObject().put("isLast", true)), "creator", null)
    }

    @Test
    fun prefersTeaserCoverThenDataImageThenCustomVideoPreview() {
        val post = JSONObject().put("id", "creator-cover").put("hasAccess", true)
            .put("user", JSONObject().put("blogUrl", "creator"))
            .put("teaser", JSONArray().put(JSONObject().put("type", "image").put("url", "https://cdn.example/teaser.jpg")))
            .put("data", JSONArray()
                .put(JSONObject().put("type", "image").put("url", "https://cdn.example/data.jpg"))
                .put(JSONObject().put("type", "ok_video").put("preview", "https://cdn.example/custom.jpg").put("defaultPreview", "https://cdn.example/default.jpg")))
        val parsed = CreatorPostPageParser.parse(JSONObject().put("data", JSONArray().put(post)), "creator", null).items.single()
        assertEquals("https://cdn.example/teaser.jpg", parsed.coverImageUrl)
        assertEquals("https://cdn.example/custom.jpg", parsed.blocks.filterIsInstance<CreatorPostBlock.Video>().single().preview)
    }

    @Test
    fun fallsBackToDataImageWhenTeaserIsAbsent() {
        val post = JSONObject().put("id", "data-cover").put("hasAccess", true)
            .put("user", JSONObject().put("blogUrl", "creator"))
            .put("data", JSONArray().put(JSONObject().put("type", "image").put("url", "https://cdn.example/data.jpg")))
        val parsed = CreatorPostPageParser.parse(JSONObject().put("data", JSONArray().put(post)), "creator", null).items.single()
        assertEquals("https://cdn.example/data.jpg", parsed.coverImageUrl)
    }

    private fun post(id: String, hasAccess: Boolean?): JSONObject {
        val value = JSONObject()
            .put("id", id)
            .put("user", JSONObject().put("blogUrl", "creator"))
            .put("data", JSONArray().put(JSONObject().put("type", "text").put("content", "Секретный текст")))
        if (hasAccess != null) value.put("hasAccess", hasAccess)
        return value
    }
}
