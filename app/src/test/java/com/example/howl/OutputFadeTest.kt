package com.example.howl

import org.junit.Assert.*
import org.junit.Test

class OutputFadeTest {
    private class Capture : BaseOutput() {
        override val type = OutputType.COYOTE3
        override val pulseDivider = 1
        override val pulseBatchSize = 1
        override val sendSilenceWhenMuted = true
        override var ready = true
        val sent = mutableListOf<OutputPulse>()
        override fun sendPulses(pulses: List<OutputPulse>) { sent.addAll(pulses) }
    }
    @Test fun fadeIsAppliedAfterCalibrationClippingWithoutChangingFrequencyOrPower() {
        val out = Capture()
        out.updateCalibration(Calibration(amplitudeScaling = 8f))
        val pulse = Pulse(ampA = .8f, ampB = .5f, freqA = .2f, freqB = .7f)
        out.receivePulse(pulse, 30, 40)
        val normal = out.sent.last()
        out.receivePulse(pulse, 30, 40, .5f)
        val faded = out.sent.last()
        assertEquals(normal.ampA * .5f, faded.ampA, .00001f)
        assertEquals(normal.ampB * .5f, faded.ampB, .00001f)
        assertEquals(normal.freqAHz, faded.freqAHz, 0f)
        assertEquals(normal.freqBHz, faded.freqBHz, 0f)
        assertEquals(30, faded.channelAPower); assertEquals(40, faded.channelBPower)
    }
    @Test fun zeroEnvelopeCannotBeUndoneByCalibrationOrTweaks() {
        val out = Capture()
        out.updateCalibration(Calibration(amplitudeScaling = 8f))
        out.updateTweaks(Tweaks(amplitudeFeelA = .5f, amplitudeFeelB = 2f))
        out.receivePulse(Pulse(ampA = 1f, ampB = 1f), 30, 40, 0f)
        assertEquals(0f, out.sent.last().ampA, 0f)
        assertEquals(0f, out.sent.last().ampB, 0f)
    }
}
