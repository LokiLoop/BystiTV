package tv.boosty.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure parser for the two response envelopes currently used by Boosty's feed endpoints.
 * Keeps cursor handling deterministic and independently testable.
 */
internal object BoostyPostPageParser {
    fun parse(
        response: JSONObject,
        onlyAllowed: Boolean,
        defaultBlog: String?,
        currentOffset: String?
    ): BoostyApiClient.PostPage {
        val dataObject = response.optJSONObject("data")
        val posts = if (onlyAllowed) {
            dataObject?.optJSONArray("posts") ?: JSONArray()
        } else {
            response.optJSONArray("data") ?: JSONArray()
        }
        val items = BoostyPostParser.parse(posts, defaultBlog).distinctBy { it.id }
        val extra = response.optJSONObject("extra")
        val next = extra?.optString("offset")?.takeIf { it.isNotBlank() && it != "null" }
        val hasNext = extra?.optBoolean("isLast", true) == false &&
            next != null && next != currentOffset
        return BoostyApiClient.PostPage(items, next.takeIf { hasNext }, hasNext)
    }
}
