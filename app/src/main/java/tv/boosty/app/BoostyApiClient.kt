package tv.boosty.app

import org.json.JSONTokener

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Reads a JSON string field, treating blank and literal "null" as missing. */
internal fun JSONObject.optText(name: String, fallback: String = ""): String =
    optString(name).takeUnless { it.isBlank() || it == "null" } ?: fallback

internal fun JSONObject.optTextOrNull(name: String): String? =
    optString(name).takeUnless { it.isBlank() || it == "null" }

/**
 * Extracts plain text from Boosty Draft.js tuples and nested data/content payloads.
 */
fun cleanBoostyDescription(rawText: String): String {
    if (rawText.isBlank()) return ""
    fun extract(value: Any?): List<String> = when (value) {
        is JSONArray -> {
            val types = setOf("unstyled", "header-one", "header-two", "blockquote",
                "unordered-list-item", "ordered-list-item", "code-block")
            if (value.length() >= 2 && value.opt(0) is String &&
                value.opt(1) is String && value.optString(1) in types) listOf(value.optString(0))
            else buildList { for (i in 0 until value.length()) addAll(extract(value.opt(i))) }
        }
        is JSONObject -> {
            val key = listOf("data", "content", "blocks", "text").firstOrNull { value.has(it) }
            if (key == null) emptyList() else extract(value.opt(key))
        }
        is String -> {
            val s = value.trim()
            if ((s.startsWith("[") || s.startsWith("{")) &&
                runCatching { JSONTokener(s).nextValue() }.isSuccess) {
                val nested = runCatching { JSONTokener(s).nextValue() }.getOrNull()
                if (nested is JSONArray || nested is JSONObject) extract(nested) else listOf(value)
            } else listOf(value)
        }
        else -> emptyList()
    }
    val parsed = runCatching { JSONTokener(rawText.trim()).nextValue() }.getOrNull()
    val blocks = if (parsed is JSONArray || parsed is JSONObject) extract(parsed) else {
        val pattern = Regex("""\[\s*"((?:\\.|[^"\\])*)"\s*,\s*"[a-zA-Z0-9_-]+"\s*,\s*\[(?:[^\[\]]|\[[^\[\]]*\])*\]\s*\]""")
        val found = pattern.findAll(rawText).map { it.groupValues[1] }.toList()
        if (found.isNotEmpty()) found else listOf(rawText)
    }
    return blocks.asSequence()
        .map { it.replace("\\\"", "\"").replace("\\\\", "\\").trim() }
        .filter { it.isNotBlank() }
        .joinToString("\n")
        .replace(Regex("""[ \t]+\n"""), "\n")
        .replace(Regex("""\n{3,}"""), "\n\n")
        .trim()
}

/**
 * Minimal Boosty API client with read operations and narrowly scoped comments. The API is undocumented and may change.
 * Session material is encrypted with an Android Keystore AES-GCM key.
 */
class BoostyApiClient(private val context: Context) {
    data class Creator(
        val blogUrl: String,
        val name: String,
        val avatar: String?,
        val description: String?,
        val coverUrl: String? = null
    )
    data class Video(val id: String, val postId: String, val blogUrl: String, val creator: String,
                     val title: String, val description: String, val preview: String?,
                     val streamUrl: String?, val date: Long, val duration: Long?, val access: String?,
                     val streamCandidates: List<String> = streamUrl?.let(::listOf).orEmpty(),
                     val streamVariants: List<StreamVariant> = emptyList(),
                     val videoId: String? = null)
    data class StreamVariant(val label: String, val url: String)
    data class Tag(val id: String, val title: String)
    data class LiveStatus(val isLive: Boolean, val title: String, val streamUrl: String?, val preview: String?)

    private val prefs = context.getSharedPreferences("boosty_secure_session", Context.MODE_PRIVATE)
    private val keyAlias = "boostytv_session_key"

    fun importCookies(cookieHeader: String) {
        val cookies = cookieHeader.split(";").mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else it.substring(0, i).trim() to it.substring(i + 1).trim()
        }.toMap()
        val authRaw = cookies["auth"] ?: throw IllegalStateException("Boosty auth cookie not found")
        importSession(authRaw, cookies["_clientId"].orEmpty())
    }

    /**
     * Accepts the exact auth/clientId pair used by the phone pairing handoff.
     * The auth value can be plain JSON or URL-encoded JSON, like the cookie.
     */
    fun importSession(rawAuth: String, clientId: String) {
        val trimmed = rawAuth.trim()
        val decoded = if (trimmed.startsWith("{")) trimmed
        else runCatching { android.net.Uri.decode(trimmed) }.getOrDefault(trimmed)
        val auth = JSONObject(decoded)
        val rawExpires = auth.optLong("expiresAt", 0L)
        val expiresAt = if (rawExpires in 1L..9_999_999_999L) rawExpires * 1_000L else rawExpires
        val session = JSONObject().put("accessToken", auth.optString("accessToken"))
            .put("refreshToken", auth.optString("refreshToken"))
            .put("expiresAt", expiresAt)
            .put("deviceId", clientId.trim())
        require(session.optString("accessToken").isNotBlank() && session.optString("refreshToken").isNotBlank()
                && session.optString("deviceId").isNotBlank()) { "Boosty session is incomplete" }
        saveEncrypted(session.toString())
    }

    data class PhoneChallenge(val verificationId: String, val delivery: String?)

    /**
     * Requests an SMS verification code using the same public web endpoints as
     * Boosty's browser client (auth/phone/verification_code/...).
     */
    fun requestPhoneCode(phone: String, deviceId: String): PhoneChallenge {
        val body = formBody(
            "phone" to phone,
            "device_id" to deviceId,
            "device_os" to "web"
        )
        val response = publicPhoneRequest(
            method = "POST",
            path = "/auth/phone/verification_code/send",
            body = body,
            deviceId = deviceId
        )
        val data = response.optJSONObject("data") ?: response
        val phoneCode = data.optJSONObject("phoneCode")
            ?: data.optJSONObject("phone_code")
            ?: data
        val code = phoneCode.optString("code").takeIf { it.isNotBlank() && it != "null" }
            ?: throw IllegalStateException("Boosty не вернул идентификатор проверки")
        return PhoneChallenge(code, phoneCode.optString("sentTransport").takeIf { it.isNotBlank() })
    }

    fun confirmPhoneCode(
        phone: String,
        challenge: String,
        smsCode: String,
        deviceId: String
    ) {
        val body = formBody(
            "phone" to phone,
            "code" to challenge,
            "sms_code" to smsCode,
            "device_id" to deviceId,
            "device_os" to "web"
        )
        val response = publicPhoneRequest(
            method = "PUT",
            path = "/auth/phone/verification_code/confirm",
            body = body,
            deviceId = deviceId
        )
        val tokens = response.optJSONObject("data") ?: response
        val access = tokens.optString("access_token").ifBlank { tokens.optString("accessToken") }
        val refresh = tokens.optString("refresh_token").ifBlank { tokens.optString("refreshToken") }
        val expiresIn = tokens.optLong("expires_in", 0L)
            .takeIf { it > 0L } ?: tokens.optLong("expiresIn", 0L)
        require(access.isNotBlank() && refresh.isNotBlank()) {
            "Boosty не выдал токены после подтверждения кода"
        }
        val session = JSONObject()
            .put("accessToken", access)
            .put("refreshToken", refresh)
            .put("expiresAt", System.currentTimeMillis() + expiresIn.coerceAtLeast(3600L) * 1000L)
            .put("deviceId", deviceId)
        saveEncrypted(session.toString())
    }

    private fun formBody(vararg values: Pair<String, String>): ByteArray =
        values.joinToString("&") { (key, value) ->
            URLEncoder.encode(key, "UTF-8") + "=" + URLEncoder.encode(value, "UTF-8")
        }.toByteArray(StandardCharsets.UTF_8)

    private fun publicPhoneRequest(
        method: String,
        path: String,
        body: ByteArray,
        deviceId: String
    ): JSONObject {
        val connection = (URL("https://api.boosty.to$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            doOutput = true
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("X-From-Id", deviceId)
            setRequestProperty("Origin", "https://boosty.to")
            setRequestProperty("Referer", "https://boosty.to/")
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            )
        }
        connection.outputStream.use { it.write(body) }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val raw = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
        connection.disconnect()
        if (code !in 200..299) {
            val apiError = runCatching { JSONObject(raw).optString("error") }.getOrDefault("")
            val message = when {
                apiError == "invalid_check" -> "Неверный или истёкший код. Запросите новый."
                apiError == "denied_phone_prefix" -> "Этот номер не поддерживается Boosty."
                apiError == "denied_phone_registration" -> "Вход по этому номеру недоступен."
                apiError == "sms_gate_ratelimit" || code == 429 -> "Слишком много попыток. Попробуйте позже."
                code == 400 || code == 401 -> "Не удалось подтвердить код. Проверьте номер и код."
                else -> "Boosty API error ($code)"
            }
            throw IllegalStateException(message)
        }
        return JSONObject(raw)
    }

    fun hasSession(): Boolean = runCatching { loadSession(); true }.getOrDefault(false)

    fun clearSession() {
        prefs.edit().remove("session_iv").remove("session_data").apply()
    }

    fun currentUser(): JSONObject = request("GET", "/v1/user/current")

    /**
     * Experimental global creator search. The endpoint is undocumented and must
     * remain isolated behind the repository until verified against live responses.
     */
    fun searchCreators(query: String, offset: String? = null, limit: Int = 20): CreatorSearchPage {
        val normalized = query.trim().take(120)
        require(normalized.isNotBlank()) { "Введите имя или название автора" }
        val safeLimit = limit.coerceIn(1, 50)
        val path = buildString {
            append("/v1/search/blog/?search_query=")
            append(URLEncoder.encode(normalized, "UTF-8"))
            append("&limit=").append(safeLimit)
            if (!offset.isNullOrBlank()) append("&offset=").append(URLEncoder.encode(offset, "UTF-8"))
        }
        return CreatorSearchParser.parse(request("GET", path))
    }

    fun subscriptions(): List<Creator> {
        val result = LinkedHashMap<String, Creator>()
        var offset: String? = null
        repeat(MAX_SUBSCRIPTION_PAGES) { pageIndex ->
            val query = buildString {
                append("/v1/user/subscriptions?limit=100&with_follow=false")
                if (!offset.isNullOrBlank()) append("&offset=").append(URLEncoder.encode(offset, "UTF-8"))
            }
            val page = SubscriptionsPageParser.parse(request("GET", query), offset)
            page.creators.forEach { creator -> result[creator.blogUrl] = creator }
            if (!page.hasNext) return result.values.toList()

            val next = requireNotNull(page.nextOffset)
            check(next != offset) { "Boosty вернул повторяющийся cursor подписок" }
            if (pageIndex == MAX_SUBSCRIPTION_PAGES - 1) {
                throw IllegalStateException("Список подписок превышает безопасный лимит страниц; снимок не считается полным")
            }
            offset = next
        }
        error("Не удалось завершить загрузку подписок")
    }

    data class PostPage(val items: List<Video>, val nextOffset: String?, val hasNext: Boolean)

    fun feedPage(offset: String? = null): PostPage =
        loadPosts("/v1/feed/post/", null, true, offset, limit = DEFAULT_PAGE_ITEMS)

    fun postsPage(
        blog: String,
        offset: String? = null,
        limit: Int = AUTHOR_PAGE_ITEMS
    ): PostPage {
        val slug = normalizeBlogSlug(blog)
        require(slug.isNotBlank()) { "Не удалось определить адрес блога автора" }
        return loadPosts(
            "/v1/blog/${URLEncoder.encode(slug, "UTF-8")}/post/",
            slug,
            false,
            offset,
            limit = limit
        )
    }

    /** One post by its UUID, including videos older than the first author page. */
    fun postById(blog: String, postId: String): Video? = runCatching {
        val slug = normalizeBlogSlug(blog)
        if (slug.isBlank() || postId.isBlank()) return null
        val json = request(
            "GET",
            "/v1/blog/${URLEncoder.encode(slug, "UTF-8")}/post/${URLEncoder.encode(postId, "UTF-8")}"
        )
        BoostyPostParser.parse(JSONArray().put(json), slug).firstOrNull()
    }.getOrNull()

    /** Stores the watch position on the Boosty account (web player timecode). */
    fun saveVideoTimeCode(videoId: String, positionMs: Long): Boolean = runCatching {
        val seconds = (positionMs / 1_000L).coerceAtLeast(0L)
        val path = "/viewstat/video/${URLEncoder.encode(videoId, "UTF-8")}/timecode/"
        request(
            "PUT",
            path,
            body = JSONObject().put("time_code", seconds).toString().toByteArray(StandardCharsets.UTF_8),
            contentType = "application/json"
        )
        true
    }.getOrDefault(false)

    /** Loads the full creator post feed without narrowing it to video-only entries. */
    fun creatorPostsPage(blog: String, offset: String? = null): CreatorPostPage {
        val slug = normalizeBlogSlug(blog)
        require(slug.isNotBlank()) { "Не удалось определить адрес блога автора" }
        val query = buildString {
            append("/v1/blog/${URLEncoder.encode(slug, "UTF-8")}/post/?limit=$DEFAULT_PAGE_ITEMS")
            if (!offset.isNullOrBlank()) append("&offset=").append(URLEncoder.encode(offset, "UTF-8"))
        }
        return CreatorPostPageParser.parse(request("GET", query), slug, offset)
    }

    /**
     * One logical author page: Boosty accepts at most a modest per-request
     * limit, so the page is assembled from several safe requests and capped at
     * 500 videos. The returned offset points to the next logical page.
     */
    fun authorVideoPage(
        blog: String,
        tagId: String? = null,
        offset: String? = null
    ): PostPage {
        val collected = LinkedHashMap<String, Video>()
        var cursor = offset
        var pages = 0
        var hasNext = true
        while (pages < 5 && collected.size < AUTHOR_LOGICAL_PAGE_ITEMS && hasNext) {
            val remaining = AUTHOR_LOGICAL_PAGE_ITEMS - collected.size
            val requestLimit = remaining.coerceAtMost(AUTHOR_PAGE_ITEMS)
            val page = if (tagId.isNullOrBlank()) {
                postsPage(blog, cursor, limit = requestLimit)
            } else {
                taggedPostsPage(blog, tagId, cursor, limit = requestLimit)
            }
            page.items.forEach { collected.getOrPut(it.id) { it } }
            hasNext = page.hasNext && !page.nextOffset.isNullOrBlank() && page.nextOffset != cursor
            cursor = page.nextOffset
            pages += 1
        }
        return PostPage(
            items = collected.values.toList(),
            nextOffset = cursor,
            hasNext = hasNext
        )
    }

    /** Read-only candidate endpoint for public creator subscription levels. */
    fun subscriptionLevels(blog: String): List<CreatorSubscriptionLevel> {
        val slug = normalizeBlogSlug(blog)
        require(slug.isNotBlank()) { "Не удалось определить адрес блога автора" }
        val path = "/v1/blog/${URLEncoder.encode(slug, "UTF-8")}/subscription_level/?show_free_level=true"
        return SubscriptionLevelsParser.parse(request("GET", path))
    }

    fun taggedPostsPage(
        blog: String,
        tagId: String,
        offset: String? = null,
        limit: Int = AUTHOR_PAGE_ITEMS
    ): PostPage {
        val slug = normalizeBlogSlug(blog)
        require(slug.isNotBlank()) { "Не удалось определить адрес блога автора" }
        return loadPosts(
            "/v1/blog/${URLEncoder.encode(slug, "UTF-8")}/post/",
            slug,
            false,
            offset,
            tagId,
            limit = limit
        )
    }

    /** Collects the creator-assigned tags from post metadata, not from descriptions or guessed labels. */
    fun blogTags(blog: String): List<Tag> {
        val slug = normalizeBlogSlug(blog)
        require(slug.isNotBlank()) { "Не удалось определить адрес блога автора" }
        val found = LinkedHashMap<String, Tag>()
        var offset: String? = null
        repeat(50) {
            val query = buildString {
                append("/v1/blog/${URLEncoder.encode(slug, "UTF-8")}/post/?limit=100")
                if (!offset.isNullOrBlank()) append("&offset=").append(URLEncoder.encode(offset, "UTF-8"))
            }
            val json = request("GET", query)
            val posts = json.optJSONArray("data") ?: JSONArray()
            for (i in 0 until posts.length()) {
                val post = posts.optJSONObject(i) ?: continue
                val tags = post.optJSONArray("tags") ?: continue
                for (j in 0 until tags.length()) {
                    val tag = tags.optJSONObject(j) ?: continue
                    val id = tag.optTextOrNull("id") ?: continue
                    val title = tag.optText("title").ifBlank { tag.optText("name") }
                    if (title.isNotBlank()) found.getOrPut(id) { Tag(id, title) }
                }
            }
            val extra = json.optJSONObject("extra")
            val next = extra?.optString("offset")?.takeIf { it.isNotBlank() && it != "null" }
            if (extra?.optBoolean("isLast", true) != false || next == null || next == offset || posts.length() == 0) return found.values.toList()
            offset = next
        }
        return found.values.toList()
    }


    /** Detect only explicit live-state metadata; unknown API shapes safely remain offline. */
    fun liveStatus(blog: String): LiveStatus {
        val slug = normalizeBlogSlug(blog)
        require(slug.isNotBlank()) { "Не удалось определить адрес блога автора" }
        val json = request("GET", "/v1/blog/" + URLEncoder.encode(slug, "UTF-8") + "/post/?limit=30")
        val posts = json.optJSONArray("data") ?: JSONArray()
        for (i in 0 until posts.length()) {
            val post = posts.optJSONObject(i) ?: continue
            if (!hasLiveMarker(post) || !explicitlyActive(post)) continue
            return LiveStatus(true, post.optText("title", "Прямой эфир"),
                findStreamUrl(post), findHttpsValue(post, setOf("preview", "defaultpreview", "thumbnail")))
        }
        return LiveStatus(false, "", null, null)
    }

    private fun hasLiveMarker(value: Any?): Boolean {
        when (value) {
            is JSONObject -> {
                if (listOf("type", "kind", "contentType").any {
                    val v = value.optString(it).lowercase()
                    v.contains("live") || v.contains("stream") || v.contains("broadcast")
                }) return true
                val keys = value.keys()
                while (keys.hasNext()) if (hasLiveMarker(value.opt(keys.next()))) return true
            }
            is JSONArray -> for (i in 0 until value.length()) if (hasLiveMarker(value.opt(i))) return true
        }
        return false
    }

    private fun explicitlyActive(value: Any?): Boolean {
        val flags = setOf("islive", "is_live", "live_now", "livenow", "isactive", "is_active", "isbroadcasting")
        val states = setOf("live", "active", "started", "broadcasting", "in_progress")
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val item = value.opt(key)
                    if (key.lowercase() in flags && (item == true || item.toString() == "1")) return true
                    if (key.lowercase() in setOf("status", "state") && item.toString().lowercase() in states) return true
                    if (explicitlyActive(item)) return true
                }
            }
            is JSONArray -> for (i in 0 until value.length()) if (explicitlyActive(value.opt(i))) return true
        }
        return false
    }

    private fun findStreamUrl(value: Any?): String? {
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val item = value.opt(keys.next())
                    if (item is String && item.startsWith("https://") &&
                        (item.contains(".m3u8", true) || item.contains(".mpd", true))) return item
                    findStreamUrl(item)?.let { return it }
                }
            }
            is JSONArray -> for (i in 0 until value.length()) findStreamUrl(value.opt(i))?.let { return it }
        }
        return null
    }

    private fun findHttpsValue(value: Any?, keysWanted: Set<String>): String? {
        when (value) {
            is JSONObject -> {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val item = value.opt(key)
                    if (key.lowercase() in keysWanted && item is String && item.startsWith("https://")) return item
                    findHttpsValue(item, keysWanted)?.let { return it }
                }
            }
            is JSONArray -> for (i in 0 until value.length()) findHttpsValue(value.opt(i), keysWanted)?.let { return it }
        }
        return null
    }


    fun commentsPage(blog: String, postId: String, offset: Long? = null, limit: Int = 20): BoostyCommentsPage {
        val slug = normalizeBlogSlug(blog)
        require(slug.isNotBlank()) { "Не удалось определить автора" }
        require(postId.isNotBlank()) { "Не удалось определить публикацию" }
        val path = "/v1/blog/${URLEncoder.encode(slug, "UTF-8")}/post/${URLEncoder.encode(postId, "UTF-8")}/comment/?limit=${limit.coerceIn(1, 50)}&reply_limit=2&order=top" +
            if (offset != null && offset > 0L) "&offset=$offset" else ""
        return BoostyCommentsParser.parsePage(request("GET", path), offset)
    }

    fun createComment(blog: String, postId: String, text: String): BoostyComment {
        val slug = normalizeBlogSlug(blog)
        val message = text.trim()
        require(slug.isNotBlank()) { "Не удалось определить автора" }
        require(postId.isNotBlank()) { "Не удалось определить публикацию" }
        require(message.isNotEmpty()) { "Комментарий не может быть пустым" }
        require(message.length <= 10000) { "Комментарий слишком длинный" }
        val path = "/v1/blog/${URLEncoder.encode(slug, "UTF-8")}/post/${URLEncoder.encode(postId, "UTF-8")}/comment/"
        val multipart = BoostyCommentMultipartEncoder.encode(message)
        val response = request("POST", path, body = multipart.body, contentType = multipart.contentType)
        return BoostyCommentsParser.parseCreated(response)
    }

    private fun loadPosts(
        path: String,
        defaultBlog: String?,
        onlyAllowed: Boolean,
        offset: String?,
        tagsIds: String? = null,
        limit: Int = DEFAULT_PAGE_ITEMS
    ): PostPage {
        val query = buildString {
            append(path).append("?limit=").append(limit.coerceIn(1, MAX_PAGE_ITEMS))
            if (onlyAllowed) append("&only_allowed=true")
            if (!tagsIds.isNullOrBlank()) append("&tags_ids=").append(URLEncoder.encode(tagsIds, "UTF-8"))
            if (!offset.isNullOrBlank()) append("&offset=").append(URLEncoder.encode(offset, "UTF-8"))
        }
        val json = request("GET", query)
        return BoostyPostPageParser.parse(json, onlyAllowed, defaultBlog, offset)
    }



    fun blogCoverUrl(blog: String): String? {
        val slug = normalizeBlogSlug(blog)
        if (slug.isBlank()) return null
        return runCatching {
            val json = request("GET", "/v1/blog/${URLEncoder.encode(slug, "UTF-8")}")
            val data = json.optJSONObject("data") ?: json.optJSONObject("blog") ?: json
            val owner = data.optJSONObject("owner") ?: data.optJSONObject("user")
            val blogObj = data.optJSONObject("blog") ?: data
            sequenceOf(
                blogObj.optString("coverUrl"),
                blogObj.optJSONObject("cover")?.optString("url"),
                blogObj.optJSONObject("cover")?.optString("extraSmallUrl"),
                blogObj.optJSONObject("cover")?.optString("xLargeUrl"),
                blogObj.optString("bannerUrl"),
                blogObj.optJSONObject("banner")?.optString("url"),
                owner?.optString("coverUrl"),
                owner?.optJSONObject("cover")?.optString("url"),
                data.optString("coverUrl"),
                data.optJSONObject("cover")?.optString("url"),
                data.optString("bannerUrl")
            ).map { it?.trim().orEmpty() }
                .firstOrNull { it.startsWith("https://") }
        }.getOrNull()
    }

    private fun normalizeBlogSlug(value: String): String {
        val raw = value.trim().trimEnd('/')
        if (raw.isBlank()) return ""
        val uri = runCatching { android.net.Uri.parse(if (raw.startsWith("http")) raw else "https://boosty.to/$raw") }.getOrNull()
        val path = uri?.path.orEmpty().trim('/')
        return path.substringBefore('/').takeIf { it.isNotBlank() } ?: raw.substringBefore('/')
    }

    private fun parsePosts(posts: JSONArray, defaultBlog: String? = null): List<Video> =
        BoostyPostParser.parse(posts, defaultBlog)

    private fun sessionExpiresSoon(session: JSONObject): Boolean {
        val expiresAt = session.optLong("expiresAt", 0L)
        return expiresAt > 0L && System.currentTimeMillis() >= expiresAt - 60_000L
    }

    private fun request(method: String, path: String, retried: Boolean = false, body: ByteArray? = null, contentType: String? = null): JSONObject {
        var session = loadSession()
        if (sessionExpiresSoon(session)) {
            runCatching { refreshIfNeeded(session) }
            session = runCatching { loadSession() }.getOrElse { session }
        }
        val conn = (URL("https://api.boosty.to$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11; Android TV) AppleWebKit/537.36 Chrome/120 Safari/537.36")
            setRequestProperty("Authorization", "Bearer " + session.optString("accessToken"))
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", requireNotNull(contentType)) }
        }
        if (body != null) conn.outputStream.use { it.write(body) }
        val code = conn.responseCode
        if (code == 401 && !retried) {
            conn.disconnect()
            refreshIfNeeded(session)
            return request(method, path, true, body, contentType)
        }
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val responseBody = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) {
            val message = when (code) {
                401 -> "Сессия Boosty недействительна. Войдите в аккаунт заново."
                403 -> "Boosty запретил это действие: проверьте доступ к публикации и разрешение на комментарии."
                404 -> "Публикация или комментарии больше недоступны на Boosty."
                429 -> "Boosty временно ограничил запросы. Попробуйте позже."
                else -> "Boosty API error ($code)"
            }
            throw IllegalStateException(message)
        }
        return JSONObject(responseBody)
    }
    /**
     * Avoids rotating a refresh token more than once when concurrent requests receive 401.
     * The latest encrypted session is re-read while holding a process-wide lock.
     */
    private fun refreshIfNeeded(rejectedSession: JSONObject) {
        tokenRefreshCoordinator.refreshIfUnchanged(
            staleAccessToken = rejectedSession.optString("accessToken"),
            loadCurrentSession = {
                val latest = loadSession()
                latest.optString("accessToken") to latest
            },
            refresh = ::refresh
        )
    }

    private fun refresh(session: JSONObject) {
        val body = "device_id=" + URLEncoder.encode(session.optString("deviceId"), "UTF-8") +
            "&device_os=web&grant_type=refresh_token&refresh_token=" +
            URLEncoder.encode(session.optString("refreshToken"), "UTF-8")
        val conn = (URL("https://api.boosty.to/oauth/token/").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11; Android TV) AppleWebKit/537.36 Chrome/120 Safari/537.36")
        }
        conn.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("Сессия Boosty истекла или отозвана. Войдите в аккаунт заново.")
        val tokens = JSONObject(response)
        session.put("accessToken", tokens.optString("access_token"))
            .put("refreshToken", tokens.optString("refresh_token"))
            .put("expiresAt", System.currentTimeMillis() + tokens.optLong("expires_in") * 1000L)
        saveEncrypted(session.toString()) // refresh tokens rotate; persist before retry
    }

    private fun saveEncrypted(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))
        prefs.edit().putString("session_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("session_data", Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    private fun loadSession(): JSONObject {
        val iv = Base64.decode(prefs.getString("session_iv", null) ?: throw IllegalStateException("Сначала войдите в Boosty"), Base64.NO_WRAP)
        val data = Base64.decode(prefs.getString("session_data", null) ?: throw IllegalStateException("Сначала войдите в Boosty"), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return JSONObject(String(cipher.doFinal(data), StandardCharsets.UTF_8))
    }

    private fun getOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }
    companion object {
        /** Hard safety ceiling for a single API page. */
        const val MAX_PAGE_ITEMS = 500
        /** Boosty rejects very large limits; 100 is used per HTTP request. */
        const val AUTHOR_PAGE_ITEMS = 100
        /** Logical author page: half of the previous 500-item preload. */
        const val AUTHOR_LOGICAL_PAGE_ITEMS = 250
        /** Compact page size for the mixed home feed and creator publications. */
        const val DEFAULT_PAGE_ITEMS = 24
        private val tokenRefreshCoordinator = TokenRefreshCoordinator<JSONObject>()
        private const val MAX_SUBSCRIPTION_PAGES = 10
    }

}
