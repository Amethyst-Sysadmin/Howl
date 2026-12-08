package com.example.howl

// Android 12+ blocks background service starts unless an exemption applies. Do not report Play
// as successful when the existing playback service would immediately be denied promotion.
internal fun canStartWatchPlayback(sdk: Int, phoneVisible: Boolean, batteryExempt: Boolean): Boolean =
    sdk < 31 || phoneVisible || batteryExempt
