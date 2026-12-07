package tv.boosty.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveQualityTest {
    @Test
    fun respectsManualAndAdaptiveStreams() {
        assertFalse(
            AdaptiveQuality.shouldDowngrade("1080p", 500, 1_000, 5, adaptiveStream = false, manualQuality = true)
        )
        assertFalse(
            AdaptiveQuality.shouldDowngrade("1080p", 500, 1_000, 5, adaptiveStream = true, manualQuality = false)
        )
    }

    @Test
    fun downgradesAfterTwoLowSamplesAndLowBuffer() {
        assertFalse(
            AdaptiveQuality.shouldDowngrade("1080p", 1_500, 5_000, 1, false, false)
        )
        assertTrue(
            AdaptiveQuality.shouldDowngrade("1080p", 1_500, 5_000, 2, false, false)
        )
        assertFalse(
            AdaptiveQuality.shouldDowngrade("1080p", 1_500, 20_000, 2, false, false)
        )
    }

    @Test
    fun choosesHighestRenditionWithinBudget() {
        val labels = listOf("1080p", "720p", "480p", "360p")
        assertEquals("480p", AdaptiveQuality.chooseLower("1080p", labels, 2_000))
        assertEquals("360p", AdaptiveQuality.chooseLower("1080p", labels, 800))
    }

    @Test
    fun upgradesTowards1080WhenBandwidthAndBufferAreHealthy() {
        assertFalse(
            AdaptiveQuality.shouldUpgrade("480p", 6_000, 15_000, 2, false, false)
        )
        assertTrue(
            AdaptiveQuality.shouldUpgrade("480p", 6_000, 15_000, 3, false, false)
        )
        assertFalse(
            AdaptiveQuality.shouldUpgrade("1080p", 12_000, 20_000, 5, false, false)
        )
        assertEquals(
            "720p",
            AdaptiveQuality.chooseHigher("480p", listOf("480p", "720p", "1080p"), 3_500)
        )
        assertEquals(
            "1080p",
            AdaptiveQuality.chooseHigher("480p", listOf("480p", "720p", "1080p"), 8_000)
        )
    }

    @Test
    fun detectsAdaptiveUrls() {
        assertTrue(AdaptiveQuality.isAdaptiveUrl("https://cdn/master.m3u8"))
        assertTrue(AdaptiveQuality.isAdaptiveUrl("https://cdn/stream.mpd"))
        assertFalse(AdaptiveQuality.isAdaptiveUrl("https://cdn/video.mp4"))
    }
}
