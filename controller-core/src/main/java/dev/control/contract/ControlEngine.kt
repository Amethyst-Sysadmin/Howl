package dev.control.contract

/**
 * Nonpersistent, single-controller session. clock must be monotonic milliseconds and token must
 * generate unpredictable IDs. Invoke only on one thread, including host preference changes.
 */
class ControlEngine(
    private val host: ControlHost,
    private val enabled: () -> Boolean,
    private val clock: () -> Long,
    private val token: () -> String,
) {
    private var peer = ""
    private var session = ""
    private var lastSequence = -1L
    private var revision = 0L
    private val grants = linkedMapOf<String, Long>()
    private val responses = linkedMapOf<String, Pair<ControlRequest, ControlResponse>>()

    fun revoke() {
        peer = ""
        session = ""
        lastSequence = -1
        grants.clear()
        responses.clear()
    }

    fun handle(sender: String, request: ControlRequest): ControlResponse {
        fun error(code: String) = ControlResponse(request.id, session = request.session, error = code)
        if (request.version != ControlProtocol.VERSION) return error("version")
        if (request.id.length !in 1..80 || request.session.length !in 1..80 ||
            request.grant.length > 80 || request.sequence < 0) return error("invalid")
        if (!enabled()) {
            revoke()
            return error("disabled")
        }
        if (request.command == Command.OPEN) {
            if (sender != peer || request.session != session) {
                revoke()
                peer = sender
                session = request.session
                revision = 0
            }
        } else if (sender != peer || request.session != session) return error("session")

        responses[request.id]?.let { (original, response) ->
            return if (original == request) response else error("id_conflict")
        }
        // A status poll may overtake an adjustment without cancelling it. Only commands form
        // the mutation barrier; Stop/Mute still invalidate every earlier delayed mutation.
        if (request.command != Command.STATUS) {
            if (request.sequence <= lastSequence) return error("sequence")
            lastSequence = request.sequence
        }
        val safety = (request.command == Command.MUTE && request.value == true) ||
                     (request.command == Command.PLAYBACK && request.value == false)
        val mutation = request.command in listOf(Command.ADJUST, Command.MUTE, Command.PLAYBACK)
        val now = clock()
        grants.entries.removeAll { it.value <= now }
        val allowed = !mutation || safety || grants.remove(request.grant)?.let { it > now } == true
        var failure: String? = if (allowed) null else "expired"
        if (safety) grants.clear()
        if (allowed) {
            try {
                when (request.command) {
                    Command.ADJUST -> {
                        require(request.channel in 0..1 && request.direction in listOf(-1, 1))
                        host.adjust(request.channel, request.direction, request.linked)
                    }
                    Command.MUTE -> host.mute(requireNotNull(request.value))
                    Command.PLAYBACK -> {
                        val value = requireNotNull(request.value)
                        if (value && !host.status().ready) failure = "not_ready"
                        else host.playback(value)
                    }
                    Command.CLOSE -> grants.clear()
                    else -> Unit
                }
            } catch (_: IllegalArgumentException) {
                failure = "invalid"
            } catch (_: Exception) {
                // A host may partially start before a platform background-start restriction fails.
                if (request.command == Command.PLAYBACK && request.value == true) {
                    runCatching { host.playback(false) }
                }
                failure = "unavailable"
            }
        }
        val grant = if (request.command == Command.CLOSE) "" else token()
        if (grant.isNotEmpty()) grants[grant] = now + ControlProtocol.FRESH_MS
        while (grants.size > 8) grants.remove(grants.keys.first())
        val response = ControlResponse(
            request.id, session = session, revision = ++revision, grant = grant,
            status = host.status(), error = failure,
        )
        responses[request.id] = request to response
        while (responses.size > 128) responses.remove(responses.keys.first())
        if (request.command == Command.CLOSE) revoke()
        return response
    }
}
