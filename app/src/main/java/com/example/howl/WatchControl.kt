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

object HowlControlHost : ControlHost {
    private val handler = RequestHandler()

    override fun status(): ControlStatus {
        val current = handler.buildStatusResponse()
        val options = current.options
        val names = Prefs.watchShowNames.value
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
            Wearable.getMessageClient(this@WatchControlService).sendMessage(
                event.sourceNodeId, ControlProtocol.RESPONSE_PATH,
                ControlProtocol.json.encodeToString(response).encodeToByteArray(),
            )
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
