package tv.boosty.app

import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserRemoteControlsTest {
    @Test
    fun pointerMovementAcceleratesAndHasACap() {
        assertEquals(17, BrowserRemoteControls.pointerStepDp(0))
        assertEquals(25, BrowserRemoteControls.pointerStepDp(4))
        assertEquals(40, BrowserRemoteControls.pointerStepDp(12))
        assertEquals(40, BrowserRemoteControls.pointerStepDp(30))
    }

    @Test
    fun edgeScrollingAcceleratesWithoutUnboundedJumps() {
        assertEquals(72, BrowserRemoteControls.edgeScrollDp(0))
        assertEquals(88, BrowserRemoteControls.edgeScrollDp(4))
        assertEquals(120, BrowserRemoteControls.edgeScrollDp(12))
        assertEquals(120, BrowserRemoteControls.edgeScrollDp(30))
    }

    @Test
    fun negativeRepeatCountUsesSinglePressSpeed() {
        assertEquals(17, BrowserRemoteControls.pointerStepDp(-1))
        assertEquals(72, BrowserRemoteControls.edgeScrollDp(-1))
    }
}
