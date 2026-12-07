package tv.boosty.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoostyPostParserFixtureTest {
    @Test
    fun parsesSanitizedFeedFixtureAndPreservesAccessBoundaries() {
        val response = fixture("boosty_feed_page.json")
        val page = BoostyPostPageParser.parse(
            response,
            onlyAllowed = true,
            defaultBlog = null,
            currentOffset = null
        )

        assertEquals(2, page.items.size)
        assertEquals("fixture_creator:fixture-feed-video", page.items[0].id)
        assertEquals("fixture_creator", page.items[0].blogUrl)
        assertEquals("Fixture description", page.items[0].description)
        assertEquals("https://cdn.example.test/preview.jpg", page.items[0].preview)
        assertEquals("https://cdn.example.test/low.m3u8", page.items[0].streamUrl)
        assertEquals(95L, page.items[0].duration)

        assertEquals("fixture_creator:fixture-locked-video", page.items[1].id)
        assertNull(page.items[1].streamUrl)
        assertEquals("fixture-cursor-2", page.nextOffset)
        assertTrue(page.hasNext)
    }

    @Test
    fun parsesSanitizedCreatorFixtureAndStopsAtLastPage() {
        val response = fixture("boosty_creator_posts_page.json")
        val page = BoostyPostPageParser.parse(
            response,
            onlyAllowed = false,
            defaultBlog = null,
            currentOffset = null
        )

        assertEquals(1, page.items.size)
        assertEquals("fixture_creator:fixture-creator-video", page.items.single().id)
        assertEquals("fixture_creator", page.items.single().blogUrl)
        assertEquals("Supporter", page.items.single().access)
        assertEquals("fixture-creator-next", page.nextOffset)
        assertTrue(page.hasNext)

        val lastPage = JSONObject(response.toString())
            .put("extra", JSONObject().put("isLast", true))
        val terminal = BoostyPostPageParser.parse(
            lastPage,
            onlyAllowed = false,
            defaultBlog = null,
            currentOffset = "fixture-creator-next"
        )
        assertFalse(terminal.hasNext)
        assertNull(terminal.nextOffset)
    }

    private fun fixture(name: String): JSONObject {
        val stream = javaClass.getResourceAsStream("/fixtures/$name")
            ?: error("Missing test fixture: $name")
        return stream.bufferedReader().use { JSONObject(it.readText()) }
    }
}
