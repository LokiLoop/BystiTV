package tv.boosty.player

/** What the player does when the current item ends. */
enum class EndAction(val id: String) {
    Next("next"),
    Stop("stop"),
    Repeat("repeat"),
    Close("close");

    companion object {
        fun fromId(id: String?): EndAction = entries.firstOrNull { it.id == id } ?: Next
    }
}

/** Native PlayerView geometry only. */
enum class VideoScale(val id: String) {
    Fit("fit"),
    Fill("fill"),
    Zoom("zoom");

    companion object {
        fun fromId(id: String?): VideoScale = entries.firstOrNull { it.id == id } ?: Fit
    }
}

/**
 * Pure player preferences, intentionally independent of Android so they can be
 * validated and unit-tested in their own module.
 */
data class PlayerOptions(
    val seekStepSeconds: Int = 10,
    val endAction: EndAction = EndAction.Next,
    val videoScale: VideoScale = VideoScale.Fit,
    val playbackSpeed: Float = 1f,
    val qualityLabel: String? = null,
    val rememberQuality: Boolean = true
) {
    fun normalized(): PlayerOptions = copy(
        seekStepSeconds = seekStepSeconds.takeIf { it in SEEK_STEPS } ?: 10,
        playbackSpeed = playbackSpeed.takeIf { it.isFinite() && it in SPEEDS } ?: 1f,
        qualityLabel = qualityLabel?.trim()?.takeIf { it.isNotEmpty() }
    )

    companion object {
        val SEEK_STEPS = listOf(5, 10, 15, 30)
        val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    }
}
