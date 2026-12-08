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
    val snapshotRevision: Long get() = revision
    private var sampledAt: Long? = null
    private var minimumSampleTime = 0L
    private var lastTap = Long.MIN_VALUE / 2
    private var grant = ""
    private val sent = linkedMapOf<String, Pair<ControlRequest, Long>>()
    val catalogs = mutableMapOf<String, CatalogPage>()
    val catalogErrors = mutableSetOf<String>()
    private var page = -1
    private var view = ""
    private var viewRevision = 0L
    private var displaySampledAt: Long? = null
    private val catalogRevisions = mutableMapOf<String, Long>()
    private val catalogBuffers = mutableMapOf<String, CatalogPage>()
    private val bufferRevisions = mutableMapOf<String, Long>()
    var roundTripMillis: Long? = null; private set
    val fresh: Boolean get() = sampledAt?.let { clock() - it < ControlProtocol.FRESH_MS } == true
    val authorized: Boolean get() = fresh && grant.isNotEmpty() && pending == null
    val namesVisible: Boolean get() = displaySampledAt?.let { clock() - it < ControlProtocol.DISPLAY_LEASE_MS } == true &&
        status?.display?.mode != DisplayMode.DISCREET
    val connectedSession: Boolean get() = session.isNotEmpty() && revision >= 0

    fun disconnect(message: String = "Disconnected") {
        session = ""
        revision = -1
        sampledAt = null
        grant = ""
        pending = null
        linked = false
        sent.clear()
        catalogs.clear()
        catalogRevisions.clear()
        catalogBuffers.clear()
        bufferRevisions.clear()
        displaySampledAt = null
        roundTripMillis = null
        catalogErrors.clear()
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

    /** Coalesce background refreshes without delaying local navigation or queueing mutations. */
    fun pollIfIdle(): ControlRequest? {
        tick()
        return if (sent.values.any { it.first.command in listOf(Command.OPEN, Command.STATUS) }) null else poll()
    }

    fun catalogOffset(kind: String): Int? = when {
        kind in catalogErrors -> null
        catalogRevisions[kind] != status?.catalogRevision ->
            if (bufferRevisions[kind] == status?.catalogRevision) catalogBuffers[kind]?.nextOffset ?: 0 else 0
        else -> null
    }
    fun catalogCurrent(kind: String): Boolean = catalogRevisions[kind] == status?.catalogRevision

    fun setLinked(value: Boolean) { linked = value }
    /** Restore a local preference only. This never authorizes or transmits a mutation. */
    fun restoreLinkedPreference(value: Boolean) { linked = value }
    fun closeRequest(): ControlRequest? = if (connectedSession) request(Command.CLOSE) else null

    fun showPage(value: Int): Boolean {
        require(value in -1..4)
        if (page == value && view.isNotEmpty()) return false
        page = value
        view = token()
        viewRevision++
        catalogErrors.clear()
        catalogBuffers.clear()
        bufferRevisions.clear()
        // Keep display values and rows mounted. Old-view authorizations/responses remain invalid.
        if (status?.display?.mode != DisplayMode.ALWAYS) redactNames()
        grant = ""
        pending = null
        sent.clear()
        return true
    }

    fun adjust(channel: Int, direction: Int): ControlRequest? = mutate(Command.ADJUST,
        channel = channel, direction = direction)
    fun mute(value: Boolean): ControlRequest? = mutate(Command.MUTE, value = value)
    fun playback(value: Boolean): ControlRequest? = mutate(Command.PLAYBACK, value = value)

    fun catalog(kind: String, offset: Int = 0): ControlRequest? {
        val capability = if (kind == "activities") Features.ACTIVITIES else Features.FILES
        if (!fresh || pending != null || capability !in status?.capabilities.orEmpty() ||
            sent.values.any { it.first.command == Command.CATALOG }) return null
        catalogErrors.remove(kind)
        return record(ControlRequest(token(), session = session, sequence = sequence++,
            command = Command.CATALOG, target = kind, offset = offset,
            page = page, view = view, viewRevision = viewRevision))
    }

    fun action(command: Command, target: String = "", item: String = "", value: Boolean? = null,
               channel: Int = 0, direction: Int = 0, minutes: Int = 0,
               percent: Int = 0, displayMode: DisplayMode? = null, positionPermille: Int = 0): ControlRequest? {
        val feature = if (command == Command.SOURCE_PLAYBACK) {
            if (target == "activity") Features.ACTIVITIES else Features.GENERATOR
        } else Features.required(command)
        if (feature == null || feature !in status?.capabilities.orEmpty()) return null
        val result = mutate(command, channel, direction, value) ?: return null
        val expanded = result.copy(target = target, item = item, minutes = minutes, positionPermille = positionPermille,
            percent = percent, displayMode = displayMode)
        sent[result.id] = expanded to clock()
        return expanded
    }

    private fun mutate(command: Command, channel: Int = 0, direction: Int = 0,
                       value: Boolean? = null): ControlRequest? {
        tick()
        val safety = (command == Command.MUTE && value == true) ||
                     (command == Command.PLAYBACK && value == false) ||
                     (command == Command.OUTPUT_CONNECTION && value == false)
        if (!connectedSession || (!safety && !authorized)) return null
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
            command = command, channel = channel, direction = direction, linked = linked, value = value,
            page = page, view = view, viewRevision = viewRevision)
        return record(result)
    }

    private fun record(request: ControlRequest): ControlRequest {
        sent[request.id] = request to clock()
        return request
    }

    fun tick() {
        val expired = sent.filterValues { clock() - it.second >=
            if (it.first.command == Command.CATALOG) ControlProtocol.DISPLAY_LEASE_MS else ControlProtocol.FRESH_MS }.keys
        if (pending in expired) {
            pending = null
            sampledAt = null
            minimumSampleTime = clock()
            notice = "Unconfirmed; refreshing"
        }
        expired.forEach { id ->
            sent.remove(id)?.first?.takeIf { it.command == Command.CATALOG }?.let { catalogErrors += it.target }
        }
        if (!namesVisible) redactNames()
    }

    private fun redactNames() {
        status = status?.let { if (it.appName == null && it.activityName == null) it else it.copy(appName = null, activityName = null) }
        catalogs.replaceAll { kind, page -> if (page.items.none { it.name != null }) page
            else {
                catalogRevisions.remove(kind)
                page.copy(items = page.items.map { it.copy(name = null) })
            } }
    }

    fun receive(response: ControlResponse) {
        tick()
        if (response.version != ControlProtocol.VERSION || response.session != session) return
        val (request, sentAt) = sent.remove(response.id) ?: return
        if (request.viewRevision != viewRevision || request.view != view) return
        if (response.error in listOf("session", "disabled", "version")) {
            disconnect(if (response.error == "disabled") "Enable watch control on phone" else "Reconnecting")
            return
        }
        if (pending == response.id) {
            pending = null
            notice = when (response.error) {
                null -> "Confirmed"
                "not_ready" -> "Select a source on phone"
                "file_access" -> "Open file on phone"
                "unsupported" -> "Update phone app"
                "unavailable" -> if (request.command in listOf(Command.PLAYBACK, Command.SOURCE_PLAYBACK) && request.value == true)
                    "Open phone to resume" else "Phone unavailable"
                else -> "Command rejected"
            }
        }
        if (request.command == Command.CATALOG && response.error != null) catalogErrors += request.target
        if (response.status == null || sentAt < minimumSampleTime) return
        val newer = response.revision > revision
        // A small status reply can overtake a larger catalogue envelope. Accept matching list
        // contents without rolling back newer phone values or reusing its older authorization.
        if (!newer && !(request.command == Command.CATALOG && response.catalog != null &&
                    response.status.catalogRevision == status?.catalogRevision)) return
        if (newer) {
            revision = response.revision
            status = response.status
            displaySampledAt = sentAt
            roundTripMillis = (clock() - sentAt).coerceAtLeast(0)
            if (!namesVisible) redactNames()
        }
        response.catalog?.let { page ->
            val previous = catalogBuffers[page.kind]
            val sameRevision = bufferRevisions[page.kind] == response.status.catalogRevision
            if (request.offset == 0 || (previous != null && sameRevision)) {
                val combined = if (request.offset > 0 && previous != null)
                    page.copy(items = (previous.items + page.items).distinctBy { it.id }) else page
                if (page.nextOffset == null) {
                    catalogs[page.kind] = if (namesVisible) combined else combined.copy(items = combined.items.map { it.copy(name = null) })
                    catalogRevisions[page.kind] = response.status.catalogRevision
                    catalogBuffers.remove(page.kind)
                    bufferRevisions.remove(page.kind)
                } else {
                    catalogBuffers[page.kind] = combined
                    bufferRevisions[page.kind] = response.status.catalogRevision
                }
            }
        }
        if (newer) {
            grant = response.grant
            sampledAt = sentAt
            if (request.command == Command.OPEN) notice = "Connected"
        }
    }
}
