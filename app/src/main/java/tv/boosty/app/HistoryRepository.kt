package tv.boosty.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

internal object HistoryVideoParser {
    fun parse(item: JSONObject): BoostyApiClient.Video? {
        val storedId = item.optString("id").takeIf(String::isNotBlank) ?: return null
        val blog = item.optString("blog").trim().trim('/')
        val postId = item.optString("postId").takeIf(String::isNotBlank).orEmpty()
        val id = when {
            blog.isNotBlank() && postId.isNotBlank() && !storedId.startsWith("$blog:$postId:video:") -> "$blog:$postId"
            else -> storedId
        }
        val videoId = item.optString("videoId").takeIf { it.isNotBlank() }
        val variants = item.optJSONArray("streamVariants")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    val variant = array.optJSONObject(index) ?: continue
                    val label = variant.optString("label").takeIf(String::isNotBlank) ?: continue
                    val url = variant.optString("url").takeIf { it.startsWith("https://") } ?: continue
                    add(BoostyApiClient.StreamVariant(label, url))
                }
            }
        }.orEmpty()
        val candidates = item.optJSONArray("streamCandidates")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optString(index).takeIf { it.startsWith("https://") }
            }
        }.orEmpty().ifEmpty { listOfNotNull(item.optString("stream").takeIf { it.startsWith("https://") }) }
        val stream = item.optString("stream").takeIf { it.startsWith("https://") }
            ?: variants.firstOrNull()?.url
            ?: candidates.firstOrNull()
        return BoostyApiClient.Video(
            id = id,
            postId = item.optString("postId"),
            blogUrl = item.optString("blog"),
            creator = item.optString("creator"),
            title = item.optText("title", "Публикация"),
            description = item.optString("description"),
            preview = item.optString("preview").takeIf { it.startsWith("https://") },
            streamUrl = stream,
            date = item.optLong("date"),
            duration = item.optLong("duration").takeIf { it > 0L },
            access = null,
            streamCandidates = candidates.ifEmpty { listOfNotNull(stream) },
            streamVariants = variants
        )
    }
}

/** Account-scoped history JSON with one-time migration of the legacy global list. */
internal object HistoryStore {
    fun read(context: android.content.Context): JSONArray {
        val prefs = context.getSharedPreferences(
            SharedPreferencesHistoryRepository.HISTORY_PREFERENCES,
            android.content.Context.MODE_PRIVATE
        )
        val key = itemsKey(context)
        prefs.getString(key, null)?.let { return runCatching { JSONArray(it) }.getOrDefault(JSONArray()) }
        if (key != "items_default") {
            val defaultKey = "items_default"
            prefs.getString(defaultKey, null)?.let { defaultValue ->
                prefs.edit().putString(key, defaultValue).remove(defaultKey).apply()
                return runCatching { JSONArray(defaultValue) }.getOrDefault(JSONArray())
            }
        }
        val legacy = prefs.getString(SharedPreferencesHistoryRepository.HISTORY_ITEMS_KEY, null)
            ?: return JSONArray()
        val parsed = runCatching { JSONArray(legacy) }.getOrDefault(JSONArray())
        prefs.edit().putString(key, parsed.toString())
            .remove(SharedPreferencesHistoryRepository.HISTORY_ITEMS_KEY)
            .apply()
        return parsed
    }

    fun append(context: android.content.Context, video: BoostyApiClient.Video) {
        val prefs = context.getSharedPreferences(
            SharedPreferencesHistoryRepository.HISTORY_PREFERENCES,
            android.content.Context.MODE_PRIVATE
        )
        val key = itemsKey(context)
        val old = read(context)
        val next = JSONArray().put(VideoJson.write(video))
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            if (item.optString("id") != video.id && next.length() < 40) next.put(item)
        }
        prefs.edit().putString(key, next.toString()).apply()
    }

    fun clear(context: android.content.Context) {
        val prefs = context.getSharedPreferences(
            SharedPreferencesHistoryRepository.HISTORY_PREFERENCES,
            android.content.Context.MODE_PRIVATE
        )
        prefs.edit()
            .remove(itemsKey(context))
            .remove(SharedPreferencesHistoryRepository.HISTORY_ITEMS_KEY)
            .apply()
    }

    fun exportJson(context: android.content.Context): String = read(context).toString()

    fun importJson(context: android.content.Context, json: String): Boolean = runCatching {
        val parsed = JSONArray(json)
        val prefs = context.getSharedPreferences(
            SharedPreferencesHistoryRepository.HISTORY_PREFERENCES,
            android.content.Context.MODE_PRIVATE
        )
        prefs.edit().putString(itemsKey(context), parsed.toString()).apply()
        true
    }.getOrDefault(false)

    private fun itemsKey(context: android.content.Context): String {
        val account = context.getSharedPreferences(
            SettingsRepositoryCompat.ACCOUNT_PREFS,
            android.content.Context.MODE_PRIVATE
        ).getString(SettingsRepositoryCompat.KEY_ACCOUNT, null)
            ?.takeIf { it.isNotBlank() }
            ?.lowercase()
            ?: "default"
        return "items_$account"
    }
}

interface HistoryRepository {
    fun load(): List<BoostyApiClient.Video>
    fun clear()
}

class SharedPreferencesHistoryRepository(
    context: Context
) : HistoryRepository {
    private val appContext = context.applicationContext
    private val positions: SharedPreferences =
        context.getSharedPreferences(PLAYBACK_POSITIONS_PREFERENCES, Context.MODE_PRIVATE)

    override fun load(): List<BoostyApiClient.Video> {
        val array = HistoryStore.read(appContext)
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                HistoryVideoParser.parse(item)?.let(::add)
            }
        }
    }

    override fun clear() {
        HistoryStore.clear(appContext)
        positions.edit().clear().apply()
        WatchProgressRepository.get(appContext).clearAll()
    }

    companion object {
        const val HISTORY_PREFERENCES = "boosty_tv_history"
        const val HISTORY_ITEMS_KEY = "items"
        const val PLAYBACK_POSITIONS_PREFERENCES = "playback_positions"
    }
}
