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
    private var authorizationEpoch = host.authorizationEpoch
    private var viewRevision = -1L
    private var view = ""
    private var page = -1
    private val grants = linkedMapOf<String, Long>()
    private val responses = linkedMapOf<String, Pair<ControlRequest, ControlResponse>>()

    fun revoke() {
        (host as? WatchOptionsHost)?.watchClosed()
        peer = ""
        session = ""
        lastSequence = -1
        grants.clear()
        responses.clear()
        viewRevision = -1
        view = ""
        page = -1
    }

    fun handle(sender: String, request: ControlRequest): ControlResponse {
        fun error(code: String) = ControlResponse(request.id, session = request.session, error = code)
        if (request.version != ControlProtocol.VERSION) return error("version")
        if (request.id.length !in 1..80 || request.session.length !in 1..80 ||
            request.grant.length > 80 || request.sequence < 0 || request.target.length > 40 ||
            request.item.length > 80 || request.view.length > 80 || request.page !in -1..4 ||
            request.viewRevision < 0) return error("invalid")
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

        val safety = (request.command == Command.MUTE && request.value == true) ||
                     (request.command == Command.PLAYBACK && request.value == false) ||
                     (request.command == Command.OUTPUT_CONNECTION && request.value == false)
        // Reject old presentation/mutation packets without blocking Stop, Mute or closure.
        val oldView = request.viewRevision < viewRevision || (request.viewRevision == viewRevision &&
            (request.view != view || request.page != page))
        if (oldView && !safety && request.command != Command.CLOSE) return error("view")

        // status() evaluates phone-owned deadlines before an old command can take effect.
        host.status()
        if (request.viewRevision > viewRevision) {
            viewRevision = request.viewRevision
            view = request.view
            page = request.page
        }
        if (!oldView) (host as? WatchOptionsHost)?.watchView(view, page)
        if (authorizationEpoch != host.authorizationEpoch) {
            authorizationEpoch = host.authorizationEpoch
            grants.clear()
            responses.clear()
        }

        responses[request.id]?.let { (original, response) ->
            return if (original == request) response else error("id_conflict")
        }
        // A status poll may overtake an adjustment without cancelling it. Only commands form
        // the mutation barrier; Stop/Mute still invalidate every earlier delayed mutation.
        if (request.command !in listOf(Command.STATUS, Command.CATALOG)) {
            if (request.sequence <= lastSequence) return error("sequence")
            lastSequence = request.sequence
        }
        val mutation = request.command !in listOf(Command.OPEN, Command.STATUS, Command.CATALOG, Command.CLOSE)
        val now = clock()
        grants.entries.removeAll { it.value <= now }
        val allowed = !mutation || safety || grants.remove(request.grant)?.let { it > now } == true
        var failure: String? = if (allowed) null else "expired"
        var catalog: CatalogPage? = null
        if (safety) grants.clear()
        if (allowed) {
            try {
                when (request.command) {
                    Command.OUTPUT_CONNECTION -> {
                        val outputs = host as? OutputConnectionHost
                        if (outputs == null || Features.OUTPUTS !in host.status().capabilities) failure = "unsupported"
                        else outputs.outputConnection(request.item, requireNotNull(request.value))
                    }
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
                    Command.CLOSE -> { grants.clear(); (host as? WatchOptionsHost)?.watchClosed() }
                    Command.OPEN, Command.STATUS -> Unit
                    Command.AUTO_INCREASE, Command.SEEK_POSITION, Command.PLAYBACK_SPEED -> {
                        val controls = host as? PlaybackControlsHost
                        val snapshot = host.status()
                        if (controls == null || Features.TRANSPORT !in snapshot.capabilities) failure = "unsupported"
                        else when (request.command) {
                            Command.AUTO_INCREASE -> controls.autoIncrease(requireNotNull(request.value))
                            Command.SEEK_POSITION -> {
                                require(request.item.isNotEmpty() && request.item == snapshot.sourceToken)
                                require(snapshot.seekable && snapshot.durationSeconds?.let { it.isFinite() && it > 0 } == true)
                                require(request.positionPermille in 0..1000)
                                controls.seekPosition(request.item, request.positionPermille)
                            }
                            Command.PLAYBACK_SPEED -> {
                                require(request.item.isNotEmpty() && request.item == snapshot.sourceToken)
                                require(request.percent in 25..400 && request.percent % 25 == 0)
                                controls.playbackSpeed(request.item, request.percent)
                            }
                            else -> Unit
                        }
                    }
                    Command.SWAP_CHANNELS -> {
                        val channels = host as? ChannelSwapHost
                        if (channels == null || Features.SWAP !in host.status().capabilities) failure = "unsupported"
                        else channels.swapChannels(requireNotNull(request.value))
                    }
                    Command.DISPLAY_MODE, Command.ACTIVITY_PROBABILITY -> {
                        val options = host as? WatchOptionsHost
                        if (options == null || Features.required(request.command) !in host.status().capabilities)
                            failure = "unsupported"
                        else if (request.command == Command.DISPLAY_MODE)
                            options.setDisplay(requireNotNull(request.displayMode))
                        else {
                            require(request.percent in 0..100)
                            options.setActivityProbability(request.percent)
                        }
                    }
                    else -> {
                        val extended = host as? ExtendedControlHost
                        val capability = when (request.command) {
                            Command.CATALOG -> when (request.target) {
                                "activities" -> Features.ACTIVITIES
                                "files" -> Features.FILES
                                else -> throw IllegalArgumentException()
                            }
                            Command.SOURCE_PLAYBACK -> when (request.target) {
                                "activity" -> Features.ACTIVITIES
                                "generator" -> Features.GENERATOR
                                else -> throw IllegalArgumentException()
                            }
                            else -> Features.required(request.command)
                        }
                        if (extended == null || capability !in host.status().capabilities) failure = "unsupported"
                        else when (request.command) {
                            Command.CATALOG -> {
                                require(request.offset in 0..1000)
                                catalog = extended.catalog(request.target, request.offset)
                                require(catalog.items.size <= 80)
                            }
                            Command.SELECT_ACTIVITY -> extended.selectActivity(request.item)
                            Command.RESTART_ACTIVITY -> extended.restartActivity()
                            Command.SOURCE_PLAYBACK -> extended.sourcePlayback(request.target, requireNotNull(request.value))
                            Command.SLEEP_TIMER -> { require(request.minutes in 0..300); extended.sleepTimer(request.minutes) }
                            Command.LOAD_FILE -> extended.loadRecent(request.item)
                            Command.SEEK -> { require(request.direction in listOf(-1, 1)); extended.seek(request.direction) }
                            Command.GENERATOR_RANDOM -> extended.randomGenerator()
                            Command.GENERATOR_AUTO -> extended.automaticGenerator(requireNotNull(request.value))
                            Command.GENERATOR_SPEED -> {
                                require(request.channel in 0..1 && request.direction in listOf(-1, 1))
                                extended.speedGenerator(request.channel, request.direction)
                            }
                        }
                    }
                }
            } catch (_: FileAccessRequired) {
                failure = "file_access"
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
        val finalStatus = host.status()
        if (authorizationEpoch != host.authorizationEpoch) {
            authorizationEpoch = host.authorizationEpoch
            grants.clear()
            responses.clear()
        }
        val grant = if (request.command == Command.CLOSE) "" else token()
        if (grant.isNotEmpty()) grants[grant] = now + ControlProtocol.FRESH_MS
        while (grants.size > 8) grants.remove(grants.keys.first())
        var response = ControlResponse(
            request.id, session = session, revision = ++revision, grant = grant,
            status = finalStatus, error = failure, catalog = catalog,
        )
        // Fit the whole serialized envelope, including status and multi-byte labels.
        while (ControlProtocol.json.encodeToString(response).encodeToByteArray().size > ControlProtocol.MAX_BYTES &&
            response.catalog?.items?.isNotEmpty() == true) {
            val trimmed = response.catalog.items.dropLast(1)
            response = response.copy(catalog = response.catalog.copy(items = trimmed,
                nextOffset = request.offset + trimmed.size))
        }
        if (ControlProtocol.json.encodeToString(response).encodeToByteArray().size > ControlProtocol.MAX_BYTES ||
            (catalog?.items?.isNotEmpty() == true && response.catalog?.items?.isEmpty() == true))
            response = ControlResponse(request.id, session = session, error = "too_large")
        responses[request.id] = request to response
        while (responses.size > 128) responses.remove(responses.keys.first())
        if (request.command == Command.CLOSE) revoke()
        return response
    }
}
