package dev.control.contract

import kotlin.math.ceil
import kotlin.math.floor

enum class ProgressMode { ELAPSED, REMAINING, PERCENT;
    fun next() = entries[(ordinal + 1) % entries.size]
}

data class PlaybackProgress(val elapsed: Long? = null, val remaining: Long? = null,
                            val playedPercent: Int? = null, val estimated: Boolean = false)

/** Display-only monotonic interpolation. Phone snapshots always replace the anchor. No commands. */
class PlaybackProgressEstimator(private val clock: () -> Long) {
    private var sample: ControlStatus? = null
    private var receivedAt = 0L
    private var renderedAt: Long? = null
    private var rendered = PlaybackProgress()

    fun sample(status: ControlStatus?) {
        sample = status
        receivedAt = clock()
        renderedAt = null
        rendered = calculate(0.0)
    }

    fun current(fresh: Boolean): PlaybackProgress {
        if (!fresh || sample == null) return rendered
        val now = clock()
        // Local display ticks at most once a second; no extra phone requests or 5Hz redraws.
        if (renderedAt?.let { now - it < 1_000 } == true) return rendered
        rendered = calculate((now - receivedAt).coerceIn(0, ControlProtocol.FRESH_MS).toDouble() / 1_000)
        renderedAt = now
        return rendered
    }

    private fun calculate(seconds: Double): PlaybackProgress {
        val status = sample ?: return PlaybackProgress()
        if (!status.positionSeconds.isFinite()) return PlaybackProgress()
        val duration = status.durationSeconds?.takeIf { it.isFinite() && it > 0 }
        val rate = status.playbackRate?.takeIf { it.isFinite() && it >= 0 }
        val estimate = status.playing && rate != null && seconds > 0
        val position = (status.positionSeconds + if (estimate) seconds * rate!! else 0.0)
            .coerceAtLeast(0.0).let { if (duration != null) it.coerceAtMost(duration) else it }
        if (!position.isFinite()) return PlaybackProgress()
        return PlaybackProgress(
            elapsed = floor(position).toLong(),
            remaining = duration?.let { ceil((it - position).coerceAtLeast(0.0)).toLong() },
            playedPercent = duration?.let { floor(position / it * 100).toInt().coerceIn(0, 100) },
            estimated = estimate,
        )
    }
}
