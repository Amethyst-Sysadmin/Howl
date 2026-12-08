package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

private class ExtendedHost : ExtendedControlHost {
    var now = 0L
    val timer = DeadlineTimer({ now })
    var epoch = 0L
    override val authorizationEpoch get() = epoch
    var current = ControlStatus(ChannelStatus(20, 70, 2), ChannelStatus(30, 80, 3),
        false, true, true, source = "activity", capabilities = listOf("adjust", "linked", "mute", "playback",
            Features.ACTIVITIES, Features.TIMER, Features.FILES, Features.SEEK, Features.GENERATOR))
    val calls = mutableListOf<String>()
    override fun status(): ControlStatus {
        if (timer.expire()) { epoch++; current = current.copy(playing = false) }
        return current.copy(sleep = timer.status())
    }
    override fun adjust(channel: Int, direction: Int, linked: Boolean) { calls += "adjust" }
    override fun mute(value: Boolean) { current = current.copy(muted = value) }
    override fun playback(value: Boolean) { current = current.copy(playing = value) }
    override fun catalog(kind: String, offset: Int) = CatalogPage(kind, listOf(CatalogItem("opaque", "Activity 1")))
    override fun selectActivity(id: String) { calls += "activity:$id" }
    override fun restartActivity() { calls += "restart" }
    override fun sourcePlayback(source: String, playing: Boolean) {
        calls += "source:$source:$playing"; current = current.copy(source = source, playing = playing)
    }
    override fun sleepTimer(minutes: Int) { if (minutes == 0) timer.cancel() else timer.arm(minutes) }
    override fun loadRecent(id: String) { if (id == "missing") throw FileAccessRequired(); calls += "file:$id" }
    override fun seek(direction: Int) { calls += "seek:$direction" }
    override fun randomGenerator() { calls += "random" }
    override fun automaticGenerator(value: Boolean) { calls += "auto:$value" }
    override fun speedGenerator(channel: Int, direction: Int) { calls += "speed:$channel:$direction" }
}

class ExtendedControlTest {
    private val host = ExtendedHost()
    private var id = 0
    private var seq = 0L
    private val engine = ControlEngine(host, { true }, { host.now }, { "token-${id++}" })
    private fun request(command: Command, grant: String = "", target: String = "", item: String = "",
                        value: Boolean? = null, minutes: Int = 0, channel: Int = 0, direction: Int = 0) =
        ControlRequest("id-${id++}", session = "session", sequence = seq++, grant = grant,
            command = command, target = target, item = item, value = value, minutes = minutes,
            channel = channel, direction = direction)
    private fun open() = engine.handle("watch", request(Command.OPEN))

    @Test fun catalogIsReadOnlyAndAnonymous() {
        open()
        val response = engine.handle("watch", request(Command.CATALOG, target = "activities"))
        assertNull(response.error)
        assertNull(response.catalog!!.items.single().name)
        assertTrue(host.calls.isEmpty())
        assertTrue(host.current.playing)
    }
    @Test fun randomDuplicateAndDelayedAfterStopNeverExecuteTwice() {
        val opened = open()
        val random = request(Command.GENERATOR_RANDOM, opened.grant)
        engine.handle("watch", random)
        engine.handle("watch", random)
        assertEquals(listOf("random"), host.calls)
        val pending = request(Command.GENERATOR_RANDOM, opened.grant)
        engine.handle("watch", request(Command.PLAYBACK, value = false))
        assertEquals("sequence", engine.handle("watch", pending).error)
        assertEquals(1, host.calls.size)
    }
    @Test fun everyNewMutationRequiresFreshAuthorization() {
        open()
        for (command in listOf(Command.SELECT_ACTIVITY, Command.RESTART_ACTIVITY, Command.SOURCE_PLAYBACK,
            Command.SLEEP_TIMER, Command.LOAD_FILE, Command.SEEK, Command.GENERATOR_RANDOM,
            Command.GENERATOR_AUTO, Command.GENERATOR_SPEED)) {
            assertEquals("expired", engine.handle("watch", request(command)).error)
        }
        assertTrue(host.calls.isEmpty())
    }
    @Test fun expiryInvalidatesAnOtherwiseFreshPlayGrant() {
        host.timer.arm(1)
        host.now = 59_000
        val response = open()
        host.now = 60_000
        assertEquals("expired", engine.handle("watch", request(Command.PLAYBACK, response.grant, value = true)).error)
        assertFalse(host.current.playing)
        val fresh = engine.handle("watch", request(Command.STATUS))
        assertNull(engine.handle("watch", request(Command.PLAYBACK, fresh.grant, value = true)).error)
        assertTrue(host.current.playing)
    }
    @Test fun replacementAndCancelNeverStartPlayback() {
        host.current = host.current.copy(playing = false)
        val response = engine.handle("watch", request(Command.SLEEP_TIMER, open().grant, minutes = 15))
        assertEquals(900L, response.status!!.sleep!!.remainingSeconds)
        val cancelled = engine.handle("watch", request(Command.SLEEP_TIMER, response.grant))
        assertNull(cancelled.status!!.sleep!!.remainingSeconds)
        assertFalse(host.current.playing)
    }
    @Test fun sourceCommandAndExplicitAutoValueAreForwarded() {
        val response = engine.handle("watch", request(Command.SOURCE_PLAYBACK, open().grant,
            target = "generator", value = true))
        engine.handle("watch", request(Command.GENERATOR_AUTO, response.grant, value = false))
        assertEquals(listOf("source:generator:true", "auto:false"), host.calls)
    }
    @Test fun invalidSpeedAndTimerValuesAreRejected() {
        var response = open()
        for (request in listOf(
            request(Command.GENERATOR_SPEED, response.grant, channel = 4, direction = 1),
            request(Command.SLEEP_TIMER, minutes = 301), request(Command.SEEK, direction = 0))) {
            response = engine.handle("watch", request.copy(grant = response.grant))
            assertEquals("invalid", response.error)
        }
        assertTrue(host.calls.isEmpty())
    }
    @Test fun fileFailureHasGenericActionableError() {
        assertEquals("file_access", engine.handle("watch", request(Command.LOAD_FILE, open().grant, item = "missing")).error)
        assertTrue(host.current.playing)
    }
    @Test fun v1HostsStillWorkAndRejectExtensionsExplicitly() {
        val base = ControlEngine(FakeHost(), { true }, { 0 }, { "token" })
        val opened = base.handle("watch", request(Command.OPEN))
        assertEquals("unsupported", base.handle("watch", request(Command.GENERATOR_RANDOM, opened.grant)).error)
        assertNull(base.handle("watch", request(Command.MUTE, value = true)).error)
    }
    @Test fun newClientOnlyUsesAdvertisedCapabilitiesAndRestoringLinkSendsNothing() {
        val client = ControllerClient({ host.now }, { "client-${id++}" })
        val poll = client.poll()
        client.receive(ControlResponse(poll.id, session = poll.session, revision = 1, grant = "grant",
            status = FakeHost().status()))
        assertNull(client.action(Command.GENERATOR_RANDOM))
        client.restoreLinkedPreference(true)
        assertTrue(client.linked)
        assertNull(client.pending)
        client.disconnect()
        client.restoreLinkedPreference(true)
        assertTrue(client.linked)
        assertNull(client.adjust(0, 1))
    }
    @Test fun encodedCatalogAndStatusFitMessageBound() {
        val response = ControlResponse("id", session = "session", status = host.status(),
            catalog = CatalogPage("files", (1..8).map { CatalogItem("uuid-$it", "File $it", "名".repeat(80)) }))
        assertTrue(ControlProtocol.json.encodeToString(response).encodeToByteArray().size < ControlProtocol.MAX_BYTES)
    }
}
