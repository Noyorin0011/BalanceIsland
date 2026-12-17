package com.noyorin.balanceisland.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LowFpsMarqueeStateTest {

    @Test
    fun staysIdleWhenTextFitsOrMarqueeDisallowed() {
        val state = LowFpsMarqueeState()

        val fitResult = state.configure(
            nowMs = 1_000L,
            allowed = true,
            textWidthPx = 100f,
            viewportWidthPx = 100f,
            speedPxPerSecond = 84f
        )
        assertFalse(fitResult.needsInvalidate)
        assertNull(fitResult.nextDelayMs)
        assertEquals(LowFpsMarqueeState.Phase.IDLE, state.phase)
        assertEquals(0f, state.offsetPx, 0.001f)
        assertFalse(state.isAnimating)

        val disallowedResult = state.configure(
            nowMs = 1_000L,
            allowed = false,
            textWidthPx = 220f,
            viewportWidthPx = 100f,
            speedPxPerSecond = 84f
        )
        assertFalse(disallowedResult.needsInvalidate)
        assertNull(disallowedResult.nextDelayMs)
        assertEquals(LowFpsMarqueeState.Phase.IDLE, state.phase)
        assertFalse(state.isAnimating)
    }

    @Test
    fun waitsInitialDelayBeforeAdvancingScrollAt20Fps() {
        val state = LowFpsMarqueeState()
        val speed = 100f

        val initResult = state.configure(
            nowMs = 0L,
            allowed = true,
            textWidthPx = 180f,
            viewportWidthPx = 100f,
            speedPxPerSecond = speed,
            gapPx = 20f
        )
        assertEquals(LowFpsMarqueeState.Phase.INITIAL_DELAY, state.phase)
        assertEquals(LowFpsMarqueeState.INITIAL_DELAY_MS, initResult.nextDelayMs)
        assertEquals(0f, state.offsetPx, 0.001f)
        assertTrue(state.isAnimating)

        val midDelay = state.onTick(600L)
        assertFalse(midDelay.needsInvalidate)
        assertEquals(600L, midDelay.nextDelayMs)
        assertEquals(LowFpsMarqueeState.Phase.INITIAL_DELAY, state.phase)
        assertEquals(0f, state.offsetPx, 0.001f)

        val startScroll = state.onTick(1_200L)
        assertFalse(startScroll.needsInvalidate)
        assertEquals(LowFpsMarqueeState.FRAME_INTERVAL_MS, startScroll.nextDelayMs)
        assertEquals(LowFpsMarqueeState.Phase.SCROLLING, state.phase)

        val firstFrame = state.onTick(1_250L)
        assertTrue(firstFrame.needsInvalidate)
        assertEquals(LowFpsMarqueeState.FRAME_INTERVAL_MS, firstFrame.nextDelayMs)
        assertEquals(5f, state.offsetPx, 0.001f)
    }

    @Test
    fun clampsLargeTickGapToMaxStepDelta() {
        val state = LowFpsMarqueeState()
        val speed = 100f

        state.configure(
            nowMs = 0L,
            allowed = true,
            textWidthPx = 180f,
            viewportWidthPx = 100f,
            speedPxPerSecond = speed,
            gapPx = 20f
        )
        state.onTick(LowFpsMarqueeState.INITIAL_DELAY_MS)

        val stalledStep = state.onTick(LowFpsMarqueeState.INITIAL_DELAY_MS + 1_000L)
        assertTrue(stalledStep.needsInvalidate)
        assertEquals(LowFpsMarqueeState.FRAME_INTERVAL_MS, stalledStep.nextDelayMs)
        assertEquals(
            speed * (LowFpsMarqueeState.MAX_STEP_DELTA_MS / 1000f),
            state.offsetPx,
            0.001f
        )
    }

    @Test
    fun stopsAfterDefaultSingleLapAndPausesBetweenMultiLaps() {
        val singleLap = LowFpsMarqueeState()
        singleLap.configure(
            nowMs = 0L,
            allowed = true,
            textWidthPx = 100f,
            viewportWidthPx = 60f,
            speedPxPerSecond = 200f,
            gapPx = 20f
        )
        var nowMs = LowFpsMarqueeState.INITIAL_DELAY_MS
        singleLap.onTick(nowMs)

        // lapDistancePx = 120f; at 200 px/s, each 50ms frame moves 10 px -> 12 frames complete lap 1.
        repeat(11) {
            nowMs += LowFpsMarqueeState.FRAME_INTERVAL_MS
            val step = singleLap.onTick(nowMs)
            assertTrue(step.needsInvalidate)
            assertEquals(LowFpsMarqueeState.FRAME_INTERVAL_MS, step.nextDelayMs)
            assertEquals(LowFpsMarqueeState.Phase.SCROLLING, singleLap.phase)
        }

        nowMs += LowFpsMarqueeState.FRAME_INTERVAL_MS
        val finishStep = singleLap.onTick(nowMs)
        assertTrue(finishStep.needsInvalidate)
        assertNull(finishStep.nextDelayMs)
        assertEquals(LowFpsMarqueeState.Phase.IDLE, singleLap.phase)
        assertEquals(1, singleLap.completedLaps)
        assertEquals(0f, singleLap.offsetPx, 0.001f)
        assertNull(singleLap.onTick(nowMs + 50L).nextDelayMs)

        val twoLaps = LowFpsMarqueeState()
        twoLaps.configure(
            nowMs = 0L,
            allowed = true,
            textWidthPx = 100f,
            viewportWidthPx = 60f,
            speedPxPerSecond = 200f,
            gapPx = 20f,
            repeatLimit = 2
        )
        nowMs = LowFpsMarqueeState.INITIAL_DELAY_MS
        twoLaps.onTick(nowMs)
        repeat(12) {
            nowMs += LowFpsMarqueeState.FRAME_INTERVAL_MS
            twoLaps.onTick(nowMs)
        }
        assertEquals(LowFpsMarqueeState.Phase.LAP_PAUSE, twoLaps.phase)
        assertEquals(1, twoLaps.completedLaps)
        assertEquals(0f, twoLaps.offsetPx, 0.001f)

        val stillPaused = twoLaps.onTick(nowMs + 500L)
        assertFalse(stillPaused.needsInvalidate)
        assertEquals(LowFpsMarqueeState.LAP_PAUSE_MS - 500L, stillPaused.nextDelayMs)

        nowMs += LowFpsMarqueeState.LAP_PAUSE_MS
        val resumeLap2 = twoLaps.onTick(nowMs)
        assertEquals(LowFpsMarqueeState.Phase.SCROLLING, twoLaps.phase)
        assertEquals(LowFpsMarqueeState.FRAME_INTERVAL_MS, resumeLap2.nextDelayMs)

        repeat(12) {
            nowMs += LowFpsMarqueeState.FRAME_INTERVAL_MS
            twoLaps.onTick(nowMs)
        }
        assertEquals(LowFpsMarqueeState.Phase.IDLE, twoLaps.phase)
        assertEquals(2, twoLaps.completedLaps)
    }

    @Test
    fun stopResetsProgressAndRestartReplaysCompletedLap() {
        val state = LowFpsMarqueeState()
        state.configure(
            nowMs = 0L,
            allowed = true,
            textWidthPx = 100f,
            viewportWidthPx = 60f,
            speedPxPerSecond = 400f,
            gapPx = 20f
        )
        var nowMs = LowFpsMarqueeState.INITIAL_DELAY_MS
        state.onTick(nowMs)
        // At 400 px/s, each 50ms frame moves 20 px; 6 frames complete 120 px lap.
        repeat(6) {
            nowMs += LowFpsMarqueeState.FRAME_INTERVAL_MS
            state.onTick(nowMs)
        }
        assertEquals(LowFpsMarqueeState.Phase.IDLE, state.phase)

        // Identical configure without restart does not replay a finished single lap.
        val redundant = state.configure(
            nowMs = nowMs + 100L,
            allowed = true,
            textWidthPx = 100f,
            viewportWidthPx = 60f,
            speedPxPerSecond = 400f,
            gapPx = 20f,
            restart = false
        )
        assertEquals(LowFpsMarqueeState.Phase.IDLE, state.phase)
        assertNull(redundant.nextDelayMs)

        // Explicit restart replays from initial delay.
        val replayed = state.configure(
            nowMs = nowMs + 200L,
            allowed = true,
            textWidthPx = 100f,
            viewportWidthPx = 60f,
            speedPxPerSecond = 400f,
            gapPx = 20f,
            restart = true
        )
        assertEquals(LowFpsMarqueeState.Phase.INITIAL_DELAY, state.phase)
        assertEquals(LowFpsMarqueeState.INITIAL_DELAY_MS, replayed.nextDelayMs)

        // Advance mid-scroll, then stop -> needsInvalidate == true and offset resets to 0.
        nowMs += 200L + LowFpsMarqueeState.INITIAL_DELAY_MS
        state.onTick(nowMs)
        nowMs += LowFpsMarqueeState.FRAME_INTERVAL_MS
        state.onTick(nowMs)
        assertTrue(state.offsetPx > 0f)

        assertTrue(state.stop())
        assertEquals(LowFpsMarqueeState.Phase.IDLE, state.phase)
        assertEquals(0f, state.offsetPx, 0.001f)
    }

    @Test
    fun loopsContinuouslyWhenRepeatLimitIsInfinite() {
        val state = LowFpsMarqueeState()
        state.configure(
            nowMs = 0L,
            allowed = true,
            textWidthPx = 100f,
            viewportWidthPx = 60f,
            speedPxPerSecond = 400f,
            gapPx = 20f,
            repeatLimit = LowFpsMarqueeState.REPEAT_INFINITE
        )
        var nowMs = LowFpsMarqueeState.INITIAL_DELAY_MS
        state.onTick(nowMs)

        // Complete lap 1 (6 frames of 20px = 120px) -> enters LAP_PAUSE
        repeat(6) {
            nowMs += LowFpsMarqueeState.FRAME_INTERVAL_MS
            state.onTick(nowMs)
        }
        assertEquals(1, state.completedLaps)
        assertEquals(LowFpsMarqueeState.Phase.LAP_PAUSE, state.phase)

        // Resume lap 2 -> completes lap 2 -> still loops into LAP_PAUSE (never IDLE)
        nowMs += LowFpsMarqueeState.LAP_PAUSE_MS
        val resumeLap2 = state.onTick(nowMs)
        assertEquals(LowFpsMarqueeState.Phase.SCROLLING, state.phase)
        assertEquals(LowFpsMarqueeState.FRAME_INTERVAL_MS, resumeLap2.nextDelayMs)

        repeat(6) {
            nowMs += LowFpsMarqueeState.FRAME_INTERVAL_MS
            state.onTick(nowMs)
        }
        assertEquals(2, state.completedLaps)
        assertEquals(LowFpsMarqueeState.Phase.LAP_PAUSE, state.phase)
        assertTrue(state.isAnimating)
    }
}
