package dev.control.watch

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.*
import dev.control.contract.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class WatchUiState(
    val status: ControlStatus? = null,
    val reachable: Boolean = false,
    val fresh: Boolean = false,
    val pending: Boolean = false,
    val linked: Boolean = false,
    val message: String = "Connecting",
    val catalogs: Map<String, CatalogPage> = emptyMap(),
    val entry: Int = 0,
    val catalogErrors: Set<String> = emptySet(),
    val progress: PlaybackProgress? = null,
    val progressMode: ProgressMode = ProgressMode.ELAPSED,
    val controlsReady: Boolean = fresh && !pending,
    val namesVisible: Boolean = fresh,
    val refreshingCatalogs: Set<String> = emptySet(),
    val presentationConnected: Boolean = reachable && status != null,
)

class ControlViewModel(application: Application) : AndroidViewModel(application), MessageClient.OnMessageReceivedListener,
    CapabilityClient.OnCapabilityChangedListener {
    private val client = ControllerClient(SystemClock::elapsedRealtime) { UUID.randomUUID().toString() }
    private lateinit var messages: MessageClient
    private lateinit var capabilities: CapabilityClient
    private val mutableUi = MutableStateFlow(WatchUiState())
    val ui = mutableUi.asStateFlow()
    private var peer: String? = null
    private var job: Job? = null
    private var generation = 0
    private lateinit var preferences: WatchPreferences
    private val progress = PlaybackProgressEstimator(SystemClock::elapsedRealtime)
    private var progressMode = ProgressMode.ELAPSED
    private val appearance = ConnectionAppearance(SystemClock::elapsedRealtime)
    private var activePage = 0
    private var catalogKind: String? = null
    private var entry = 0
    private var lastPeer: String? = null

    fun start() {
        if (job != null) return
        entry++
        catalogKind = null
        generation++
        val activeGeneration = generation
        // Assign the job before cached Wear tasks can complete synchronously on a warm reopen.
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                // Construction stays cheap: none of this runs until after the first frame.
                if (!::messages.isInitialized) {
                    val setup = withContext(Dispatchers.IO) {
                        val context = getApplication<Application>()
                        val preferences = WatchPreferences(context)
                        Triple(Wearable.getMessageClient(context),
                            Wearable.getCapabilityClient(context), preferences to preferences.progressMode())
                    }
                    if (generation != activeGeneration) return@launch
                    messages = setup.first
                    capabilities = setup.second
                    preferences = setup.third.first
                    progressMode = setup.third.second
                }
                publish()
                messages.addListener(this@ControlViewModel).awaitResult()
                capabilities.addListener(this@ControlViewModel, ControlProtocol.CAPABILITY).awaitResult()
                launch {
                    while (isActive) {
                        client.tick()
                        publish()
                        delay(200)
                    }
                }
                var discoveryAt = 0L
                while (isActive) {
                    try {
                        if (peer == null && SystemClock.elapsedRealtime() >= discoveryAt) {
                            discover(activeGeneration)
                            discoveryAt = SystemClock.elapsedRealtime() + 5_000
                        }
                        if (peer != null) client.pollIfIdle()?.let { send(it, activeGeneration) }
                        else publish()
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) {
                        peer = null
                        client.disconnect("Wear connection unavailable")
                        publish()
                    }
                    delay(1_000)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { client.disconnect("Wear services unavailable"); publish() }
        }
        job?.start()
    }

    fun stop() {
        val node = peer
        val close = client.closeRequest()
        if (node != null && close != null && ::messages.isInitialized) {
            // Best effort revocation only; closing the UI never queues or retries commands.
            messages.sendMessage(node, ControlProtocol.REQUEST_PATH,
                ControlProtocol.json.encodeToString(close).encodeToByteArray())
        }
        generation++
        job?.cancel()
        job = null
        if (::messages.isInitialized) messages.removeListener(this)
        if (::capabilities.isInitialized) capabilities.removeListener(this, ControlProtocol.CAPABILITY)
        peer = null
        client.disconnect()
        appearance.reset()
        publish()
    }

    fun linked() {
        val node = peer ?: lastPeer ?: return
        if (!::preferences.isInitialized) return
        if (client.status == null) return
        client.setLinked(!client.linked)
        preferences.setLinked(node, client.linked)
        publish()
    }
    fun adjust(channel: Int, direction: Int) { client.adjust(channel, direction)?.let { send(it, generation) } }
    fun mute() { client.mute(if (client.fresh) client.status?.muted != true else true)?.let { send(it, generation) } }
    fun playback() { client.playback(if (client.fresh) client.status?.playing != true else false)?.let { send(it, generation) } }
    fun stopPlayback() { client.playback(false)?.let { send(it, generation) } }
    fun progressMode() {
        progressMode = progressMode.next()
        if (::preferences.isInitialized) preferences.setProgressMode(progressMode)
        publish()
    }
    fun action(command: Command, target: String = "", item: String = "", value: Boolean? = null,
               channel: Int = 0, direction: Int = 0, minutes: Int = 0) {
        client.action(command, target, item, value, channel, direction, minutes)?.let { send(it, generation) }
    }
    fun seekPosition(token: String, permille: Int) {
        client.action(Command.SEEK_POSITION, item = token, positionPermille = permille)?.let { send(it, generation) }
    }
    fun option(command: Command, percent: Int, mode: DisplayMode?) {
        client.action(command, percent = percent, displayMode = mode,
            item = if (command == Command.PLAYBACK_SPEED) client.status?.sourceToken.orEmpty() else "")?.let { send(it, generation) }
    }
    fun page(page: Int) {
        activePage = page
        catalogKind = when (page) { 1 -> "activities"; 3 -> "files"; else -> null }
        if (client.showPage(page) && peer != null) client.pollIfIdle()?.let { send(it, generation) }
        publish()
    }
    fun catalog(kind: String, offset: Int = 0) {
        client.catalog(kind, offset)?.let { send(it, generation) }
    }

    private fun send(request: ControlRequest, sentGeneration: Int) {
        val node = peer ?: return
        publish()
        viewModelScope.launch {
            val payload = withContext(Dispatchers.Default) { ControlProtocol.json.encodeToString(request).encodeToByteArray() }
            if (generation != sentGeneration || peer != node || job == null) return@launch
            messages.sendMessage(node, ControlProtocol.REQUEST_PATH, payload).addOnFailureListener {
                if (generation == sentGeneration && peer == node) {
                    peer = null
                    client.disconnect("Delivery unconfirmed")
                    publish()
                }
            }
        }
    }

    override fun onCapabilityChanged(info: CapabilityInfo) {
        val activeGeneration = generation
        if (job != null) viewModelScope.launch {
            runCatching { discover(activeGeneration) }
        }
    }

    private suspend fun discover(activeGeneration: Int) {
        val nodes = capabilities.getCapability(ControlProtocol.CAPABILITY, CapabilityClient.FILTER_REACHABLE).awaitResult().nodes
        if (generation != activeGeneration) return
        val node = nodes.sortedWith(compareByDescending<Node> { it.isNearby }.thenBy { it.id }).firstOrNull()
        if (node?.id != peer) {
            client.disconnect(if (node == null) "Phone unavailable" else "Connecting")
            peer = node?.id
            if (node != null && lastPeer != null && node.id != lastPeer) {
                appearance.reset()
                mutableUi.value = WatchUiState(entry = entry)
            }
            if (node != null) lastPeer = node.id
            publish()
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (job == null || event.sourceNodeId != peer || event.path != ControlProtocol.RESPONSE_PATH ||
            event.data.size > ControlProtocol.MAX_BYTES) return
        val activeGeneration = generation
        viewModelScope.launch {
            val response = withContext(Dispatchers.Default) {
                runCatching { ControlProtocol.json.decodeFromString<ControlResponse>(event.data.decodeToString()) }.getOrNull()
            } ?: return@launch
            if (job == null || generation != activeGeneration || peer != event.sourceNodeId) return@launch
            val previousRevision = client.snapshotRevision
            client.receive(response)
            if (client.snapshotRevision != previousRevision) {
                progress.sample(client.status)
                if (client.status != null) appearance.replied()
            }
            peer?.let { client.restoreLinkedPreference(preferences.linked(it)) }
            publish()
            catalogKind?.takeIf { it !in client.catalogErrors }?.let { kind ->
                client.catalogOffset(kind)?.let { catalog(kind, it) }
            }
        }
    }

    private fun publish() {
        val previous = mutableUi.value
        val fallback = previous.status?.copy(appName = null, activityName = null)
        val cached = previous.catalogs.filterKeys { it !in client.catalogs }
            .mapValues { (_, page) -> page.copy(items = page.items.map { it.copy(name = null) }) }
        mutableUi.value = WatchUiState(client.status ?: fallback, peer != null && client.connectedSession,
            client.fresh, client.pending != null, if (client.connectedSession) client.linked else previous.linked,
            when {
                client.pending != null -> "Awaiting phone"
                client.connectedSession && (!client.fresh || !client.authorized) -> "Updating"
                else -> client.notice
            },
            cached + client.catalogs.toMap(), entry, client.catalogErrors.toSet(),
            client.status?.takeIf { activePage == 3 }?.let { progress.current(client.fresh) }, progressMode,
            controlsReady = client.authorized, namesVisible = client.namesVisible && client.status != null,
            refreshingCatalogs = (cached.keys + client.catalogs.keys).filterNot { client.catalogCurrent(it) }.toSet(),
            presentationConnected = appearance.connected())
    }

    override fun onCleared() { stop() }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
    addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
