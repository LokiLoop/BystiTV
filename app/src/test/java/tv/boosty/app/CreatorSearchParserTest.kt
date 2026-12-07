package tv.boosty.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CreatorSearchParserTest {
    @Test
    fun parsesBlogSuggestionsAndPagination() {
        val json = JSONObject(
            """
            {
              "data": {
                "searchBlogs": [
                  {
                    "rank": 0.98,
                    "blog": {
                      "blogUrl": "https://boosty.to/CreatorOne/",
                      "title": "Creator One Blog",
                      "owner": {
                        "name": "Creator One",
                        "avatarUrl": "https://cdn.example/avatar.jpg",
                        "description": "Author description"
                      }
                    }
                  },
                  {
                    "rank": 0.72,
                    "blog": {
                      "blogUrl": "creator-two",
                      "title": "Creator Two"
                    }
                  },
                  {
                    "rank": 0.50,
                    "blog": {
                      "blogUrl": "creatorone",
                      "title": "Duplicate"
                    }
                  }
                ]
              },
              "extra": { "offset": "next-cursor", "isLast": false }
            }
            """.trimIndent()
        )

        val page = CreatorSearchParser.parse(json)

        assertEquals(2, page.creators.size)
        assertEquals("creatorone", page.creators[0].blogUrl)
        assertEquals("Creator One", page.creators[0].name)
        assertEquals("https://cdn.example/avatar.jpg", page.creators[0].avatar)
        assertEquals("Author description", page.creators[0].description)
        assertEquals("creator-two", page.creators[1].blogUrl)
        assertEquals("next-cursor", page.nextOffset)
        assertTrue(page.hasNext)
    }

    @Test
    fun malformedOrEmptyResponseProducesEmptyTerminalPage() {
        val page = CreatorSearchParser.parse(JSONObject("""{"data":{"searchBlogs":[null,{},{"blog":{}}]},"extra":{"isLast":false,"offset":"x"}}"""))

        assertTrue(page.creators.isEmpty())
        assertNull(page.nextOffset)
        assertFalse(page.hasNext)
    }

    @Test
    fun missingExtraDoesNotInventPagination() {
        val page = CreatorSearchParser.parse(JSONObject("""{"data":{"searchBlogs":[{"blog":{"blogUrl":"creator","title":"Creator"}}]}}"""))

        assertEquals(1, page.creators.size)
        assertNull(page.nextOffset)
        assertFalse(page.hasNext)
    }
}
