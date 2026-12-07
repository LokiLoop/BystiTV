package tv.boosty.app

internal fun isConfirmedPlaybackEnd(
    durationMs: Long,
    positionMs: Long,
    lastSeekTargetMs: Long?
): Boolean {
    if (durationMs <= 0L) return lastSeekTargetMs == null
    val endTolerance = maxOf(30_000L, durationMs / 20L)
    val nearEnd = positionMs >= (durationMs - endTolerance).coerceAtLeast(0L)
    val soughtIntoEnd = lastSeekTargetMs?.let {
        it >= (durationMs - endTolerance).coerceAtLeast(0L)
    } == true
    return nearEnd && !soughtIntoEnd
}

internal fun requiredPlaybackAfterSeekMs(durationMs: Long): Long =
    minOf(30_000L, maxOf(5_000L, durationMs.coerceAtLeast(0L) / 20L))


internal fun resolveResumePosition(record: WatchProgress?, legacyPositionMs: Long): Long =
    record?.let { if (it.completed) 0L else it.positionMs.coerceAtLeast(0L) }
        ?: legacyPositionMs.coerceAtLeast(0L)
