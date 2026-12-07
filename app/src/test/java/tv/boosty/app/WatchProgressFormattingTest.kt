package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchProgressFormattingTest {
    @Test fun formatsMinutesAndSecondsExactly() {
        assertEquals("12:35", formatWatchPosition(12 * 60_000L + 35_000L))
    }

    @Test fun formatsHoursWhenNeeded() {
        assertEquals("1:02:03", formatWatchPosition(3_723_000L))
    }

    @Test fun clampsNegativePositions() {
        assertEquals("0:00", formatWatchPosition(-1L))
    }
}
