package com.sanluca.still

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IncenseLogicTest {

    @Test
    fun timedMode_advancesLinearlyAllTheWayToOne() {
        val planned = 600
        val remainingCheckpoints = listOf(600, 450, 300, 60, 30, 6, 1, 0)
        for (remaining in remainingCheckpoints) {
            val progress = computeCenterStageProgress(
                activeSessionPlannedSeconds = planned,
                timeLeftInSeconds = remaining,
                isChainedMeditation = false,
                chainedMeditationPlannedSeconds = 0
            )
            val burn = computeIncenseBurnProgress(
                isPreparing = false,
                isInitialState = false,
                isOvertime = false,
                selectedTimeInSeconds = planned,
                timeLeftInSeconds = remaining,
                progress = progress
            )
            val expectedBurn = (planned - remaining).toFloat() / planned.toFloat()
            assertEquals(expectedBurn, burn, 1e-5f)
        }

        // Nell'ultimo 10% continua ad avanzare linearmente fino a 1.0 senza bloccarsi
        val at90 = computeIncenseBurnProgress(false, false, false, planned, 60, 0.10f)
        val at95 = computeIncenseBurnProgress(false, false, false, planned, 30, 0.05f)
        val at99 = computeIncenseBurnProgress(false, false, false, planned, 6, 0.01f)
        assertTrue(at90 < at95)
        assertTrue(at95 < at99)
        assertTrue(at99 < 1f)
    }

    @Test
    fun idlePreparingAndOvertime_returnExpectedBounds() {
        assertEquals(0f, computeIncenseBurnProgress(true, false, false, 600, 600, 0.5f), 1e-5f)
        assertEquals(0f, computeIncenseBurnProgress(false, true, false, -1, 0, 1f), 1e-5f)
        assertEquals(1f, computeIncenseBurnProgress(false, false, true, 600, 0, 0f), 1e-5f)
    }

    @Test
    fun infiniteMode_startsIntactAdvancesSlowlyAndNeverDepletes() {
        val atStart = computeIncenseBurnProgress(
            isPreparing = false,
            isInitialState = false,
            isOvertime = false,
            selectedTimeInSeconds = -1,
            timeLeftInSeconds = 0,
            progress = 1f
        )
        assertEquals(0f, atStart, 1e-5f)

        val at5Min = computeIncenseInfiniteBurnProgress(300)
        val at30Min = computeIncenseInfiniteBurnProgress(1800)
        val at60Min = computeIncenseInfiniteBurnProgress(3600)
        val at10Hours = computeIncenseInfiniteBurnProgress(36_000)

        assertTrue("Al minuto 5 deve essere quasi integro", at5Min in 0.01f..0.10f)
        assertTrue(at5Min < at30Min)
        assertTrue(at30Min < at60Min)
        assertTrue(at60Min < at10Hours)
        assertTrue("Non deve mai esaurirsi", at10Hours <= 0.72f)
        assertEquals(0f, computeIncenseInfiniteBurnProgress(-15), 1e-5f)
    }

    @Test
    fun extinguishFadeRules_handleForegroundBackgroundPauseAndStop() {
        // Scadenza a 00:00 in foreground -> dissolvenza brace/fumo
        assertTrue(
            shouldShowIncenseExtinguishFade(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = true,
                overtimeSeconds = 0,
                isLifecycleResumed = true
            )
        )

        // Rientro dal background con tempo scaduto -> già spento, nessuna dissolvenza ritardata
        assertFalse(
            shouldShowIncenseExtinguishFade(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = true,
                overtimeSeconds = 7,
                isLifecycleResumed = true
            )
        )
        assertFalse(
            shouldShowIncenseExtinguishFade(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = true,
                overtimeSeconds = 0,
                isLifecycleResumed = false
            )
        )

        // Stop/Reset manuale mentre era acceso -> dissolvenza
        assertTrue(
            shouldShowIncenseExtinguishFade(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = false,
                overtimeSeconds = 0,
                isLifecycleResumed = true
            )
        )

        // Stop/Reset dopo che si era già spento a 00:00 -> nessun doppio effetto
        assertFalse(
            shouldShowIncenseExtinguishFade(
                wasLit = false,
                shouldBeLit = false,
                isOvertime = false,
                overtimeSeconds = 0,
                isLifecycleResumed = true
            )
        )

        // Normale pausa -> nessuna dissolvenza
        assertFalse(
            shouldShowIncenseExtinguishFade(
                wasLit = true,
                shouldBeLit = true,
                isOvertime = false,
                overtimeSeconds = 0,
                isLifecycleResumed = true
            )
        )
    }
}
