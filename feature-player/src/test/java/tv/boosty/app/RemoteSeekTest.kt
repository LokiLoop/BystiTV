package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSeekTest {
    @Test fun shortPressMovesFiveSecondsAndCommitsOnRelease() {
        val seek = RemoteSeek()
        val preview = seek.press(1, 1_000, 30_000, 300_000, firstEvent = true)
        assertEquals(35_000L, preview.targetMs)
        assertEquals(5_000L, preview.deltaMs)
        assertTrue(seek.isActive)
        assertEquals(35_000L, seek.commit(1_100))
        assertFalse(seek.isActive)
    }

    @Test fun rapidShortPressesAccumulateBeforeDebouncedCommit() {
        val seek = RemoteSeek()
        seek.press(1, 1_000, 30_000, 300_000, true)
        val second = seek.press(1, 1_180, 30_000, 300_000, true)
        val third = seek.press(1, 1_300, 30_000, 300_000, true)
        assertEquals(45_000L, third.targetMs)
        assertEquals(15_000L, third.deltaMs)
        assertEquals(45_000L, seek.commit(1_650))
    }

    @Test fun holdUsesProgressiveStepsEvery150Milliseconds() {
        val seek = RemoteSeek()
        seek.press(1, 1_000, 30_000, 600_000, true)
        val firstHoldTick = seek.repeat(1_500, 600_000)
        assertEquals(45_000L, firstHoldTick.targetMs) // initial 5s + 10s
        val secondTick = seek.repeat(1_650, 600_000)
        assertEquals(55_000L, secondTick.targetMs)
        val thirtySecondTick = seek.repeat(3_000, 600_000)
        assertTrue(thirtySecondTick.targetMs > secondTick.targetMs)
        assertEquals(165_000L, seek.commit(3_000))
    }

    @Test fun holdStepChangesAtFourAndSevenSeconds() {
        val seek = RemoteSeek()
        seek.press(1, 0, 0, 2_000_000, true)
        val atTwoSeconds = seek.repeat(2_000, 2_000_000)
        val beforeFour = seek.repeat(3_950, 2_000_000)
        val atFour = seek.repeat(4_100, 2_000_000)
        val beforeSeven = seek.repeat(6_950, 2_000_000)
        val atSeven = seek.repeat(7_100, 2_000_000)
        assertTrue(atTwoSeconds.targetMs > 5_000L)
        assertTrue(beforeFour.targetMs > atTwoSeconds.targetMs)
        assertTrue(atFour.targetMs > beforeFour.targetMs)
        assertTrue(beforeSeven.targetMs > atFour.targetMs)
        assertTrue(atSeven.targetMs > beforeSeven.targetMs)
    }

    @Test fun backwardSeekNeverGoesBelowZero() {
        val seek = RemoteSeek()
        val preview = seek.press(-1, 1_000, 3_000, 60_000, true)
        assertEquals(0L, preview.targetMs)
        assertEquals(0L, seek.commit(1_050))
    }

    @Test fun targetNeverExceedsKnownDuration() {
        val seek = RemoteSeek()
        seek.press(1, 1_000, 55_000, 60_000, true)
        val preview = seek.repeat(10_000, 60_000)
        assertEquals(60_000L, preview.targetMs)
    }

    @Test fun unknownDurationHasNoUpperBound() {
        val seek = RemoteSeek()
        val preview = seek.press(1, 1_000, 10_000, 0, true)
        assertEquals(15_000L, preview.targetMs)
    }

    @Test fun cancelDiscardsPendingSeek() {
        val seek = RemoteSeek()
        seek.press(1, 1_000, 10_000, 60_000, true)
        seek.cancel()
        assertFalse(seek.isActive)
        assertNull(seek.commit(1_100))
        val next = seek.press(1, 3_000, 10_000, 60_000, true)
        assertEquals(15_000L, next.targetMs)
    }
}
