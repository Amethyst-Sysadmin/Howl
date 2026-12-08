package com.example.howl

import android.os.SystemClock
import android.os.Build
import android.os.PowerManager
import android.content.Context
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import dev.control.contract.*
import kotlinx.coroutines.*
import java.util.UUID

object WatchControl {
    // Remains false until asynchronous preferences and outputs have finished loading.
    var initialized = false
    var phoneVisible = false
    val engine = ControlEngine(
        HowlControlHost,
        { initialized && Prefs.watchControl.value },
        SystemClock::elapsedRealtime,
        { UUID.randomUUID().toString() },
    )
}

object HowlControlHost : ExtendedControlHost, WatchOptionsHost, ChannelSwapHost, PlaybackControlsHost, OutputConnectionHost {
    private var tokenSource: PulseSource? = null
    private var fileToken: String? = null
    private fun currentFileToken(): String? {
        val source = Player.playerState.value.activePulseSource
        if (source !== tokenSource) {
            tokenSource = source
            fileToken = if (source is HWLPulseSource || source is FunscriptPulseSource) UUID.randomUUID().toString() else null
        }
        return fileToken
    }
    override fun outputConnection(id: String, connected: Boolean) = WatchOutputs.set(id, connected)
    override fun autoIncrease(value: Boolean) = MainOptions.setAutoIncreasePower(value)
    override fun seekPosition(sourceToken: String, permille: Int) {
        require(sourceToken == currentFileToken() && permille in 0..1000)
        val source = requireNotNull(Player.playerState.value.activePulseSource)
        val duration = requireNotNull(source.duration)
        require(source.seekable && duration.isFinite() && duration > 0)
        Player.seek(duration * permille / 1000.0)
    }
    override fun playbackSpeed(sourceToken: String, percent: Int) {
        require(sourceToken == currentFileToken() && percent in 25..400 && percent % 25 == 0)
        Prefs.playerPlaybackSpeed.value = percent / 100f
        Player.seek()
        Prefs.playerPlaybackSpeed.save()
    }
    private val handler = RequestHandler()
    override val authorizationEpoch: Long get() = SleepTimer.epoch.get() + WatchDisplay.epoch
    override fun watchView(view: String, page: Int) = WatchDisplay.view(view, page)
    override fun watchClosed() = WatchDisplay.close()
    override fun setDisplay(mode: DisplayMode) = WatchDisplay.set(mode)
    override fun swapChannels(value: Boolean) = MainOptions.setSwapChannels(value)
    override fun setActivityProbability(percent: Int) {
        require(percent in 0..100)
        Prefs.activityChangeProbability.value = percent / 100f
        Prefs.activityChangeProbability.save()
    }

    override fun status(): ControlStatus {
        val sleep = SleepTimer.status()
        val current = handler.buildStatusResponse()
        val options = current.options
        val display = WatchDisplay.status()
        val names = WatchDisplay.showsNames()
        val source = Player.playerState.value.activePulseSource
        val generator = Generator.generatorState.value
        return ControlStatus(
            a = ChannelStatus(options.power_a, options.power_a_limit, Prefs.powerStepA.value),
            b = ChannelStatus(options.power_b, options.power_b_limit, Prefs.powerStepB.value),
            muted = options.mute, playing = current.player.playing,
            ready = Player.playerState.value.activePulseSource?.readyToPlay == true,
            autoIncrease = options.auto_increase_power,
            positionSeconds = current.player.position.toDouble(),
            appName = if (names) HowlApp.context.getString(R.string.app_name) else null,
            activityName = if (names && Player.playerState.value.activePulseSource === ActivityHost)
                ActivityHost.currentActivity.value.type.displayName else null,
            capabilities = listOf("adjust", "linked", "mute", "playback", Features.ACTIVITIES,
                Features.TIMER, Features.FILES, Features.SEEK, Features.GENERATOR,
                Features.DISPLAY, Features.ACTIVITY_PROBABILITY, Features.SWAP, Features.TRANSPORT, Features.OUTPUTS),
            source = when (source) { ActivityHost -> "activity"; Generator -> "generator"
                is HWLPulseSource, is FunscriptPulseSource -> "file"; else -> "other" },
            durationSeconds = source?.duration,
            seekable = source?.seekable == true,
            activityId = WatchActivities.id(ActivityHost.currentActivity.value.type),
            generator = GeneratorStatus(generator.channelAInfo.speed, generator.channelBInfo.speed,
                Prefs.generatorAutoChange.value, Generator.SPEED_RANGE.start, Generator.SPEED_RANGE.endInclusive),
            sleep = sleep,
            outputs = WatchOutputs.status(),
            display = display,
            activityProbability = kotlin.math.round(Prefs.activityChangeProbability.value * 100).toInt().coerceIn(0, 100),
            catalogRevision = RecentFiles.changes.value.toLong() * 1_000_000L + WatchDisplay.epoch,
            swapped = options.swap_channels,
            sourceToken = currentFileToken(),
            playbackSpeedPercent = if (currentFileToken() != null) (Prefs.playerPlaybackSpeed.value * 100).toInt() else null,
            playbackRate = Player.playhead.speed.takeIf { it.isFinite() && it >= 0 && Player.playhead.mode == Playhead.Mode.TIME_ACCURATE },
        )
    }

    override fun adjust(channel: Int, direction: Int, linked: Boolean) {
        if (linked) MainOptions.adjustLinkedPower(channel, direction)
        else if (direction > 0) MainOptions.incrementChannelPower(channel)
        else MainOptions.decrementChannelPower(channel)
    }

    override fun mute(value: Boolean) = MainOptions.setGlobalMute(value)
    override fun playback(value: Boolean) {
        if (value) {
            val context = HowlApp.context
            val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            check(canStartWatchPlayback(Build.VERSION.SDK_INT, WatchControl.phoneVisible,
                power.isIgnoringBatteryOptimizations(context.packageName))) {
                "Background playback permission required"
            }
        }
        if (value) Player.startPlayer() else Player.stopPlayer()
    }

    override fun catalog(kind: String, offset: Int): CatalogPage {
        val items = when (kind) {
            "activities" -> WatchActivities.items()
            "files" -> RecentFiles.entries().map { CatalogItem(it.id, "File ${it.number}",
                if (WatchDisplay.showsNames()) it.name else null, it.available) }
            else -> throw IllegalArgumentException()
        }
        return CatalogPage(kind, items.drop(offset))
    }
    override fun selectActivity(id: String) {
        ActivityHost.setCurrentActivity(requireNotNull(WatchActivities.find(id)))
    }
    override fun restartActivity() { ActivityHost.setCurrentActivity(ActivityHost.currentActivity.value.type) }
    override fun sourcePlayback(source: String, playing: Boolean) {
        val pulseSource = when (source) { "activity" -> ActivityHost; "generator" -> Generator
            else -> throw IllegalArgumentException() }
        if (!playing) {
            if (Player.playerState.value.activePulseSource === pulseSource) playback(false)
            return
        }
        // Check the OS gate before touching the currently playing source.
        val context = HowlApp.context
        check(canStartWatchPlayback(Build.VERSION.SDK_INT, WatchControl.phoneVisible,
            context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)))
        check(pulseSource.readyToPlay)
        if (SleepTimer.expireIfDue()) return
        if (Player.playerState.value.activePulseSource !== pulseSource) {
            Player.stopPlayer()
            Player.switchPulseSource(pulseSource)
        }
        try { playback(true) } catch (failure: Exception) {
            if (Player.playerState.value.activePulseSource === pulseSource) Player.stopPlayer()
            throw failure
        }
    }
    override fun sleepTimer(minutes: Int) = SleepTimer.set(minutes)
    override fun loadRecent(id: String) { if (!RecentFiles.load(id)) throw FileAccessRequired() }
    override fun seek(direction: Int) {
        val source = Player.playerState.value.activePulseSource
        require(source?.seekable == true)
        val position = (Player.getCurrentPosition() + direction * 10.0).coerceAtLeast(0.0)
        Player.seek(source.duration?.let { position.coerceAtMost(it) } ?: position)
    }
    override fun randomGenerator() = Generator.randomise()
    override fun automaticGenerator(value: Boolean) {
        Prefs.generatorAutoChange.value = value
        Prefs.generatorAutoChange.save()
    }
    override fun speedGenerator(channel: Int, direction: Int) {
        val selected = Generator.getChannel(channel)
        selected.setSpeed((selected.getInfo().speed + direction * 0.1).coerceIn(Generator.SPEED_RANGE))
        Generator.updateInfo()
    }
}

/** Play services authenticates the matching application ID and signing certificate. */
class WatchControlService : WearableListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != ControlProtocol.REQUEST_PATH || event.data.size > ControlProtocol.MAX_BYTES) return
        val request = runCatching {
            ControlProtocol.json.decodeFromString<ControlRequest>(event.data.decodeToString())
        }.getOrNull() ?: return
        scope.launch {
            // All commands and acknowledgements are ordered on the same application thread.
            val response = WatchControl.engine.handle(event.sourceNodeId, request)
            val payload = withContext(Dispatchers.Default) {
                ControlProtocol.json.encodeToString(response).encodeToByteArray()
            }
            Wearable.getMessageClient(this@WatchControlService).sendMessage(
                event.sourceNodeId, ControlProtocol.RESPONSE_PATH, payload,
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
