package com.pumpset.manager.core

/**
 * A wall clock that only moves forward while the screen is showing it.
 *
 * It reads the wall clock once ([resync]) and from then on adds the time that has passed on the
 * monotonic clock (SystemClock.elapsedRealtime on Android). A change of the phone's date or time, or
 * a network time correction, while a timer is on screen therefore cannot make the displayed running
 * time jump or go backwards. The saved pump records still use real wall-clock times, so they survive
 * app restarts and reboots; the clock is re-anchored every time the screen comes back.
 */
class AnchoredClock(
    private val wallClockMs: () -> Long,
    private val monotonicMs: () -> Long,
) {
    private var wallAnchor = wallClockMs()
    private var monoAnchor = monotonicMs()

    /** Current time in wall-clock milliseconds, advanced by the monotonic clock. */
    fun now(): Long = wallAnchor + (monotonicMs() - monoAnchor).coerceAtLeast(0L)

    /** Re-reads the wall clock (call when the app returns to the foreground). */
    fun resync() {
        wallAnchor = wallClockMs()
        monoAnchor = monotonicMs()
    }

    companion object {
        /** Milliseconds to wait so the next tick lands just after a multiple of [intervalMs]. */
        fun delayToNextTick(nowMs: Long, intervalMs: Long): Long = intervalMs - Math.floorMod(nowMs, intervalMs) + TICK_SLACK_MS

        private const val TICK_SLACK_MS = 5L
    }
}
