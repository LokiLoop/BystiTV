package tv.boosty.app

import kotlin.math.abs

/**
 * Keeps D-pad seek changes virtual until the key is released (or a short-tap
 * debounce expires). A hold advances in fixed 150 ms ticks, matching VLC-like
 * progressive seek speeds without repeatedly seeking the decoder.
 */
class RemoteSeek {
    data class Preview(
        val direction: Int,
        val targetMs: Long,
        val deltaMs: Long,
        val durationMs: Long
    )

    var isActive: Boolean = false
        private set
    var currentDirection: Int = 0
        private set
    var isHolding: Boolean = false
        private set

    private var targetMs = 0L
    private var runStartMs = 0L
    private var downTimeMs = 0L
    private var nextHoldTickMs = 0L
    private var lastCommitMs: Long? = null
    private var lastCommitAt = Long.MIN_VALUE
    private var lastCommitDirection = 0
    private var lastRunStartMs = 0L

    fun press(
        direction: Int,
        eventTimeMs: Long,
        positionMs: Long,
        durationMs: Long,
        firstEvent: Boolean
    ): Preview {
        require(direction == 1 || direction == -1)
        if (firstEvent || !isActive || direction != currentDirection) {
            val chained = lastCommitMs?.takeIf {
                eventTimeMs - lastCommitAt in 0..CHAIN_WINDOW_MS
            }
            val origin = when {
                isActive -> targetMs
                chained != null -> chained
                else -> positionMs.coerceAtLeast(0L)
            }
            if (isActive && direction == currentDirection) Unit
            else if (chained != null && direction == lastCommitDirection) runStartMs = lastRunStartMs
            else runStartMs = origin
            isActive = true
            currentDirection = direction
            downTimeMs = eventTimeMs
            nextHoldTickMs = downTimeMs + HOLD_START_MS
            isHolding = false
            targetMs = clamp(origin + direction * SHORT_STEP_MS, durationMs)
        }
        return preview(durationMs)
    }

    /** Called for OS KeyDown repeats; the decoder is deliberately not touched. */
    fun repeat(eventTimeMs: Long, durationMs: Long): Preview {
        if (!isActive) return Preview(currentDirection, targetMs, 0L, durationMs)
        if (eventTimeMs - downTimeMs >= HOLD_START_MS) isHolding = true
        while (nextHoldTickMs <= eventTimeMs) {
            val heldMs = nextHoldTickMs - downTimeMs
            if (heldMs >= HOLD_START_MS) {
                targetMs = clamp(targetMs + currentDirection * holdStepMs(heldMs), durationMs)
            }
            nextHoldTickMs += HOLD_TICK_MS
        }
        return preview(durationMs)
    }

    fun heldFor(eventTimeMs: Long): Long =
        if (isActive) (eventTimeMs - downTimeMs).coerceAtLeast(0L) else 0L

    fun commit(eventTimeMs: Long): Long? {
        if (!isActive) return null
        isActive = false
        isHolding = false
        lastCommitMs = targetMs
        lastCommitAt = eventTimeMs
        lastCommitDirection = currentDirection
        lastRunStartMs = runStartMs
        currentDirection = 0
        return targetMs
    }

    fun cancel() {
        isActive = false
        isHolding = false
        currentDirection = 0
        lastCommitMs = null
        lastCommitDirection = 0
    }

    private fun preview(durationMs: Long) =
        Preview(currentDirection, targetMs, targetMs - runStartMs, durationMs)

    private fun clamp(value: Long, durationMs: Long): Long =
        if (durationMs > 0L) value.coerceIn(0L, durationMs) else value.coerceAtLeast(0L)

    private fun holdStepMs(heldMs: Long): Long = when {
        heldMs < 2_000L -> 10_000L
        heldMs < 4_000L -> 30_000L
        heldMs < 7_000L -> 60_000L
        else -> 180_000L
    }

    companion object {
        const val SHORT_STEP_MS = 5_000L
        const val HOLD_START_MS = 500L
        const val HOLD_TICK_MS = 150L
        const val CHAIN_WINDOW_MS = 1_500L
    }
}

internal fun formatSeekDelta(deltaMs: Long): String {
    val totalSeconds = abs(deltaMs).coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    val time = if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds)
        else "%d:%02d".format(minutes, seconds)
    return (if (deltaMs < 0L) "−" else "+") + time
}
