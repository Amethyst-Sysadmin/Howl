package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

class StartFadeTest {
    @Test fun thirtyIsIncludedInTheOneSecondRamp() {
        var now = 100L
        val fade = StartFade { now }
        fade.arm(true, 30, 12)
        assertEquals(0f, fade.gain(), 0f)
        now += 500
        assertEquals(.5f, fade.gain(), .00001f)
        now += 500
        assertEquals(1f, fade.gain(), 0f)
    }

    @Test fun eitherHigherChannelUsesTwoSeconds() {
        for ((a, b) in listOf(31 to 0, 0 to 31, 200 to 30)) {
            var now = 0L
            val fade = StartFade { now }
            fade.arm(true, a, b)
            assertEquals(0f, fade.gain(), 0f)
            now = 1_000
            assertEquals(.5f, fade.gain(), .00001f)
            now = 2_000
            assertEquals(1f, fade.gain(), 0f)
        }
    }

    @Test fun delayedFirstOutputAndMutedPlaybackDoNotConsumeTheRamp() {
        var now = 0L
        val fade = StartFade { now }
        fade.arm(true, 30, 30)
        now = 5_000
        assertEquals(0f, fade.gain(true), 0f)
        now = 9_000
        assertEquals(0f, fade.gain(), 0f)
        now = 9_500
        assertEquals(.5f, fade.gain(), .00001f)
    }

    @Test fun disabledAndNextUnmuteUseTheCapturedSetting() {
        var now = 0L
        val fade = StartFade { now }
        fade.arm(false, 80, 90)
        assertEquals(1f, fade.gain(), 0f)
        assertEquals(0f, fade.gain(true), 0f)
        fade.arm(true, 80, 90)
        assertEquals(0f, fade.gain(), 0f)
        now = 2_000
        assertEquals(1f, fade.gain(), 0f)
        fade.arm(true, 20, 20)
        assertEquals(0f, fade.gain(), 0f)
    }

    @Test fun sharedEnvelopeIsMonotonicAndPreservesChannelRatio() {
        var now = 0L
        val fade = StartFade { now }
        fade.arm(true, 30, 20)
        var previous = fade.gain()
        for (tick in 1..40) {
            now = tick * 25L
            val gain = fade.gain()
            assertTrue(gain >= previous && gain <= 1f)
            assertEquals(attenuateOutput(.8f, gain) / 2, attenuateOutput(.4f, gain), .00001f)
            previous = gain
        }
    }

    @Test fun sleepEnvelopeStillCapsOutputAndEndsAtItsOriginalDeadline() {
        var now = 0L
        val fade = StartFade { now }
        fade.arm(true, 60, 50)
        val deadline = 1_500L
        for (tick in 0..80) {
            now = tick * 25L
            val sleep = sleepFadeGain(deadline, now)
            val combined = fade.gain() * sleep
            assertTrue(combined <= sleep)
            if (now >= deadline) assertEquals(0f, combined, 0f)
        }
    }
}
