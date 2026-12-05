package dev.control.watch

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.MaterialTheme
import dev.control.contract.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.hypot

class ControllerPagesTest {
    @get:Rule val compose = createComposeRule()
    private val commands = mutableListOf<Command>()
    private val status = ControlStatus(ChannelStatus(200, 200, 1), ChannelStatus(30, 80, 1),
        muted = true, playing = true, ready = true, source = "activity", seekable = true,
        activityId = "opaque", sleep = SleepStatus(), generator = GeneratorStatus(0.5, 1.0, true),
        capabilities = listOf("adjust", "linked", "mute", "playback", Features.ACTIVITIES,
            Features.TIMER, Features.FILES, Features.SEEK, Features.GENERATOR))
    private fun render(value: ControlStatus = status, fresh: Boolean = true, large: Boolean = false) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (large) 1.3f else 1f)) {
                MaterialTheme {
                    ControllerPages(WatchUiState(value, true, fresh, linked = true, message = "Connected",
                        catalogs = mapOf("activities" to CatalogPage("activities", listOf(CatalogItem("opaque", "Activity 1"))),
                            "files" to CatalogPage("files", listOf(CatalogItem("file", "File 1"))))),
                        { _, _ -> commands += Command.ADJUST }, {}, { commands += Command.MUTE },
                        { commands += Command.PLAYBACK }, { commands += Command.PLAYBACK }, {}, { _, _ -> },
                        { command, _, _, _, _, _, _ -> commands += command })
                }
            }
        }
    }
    private fun next() {
        compose.onNodeWithTag("pages").performTouchInput { swipeLeft() }
        compose.waitForIdle()
    }
    @Test fun allFivePagesBrowseWithoutMutationsAndKeepSafetyControls() {
        render()
        for (page in listOf("Power", "Activity", "Sleep timer", "Player", "Generator")) {
            compose.onNodeWithText("$page  ${listOf("Power", "Activity", "Sleep timer", "Player", "Generator").indexOf(page) + 1}/5").assertIsDisplayed()
            compose.onNodeWithText("Stop").assertIsDisplayed()
            compose.onNodeWithText("Unmute").assertIsDisplayed()
            if (page != "Generator") next()
        }
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
        screenshot("pages-generator.png")
    }
    @Test fun activitySelectionAndRestartAreExplicit() {
        render(); next()
        compose.onNodeWithText("✓ Activity 1").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Restart activity").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.SELECT_ACTIVITY, Command.RESTART_ACTIVITY), commands) }
    }
    @Test fun timerPresetDoesNotStartUntilExplicitlyRequested() {
        render(); next(); next()
        compose.onNodeWithText("15 min").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
        compose.onNodeWithText("Start timer").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.SLEEP_TIMER), commands) }
        screenshot("pages-sleep-timer.png")
    }
    @Test fun recentFileSelectionNeverSendsPlay() {
        render(); repeat(3) { next() }
        compose.onNodeWithText("File 1").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.LOAD_FILE), commands) }
    }
    @Test fun generatorControlsUseExplicitCommandsAndPhoneToggleState() {
        render(); repeat(4) { next() }
        compose.onNodeWithText("Play").assertIsDisplayed().performClick()
        compose.onNodeWithText("Auto change: On").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Increase speed B").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.SOURCE_PLAYBACK, Command.GENERATOR_AUTO, Command.GENERATOR_SPEED), commands) }
    }
    @Test fun oldPhoneKeepsPowerButExplainsUnsupportedPages() {
        render(value = status.copy(capabilities = listOf("adjust", "linked", "mute", "playback")))
        next()
        compose.onNode(hasText("Update phone app for this page") and hasAnyAncestor(hasTestTag("page-1"))).assertIsDisplayed()
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
    }
    @Test fun actualPowerPageFitsLargeTextAndRetainsLinkedState() {
        render(large = true)
        compose.onNodeWithText("200").assertIsDisplayed()
        compose.onNodeWithContentDescription("Unlink channels").assertIsDisplayed()
        compose.onNodeWithText("Unmute").assertIsDisplayed()
        val bounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        for (label in listOf("200", "30", "Power  1/5", "Unmute", "Stop")) {
            val text = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            for (corner in listOf(text.topLeft, text.topRight, text.bottomLeft, text.bottomRight)) {
                assertTrue("$label must fit inside the round display: $text", hypot((corner.x-bounds.center.x).toDouble(),
                    (corner.y-bounds.center.y).toDouble()) <= bounds.width / 2)
            }
        }
        for (label in listOf("Increase A", "Decrease A", "Increase B", "Decrease B", "Unlink channels")) {
            val target = compose.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot
            assertTrue("$label retains a 48dp target", target.width >= 96 && target.height >= 96)
        }
        screenshot("pages-power-large.png")
    }
    @Test fun savedLinkIsScopedToPhoneAndSurvivesStoreRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val first = WatchPreferences(context)
        first.setLinked("test-phone-a", true)
        first.setLinked("test-phone-b", false)
        val reopened = WatchPreferences(context)
        assertTrue(reopened.linked("test-phone-a"))
        assertFalse(reopened.linked("test-phone-b"))
        assertFalse(reopened.linked("test-new-phone"))
        first.setLinked("test-phone-a", false)
    }
    @Test fun optionalAppNameReplacesOnlyThePowerHeading() {
        render(value = status.copy(appName = "Example"))
        compose.onNodeWithText("Example  1/5").assertIsDisplayed()
        next()
        compose.onNodeWithText("Activity  2/5").assertIsDisplayed()
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
    }
    private fun screenshot(name: String) {
        compose.waitForIdle()
        val bitmap = compose.onNodeWithTag("pages").captureToImage().asAndroidBitmap()
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)!!
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
