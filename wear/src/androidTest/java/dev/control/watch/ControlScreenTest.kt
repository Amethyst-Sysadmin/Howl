package dev.control.watch

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.MaterialTheme
import dev.control.contract.ChannelStatus
import dev.control.contract.ControlStatus
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.hypot

class ControlScreenTest {
    @get:Rule val compose = createComposeRule()
    private val status = ControlStatus(ChannelStatus(20,70,2), ChannelStatus(30,80,5),
        muted = false, playing = true, ready = true)
    private fun render(state: WatchUiState, fontScale: Float = 1f,
                       adjust: (Int,Int) -> Unit = { _,_ -> }, link: () -> Unit = {},
                       mute: () -> Unit = {}, playback: () -> Unit = {}) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,fontScale)) {
                Box(Modifier.requiredSize(192.dp)) {
                    MaterialTheme { ControlScreen(state,adjust,link,mute,playback) }
                }
            }
        }
    }
    private fun connected() = WatchUiState(status,reachable = true,fresh = true,message = "Connected")

    @Test fun fourButtonsChainMuteAndStopAreDirectlyReachableOnSmallRoundWatch() {
        var command: Pair<Int,Int>? = null
        var linked = false
        var muted = false
        var stopped = false
        render(connected(),adjust = { channel,direction -> command = channel to direction },
            link = { linked = true },mute = { muted = true },playback = { stopped = true })
        val bounds = compose.onNodeWithTag("controller").fetchSemanticsNode().boundsInRoot
        for (description in listOf("Decrease A","Increase A","Decrease B","Increase B","Link channels")) {
            val node = compose.onNodeWithContentDescription(description).assertIsEnabled().assertIsDisplayed()
            val center = node.fetchSemanticsNode().boundsInRoot.center
            val target = node.fetchSemanticsNode().boundsInRoot
            assertTrue(hypot((center.x-bounds.center.x).toDouble(),(center.y-bounds.center.y).toDouble()) +
                minOf(target.width,target.height)/2 <= bounds.width/2)
        }
        compose.onNodeWithContentDescription("Increase B").performClick()
        compose.runOnIdle { assertEquals(1 to 1,command) }
        compose.onNodeWithContentDescription("Link channels").performClick()
        compose.onNodeWithText("Mute").performClick()
        compose.onNodeWithText("Stop").performClick()
        compose.runOnIdle { assertTrue(linked && muted && stopped) }
        screenshot("control-small-final.png")
    }
    @Test fun staleFeedbackDisablesPowerAndStillOffersExplicitStopAndMute() {
        render(connected().copy(fresh = false,message = "Stale feedback"))
        compose.onNodeWithContentDescription("Increase A").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Decrease B").assertIsNotEnabled()
        compose.onNodeWithText("Stop").assertIsEnabled()
        compose.onNodeWithText("Mute").assertIsEnabled()
        compose.onNodeWithText("Play").assertDoesNotExist()
    }
    @Test fun largerFontsKeepThreeDigitPowerAndCriticalControlsDisplayed() {
        render(connected().copy(status = status.copy(a = ChannelStatus(200,200,2),muted = true)),fontScale = 1.3f)
        compose.onNodeWithContentDescription("Increase A").assertIsDisplayed()
        compose.onNodeWithContentDescription("Increase B").assertIsDisplayed()
        compose.onNodeWithText("200").assertIsDisplayed()
        val powerLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("200", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(powerLayouts) }
        compose.runOnIdle {
            assertTrue(powerLayouts.isNotEmpty())
            assertFalse("Three-digit power must not be clipped", powerLayouts.single().hasVisualOverflow)
        }
        compose.onNodeWithText("Unmute").assertIsDisplayed()
        compose.onNodeWithText("Stop").assertIsDisplayed()
        val unmuteLayouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Unmute", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(unmuteLayouts) }
        compose.runOnIdle { assertFalse("Unmute label must not be clipped", unmuteLayouts.single().hasVisualOverflow) }
        screenshot("control-large-font-200.png")
    }
    @Test fun pendingCommandsDisableOrdinaryTapsAndLeaveSafetyControlsEnabled() {
        render(connected().copy(pending = true))
        compose.onNodeWithContentDescription("Increase A").assertIsNotEnabled()
        compose.onNodeWithText("Stop").assertIsEnabled()
        compose.onNodeWithText("Mute").assertIsEnabled()
    }
    @Test fun stoppedAndMutedStateOffersPlayAndUnmute() {
        render(connected().copy(status = status.copy(playing = false,muted = true)))
        compose.onNodeWithText("Play").assertIsEnabled()
        compose.onNodeWithText("Unmute").assertIsEnabled()
    }
    @Test fun disconnectedStateOffersNoActiveControlsOrPrivateNames() {
        render(WatchUiState(message = "Disconnected"))
        compose.onNodeWithContentDescription("Increase A").assertIsNotEnabled()
        compose.onNodeWithText("Stop").assertIsNotEnabled()
        compose.onNodeWithText("Mute").assertIsNotEnabled()
        compose.onNodeWithText("Control").assertIsDisplayed()
    }
    private fun screenshot(name: String) {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(250)
        val bitmap = compose.onNodeWithTag("controller").captureToImage().asAndroidBitmap()
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null)!!
        File(dir,name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
}
