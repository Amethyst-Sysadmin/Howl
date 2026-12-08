package com.example.howl

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.control.contract.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Android integration, with no configured output devices. Run only on an isolated emulator. */
@RunWith(AndroidJUnit4::class)
class PhoneControllerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)
    @Before fun setup() {
        val deadline = System.currentTimeMillis() + 10_000
        while (!WatchControl.initialized && System.currentTimeMillis() < deadline) Thread.sleep(100)
        assertTrue("Phone initialized", WatchControl.initialized)
        assertTrue("Run these tests only with no configured output devices", OutputManager.outputs.value.isEmpty())
        main {
            WatchControl.phoneVisible = true
            SleepTimer.set(0)
            Player.stopPlayer()
            RecentFiles.clear()
            Prefs.watchShowNames.value = false
            Prefs.watchShowFileNames.value = false
            Prefs.watchControl.value = true
            WatchDisplay.close()
            WatchDisplay.set(DisplayMode.DISCREET)
            HowlControlHost.setActivityProbability(0)
            MainOptions.setSwapChannels(false)
            Player.playhead.setMode(Playhead.Mode.TIME_ACCURATE)
            Player.playhead.setSpeed(1.0)
        }
    }
    @After fun cleanup() { main { SleepTimer.set(0); Player.stopPlayer(); RecentFiles.clear(); WatchControl.phoneVisible = false } }

    @Test fun absoluteSeekAndSpeedUsePhoneBehaviorAndRejectReplacementFile() {
        val file = File(context.cacheDir, "transport-fixture.funscript")
        file.writeText("""{"version":"1.0","actions":[{"at":0,"pos":0},{"at":10000,"pos":100}]}""")
        try { main {
            assertTrue(Player.loadFile(Uri.fromFile(file), context))
            val token = requireNotNull(HowlControlHost.status().sourceToken)
            HowlControlHost.seekPosition(token, 500)
            assertEquals(5.0, Player.getCurrentPosition(), 0.01)
            HowlControlHost.playbackSpeed(token, 125)
            assertEquals(1.25f, Prefs.playerPlaybackSpeed.value, 0.001f)
            assertEquals(1.25, Player.playhead.speed, 0.001)
            assertFalse(Player.playerState.value.isPlaying)
            assertTrue(Player.loadFile(Uri.fromFile(file), context))
            assertNotEquals(token, HowlControlHost.status().sourceToken)
            try { HowlControlHost.seekPosition(token, 800); fail("Old file token accepted") }
            catch (_: IllegalArgumentException) { }
            MainOptions.setChannelPower(0, 10)
            HowlControlHost.autoIncrease(true)
            assertTrue(MainOptions.state.value.autoIncreasePower)
            assertEquals(10, MainOptions.state.value.channelAPower)
            HowlControlHost.autoIncrease(false)
            Prefs.playerPlaybackSpeed.value = 1f
            Player.seek()
            Prefs.playerPlaybackSpeed.save()
        } } finally { file.delete() }
    }

    @Test fun selectingActivityDoesNotInterruptGeneratorUntilActivityPlay() {
        main {
            HowlControlHost.sourcePlayback("generator", true)
            assertTrue(Player.playerState.value.isPlaying)
            val choice = HowlControlHost.catalog("activities", 0).items.last()
            HowlControlHost.selectActivity(choice.id)
            HowlControlHost.restartActivity()
            assertSame(Generator, Player.playerState.value.activePulseSource)
            assertTrue(Player.playerState.value.isPlaying)
            HowlControlHost.sourcePlayback("activity", true)
            assertSame(ActivityHost, Player.playerState.value.activePulseSource)
            assertTrue(Player.playerState.value.isPlaying)
            HowlControlHost.sourcePlayback("generator", false)
            assertTrue("A stale source-specific Pause must not stop another source", Player.playerState.value.isPlaying)
        }
    }
    @Test fun generatorParametersAndAutomaticToggleNeverActivateGenerator() {
        main {
            HowlControlHost.sourcePlayback("activity", true)
            HowlControlHost.randomGenerator()
            HowlControlHost.automaticGenerator(true)
            repeat(30) { HowlControlHost.speedGenerator(0, 1) }
            repeat(30) { HowlControlHost.speedGenerator(1, -1) }
            val snapshot = HowlControlHost.status()
            val generator = requireNotNull(snapshot.generator)
            assertSame(ActivityHost, Player.playerState.value.activePulseSource)
            assertTrue(snapshot.playing)
            assertTrue(generator.automatic)
            assertTrue(generator.speedA in Generator.SPEED_RANGE)
            assertTrue(generator.speedB in Generator.SPEED_RANGE)
            HowlControlHost.automaticGenerator(false)
            assertFalse(HowlControlHost.status().generator!!.automatic)
        }
    }
    @Test fun anonymousActivityCatalogHasStableAliasesAndNoDescriptiveIds() {
        main {
            val first = HowlControlHost.catalog("activities", 0)
            assertEquals(ActivityType.entries.size, first.items.size)
            assertNull(first.nextOffset)
            first.items.forEach { item ->
                assertNull(item.name)
                assertTrue(item.alias.startsWith("Activity "))
                assertTrue(item.id.matches(Regex("activity-[0-9]+")))
            }
            WatchDisplay.view("fixture-page", 1)
            WatchDisplay.set(DisplayMode.ALWAYS)
            val named = HowlControlHost.catalog("activities", 0)
            assertEquals(first.items.map { it.id }, named.items.map { it.id })
            assertTrue(named.items.all { !it.name.isNullOrBlank() })
        }
    }
    @Test fun recentFileLoadsStoppedAndSharedDisplayControlsAllWatchNames() {
        val file = File(context.cacheDir, "controller-fixture.funscript")
        file.writeText("""{"version":"1.0","inverted":false,"range":90,"actions":[{"at":0,"pos":0},{"at":10000,"pos":100}]}""")
        try { main {
            assertTrue(Player.loadFile(Uri.fromFile(file), context))
            val anonymous = HowlControlHost.catalog("files", 0).items.single()
            assertNull(anonymous.name)
            assertFalse(anonymous.id.contains(file.name))
            HowlControlHost.sourcePlayback("generator", true)
            HowlControlHost.loadRecent(anonymous.id)
            assertFalse(Player.playerState.value.isPlaying)
            assertTrue(Player.playerState.value.activePulseSource is FunscriptPulseSource)
            assertEquals(0.0, Player.getCurrentPosition(), 0.001)
            WatchDisplay.view("fixture-page", 3)
            WatchDisplay.set(DisplayMode.ALWAYS)
            assertEquals(file.name, HowlControlHost.catalog("files", 0).items.single().name)
            assertNotNull(HowlControlHost.catalog("activities", 0).items.first().name)
            WatchDisplay.set(DisplayMode.DISCREET)
            assertNull(HowlControlHost.catalog("files", 0).items.single().name)
        } } finally { file.delete() }
    }
    @Test fun probabilityUpdatesSharedPreferenceWithoutSwitchingOrStartingSource() {
        main {
            HowlControlHost.sourcePlayback("generator", true)
            for (percent in listOf(0, 1, 100)) {
                HowlControlHost.setActivityProbability(percent)
                assertEquals(percent / 100f, Prefs.activityChangeProbability.value, 0.0001f)
                assertEquals(percent, HowlControlHost.status().activityProbability)
                assertSame(Generator, Player.playerState.value.activePulseSource)
                assertTrue(Player.playerState.value.isPlaying)
            }
            Player.stopPlayer()
            HowlControlHost.setActivityProbability(50)
            assertFalse(Player.playerState.value.isPlaying)
            assertThrows(IllegalArgumentException::class.java) { HowlControlHost.setActivityProbability(101) }
            HowlControlHost.setActivityProbability(0)
        }
    }
    @Test fun displayNamesFollowViewLifetimeAndMasterPermission() {
        main {
            WatchDisplay.view("fixture-page", 1)
            WatchDisplay.set(DisplayMode.TEMPORARY)
            assertNotNull(HowlControlHost.status().appName)
            WatchDisplay.view("other-page", 3)
            assertNull(HowlControlHost.status().appName)
            WatchDisplay.set(DisplayMode.ALWAYS)
            Prefs.watchControl.value = false
            WatchControl.engine.revoke()
            assertNull(HowlControlHost.status().appName)
            assertEquals(DisplayMode.ALWAYS, WatchDisplay.status().mode)
            Prefs.watchControl.value = true
            WatchDisplay.view("reopened-page", 1)
            assertNotNull(HowlControlHost.status().appName)
            WatchDisplay.set(DisplayMode.DISCREET)
        }
    }
    @Test fun missingRecentFileDoesNotStopAnotherSourceOrLeakItsPath() {
        main {
            RecentFiles.opened(Uri.fromFile(File(context.cacheDir, "missing-fixture.hwl")), "missing-fixture.hwl", context)
            val entry = HowlControlHost.catalog("files", 0).items.single()
            HowlControlHost.sourcePlayback("generator", true)
            assertThrows(FileAccessRequired::class.java) { HowlControlHost.loadRecent(entry.id) }
            assertSame(Generator, Player.playerState.value.activePulseSource)
            assertTrue(Player.playerState.value.isPlaying)
            assertFalse(HowlControlHost.catalog("files", 0).items.single().available)
        }
    }
    @Test fun actualPhoneTimerStopsWithoutWatchPollingAndKeepsPower() {
        main {
            HowlControlHost.sourcePlayback("generator", true)
            MainOptions.incrementChannelPower(0)
            MainOptions.incrementChannelPower(1)
            HowlControlHost.sleepTimer(1)
            assertNotNull(SleepTimer.status().remainingSeconds)
        }
        val a = MainOptions.state.value.channelAPower
        val b = MainOptions.state.value.channelBPower
        // No watch messages/status polling for the whole countdown.
        Thread.sleep(53_000)
        var firstGain = 1f
        main {
            assertTrue(SleepTimer.status().fading)
            firstGain = SleepTimer.outputGain()
            assertTrue(firstGain > 0f && firstGain < 1f)
        }
        Thread.sleep(3_000)
        main { assertTrue(SleepTimer.outputGain() < firstGain) }
        Thread.sleep(6_000)
        main {
            assertFalse(Player.playerState.value.isPlaying)
            assertEquals(a, MainOptions.state.value.channelAPower)
            assertEquals(b, MainOptions.state.value.channelBPower)
            assertTrue(SleepTimer.status().expired)
            assertTrue(SleepTimer.epoch.get() > 0)
            assertEquals(0f, SleepTimer.outputGain(), 0f)
        }
    }
    @Test fun replacingAFadingTimerStopsBeforeOutputCanReturnToFullLevel() {
        main {
            HowlControlHost.sourcePlayback("generator", true)
            SleepTimer.set(1)
        }
        Thread.sleep(53_000)
        main {
            assertTrue(SleepTimer.outputGain() < 1f)
            SleepTimer.set(1)
            assertFalse(Player.playerState.value.isPlaying)
            assertEquals(0f, SleepTimer.outputGain(), 0f)
            SleepTimer.set(0)
            assertEquals(0f, SleepTimer.outputGain(), 0f)
            Player.startPlayer()
            assertTrue(Player.playerState.value.isPlaying)
            assertEquals(1f, SleepTimer.outputGain(), 0f)
        }
    }
    @Test fun swapMatchesPhoneControlAndPreservesPowerAndPlaybackState() {
        main {
            HowlControlHost.sourcePlayback("generator", true)
            val before = MainOptions.state.value
            HowlControlHost.swapChannels(true)
            assertTrue(MainOptions.state.value.swapChannels)
            assertEquals(true, HowlControlHost.status().swapped)
            assertEquals(before.channelAPower, MainOptions.state.value.channelAPower)
            assertEquals(before.channelBPower, MainOptions.state.value.channelBPower)
            assertSame(Generator, Player.playerState.value.activePulseSource)
            assertTrue(Player.playerState.value.isPlaying)
            HowlControlHost.swapChannels(true)
            assertTrue(MainOptions.state.value.swapChannels)
            HowlControlHost.swapChannels(false)
            assertEquals(false, HowlControlHost.status().swapped)
        }
    }
    @Test fun watchOutputControlCannotSelectAnUnconfiguredDeviceOrStartPlayback() {
        main {
            Player.stopPlayer()
            assertTrue(HowlControlHost.status().outputs.isEmpty())
            assertTrue(dev.control.contract.Features.OUTPUTS in HowlControlHost.status().capabilities)
            try { HowlControlHost.outputConnection("unconfigured-device", true); fail("Unknown output accepted") }
            catch (_: IllegalArgumentException) { }
            assertFalse(Player.playerState.value.isPlaying)
        }
    }
    @Test fun progressReportsActualClockSpeedAndDisablesInterpolationForRecordingClock() {
        main {
            Player.stopPlayer()
            Player.playhead.setSpeed(2.0)
            assertEquals(2.0, HowlControlHost.status().playbackRate!!, 0.0001)
            Player.playhead.setMode(Playhead.Mode.PULSE_ACCURATE)
            assertNull(HowlControlHost.status().playbackRate)
            Player.playhead.setMode(Playhead.Mode.TIME_ACCURATE)
            Player.playhead.setSpeed(1.0)
        }
    }
}
