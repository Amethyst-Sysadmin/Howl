package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

private class OptionsHost : ExtendedControlHost, WatchOptionsHost {
    var now = 100L
    var saved = DisplayMode.DISCREET
    val policy = DisplayPolicy({ now }, saved) { saved = it }
    var percent = 0
    var changes = 0
    var namedCount = 18
    var label = "Sample activity"
    override val authorizationEpoch get() = policy.revision
    override fun status() = ControlStatus(ChannelStatus(20, 70, 1), ChannelStatus(30, 80, 1),
        false, false, true, appName = if (policy.showsNames()) "Example" else null,
        display = policy.status(), activityProbability = percent, catalogRevision = policy.revision,
        capabilities = listOf(Features.DISPLAY, Features.ACTIVITY_PROBABILITY, Features.ACTIVITIES))
    override fun watchView(view: String, page: Int) = policy.enter(view, page)
    override fun watchClosed() = policy.close()
    override fun setDisplay(mode: DisplayMode) = policy.set(mode)
    override fun setActivityProbability(percent: Int) { this.percent = percent; changes++ }
    override fun catalog(kind: String, offset: Int) = CatalogPage(kind,
        (offset until namedCount).map { CatalogItem("id-$it", "Activity $it", if (policy.showsNames()) label else null) })
    override fun adjust(channel: Int, direction: Int, linked: Boolean) { changes++ }
    override fun mute(value: Boolean) {}
    override fun playback(value: Boolean) { changes++ }
    override fun selectActivity(id: String) { changes++ }
    override fun restartActivity() { changes++ }
    override fun sourcePlayback(source: String, playing: Boolean) { changes++ }
    override fun sleepTimer(minutes: Int) { changes++ }
    override fun loadRecent(id: String) { changes++ }
    override fun seek(direction: Int) { changes++ }
    override fun randomGenerator() { changes++ }
    override fun automaticGenerator(value: Boolean) { changes++ }
    override fun speedGenerator(channel: Int, direction: Int) { changes++ }
}

class WatchOptionsTest {
    private val host = OptionsHost()
    private var next = 0
    private var seq = 0L
    private val engine = ControlEngine(host, { true }, { host.now }, { "grant-${next++}" })
    private fun request(command: Command, grant: String = "", mode: DisplayMode? = null,
                        percent: Int = 0, view: String = "page-a", revision: Long = 1, page: Int = 1,
                        offset: Int = 0) = ControlRequest("id-${next++}", session = "session", sequence = seq++,
        command = command, grant = grant, displayMode = mode, percent = percent, view = view,
        viewRevision = revision, page = page, target = "activities", offset = offset)
    private fun handle(request: ControlRequest) = engine.handle("watch", request)
    private fun open() = handle(request(Command.OPEN))

    @Test fun temporaryDisclosureResetsOnPageChangeAndDoesNotPersist() {
        val opened = open()
        val shown = handle(request(Command.DISPLAY_MODE, opened.grant, DisplayMode.TEMPORARY))
        assertEquals("Example", shown.status!!.appName)
        assertEquals(DisplayMode.DISCREET, host.saved)
        val left = handle(request(Command.STATUS, view = "page-b", revision = 2, page = 3))
        assertNull(left.status!!.appName)
        assertEquals(DisplayMode.DISCREET, left.status!!.display!!.mode)
        val delayed = handle(request(Command.DISPLAY_MODE, left.grant, DisplayMode.ALWAYS))
        assertEquals("view", delayed.error)
        assertEquals(DisplayMode.DISCREET, host.saved)
    }
    @Test fun leaseExpiryAndSessionCloseClearTemporaryDisclosure() {
        val opened = open()
        handle(request(Command.DISPLAY_MODE, opened.grant, DisplayMode.TEMPORARY))
        host.now += ControlProtocol.DISPLAY_LEASE_MS
        assertFalse(host.policy.showsNames())
        assertEquals(DisplayMode.DISCREET, host.policy.status().mode)
        val fresh = handle(request(Command.STATUS))
        handle(request(Command.DISPLAY_MODE, fresh.grant, DisplayMode.TEMPORARY))
        engine.revoke()
        assertFalse(host.policy.showsNames())
    }
    @Test fun alwaysShowPersistsButStillRequiresAnActiveWatchPage() {
        val opened = open()
        handle(request(Command.DISPLAY_MODE, opened.grant, DisplayMode.ALWAYS))
        assertEquals(DisplayMode.ALWAYS, host.saved)
        engine.revoke()
        assertNull(host.status().appName)
        val restored = DisplayPolicy({ host.now }, host.saved)
        assertEquals(DisplayMode.ALWAYS, restored.status().mode)
        assertFalse(restored.showsNames())
        restored.enter("new-page", 1)
        assertTrue(restored.showsNames())
    }
    @Test fun phoneHideInvalidatesOutstandingDisclosureAndCachedNames() {
        val opened = open()
        val shown = handle(request(Command.DISPLAY_MODE, opened.grant, DisplayMode.ALWAYS))
        val catalog = request(Command.CATALOG)
        assertTrue(handle(catalog).catalog!!.items.all { it.name != null })
        host.policy.set(DisplayMode.DISCREET)
        val rejected = handle(request(Command.DISPLAY_MODE, shown.grant, DisplayMode.ALWAYS))
        assertEquals("expired", rejected.error)
        assertNull(rejected.status!!.appName)
        assertTrue(handle(catalog).catalog!!.items.all { it.name == null })
    }
    @Test fun temporaryCannotBeArmedForAnOfflineOrHiddenPage() {
        assertThrows(IllegalArgumentException::class.java) { host.policy.set(DisplayMode.TEMPORARY) }
        host.policy.enter("hidden", -1)
        assertThrows(IllegalArgumentException::class.java) { host.policy.set(DisplayMode.TEMPORARY) }
    }
    @Test fun probabilityBoundsDuplicatesAndExpiredChangesDoNotAffectPlayback() {
        var response = open()
        for (value in listOf(0, 1, 100)) {
            val change = request(Command.ACTIVITY_PROBABILITY, response.grant, percent = value)
            response = handle(change)
            assertNull(response.error)
            assertEquals(value, response.status!!.activityProbability)
            assertEquals(response, handle(change))
        }
        assertEquals(3, host.changes)
        for (value in listOf(-1, 101)) {
            response = handle(request(Command.ACTIVITY_PROBABILITY, response.grant, percent = value))
            assertEquals("invalid", response.error)
        }
        host.now += ControlProtocol.FRESH_MS
        assertEquals("expired", handle(request(Command.ACTIVITY_PROBABILITY, response.grant, percent = 10)).error)
        assertEquals(100, host.percent)
        assertFalse(host.status().playing)
    }
    @Test fun normalCatalogFitsInOneMessageAndLargeUnicodeCatalogFitsWholeEnvelope() {
        val opened = open()
        var response = handle(request(Command.DISPLAY_MODE, opened.grant, DisplayMode.ALWAYS))
        response = handle(request(Command.CATALOG))
        assertEquals(18, response.catalog!!.items.size)
        assertNull(response.catalog!!.nextOffset)
        host.namedCount = 80
        host.label = "界".repeat(80)
        val first = handle(request(Command.CATALOG))
        assertTrue(first.catalog!!.items.isNotEmpty())
        assertNotNull(first.catalog!!.nextOffset)
        assertTrue(ControlProtocol.json.encodeToString(first).encodeToByteArray().size <= ControlProtocol.MAX_BYTES)
        val second = handle(request(Command.CATALOG, offset = first.catalog!!.nextOffset!!))
        assertEquals(first.catalog!!.nextOffset, second.catalog!!.items.first().id.removePrefix("id-").toInt())
    }
    @Test fun oldPageResponsesAndStaleNamesNeverRepopulateTheClient() {
        var id = 0
        val client = ControllerClient({ host.now }) { "client-${id++}" }
        client.showPage(1)
        val opened = client.poll()
        client.receive(ControlResponse(opened.id, session = opened.session, revision = 1, grant = "g", status = host.status()))
        val named = client.poll()
        client.showPage(3)
        client.receive(ControlResponse(named.id, session = named.session, revision = 2, grant = "g",
            status = host.status().copy(appName = "Private")))
        assertNull(client.status?.appName)
        val latest = client.poll()
        client.receive(ControlResponse(latest.id, session = latest.session, revision = 3, grant = "g",
            status = host.status().copy(appName = "Private", display = DisplayStatus(DisplayMode.ALWAYS, true))))
        assertEquals("Private", client.status!!.appName)
        host.now += ControlProtocol.DISPLAY_LEASE_MS
        client.tick()
        assertNull(client.status!!.appName)
        assertTrue(client.catalogs.isEmpty())
    }
    @Test fun stopMuteAndClosureFromPreviousPageRemainAvailableWithoutReopeningItsView() {
        open()
        handle(request(Command.STATUS, view = "page-b", revision = 2, page = 3))
        val stop = request(Command.PLAYBACK).copy(value = false)
        assertNull(handle(stop).error)
        assertEquals(1, host.changes)
        assertNull(handle(request(Command.MUTE).copy(value = true)).error)
        assertNull(handle(request(Command.CLOSE)).error)
        assertFalse(host.policy.status().temporaryAvailable)
    }
}
