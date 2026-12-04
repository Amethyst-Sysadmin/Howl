package dev.control.contract

import kotlinx.serialization.Serializable
import kotlinx.serialization.Required
import kotlinx.serialization.json.Json

object ControlProtocol {
    const val VERSION = 1
    const val REQUEST_PATH = "/control/v1/request"
    const val RESPONSE_PATH = "/control/v1/response"
    const val CAPABILITY = "control_host_v1"
    const val FRESH_MS = 3_000L
    const val MAX_BYTES = 8_192
    val json = Json { ignoreUnknownKeys = true }
}

@Serializable
enum class Command { OPEN, STATUS, ADJUST, MUTE, PLAYBACK, CLOSE }

@Serializable
data class ControlRequest(
    val id: String,
    @Required val version: Int = ControlProtocol.VERSION,
    val session: String,
    val sequence: Long,
    val grant: String = "",
    val command: Command,
    val channel: Int = 0,
    val direction: Int = 0,
    val linked: Boolean = false,
    val value: Boolean? = null,
)

@Serializable
data class ChannelStatus(val power: Int, val limit: Int, val step: Int)

@Serializable
data class ControlStatus(
    val a: ChannelStatus,
    val b: ChannelStatus,
    val muted: Boolean,
    val playing: Boolean,
    val ready: Boolean,
    val autoIncrease: Boolean = false,
    val positionSeconds: Double = 0.0,
    val appName: String? = null,
    val activityName: String? = null,
    val capabilities: List<String> = listOf("adjust", "linked", "mute", "playback"),
)

@Serializable
data class ControlResponse(
    val id: String,
    @Required val version: Int = ControlProtocol.VERSION,
    val session: String,
    val revision: Long = 0,
    val grant: String = "",
    val status: ControlStatus? = null,
    val error: String? = null,
)

/** Called serially by the host on its application thread. Never return sensitive names by default. */
interface ControlHost {
    fun status(): ControlStatus
    fun adjust(channel: Int, direction: Int, linked: Boolean)
    fun mute(value: Boolean)
    fun playback(value: Boolean)
}

/** Equal movement preserves the existing offset. A limit blocks both channels together. */
fun linkedPowers(a: ChannelStatus, b: ChannelStatus, channel: Int, direction: Int): Pair<Int, Int> {
    require(channel in 0..1 && direction in listOf(-1, 1))
    val step = (if (channel == 0) a.step else b.step).coerceIn(1, 200)
    val room = if (direction > 0) minOf(a.limit - a.power, b.limit - b.power)
               else minOf(a.power, b.power)
    val delta = minOf(step, room.coerceAtLeast(0)) * direction
    return (a.power + delta) to (b.power + delta)
}
