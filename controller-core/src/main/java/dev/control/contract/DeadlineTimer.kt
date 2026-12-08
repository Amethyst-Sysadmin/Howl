package dev.control.contract

/** A phone-owned elapsed-time deadline. Storage and stop side effects belong to the host. */
class DeadlineTimer(private val clock: () -> Long, selected: Int = 30, deadline: Long? = null) {
    companion object {
        fun restoredDeadline(deadline: Long, savedBoot: Int, currentBoot: Int): Long? =
            deadline.takeIf { it > 0L && currentBoot >= 0 && currentBoot == savedBoot }
    }
    var selectedMinutes = selected.coerceIn(1, 300); private set
    var deadlineMillis = deadline; private set
    var expired = false; private set

    fun arm(minutes: Int) {
        require(minutes in 1..300)
        selectedMinutes = minutes
        deadlineMillis = clock() + minutes * 60_000L
        expired = false
    }
    fun cancel() { deadlineMillis = null; expired = false }
    /** True only once per expiry. Call before output and before starting/resuming playback. */
    fun expire(): Boolean {
        if (deadlineMillis?.let { clock() >= it } != true) return false
        deadlineMillis = null
        expired = true
        return true
    }
    fun status() = SleepStatus(selectedMinutes,
        deadlineMillis?.let { ((it - clock()).coerceAtLeast(0L) + 999L) / 1000L }, expired, deadlineMillis != null && sleepFadeGain(deadlineMillis, clock()) < 1f)
}
