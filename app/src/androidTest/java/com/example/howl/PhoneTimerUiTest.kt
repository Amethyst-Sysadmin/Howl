package com.example.howl

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.howl.ui.theme.AppTheme
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Render on the isolated emulator configured with a rectangular phone-sized display. */
class PhoneTimerUiTest {
    @get:Rule val compose = createComposeRule()
    @Before fun setup() {
        compose.runOnIdle { SleepTimer.set(0); Player.stopPlayer() }
        val model = MainOptionsViewModel()
        compose.setContent { AppTheme { MainOptionsPanel(model) } }
        compose.waitUntil(10_000) {
            runCatching {
                compose.onAllNodesWithContentDescription("Sleep timer").fetchSemanticsNodes().isNotEmpty()
            }.getOrDefault(false)
        }
    }
    @Test fun timerUsesTheSharedToolbarWithoutASeparateTextRow() {
        compose.onNodeWithText("Sleep timer").assertDoesNotExist()
        for (label in listOf("Mute output", "Auto increase power", "Pulse chart", "Swap channels", "Sleep timer")) {
            val bounds = compose.onNodeWithContentDescription(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val scale = compose.density.density
            assertTrue("$label touch width", bounds.width / scale >= 48f)
            assertTrue("$label touch height", bounds.height / scale >= 48f)
        }
    }
    @Test fun iconOpensTheTimerDialogAndPresetDoesNotStartIt() {
        compose.onNodeWithContentDescription("Sleep timer").performClick()
        compose.onNodeWithText("Stop in:").assertIsDisplayed()
        compose.onNodeWithText("15 min").performClick()
        compose.runOnIdle { assertNull(SleepTimer.deadlineMillis()); assertFalse(Player.playerState.value.isPlaying) }
        compose.onNodeWithText("Start timer").performClick()
        compose.runOnIdle { assertNotNull(SleepTimer.deadlineMillis()); SleepTimer.set(0) }
    }
    @Test fun explanationPrecedesStopInAndMinutesFollowItImmediately() {
        compose.onNodeWithContentDescription("Sleep timer").performClick()
        val explanation = compose.onNodeWithText("Fades output over", substring = true).fetchSemanticsNode().boundsInRoot
        val label = compose.onNodeWithText("Stop in:").fetchSemanticsNode().boundsInRoot
        val preset = compose.onNodeWithText("15 min").fetchSemanticsNode().boundsInRoot
        assertTrue(explanation.bottom <= label.top)
        assertTrue(label.bottom <= preset.top)
    }
}
