package dev.control.watch

import android.content.Context
import android.annotation.SuppressLint

/** Only local choices. Remote playback/mute/automatic settings must always come from the phone. */
class WatchPreferences(context: Context) {
    private val store = context.getSharedPreferences("watch_preferences", Context.MODE_PRIVATE)
    fun linked(phone: String) = store.getBoolean("linked_$phone", false)
    @SuppressLint("ApplySharedPref", "UseKtx") // One small durable choice, including immediate process exit.
    fun setLinked(phone: String, value: Boolean) {
        store.edit().putBoolean("linked_$phone", value).commit()
    }
}
