package tv.boosty.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerOptionsTest {
    @Test
    fun normalizesUnknownSeekStepAndSpeed() {
        val options = PlayerOptions(seekStepSeconds = 99, playbackSpeed = 9f).normalized()
        assertEquals(10, options.seekStepSeconds)
        assertEquals(1f, options.playbackSpeed, 0.001f)
    }

    @Test
    fun keepsValidValuesAndRestoresEnumsById() {
        val options = PlayerOptions(
            seekStepSeconds = 30,
            playbackSpeed = 1.5f,
            endAction = EndAction.Repeat,
            videoScale = VideoScale.Fill
        ).normalized()

        assertEquals(30, options.seekStepSeconds)
        assertEquals(1.5f, options.playbackSpeed, 0.001f)
        assertEquals(EndAction.Repeat, EndAction.fromId("repeat"))
        assertEquals(VideoScale.Fill, VideoScale.fromId("fill"))
        assertEquals(PlayerOptions().endAction, EndAction.fromId("unknown"))
    }
}
