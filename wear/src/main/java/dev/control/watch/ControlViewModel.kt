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
)

class ControlViewModel(application: Application) : AndroidViewModel(application), MessageClient.OnMessageReceivedListener {
    private val client = ControllerClient(SystemClock::elapsedRealtime) { UUID.randomUUID().toString() }
    private val messages = Wearable.getMessageClient(application)
    private val capabilities = Wearable.getCapabilityClient(application)
    private val mutableUi = MutableStateFlow(WatchUiState())
    val ui = mutableUi.asStateFlow()
    private var peer: String? = null
    private var job: Job? = null
    private var generation = 0
    private val preferences = WatchPreferences(application)
    private val progress = PlaybackProgressEstimator(SystemClock::elapsedRealtime)
    private var progressMode = preferences.progressMode()
    private var catalogKind: String? = null
    private var entry = 0

    fun start() {
        if (job != null) return
        entry++
        catalogKind = null
        generation++
        val activeGeneration = generation
        job = viewModelScope.launch {
            try {
                messages.addListener(this@ControlViewModel).awaitResult()
                launch {
                    while (isActive) {
                        client.tick()
                        publish()
                        delay(200)
                    }
                }
                while (isActive) {
                    try {
                        val nodes = capabilities.getCapability(ControlProtocol.CAPABILITY,
                            CapabilityClient.FILTER_REACHABLE).awaitResult().nodes
                        val node = nodes.sortedWith(compareByDescending<Node> { it.isNearby }.thenBy { it.id }).firstOrNull()
                        if (node?.id != peer) {
                            client.disconnect(if (node == null) "Phone unavailable" else "Connecting")
                            peer = node?.id
                        }
                        if (peer != null) send(client.poll(), activeGeneration)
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
    }

    fun stop() {
        val node = peer
        val close = client.closeRequest()
        if (node != null && close != null) {
            // Best effort revocation only; closing the UI never queues or retries commands.
            messages.sendMessage(node, ControlProtocol.REQUEST_PATH,
                ControlProtocol.json.encodeToString(close).encodeToByteArray())
        }
        generation++
        job?.cancel()
        job = null
        messages.removeListener(this)
        peer = null
        client.disconnect()
        publish()
    }

    fun linked() {
        val node = peer ?: return
        if (!client.fresh) return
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
        preferences.setProgressMode(progressMode)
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
        catalogKind = when (page) { 1 -> "activities"; 3 -> "files"; else -> null }
        client.showPage(page)
        if (peer != null) send(client.poll(), generation) else publish()
    }
    fun catalog(kind: String, offset: Int = 0) {
        client.catalog(kind, offset)?.let { send(it, generation) }
    }

    private fun send(request: ControlRequest, sentGeneration: Int) {
        val node = peer ?: return
        publish()
        messages.sendMessage(node, ControlProtocol.REQUEST_PATH,
            ControlProtocol.json.encodeToString(request).encodeToByteArray()).addOnFailureListener {
            if (generation == sentGeneration) {
                peer = null
                client.disconnect("Delivery unconfirmed")
                publish()
            }
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        if (job == null || event.sourceNodeId != peer || event.path != ControlProtocol.RESPONSE_PATH ||
            event.data.size > ControlProtocol.MAX_BYTES) return
        val response = runCatching {
            ControlProtocol.json.decodeFromString<ControlResponse>(event.data.decodeToString())
        }.getOrNull() ?: return
        viewModelScope.launch {
            val previousRevision = client.snapshotRevision
            client.receive(response)
            if (client.snapshotRevision != previousRevision) progress.sample(client.status)
            peer?.let { client.restoreLinkedPreference(preferences.linked(it)) }
            publish()
            catalogKind?.takeIf { it !in client.catalogErrors }?.let { kind ->
                val page = client.catalogs[kind]
                if (page == null) catalog(kind)
                else page.nextOffset?.let { catalog(kind, it) }
            }
        }
    }

    private fun publish() {
        mutableUi.value = WatchUiState(client.status, peer != null && client.connectedSession,
            client.fresh, client.pending != null, client.linked,
            if (client.connectedSession && !client.fresh) "Stale feedback" else client.notice,
            client.catalogs.toMap(), entry, client.catalogErrors.toSet(),
            client.status?.let { progress.current(client.fresh) }, progressMode)
    }

    override fun onCleared() { stop() }
}

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
    addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
