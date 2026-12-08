package com.example.howl

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Real player transitions on the isolated emulator, with no output devices configured. */
@RunWith(AndroidJUnit4::class)
class GentleStartTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun main(block: () -> Unit) = instrumentation.runOnMainSync(block)

    @Before fun setup() {
        val deadline = System.currentTimeMillis() + 10_000
        while (!WatchControl.initialized && System.currentTimeMillis() < deadline) Thread.sleep(50)
        assertTrue(WatchControl.initialized)
        assertTrue(OutputManager.outputs.value.isEmpty())
        main {
            SleepTimer.set(0)
            Player.stopPlayer()
            MainOptions.setGlobalMute(false)
            MainOptions.setChannelPower(0, 20)
            MainOptions.setChannelPower(1, 30)
            Prefs.powerGentleStart.value = true
        }
    }

    @After fun cleanup() { main {
        Player.stopPlayer()
        MainOptions.setGlobalMute(false)
        Prefs.powerGentleStart.value = true
    } }

    @Test fun everySourceAndResumeRampWithoutChangingSelectedPowersOrRearmingDuplicatePlay() {
        val context = instrumentation.targetContext
        val file = File(context.cacheDir, "gentle-start.funscript")
        file.writeText("""{"version":"1.0","actions":[{"at":0,"pos":0},{"at":10000,"pos":100}]}""")
        try {
            lateinit var fileSource: PulseSource
            main {
                assertTrue(Player.loadFile(Uri.fromFile(file), context))
                fileSource = requireNotNull(Player.playerState.value.activePulseSource)
            }
            for (source in listOf(Generator, ActivityHost, Manual, fileSource)) {
                main {
                    Player.stopPlayer()
                    Player.switchPulseSource(source)
                    Player.startPlayer()
                    assertTrue("Initial ${source.javaClass.simpleName} output", GentleStart.outputGain(false) < .15f)
                    assertEquals(20, MainOptions.state.value.channelAPower)
                    assertEquals(30, MainOptions.state.value.channelBPower)
                }
                Thread.sleep(550)
                main {
                    val before = GentleStart.outputGain(false)
                    assertTrue("One-second ramp progresses", before in .3f..1f)
                    Player.startPlayer()
                    assertTrue("Repeated Play must not rearm", GentleStart.outputGain(false) >= before)
                    Player.stopPlayer()
                    Player.startPlayer()
                    assertTrue("Resume rearms", GentleStart.outputGain(false) < .15f)
                    Player.stopPlayer()
                }
            }
        } finally { file.delete() }
    }

    @Test fun highPowerUnmuteUsesTwoSecondsAndSettingChangesApplyToNextTransition() {
        main {
            MainOptions.setChannelPower(0, 31)
            Player.switchPulseSource(Generator)
            Player.startPlayer()
            assertTrue(GentleStart.outputGain(false) < .15f)
        }
        Thread.sleep(1_050)
        main {
            assertTrue("Higher power uses two seconds", GentleStart.outputGain(false) in .25f.. .85f)
            Prefs.powerGentleStart.value = false
            assertTrue("Disabling must not interrupt active ramp", GentleStart.outputGain(false) < .9f)
            MainOptions.setGlobalMute(true)
            assertEquals(0f, GentleStart.outputGain(true), 0f)
            MainOptions.setGlobalMute(false)
            assertEquals("Disabled next unmute", 1f, GentleStart.outputGain(false), 0f)
            Prefs.powerGentleStart.value = true
            MainOptions.setGlobalMute(true)
            MainOptions.setGlobalMute(false)
            assertTrue("Enabled next unmute", GentleStart.outputGain(false) < .15f)
            assertEquals(31, MainOptions.state.value.channelAPower)
            assertEquals(30, MainOptions.state.value.channelBPower)
        }
    }
}
