package tv.boosty.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoQualityTest {
    @Test
    fun normalizesBoostyQualityNames() {
        assertEquals("1080p", VideoQuality.normalize("full_hd"))
        assertEquals("720p", VideoQuality.normalize("high"))
        assertEquals("480p", VideoQuality.normalize("medium"))
        assertEquals("360p", VideoQuality.normalize("low"))
        assertEquals("Авто", VideoQuality.normalize("dash"))
        assertEquals("Авто", VideoQuality.normalize("hls"))
        assertEquals("720p", VideoQuality.normalize("1280x720"))
    }

    @Test
    fun offersHighRenditionsOnCapableDisplays() {
        assertTrue(VideoQuality.isOffered("1080p"))
        assertTrue(VideoQuality.isOffered("720p"))
        assertTrue(VideoQuality.isOffered("1440p"))
        assertTrue(VideoQuality.isOffered("2160p"))
        assertTrue(VideoQuality.isOffered(VideoQuality.AUTO))
        assertTrue(VideoQuality.isOffered("240p"))
        assertTrue(VideoQuality.isOffered("144p"))
        assertFalse(VideoQuality.isOffered("320p"))
    }

    @Test
    fun normalizesUltraHdNames() {
        assertEquals("2160p", VideoQuality.normalize("4k"))
        assertEquals("2160p", VideoQuality.normalize("2160p"))
        assertEquals("1440p", VideoQuality.normalize("1440p"))
        assertEquals("1440p", VideoQuality.normalize("2560x1440"))
    }
}
