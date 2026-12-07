package tv.boosty.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionLevelsParserTest {
    @Test
    fun parsesRealisticLevelFieldsWithoutInventingCurrencyOrDescription() {
        val response = JSONObject().put("data", JSONArray().put(
            JSONObject()
                .put("id", 42)
                .put("name", "Поддержка")
                .put("price", 5)
                .put("currencyPrices", JSONObject().put("USD", 5).put("RUB", 350))
                .put("isLimited", true)
                .put("count", JSONObject().put("availableSlots", 7))
                .put("data", JSONArray().put(JSONObject().put("type", "text").put("content", "Описание тарифа")))
        ))

        val level = SubscriptionLevelsParser.parse(response).single()

        assertEquals("42", level.id)
        assertEquals("Поддержка", level.name)
        assertEquals(5.0, level.price!!, 0.001)
        assertEquals(350.0, level.currencyPrices["RUB"]!!, 0.001)
        assertEquals(5.0, level.currencyPrices["USD"]!!, 0.001)
        assertEquals("Описание тарифа", level.description)
        assertEquals(true, level.isLimited)
        assertEquals(7, level.availableSlots)
    }

    @Test
    fun doesNotInventCurrencyOrDescriptionWhenFieldsAreAbsent() {
        val response = JSONObject().put("data", JSONArray().put(
            JSONObject().put("id", "basic").put("name", "Basic").put("price", 0)
        ))

        val level = SubscriptionLevelsParser.parse(response).single()

        assertTrue(level.currencyPrices.isEmpty())
        assertEquals("", level.description)
        assertEquals(0.0, level.price!!, 0.001)
        assertNull(level.isLimited)
        assertNull(level.availableSlots)
    }

    @Test
    fun excludesExplicitlyHiddenArchivedAndDeletedLevels() {
        val response = JSONObject().put("data", JSONArray()
            .put(JSONObject().put("id", 1).put("name", "Visible"))
            .put(JSONObject().put("id", 2).put("name", "Hidden").put("isHidden", true))
            .put(JSONObject().put("id", 3).put("name", "Archived").put("isArchived", true))
            .put(JSONObject().put("id", 4).put("name", "Deleted").put("deleted", true))
        )

        assertEquals(listOf("Visible"), SubscriptionLevelsParser.parse(response).map { it.name })
    }

    @Test(expected = IllegalStateException::class)
    fun rejectsMissingDataInsteadOfReturningNoLevels() {
        SubscriptionLevelsParser.parse(JSONObject().put("levels", JSONArray()))
    }
}
