package tv.boosty.app

import android.content.Context
import androidx.media3.common.Format
import tv.boosty.player.EndAction
import tv.boosty.player.PlayerOptions
import tv.boosty.player.VideoScale

/**
 * Android persistence for the pure [PlayerOptions] module. All player keys live
 * here so the player UI never reads raw SharedPreferences directly.
 */
class PlayerPreferences(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("player_settings", Context.MODE_PRIVATE)

    fun load(authorKey: String? = null): PlayerOptions = PlayerOptions(
        seekStepSeconds = prefs.getInt(KEY_SEEK_STEP, 10),
        endAction = EndAction.fromId(prefs.getString(KEY_END_ACTION, null)),
        videoScale = VideoScale.fromId(prefs.getString(KEY_SCALE, null)),
        playbackSpeed = prefs.getFloat(
            authorSpeedKey(authorKey) ?: KEY_SPEED,
            prefs.getFloat(KEY_SPEED, 1f)
        ),
        qualityLabel = prefs.getString(KEY_QUALITY, null),
        rememberQuality = prefs.getBoolean(KEY_REMEMBER_QUALITY, true)
    ).normalized()

    fun saveSeekStep(seconds: Int) {
        prefs.edit().putInt(KEY_SEEK_STEP, seconds).apply()
    }

    fun saveEndAction(action: EndAction) {
        prefs.edit().putString(KEY_END_ACTION, action.id).apply()
    }

    fun saveScale(scale: VideoScale) {
        prefs.edit().putString(KEY_SCALE, scale.id).apply()
    }

    fun saveSpeed(speed: Float, authorKey: String? = null) {
        prefs.edit().apply {
            putFloat(KEY_SPEED, speed)
            authorSpeedKey(authorKey)?.let { putFloat(it, speed) }
        }.apply()
    }

    private fun authorSpeedKey(authorKey: String?): String? {
        val key = authorKey?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        return "$KEY_AUTHOR_SPEED$key"
    }

    fun saveQuality(label: String?) {
        prefs.edit().apply {
            if (label.isNullOrBlank()) remove(KEY_QUALITY) else putString(KEY_QUALITY, label)
        }.apply()
    }

    fun navAction(): String = prefs.getString(KEY_NAV_ACTION, "video") ?: "video"

    fun saveNavAction(value: String) {
        prefs.edit().putString(KEY_NAV_ACTION, value).apply()
    }

    fun savedAudioTrack(authorKey: String?): String? =
        (authorTrackKey(KEY_AUTHOR_AUDIO, authorKey)?.let { prefs.getString(it, null) }
            ?: prefs.getString(KEY_AUDIO_TRACK, null))?.takeIf { it.isNotBlank() }

    fun saveAudioTrack(trackKey: String?, authorKey: String? = null) =
        saveTrackPreference(KEY_AUDIO_TRACK, KEY_AUTHOR_AUDIO, trackKey, authorKey)

    fun savedSubtitle(authorKey: String?): String? =
        (authorTrackKey(KEY_AUTHOR_SUBTITLE, authorKey)?.let { prefs.getString(it, null) }
            ?: prefs.getString(KEY_SUBTITLE, null))?.takeIf { it.isNotBlank() }

    fun saveSubtitle(trackKey: String?, authorKey: String? = null) =
        saveTrackPreference(KEY_SUBTITLE, KEY_AUTHOR_SUBTITLE, trackKey, authorKey)

    private fun saveTrackPreference(
        globalKey: String,
        authorPrefix: String,
        trackKey: String?,
        authorKey: String?
    ) {
        val authorPrefKey = authorTrackKey(authorPrefix, authorKey)
        prefs.edit().apply {
            if (trackKey.isNullOrBlank()) {
                remove(globalKey)
                authorPrefKey?.let { remove(it) }
            } else {
                putString(globalKey, trackKey)
                authorPrefKey?.let { putString(it, trackKey) }
            }
        }.apply()
    }

    private fun authorTrackKey(prefix: String, authorKey: String?): String? {
        val key = authorKey?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        return "$prefix$key"
    }

    fun bufferSeconds(): Int = prefs.getInt("buffer_seconds", 30).coerceIn(20, 60)

    fun saveBufferSeconds(seconds: Int) {
        prefs.edit().putInt("buffer_seconds", seconds).apply()
    }

    private companion object {
        const val KEY_SEEK_STEP = "seek_step_seconds"
        const val KEY_END_ACTION = "end_action"
        const val KEY_SCALE = "video_scale"
        const val KEY_SPEED = "playback_speed"
        const val KEY_QUALITY = "preferred_quality_label"
        const val KEY_REMEMBER_QUALITY = "remember_quality"
        const val KEY_AUTHOR_SPEED = "playback_speed_author_"
        const val KEY_NAV_ACTION = "nav_action"
        const val KEY_AUDIO_TRACK = "preferred_audio_track"
        const val KEY_SUBTITLE = "preferred_subtitle"
        const val KEY_AUTHOR_AUDIO = "preferred_audio_track_author_"
        const val KEY_AUTHOR_SUBTITLE = "preferred_subtitle_author_"
    }
}

/**
 * Stable, language-agnostic identity of a media track so the same choice can be
 * restored after a quality switch or on the next video from the same author.
 */
object PlayerTrackPreference {
    fun key(format: Format): String = key(
        label = format.label,
        language = format.language,
        codecs = format.codecs,
        mimeType = format.sampleMimeType,
        id = format.id
    )

    internal fun key(
        label: String?,
        language: String?,
        codecs: String?,
        mimeType: String?,
        id: String?
    ): String {
        fun clean(value: String?): String? =
            value?.trim()?.lowercase()?.takeIf { it.isNotBlank() && it != "und" }

        val parts = listOfNotNull(clean(label), clean(language), clean(codecs))
            .ifEmpty { listOfNotNull(clean(mimeType), clean(id)) }
        return parts.joinToString("|").takeIf { it.isNotBlank() }
            ?: "track-${id ?: "default"}"
    }
}
