package tv.boosty.app

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class TagsLoadResult(
    val blog: String?,
    val creatorName: String?,
    val tags: List<BoostyApiClient.Tag>,
    val fromCache: Boolean,
    val warning: String? = null
)

interface TagsRepository {
    fun hasSession(): Boolean
    suspend fun loadTags(forceRefresh: Boolean): TagsLoadResult
}

class SharedPreferencesTagsRepository(
    context: Context,
    private val api: BoostyApiClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : TagsRepository {
    private val preferences = context.getSharedPreferences(MainActivity.PREFS, Context.MODE_PRIVATE)

    override fun hasSession(): Boolean = api.hasSession()

    override suspend fun loadTags(forceRefresh: Boolean): TagsLoadResult = withContext(ioDispatcher) {
        val blog = preferences.getString(KEY_LAST_CREATOR_BLOG, null)
            ?.takeIf(String::isNotBlank)
            ?: return@withContext TagsLoadResult(null, null, emptyList(), fromCache = false)
        val creatorName = preferences.getString(KEY_LAST_CREATOR_NAME, null)
            ?.takeIf(String::isNotBlank) ?: blog
        val cachedBlog = preferences.getString(KEY_TAGS_CACHE_BLOG, null)
        val cachedJson = preferences.getString(KEY_TAGS_CACHE_JSON, null)
        val cachedTags = if (cachedBlog == blog && !cachedJson.isNullOrBlank()) {
            parseTags(cachedJson)
        } else emptyList()

        if (!forceRefresh && cachedBlog == blog && cachedJson != null) {
            return@withContext TagsLoadResult(blog, creatorName, cachedTags, fromCache = true)
        }

        try {
            val freshTags = api.blogTags(blog)
            val array = JSONArray()
            freshTags.forEach { tag ->
                array.put(JSONObject().put("id", tag.id).put("title", tag.title))
            }
            preferences.edit()
                .putString(KEY_TAGS_CACHE_BLOG, blog)
                .putString(KEY_TAGS_CACHE_JSON, array.toString())
                .putLong(KEY_TAGS_CACHE_TIME, System.currentTimeMillis())
                .apply()
            TagsLoadResult(blog, creatorName, freshTags, fromCache = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (cachedBlog == blog && cachedJson != null) {
                TagsLoadResult(
                    blog, creatorName, cachedTags, fromCache = true,
                    warning = "Не удалось обновить список. Показаны сохранённые теги."
                )
            } else {
                throw failure
            }
        }
    }

    private fun parseTags(json: String): List<BoostyApiClient.Tag> = runCatching {
        val array = JSONArray(json)
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optText("id")
                val title = item.optText("title")
                if (id.isNotBlank() && title.isNotBlank()) add(BoostyApiClient.Tag(id, title))
            }
        }
    }.getOrDefault(emptyList())

    companion object {
        const val KEY_LAST_CREATOR_BLOG = "last_creator_blog"
        const val KEY_LAST_CREATOR_NAME = "last_creator_name"
        const val KEY_TAGS_CACHE_BLOG = "tags_cache_blog"
        const val KEY_TAGS_CACHE_JSON = "tags_cache_json"
        const val KEY_TAGS_CACHE_TIME = "tags_cache_time"
    }
}
