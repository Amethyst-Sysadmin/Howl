package dev.control.contract

import org.junit.Assert.*
import org.junit.Test

class DeadlineTimerTest {
    private var now = 100L
    @Test fun startsOffWithoutChangingPlaybackAndUsesElapsedTime() {
        val timer = DeadlineTimer({ now })
        assertNull(timer.status().remainingSeconds)
        timer.arm(1)
        now += 15_000
        assertEquals(45L, timer.status().remainingSeconds)
        now += 45_000
        assertTrue(timer.expire())
        assertFalse(timer.expire())
        assertTrue(timer.status().expired)
    }
    @Test fun restoreRetainsDeadlineRatherThanRestartingDuration() {
        val timer = DeadlineTimer({ now })
        timer.arm(30)
        val deadline = timer.deadlineMillis
        now += 600_000
        val restored = DeadlineTimer({ now }, timer.selectedMinutes, deadline)
        assertEquals(1200L, restored.status().remainingSeconds)
    }
    @Test fun replacingAndCancellingAreExplicit() {
        val timer = DeadlineTimer({ now })
        timer.arm(15)
        now += 1000
        timer.arm(60)
        assertEquals(3600L, timer.status().remainingSeconds)
        timer.cancel()
        now += 4_000_000
        assertFalse(timer.expire())
        assertEquals(60, timer.selectedMinutes)
    }
    @Test fun rebootOrUnknownBootNeverRestoresAnOldDeadline() {
        assertEquals(12_000L, DeadlineTimer.restoredDeadline(12_000, 3, 3))
        assertNull(DeadlineTimer.restoredDeadline(12_000, 3, 4))
        assertNull(DeadlineTimer.restoredDeadline(12_000, -1, -1))
        assertNull(DeadlineTimer.restoredDeadline(0, 3, 3))
    }
    @Test fun rangeRejectsZeroNegativeAndOverFiveHours() {
        val timer = DeadlineTimer({ now })
        for (minutes in listOf(-1, 0, 301, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { timer.arm(minutes) }
        }
        timer.arm(300)
        assertEquals(18_000L, timer.status().remainingSeconds)
    }
}
