package tv.boosty.app

/**
 * Small in-memory ranking of CDN hosts for the current app session. Real load
 * samples from ExoPlayer are more useful than a one-off ping: a host that is
 * fast for a 2-second probe may still throttle a long video.
 */
object StreamHostHealth {
    private data class Entry(
        var bytesPerSecond: Long = 0L,
        var failures: Int = 0,
        var updatedAtMs: Long = 0L
    )

    private val entries = mutableMapOf<String, Entry>()

    fun hostOf(url: String): String? =
        Regex("^https://([^/]+)", RegexOption.IGNORE_CASE)
            .find(url)
            ?.groupValues
            ?.getOrNull(1)
            ?.lowercase()

    @Synchronized
    fun reportSuccess(url: String, bytes: Long, durationMs: Long) {
        if (bytes <= 0L || durationMs <= 0L) return
        val host = hostOf(url) ?: return
        val sample = bytes * 1_000L / durationMs
        val entry = entries.getOrPut(host) { Entry() }
        entry.bytesPerSecond = if (entry.bytesPerSecond == 0L) sample else (entry.bytesPerSecond * 3 + sample) / 4
        entry.failures = 0
        entry.updatedAtMs = System.currentTimeMillis()
    }

    @Synchronized
    fun reportFailure(url: String) {
        val host = hostOf(url) ?: return
        val entry = entries.getOrPut(host) { Entry() }
        entry.failures += 1
        entry.updatedAtMs = System.currentTimeMillis()
    }

    @Synchronized
    fun rank(urls: List<String>): List<String> {
        val now = System.currentTimeMillis()
        return urls.sortedWith(
            compareByDescending<String> { url ->
                val entry = entries[hostOf(url)] ?: return@compareByDescending 0L
                if (now - entry.updatedAtMs > 10 * 60_000L) 0L
                else entry.bytesPerSecond - entry.failures * 200_000L
            }
        )
    }

    @Synchronized
    fun clear() = entries.clear()
}
