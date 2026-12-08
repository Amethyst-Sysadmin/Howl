package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

class ControllerClientTest {
    private var now = 0L
    private var id = 0
    private val host = FakeHost()
    private val engine = ControlEngine(host, { true }, { now }, { "grant-${id++}" })
    private val client = ControllerClient({ now }, { "id-${id++}" })
    private fun connect() { client.receive(engine.handle("watch", client.poll())) }

    @Test fun noAdjustmentBeforeConfirmedStatus() {
        assertNull(client.adjust(0,1))
        connect()
        assertNotNull(client.adjust(0,1))
    }
    @Test fun rapidTapsDoNotQueueOrRepeat() {
        connect()
        val first = client.adjust(0,1)!!
        assertNull(client.adjust(0,1))
        client.receive(engine.handle("watch",first))
        assertNull(client.adjust(0,1))
        now += 301
        assertNotNull(client.adjust(0,1))
    }
    @Test fun staleStateDisablesAdjustmentPlayAndUnmuteButAllowsStopAndMute() {
        connect()
        now = 3_000
        assertFalse(client.fresh)
        assertNull(client.adjust(0,1))
        assertNull(client.playback(true))
        assertNull(client.mute(false))
        assertNotNull(client.playback(false))
        assertNotNull(client.mute(true))
    }
    @Test fun safetyPreemptsPendingIncrease() {
        connect()
        val increase = client.adjust(0,1)!!
        val stop = client.playback(false)!!
        client.receive(engine.handle("watch",stop))
        client.receive(engine.handle("watch",increase))
        assertFalse(client.status!!.playing)
        assertEquals(0,host.adjustments)
    }
    @Test fun lostAcknowledgementNeedsNewStatusAndDoesNotReplay() {
        connect()
        engine.handle("watch",client.adjust(0,1)!!)
        now = 3_001
        client.tick()
        assertNull(client.pending)
        assertFalse(client.fresh)
        connect()
        assertTrue(client.fresh)
        assertEquals(22,client.status!!.a.power)
        assertEquals(1,host.adjustments)
    }
    @Test fun delayedStatusDoesNotReviveStaleFeedback() {
        val response = engine.handle("watch",client.poll())
        now = 3_000
        client.receive(response)
        assertFalse(client.fresh)
    }
    @Test fun olderResponseCannotOverwriteNewerStatus() {
        connect()
        val old = engine.handle("watch",client.poll())
        host.current = host.current.copy(muted = true)
        val current = engine.handle("watch",client.poll())
        client.receive(current)
        client.receive(old)
        assertTrue(client.status!!.muted)
    }
    @Test fun disconnectClearsNamesLinkAndPendingCommands() {
        host.current = host.current.copy(appName = "Private name",activityName = "Private activity")
        connect()
        client.setLinked(true)
        val oldSession = client.session
        val response = engine.handle("watch",client.adjust(0,1)!!)
        client.disconnect()
        assertNull(client.status)
        assertFalse(client.linked)
        connect()
        assertNotEquals(oldSession,client.session)
        client.receive(response)
        assertFalse(client.linked)
        assertNull(client.pending)
    }
    @Test fun unrelatedResponseCannotAcknowledgePendingCommand() {
        connect()
        client.adjust(0,1)
        val pending = client.pending
        client.receive(ControlResponse("unrequested",session = client.session,revision = 50,status = host.current))
        assertEquals(pending,client.pending)
    }
    @Test fun noPlayWhenPhoneHasNoSource() {
        host.current = host.current.copy(ready = false)
        connect()
        assertNull(client.playback(true))
    }
    @Test fun closingSessionRevokesAnOvertakenPendingIncreaseWithoutStoppingPhone() {
        connect()
        val increase = client.adjust(0,1)!!
        engine.handle("watch",client.closeRequest()!!)
        assertEquals("session",engine.handle("watch",increase).error)
        assertEquals(0,host.adjustments)
        assertTrue(host.current.playing)
    }
}
