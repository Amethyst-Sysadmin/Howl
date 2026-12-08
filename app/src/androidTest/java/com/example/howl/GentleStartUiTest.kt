package com.example.howl

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.howl.ui.theme.AppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class GentleStartUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun powerSettingDefaultsOnAndSavesDisabledChoice() {
        assertTrue(Prefs.powerGentleStart.default)
        compose.runOnIdle { Prefs.powerGentleStart.value = true }
        val model = SettingsViewModel()
        compose.setContent { AppTheme { PowerSettingsPanel(model) } }
        compose.waitUntil(10_000) {
            runCatching { compose.onAllNodesWithText("Gentle start").fetchSemanticsNodes().isNotEmpty() }
                .getOrDefault(false)
        }
        compose.onNodeWithText("Gentle start").assertIsDisplayed()
        val toggle = compose.onAllNodes(isToggleable()).onFirst()
        toggle.assertIsOn().performClick().assertIsOff()
        compose.runOnIdle { assertFalse(Prefs.powerGentleStart.value) }
        val deadline = System.currentTimeMillis() + 5_000
        var stored: String? = null
        while (System.currentTimeMillis() < deadline) {
            stored = runBlocking { Prefs.database!!.preferencesDao().getAll() }
                .find { it.name == "power_gentle_start" }?.value
            if (stored == "false") break
            Thread.sleep(50)
        }
        assertEquals("Choice is saved for the next app load", "false", stored)
        toggle.performClick().assertIsOn()
    }
}
