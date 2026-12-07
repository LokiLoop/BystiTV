package tv.boosty.app

import org.json.JSONObject

data class CreatorSubscriptionLevel(
    val id: String,
    val name: String,
    val price: Double?,
    val currencyPrices: Map<String, Double>,
    val description: String,
    val isLimited: Boolean?,
    val availableSlots: Int?
)

internal object SubscriptionLevelsParser {
    fun parse(response: JSONObject): List<CreatorSubscriptionLevel> {
        val data = response.optJSONArray("data")
            ?: throw IllegalStateException("Boosty не вернул список уровней подписки (data[])")
        val result = LinkedHashMap<String, CreatorSubscriptionLevel>()
        for (index in 0 until data.length()) {
            val item = data.optJSONObject(index) ?: continue
            if (item.optBoolean("deleted", false) ||
                item.optBoolean("isArchived", false) ||
                item.optBoolean("isHidden", false)
            ) continue

            val id = item.opt("id")?.toString()?.takeIf { it.isNotBlank() && it != "null" } ?: continue
            val name = item.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: continue
            val currencyPrices = item.optJSONObject("currencyPrices")?.let(::parseCurrencyPrices).orEmpty()
            val price = number(item.opt("price"))
            val description = item.optJSONArray("data")?.let(::parseDescription).orEmpty()
            val count = item.optJSONObject("count")
            val availableSlots = if (count?.has("availableSlots") == true) {
                count.optInt("availableSlots").takeIf { it >= 0 }
            } else null

            if (id !in result) result[id] = CreatorSubscriptionLevel(
                id = id,
                name = name,
                price = price,
                currencyPrices = currencyPrices,
                description = description,
                isLimited = if (item.has("isLimited")) item.optBoolean("isLimited") else null,
                availableSlots = availableSlots
            )
        }
        return result.values.toList()
    }

    private fun parseCurrencyPrices(json: JSONObject): Map<String, Double> {
        val result = LinkedHashMap<String, Double>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            number(json.opt(key))?.let { result[key.uppercase()] = it }
        }
        return result
    }

    private fun parseDescription(blocks: org.json.JSONArray): String =
        (0 until blocks.length()).mapNotNull { index ->
            val block = blocks.optJSONObject(index) ?: return@mapNotNull null
            if (block.optString("type") !in setOf("text", "header")) return@mapNotNull null
            cleanBoostyDescription(block.opt("content")?.toString().orEmpty())
                .takeIf(String::isNotBlank)
        }.joinToString("\n\n")

    private fun number(value: Any?): Double? = when (value) {
        is Number -> value.toDouble().takeIf(Double::isFinite)
        is String -> value.toDoubleOrNull()?.takeIf(Double::isFinite)
        else -> null
    }
}
