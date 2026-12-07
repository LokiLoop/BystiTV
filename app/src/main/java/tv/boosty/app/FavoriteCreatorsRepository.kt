package tv.boosty.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Unified presentation model. Subscription state is server-owned; pin state is local.
 * The canonical blog slug is used as the stable identity until Boosty exposes a
 * verified immutable creator ID in the responses consumed by this app.
 */
data class FavoriteCreator(
    val id: String,
    val blogUrl: String,
    val name: String,
    val avatar: String?,
    val description: String?,
    val isSubscribed: Boolean,
    val isPinned: Boolean,
    val pinnedAt: Long?
) {
    val isFavorite: Boolean get() = isSubscribed || isPinned
    val showPinnedLabel: Boolean get() = isPinned && !isSubscribed
    val canUnpin: Boolean get() = isPinned && !isSubscribed
}

interface PinnedCreatorsDataSource {
    fun readAll(): List<FavoriteCreator>
    fun writeAll(creators: List<FavoriteCreator>)
}

private class SharedPreferencesPinnedCreatorsDataSource(
    context: Context
) : PinnedCreatorsDataSource {
    private val preferences: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun readAll(): List<FavoriteCreator> {
        val raw = preferences.getString(KEY_PINNED_CREATORS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id").trim()
                    val blogUrl = item.optString("blogUrl").trim()
                    if (id.isBlank() || blogUrl.isBlank()) continue
                    add(
                        FavoriteCreator(
                            id = id,
                            blogUrl = blogUrl,
                            name = item.optString("name").ifBlank { id },
                            avatar = item.optString("avatar").takeIf(String::isNotBlank),
                            description = item.optString("description").takeIf(String::isNotBlank),
                            isSubscribed = false,
                            isPinned = true,
                            pinnedAt = item.optLong("pinnedAt").takeIf { it > 0L }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    override fun writeAll(creators: List<FavoriteCreator>) {
        val array = JSONArray()
        creators.filter { it.isPinned }.distinctBy { it.id }.forEach { creator ->
            array.put(
                JSONObject()
                    .put("id", creator.id)
                    .put("blogUrl", creator.blogUrl)
                    .put("name", creator.name)
                    .put("avatar", creator.avatar ?: JSONObject.NULL)
                    .put("description", creator.description ?: JSONObject.NULL)
                    .put("pinnedAt", creator.pinnedAt ?: 0L)
            )
        }
        preferences.edit().putString(KEY_PINNED_CREATORS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "boosty_tv_favorite_creators"
        private const val KEY_PINNED_CREATORS = "pinned_creators_v1"
    }
}

/**
 * Merges current server subscriptions with locally pinned creators.
 * Failed subscription refreshes must not call merge with an empty list: callers
 * retain the last known UI state and the local pin store is never cleared by sync.
 */
class FavoriteCreatorsRepository(
    private val pinnedDataSource: PinnedCreatorsDataSource
) {
    constructor(context: Context) : this(SharedPreferencesPinnedCreatorsDataSource(context))

    fun pinnedCreators(): List<FavoriteCreator> = pinnedDataSource.readAll()

    fun pin(creator: BoostyApiClient.Creator, pinnedAt: Long = System.currentTimeMillis()): FavoriteCreator {
        val id = canonicalCreatorId(creator.blogUrl)
        require(id.isNotBlank()) { "Не удалось определить адрес автора Boosty" }
        val current = pinnedDataSource.readAll().associateBy { it.id }.toMutableMap()
        val existing = current[id]
        val pinned = FavoriteCreator(
            id = id,
            blogUrl = creator.blogUrl,
            name = creator.name.ifBlank { existing?.name ?: id },
            avatar = creator.avatar ?: existing?.avatar,
            description = creator.description ?: existing?.description,
            isSubscribed = false,
            isPinned = true,
            pinnedAt = existing?.pinnedAt ?: pinnedAt
        )
        current[id] = pinned
        pinnedDataSource.writeAll(current.values.toList())
        return pinned
    }

    fun unpin(creatorId: String, currentSubscriptions: List<BoostyApiClient.Creator>): Boolean {
        val id = canonicalCreatorId(creatorId)
        val subscribedIds = currentSubscriptions.map { canonicalCreatorId(it.blogUrl) }.toSet()
        if (id in subscribedIds) return false
        val current = pinnedDataSource.readAll()
        if (current.none { it.id == id }) return false
        pinnedDataSource.writeAll(current.filterNot { it.id == id })
        return true
    }

    fun mergeSubscriptions(subscriptions: List<BoostyApiClient.Creator>): List<FavoriteCreator> {
        val pinnedById = pinnedDataSource.readAll().associateBy { it.id }
        val merged = LinkedHashMap<String, FavoriteCreator>()
        subscriptions.forEach { creator ->
            val id = canonicalCreatorId(creator.blogUrl)
            if (id.isBlank()) return@forEach
            val pinned = pinnedById[id]
            merged[id] = FavoriteCreator(
                id = id,
                blogUrl = creator.blogUrl,
                name = creator.name.ifBlank { pinned?.name ?: id },
                avatar = creator.avatar ?: pinned?.avatar,
                description = creator.description ?: pinned?.description,
                isSubscribed = true,
                isPinned = pinned != null,
                pinnedAt = pinned?.pinnedAt
            )
        }
        pinnedById.forEach { (id, pinned) ->
            if (id !in merged) merged[id] = pinned.copy(isSubscribed = false)
        }
        return merged.values.toList()
    }

    companion object {
        /** Canonical blog slug is independent of the mutable display name. */
        fun canonicalCreatorId(value: String): String {
            val trimmed = value.trim().trimEnd('/')
            val withoutScheme = trimmed.substringAfter("://", trimmed)
            val hostless = withoutScheme.substringAfter("boosty.to/", withoutScheme)
            return hostless.substringBefore('/').substringBefore('?').substringBefore('#')
                .trim().lowercase()
        }
    }
}
