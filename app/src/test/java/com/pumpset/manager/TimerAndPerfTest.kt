package com.pumpset.manager

import com.pumpset.manager.core.AnchoredClock
import com.pumpset.manager.core.DeviceClass
import com.pumpset.manager.core.PerfLevel
import com.pumpset.manager.core.PerfProfile
import com.pumpset.manager.core.PerfResolver
import com.pumpset.manager.core.PerformanceMode
import com.pumpset.manager.core.TimeCalc
import com.pumpset.manager.data.PumpSession
import com.pumpset.manager.data.SessionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pump timer maths and the clock that drives it, plus the Auto / High / Balanced / Performance resolver. */
class TimerAndPerfTest {
    private val sec = 1_000L
    private val hour = 3_600_000L

    // ---- timer accuracy: the saved record decides the time, not the UI ticks -----------------------------------

    @Test fun runningTimeIsExactAcrossPauses() {
        val start = 1_700_000_000_000L
        var s = PumpSession(1, 1, SessionStatus.RUNNING, startAt = start, lastResumeAt = start)
        assertEquals(0L, s.runningMs(start))
        assertEquals(90 * sec, s.runningMs(start + 90 * sec))
        // pause after 1 h, wait 40 minutes, resume, run another 30 minutes
        s = s.copy(status = SessionStatus.PAUSED, accumulatedMs = s.runningMs(start + hour), lastResumeAt = null)
        assertEquals(hour, s.runningMs(start + 5 * hour))      // a paused timer does not move
        val resumeAt = start + hour + 40 * 60 * sec
        s = s.copy(status = SessionStatus.RUNNING, lastResumeAt = resumeAt)
        assertEquals(hour + 30 * 60 * sec, s.runningMs(resumeAt + 30 * 60 * sec))
    }

    @Test fun manyPauseResumeCyclesDoNotDrift() {
        // 10,000 cycles of 7.123 s running + 3 s paused: any rounding in the maths would show up as a drift
        val start = 1_700_000_000_000L
        var now = start
        var s = PumpSession(1, 1, SessionStatus.RUNNING, startAt = start, lastResumeAt = start)
        var expected = 0L
        repeat(10_000) {
            now += 7_123L
            expected += 7_123L
            s = s.copy(status = SessionStatus.PAUSED, accumulatedMs = s.runningMs(now), lastResumeAt = null)
            now += 3_000L
            s = s.copy(status = SessionStatus.RUNNING, lastResumeAt = now)
        }
        assertEquals(expected, s.runningMs(now))
        assertEquals(expected + 4_500L, s.runningMs(now + 4_500L))
    }

    @Test fun longRunningSessionAndClockFormat() {
        val start = 1_700_000_000_000L
        val s = PumpSession(1, 1, SessionStatus.RUNNING, startAt = start, lastResumeAt = start)
        val ms = 100 * hour + 59 * 60 * sec + 59 * sec
        assertEquals(ms, s.runningMs(start + ms))
        assertEquals("100:59:59", TimeCalc.clock(ms))
        assertEquals("00:00:00", TimeCalc.clock(0L))
    }

    @Test fun aClockSetBackwardsNeverGivesNegativeTime() {
        val start = 1_700_000_000_000L
        val s = PumpSession(1, 1, SessionStatus.RUNNING, startAt = start, lastResumeAt = start, accumulatedMs = 5 * sec)
        assertEquals(5 * sec, s.runningMs(start - hour))
    }

    // ---- the monotonic display clock ---------------------------------------------------------------------------

    @Test fun anchoredClockFollowsTheMonotonicClockNotTheWallClock() {
        var wall = 1_700_000_000_000L
        var mono = 50_000L
        val clock = AnchoredClock({ wall }, { mono })
        assertEquals(1_700_000_000_000L, clock.now())
        mono += 2_500L; wall += 2_500L
        assertEquals(1_700_000_002_500L, clock.now())
        // the user (or the network) moves the phone's clock by +1 day and -1 hour while the timer is on screen
        wall += 86_400_000L
        mono += 1_000L
        assertEquals(1_700_000_003_500L, clock.now())
        wall -= 3_600_000L
        mono += 1_000L
        assertEquals(1_700_000_004_500L, clock.now())
        // coming back to the screen re-reads the real wall clock
        clock.resync()
        assertEquals(wall, clock.now())
    }

    @Test fun anchoredClockNeverMovesBackwards() {
        var mono = 10_000L
        val clock = AnchoredClock({ 5_000L }, { mono })
        mono = 9_000L   // should never happen, but a bad value must not turn time around
        assertEquals(5_000L, clock.now())
    }

    @Test fun tickDelayLandsJustAfterTheSecondBoundary() {
        assertEquals(1_005L, AnchoredClock.delayToNextTick(5_000L, 1_000L))
        assertEquals(771L, AnchoredClock.delayToNextTick(1_234L, 1_000L))
        assertEquals(60_005L, AnchoredClock.delayToNextTick(120_000L, 60_000L))
        assertTrue(AnchoredClock.delayToNextTick(-1L, 1_000L) in 1L..1_005L)
        for (now in listOf(0L, 1L, 999L, 1_000L, 1_700_000_000_123L)) {
            val d = AnchoredClock.delayToNextTick(now, 1_000L)
            assertTrue("delay $d for $now", d in 5L..1_005L)
            assertEquals(5L, (now + d) % 1_000L)
        }
    }

    // ---- performance mode resolver ----------------------------------------------------------------------------

    private fun device(mb: Long, low: Boolean = false, saver: Boolean = false) = DeviceClass(mb, low, saver)

    @Test fun autoPicksFromMemory() {
        assertEquals(PerfLevel.PERFORMANCE, PerfResolver.auto(device(2_700)))
        assertEquals(PerfLevel.PERFORMANCE, PerfResolver.auto(device(8_000, low = true)))
        assertEquals(PerfLevel.BALANCED, PerfResolver.auto(device(3_700)))   // a "4 GB" phone
        assertEquals(PerfLevel.BALANCED, PerfResolver.auto(device(5_600)))   // a "6 GB" phone
        assertEquals(PerfLevel.HIGH, PerfResolver.auto(device(7_400)))       // an "8 GB" phone
        assertEquals(PerfLevel.HIGH, PerfResolver.auto(device(15_000)))
    }

    @Test fun batterySaverLowersAutoByOneStep() {
        assertEquals(PerfLevel.BALANCED, PerfResolver.auto(device(7_400, saver = true)))
        assertEquals(PerfLevel.PERFORMANCE, PerfResolver.auto(device(5_600, saver = true)))
        assertEquals(PerfLevel.PERFORMANCE, PerfResolver.auto(device(2_700, saver = true)))
    }

    @Test fun aManualChoiceIsAlwaysHonoured() {
        val weak = device(2_000, low = true, saver = true)
        assertEquals(PerfLevel.HIGH, PerfResolver.resolve(PerformanceMode.HIGH, weak))
        assertEquals(PerfLevel.BALANCED, PerfResolver.resolve(PerformanceMode.BALANCED, device(16_000)))
        assertEquals(PerfLevel.PERFORMANCE, PerfResolver.resolve(PerformanceMode.PERFORMANCE, device(16_000)))
        assertEquals(PerfLevel.PERFORMANCE, PerfResolver.resolve(PerformanceMode.AUTO, weak))
    }

    @Test fun modeKeysRoundTripAndUnknownMeansAuto() {
        for (m in PerformanceMode.entries) assertEquals(m, PerformanceMode.parse(m.key))
        assertEquals(PerformanceMode.AUTO, PerformanceMode.parse(null))
        assertEquals(PerformanceMode.AUTO, PerformanceMode.parse("turbo"))
    }

    @Test fun eachLevelCostsLessThanTheOneAbove() {
        val h = PerfProfile.HIGH
        val b = PerfProfile.BALANCED
        val p = PerfProfile.PERFORMANCE
        assertTrue(h.liquidGlass && !b.liquidGlass && !p.liquidGlass)
        assertTrue(h.translucency && b.translucency && !p.translucency)
        assertTrue(h.parallax && !b.parallax && !p.parallax)
        assertTrue(h.bubbleCount >= b.bubbleCount && b.bubbleCount >= p.bubbleCount)
        assertTrue(!h.lowMemoryImages && !b.lowMemoryImages && p.lowMemoryImages)
        assertEquals(PerfLevel.HIGH, PerfProfile.of(PerfLevel.HIGH).level)
        assertEquals(PerfLevel.PERFORMANCE, PerfProfile.of(PerfLevel.PERFORMANCE).level)
    }
}
