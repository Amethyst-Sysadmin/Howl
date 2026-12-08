package dev.control.watch

import android.content.Context
import android.annotation.SuppressLint
import dev.control.contract.ProgressMode

/** Only local choices. Remote playback/mute/automatic settings must always come from the phone. */
class WatchPreferences(context: Context) {
    private val store = context.getSharedPreferences("watch_preferences", Context.MODE_PRIVATE)
    fun linked(phone: String) = store.getBoolean("linked_$phone", false)
    @SuppressLint("ApplySharedPref", "UseKtx") // Memory updates immediately; persist without blocking watch gestures.
    fun setLinked(phone: String, value: Boolean) {
        store.edit().putBoolean("linked_$phone", value).apply()
    }
    fun progressMode() = runCatching {
        ProgressMode.valueOf(store.getString("progress_mode", ProgressMode.ELAPSED.name)!!)
    }.getOrDefault(ProgressMode.ELAPSED)
    @SuppressLint("ApplySharedPref", "UseKtx")
    fun setProgressMode(mode: ProgressMode) { store.edit().putString("progress_mode", mode.name).apply() }
}
