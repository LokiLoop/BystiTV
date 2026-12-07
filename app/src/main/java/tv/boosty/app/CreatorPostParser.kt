package tv.boosty.app

import org.json.JSONArray
import org.json.JSONObject
import tv.boosty.player.VideoQuality
import java.net.URI

/**
 * TV-facing post model. Unknown Boosty fields remain unknown; access is never inferred
 * from a missing hasAccess flag.
 */
enum class CreatorPostAccess {
    AVAILABLE,
    RESTRICTED,
    UNKNOWN
}

enum class CreatorPostKind {
    VIDEO,
    IMAGE,
    TEXT,
    AUDIO,
    FILE,
    MIXED,
    OTHER
}

sealed interface CreatorPostBlock {
    data class Text(val value: String, val heading: Boolean = false) : CreatorPostBlock
    data class Image(
        val url: String,
        val width: Int?,
        val height: Int?,
        val caption: String?
    ) : CreatorPostBlock
    data class Video(
        val preview: String?,
        val durationSeconds: Long?,
        val variants: List<BoostyApiClient.StreamVariant>,
        val mediaId: String = ""
    ) : CreatorPostBlock
    data class Audio(
        val url: String?,
        val title: String?,
        val durationSeconds: Long?
    ) : CreatorPostBlock
    data class File(
        val url: String?,
        val title: String?,
        val sizeBytes: Long?,
        val isComplete: Boolean?
    ) : CreatorPostBlock
    data class Link(val text: String, val url: String?) : CreatorPostBlock
    data class ListText(val value: String) : CreatorPostBlock
    data class Emoji(val name: String, val imageUrl: String?) : CreatorPostBlock
    data class Unsupported(val boostyType: String) : CreatorPostBlock
}

data class CreatorPost(
    val id: String,
    val blogUrl: String,
    val authorName: String,
    val title: String,
    val createdAtSeconds: Long?,
    val access: CreatorPostAccess,
    val requiredLevelId: String?,
    val requiredLevelName: String?,
    val kind: CreatorPostKind,
    val blocks: List<CreatorPostBlock>,
    val coverImageUrl: String? = null
)

data class CreatorPostPage(
    val items: List<CreatorPost>,
    val nextOffset: String?,
    val hasNext: Boolean
)

/**
 * Parser for creator-post responses. It deliberately keeps the source block types
 * instead of flattening every post into the old video-only model.
 */
internal object CreatorPostPageParser {
    fun parse(
        response: JSONObject,
        defaultBlog: String,
        currentOffset: String?
    ): CreatorPostPage {
        val posts = response.optJSONArray("data")
            ?: throw IllegalStateException("Неожиданный формат ленты автора Boosty: отсутствует data[]")
        val items = LinkedHashMap<String, CreatorPost>()
        for (index in 0 until posts.length()) {
            val raw = posts.optJSONObject(index) ?: continue
            val post = parsePost(raw, defaultBlog) ?: continue
            items.getOrPut(post.id) { post }
        }

        val extra = response.optJSONObject("extra")
        val candidateOffset = extra?.optString("offset")
            ?.takeIf { it.isNotBlank() && it != "null" && it != currentOffset }
        val hasNext = extra?.optBoolean("isLast", true) == false &&
            candidateOffset != null && posts.length() > 0

        return CreatorPostPage(items.values.toList(), candidateOffset.takeIf { hasNext }, hasNext)
    }

    private fun parsePost(post: JSONObject, defaultBlog: String): CreatorPost? {
        val user = post.optJSONObject("user")
        val blog = normalizeBlogSlug(user?.optString("blogUrl").orEmpty().ifBlank { defaultBlog })
        if (blog.isBlank()) return null

        val id = post.optString("id").takeIf { it.isNotBlank() && it != "null" }
            ?: post.optString("intId").takeIf { it.isNotBlank() && it != "null" }
            ?: return null

        val access = when (post.opt("hasAccess")) {
            true -> CreatorPostAccess.AVAILABLE
            false -> CreatorPostAccess.RESTRICTED
            else -> CreatorPostAccess.UNKNOWN
        }
        val rawBlocks = post.optJSONArray("data") ?: JSONArray()
        val teaserCover = firstImageUrl(post.optJSONArray("teaser"))
        val dataCover = if (access == CreatorPostAccess.AVAILABLE) firstImageUrl(rawBlocks) else null
        val sourceTypes = (0 until rawBlocks.length()).mapNotNull { rawBlocks.optJSONObject(it)?.optString("type") }
        val kind = classify(sourceTypes)
        // Do not expose full content or media URLs unless Boosty explicitly grants access.
        val blocks = if (access == CreatorPostAccess.AVAILABLE) {
            parseBlocks(rawBlocks, blog, id)
        } else {
            emptyList()
        }
        val level = post.optJSONObject("subscriptionLevel")

        return CreatorPost(
            id = id,
            blogUrl = blog,
            authorName = user?.optString("name")?.takeIf { !it.isNullOrBlank() && it != "null" } ?: blog,
            title = post.optString("title").takeIf { it.isNotBlank() && it != "null" } ?: "Публикация",
            createdAtSeconds = post.optLong("createdAt").takeIf { it > 0L },
            access = access,
            requiredLevelId = level?.opt("id")?.toString()?.takeIf { !it.isNullOrBlank() && it != "null" },
            requiredLevelName = level?.optString("name")?.takeIf { !it.isNullOrBlank() && it != "null" },
            kind = kind,
            blocks = blocks,
            coverImageUrl = teaserCover ?: dataCover ?: if (access == CreatorPostAccess.AVAILABLE) firstVideoPreview(rawBlocks) else null
        )
    }

    private fun parseBlocks(blocks: JSONArray, blog: String, postId: String): List<CreatorPostBlock> = buildList {
        var videoOrdinal = 0
        for (index in 0 until blocks.length()) {
            val block = blocks.optJSONObject(index) ?: continue
            when (block.optString("type")) {
                "text", "header" -> {
                    val text = cleanBoostyDescription(block.opt("content")?.toString().orEmpty())
                    if (text.isNotBlank()) add(CreatorPostBlock.Text(text, block.optString("type") == "header"))
                }
                "image" -> {
                    val url = https(block.optString("url")) ?: continue
                    add(CreatorPostBlock.Image(
                        url = url,
                        width = block.optInt("width").takeIf { it > 0 },
                        height = block.optInt("height").takeIf { it > 0 },
                        caption = block.optString("title").takeIf { it.isNotBlank() && it != "null" }
                    ))
                }
                "ok_video" -> {
                    val defaultPreview = https(block.optString("defaultPreview"))
                    val customPreview = https(block.optString("customPreview")) ?: https(block.optString("preview"))
                    val preview = customPreview?.takeIf { it != defaultPreview } ?: defaultPreview
                    val variants = block.optJSONArray("playerUrls")?.let { urls ->
                        (0 until urls.length()).mapNotNull { i ->
                            val item = urls.optJSONObject(i) ?: return@mapNotNull null
                            val url = https(item.optString("url")) ?: return@mapNotNull null
                            val type = item.optString("type").lowercase()
                            val label = VideoQuality.normalize(type)
                            BoostyApiClient.StreamVariant(label, url)
                        }
                    }.orEmpty().distinctBy { it.url }
                    val ordinal = videoOrdinal++
                    val mediaId = if (ordinal == 0) "$blog:$postId" else "$blog:$postId:video:$ordinal"
                    add(CreatorPostBlock.Video(preview, block.optLong("duration").takeIf { it > 0 }, variants, mediaId))
                }
                "audio_file" -> add(CreatorPostBlock.Audio(
                    https(block.optString("url")),
                    block.optString("title").takeIf { it.isNotBlank() && it != "null" },
                    block.optLong("duration").takeIf { it > 0 }
                ))
                "file" -> add(CreatorPostBlock.File(
                    https(block.optString("url")),
                    block.optString("title").takeIf { it.isNotBlank() && it != "null" },
                    block.optLong("size").takeIf { it > 0 },
                    if (block.has("complete")) block.optBoolean("complete") else null
                ))
                "link" -> add(CreatorPostBlock.Link(
                    cleanBoostyDescription(block.opt("content")?.toString().orEmpty()),
                    safeWebUrl(block.optString("url"))
                ))
                "list" -> {
                    val text = listText(block.optJSONArray("items"))
                    if (text.isNotBlank()) add(CreatorPostBlock.ListText(text))
                }
                "smile" -> add(CreatorPostBlock.Emoji(
                    block.optString("name").ifBlank { block.optString("id") },
                    https(block.optString("largeUrl")) ?: https(block.optString("mediumUrl"))
                ))
                "video" -> add(CreatorPostBlock.Unsupported("video"))
                else -> add(CreatorPostBlock.Unsupported(block.optString("type").ifBlank { "unknown" }))
            }
        }
    }

    private fun firstImageUrl(items: JSONArray?): String? {
        if (items == null) return null
        for (index in 0 until items.length()) {
            val block = items.optJSONObject(index) ?: continue
            if (block.optString("type") == "image") bestImageUrl(block)?.let { return it }
        }
        return null
    }

    private fun firstVideoPreview(items: JSONArray): String? {
        for (index in 0 until items.length()) {
            val block = items.optJSONObject(index) ?: continue
            if (block.optString("type") !in setOf("ok_video", "video")) continue
            val default = https(block.optString("defaultPreview"))
            val custom = https(block.optString("customPreview")) ?: https(block.optString("preview"))
            (custom?.takeIf { it != default } ?: default)?.let { return it }
        }
        return null
    }

    private fun bestImageUrl(block: JSONObject): String? {
        when (val raw = block.opt("url")) {
            is String -> https(raw)?.let { return it }
            is JSONObject -> listOf("original", "full", "large", "url", "src").firstNotNullOfOrNull { https(raw.optString(it)) }?.let { return it }
            is JSONArray -> (0 until raw.length()).mapNotNull { i ->
                val item = raw.optJSONObject(i) ?: return@mapNotNull null
                val url = https(item.optString("url")) ?: return@mapNotNull null
                (item.optLong("width") * item.optLong("height")) to url
            }.maxByOrNull { it.first }?.second?.let { return it }
        }
        return listOf("largeUrl", "mediumUrl", "preview").firstNotNullOfOrNull { https(block.optString(it)) }
    }

    private fun classify(types: List<String>): CreatorPostKind {
        val kinds = types.mapNotNull {
            when (it) {
                "ok_video", "video" -> CreatorPostKind.VIDEO
                "image" -> CreatorPostKind.IMAGE
                "text", "header", "link", "list", "smile" -> CreatorPostKind.TEXT
                "audio_file" -> CreatorPostKind.AUDIO
                "file" -> CreatorPostKind.FILE
                else -> null
            }
        }.distinct()
        return when {
            kinds.isEmpty() -> CreatorPostKind.OTHER
            kinds.size > 1 -> CreatorPostKind.MIXED
            else -> kinds.single()
        }
    }

    private fun listText(items: JSONArray?): String {
        if (items == null) return ""
        return buildList {
            for (index in 0 until items.length()) {
                val item = items.optJSONObject(index) ?: continue
                val data = item.optJSONArray("data")
                if (data != null) {
                    for (i in 0 until data.length()) {
                        val block = data.optJSONObject(i) ?: continue
                        if (block.optString("type") in setOf("text", "header")) {
                            cleanBoostyDescription(block.opt("content")?.toString().orEmpty())
                                .takeIf(String::isNotBlank)?.let(::add)
                        }
                    }
                }
                addAll(listText(item.optJSONArray("items")).lines().filter(String::isNotBlank))
            }
        }.joinToString("\n") { "• $it" }
    }

    private fun normalizeBlogSlug(value: String): String {
        val raw = value.trim().trimEnd('/')
        if (raw.isBlank()) return ""
        val path = runCatching {
            URI(if (raw.startsWith("http")) raw else "https://boosty.to/$raw").path
        }.getOrNull().orEmpty().trim('/')
        return path.substringBefore('/').takeIf(String::isNotBlank) ?: raw.substringBefore('/')
    }

    private fun https(value: String): String? =
        value.takeIf { it.startsWith("https://", ignoreCase = true) }

    private fun safeWebUrl(value: String): String? =
        value.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
}
