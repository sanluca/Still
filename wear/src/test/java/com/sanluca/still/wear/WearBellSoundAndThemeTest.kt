package com.sanluca.still.wear

import com.sanluca.still.wear.ui.theme.StillColorPalette
import org.junit.Assert.assertEquals
import org.junit.Test

class WearBellSoundAndThemeTest {

    @Test
    fun colorPalette_roundTripsAndDefaultsToAutumn() {
        val entries = StillColorPalette.entries
        assertEquals(entries.size, entries.map { it.id }.toSet().size)
        for (palette in entries) {
            assertEquals(palette, StillColorPalette.fromId(palette.id))
        }
        assertEquals(StillColorPalette.AUTUMN, StillColorPalette.fromId("unknown"))
        assertEquals(StillColorPalette.AUTUMN, StillColorPalette.fromId(null))
    }

    @Test
    fun wearIntervalSteps_stepsUpAndDownAcrossSupportedRanges() {
        assertEquals(1, nextWearIntervalStep(0))
        assertEquals(2, nextWearIntervalStep(1))
        assertEquals(3, nextWearIntervalStep(2))
        assertEquals(5, nextWearIntervalStep(3))
        assertEquals(10, nextWearIntervalStep(5))
        assertEquals(10, nextWearIntervalStep(7))
        assertEquals(60, nextWearIntervalStep(60))

        assertEquals(0, previousWearIntervalStep(0))
        assertEquals(0, previousWearIntervalStep(1))
        assertEquals(3, previousWearIntervalStep(5))
        assertEquals(5, previousWearIntervalStep(7))
        assertEquals(45, previousWearIntervalStep(60))
    }

    @Test
    fun wearSettingsPageCount_hidesBellSubpageWhenVibrationOnly() {
        assertEquals(3, wearSettingsPageCount(isSoundEnabled = true))
        assertEquals(2, wearSettingsPageCount(isSoundEnabled = false))
    }
}
