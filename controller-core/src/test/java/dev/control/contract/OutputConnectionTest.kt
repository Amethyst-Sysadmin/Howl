package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

class OutputConnectionTest {
    private class Host : ControlHost, OutputConnectionHost {
        val requests = mutableListOf<Pair<String,Boolean>>()
        override fun status() = ControlStatus(ChannelStatus(30,70,1),ChannelStatus(20,70,1),false,false,true,
            capabilities=listOf("adjust",Features.OUTPUTS),
            outputs=listOf(OutputConnectionStatus("opaque-device","Device 1","disconnected",true)))
        override fun outputConnection(id: String, connected: Boolean) {
            require(id == "opaque-device"); requests += id to connected
        }
        override fun adjust(channel: Int,direction: Int,linked: Boolean) {}
        override fun mute(value: Boolean) {}
        override fun playback(value: Boolean) { fail("Connecting must not start playback") }
    }
    @Test fun explicitConnectionIsDeduplicatedAndStaleConnectIsRejected() {
        var now=0L; var id=0; val host=Host()
        val engine=ControlEngine(host,{true},{now}) { "grant-${id++}" }
        val open=engine.handle("watch",ControlRequest("open",session="s",sequence=0,command=Command.OPEN))
        val request=ControlRequest("connect",session="s",sequence=1,grant=open.grant,
            command=Command.OUTPUT_CONNECTION,item="opaque-device",value=true)
        assertNull(engine.handle("watch",request).error)
        assertNull(engine.handle("watch",request).error)
        assertEquals(listOf("opaque-device" to true),host.requests)
        now=ControlProtocol.FRESH_MS
        assertEquals("expired",engine.handle("watch",request.copy(id="late",sequence=2)).error)
    }
    @Test fun disconnectPreemptsAnOvertakenConnectionAndDoesNotNeedOldGrant() {
        val host=Host(); var id=0
        val engine=ControlEngine(host,{true},{0L}) { "grant-${id++}" }
        val open=engine.handle("watch",ControlRequest("open",session="s",sequence=0,command=Command.OPEN))
        val connect=ControlRequest("connect",session="s",sequence=1,grant=open.grant,
            command=Command.OUTPUT_CONNECTION,item="opaque-device",value=true)
        assertNull(engine.handle("watch",connect.copy(id="disconnect",sequence=2,grant="",value=false)).error)
        assertEquals("sequence",engine.handle("watch",connect).error)
        assertEquals(listOf("opaque-device" to false),host.requests)
    }
    @Test fun unknownOutputDoesNotFallBackToAnotherDevice() {
        val host=Host(); var id=0
        val engine=ControlEngine(host,{true},{0L}) { "grant-${id++}" }
        val open=engine.handle("watch",ControlRequest("open",session="s",sequence=0,command=Command.OPEN))
        assertEquals("invalid",engine.handle("watch",ControlRequest("wrong",session="s",sequence=1,
            grant=open.grant,command=Command.OUTPUT_CONNECTION,item="another-device",value=true)).error)
        assertTrue(host.requests.isEmpty())
    }
}
