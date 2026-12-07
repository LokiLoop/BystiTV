package tv.boosty.app

import org.json.JSONArray
import org.json.JSONObject

data class CreatorSearchPage(
    val creators: List<BoostyApiClient.Creator>,
    val nextOffset: String?,
    val hasNext: Boolean
)

/**
 * Tolerant parser for the undocumented /v1/search/blog/ response.
 * Missing or malformed data is treated as an empty page, never as subscriptions.
 */
internal object CreatorSearchParser {
    fun parse(json: JSONObject): CreatorSearchPage {
        val data = json.optJSONObject("data")
        val results = data?.optJSONArray("searchBlogs") ?: JSONArray()
        val creators = LinkedHashMap<String, BoostyApiClient.Creator>()

        for (index in 0 until results.length()) {
            val result = results.optJSONObject(index) ?: continue
            val blog = result.optJSONObject("blog") ?: continue
            val rawUrl = blog.optString("blogUrl").takeIf { it.isNotBlank() && it != "null" }
                ?: blog.optString("url").takeIf { it.isNotBlank() && it != "null" }
                ?: continue
            val slug = normalizeSlug(rawUrl)
            if (slug.isBlank()) continue

            val owner = blog.optJSONObject("owner")
            val name = owner?.optString("name").orEmpty()
                .takeUnless { it.isBlank() || it == "null" }
                ?: blog.optString("title").takeUnless { it.isBlank() || it == "null" }
                ?: slug
            val avatar = owner?.optString("avatarUrl")
                ?.takeIf { it.startsWith("https://") }
            val description = owner?.optString("description")
                ?.takeIf { it.isNotBlank() && it != "null" }
                ?: blog.optString("description").takeIf { it.isNotBlank() && it != "null" }

            creators.getOrPut(slug) { BoostyApiClient.Creator(slug, name, avatar, description) }
        }

        val extra = json.optJSONObject("extra")
        val offset = extra?.optString("offset")
            ?.takeIf { it.isNotBlank() && it != "null" }
        val hasNext = extra?.optBoolean("isLast", true) == false &&
            offset != null && creators.isNotEmpty()

        return CreatorSearchPage(
            creators = creators.values.toList(),
            nextOffset = offset.takeIf { hasNext },
            hasNext = hasNext
        )
    }

    private fun normalizeSlug(value: String): String {
        val raw = value.trim().trimEnd('/')
        val withoutScheme = raw.substringAfter("://", raw)
        val hostless = withoutScheme.removePrefix("www.")
            .removePrefix("boosty.to/")
        return hostless.substringBefore('/').substringBefore('?').substringBefore('#')
            .trim().lowercase()
    }
}
