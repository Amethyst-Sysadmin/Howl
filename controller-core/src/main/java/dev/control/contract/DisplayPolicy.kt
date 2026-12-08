package dev.control.contract

/** Phone-owned persistent policy plus a nonpersistent, short-lived visible-watch-page lease. */
class DisplayPolicy(private val clock: () -> Long, saved: DisplayMode = DisplayMode.DISCREET,
                    private val save: (DisplayMode) -> Unit = {}) {
    private var persistent = if (saved == DisplayMode.ALWAYS) saved else DisplayMode.DISCREET
    private var temporary = false
    private var view = ""
    private var until = 0L
    var revision = 0L; private set
    private fun expire() {
        if (until != 0L && clock() >= until) close()
    }
    fun enter(id: String, page: Int) {
        expire()
        if (page !in 0..4 || id.isEmpty()) { close(); return }
        if (view != id) {
            if (temporary) { temporary = false; revision++ }
            view = id
        }
        until = clock() + ControlProtocol.DISPLAY_LEASE_MS
    }
    fun close() {
        if (temporary) { temporary = false; revision++ }
        view = ""
        until = 0L
    }
    fun status(): DisplayStatus {
        expire()
        return DisplayStatus(if (temporary) DisplayMode.TEMPORARY else persistent, view.isNotEmpty())
    }
    fun showsNames(): Boolean = status().let { it.temporaryAvailable && it.mode != DisplayMode.DISCREET }
    fun set(mode: DisplayMode) {
        val current = status()
        require(mode != DisplayMode.TEMPORARY || current.temporaryAvailable)
        if (mode == current.mode) return
        temporary = mode == DisplayMode.TEMPORARY
        persistent = if (mode == DisplayMode.ALWAYS) DisplayMode.ALWAYS else DisplayMode.DISCREET
        save(persistent)
        revision++
    }
}
