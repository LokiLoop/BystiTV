package tv.boosty.app

import org.json.JSONArray
import org.json.JSONObject
import tv.boosty.player.VideoQuality
import java.net.URI

/**
 * Converts Boosty post JSON into the app's video model.
 * Kept independent from networking/session state so payload handling can be unit-tested.
 */
internal object BoostyPostParser {
    fun parse(posts: JSONArray, defaultBlog: String? = null): List<BoostyApiClient.Video> {
        val result = ArrayList<BoostyApiClient.Video>()
        for (i in 0 until posts.length()) {
            val post = posts.optJSONObject(i) ?: continue
            val user = post.optJSONObject("user") ?: JSONObject()
            val blog = normalizeBlogSlug(user.optString("blogUrl").ifBlank { defaultBlog.orEmpty() })
            if (blog.isBlank()) continue
            val title = post.optText("title", "Публикация")
            val blocks = post.optJSONArray("data") ?: JSONArray()
            val hasAccess = post.optBoolean("hasAccess", false)
            var description = ""
            var preview: String? = firstImageUrl(post.optJSONArray("teaser")) ?: firstImageUrl(blocks)
            var stream: String? = null
            var streamCandidates: List<String> = emptyList()
            var streamVariants: List<BoostyApiClient.StreamVariant> = emptyList()
            var duration: Long? = null
            var hasVideo = false
            var firstVideoBlockResolved = false
            var videoId: String? = null
            val stablePostId = post.optString("id").ifBlank { post.optString("intId") }
            if (stablePostId.isBlank()) continue
            for (j in 0 until blocks.length()) {
                val block = blocks.optJSONObject(j) ?: continue
                when (block.optString("type")) {
                    "text", "header" -> if (description.length < 600) {
                        val cleaned = cleanBoostyDescription(block.opt("content")?.toString().orEmpty())
                        if (cleaned.isNotBlank()) description += cleaned + "\n"
                    }
                    "image" -> if (preview == null) preview = block.optString("url").takeIf { it.startsWith("http") }
                    "ok_video" -> {
                        hasVideo = true
                        if (!firstVideoBlockResolved) {
                        firstVideoBlockResolved = true
                        videoId = listOf("vid", "videoId", "id").firstNotNullOfOrNull {
                            block.optString(it).takeIf { value -> value.isNotBlank() }
                        }
                        if (preview == null) preview = customVideoPreview(block) ?: httpUrl(block.optString("defaultPreview"))
                        duration = block.optLong("duration").takeIf { it > 0 }
                        val urls = block.optJSONArray("playerUrls")
                        if (urls != null) {
                            // Prefer adaptive/container-aware streams over a high-bitrate
                            // progressive MP4. Some Boosty MP4 variants contain malformed
                            // AVC NAL length fields on older Android TV hardware.
                            val candidates = (0 until urls.length()).mapNotNull { index ->
                                val item = urls.optJSONObject(index) ?: return@mapNotNull null
                                val url = item.optString("url")
                                    .takeIf { hasAccess && it.startsWith("https://") }
                                    ?: return@mapNotNull null
                                val kind = item.optString("type").lowercase()
                                val isAdaptive = kind.contains("hls") ||
                                    kind.contains("dash") ||
                                    url.substringBefore("?").endsWith(".m3u8", true) ||
                                    url.substringBefore("?").endsWith(".mpd", true)
                                val label = if (isAdaptive) VideoQuality.AUTO else VideoQuality.normalize(kind)
                                val rank = when (label) {
                                    VideoQuality.AUTO -> 0
                                    "1080p" -> 1
                                    "720p" -> 2
                                    "480p" -> 3
                                    "360p" -> 4
                                    else -> 5
                                }
                                Triple(rank, index, BoostyApiClient.StreamVariant(label, url))
                            }
                            streamVariants = candidates.sortedWith(compareBy<Triple<Int, Int, BoostyApiClient.StreamVariant>> { it.first }.thenBy { it.second })
                                .map { it.third }.distinctBy { it.url }
                            streamCandidates = streamVariants.map { it.url }
                            stream = streamCandidates.firstOrNull()
                        }
                        if (stream == null) stream = block.optString("url").takeIf { it.startsWith("https://") && hasAccess }
                        if (streamCandidates.isEmpty()) streamCandidates = listOfNotNull(stream)
                        }
                    }
                    "video" -> {
                        hasVideo = true
                        if (preview == null) preview = customVideoPreview(block) ?: httpUrl(block.optString("defaultPreview"))
                    }
                }
            }
            // Keep video posts and posts that contain video links; never fabricate a stream URL.
            if (hasVideo) {
                val author = user.optString("name").ifBlank { blog }
                result += BoostyApiClient.Video("$blog:$stablePostId", stablePostId,
                    blog, author, title, description.trim(), preview, stream,
                    post.optLong("createdAt"), duration,
                    post.optJSONObject("subscriptionLevel")?.optString("name"), streamCandidates, streamVariants, videoId)
            }
        }
        return result
    }

    private fun httpUrl(value: String): String? =
        value.trim().takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }

    private fun firstImageUrl(items: JSONArray?): String? {
        if (items == null) return null
        for (index in 0 until items.length()) {
            val block = items.optJSONObject(index) ?: continue
            if (block.optString("type") == "image") bestImageUrl(block)?.let { return it }
        }
        return null
    }

    private fun bestImageUrl(block: JSONObject): String? {
        when (val raw = block.opt("url")) {
            is String -> httpUrl(raw)?.let { return it }
            is JSONObject -> listOf("original", "full", "large", "url", "src").firstNotNullOfOrNull { httpUrl(raw.optString(it)) }?.let { return it }
            is JSONArray -> (0 until raw.length()).mapNotNull { i ->
                val item = raw.optJSONObject(i) ?: return@mapNotNull null
                val url = httpUrl(item.optString("url")) ?: return@mapNotNull null
                (item.optLong("width") * item.optLong("height")) to url
            }.maxByOrNull { it.first }?.second?.let { return it }
        }
        return listOf("largeUrl", "mediumUrl", "preview").firstNotNullOfOrNull { httpUrl(block.optString(it)) }
    }

    private fun customVideoPreview(block: JSONObject): String? {
        val default = httpUrl(block.optString("defaultPreview"))
        val custom = httpUrl(block.optString("customPreview")) ?: httpUrl(block.optString("preview"))
        return custom?.takeIf { it != default }
    }

    private fun normalizeBlogSlug(value: String): String {
        val raw = value.trim().trimEnd('/')
        if (raw.isBlank()) return ""
        val uri = runCatching {
            URI(if (raw.startsWith("http", ignoreCase = true)) raw else "https://boosty.to/$raw")
        }.getOrNull()
        val path = uri?.path.orEmpty().trim('/')
        return path.substringBefore('/').takeIf { it.isNotBlank() } ?: raw.substringBefore('/')
    }
}
