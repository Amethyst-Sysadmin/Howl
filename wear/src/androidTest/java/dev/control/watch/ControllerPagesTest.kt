package dev.control.watch

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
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
    private val pageVisits = mutableListOf<Int>()
    private val swaps = mutableListOf<Boolean?>()
    private val outputChanges = mutableListOf<Pair<String, Boolean>>()
    private val timerDurations = mutableListOf<Int>()
    private var changeFreshness: (Boolean) -> Unit = {}
    private var changeAppearance: (Boolean) -> Unit = {}
    private val status = ControlStatus(ChannelStatus(200, 200, 1), ChannelStatus(30, 80, 1),
        muted = true, playing = true, ready = true, source = "activity", seekable = true,
        activityId = "opaque", sleep = SleepStatus(), generator = GeneratorStatus(0.5, 1.0, true),
        capabilities = listOf("adjust", "linked", "mute", "playback", Features.ACTIVITIES,
            Features.TIMER, Features.FILES, Features.SEEK, Features.GENERATOR, Features.DISPLAY,
            Features.ACTIVITY_PROBABILITY, Features.SWAP), activityProbability = 50,
        display = DisplayStatus(temporaryAvailable = true), swapped = false)
    private fun render(value: ControlStatus = status, fresh: Boolean = true, large: Boolean = false, catalogueSize: Int = 1) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, if (large) 1.3f else 1f)) {
                MaterialTheme {
                    val live = remember { mutableStateOf(value) }
                    val feedbackFresh = remember { mutableStateOf(fresh) }
                    val appearance = remember { mutableStateOf(true) }
                    changeFreshness = { feedbackFresh.value = it }
                    changeAppearance = { appearance.value = it }
                    val progressMode = remember { mutableStateOf(ProgressMode.ELAPSED) }
                    ControllerPages(WatchUiState(live.value, true, feedbackFresh.value, linked = true,
                        message = if (feedbackFresh.value) "Connected" else "Updating",
                        catalogs = mapOf("activities" to CatalogPage("activities", (1..catalogueSize).map {
                            CatalogItem(if (it == 1) "opaque" else "opaque-$it", "Activity $it",
                                if (live.value.display?.mode != DisplayMode.DISCREET) "Pattern $it" else null) }),
                            "files" to CatalogPage("files", listOf(CatalogItem("file", "File 1")))), progressMode = progressMode.value,
                        namesVisible = fresh, presentationConnected = appearance.value),
                        { _, _ -> commands += Command.ADJUST }, {}, { commands += Command.MUTE },
                        { commands += Command.PLAYBACK }, { commands += Command.PLAYBACK }, { pageVisits += it }, { _, _ -> },
                        { command, _, item, newValue, _, _, minutes ->
                            commands += command
                            if (command == Command.SLEEP_TIMER) timerDurations += minutes
                            if (command == Command.SWAP_CHANNELS) {
                                swaps += newValue
                                live.value = live.value.copy(swapped = newValue)
                            }
                            if (command == Command.OUTPUT_CONNECTION) {
                                outputChanges += item to requireNotNull(newValue)
                                live.value = live.value.copy(outputs = live.value.outputs.map {
                                    if (it.id == item) it.copy(state = if (newValue) "connected" else "disconnected") else it
                                })
                            }
                        },
                        { command, percent, mode ->
                            commands += command
                            live.value = if (mode != null) live.value.copy(display = DisplayStatus(mode, true))
                                else live.value.copy(activityProbability = percent)
                        }, { commands += Command.CLOSE }, { progressMode.value = progressMode.value.next() },
                        { _, _ -> commands += Command.SEEK_POSITION })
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
        for (page in listOf("Power", "Activity", "Player", "Generator", "Sleep timer")) {
            compose.onNodeWithText("$page  ${listOf("Power", "Activity", "Player", "Generator", "Sleep timer").indexOf(page) + 1}/5").assertIsDisplayed()
            compose.onNodeWithContentDescription("Stop").assertIsDisplayed()
            compose.onNodeWithContentDescription("Unmute").assertIsDisplayed()
            compose.onNodeWithContentDescription("Swap channels").assertIsDisplayed().assertIsEnabled()
            if (page != "Sleep timer") next()
        }
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
        compose.runOnIdle { assertEquals(listOf(0, 1, 3, 4, 2), pageVisits.filter { it >= 0 }.distinct()) }
        screenshot("pages-sleep-last.png")
    }
    @Test fun activitySelectionAndRestartAreExplicit() {
        render(); next()
        compose.onNodeWithText("✓ Activity 1").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Restart activity").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.SELECT_ACTIVITY, Command.RESTART_ACTIVITY), commands) }
    }
    @Test fun lastTimerPageShowsPhoneOwnedFadeState() {
        render(value = status.copy(sleep = SleepStatus(remainingSeconds = 5, fading = true)))
        repeat(4) { next() }
        compose.onNodeWithText("Sleep timer  5/5").assertIsDisplayed()
        compose.onNodeWithText("Fading 0:05").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sleep timer active").assertIsDisplayed()
        compose.onNodeWithContentDescription("Stop").assertIsDisplayed()
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
    }
    @Test fun timerPresetDoesNotStartUntilExplicitlyRequested() {
        render(); repeat(4) { next() }
        compose.onNodeWithText("15 min").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
        compose.onNodeWithText("Start timer").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.SLEEP_TIMER), commands) }
        screenshot("pages-sleep-timer.png")
    }
    @Test fun allLongPresetsSelectLocallyAndOnlyStartSendsTheChosenDuration() {
        render(); repeat(4) { next() }
        compose.runOnIdle { changeFreshness(false) }
        for (minutes in listOf(90, 120, 180, 240, 300)) {
            compose.onNodeWithText("$minutes min").performScrollTo().assertIsEnabled().performClick()
            compose.onNodeWithText("$minutes minutes").assertExists()
            compose.runOnIdle { assertTrue(commands.isEmpty()) }
        }
        compose.onNodeWithText("Start timer").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { changeFreshness(true) }
        compose.onNodeWithText("Start timer").performClick()
        compose.runOnIdle { assertEquals(listOf(300), timerDurations); assertEquals(listOf(Command.SLEEP_TIMER), commands) }
    }
    @Test fun refreshDoesNotBlinkConfirmedButtonsButStillRejectsUnsafeTaps() {
        render(value = status.copy(swapped = true))
        val button = compose.onNodeWithContentDescription("Swap channels")
        val before = button.captureToImage().asAndroidBitmap()
        val plusBefore = compose.onNodeWithContentDescription("Increase A").captureToImage().asAndroidBitmap()
        repeat(3) {
            compose.runOnIdle { changeFreshness(false) }
            compose.mainClock.advanceTimeBy(1_000)
            button.assertIsNotEnabled()
            assertTrue("Confirmed swap paint stays steady", before.sameAs(button.captureToImage().asAndroidBitmap()))
            assertTrue("Power paint stays steady", plusBefore.sameAs(compose.onNodeWithContentDescription("Increase A").captureToImage().asAndroidBitmap()))
            button.performTouchInput { click() }
            compose.runOnIdle { assertTrue(commands.isEmpty()); changeFreshness(true) }
            compose.mainClock.advanceTimeBy(1_000)
            button.assertIsEnabled()
        }
    }
    @Test fun prolongedLossUsesADisabledAppearanceWhileKeepingStopAvailable() {
        render(value = status.copy(swapped = true))
        val button = compose.onNodeWithContentDescription("Swap channels")
        val before = button.captureToImage().asAndroidBitmap()
        compose.runOnIdle { changeFreshness(false); changeAppearance(false) }
        compose.mainClock.advanceTimeBy(1_000)
        button.assertIsNotEnabled()
        assertFalse(before.sameAs(button.captureToImage().asAndroidBitmap()))
        compose.onNodeWithContentDescription("Stop").assertIsEnabled()
    }
    @Test fun recentFileSelectionNeverSendsPlay() {
        render(); repeat(2) { next() }
        compose.onNodeWithText("File 1").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.LOAD_FILE), commands) }
    }
    @Test fun generatorControlsUseExplicitCommandsAndPhoneToggleState() {
        render(); repeat(3) { next() }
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
        compose.onNodeWithContentDescription("Unmute").assertIsDisplayed()
        val bounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        for (label in listOf("200", "30", "Power  1/5")) {
            val text = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            for (corner in listOf(text.topLeft, text.topRight, text.bottomLeft, text.bottomRight)) {
                assertTrue("$label must fit inside the round display: $text", hypot((corner.x-bounds.center.x).toDouble(),
                    (corner.y-bounds.center.y).toDouble()) <= bounds.width / 2)
            }
        }
        for (tag in listOf("footer-muted-icon", "footer-swap-icon", "footer-stop-icon")) {
            val icon = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            for (corner in listOf(icon.topLeft, icon.topRight, icon.bottomLeft, icon.bottomRight)) {
                assertTrue("$tag fits within the round display: $icon, viewport $bounds", hypot((corner.x-bounds.center.x).toDouble(),
                    (corner.y-bounds.center.y).toDouble()) <= bounds.width / 2)
            }
        }
        for (label in listOf("Increase A", "Decrease A", "Increase B", "Decrease B", "Unlink channels", "Unmute", "Swap channels", "Stop")) {
            val target = compose.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot
            assertTrue("$label retains a 48dp target: $target", target.width >= 96 && target.height >= 96)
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
    @Test fun middleSwipesWrapBothDirectionsWithoutCommands() {
        render()
        compose.onNodeWithTag("pages").performTouchInput {
            swipe(Offset(width * .2f, centerY), Offset(width * .98f, centerY))
        }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue("Middle swipe must not dismiss: $commands", commands.isEmpty()) }
        compose.onNodeWithText("Sleep timer  5/5").assertIsDisplayed()
        next()
        compose.onNodeWithText("Power  1/5").assertIsDisplayed()
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
    }
    @Test fun leftEdgeSwipeDismissesInsteadOfWrapping() {
        render()
        compose.onNodeWithTag("pages").performTouchInput {
            swipe(Offset(width * .01f, centerY), Offset(width * .95f, centerY))
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf(Command.CLOSE), commands) }
    }
    @Test fun probabilityUsesHundredthsAndDoesNotSendPlayback() {
        render(); next()
        compose.onNodeWithContentDescription("Increase random change probability").performScrollTo().performClick()
        compose.onNodeWithText("0.51").assertIsDisplayed()
        compose.onNodeWithContentDescription("Decrease random change probability").performClick()
        compose.onNodeWithText("0.50").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(Command.ACTIVITY_PROBABILITY, Command.ACTIVITY_PROBABILITY), commands) }
    }
    @Test fun discreetFooterCyclesConfirmedStatesAndListHasNoBatchButtons() {
        render(); next()
        compose.onNodeWithText("More").assertDoesNotExist()
        compose.onNodeWithText("Refresh list").assertDoesNotExist()
        compose.onNodeWithContentDescription("Discreet, names hidden. Show names temporarily").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Names temporarily shown. Always show names").performClick()
        compose.onNodeWithText("Always Show 🔒").assertIsDisplayed()
        compose.onNodeWithContentDescription("Always Show, locked. Hide names").performClick()
        compose.runOnIdle { assertEquals(List(3) { Command.DISPLAY_MODE }, commands) }
        screenshot("pages-discreet.png")
    }
    @Test fun largerSleepHeadingFitsSmallRoundDisplayAtLargeText() {
        render(large = true); repeat(4) { next() }
        compose.onNodeWithText("Stop in:").assertIsDisplayed()
        compose.onNodeWithContentDescription("Stop").assertIsDisplayed()
        compose.onNodeWithContentDescription("Unmute").assertIsDisplayed()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val text = compose.onNodeWithText("Sleep timer  5/5", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        for (corner in listOf(text.topLeft, text.topRight, text.bottomLeft, text.bottomRight)) {
            assertTrue("Larger sleep heading fits the round display", hypot((corner.x-root.center.x).toDouble(),
                (corner.y-root.center.y).toDouble()) <= root.width / 2)
        }
        screenshot("pages-sleep-large.png")
    }
    @Test fun swapIsExplicitAndMirrorsPhoneStateWithoutPlaybackCommands() {
        render()
        compose.onNodeWithContentDescription("Swap channels").performClick()
        compose.onNodeWithContentDescription("Swap channels").assert(SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Swapped"))
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("Swap channels").performClick()
        compose.runOnIdle {
            assertEquals(listOf(true, false), swaps)
            assertEquals(listOf(Command.SWAP_CHANNELS, Command.SWAP_CHANNELS), commands)
        }
        compose.onNodeWithText("200").assertIsDisplayed()
        compose.onNodeWithText("30").assertIsDisplayed()
    }
    @Test fun progressTapCyclesElapsedRemainingAndBothPercentagesWithoutCommands() {
        render(value = status.copy(positionSeconds = 25.0, durationSeconds = 100.0, source = "file", playing = false))
        repeat(2) { next() }
        compose.onNodeWithText("0:25").assertIsDisplayed()
        compose.onNodeWithText("Elapsed").performClick()
        compose.onNodeWithText("1:15").assertIsDisplayed()
        compose.onNodeWithText("Remaining").performClick()
        compose.onNodeWithText("25% played").assertIsDisplayed()
        compose.onNodeWithText("75% left").assertIsDisplayed()
        screenshot("pages-progress.png")
        compose.onNodeWithText("25% played").performClick()
        compose.onNodeWithText("Elapsed").assertIsDisplayed()
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
    }
    @Test fun unknownLengthDoesNotInventAProgressPercentage() {
        render(value = status.copy(durationSeconds = null, positionSeconds = 25.0))
        repeat(2) { next() }
        compose.onNodeWithText("Elapsed").performClick()
        compose.onNodeWithText("Unknown length").assertIsDisplayed().performClick()
        compose.onNodeWithText("Unknown length").assertIsDisplayed()
        compose.onNodeWithText("100% played").assertDoesNotExist()
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
    }
    @Test fun progressChoicePersistsWhenWatchPreferencesAreReopened() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        WatchPreferences(context).setProgressMode(ProgressMode.REMAINING)
        assertEquals(ProgressMode.REMAINING, WatchPreferences(context).progressMode())
        WatchPreferences(context).setProgressMode(ProgressMode.PERCENT)
        assertEquals(ProgressMode.PERCENT, WatchPreferences(context).progressMode())
        WatchPreferences(context).setProgressMode(ProgressMode.ELAPSED)
    }
    @Test fun largeProgressViewsRemainReadableOnSmallRoundDisplay() {
        render(value = status.copy(positionSeconds = 7446.0, durationSeconds = 7446.0, source = "file", playing = false), large = true)
        repeat(2) { next() }
        compose.onNodeWithText("2:04:06").performClick()
        compose.onNodeWithText("0:00").assertIsDisplayed().performClick()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText("100% played", useUnmergedTree = true).performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
        compose.runOnIdle {
            assertTrue(layouts.isNotEmpty())
            assertTrue("Full progress value must remain readable at 1.3x fonts", layouts.none { it.hasVisualOverflow || it.isLineEllipsized(0) })
        }
        compose.onNodeWithText("0% left").assertIsDisplayed()
        compose.onNodeWithContentDescription("Stop").assertIsDisplayed()
        screenshot("pages-progress-large.png")
    }
    @Test fun transportControlsAreCapabilityGatedAndSpeedDoesNotStartPlayback() {
        render(value = status.copy(source = "file", seekable = true, durationSeconds = 100.0,
            sourceToken = "fixture-token", playbackSpeedPercent = 100,
            capabilities = status.capabilities + Features.TRANSPORT))
        compose.onNodeWithText("Auto increase: Off").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.AUTO_INCREASE), commands.toList()); commands.clear() }
        repeat(2) { next() }
        compose.onNodeWithTag("playback-seek").assertIsEnabled()
        compose.onNodeWithContentDescription("Faster playback").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(Command.PLAYBACK_SPEED), commands.toList()) }
        compose.onNodeWithContentDescription("Stop").assertIsDisplayed()
        screenshot("pages-transport.png")
    }
    @Test fun seekSendsOneCommandOnlyOnRelease() {
        render(value = status.copy(source = "file", seekable = true, durationSeconds = 100.0,
            sourceToken = "fixture-token", playbackSpeedPercent = 100,
            capabilities = status.capabilities + Features.TRANSPORT))
        repeat(2) { next() }
        compose.onNodeWithTag("playback-seek").performTouchInput {
            down(Offset(width * .2f, height / 2f))
            moveTo(Offset(width * .65f, height / 2f))
        }
        compose.runOnIdle { assertTrue(commands.isEmpty()) }
        compose.onNodeWithTag("playback-seek").performTouchInput { up() }
        compose.runOnIdle { assertEquals(listOf(Command.SEEK_POSITION), commands.toList()) }
    }
    @Test fun oldPhoneDisablesNewTransportControls() {
        render()
        compose.onNodeWithText("Auto increase: Off").assertIsNotEnabled()
        repeat(2) { next() }
        compose.onNodeWithTag("playback-seek").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Faster playback").performScrollTo().assertIsNotEnabled()
    }
    @Test fun discreetFooterRetainsItsPositionThroughModeChangesBackgroundUpdatesAndPageReturn() {
        render(catalogueSize = 20); next()
        val hidden = "Discreet, names hidden. Show names temporarily"
        val temporary = "Names temporarily shown. Always show names"
        val always = "Always Show, locked. Hide names"
        val footer = compose.onNodeWithContentDescription(hidden).performScrollTo()
        val top = footer.fetchSemanticsNode().boundsInRoot.top
        footer.performClick()
        compose.onNodeWithContentDescription(temporary).assertIsDisplayed()
        compose.runOnIdle { changeFreshness(false) }
        compose.onNodeWithText("Pattern 20").assertExists()
        compose.onNodeWithText("Activity 20").assertDoesNotExist()
        assertEquals(top, compose.onNodeWithContentDescription(temporary).fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.runOnIdle { changeFreshness(true) }
        compose.onNodeWithContentDescription(temporary).performClick()
        compose.onNodeWithContentDescription(always).assertIsDisplayed()
        next()
        compose.onNodeWithTag("pages").performTouchInput { swipeRight(startX = width * .2f) }
        compose.waitForIdle()
        compose.onNodeWithText("Activity  2/5").assertIsDisplayed()
        compose.onNodeWithContentDescription(always).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(hidden).assertIsDisplayed()
        assertEquals(top, compose.onNodeWithContentDescription(hidden).fetchSemanticsNode().boundsInRoot.top, 1f)
        screenshot("pages-discreet-stable.png")
    }
    @Test fun backgroundRefreshKeepsPageTitleAndBrowsingWhileUnsafeActionsWait() {
        render()
        compose.runOnIdle { changeFreshness(false) }
        compose.onNodeWithText("Power  1/5").assertIsDisplayed()
        compose.onNodeWithContentDescription("Increase A").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Stop").assertIsEnabled()
        next()
        compose.onNodeWithText("Activity  2/5").assertIsDisplayed()
        compose.onNodeWithText("✓ Activity 1").assertExists()
    }
    @Test fun outputButtonsTargetTheChosenConfiguredDeviceWithoutStartingPlayback() {
        render(value = status.copy(capabilities = status.capabilities + Features.OUTPUTS,
            outputs = listOf(OutputConnectionStatus("first", "Device 1", "disconnected", true),
                OutputConnectionStatus("second", "Device 2", "disconnected", true))))
        compose.onAllNodesWithText("Connect").onLast().performScrollTo().performClick()
        compose.onNodeWithText("Disconnect").performClick()
        compose.runOnIdle {
            assertEquals(listOf("second" to true, "second" to false), outputChanges)
            assertEquals(listOf(Command.OUTPUT_CONNECTION, Command.OUTPUT_CONNECTION), commands)
        }
        screenshot("pages-output-connection.png")
    }
    @Test fun deviceDisconnectRemainsAvailableWithOldFeedback() {
        render(fresh = false, value = status.copy(capabilities = status.capabilities + Features.OUTPUTS,
            outputs = listOf(OutputConnectionStatus("first", "Device 1", "connected"))))
        compose.onNodeWithText("Disconnect").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("first" to false), outputChanges) }
    }
    private fun screenshot(name: String) {
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        // Capture the composed scene after pager/ripple animation, including round-screen insets.
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)!!
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
