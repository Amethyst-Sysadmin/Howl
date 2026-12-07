package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

class SleepFadeTest {
    @Test fun fadeOccupiesOnlyFinalTenSecondsAndEndsAtDeadline() {
        assertEquals(1f, sleepFadeGain(null, 50000), 0f)
        assertEquals(1f, sleepFadeGain(60000, 49000), 0f)
        assertEquals(1f, sleepFadeGain(60000, 50000), 0f)
        assertEquals(.5f, sleepFadeGain(60000, 55000), .00001f)
        assertEquals(0f, sleepFadeGain(60000, 60000), 0f)
        assertEquals(0f, sleepFadeGain(60000, 70000), 0f)
    }
    @Test fun envelopeDeclinesSmoothlyWithoutPollingOrPlaybackTicks() {
        val values = (50000L..60000L step 25L).map { sleepFadeGain(60000, it) }
        assertTrue(values.zipWithNext().all { (a,b) -> a >= b && a-b < .004f })
        assertTrue(sleepFadeGain(60000, 59900) < .001f)
    }
    @Test fun attenuationCannotRaiseOrReviveOutputAfterCalibration() {
        assertEquals(.5f, attenuateOutput(5f, .5f), 0f)
        assertEquals(0f, attenuateOutput(.8f, 0f), 0f)
        assertEquals(.8f, attenuateOutput(.8f, 1f), 0f)
        assertEquals(0f, attenuateOutput(Float.NaN, .5f), 0f)
        assertEquals(0f, attenuateOutput(.8f, Float.NaN), 0f)
    }
    @Test fun restoredDeadlineKeepsItsFadePositionAndDifferentBootDoesNotRestoreIt() {
        val same = DeadlineTimer.restoredDeadline(60000, 3, 3)
        assertEquals(.5f, sleepFadeGain(same, 55000), .00001f)
        assertEquals(1f, sleepFadeGain(DeadlineTimer.restoredDeadline(60000,3,4),55000), 0f)
    }
}
