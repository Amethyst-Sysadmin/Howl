package dev.control.watch

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import org.junit.Rule
import org.junit.Test

/** Runs on the unpaired disposable watch: first controls do not require a phone response. */
class StartupTest {
    @get:Rule val compose = createAndroidComposeRule<ControlActivity>()

    @Test fun controlScreenAppearsWithoutAReachablePhoneAndDoesNotInventPower() {
        compose.onNodeWithText("Power  1/5").assertIsDisplayed()
        compose.onNodeWithContentDescription("Increase A").assertIsDisplayed().assertIsNotEnabled()
        compose.onAllNodesWithText("—").assertCountEquals(2)
        compose.onNodeWithContentDescription("Stop").assertIsDisplayed()
    }

    @Test fun repeatedBackgroundAndReopenKeepsTheControlFrameAvailableWithoutPhoneFeedback() {
        repeat(3) {
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.onNodeWithText("Power  1/5").assertIsDisplayed()
            compose.onNodeWithContentDescription("Increase A").assertIsNotEnabled()
            compose.onAllNodesWithText("—").assertCountEquals(2)
        }
    }
}
