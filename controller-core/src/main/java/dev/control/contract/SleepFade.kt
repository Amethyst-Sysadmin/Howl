package dev.control.contract

/** Display/output envelope follows the phone's elapsed deadline, never a watch/network clock. */
fun sleepFadeGain(deadlineMillis: Long?, nowMillis: Long): Float {
    if (deadlineMillis == null) return 1f
    val x = ((deadlineMillis - nowMillis).coerceIn(0L, 10_000L) / 10_000.0)
    return (x * x * (3 - 2 * x)).toFloat()
}

/** Apply after calibration/tweaks so those operations cannot undo the fade. */
fun attenuateOutput(amplitude: Float, gain: Float): Float =
    (amplitude.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, 1f) *
        (gain.takeIf { it.isFinite() } ?: 0f).coerceIn(0f, 1f)
