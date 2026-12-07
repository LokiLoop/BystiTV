package tv.boosty.player

/**
 * Normalizes the many internal Boosty quality names into labels a TV user can
 * understand. 1440p/2160p are selectable manually; automatic playback stays TV-safe.
 */
object VideoQuality {
    const val AUTO = "Авто"
    private val supportedHeights = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160)

    fun normalize(raw: String?): String {
        val value = raw.orEmpty().trim().lowercase()
        if (value.isBlank()) return AUTO
        val dimensions = Regex("(\\d{3,4})\\s*[x×]\\s*(\\d{3,4})").find(value)
        val height = dimensions?.groupValues?.getOrNull(2)?.toIntOrNull()
            ?: Regex("(\\d{3,4})").find(value)?.value?.toIntOrNull()
        return when {
            value.contains("2160") || value.contains("4k") || value.contains("uhd") || value.contains("ultra") -> "2160p"
            value.contains("1440") || value.contains("2k") || value.contains("quad") -> "1440p"
            height != null && height >= 2160 -> "2160p"
            height != null && height >= 1440 -> "1440p"
            height != null && height >= 1080 -> "1080p"
            height != null && height >= 720 -> "720p"
            height != null && height >= 480 -> "480p"
            height != null && height >= 360 -> "360p"
            height != null && height >= 240 -> "240p"
            height != null && height >= 144 -> "144p"
            value.contains("full") || value.contains("выс") -> "1080p"
            value.contains("high") -> "720p"
            value.contains("medium") || value.contains("сред") -> "480p"
            value.contains("low") || value.contains("низ") -> "360p"
            else -> AUTO
        }
    }

    fun isOffered(label: String): Boolean {
        if (label == AUTO) return true
        val height = Regex("(\\d{3,4})").find(label)?.value?.toIntOrNull() ?: return false
        return height in supportedHeights
    }

    /** Height encoded in a normalized label, or null for Auto/unknown. */
    fun height(label: String): Int? =
        Regex("(\\d{3,4})").find(label)?.groupValues?.getOrNull(1)?.toIntOrNull()

    fun rank(label: String): Int = when (label) {
        "2160p" -> 2160
        "1440p" -> 1440
        "1080p" -> 1080
        "720p" -> 720
        "480p" -> 480
        "360p" -> 360
        "240p" -> 240
        "144p" -> 144
        else -> 0
    }
}
