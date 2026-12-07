package tv.boosty.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class LibraryQueueSnapshot(
    val items: List<BoostyApiClient.Video>,
    val index: Int,
    val positionMs: Long,
    val updatedAtMs: Long
)

/** Small persistence boundary so the library logic is unit-testable without Android. */
internal interface LibraryPrefs {
    fun getString(key: String, defaultValue: String?): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
    fun contains(key: String): Boolean
}

private class SharedPreferencesLibraryPrefs(
    private val preferences: android.content.SharedPreferences
) : LibraryPrefs {
    override fun getString(key: String, defaultValue: String?): String? =
        preferences.getString(key, defaultValue)

    override fun putString(key: String, value: String) {
        preferences.edit().putString(key, value).apply()
    }

    override fun remove(key: String) {
        preferences.edit().remove(key).apply()
    }

    override fun contains(key: String): Boolean = preferences.contains(key)
}

/**
 * Lightweight local library: watch later, favourite videos, manual watched
 * marks and the last playback queue. Everything is scoped to the current
 * Boosty account so switching accounts cannot leak one library into another.
 *
 * Stored as compact JSON in one SharedPreferences file: no Room/Hilt/Paging
 * dependency, which keeps the APK and cold start small on 1 GB TV sticks.
 */
class PersonalLibraryRepository internal constructor(
    private val prefs: LibraryPrefs,
    private val accountKeyProvider: () -> String
) {
    constructor(context: Context) : this(
        SharedPreferencesLibraryPrefs(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ),
        {
            context.applicationContext.getSharedPreferences(
                SettingsRepositoryCompat.ACCOUNT_PREFS,
                Context.MODE_PRIVATE
            ).getString(SettingsRepositoryCompat.KEY_ACCOUNT, null)
                ?.takeIf { it.isNotBlank() }
                ?.lowercase()
                ?: "default"
        }
    )

    fun currentAccountKey(): String = accountKeyProvider().lowercase()

    // Parsed snapshots are reused so composables never re-parse the same JSON on
    // the main thread. All access happens under synchronized(this); writes refresh
    // the cache and imports/clears drop it entirely.
    private val entriesCache = mutableMapOf<String, List<LibraryEntry>>()
    private val queueCache = mutableMapOf<String, LibraryQueueSnapshot?>()
    private val marksCache = mutableMapOf<String, Set<String>>()

    private fun key(base: String): String = "${base}_${currentAccountKey()}"

    /** Move data written before the account key was known into the active account. */
    private fun ensureMigrated(base: String) {
        val current = key(base)
        if (current == "${base}_default" || prefs.contains(current)) return
        val legacy = prefs.getString("${base}_default", null) ?: return
        prefs.putString(current, legacy)
        prefs.remove("${base}_default")
        entriesCache.remove(current)
        queueCache.remove(current)
        marksCache.remove(current)
    }

    fun watchLater(): List<BoostyApiClient.Video> {
        ensureMigrated(KEY_LATER)
        return readEntries(key(KEY_LATER)).map { it.video }
    }

    fun favorites(): List<BoostyApiClient.Video> {
        ensureMigrated(KEY_FAVORITES)
        return readEntries(key(KEY_FAVORITES)).map { it.video }
    }

    fun isWatchLater(mediaId: String): Boolean = watchLater().any { it.id == mediaId }

    fun isFavorite(mediaId: String): Boolean = favorites().any { it.id == mediaId }

    /** Returns true when the video is now in watch later. */
    fun toggleWatchLater(video: BoostyApiClient.Video): Boolean = toggleEntry(KEY_LATER, video)

    /** Returns true when the video is now in favourites. */
    fun toggleFavorite(video: BoostyApiClient.Video): Boolean = toggleEntry(KEY_FAVORITES, video)

    private fun toggleEntry(base: String, video: BoostyApiClient.Video): Boolean {
        if (video.id.isBlank()) return false
        return synchronized(this) {
            ensureMigrated(base)
            val existing = readEntries(key(base))
            val wasPresent = existing.any { it.video.id == video.id }
            val next = if (wasPresent) {
                existing.filterNot { it.video.id == video.id }
            } else {
                (listOf(LibraryEntry(video, System.currentTimeMillis())) + existing).take(MAX_ENTRIES)
            }
            writeEntries(key(base), next)
            !wasPresent
        }
    }

    fun clearWatchLater() = synchronized(this) {
        val prefsKey = key(KEY_LATER)
        prefs.remove(prefsKey)
        entriesCache.remove(prefsKey)
        Unit
    }

    fun clearFavorites() = synchronized(this) {
        val prefsKey = key(KEY_FAVORITES)
        prefs.remove(prefsKey)
        entriesCache.remove(prefsKey)
        Unit
    }

    fun queue(): LibraryQueueSnapshot? = synchronized(this) {
        ensureMigrated(KEY_QUEUE)
        val prefsKey = key(KEY_QUEUE)
        if (queueCache.containsKey(prefsKey)) return queueCache[prefsKey]
        val raw = prefs.getString(prefsKey, null)
        val snapshot = if (raw == null) null else runCatching {
            val root = JSONObject(raw)
            val array = root.optJSONArray("items") ?: return@runCatching null
            val items = buildList {
                for (index in 0 until array.length()) {
                    HistoryVideoParser.parse(array.optJSONObject(index) ?: continue)?.let(::add)
                }
            }
            if (items.isEmpty()) null else LibraryQueueSnapshot(
                items = items,
                index = root.optInt("index", 0).coerceIn(0, items.lastIndex),
                positionMs = root.optLong("positionMs", 0L).coerceAtLeast(0L),
                updatedAtMs = root.optLong("updatedAtMs", 0L).coerceAtLeast(0L)
            )
        }.getOrNull()
        queueCache[prefsKey] = snapshot
        snapshot
    }

    fun isInQueue(mediaId: String): Boolean =
        queue()?.items?.any { it.id == mediaId } == true

    fun saveQueue(
        queue: List<BoostyApiClient.Video>,
        currentMediaId: String,
        positionMs: Long
    ) = synchronized(this) {
        val playable = queue.filter { it.streamUrl?.startsWith("https://") == true }.take(MAX_QUEUE)
        if (playable.isEmpty()) return
        val index = playable.indexOfFirst { it.id == currentMediaId }.coerceAtLeast(0)
        writeQueue(playable, index, positionMs)
    }

    fun updateQueuePosition(mediaId: String, positionMs: Long) = synchronized(this) {
        val snapshot = queue() ?: return
        val index = snapshot.items.indexOfFirst { it.id == mediaId }
        if (index < 0) return
        writeQueue(snapshot.items, index, positionMs)
    }

    fun removeFromQueue(mediaId: String) = synchronized(this) {
        val snapshot = queue() ?: return
        val removedIndex = snapshot.items.indexOfFirst { it.id == mediaId }
        if (removedIndex < 0) return
        val items = snapshot.items.toMutableList().apply { removeAt(removedIndex) }
        if (items.isEmpty()) {
            clearQueue()
            return
        }
        val newIndex = when {
            removedIndex < snapshot.index -> snapshot.index - 1
            removedIndex == snapshot.index -> removedIndex.coerceAtMost(items.lastIndex)
            else -> snapshot.index
        }.coerceIn(0, items.lastIndex)
        val newPos = if (removedIndex == snapshot.index) 0L else snapshot.positionMs
        writeQueue(items, newIndex, newPos)
    }

    fun moveQueueItem(mediaId: String, delta: Int) = synchronized(this) {
        val snapshot = queue() ?: return
        val from = snapshot.items.indexOfFirst { it.id == mediaId }
        if (from < 0) return
        val to = (from + delta).coerceIn(0, snapshot.items.lastIndex)
        if (to == from) return
        val items = snapshot.items.toMutableList()
        val item = items.removeAt(from)
        items.add(to, item)
        val currentId = snapshot.items.getOrNull(snapshot.index)?.id
        val newIndex = items.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: snapshot.index.coerceIn(0, items.lastIndex)
        writeQueue(items, newIndex, snapshot.positionMs)
    }

    fun appendToQueue(video: BoostyApiClient.Video) = synchronized(this) {
        if (video.streamUrl?.startsWith("https://") != true) return
        val snapshot = queue()
        val existing = snapshot?.items?.filter { it.id != video.id }.orEmpty()
        val items = (existing + video).take(MAX_QUEUE)
        if (items.isEmpty()) { clearQueue(); return }
        if (snapshot == null) {
            writeQueue(items, items.lastIndex, 0L)
        } else {
            val currentId = snapshot.items.getOrNull(snapshot.index)?.id
            val newIndex = items.indexOfFirst { it.id == currentId }.takeIf { it >= 0 } ?: 0
            writeQueue(items, newIndex, snapshot.positionMs)
        }
    }

    fun librarySort(): String = prefs.getString(key(KEY_LIBRARY_SORT), "newest") ?: "newest"

    fun setLibrarySort(value: String) {
        prefs.putString(key(KEY_LIBRARY_SORT), value)
    }

    fun clearQueue() = synchronized(this) {
        val prefsKey = key(KEY_QUEUE)
        prefs.remove(prefsKey)
        queueCache.remove(prefsKey)
    }

    fun setPlaybackActive(active: Boolean) = synchronized(this) {
        prefs.putString(key(KEY_PLAYBACK_ACTIVE), if (active) "1" else "0")
    }

    fun wasPlaybackActive(): Boolean = synchronized(this) {
        prefs.getString(key(KEY_PLAYBACK_ACTIVE), null) == "1"
    }

    fun marks(): Set<String> = synchronized(this) {
        ensureMigrated(KEY_MARKS)
        val prefsKey = key(KEY_MARKS)
        marksCache[prefsKey]?.let { return it }
        val parsed = runCatching {
            val array = JSONArray(prefs.getString(prefsKey, "[]") ?: "[]")
            buildSet {
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptySet())
        marksCache[prefsKey] = parsed
        parsed
    }

    fun isMarkedWatched(mediaId: String): Boolean = mediaId in marks()

    fun setMarkedWatched(mediaId: String, watched: Boolean) = synchronized(this) {
        if (mediaId.isBlank()) return
        val next = marks().toMutableSet()
        if (watched) next += mediaId else next -= mediaId
        val array = JSONArray()
        next.forEach(array::put)
        val prefsKey = key(KEY_MARKS)
        prefs.putString(prefsKey, array.toString())
        marksCache[prefsKey] = next.toSet()
    }

    fun clearAll() = synchronized(this) {
        prefs.remove(key(KEY_LATER))
        prefs.remove(key(KEY_FAVORITES))
        prefs.remove(key(KEY_QUEUE))
        prefs.remove(key(KEY_MARKS))
        prefs.remove(key(KEY_PLAYBACK_ACTIVE))
        entriesCache.clear()
        queueCache.clear()
        marksCache.clear()
    }

    fun exportJson(): String = synchronized(this) {
        ensureMigrated(KEY_LATER)
        ensureMigrated(KEY_FAVORITES)
        ensureMigrated(KEY_QUEUE)
        ensureMigrated(KEY_MARKS)
        JSONObject()
            .put("version", 1)
            .put("later", JSONArray(prefs.getString(key(KEY_LATER), "[]") ?: "[]"))
            .put("favorites", JSONArray(prefs.getString(key(KEY_FAVORITES), "[]") ?: "[]"))
            .put("marks", JSONArray(prefs.getString(key(KEY_MARKS), "[]") ?: "[]"))
            .put("queue", runCatching { JSONObject(prefs.getString(key(KEY_QUEUE), "{}") ?: "{}") }.getOrDefault(JSONObject()))
            .toString()
    }

    fun importJson(json: String): Boolean = synchronized(this) {
        runCatching {
            val root = JSONObject(json)
            if (root.has("later")) prefs.putString(key(KEY_LATER), root.optJSONArray("later")?.toString() ?: "[]")
            if (root.has("favorites")) prefs.putString(key(KEY_FAVORITES), root.optJSONArray("favorites")?.toString() ?: "[]")
            if (root.has("marks")) prefs.putString(key(KEY_MARKS), root.optJSONArray("marks")?.toString() ?: "[]")
            if (root.has("queue")) {
                val queue = root.optJSONObject("queue")
                if (queue != null && queue.length() > 0) prefs.putString(key(KEY_QUEUE), queue.toString())
            }
            entriesCache.clear()
            queueCache.clear()
            marksCache.clear()
            true
        }.getOrDefault(false)
    }

    private data class LibraryEntry(val video: BoostyApiClient.Video, val addedAtMs: Long)

    private fun readEntries(accountKeyedBase: String): List<LibraryEntry> = synchronized(this) {
        entriesCache[accountKeyedBase]?.let { return it }
        val parsed = runCatching {
            val array = JSONArray(prefs.getString(accountKeyedBase, "[]") ?: "[]")
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val video = HistoryVideoParser.parse(item.optJSONObject("video") ?: continue) ?: continue
                    add(LibraryEntry(video, item.optLong("addedAtMs", 0L)))
                }
            }
        }.getOrDefault(emptyList())
        entriesCache[accountKeyedBase] = parsed
        parsed
    }

    private fun writeEntries(base: String, entries: List<LibraryEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("addedAtMs", entry.addedAtMs)
                    .put("video", VideoJson.write(entry.video))
            )
        }
        prefs.putString(base, array.toString())
        entriesCache[base] = entries
    }

    private fun writeQueue(items: List<BoostyApiClient.Video>, index: Int, positionMs: Long) {
        val array = JSONArray()
        items.forEach { array.put(VideoJson.write(it)) }
        val safeIndex = index.coerceIn(0, items.lastIndex.coerceAtLeast(0))
        val safePosition = positionMs.coerceAtLeast(0L)
        val updatedAt = System.currentTimeMillis()
        val prefsKey = key(KEY_QUEUE)
        prefs.putString(
            prefsKey,
            JSONObject()
                .put("items", array)
                .put("index", safeIndex)
                .put("positionMs", safePosition)
                .put("updatedAtMs", updatedAt)
                .toString()
        )
        queueCache[prefsKey] = LibraryQueueSnapshot(
            items = items,
            index = safeIndex,
            positionMs = safePosition,
            updatedAtMs = updatedAt
        )
    }

    companion object {
        private const val PREFS_NAME = "boosty_tv_personal_library"
        private const val KEY_LATER = "later_v1"
        private const val KEY_FAVORITES = "favorites_v1"
        private const val KEY_QUEUE = "queue_v1"
        private const val KEY_LIBRARY_SORT = "library_sort_v1"
        private const val KEY_MARKS = "marks_v1"
        private const val KEY_PLAYBACK_ACTIVE = "playback_active_v1"
        private const val MAX_ENTRIES = 200
        private const val MAX_QUEUE = 200

        @Volatile private var instance: PersonalLibraryRepository? = null

        fun get(context: Context): PersonalLibraryRepository =
            instance ?: synchronized(this) {
                instance ?: PersonalLibraryRepository(context.applicationContext).also { instance = it }
            }
    }
}

/** Account key shared with MainActivity without introducing a module dependency. */
internal object SettingsRepositoryCompat {
    const val ACCOUNT_PREFS = "boosty_tv_preferences"
    const val KEY_ACCOUNT = "account_key"
}

/** Shared video JSON used by history, queue and personal library. */
internal object VideoJson {
    fun write(video: BoostyApiClient.Video): JSONObject = JSONObject()
        .put("id", video.id)
        .put("postId", video.postId)
        .put("blog", video.blogUrl)
        .put("creator", video.creator)
        .put("title", video.displayTitle())
        .put("description", video.description)
        .put("preview", video.preview)
        .put("stream", video.streamUrl)
        .put("date", video.date)
        .put("duration", video.duration ?: 0L)
        .put("videoId", video.videoId)
        .put("streamCandidates", JSONArray(video.streamCandidates))
        .put(
            "streamVariants",
            JSONArray().apply {
                video.streamVariants.forEach { variant ->
                    put(JSONObject().put("label", variant.label).put("url", variant.url))
                }
            }
        )
}
