package com.example.howl

import android.os.SystemClock
import dev.control.contract.StartFade

/** Phone-owned output envelope, shared by every playback source and remote. */
object GentleStart {
    private val fade = StartFade(SystemClock::elapsedRealtime)

    @Synchronized fun begin() {
        val state = MainOptions.state.value
        fade.arm(Prefs.powerGentleStart.value, state.channelAPower, state.channelBPower)
    }

    @Synchronized fun outputGain(muted: Boolean): Float = fade.gain(muted)
}
