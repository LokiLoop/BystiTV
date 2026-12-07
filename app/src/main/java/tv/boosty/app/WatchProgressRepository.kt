package tv.boosty.app

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.boosty.settings.SettingsRepository
import java.io.File

/**
 * One small, atomic local store shared by every video surface.
 * Records are scoped to the active Boosty account and the legacy global file is
 * migrated once into that account, so switching accounts cannot leak progress.
 */
data class WatchProgress(
    val mediaId: String,
    val positionMs: Long,
    val durationMs: Long,
    val lastViewedAtMs: Long,
    val completed: Boolean,
    val updatedAtMs: Long
)

class WatchProgressRepository private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val settings = SettingsRepository(appContext)
    private val accountPrefs = appContext.getSharedPreferences(
        SettingsRepositoryCompat.ACCOUNT_PREFS,
        Context.MODE_PRIVATE
    )
    private val lock = Any()
    private var accountKey = currentAccountKey()
    private val mutableProgress = MutableStateFlow(readForAccount(accountKey))
    val progress: StateFlow<Map<String, WatchProgress>> = mutableProgress.asStateFlow()

    fun get(mediaId: String): WatchProgress? = mutableProgress.value[mediaId]

    suspend fun markStarted(mediaId: String, durationMs: Long) = update(mediaId) { old, now ->
        WatchProgress(
            mediaId = mediaId,
            positionMs = if (old?.completed == true) 0L else old?.positionMs ?: 0L,
            durationMs = durationMs.takeIf { it > 0L } ?: old?.durationMs ?: 0L,
            lastViewedAtMs = now,
            completed = false,
            updatedAtMs = now
        )
    }

    suspend fun savePosition(mediaId: String, positionMs: Long, durationMs: Long) = update(mediaId) { old, now ->
        // A delayed pause/onStop save must never downgrade a confirmed STATE_ENDED record.
        // A deliberate replay first calls markStarted(), which clears completed explicitly.
        if (old?.completed == true) {
            old.copy(lastViewedAtMs = now, updatedAtMs = now)
        } else {
            WatchProgress(
                mediaId = mediaId,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.takeIf { it > 0L } ?: old?.durationMs ?: 0L,
                lastViewedAtMs = now,
                completed = false,
                updatedAtMs = now
            )
        }
    }

    /** Only the Media3 STATE_ENDED callback should call this method. */
    suspend fun markCompleted(mediaId: String, durationMs: Long) = update(mediaId) { old, now ->
        WatchProgress(
            mediaId = mediaId,
            positionMs = durationMs.takeIf { it > 0L } ?: old?.durationMs ?: old?.positionMs ?: 0L,
            durationMs = durationMs.takeIf { it > 0L } ?: old?.durationMs ?: 0L,
            lastViewedAtMs = now,
            completed = true,
            updatedAtMs = now
        )
    }

    suspend fun reset(mediaId: String) = update(mediaId) { old, now ->
        WatchProgress(mediaId, 0L, old?.durationMs ?: 0L, now, false, now)
    }

    /** Reload when the active Boosty account changes. */
    fun refreshAccount() = synchronized(lock) {
        val current = currentAccountKey()
        if (current != accountKey) {
            accountKey = current
            mutableProgress.value = readForAccount(current)
        }
    }

    /** Used only for the explicit Clear history action. */
    fun clearAll() = synchronized(lock) {
        runCatching {
            progressFile(accountKey).delete()
            legacyFile().delete()
            persist(emptyMap(), accountKey)
        }.onSuccess {
            mutableProgress.value = emptyMap()
        }.onFailure {
            android.util.Log.w("BoostyTV.WatchProgress", "Could not clear local watch history", it)
        }
    }

    fun exportJson(): String = synchronized(lock) {
        refreshAccount()
        val array = JSONArray()
        mutableProgress.value.values.forEach { record ->
            array.put(JSONObject()
                .put("mediaId", record.mediaId)
                .put("positionMs", record.positionMs)
                .put("durationMs", record.durationMs)
                .put("lastViewedAtMs", record.lastViewedAtMs)
                .put("completed", record.completed)
                .put("updatedAtMs", record.updatedAtMs))
        }
        array.toString()
    }

    fun importJson(json: String): Boolean = synchronized(lock) {
        refreshAccount()
        runCatching {
            val array = JSONArray(json)
            val records = buildMap {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val id = item.optString("mediaId").takeIf { it.isNotBlank() } ?: continue
                    put(id, WatchProgress(
                        mediaId = id,
                        positionMs = item.optLong("positionMs").coerceAtLeast(0L),
                        durationMs = item.optLong("durationMs").coerceAtLeast(0L),
                        lastViewedAtMs = item.optLong("lastViewedAtMs").coerceAtLeast(0L),
                        completed = item.optBoolean("completed"),
                        updatedAtMs = item.optLong("updatedAtMs").coerceAtLeast(0L)
                    ))
                }
            }
            persist(records, accountKey)
            mutableProgress.value = records
            true
        }.getOrDefault(false)
    }

    private suspend fun update(
        mediaId: String,
        transform: (WatchProgress?, Long) -> WatchProgress
    ) = withContext(Dispatchers.IO) {
        if (!settings.recordProgress()) return@withContext
        if (mediaId.isBlank() || mediaId.length > 240) return@withContext
        synchronized(lock) {
            refreshAccount()
            val next = mutableProgress.value.toMutableMap()
            val now = System.currentTimeMillis()
            next[mediaId] = transform(next[mediaId], now)
            // Bound storage on low-memory/low-storage Android TV devices.
            val bounded = next.values.sortedByDescending { it.updatedAtMs }.take(MAX_RECORDS)
                .associateBy { it.mediaId }
            runCatching { persist(bounded, accountKey) }
                .onSuccess { mutableProgress.value = bounded }
                .onFailure {
                    android.util.Log.w("BoostyTV.WatchProgress", "Could not persist playback progress", it)
                }
        }
    }

    private fun currentAccountKey(): String =
        accountPrefs.getString(SettingsRepositoryCompat.KEY_ACCOUNT, null)
            ?.takeIf { it.isNotBlank() }
            ?.lowercase()
            ?: "default"

    private fun progressFile(key: String): AtomicFile =
        AtomicFile(File(appContext.filesDir, "watch_progress_$key.json"))

    private fun legacyFile(): AtomicFile =
        AtomicFile(File(appContext.filesDir, "watch_progress.json"))

    private fun readForAccount(key: String): Map<String, WatchProgress> = synchronized(lock) {
        val scoped = progressFile(key)
        if (scoped.baseFile.exists()) return readFile(scoped)
        if (key != "default") {
            val defaultFile = progressFile("default")
            if (defaultFile.baseFile.exists()) {
                val migrated = readFile(defaultFile)
                runCatching {
                    persist(migrated, key)
                    defaultFile.delete()
                }
                return migrated
            }
        }
        val legacy = legacyFile()
        if (key != "default" && legacy.baseFile.exists()) {
            val migrated = readFile(legacy)
            runCatching {
                persist(migrated, key)
                legacy.delete()
            }
            return migrated
        }
        readFile(scoped)
    }

    private fun readFile(file: AtomicFile): Map<String, WatchProgress> = runCatching {
        val input = file.openRead()
        val text = input.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val array = JSONArray(text)
        buildMap {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("mediaId").takeIf { it.isNotBlank() } ?: continue
                put(id, WatchProgress(
                    mediaId = id,
                    positionMs = item.optLong("positionMs").coerceAtLeast(0L),
                    durationMs = item.optLong("durationMs").coerceAtLeast(0L),
                    lastViewedAtMs = item.optLong("lastViewedAtMs").coerceAtLeast(0L),
                    completed = item.optBoolean("completed"),
                    updatedAtMs = item.optLong("updatedAtMs").coerceAtLeast(0L)
                ))
            }
        }
    }.getOrDefault(emptyMap())

    private fun persist(records: Map<String, WatchProgress>, key: String) {
        val array = JSONArray()
        records.values.forEach { record ->
            array.put(JSONObject()
                .put("mediaId", record.mediaId)
                .put("positionMs", record.positionMs)
                .put("durationMs", record.durationMs)
                .put("lastViewedAtMs", record.lastViewedAtMs)
                .put("completed", record.completed)
                .put("updatedAtMs", record.updatedAtMs))
        }
        val file = progressFile(key)
        var stream: java.io.FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(array.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Exception) {
            if (stream != null) file.failWrite(stream)
            throw error
        }
    }

    companion object {
        private const val MAX_RECORDS = 500
        @Volatile private var instance: WatchProgressRepository? = null

        fun get(context: Context): WatchProgressRepository {
            val repo = instance ?: synchronized(this) {
                instance ?: WatchProgressRepository(context.applicationContext).also { instance = it }
            }
            repo.refreshAccount()
            return repo
        }
    }
}
