package tv.boosty.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AvailableUpdate(
    val version: String,
    val url: String,
    val downloadUrl: String? = null,
    val assetName: String? = null
)

/**
 * Checks the latest public GitHub release. The repository may be private;
 * in that case the caller shows a clear "could not check" state and offers
 * the releases page instead of pretending the app is up to date.
 */
object UpdateChecker {
    private const val API = "https://api.github.com/repos/LokiLoop/BystiTV/releases/latest"

    suspend fun check(currentVersion: String): Result<AvailableUpdate?> = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "BYSTI-TV/$currentVersion")
            }
            try {
                if (connection.responseCode !in 200..299) {
                    error("HTTP ${connection.responseCode}")
                }
                val text = connection.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(text)
                val tag = json.optString("tag_name").trim().removePrefix("v")
                if (tag.isBlank()) error("Пустой tag_name")
                val url = json.optString("html_url").takeIf { it.startsWith("https://") }
                    ?: "https://github.com/LokiLoop/BystiTV/releases"
                val apk = json.optJSONArray("assets")?.let { assets ->
                    (0 until assets.length())
                        .mapNotNull { assets.optJSONObject(it) }
                        .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
                }
                val downloadUrl = apk?.optString("browser_download_url")
                    ?.takeIf { it.startsWith("https://") }
                val assetName = apk?.optString("name")?.takeIf { it.isNotBlank() }
                if (isNewer(tag, currentVersion)) {
                    AvailableUpdate(tag, url, downloadUrl, assetName)
                } else null
            } finally {
                connection.disconnect()
            }
        }
    }

    internal fun isNewer(candidate: String, current: String): Boolean {
        fun parts(value: String) = value.removePrefix("v").substringBefore('-')
            .split('.').mapNotNull { it.toIntOrNull() }
        val a = parts(candidate)
        val b = parts(current)
        if (a.isEmpty()) return false
        if (b.isEmpty()) return candidate != current
        for (index in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(index) { 0 }
            val right = b.getOrElse(index) { 0 }
            if (left != right) return left > right
        }
        return false
    }
}
