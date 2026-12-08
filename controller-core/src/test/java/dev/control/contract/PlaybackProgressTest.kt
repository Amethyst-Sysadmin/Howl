package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

class PlaybackProgressTest {
    private var now = 100L
    private val estimator = PlaybackProgressEstimator { now }
    private fun status(position: Double = 10.0, duration: Double? = 100.0, playing: Boolean = true,
                       speed: Double? = 1.0) = ControlStatus(ChannelStatus(0, 100, 1), ChannelStatus(0, 100, 1),
        false, playing, true, positionSeconds = position, durationSeconds = duration, playbackRate = speed)

    @Test fun interpolatesAtActualPlaybackSpeedAndUpdatesAtMostOncePerSecond() {
        estimator.sample(status(speed = 2.0))
        assertEquals(PlaybackProgress(10, 90, 10, false), estimator.current(true))
        now += 1500
        assertEquals(PlaybackProgress(13, 87, 13, true), estimator.current(true))
        now += 300
        assertEquals(13L, estimator.current(true).elapsed)
        now += 700
        assertEquals(15L, estimator.current(true).elapsed)
    }
    @Test fun pauseAndUnknownRateUseConfirmedPositionOnly() {
        estimator.sample(status(playing = false, speed = 2.0))
        now += 2000
        assertEquals(PlaybackProgress(10, 90, 10, false), estimator.current(true))
        estimator.sample(status(speed = null))
        now += 2000
        assertEquals(10L, estimator.current(true).elapsed)
        assertFalse(estimator.current(true).estimated)
    }
    @Test fun staleFeedbackFreezesAndReconnectSeekReplacesTheAnchor() {
        estimator.sample(status())
        now += 1000
        val beforeLoss = estimator.current(true)
        now += 20_000
        assertEquals(beforeLoss, estimator.current(false))
        estimator.sample(status(position = 40.0))
        assertEquals(40L, estimator.current(true).elapsed)
        estimator.sample(status(position = 5.0, playing = false))
        now += 2000
        assertEquals(5L, estimator.current(true).elapsed)
    }
    @Test fun endIsClampedAndInterpolationNeverExtendsPastFreshnessWindow() {
        estimator.sample(status(position = 99.0))
        now += 2000
        assertEquals(PlaybackProgress(100, 0, 100, true), estimator.current(true))
        estimator.sample(status(position = 10.0))
        now += 100_000
        assertEquals(13L, estimator.current(true).elapsed)
    }
    @Test fun unknownEmptyOrInvalidDurationDoesNotInventRemainingOrPercent() {
        for (duration in listOf(null, 0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            estimator.sample(status(duration = duration))
            val value = estimator.current(true)
            assertEquals(10L, value.elapsed)
            assertNull(value.remaining)
            assertNull(value.playedPercent)
        }
        estimator.sample(status(position = Double.NaN))
        assertNull(estimator.current(true).elapsed)
        estimator.sample(status(position = -4.0))
        assertEquals(0L, estimator.current(true).elapsed)
        estimator.sample(null)
        assertEquals(PlaybackProgress(), estimator.current(true))
    }
    @Test fun progressViewCyclesInTheRequestedOrder() {
        assertEquals(ProgressMode.REMAINING, ProgressMode.ELAPSED.next())
        assertEquals(ProgressMode.PERCENT, ProgressMode.REMAINING.next())
        assertEquals(ProgressMode.ELAPSED, ProgressMode.PERCENT.next())
    }
}
