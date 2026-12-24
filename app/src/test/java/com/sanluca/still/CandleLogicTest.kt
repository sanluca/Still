package com.sanluca.still

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CandleLogicTest {

    @Test
    fun timedMode_consumesLinearlyAllTheWayToZero() {
        val planned = 600
        val checkpoints = listOf(600, 450, 300, 60, 30, 6, 1, 0)
        for (remaining in checkpoints) {
            val progress = computeCenterStageProgress(
                activeSessionPlannedSeconds = planned,
                timeLeftInSeconds = remaining,
                isChainedMeditation = false,
                chainedMeditationPlannedSeconds = 0
            )
            val wax = computeCandleRemainingFraction(
                isPreparing = false,
                isInitialState = false,
                isOvertime = false,
                selectedTimeInSeconds = planned,
                timeLeftInSeconds = remaining,
                progress = progress
            )
            assertEquals(remaining.toFloat() / planned.toFloat(), wax, 1e-5f)
        }

        // Nell'ultimo 10% la cera continua a scendere senza bloccarsi
        val at10PercentLeft = computeCandleRemainingFraction(
            isPreparing = false,
            isInitialState = false,
            isOvertime = false,
            selectedTimeInSeconds = planned,
            timeLeftInSeconds = 60,
            progress = 0.10f
        )
        val at5PercentLeft = computeCandleRemainingFraction(
            isPreparing = false,
            isInitialState = false,
            isOvertime = false,
            selectedTimeInSeconds = planned,
            timeLeftInSeconds = 30,
            progress = 0.05f
        )
        val at1PercentLeft = computeCandleRemainingFraction(
            isPreparing = false,
            isInitialState = false,
            isOvertime = false,
            selectedTimeInSeconds = planned,
            timeLeftInSeconds = 6,
            progress = 0.01f
        )
        assertTrue(at10PercentLeft > at5PercentLeft)
        assertTrue(at5PercentLeft > at1PercentLeft)
        assertTrue(at1PercentLeft > 0f)
    }

    @Test
    fun preparingInitialAndOvertime_returnExpectedBounds() {
        assertEquals(
            1f,
            computeCandleRemainingFraction(
                isPreparing = true,
                isInitialState = false,
                isOvertime = false,
                selectedTimeInSeconds = 600,
                timeLeftInSeconds = 600,
                progress = 0.5f
            ),
            1e-5f
        )
        assertEquals(
            1f,
            computeCandleRemainingFraction(
                isPreparing = false,
                isInitialState = true,
                isOvertime = false,
                selectedTimeInSeconds = -1,
                timeLeftInSeconds = 0,
                progress = 1f
            ),
            1e-5f
        )
        assertEquals(
            0f,
            computeCandleRemainingFraction(
                isPreparing = false,
                isInitialState = false,
                isOvertime = true,
                selectedTimeInSeconds = 600,
                timeLeftInSeconds = 0,
                progress = 0f
            ),
            1e-5f
        )
    }

    @Test
    fun infiniteMode_startsIntactMeltsSlowlyAndNeverDepletes() {
        val atStart = computeCandleRemainingFraction(
            isPreparing = false,
            isInitialState = false,
            isOvertime = false,
            selectedTimeInSeconds = -1,
            timeLeftInSeconds = 0,
            progress = 1f
        )
        assertEquals(1f, atStart, 1e-5f)

        val at5Min = computeCandleInfiniteRemainingFraction(300)
        val at30Min = computeCandleInfiniteRemainingFraction(1800)
        val at60Min = computeCandleInfiniteRemainingFraction(3600)
        val at10Hours = computeCandleInfiniteRemainingFraction(36_000)

        assertTrue("Al minuto 5 deve essere quasi integra", at5Min in 0.90f..0.99f)
        assertTrue(at5Min > at30Min)
        assertTrue(at30Min > at60Min)
        assertTrue(at60Min > at10Hours)
        assertTrue("Non deve mai esaurirsi", at10Hours >= 0.25f)
        assertEquals(1f, computeCandleInfiniteRemainingFraction(-10), 1e-5f)
    }

    @Test
    fun extinguishSmokeRules_handleForegroundBackgroundPauseAndStop() {
        // Scadenza a 00:00 in foreground -> mostra fumo
        assertTrue(
            shouldShowCandleExtinguishSmoke(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = true,
                overtimeSeconds = 0,
                isLifecycleResumed = true
            )
        )

        // Rientro dal background con tempo scaduto da qualche secondo -> già fredda, nessun fumo
        assertFalse(
            shouldShowCandleExtinguishSmoke(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = true,
                overtimeSeconds = 8,
                isLifecycleResumed = true
            )
        )

        // Scadenza avvenuta mentre l'app era in background -> nessun fumo ritardato
        assertFalse(
            shouldShowCandleExtinguishSmoke(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = true,
                overtimeSeconds = 0,
                isLifecycleResumed = false
            )
        )

        // Stop/Reset manuale mentre la candela era accesa -> mostra fumo
        assertTrue(
            shouldShowCandleExtinguishSmoke(
                wasLit = true,
                shouldBeLit = false,
                isOvertime = false,
                overtimeSeconds = 0,
                isLifecycleResumed = true
            )
        )

        // Stop/Reset dopo che si era già spenta a 00:00 -> nessun secondo fumo
        assertFalse(
            shouldShowCandleExtinguishSmoke(
                wasLit = false,
                shouldBeLit = false,
                isOvertime = false,
                overtimeSeconds = 0,
                isLifecycleResumed = true
            )
        )

        // Normale pausa (resta accesa) -> nessun fumo
        assertFalse(
            shouldShowCandleExtinguishSmoke(
                wasLit = true,
                shouldBeLit = true,
                isOvertime = false,
                overtimeSeconds = 0,
                isLifecycleResumed = true
            )
        )
    }

    @Test
    fun meltProfile_idleSeedIsCleanWithoutDripsOrAsymmetry() {
        val idle = generateCandleMeltProfile(0L)
        assertEquals(CandleCrownProfile.CLEAN, idle.crown)
        assertTrue(idle.drips.isEmpty())
        assertTrue(idle.specks.isEmpty())
        assertEquals(CandlePuddleProfile.DEFAULT, idle.puddle)
        assertEquals(0f, evalCrownRimOffsetY(idle.crown, 0.7f), 1e-6f)
    }

    @Test
    fun meltProfile_isDeterministicForSameSeedAndDistinctAcrossSessions() {
        val seedA = 1_766_564_123_456L
        val seedB = 1_766_564_123_457L // 1 ms dopo

        val profileA1 = generateCandleMeltProfile(seedA)
        val profileA2 = generateCandleMeltProfile(seedA)
        val profileB = generateCandleMeltProfile(seedB)

        // Identico per la stessa sessione (stabile su pausa, rotazione, -1m/+1m, background)
        assertEquals(profileA1, profileA2)
        // Chiaramente diverso tra due sessioni consecutive
        assertFalse(profileA1.crown == profileB.crown)
        assertFalse(profileA1.drips == profileB.drips)
        assertFalse(profileA1.puddle == profileB.puddle)
        assertFalse(profileA1.specks == profileB.specks)
    }

    @Test
    fun meltProfile_invariantsHoldAcrossManySeeds() {
        for (i in 1..100) {
            val seed = 1_766_560_000_000L + i * 1_337L
            val profile = generateCandleMeltProfile(seed)

            // 6..8 colate ben distribuite senza sovrapposizioni
            assertTrue("dripCount=${profile.drips.size}", profile.drips.size in 6..MAX_CANDLE_DRIPS)
            val sortedAngles = profile.drips.map { it.angleRad }.sorted()
            for (k in 0 until sortedAngles.size - 1) {
                val gap = sortedAngles[k + 1] - sortedAngles[k]
                assertTrue("Gap troppo stretto ($gap) per seed=$seed", gap >= 0.14f)
            }
            assertTrue("Serve almeno una colata lunga fino alla base", profile.drips.any { it.reach >= 0.95f })
            assertTrue(profile.drips.all { it.threshold in 0.04f..0.74f })
            assertTrue(profile.drips.all { it.growthSpan in 0.18f..0.34f })

            // 4..6 goccioline nel piattino dentro la conca della bugia
            assertTrue("speckCount=${profile.specks.size}", profile.specks.size in 4..MAX_CANDLE_SPECKS)
            for (speck in profile.specks) {
                val r = kotlin.math.hypot(speck.x.toDouble(), speck.z.toDouble()).toFloat()
                assertTrue("Gocciolina fuori dal piattino (r=$r)", r in 0.31f..0.42f)
            }

            // Corona asimmetrica monotona: nessuna piega o auto-intersezione tra ring 1, 2 e 3
            for (step in 0 until 64) {
                val theta = (step / 64.0 * 2.0 * kotlin.math.PI).toFloat()
                val offset = evalCrownRimOffsetY(profile.crown, theta)
                val ring2Y = 0.015f + offset * 0.38f
                val ring3Y = 0.025f + offset * 0.65f
                assertTrue("ring2Y=$ring2Y deve restare sopra ring1 (0f)", ring2Y > 0.0005f)
                assertTrue("ring3Y=$ring3Y deve restare sopra ring2Y=$ring2Y", ring3Y > ring2Y)
            }
        }
    }
}
