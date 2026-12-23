package com.sanluca.still.wear

import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesEngine
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.RiteOneMode
import com.sanluca.still.wear.ui.theme.StillColorPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        assertEquals(4, wearSettingsPageCount(isSoundEnabled = true))
        assertEquals(3, wearSettingsPageCount(isSoundEnabled = false))
    }

    @Test
    fun wearScrollIndicatorMetrics_handlesUnmeasuredAndScrollableStates() {
        val unmeasured = computeWearScrollIndicatorMetrics(scrollValue = 0, maxValue = Int.MAX_VALUE, viewportSize = 0)
        assertEquals(false, unmeasured.isScrollable)

        val nonScrollable = computeWearScrollIndicatorMetrics(scrollValue = 0, maxValue = 0, viewportSize = 200)
        assertEquals(false, nonScrollable.isScrollable)

        val top = computeWearScrollIndicatorMetrics(scrollValue = 0, maxValue = 400, viewportSize = 200)
        assertEquals(true, top.isScrollable)
        assertEquals(0f, top.positionFraction, 0.001f)
        assertEquals(200f / 600f, top.sizeFraction, 0.001f)

        val mid = computeWearScrollIndicatorMetrics(scrollValue = 200, maxValue = 400, viewportSize = 200)
        assertEquals(0.5f, mid.positionFraction, 0.001f)

        val bottomTinyThumb = computeWearScrollIndicatorMetrics(scrollValue = 2000, maxValue = 2000, viewportSize = 100)
        assertEquals(1f, bottomTinyThumb.positionFraction, 0.001f)
        assertEquals(0.22f, bottomTinyThumb.sizeFraction, 0.001f)
    }

    @Test
    fun wearPracticeChoice_cyclesThroughAllFourChoices() {
        assertEquals(WearPracticeChoice.BREATHING, WearPracticeChoice.MEDITATION.next())
        assertEquals(WearPracticeChoice.FIVE_RITES, WearPracticeChoice.BREATHING.next())
        assertEquals(WearPracticeChoice.FIVE_RITES_MEDITATION, WearPracticeChoice.FIVE_RITES.next())
        assertEquals(WearPracticeChoice.MEDITATION, WearPracticeChoice.FIVE_RITES_MEDITATION.next())

        assertEquals(
            WearPracticeChoice.FIVE_RITES_MEDITATION,
            WearPracticeChoice.from(PracticeMode.FIVE_RITES, followUpMeditation = true)
        )
        assertEquals(
            WearPracticeChoice.FIVE_RITES,
            WearPracticeChoice.from(PracticeMode.FIVE_RITES, followUpMeditation = false)
        )
    }

    @Test
    fun tilePerimeterSegments_matchPracticeSemanticsAndTotal360Degrees() {
        val idleSnap = WearTimerSnapshot()
        val ritesCfg = FiveRitesConfig()

        // Meditation -> 1 full 360° ring
        val medSegments = computeTilePerimeterSegments(
            practiceChoice = WearPracticeChoice.MEDITATION,
            breathingConfig = BreathingConfig(),
            fiveRitesConfig = ritesCfg,
            isRunning = false,
            snapshot = idleSnap
        )
        assertEquals(1, medSegments.size)
        assertEquals(360f, medSegments.first().sweepDegrees, 0.01f)

        // Breathing 5-5 -> 2 symmetric arcs
        val coherentSegments = computeTilePerimeterSegments(
            practiceChoice = WearPracticeChoice.BREATHING,
            breathingConfig = BreathingConfig(pattern = BreathingPattern.COHERENT),
            fiveRitesConfig = ritesCfg,
            isRunning = false,
            snapshot = idleSnap
        )
        assertEquals(2, coherentSegments.size)
        assertEquals(360f, coherentSegments.sumOf { (it.sweepDegrees + it.gapAfterDegrees).toDouble() }.toFloat(), 0.05f)
        assertEquals(coherentSegments[0].sweepDegrees, coherentSegments[1].sweepDegrees, 0.01f)

        // Breathing 4-7-8 -> 3 proportional arcs (inhale < hold < exhale)
        val relaxSegments = computeTilePerimeterSegments(
            practiceChoice = WearPracticeChoice.BREATHING,
            breathingConfig = BreathingConfig(pattern = BreathingPattern.RELAX_4_7_8),
            fiveRitesConfig = ritesCfg,
            isRunning = false,
            snapshot = idleSnap
        )
        assertEquals(3, relaxSegments.size)
        assertTrue(relaxSegments[0].sweepDegrees < relaxSegments[1].sweepDegrees)
        assertTrue(relaxSegments[1].sweepDegrees < relaxSegments[2].sweepDegrees)
        assertEquals(360f, relaxSegments.sumOf { (it.sweepDegrees + it.gapAfterDegrees).toDouble() }.toFloat(), 0.05f)

        // Five Rites -> 5 arcs, or 4 if Rite 1 skipped
        val fiveSegments = computeTilePerimeterSegments(
            practiceChoice = WearPracticeChoice.FIVE_RITES,
            breathingConfig = BreathingConfig(),
            fiveRitesConfig = ritesCfg,
            isRunning = false,
            snapshot = idleSnap
        )
        assertEquals(5, fiveSegments.size)
        assertEquals(360f, fiveSegments.sumOf { (it.sweepDegrees + it.gapAfterDegrees).toDouble() }.toFloat(), 0.05f)

        val fourSegments = computeTilePerimeterSegments(
            practiceChoice = WearPracticeChoice.FIVE_RITES,
            breathingConfig = BreathingConfig(),
            fiveRitesConfig = ritesCfg.copy(riteOneMode = RiteOneMode.SKIP),
            isRunning = false,
            snapshot = idleSnap
        )
        assertEquals(4, fourSegments.size)

        // Running Five Rites on Rite 2 -> Rite 1 completed (full alpha), Rite 2 active (tertiary), Rite 3..5 dim
        val midRite2Ms = ritesCfg.durationForRiteMs(com.sanluca.still.core.TibetanRite.RITE_1) +
            ritesCfg.restBetweenRitesSec * 1000L + 2000L
        val activeRitesSnap = WearTimerSnapshot(
            isRunning = true,
            practiceMode = PracticeMode.FIVE_RITES,
            fiveRitesSnapshot = FiveRitesEngine.evaluate(ritesCfg, midRite2Ms)
        )
        val runningFiveSegments = computeTilePerimeterSegments(
            practiceChoice = WearPracticeChoice.FIVE_RITES,
            breathingConfig = BreathingConfig(),
            fiveRitesConfig = ritesCfg,
            isRunning = true,
            snapshot = activeRitesSnap
        )
        assertEquals(1f, runningFiveSegments[0].alpha, 0.01f)
        assertFalse(runningFiveSegments[0].useTertiaryColor)
        assertEquals(1f, runningFiveSegments[1].alpha, 0.01f)
        assertTrue(runningFiveSegments[1].useTertiaryColor)
        assertTrue(runningFiveSegments[2].alpha < 0.5f)

        // Running Chained Meditation phase -> single calm 360° ring
        val chainedSegments = computeTilePerimeterSegments(
            practiceChoice = WearPracticeChoice.FIVE_RITES_MEDITATION,
            breathingConfig = BreathingConfig(),
            fiveRitesConfig = ritesCfg,
            isRunning = true,
            snapshot = WearTimerSnapshot(
                isRunning = true,
                practiceMode = PracticeMode.FIVE_RITES,
                isChainedMeditation = true
            )
        )
        assertEquals(1, chainedSegments.size)
        assertEquals(360f, chainedSegments.first().sweepDegrees, 0.01f)
    }

    @Test
    fun computeWearSessionDurationSeconds_usesRealWallClockElapsedAndSupportsChainedMeditation() {
        // Meditation fixed + overtime included vs excluded
        assertEquals(
            600,
            computeWearSessionDurationSeconds(
                practiceMode = PracticeMode.MEDITATION,
                isChainedMeditation = false,
                chainedMeditationPlannedSeconds = 0,
                selectedTimeInSeconds = 600,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 90,
                guidedActualElapsedMs = 0L,
                includeExtra = false
            )
        )
        assertEquals(
            690,
            computeWearSessionDurationSeconds(
                practiceMode = PracticeMode.MEDITATION,
                isChainedMeditation = false,
                chainedMeditationPlannedSeconds = 0,
                selectedTimeInSeconds = 600,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 90,
                guidedActualElapsedMs = 0L,
                includeExtra = true
            )
        )

        // Five Rites with skipped stages: wall-clock was 75s even if virtual timeline reached end
        assertEquals(
            75,
            computeWearSessionDurationSeconds(
                practiceMode = PracticeMode.FIVE_RITES,
                isChainedMeditation = false,
                chainedMeditationPlannedSeconds = 0,
                selectedTimeInSeconds = 300,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 20,
                guidedActualElapsedMs = 75_000L,
                includeExtra = false
            )
        )

        // Five Rites (180s real) + Chained Meditation (300s planned, stopped with 120s left -> 180s meditated)
        assertEquals(
            360,
            computeWearSessionDurationSeconds(
                practiceMode = PracticeMode.FIVE_RITES,
                isChainedMeditation = true,
                chainedMeditationPlannedSeconds = 300,
                selectedTimeInSeconds = 300,
                timeLeftInSeconds = 120,
                isOvertime = false,
                overtimeSeconds = 0,
                guidedActualElapsedMs = 180_000L,
                includeExtra = false
            )
        )

        // Five Rites (180s real) + Chained Unlimited Meditation (240s elapsed)
        assertEquals(
            420,
            computeWearSessionDurationSeconds(
                practiceMode = PracticeMode.FIVE_RITES,
                isChainedMeditation = true,
                chainedMeditationPlannedSeconds = -1,
                selectedTimeInSeconds = -1,
                timeLeftInSeconds = 240,
                isOvertime = false,
                overtimeSeconds = 0,
                guidedActualElapsedMs = 180_000L,
                includeExtra = false
            )
        )
    }
}
