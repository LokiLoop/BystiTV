package tv.boosty.app

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID

data class BoostyComment(
    val id: String,
    val intId: Long?,
    val authorName: String?,
    val avatarUrl: String?,
    val createdAtSeconds: Long?,
    val text: String,
    val replyCount: Int,
    val replies: List<BoostyComment>,
    val isDeleted: Boolean,
    val isBlocked: Boolean
)

data class BoostyCommentsPage(
    val items: List<BoostyComment>,
    val nextOffset: Long?,
    val hasNext: Boolean
)

internal object BoostyCommentsParser {
    fun parsePage(response: JSONObject, currentOffset: Long? = null): BoostyCommentsPage {
        val data = response.optJSONArray("data")
            ?: throw IllegalStateException("Неожиданный формат комментариев: отсутствует data[]")
        val comments = LinkedHashMap<String, BoostyComment>()
        for (index in 0 until data.length()) {
            val parsed = parseComment(data.optJSONObject(index) ?: continue, 0) ?: continue
            comments.getOrPut(parsed.id) { parsed }
        }
        val lastId = comments.values.lastOrNull()?.intId
        val hasNext = response.optJSONObject("extra")?.optBoolean("isLast", true) == false &&
            lastId != null && lastId != currentOffset && data.length() > 0
        return BoostyCommentsPage(comments.values.toList(), lastId.takeIf { hasNext }, hasNext)
    }

    fun parseCreated(response: JSONObject): BoostyComment {
        val candidate = response.optJSONObject("data") ?: response
        return parseComment(candidate, 0)
            ?: throw IllegalStateException("Boosty не подтвердил отправку комментария")
    }

    private fun parseComment(raw: JSONObject, depth: Int): BoostyComment? {
        val id = raw.optString("id").takeIf { it.isNotBlank() && it != "null" }
            ?: raw.opt("intId")?.toString()?.takeIf { it.isNotBlank() && it != "null" }
            ?: return null
        val author = raw.optJSONObject("author")
        val rawData = raw.optJSONArray("data") ?: JSONArray()
        val text = buildList {
            for (index in 0 until rawData.length()) {
                val block = rawData.optJSONObject(index) ?: continue
                when (block.optString("type")) {
                    "text" -> cleanBoostyDescription(block.opt("content")?.toString().orEmpty())
                        .takeIf(String::isNotBlank)?.let(::add)
                    "smile" -> block.optString("name").takeIf(String::isNotBlank)?.let(::add)
                }
            }
        }.joinToString("")
        val replies = if (depth >= 2) emptyList() else raw.optJSONObject("replies")?.optJSONArray("data")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    parseComment(array.optJSONObject(index) ?: continue, depth + 1)?.let(::add)
                }
            }
        }.orEmpty()
        return BoostyComment(
            id = id,
            intId = raw.optLong("intId").takeIf { it > 0L },
            authorName = author?.optString("name")?.takeIf { it.isNotBlank() && it != "null" },
            avatarUrl = author?.optString("avatarUrl")?.takeIf { it.startsWith("https://") },
            createdAtSeconds = raw.optLong("createdAt").takeIf { it > 0L },
            text = text,
            replyCount = raw.optInt("replyCount").coerceAtLeast(replies.size),
            replies = replies,
            isDeleted = raw.optBoolean("isDeleted", false),
            isBlocked = raw.optBoolean("isBlocked", false)
        )
    }
}

internal data class EncodedBoostyMultipart(val body: ByteArray, val contentType: String)

internal object BoostyCommentMultipartEncoder {
    fun encode(text: String, boundary: String = "BoostyTV-${UUID.randomUUID()}"): EncodedBoostyMultipart {
        require(text.isNotBlank()) { "Комментарий не может быть пустым" }
        require(boundary.matches(Regex("[A-Za-z0-9_-]{8,100}"))) { "Некорректная boundary" }
        val content = JSONArray().put(text).put("unstyled").put(JSONArray()).toString()
        val block = JSONObject().put("type", "text").put("content", content).put("modificator", "").toString()
        val parts = ArrayList<String>()
        parts += field(boundary, "from_page", "blog")
        parts += "--$boundary\r\nContent-Disposition: form-data; name=\"data[]\"\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$block\r\n"
        val body = (parts.joinToString("") + "--$boundary--\r\n").toByteArray(StandardCharsets.UTF_8)
        return EncodedBoostyMultipart(body, "multipart/form-data; boundary=$boundary")
    }

    private fun field(boundary: String, name: String, value: String): String =
        "--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n"
}
