package com.example.howl

import org.junit.Assert.*
import org.junit.Test

class WatchPlaybackPolicyTest {
    @Test fun foregroundPlaybackNeedsNoBatteryExemption() {
        assertTrue(canStartWatchPlayback(37, true, false))
    }
    @Test fun exemptBackgroundPlaybackIsAllowed() {
        assertTrue(canStartWatchPlayback(37, false, true))
    }
    @Test fun restrictedBackgroundPlaybackIsRejected() {
        assertFalse(canStartWatchPlayback(31, false, false))
        assertFalse(canStartWatchPlayback(37, false, false))
    }
    @Test fun olderAndroidDoesNotNeedTheNewExemption() {
        assertTrue(canStartWatchPlayback(30, false, false))
    }
}
