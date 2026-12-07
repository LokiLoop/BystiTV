package tv.boosty.app

import tv.boosty.player.VideoQuality

/** Chooses TV-safe renditions: adaptive/auto first, then 1080p..360p. */
object VideoStreamSelector {
    /**
     * Every offered rendition, Auto first and then descending by height.
     * 1440p/2160p are included here so the quality panel can offer them, but
     * [ordered] below keeps the automatic choice TV-safe.
     */
    fun all(video: BoostyApiClient.Video): List<BoostyApiClient.StreamVariant> {
        if (video.streamVariants.isEmpty()) return emptyList()
        val offered = video.streamVariants.filter { VideoQuality.isOffered(VideoQuality.normalize(it.label)) }
        val safe = offered.ifEmpty { video.streamVariants }
        val auto = safe.filter { VideoQuality.normalize(it.label) == VideoQuality.AUTO }
        val sized = safe
            .filter { VideoQuality.normalize(it.label) != VideoQuality.AUTO }
            .sortedByDescending { VideoQuality.rank(VideoQuality.normalize(it.label)) }
        return (auto + sized).distinctBy { it.url }
    }

    /**
     * Default/fallback order for automatic playback. 1440p and 2160p stay
     * selectable manually, but are not picked by default on a TV box.
     */
    fun ordered(video: BoostyApiClient.Video): List<BoostyApiClient.StreamVariant> {
        val all = all(video)
        if (all.isEmpty()) return emptyList()
        val tvSafe = all.filter { variant ->
            val label = VideoQuality.normalize(variant.label)
            label == VideoQuality.AUTO || (VideoQuality.height(label) ?: Int.MAX_VALUE) <= 1080
        }
        return tvSafe.ifEmpty { all }
    }

    fun preferredUrl(video: BoostyApiClient.Video): String? =
        ordered(video).firstOrNull()?.url ?: video.streamUrl
}
