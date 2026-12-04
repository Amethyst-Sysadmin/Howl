package dev.control.contract

/** Transport-independent client state. All methods run on the UI thread. Mutations are never queued. */
class ControllerClient(private val clock: () -> Long, private val token: () -> String) {
    var session = ""; private set
    var status: ControlStatus? = null; private set
    var linked = false; private set
    var notice = "Connecting"; private set
    var pending: String? = null; private set
    private var sequence = 0L
    private var revision = -1L
    private var sampledAt: Long? = null
    private var minimumSampleTime = 0L
    private var lastTap = Long.MIN_VALUE / 2
    private var grant = ""
    private val sent = linkedMapOf<String, Pair<ControlRequest, Long>>()
    val fresh: Boolean get() = sampledAt?.let { clock() - it < ControlProtocol.FRESH_MS } == true
    val connectedSession: Boolean get() = session.isNotEmpty() && revision >= 0

    fun disconnect(message: String = "Disconnected") {
        session = ""
        revision = -1
        sampledAt = null
        grant = ""
        pending = null
        linked = false
        sent.clear()
        // Clear opt-in names too: stale cached names must not survive a revoked privacy setting.
        status = null
        notice = message
    }

    fun poll(): ControlRequest {
        tick()
        if (session.isEmpty()) {
            session = token()
            sequence = 0
            revision = -1
            minimumSampleTime = clock()
        }
        return request(if (revision < 0) Command.OPEN else Command.STATUS)
    }

    fun setLinked(value: Boolean) { if (fresh) linked = value }
    fun closeRequest(): ControlRequest? = if (connectedSession) request(Command.CLOSE) else null

    fun adjust(channel: Int, direction: Int): ControlRequest? = mutate(Command.ADJUST,
        channel = channel, direction = direction)
    fun mute(value: Boolean): ControlRequest? = mutate(Command.MUTE, value = value)
    fun playback(value: Boolean): ControlRequest? = mutate(Command.PLAYBACK, value = value)

    private fun mutate(command: Command, channel: Int = 0, direction: Int = 0,
                       value: Boolean? = null): ControlRequest? {
        tick()
        val safety = (command == Command.MUTE && value == true) ||
                     (command == Command.PLAYBACK && value == false)
        if (!connectedSession || (!safety && (!fresh || pending != null))) return null
        if (!safety && clock() - lastTap < 300) return null
        if (command == Command.PLAYBACK && value == true && status?.ready != true) return null
        lastTap = clock()
        val result = request(command, channel, direction, value)
        pending = result.id
        notice = if (safety) "Sending" else "Pending"
        // Do not reuse an authorization token for a second mutation.
        grant = ""
        return result
    }

    private fun request(command: Command, channel: Int = 0, direction: Int = 0,
                        value: Boolean? = null): ControlRequest {
        val result = ControlRequest(token(), session = session, sequence = sequence++, grant = grant,
            command = command, channel = channel, direction = direction, linked = linked, value = value)
        sent[result.id] = result to clock()
        return result
    }

    fun tick() {
        val expired = sent.filterValues { clock() - it.second >= ControlProtocol.FRESH_MS }.keys
        if (pending in expired) {
            pending = null
            sampledAt = null
            minimumSampleTime = clock()
            notice = "Unconfirmed; refreshing"
        }
        expired.forEach { sent.remove(it) }
    }

    fun receive(response: ControlResponse) {
        tick()
        if (response.version != ControlProtocol.VERSION || response.session != session) return
        val (request, sentAt) = sent.remove(response.id) ?: return
        if (response.error in listOf("session", "disabled", "version")) {
            disconnect(if (response.error == "disabled") "Enable watch control on phone" else "Reconnecting")
            return
        }
        if (pending == response.id) {
            pending = null
            notice = when (response.error) {
                null -> "Confirmed"
                "not_ready" -> "Select a source on phone"
                "unavailable" -> if (request.command == Command.PLAYBACK && request.value == true)
                    "Open phone to resume" else "Phone unavailable"
                else -> "Command rejected"
            }
        }
        if (response.revision <= revision || response.status == null || sentAt < minimumSampleTime) return
        revision = response.revision
        status = response.status
        grant = response.grant
        sampledAt = sentAt
        if (request.command == Command.OPEN) notice = "Connected"
    }
}
