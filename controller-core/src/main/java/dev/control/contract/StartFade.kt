package dev.control.contract

/** One shared output ramp per explicit playback start or unmute. */
class StartFade(private val clockMillis: () -> Long) {
    private var durationMillis = 0L
    private var startedMillis: Long? = null

    fun arm(enabled: Boolean, powerA: Int, powerB: Int) {
        durationMillis = if (!enabled) 0L else if (maxOf(powerA, powerB) <= 30) 1_000L else 2_000L
        startedMillis = null
    }

    /** A service launch delay, or starting while muted, must not consume the ramp. */
    fun gain(muted: Boolean = false): Float {
        if (muted) return 0f
        if (durationMillis == 0L) return 1f
        val now = clockMillis()
        val start = startedMillis ?: now.also { startedMillis = it }
        val x = ((now - start).coerceIn(0L, durationMillis) / durationMillis.toDouble())
        return (x * x * (3 - 2 * x)).toFloat()
    }
}
