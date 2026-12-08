package dev.control.watch

import dev.control.contract.*
import org.junit.Assert.*
import org.junit.Test

class ConnectionAppearanceTest {
    private var now = 0L
    private val appearance = ConnectionAppearance { now }

    @Test fun launchHasNoInventedConnection() { assertFalse(appearance.connected()) }

    @Test fun briefDelayDoesNotBlinkButLongLossDimsOnce() {
        appearance.replied()
        now = ControlProtocol.FRESH_MS
        assertTrue(appearance.connected())
        now = 7_999
        assertTrue(appearance.connected())
        now = 8_000
        assertFalse(appearance.connected())
        now = 20_000
        assertFalse(appearance.connected())
    }

    @Test fun realReplyRenewsAppearanceAndReconnectRestoresIt() {
        appearance.replied()
        now = 7_000
        appearance.replied()
        now = 10_000
        assertTrue(appearance.connected())
        now = 15_000
        assertFalse(appearance.connected())
        appearance.replied()
        assertTrue(appearance.connected())
    }

    @Test fun leavingOrChangingPhonesClearsTheOldAppearance() {
        appearance.replied()
        appearance.reset()
        assertFalse(appearance.connected())
    }

    @Test fun steadyPaintNeverAuthorizesStalePowerOrQueuesItsReplay() {
        var id = 0
        val client = ControllerClient({ now }) { (++id).toString() }
        client.showPage(0)
        val open = client.poll()
        val status = ControlStatus(ChannelStatus(10, 50, 1), ChannelStatus(20, 50, 1),
            muted = false, playing = false, ready = true)
        client.receive(ControlResponse(open.id, session = open.session, revision = 1, grant = "first", status = status))
        appearance.replied()
        assertTrue(client.authorized)
        now = ControlProtocol.FRESH_MS
        assertTrue(appearance.connected())
        assertFalse(client.authorized)
        assertNull(client.adjust(0, 1))
        val poll = client.poll()
        client.receive(ControlResponse(poll.id, session = poll.session, revision = 2, grant = "next", status = status))
        assertNull(client.pending)
        assertEquals(10, client.status?.a?.power)
        assertTrue(client.authorized)
    }
}
