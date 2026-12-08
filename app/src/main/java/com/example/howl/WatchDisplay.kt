package com.example.howl

import android.os.SystemClock
import dev.control.contract.DisplayMode
import dev.control.contract.DisplayPolicy

/** This policy governs watch labels, never the phone's own activity/file titles. */
object WatchDisplay {
    private val policy by lazy {
        // Deliberately do not migrate the legacy name switches into permanent disclosure.
        val saved = ControllerLocal.store.getString("display_mode", "DISCREET")
        DisplayPolicy(SystemClock::elapsedRealtime,
            if (saved == "ALWAYS") DisplayMode.ALWAYS else DisplayMode.DISCREET) { mode ->
            ControllerLocal.store.edit().putString("display_mode", mode.name).commit()
        }
    }
    val epoch get() = policy.revision
    fun status() = policy.status()
    fun showsNames() = Prefs.watchControl.value && policy.showsNames()
    fun view(id: String, page: Int) = policy.enter(id, page)
    fun close() = policy.close()
    fun set(mode: DisplayMode) = policy.set(mode)
}
