package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

/** Small example host: programs implement these four operations and provide their own limits. */
class FakeHost : ControlHost {
    var current = ControlStatus(ChannelStatus(20, 70, 2), ChannelStatus(30, 80, 5),
        muted = false, playing = true, ready = true)
    var adjustments = 0
    var playbackFailure = false
    override fun status() = current
    override fun adjust(channel: Int, direction: Int, linked: Boolean) {
        adjustments++
        if (linked) {
            val (a, b) = linkedPowers(current.a, current.b, channel, direction)
            current = current.copy(a = current.a.copy(power = a), b = current.b.copy(power = b))
        } else {
            val selected = if (channel == 0) current.a else current.b
            val updated = selected.copy(power = (selected.power + selected.step * direction).coerceIn(0, selected.limit))
            current = if (channel == 0) current.copy(a = updated) else current.copy(b = updated)
        }
    }
    override fun mute(value: Boolean) { current = current.copy(muted = value) }
    override fun playback(value: Boolean) {
        current = current.copy(playing = value)
        if (value && playbackFailure) error("Platform start denied")
    }
}

class ControlEngineTest {
    private val host = FakeHost()
    private var now = 0L
    private var allowed = true
    private var counter = 0
    private val engine = ControlEngine(host, { allowed }, { now }, { "grant-${counter++}" })
    private var seq = 0L
    private fun request(command: Command, grant: String = "", value: Boolean? = null,
                        linked: Boolean = false, channel: Int = 0, direction: Int = 1) =
        ControlRequest("request-${seq}", session = "session", sequence = seq++, grant = grant,
            command = command, value = value, linked = linked, channel = channel, direction = direction)
    private fun open() = engine.handle("watch", request(Command.OPEN))

    @Test fun independentAdjustmentUsesOnlySelectedChannel() {
        val response = open()
        engine.handle("watch", request(Command.ADJUST, response.grant))
        assertEquals(22, host.current.a.power)
        assertEquals(30, host.current.b.power)
    }
    @Test fun duplicateIncreaseExecutesOnceEvenAfterLostAcknowledgement() {
        val command = request(Command.ADJUST, open().grant)
        val first = engine.handle("watch", command)
        assertEquals(first, engine.handle("watch", command))
        assertEquals(1, host.adjustments)
    }
    @Test fun requestIdCannotBeReusedWithDifferentPayload() {
        val command = request(Command.ADJUST, open().grant)
        engine.handle("watch", command)
        assertEquals("id_conflict", engine.handle("watch", command.copy(channel = 1)).error)
    }
    @Test fun expiredIncreaseDoesNotExecute() {
        val response = open()
        now = ControlProtocol.FRESH_MS
        assertEquals("expired", engine.handle("watch", request(Command.ADJUST, response.grant)).error)
        assertEquals(0, host.adjustments)
    }
    @Test fun grantIsSingleUse() {
        val response = open()
        engine.handle("watch", request(Command.ADJUST, response.grant))
        assertEquals("expired", engine.handle("watch", request(Command.ADJUST, response.grant)).error)
        assertEquals(1, host.adjustments)
    }
    @Test fun stopPreemptsDelayedIncrease() {
        val response = open()
        val increase = request(Command.ADJUST, response.grant)
        engine.handle("watch", request(Command.PLAYBACK, value = false))
        assertEquals("sequence", engine.handle("watch", increase).error)
        assertEquals(0, host.adjustments)
        assertFalse(host.current.playing)
    }
    @Test fun statusPollDoesNotCancelAnOvertakenAdjustment() {
        val response = open()
        val increase = request(Command.ADJUST, response.grant)
        engine.handle("watch", request(Command.STATUS))
        assertNull(engine.handle("watch", increase).error)
        assertEquals(1, host.adjustments)
    }
    @Test fun mutePreemptsDelayedUnmute() {
        val response = open()
        val unmute = request(Command.MUTE, response.grant, value = false)
        engine.handle("watch", request(Command.MUTE, value = true))
        assertEquals("sequence", engine.handle("watch", unmute).error)
        assertTrue(host.current.muted)
        assertTrue(host.current.playing)
    }
    @Test fun safetyCommandsDoNotNeedFreshGrant() {
        open()
        now = 30_000
        assertNull(engine.handle("watch", request(Command.MUTE, value = true)).error)
        assertNull(engine.handle("watch", request(Command.PLAYBACK, value = false)).error)
    }
    @Test fun unmuteAndPlayRequireFreshGrant() {
        open()
        assertEquals("expired", engine.handle("watch", request(Command.MUTE, value = false)).error)
        assertEquals("expired", engine.handle("watch", request(Command.PLAYBACK, value = true)).error)
    }
    @Test fun reconnectRejectsOldSessionAndOldGrants() {
        val old = open()
        val increase = request(Command.ADJUST, old.grant)
        engine.handle("watch", request(Command.OPEN).copy(session = "new-session"))
        assertEquals("session", engine.handle("watch", increase).error)
        assertEquals(0, host.adjustments)
    }
    @Test fun otherPeerCannotUseSession() {
        val response = open()
        assertEquals("session", engine.handle("other", request(Command.ADJUST, response.grant)).error)
    }
    @Test fun disablingRevokesSessionAndDoesNotStopPhonePlayback() {
        val response = open()
        allowed = false
        assertEquals("disabled", engine.handle("watch", request(Command.ADJUST, response.grant)).error)
        allowed = true
        assertEquals("session", engine.handle("watch", request(Command.STATUS)).error)
        assertTrue(host.current.playing)
    }
    @Test fun invalidDirectionAndVersionDoNotMutate() {
        val response = open()
        assertEquals("invalid", engine.handle("watch", request(Command.ADJUST, response.grant, direction = 50)).error)
        assertEquals("version", engine.handle("watch", request(Command.ADJUST).copy(version = 2)).error)
        assertEquals(0, host.adjustments)
    }
    @Test fun playRequiresReadySource() {
        val response = open()
        host.current = host.current.copy(ready = false, playing = false)
        assertEquals("not_ready", engine.handle("watch", request(Command.PLAYBACK, response.grant, true)).error)
        assertFalse(host.current.playing)
    }
    @Test fun failedPlatformStartIsStoppedAndReported() {
        val response = open()
        host.playbackFailure = true
        assertEquals("unavailable", engine.handle("watch", request(Command.PLAYBACK, response.grant, true)).error)
        assertFalse(host.current.playing)
    }
    @Test fun closeInvalidatesPendingCommands() {
        val response = open()
        engine.handle("watch", request(Command.CLOSE))
        assertEquals("session", engine.handle("watch", request(Command.ADJUST, response.grant)).error)
    }
    @Test fun linkedStepUsesTappedChannelAndPreservesOffset() {
        assertEquals(22 to 32, linkedPowers(host.current.a, host.current.b, 0, 1))
        assertEquals(25 to 35, linkedPowers(host.current.a, host.current.b, 1, 1))
        assertEquals(15 to 25, linkedPowers(host.current.a, host.current.b, 1, -1))
    }
    @Test fun linkedMovementStopsTogetherAtEitherLimitOrZero() {
        assertEquals(69 to 80, linkedPowers(ChannelStatus(68,70,5), ChannelStatus(79,80,2),0,1))
        assertEquals(0 to 10, linkedPowers(ChannelStatus(1,70,5),ChannelStatus(11,80,2),0,-1))
        assertEquals(70 to 30, linkedPowers(ChannelStatus(70,70,5),host.current.b,0,1))
    }
    @Test fun linkedPowerPreservesOffsetAcrossAllBoundedValues() {
        for (a in 0..70) for (b in 0..80) for (channel in 0..1) for (direction in listOf(-1,1)) {
            val (nextA,nextB) = linkedPowers(ChannelStatus(a,70,2),ChannelStatus(b,80,5),channel,direction)
            assertEquals(a-b,nextA-nextB)
            assertTrue(nextA in 0..70 && nextB in 0..80)
        }
    }
    @Test fun protocolRoundTripsWithoutNamesByDefault() {
        val response = open()
        val json = ControlProtocol.json.encodeToString(response)
        assertTrue(json.contains("\"version\":1"))
        assertFalse(json.contains("appName"))
        assertFalse(json.contains("activityName"))
        assertEquals(response, ControlProtocol.json.decodeFromString<ControlResponse>(json))
    }
}
