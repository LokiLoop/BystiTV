package tv.boosty.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionsPageParserTest {
    @Test
    fun parsesFinalPageAndAllowsAConfirmedEmptySubscriptionList() {
        val page = SubscriptionsPageParser.parse(JSONObject("""{"data":[],"extra":{"isLast":true}}"""))

        assertTrue(page.creators.isEmpty())
        assertFalse(page.hasNext)
        assertEquals(null, page.nextOffset)
    }

    @Test
    fun parsesCreatorAndPaginationCursor() {
        val page = SubscriptionsPageParser.parse(JSONObject(
            """{"data":[{"blogUrl":"https://boosty.to/author-one","user":{"name":"Author","avatarUrl":"https://cdn.example/avatar.jpg","description":"Bio"}}],"extra":{"isLast":false,"offset":"page-2"}}"""
        ))

        assertEquals("author-one", page.creators.single().blogUrl)
        assertEquals("Author", page.creators.single().name)
        assertTrue(page.hasNext)
        assertEquals("page-2", page.nextOffset)
    }

    @Test
    fun parsesAuthorCoverFromBlogObject() {
        val page = SubscriptionsPageParser.parse(JSONObject(
            """{"data":[{"blogUrl":"author-one","blog":{"cover":{"url":"https://images.boosty.to/cover.jpg"}},"user":{"name":"Author"}}],"extra":{"isLast":true}}"""
        ))

        assertEquals("https://images.boosty.to/cover.jpg", page.creators.single().coverUrl)
    }

    @Test
    fun parsesNumericOffsetAndTotalEnvelopeUsedByUserSubscriptions() {
        val first = SubscriptionsPageParser.parse(
            JSONObject("""{"data":[{"blogUrl":"author-one","user":{"name":"Author"}}],"offset":0,"limit":1,"total":2}""")
        )
        assertTrue(first.hasNext)
        assertEquals("1", first.nextOffset)

        val last = SubscriptionsPageParser.parse(
            JSONObject("""{"data":[{"blogUrl":"author-two","user":{"name":"Other"}}],"offset":1,"limit":1,"total":2}"""),
            currentOffset = "1"
        )
        assertFalse(last.hasNext)
        assertEquals(null, last.nextOffset)
        assertEquals("author-two", last.creators.single().blogUrl)
    }

    @Test
    fun allowsConfirmedEmptyNumericSubscriptionSnapshot() {
        val page = SubscriptionsPageParser.parse(
            JSONObject("""{"data":[],"offset":0,"limit":100,"total":0}""")
        )
        assertTrue(page.creators.isEmpty())
        assertFalse(page.hasNext)
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsMissingDataInsteadOfReturningAnEmptySnapshot() {
        SubscriptionsPageParser.parse(JSONObject("""{"extra":{"isLast":true}}"""))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsMalformedSubscriptionEntry() {
        SubscriptionsPageParser.parse(JSONObject("""{"data":[null],"extra":{"isLast":true}}"""))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsNextPageWithoutCursor() {
        SubscriptionsPageParser.parse(JSONObject("""{"data":[{"blogUrl":"author-one"}],"extra":{"isLast":false}}"""))
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsEmptyPageThatClaimsToHaveAnotherPage() {
        SubscriptionsPageParser.parse(JSONObject("""{"data":[],"extra":{"isLast":false,"offset":"next"}}"""))
    }
}
