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
        }
    }
    @After fun cleanup() { main { SleepTimer.set(0); Player.stopPlayer(); RecentFiles.clear(); WatchControl.phoneVisible = false } }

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
            assertEquals(8, first.items.size)
            assertNotNull(first.nextOffset)
            first.items.forEach { item ->
                assertNull(item.name)
                assertTrue(item.alias.startsWith("Activity "))
                assertTrue(item.id.matches(Regex("activity-[0-9]+")))
            }
            Prefs.watchShowNames.value = true
            val named = HowlControlHost.catalog("activities", 0)
            assertEquals(first.items.map { it.id }, named.items.map { it.id })
            assertTrue(named.items.all { !it.name.isNullOrBlank() })
        }
    }
    @Test fun recentFileLoadsStoppedAndFilenamePermissionIsIndependent() {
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
            Prefs.watchShowFileNames.value = true
            assertEquals(file.name, HowlControlHost.catalog("files", 0).items.single().name)
            assertNull(HowlControlHost.catalog("activities", 0).items.first().name)
        } } finally { file.delete() }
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
        Thread.sleep(61_000)
        main {
            assertFalse(Player.playerState.value.isPlaying)
            assertEquals(a, MainOptions.state.value.channelAPower)
            assertEquals(b, MainOptions.state.value.channelBPower)
            assertTrue(SleepTimer.status().expired)
            assertTrue(SleepTimer.epoch.get() > 0)
        }
    }
}
