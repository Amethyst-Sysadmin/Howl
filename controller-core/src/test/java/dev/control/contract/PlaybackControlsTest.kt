package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

class PlaybackControlsTest {
    private var now = 0L
    private var id = 0
    private var sequence = 0L
    private var source = "file-1"
    private var automatic = false
    private var position = 0
    private var speed = 100
    private var calls = 0
    private val host = object : ControlHost, PlaybackControlsHost {
        override fun status() = ControlStatus(ChannelStatus(10, 50, 1), ChannelStatus(20, 60, 1),
            false, false, true, autoIncrease = automatic, sourceToken = source,
            seekable = true, durationSeconds = 120.0, capabilities = listOf(Features.TRANSPORT))
        override fun autoIncrease(value: Boolean) { automatic = value; calls++ }
        override fun seekPosition(sourceToken: String, permille: Int) { position = permille; calls++ }
        override fun playbackSpeed(sourceToken: String, percent: Int) { speed = percent; calls++ }
        override fun adjust(channel: Int, direction: Int, linked: Boolean) {}
        override fun mute(value: Boolean) {}
        override fun playback(value: Boolean) {}
    }
    private val engine = ControlEngine(host, { true }, { now }) { "g-${id++}" }
    private fun request(command: Command, grant: String = "", value: Boolean? = null, token: String = source,
                        at: Int = 0, rate: Int = 100) = ControlRequest("r-${id++}", session = "s",
        sequence = sequence++, command = command, grant = grant, value = value, item = token,
        positionPermille = at, percent = rate)
    private fun open() = engine.handle("watch", request(Command.OPEN))
    @Test fun explicitAutoAssignmentIsDuplicateSafeAndDoesNotStartPlayback() {
        val req = request(Command.AUTO_INCREASE, open().grant, true)
        val result = engine.handle("watch", req)
        assertNull(result.error)
        assertEquals(result, engine.handle("watch", req))
        assertTrue(automatic); assertEquals(1, calls)
        assertFalse(result.status!!.playing); assertEquals(10, result.status!!.a.power)
    }
    @Test fun delayedSeekCannotAffectReplacementFile() {
        val req = request(Command.SEEK_POSITION, open().grant, token = source, at = 500)
        source = "file-2"
        assertEquals("invalid", engine.handle("watch", req).error)
        assertEquals(0, calls)
    }
    @Test fun speedAndSeekRespectBoundsAndDuplicates() {
        var result = open()
        for (at in listOf(-1, 1001)) {
            result = engine.handle("watch", request(Command.SEEK_POSITION, result.grant, at = at))
            assertEquals("invalid", result.error)
        }
        for (rate in listOf(0, 24, 401, 110)) {
            result = engine.handle("watch", request(Command.PLAYBACK_SPEED, result.grant, rate = rate))
            assertEquals("invalid", result.error)
        }
        result = engine.handle("watch", request(Command.SEEK_POSITION, result.grant, at = 1000))
        assertNull(result.error); assertEquals(1000, position)
        val req = request(Command.PLAYBACK_SPEED, result.grant, rate = 125)
        result = engine.handle("watch", req)
        assertNull(result.error); assertEquals(125, speed)
        assertEquals(result, engine.handle("watch", req)); assertEquals(2, calls)
    }
    @Test fun expiredCommandsAreNotAppliedAndOldPeerIsUnsupported() {
        val req = request(Command.AUTO_INCREASE, open().grant, true)
        now += ControlProtocol.FRESH_MS
        assertEquals("expired", engine.handle("watch", req).error); assertEquals(0, calls)
        val client = ControllerClient({ now }) { "c-${id++}" }
        val poll = client.poll()
        client.receive(ControlResponse(poll.id, session = poll.session, revision = 1, grant = "g",
            status = host.status().copy(capabilities = emptyList())))
        assertNull(client.action(Command.AUTO_INCREASE, value = true))
    }
}
