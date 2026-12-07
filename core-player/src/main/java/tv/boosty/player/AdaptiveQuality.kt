package tv.boosty.player

/**
 * Pure decision logic for non-adaptive renditions (separate MP4/HLS files).
 * HLS/DASH with a real master playlist adapt inside ExoPlayer and must not be
 * overridden here. A manual quality choice is always respected.
 */
object AdaptiveQuality {
    fun estimatedBitrateKbps(label: String?): Int = when (VideoQuality.height(label.orEmpty()) ?: 0) {
        in 2160..Int.MAX_VALUE -> 16_000
        in 1440..2159 -> 9_000
        in 1080..1439 -> 5_000
        in 720..1079 -> 2_800
        in 480..719 -> 1_200
        in 360..479 -> 700
        in 240..359 -> 400
        in 144..239 -> 250
        else -> 0
    }

    fun isAdaptiveUrl(url: String?): Boolean =
        url?.contains(".m3u8", ignoreCase = true) == true ||
            url?.contains(".mpd", ignoreCase = true) == true

    fun shouldDowngrade(
        currentLabel: String?,
        estimateKbps: Long,
        bufferedAheadMs: Long,
        lowSamples: Int,
        adaptiveStream: Boolean,
        manualQuality: Boolean
    ): Boolean {
        if (adaptiveStream || manualQuality) return false
        val current = estimatedBitrateKbps(currentLabel)
        if (current <= 0 || estimateKbps <= 0L) return false
        val insufficient = estimateKbps * 100 < current * 125L
        val lowBuffer = bufferedAheadMs in 0..8_000L
        return insufficient && lowBuffer && lowSamples >= 2
    }

    fun shouldUpgrade(
        currentLabel: String?,
        estimateKbps: Long,
        bufferedAheadMs: Long,
        highSamples: Int,
        adaptiveStream: Boolean,
        manualQuality: Boolean
    ): Boolean {
        if (adaptiveStream || manualQuality) return false
        val currentHeight = VideoQuality.height(currentLabel.orEmpty()) ?: return false
        if (currentHeight >= 1080 || estimateKbps <= 0L) return false
        val current = estimatedBitrateKbps(currentLabel)
        return highSamples >= 3 && bufferedAheadMs > 12_000L && estimateKbps > current * 2L
    }

    /** Highest rendition up to 1080p that fits into the measured bandwidth. */
    fun chooseHigher(currentLabel: String?, labels: List<String>, estimateKbps: Long): String? {
        val currentHeight = VideoQuality.height(currentLabel.orEmpty()) ?: return null
        if (estimateKbps <= 0L) return null
        val budget = (estimateKbps * 80L / 100L).toInt()
        return labels.asSequence()
            .map { VideoQuality.normalize(it) }
            .distinct()
            .mapNotNull { label ->
                val height = VideoQuality.height(label) ?: return@mapNotNull null
                if (height > currentHeight && height <= 1080 && estimatedBitrateKbps(label) <= budget) {
                    height to label
                } else null
            }
            .maxByOrNull { it.first }
            ?.second
    }

    /** Highest lower rendition that fits comfortably into the measured bandwidth. */
    fun chooseLower(currentLabel: String?, labels: List<String>, estimateKbps: Long): String? {
        val currentHeight = VideoQuality.height(currentLabel.orEmpty()) ?: return null
        if (estimateKbps <= 0L) return null
        val budget = (estimateKbps * 90L / 100L).toInt()
        return labels.asSequence()
            .map { VideoQuality.normalize(it) }
            .distinct()
            .mapNotNull { label ->
                val height = VideoQuality.height(label) ?: return@mapNotNull null
                if (height < currentHeight && estimatedBitrateKbps(label) <= budget) height to label else null
            }
            .maxByOrNull { it.first }
            ?.second
    }
}
