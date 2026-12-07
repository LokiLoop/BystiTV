package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackFallbackSequenceTest {
    @Test fun triesPrimaryThenEachFallbackExactlyOnce() {
        val sequence = PlaybackFallbackSequence(listOf("primary", "hls", "dash", "mp4"))

        assertEquals("primary", sequence.current())
        assertEquals("hls", sequence.nextAfterFailure())
        assertEquals("dash", sequence.nextAfterFailure())
        assertEquals("mp4", sequence.nextAfterFailure())
        assertNull(sequence.nextAfterFailure())
        assertEquals(3, sequence.currentIndex)
    }

    @Test fun retryRestartsFromPrimaryAfterSequenceWasExhausted() {
        val sequence = PlaybackFallbackSequence(listOf("primary", "fallback"))
        sequence.nextAfterFailure()
        assertNull(sequence.nextAfterFailure())

        assertEquals("primary", sequence.restart())
        assertEquals(0, sequence.currentIndex)
        assertEquals("fallback", sequence.nextAfterFailure())
    }

    @Test fun removesBlankAndDuplicateCandidates() {
        val sequence = PlaybackFallbackSequence(listOf("primary", "", "primary", "fallback"))
        assertEquals(2, sequence.size)
        assertEquals("fallback", sequence.nextAfterFailure())
        assertNull(sequence.nextAfterFailure())
    }

    @Test fun emptySequenceRemainsSafe() {
        val sequence = PlaybackFallbackSequence(emptyList())
        assertNull(sequence.current())
        assertNull(sequence.nextAfterFailure())
        assertNull(sequence.restart())
    }
}
