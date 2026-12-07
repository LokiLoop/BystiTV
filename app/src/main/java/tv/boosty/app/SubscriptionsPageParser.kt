package tv.boosty.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses one subscriptions response page. A malformed or structurally incomplete
 * page is an error, never an empty successful snapshot: callers use completion to
 * decide whether it is safe to reconcile local pins with server subscriptions.
 */
internal object SubscriptionsPageParser {
    data class Page(
        val creators: List<BoostyApiClient.Creator>,
        val nextOffset: String?,
        val hasNext: Boolean
    )

    fun parse(json: JSONObject, currentOffset: String? = null): Page {
        val data = json.opt("data") as? JSONArray
            ?: throw IllegalStateException("Неожиданный формат ответа подписок Boosty: отсутствует data[]")
        val creators = LinkedHashMap<String, BoostyApiClient.Creator>()

        for (index in 0 until data.length()) {
            val item = data.optJSONObject(index)
                ?: throw IllegalStateException("Некорректная запись в списке подписок Boosty")
            val blog = item.optJSONObject("blog")
            val owner = item.optJSONObject("user") ?: blog?.optJSONObject("owner") ?: blog ?: item
            val rawBlog = item.optString("blogUrl").takeUnless { it.isBlank() || it == "null" }
                ?: blog?.optString("blogUrl")?.takeUnless { it.isBlank() || it == "null" }
                ?: blog?.optString("url")?.takeUnless { it.isBlank() || it == "null" }
                ?: owner.optString("blogUrl").takeUnless { it.isBlank() || it == "null" }
                ?: item.optString("url").takeUnless { it.isBlank() || it == "null" }
                ?: item.optString("blog").takeUnless { it.isBlank() || it == "null" }
                ?: throw IllegalStateException("У подписки отсутствует адрес блога автора")
            val slug = FavoriteCreatorsRepository.canonicalCreatorId(rawBlog)
            if (slug.isBlank()) throw IllegalStateException("Не удалось определить автора в списке подписок")
            creators[slug] = BoostyApiClient.Creator(
                slug,
                owner.optString("name").takeUnless { it.isBlank() || it == "null" }
                    ?: blog?.optString("title")?.takeUnless { it.isBlank() || it == "null" }
                    ?: slug,
                owner.optString("avatarUrl").takeIf { it.startsWith("https://") },
                owner.optString("description").takeIf { it.isNotBlank() && it != "null" },
                coverUrl(blog) ?: coverUrl(owner) ?: coverUrl(item)
            )
        }

        val extra = json.optJSONObject("extra")
        if (extra?.has("isLast") == true) {
            val hasNext = extra.optBoolean("isLast", true) == false
            val nextOffset = extra.optString("offset").takeIf { it.isNotBlank() && it != "null" }
            if (hasNext && (nextOffset == null || data.length() == 0)) {
                throw IllegalStateException("Неполная пагинация списка подписок Boosty")
            }
            return Page(creators.values.toList(), nextOffset.takeIf { hasNext }, hasNext)
        }

        // Some observed user/subscriptions responses expose numeric offset/total at the top level.
        val total = json.optInt("total", -1)
        val responseOffset = json.opt("offset")?.toString()?.toIntOrNull()
            ?: currentOffset?.toIntOrNull()
            ?: 0
        if (total >= 0) {
            val consumed = responseOffset + data.length()
            val hasNext = consumed < total
            if (hasNext && data.length() == 0) {
                throw IllegalStateException("Неполная пагинация списка подписок Boosty")
            }
            return Page(creators.values.toList(), consumed.toString().takeIf { hasNext }, hasNext)
        }
        return Page(creators.values.toList(), null, false)
    }

    /** Author cover is exposed in several shapes across Boosty responses. */
    private fun coverUrl(source: JSONObject?): String? {
        if (source == null) return null
        source.optString("coverUrl").takeIf { it.startsWith("https://") }?.let { return it }
        source.optString("coverImageUrl").takeIf { it.startsWith("https://") }?.let { return it }
        source.optString("coverPreviewUrl").takeIf { it.startsWith("https://") }?.let { return it }
        source.optString("bannerUrl").takeIf { it.startsWith("https://") }?.let { return it }
        source.optString("cover").takeIf { it.startsWith("https://") }?.let { return it }
        val cover = source.optJSONObject("cover")
            ?: source.optJSONObject("coverImage")
            ?: source.optJSONObject("banner")
        if (cover != null) {
            listOf("url", "imageUrl", "previewUrl", "mobileUrl", "desktopUrl")
                .firstNotNullOfOrNull { key ->
                    cover.optString(key).takeIf { it.startsWith("https://") }
                }
                ?.let { return it }
        }
        return null
    }
}
