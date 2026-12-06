package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

class ChannelSwapTest {
    private var now = 0L
    private var next = 0
    private var sequence = 0L
    private var swapped = false
    private var calls = 0
    private val host = object : ControlHost, ChannelSwapHost {
        override fun status() = ControlStatus(ChannelStatus(10, 70, 1), ChannelStatus(20, 80, 1),
            false, false, true, swapped = swapped, capabilities = listOf(Features.SWAP))
        override fun swapChannels(value: Boolean) { swapped = value; calls++ }
        override fun adjust(channel: Int, direction: Int, linked: Boolean) {}
        override fun mute(value: Boolean) {}
        override fun playback(value: Boolean) {}
    }
    private val engine = ControlEngine(host, { true }, { now }) { "grant-${next++}" }
    private fun request(command: Command, grant: String = "", value: Boolean? = null) =
        ControlRequest("id-${next++}", session = "s", sequence = sequence++, command = command, grant = grant, value = value)
    @Test fun duplicateAndRepeatedExplicitStateNeverToggleBackOrChangePower() {
        val opened = engine.handle("watch", request(Command.OPEN))
        val swap = request(Command.SWAP_CHANNELS, opened.grant, true)
        val response = engine.handle("watch", swap)
        assertNull(response.error)
        assertEquals(response, engine.handle("watch", swap))
        assertEquals(1, calls)
        val repeated = engine.handle("watch", request(Command.SWAP_CHANNELS, response.grant, true))
        assertTrue(repeated.status!!.swapped!!)
        assertEquals(10, repeated.status!!.a.power)
        assertEquals(20, repeated.status!!.b.power)
        assertFalse(repeated.status!!.playing)
    }
    @Test fun missingExplicitValueAndExpiredAuthorizationDoNotSwap() {
        var response = engine.handle("watch", request(Command.OPEN))
        response = engine.handle("watch", request(Command.SWAP_CHANNELS, response.grant))
        assertEquals("invalid", response.error)
        now += ControlProtocol.FRESH_MS
        assertEquals("expired", engine.handle("watch", request(Command.SWAP_CHANNELS, response.grant, true)).error)
        assertEquals(0, calls)
    }
    @Test fun oldHostDoesNotAdvertiseSwapAndClientNeverSendsIt() {
        val client = ControllerClient({ now }) { "id-${next++}" }
        val poll = client.poll()
        client.receive(ControlResponse(poll.id, session = poll.session, revision = 1, grant = "g",
            status = host.status().copy(swapped = null, capabilities = listOf("adjust"))))
        assertNull(client.action(Command.SWAP_CHANNELS, value = true))
        assertNull(client.pending)
    }
}
