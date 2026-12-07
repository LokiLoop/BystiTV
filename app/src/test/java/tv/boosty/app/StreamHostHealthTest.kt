package tv.boosty.app

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamHostHealthTest {
    @After
    fun tearDown() = StreamHostHealth.clear()

    @Test
    fun extractsHost() {
        assertEquals("cdn.example", StreamHostHealth.hostOf("https://CDN.example/video.mp4?x=1"))
        assertEquals(null, StreamHostHealth.hostOf("http://insecure.example/video.mp4"))
    }

    @Test
    fun ranksMeasuredHostFirstAndPenalisesFailures() {
        val fast = "https://fast.example/v.mp4"
        val slow = "https://slow.example/v.mp4"
        StreamHostHealth.reportSuccess(fast, bytes = 1_000_000, durationMs = 1_000)
        StreamHostHealth.reportSuccess(slow, bytes = 100_000, durationMs = 1_000)
        assertEquals(listOf(fast, slow), StreamHostHealth.rank(listOf(slow, fast)))

        repeat(5) { StreamHostHealth.reportFailure(fast) }
        assertTrue(StreamHostHealth.rank(listOf(fast, slow)).first() == slow)
    }
}
