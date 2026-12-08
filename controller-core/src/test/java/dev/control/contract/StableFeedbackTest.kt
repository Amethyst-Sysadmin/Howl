package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

class StableFeedbackTest {
    private var now = 0L
    private var ids = 0
    private var revision = 0L
    private val client = ControllerClient({ now }) { "id-${ids++}" }
    private val status = ControlStatus(ChannelStatus(30,70,1), ChannelStatus(20,70,1),
        false, true, true, appName = "Howl", capabilities = listOf("adjust", Features.FILES, Features.DISPLAY),
        display = DisplayStatus(DisplayMode.ALWAYS, true), catalogRevision = 1)
    private fun reply(request: ControlRequest, value: ControlStatus = status, catalog: CatalogPage? = null) {
        client.receive(ControlResponse(request.id, session = request.session, revision = ++revision,
            grant = "grant-$revision", status = value, catalog = catalog))
    }
    private fun connect() { client.showPage(3); reply(client.poll()) }
    private fun catalog(name: String = "Pattern", next: Int? = null, id: String = "f-1") =
        CatalogPage("files", listOf(CatalogItem(id,"File 1",name)), next)

    @Test fun pagingKeepsRecentValuesButRequiresNewViewAuthorization() {
        connect()
        client.showPage(1)
        assertTrue(client.fresh)
        assertEquals(30, client.status!!.a.power)
        assertFalse(client.authorized)
        assertNull(client.adjust(0,1))
        reply(client.poll())
        assertTrue(client.authorized)
    }
    @Test fun temporaryTransportDelayKeepsNamedRowsWithoutAuthorizingIncreases() {
        connect(); reply(client.catalog("files")!!, catalog = catalog())
        now = 3_001; client.tick()
        assertFalse(client.fresh)
        assertTrue(client.namesVisible)
        assertEquals("Pattern", client.catalogs["files"]!!.items.single().name)
        assertNull(client.adjust(0,1))
        now = ControlProtocol.DISPLAY_LEASE_MS; client.tick()
        assertFalse(client.namesVisible)
        assertEquals("File 1", client.catalogs["files"]!!.items.single().alias)
        assertNull(client.catalogs["files"]!!.items.single().name)
    }
    @Test fun changedDisplayPolicyKeepsRowsAndRevokesNamesImmediately() {
        connect(); reply(client.catalog("files")!!, catalog = catalog())
        reply(client.poll(), status.copy(display = DisplayStatus(DisplayMode.DISCREET,true),catalogRevision = 2))
        assertEquals(1, client.catalogs["files"]!!.items.size)
        assertNull(client.catalogs["files"]!!.items.single().name)
        assertEquals(0, client.catalogOffset("files"))
    }
    @Test fun catalogueChunksReplaceTheVisibleListOnlyWhenComplete() {
        connect(); reply(client.catalog("files")!!, catalog = catalog())
        reply(client.poll(),status.copy(catalogRevision = 2))
        assertEquals("Pattern",client.catalogs["files"]!!.items.single().name)
        reply(client.catalog("files")!!,status.copy(catalogRevision = 2),catalog("New one",1))
        assertEquals("Pattern",client.catalogs["files"]!!.items.single().name)
        assertEquals(1,client.catalogOffset("files"))
        reply(client.catalog("files",1)!!,status.copy(catalogRevision = 2),catalog("New two",id="f-2"))
        assertEquals(listOf("New one","New two"),client.catalogs["files"]!!.items.map { it.name })
        assertNull(client.catalogOffset("files"))
    }
    @Test fun backgroundPollsAreCoalescedAndNeverReplayAMutation() {
        val first = client.pollIfIdle()!!
        assertNull(client.pollIfIdle())
        now = ControlProtocol.FRESH_MS
        val next = client.pollIfIdle()!!
        assertNotEquals(first.id,next.id)
        reply(next)
        val change = client.adjust(0,1)!!
        now += ControlProtocol.FRESH_MS
        client.tick()
        assertNull(client.pending)
        assertEquals(Command.STATUS,client.pollIfIdle()!!.command)
        assertEquals(Command.ADJUST,change.command)
    }
    @Test fun oldViewReplyCannotRestoreNamesOrTheOldCatalogue() {
        connect()
        val old = client.catalog("files")!!
        client.showPage(1)
        reply(old,catalog=catalog("Old private name"))
        assertTrue(client.catalogs.isEmpty())
        assertFalse(client.authorized)
    }
    @Test fun overtakenCatalogueLoadsWithoutRollingBackPowerOrRestoringRevokedNames() {
        connect()
        val listRequest = client.catalog("files")!!
        val delayed = ControlResponse(listRequest.id, session = listRequest.session, revision = ++revision,
            grant = "older", status = status, catalog = catalog())
        reply(client.poll(), status.copy(a = status.a.copy(power = 40)))
        client.receive(delayed)
        assertEquals(40, client.status!!.a.power)
        assertEquals("Pattern", client.catalogs["files"]!!.items.single().name)
        assertNull(client.catalogOffset("files"))
        val oldList = client.catalog("files")!!
        val oldNames = ControlResponse(oldList.id,session=oldList.session,revision=++revision,
            grant="old",status=status,catalog=catalog("Old names"))
        reply(client.poll(),status.copy(display=DisplayStatus(DisplayMode.DISCREET,true),catalogRevision=2))
        client.receive(oldNames)
        assertNull(client.catalogs["files"]!!.items.single().name)
    }
}
