package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchProgressRulesTest {
    @Test fun acceptsConfirmedEndNearTheActualDuration() {
        assertTrue(isConfirmedPlaybackEnd(40 * 60_000L, 39 * 60_000L + 50_000L, null))
    }

    @Test fun rejectsAnEndPositionReachedBySeekingIntoTheFinalFivePercent() {
        val duration = 40 * 60_000L
        val seekTarget = duration - 10_000L
        assertFalse(isConfirmedPlaybackEnd(duration, duration, seekTarget))
    }

    @Test fun allowsCompletionAfterASeekEarlierInTheVideo() {
        val duration = 40 * 60_000L
        assertTrue(isConfirmedPlaybackEnd(duration, duration, duration / 2L))
    }

    @Test fun usesMedia3EndEventAsConfirmationWhenDurationIsUnknownAndNoEndSeekOccurred() {
        assertTrue(isConfirmedPlaybackEnd(0L, 0L, null))
        assertFalse(isConfirmedPlaybackEnd(0L, 0L, 0L))
    }

    @Test fun restoresExactPositionForAnInProgressVideo() {
        val record = WatchProgress("creator:post", 755_000L, 2_400_000L, 1L, false, 1L)
        assertEquals(755_000L, resolveResumePosition(record, 100_000L))
    }

    @Test fun completedVideoStartsAtZeroInsteadOfStaleLegacyPosition() {
        val record = WatchProgress("creator:post", 2_400_000L, 2_400_000L, 1L, true, 1L)
        assertEquals(0L, resolveResumePosition(record, 755_000L))
    }

    @Test fun usesLegacyPositionOnlyWhenNoUnifiedRecordExists() {
        assertEquals(755_000L, resolveResumePosition(null, 755_000L))
    }

    @Test fun requiresAReasonableAmountOfPlaybackAfterSeeking() {
        assertEquals(30_000L, requiredPlaybackAfterSeekMs(40 * 60_000L))
        assertEquals(15_000L, requiredPlaybackAfterSeekMs(5 * 60_000L))
        assertEquals(5_000L, requiredPlaybackAfterSeekMs(30_000L))
    }
}
