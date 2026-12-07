package tv.boosty.app

/**
 * Finite ordered list of stream URLs for one media item.
 * The first URL is the primary source; subsequent URLs are tried once each.
 * A user-initiated retry starts again from the primary source.
 */
internal class PlaybackFallbackSequence(urls: List<String>) {
    private val candidates = urls.filter(String::isNotBlank).distinct()
    var currentIndex: Int = 0
        private set

    val size: Int get() = candidates.size

    fun current(): String? = candidates.getOrNull(currentIndex)

    fun nextAfterFailure(): String? {
        if (currentIndex + 1 >= candidates.size) return null
        currentIndex += 1
        return current()
    }

    fun restart(): String? {
        currentIndex = 0
        return current()
    }
}
