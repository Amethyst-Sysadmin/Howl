package com.example.howl

import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test

class MainOptionsWatchTest {
    private var original = listOf<Int>()
    @Before fun setup() {
        original = listOf(Prefs.powerLimitA.value,Prefs.powerLimitB.value,Prefs.powerStepA.value,Prefs.powerStepB.value)
        Prefs.powerLimitA.value = 70
        Prefs.powerLimitB.value = 80
        Prefs.powerStepA.value = 2
        Prefs.powerStepB.value = 5
        MainOptions.zeroPower()
        MainOptions.setChannelPower(0,20)
        MainOptions.setChannelPower(1,30)
    }
    @After fun restore() {
        MainOptions.zeroPower()
        Prefs.powerLimitA.value = original[0]
        Prefs.powerLimitB.value = original[1]
        Prefs.powerStepA.value = original[2]
        Prefs.powerStepB.value = original[3]
    }
    @Test fun independentStepsKeepOtherChannelUnchanged() {
        MainOptions.incrementChannelPower(0)
        assertEquals(22 to 30,MainOptions.getPowerLevels())
        MainOptions.incrementChannelPower(1)
        assertEquals(22 to 35,MainOptions.getPowerLevels())
    }
    @Test fun linkedStepUsesTappedChannelAndKeepsOffset() {
        MainOptions.adjustLinkedPower(1,1)
        assertEquals(25 to 35,MainOptions.getPowerLevels())
        MainOptions.adjustLinkedPower(0,-1)
        assertEquals(23 to 33,MainOptions.getPowerLevels())
    }
    @Test fun linkedStepsStopTogetherAtLimitsAndZero() {
        MainOptions.setChannelPower(0,68)
        MainOptions.setChannelPower(1,79)
        MainOptions.adjustLinkedPower(1,1)
        assertEquals(69 to 80,MainOptions.getPowerLevels())
        MainOptions.adjustLinkedPower(0,1)
        assertEquals(69 to 80,MainOptions.getPowerLevels())
        MainOptions.setChannelPower(0,1)
        MainOptions.setChannelPower(1,11)
        MainOptions.adjustLinkedPower(1,-1)
        assertEquals(0 to 10,MainOptions.getPowerLevels())
    }
    @Test fun existingLimitsStillClampIndependentControls() {
        MainOptions.setChannelPower(0,500)
        MainOptions.setChannelPower(1,-10)
        assertEquals(70 to 0,MainOptions.getPowerLevels())
    }
}
