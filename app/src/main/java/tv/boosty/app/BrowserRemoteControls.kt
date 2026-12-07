package tv.boosty.app

/** Small, deterministic D-pad acceleration profile for the TV browser pointer. */
internal object BrowserRemoteControls {
    fun pointerStepDp(repeatCount: Int): Int =
        (17 + repeatCount.coerceIn(0, 12) * 2).coerceAtMost(40)

    fun edgeScrollDp(repeatCount: Int): Int =
        (72 + repeatCount.coerceIn(0, 12) * 4).coerceAtMost(120)
}
