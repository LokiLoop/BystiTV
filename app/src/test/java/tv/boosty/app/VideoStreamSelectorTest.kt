package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoStreamSelectorTest {
    @Test
    fun prefersFullHdAndHidesFourK() {
        val video = video(
            listOf(
                "2160p" to "https://cdn/4k.mp4",
                "360p" to "https://cdn/360.mp4",
                "1080p" to "https://cdn/1080.mp4"
            )
        )

        val ordered = VideoStreamSelector.ordered(video)
        assertEquals("https://cdn/1080.mp4", ordered.first().url)
        assertTrue(ordered.none { it.url == "https://cdn/4k.mp4" })
    }

    @Test
    fun allListsHighRenditionsForManualSelection() {
        val video = video(
            listOf(
                "2160p" to "https://cdn/4k.mp4",
                "360p" to "https://cdn/360.mp4",
                "1080p" to "https://cdn/1080.mp4"
            )
        )

        assertEquals(
            listOf("https://cdn/4k.mp4", "https://cdn/1080.mp4", "https://cdn/360.mp4"),
            VideoStreamSelector.all(video).map { it.url }
        )
    }

    @Test
    fun keepsAutoFirst() {
        val video = video(
            listOf(
                "720p" to "https://cdn/720.mp4",
                "Авто" to "https://cdn/master.m3u8"
            )
        )

        assertEquals("https://cdn/master.m3u8", VideoStreamSelector.preferredUrl(video))
    }

    private fun video(variants: List<Pair<String, String>>): BoostyApiClient.Video =
        BoostyApiClient.Video(
            id = "a:b",
            postId = "b",
            blogUrl = "a",
            creator = "A",
            title = "Video",
            description = "",
            preview = null,
            streamUrl = variants.firstOrNull()?.second,
            date = 0L,
            duration = 60L,
            access = null,
            streamCandidates = variants.map { it.second },
            streamVariants = variants.map { BoostyApiClient.StreamVariant(it.first, it.second) }
        )
}
