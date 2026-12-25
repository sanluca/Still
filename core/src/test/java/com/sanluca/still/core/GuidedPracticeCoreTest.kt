package com.sanluca.still.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class GuidedPracticeCoreTest {

    // --- PracticeMode & Haptics ---

    @Test
    fun practiceMode_fromId_handlesCanonicalAliasesAndInvalidInputs() {
        assertEquals(PracticeMode.MEDITATION, PracticeMode.fromId("meditation"))
        assertEquals(PracticeMode.BREATHING, PracticeMode.fromId("BREATHING"))
        assertEquals(PracticeMode.FIVE_RITES, PracticeMode.fromId(" five_rites "))
        assertEquals(PracticeMode.FIVE_RITES, PracticeMode.fromId("movement"))
        assertEquals(PracticeMode.FIVE_RITES, PracticeMode.fromId("rites"))
        assertEquals(PracticeMode.MEDITATION, PracticeMode.fromId(null))
        assertEquals(PracticeMode.MEDITATION, PracticeMode.fromId("unknown"))

        assertFalse(PracticeMode.MEDITATION.isGuided)
        assertTrue(PracticeMode.BREATHING.isGuided)
        assertTrue(PracticeMode.FIVE_RITES.isGuided)
        assertEquals("practice_type", WEAR_KEY_PRACTICE_TYPE)
    }

    @Test
    fun guidedHapticWaveforms_areValidForAmplitudeAndFallbackDevices() {
        for (cue in GuidedHapticCue.entries) {
            val ampWave = buildGuidedHapticWaveform(cue, hasAmplitudeControl = true)
            assertNotNull(ampWave.amplitudes)
            assertTrue("Empty timings for $cue", ampWave.timings.isNotEmpty())
            assertEquals(ampWave.timings.size, ampWave.amplitudes!!.size)
            assertTrue(ampWave.timings.all { it > 0L })
            assertTrue(ampWave.amplitudes.all { it in 0..255 })
            assertTrue("Must contain non-zero vibration for $cue", ampWave.amplitudes.any { it > 0 })

            val fallbackWave = buildGuidedHapticWaveform(cue, hasAmplitudeControl = false)
            assertNull(fallbackWave.amplitudes)
            assertTrue("Fallback timings too short for $cue", fallbackWave.timings.size >= 2)
            assertEquals(0L, fallbackWave.timings[0])
            assertTrue(fallbackWave.timings.drop(1).all { it > 0L })
        }
    }

    // --- BreathingEngine ---

    @Test
    fun breathingPatterns_exposeExpectedCycleDurationsAndPhases() {
        assertEquals(10, BreathingPattern.COHERENT.cycleDurationSec)
        assertEquals(2, BreathingPattern.COHERENT.activePhases().size)

        assertEquals(16, BreathingPattern.BOX.cycleDurationSec)
        assertEquals(4, BreathingPattern.BOX.activePhases().size)

        assertEquals(19, BreathingPattern.RELAX_4_7_8.cycleDurationSec)
        assertEquals(3, BreathingPattern.RELAX_4_7_8.activePhases().size)

        assertEquals(BreathingPattern.BOX, BreathingPattern.fromId("BOX"))
        assertEquals(BreathingPattern.RELAX_4_7_8, BreathingPattern.fromId("4_7_8"))
        assertEquals(BreathingPattern.COHERENT, BreathingPattern.fromId("invalid"))
    }

    @Test
    fun breathingEngine_tracksPhasesCyclesAndCompletionDeterministically() {
        val config = BreathingConfig(pattern = BreathingPattern.BOX, totalDurationSec = 32)
        assertEquals(2, config.estimatedTotalCycles())

        // t = 0s -> INHALE (4s)
        val s0 = BreathingEngine.evaluate(config, 0L)
        assertEquals(BreathingPhase.INHALE, s0.phase)
        assertEquals(0f, s0.phaseProgress, 1e-4f)
        assertEquals(0f, s0.smoothExpansion, 1e-4f)
        assertEquals(4, s0.phaseRemainingSec)
        assertEquals(0, s0.completedCycles)
        assertEquals(1, s0.currentCycle)
        assertFalse(s0.isCompleted)

        // t = 6s -> HOLD_IN (midpoint of 4..8s)
        val s6 = BreathingEngine.evaluate(config, 6_000L)
        assertEquals(BreathingPhase.HOLD_IN, s6.phase)
        assertEquals(0.5f, s6.phaseProgress, 1e-4f)
        assertEquals(1f, s6.smoothExpansion, 1e-4f)
        assertEquals(2, s6.phaseRemainingSec)

        // t = 10s -> EXHALE (midpoint of 8..12s)
        val s10 = BreathingEngine.evaluate(config, 10_000L)
        assertEquals(BreathingPhase.EXHALE, s10.phase)
        assertEquals(0.5f, s10.smoothExpansion, 1e-3f)

        // t = 14s -> HOLD_OUT (midpoint of 12..16s)
        val s14 = BreathingEngine.evaluate(config, 14_000L)
        assertEquals(BreathingPhase.HOLD_OUT, s14.phase)
        assertEquals(0f, s14.smoothExpansion, 1e-4f)

        // t = 16s -> start of cycle 2
        val s16 = BreathingEngine.evaluate(config, 16_000L)
        assertEquals(BreathingPhase.INHALE, s16.phase)
        assertEquals(1, s16.completedCycles)
        assertEquals(2, s16.currentCycle)
        assertEquals(0.5f, s16.sessionProgress, 1e-4f)

        // t >= 32s -> completed cleanly
        val sEnd = BreathingEngine.evaluate(config, 40_000L)
        assertTrue(sEnd.isCompleted)
        assertEquals(0L, sEnd.remainingMs)
        assertEquals(1f, sEnd.sessionProgress, 1e-4f)
        assertEquals(2, sEnd.completedCycles)
    }

    @Test
    fun breathingEngine_handlesNegativeElapsedUnlimitedAndNonFiniteExpansion() {
        val timed = BreathingConfig(pattern = BreathingPattern.COHERENT, totalDurationSec = 0)
        assertEquals(BREATHING_MIN_DURATION_SEC, timed.normalized().totalDurationSec)

        val negSnap = BreathingEngine.evaluate(timed, -5000L)
        assertEquals(0L, negSnap.elapsedMs)
        assertEquals(BreathingPhase.INHALE, negSnap.phase)
        assertTrue(negSnap.phaseProgress.isFinite())

        val unlimited = BreathingConfig(
            pattern = BreathingPattern.RELAX_4_7_8,
            totalDurationSec = BREATHING_UNLIMITED_DURATION_SEC
        )
        val longSnap = BreathingEngine.evaluate(unlimited, 3_600_000L)
        assertTrue(longSnap.isUnlimited)
        assertFalse(longSnap.isCompleted)
        assertEquals(0L, longSnap.remainingMs)
        assertEquals(0f, longSnap.sessionProgress, 1e-5f)
        assertTrue(longSnap.completedCycles > 180)

        assertEquals(0f, BreathingEngine.computeSmoothExpansion(BreathingPhase.INHALE, Float.NaN), 1e-5f)
        assertEquals(1f, BreathingEngine.computeSmoothExpansion(BreathingPhase.EXHALE, Float.NEGATIVE_INFINITY), 1e-5f)
        assertEquals(0f, BreathingEngine.computeSmoothExpansion(BreathingPhase.EXHALE, Float.POSITIVE_INFINITY), 1e-5f)
    }

    @Test
    fun breathingEngine_detectTransition_reportsPhaseCycleAndCompletion() {
        val config = BreathingConfig(pattern = BreathingPattern.COHERENT, totalDurationSec = 30)
        val s0 = BreathingEngine.evaluate(config, 0L)
        val tStart = BreathingEngine.detectTransition(null, s0)
        assertTrue(tStart.phaseChanged)
        assertEquals(GuidedHapticCue.BREATH_INHALE, tStart.suggestedHaptic)

        val s2 = BreathingEngine.evaluate(config, 2_000L)
        val tMid = BreathingEngine.detectTransition(s0, s2)
        assertFalse(tMid.phaseChanged)
        assertNull(tMid.suggestedHaptic)

        val s5 = BreathingEngine.evaluate(config, 5_000L)
        val tExhale = BreathingEngine.detectTransition(s2, s5)
        assertTrue(tExhale.phaseChanged)
        assertEquals(BreathingPhase.EXHALE, tExhale.newPhase)
        assertEquals(GuidedHapticCue.BREATH_EXHALE, tExhale.suggestedHaptic)

        val s10 = BreathingEngine.evaluate(config, 10_000L)
        val tCycle = BreathingEngine.detectTransition(s5, s10)
        assertTrue(tCycle.phaseChanged)
        assertTrue(tCycle.cycleCompleted)
        assertEquals(GuidedHapticCue.BREATH_INHALE, tCycle.suggestedHaptic)

        val sDone = BreathingEngine.evaluate(config, 30_000L)
        val tDone = BreathingEngine.detectTransition(s10, sDone)
        assertTrue(tDone.sessionCompleted)
        assertEquals(GuidedHapticCue.RITE_COMPLETE, tDone.suggestedHaptic)
    }

    @Test
    fun computeEffectiveBreathingDurationMs_andIsFinishingLastCycle_coverAllPatternsAndEdgeCases() {
        // Coerente 5-5 (ciclo 10s): durate a minuti interi già allineate -> nessuna estensione
        for (mins in 1..5) {
            val cfg = BreathingConfig(BreathingPattern.COHERENT, mins * 60)
            assertEquals(mins * 60_000L, computeEffectiveBreathingDurationMs(cfg))
            val atPlanned = BreathingEngine.evaluate(cfg, mins * 60_000L)
            assertTrue(atPlanned.isCompleted)
            assertFalse(atPlanned.isFinishingLastCycle)
        }

        // Box 4-4-4-4 (ciclo 16s):
        // 1m (60s -> rem 12s, manca 4s <= 10s) -> 64s
        // 2m (120s -> rem 8s, manca 8s <= 10s) -> 128s
        // 3m (180s -> rem 4s, manca 12s > 10s) -> 180s (nessuna estensione)
        // 4m (240s -> allineato) -> 240s
        // 5m (300s -> rem 12s, manca 4s <= 10s) -> 304s
        assertEquals(64_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.BOX, 60)))
        assertEquals(128_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.BOX, 120)))
        assertEquals(180_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.BOX, 180)))
        assertEquals(240_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.BOX, 240)))
        assertEquals(304_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.BOX, 300)))

        // 4-7-8 (ciclo 19s, inhale 4s):
        // 1m (60s -> rem 3s < inhale 4s) -> 60s
        // 2m (120s -> rem 6s, manca 13s > 10s) -> 120s
        // 3m (180s -> rem 9s, manca 10s <= 10s) -> 190s
        // 4m (240s -> rem 12s, manca 7s <= 10s) -> 247s
        // 5m (300s -> rem 15s, manca 4s <= 10s) -> 304s
        assertEquals(60_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.RELAX_4_7_8, 60)))
        assertEquals(120_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.RELAX_4_7_8, 120)))
        assertEquals(190_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.RELAX_4_7_8, 180)))
        assertEquals(247_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.RELAX_4_7_8, 240)))
        assertEquals(304_000L, computeEffectiveBreathingDurationMs(BreathingConfig(BreathingPattern.RELAX_4_7_8, 300)))

        // Sessione più corta di 1 ciclo -> nessuna estensione
        assertEquals(15_000L, computeEffectiveBreathingDurationMs(15_000L, BreathingPattern.RELAX_4_7_8))
        assertEquals(12_000L, computeEffectiveBreathingDurationMs(12_000L, BreathingPattern.BOX))

        // Sessione illimitata -> 0L e mai isFinishingLastCycle
        val unlimited = BreathingConfig(BreathingPattern.RELAX_4_7_8, BREATHING_UNLIMITED_DURATION_SEC)
        assertEquals(0L, computeEffectiveBreathingDurationMs(unlimited))
        val unlimSnap = BreathingEngine.evaluate(unlimited, 300_000L)
        assertFalse(unlimSnap.isFinishingLastCycle)
        assertFalse(unlimSnap.isCompleted)

        // Verifica transizione isFinishingLastCycle su 4-7-8 da 5m (300s -> 304s)
        val relax5m = BreathingConfig(BreathingPattern.RELAX_4_7_8, 300)
        val beforePlanned = BreathingEngine.evaluate(relax5m, 299_500L)
        assertFalse(beforePlanned.isFinishingLastCycle)
        assertFalse(beforePlanned.isCompleted)
        assertEquals(500L, beforePlanned.remainingMs)

        val atPlanned = BreathingEngine.evaluate(relax5m, 300_000L)
        assertTrue(atPlanned.isFinishingLastCycle)
        assertFalse(atPlanned.isCompleted)
        assertEquals(0L, atPlanned.remainingMs)
        assertEquals(BreathingPhase.EXHALE, atPlanned.phase)
        assertEquals(4, atPlanned.phaseRemainingSec)
        assertTrue(atPlanned.sessionProgress in 0.9f..0.999f)

        val midFinish = BreathingEngine.evaluate(relax5m, 302_500L)
        assertTrue(midFinish.isFinishingLastCycle)
        assertFalse(midFinish.isCompleted)
        assertEquals(0L, midFinish.remainingMs)
        assertTrue(midFinish.sessionProgress > atPlanned.sessionProgress && midFinish.sessionProgress < 1f)

        val finished = BreathingEngine.evaluate(relax5m, 304_000L)
        assertFalse(finished.isFinishingLastCycle)
        assertTrue(finished.isCompleted)
        assertEquals(0L, finished.remainingMs)
        assertEquals(1f, finished.sessionProgress, 1e-5f)
        assertEquals(16, finished.completedCycles)
    }

    @Test
    fun resolveBreathingCountdownNumber_respectsPhaseDurationThresholdsAndCeilSemantics() {
        // Fasi < 4s (2s, 3s): nessun conteggio
        for (dur in listOf(2, 3)) {
            for (rem in 0..dur) {
                assertNull("dur=$dur rem=$rem", resolveBreathingCountdownNumber(dur, rem))
            }
        }

        // Fase 4s: conta solo 2, 1
        assertNull(resolveBreathingCountdownNumber(4, 4))
        assertNull(resolveBreathingCountdownNumber(4, 3))
        assertEquals(2, resolveBreathingCountdownNumber(4, 2))
        assertEquals(1, resolveBreathingCountdownNumber(4, 1))
        assertNull(resolveBreathingCountdownNumber(4, 0))

        // Fasi 5s, 6s, 7s, 8s: conta solo 3, 2, 1
        for (dur in listOf(5, 6, 7, 8)) {
            for (rem in 4..dur) {
                assertNull("dur=$dur rem=$rem", resolveBreathingCountdownNumber(dur, rem))
            }
            assertEquals(3, resolveBreathingCountdownNumber(dur, 3))
            assertEquals(2, resolveBreathingCountdownNumber(dur, 2))
            assertEquals(1, resolveBreathingCountdownNumber(dur, 1))
            assertNull(resolveBreathingCountdownNumber(dur, 0))
        }

        // Verifica semantica ceil sui millisecondi tramite BreathingEngine.evaluate (Coerente 5s)
        val cfg = BreathingConfig(BreathingPattern.COHERENT, 60)
        val s1999 = BreathingEngine.evaluate(cfg, 1_999L) // phaseRemainingMs = 3001ms -> ceil = 4s
        assertEquals(4, s1999.phaseRemainingSec)
        assertNull(resolveBreathingCountdownNumber(s1999.phaseDurationSec, s1999.phaseRemainingSec))

        val s2000 = BreathingEngine.evaluate(cfg, 2_000L) // phaseRemainingMs = 3000ms -> ceil = 3s
        assertEquals(3, s2000.phaseRemainingSec)
        assertEquals(3, resolveBreathingCountdownNumber(s2000.phaseDurationSec, s2000.phaseRemainingSec))

        val s2999 = BreathingEngine.evaluate(cfg, 2_999L) // phaseRemainingMs = 2001ms -> ceil = 3s
        assertEquals(3, s2999.phaseRemainingSec)
        assertEquals(3, resolveBreathingCountdownNumber(s2999.phaseDurationSec, s2999.phaseRemainingSec))

        val s3000 = BreathingEngine.evaluate(cfg, 3_000L) // phaseRemainingMs = 2000ms -> ceil = 2s
        assertEquals(2, s3000.phaseRemainingSec)
        assertEquals(2, resolveBreathingCountdownNumber(s3000.phaseDurationSec, s3000.phaseRemainingSec))

        val s4000 = BreathingEngine.evaluate(cfg, 4_000L) // phaseRemainingMs = 1000ms -> ceil = 1s
        assertEquals(1, s4000.phaseRemainingSec)
        assertEquals(1, resolveBreathingCountdownNumber(s4000.phaseDurationSec, s4000.phaseRemainingSec))

        val s4900 = BreathingEngine.evaluate(cfg, 4_900L) // phaseRemainingMs = 100ms -> ceil = 1s
        assertEquals(1, s4900.phaseRemainingSec)
        assertEquals(1, resolveBreathingCountdownNumber(s4900.phaseDurationSec, s4900.phaseRemainingSec))
    }

    @Test
    fun breathingEngine_mapsHoldInAndHoldOutToDistinctHapticsAndWaveforms() {
        val box = BreathingConfig(BreathingPattern.BOX, 64)
        val sInhale = BreathingEngine.evaluate(box, 0L)
        val sHoldIn = BreathingEngine.evaluate(box, 4_000L)
        val sExhale = BreathingEngine.evaluate(box, 8_000L)
        val sHoldOut = BreathingEngine.evaluate(box, 12_000L)

        assertEquals(GuidedHapticCue.BREATH_INHALE, BreathingEngine.detectTransition(null, sInhale).suggestedHaptic)
        assertEquals(GuidedHapticCue.BREATH_HOLD, BreathingEngine.detectTransition(sInhale, sHoldIn).suggestedHaptic)
        assertEquals(GuidedHapticCue.BREATH_EXHALE, BreathingEngine.detectTransition(sHoldIn, sExhale).suggestedHaptic)
        assertEquals(GuidedHapticCue.BREATH_HOLD_OUT, BreathingEngine.detectTransition(sExhale, sHoldOut).suggestedHaptic)

        val holdInAmp = buildGuidedHapticWaveform(GuidedHapticCue.BREATH_HOLD, hasAmplitudeControl = true)
        val holdOutAmp = buildGuidedHapticWaveform(GuidedHapticCue.BREATH_HOLD_OUT, hasAmplitudeControl = true)
        assertEquals(1, holdInAmp.timings.size)
        assertEquals(3, holdOutAmp.timings.size)
        assertEquals(0, holdOutAmp.amplitudes!![1])

        val holdInFallback = buildGuidedHapticWaveform(GuidedHapticCue.BREATH_HOLD, hasAmplitudeControl = false)
        val holdOutFallback = buildGuidedHapticWaveform(GuidedHapticCue.BREATH_HOLD_OUT, hasAmplitudeControl = false)
        assertEquals(2, holdInFallback.timings.size)
        assertEquals(4, holdOutFallback.timings.size)
    }

    // --- FiveRitesEngine ---

    @Test
    fun fiveRitesReps_enforcesOddProgressionWithinThreeToTwentyOne() {
        assertEquals(listOf(3, 5, 7, 9, 11, 13, 15, 17, 19, 21), FIVE_RITES_VALID_REPS)
        assertEquals(3, normalizeRiteReps(-10))
        assertEquals(3, normalizeRiteReps(0))
        assertEquals(3, normalizeRiteReps(2))
        assertEquals(3, normalizeRiteReps(3))
        assertEquals(3, normalizeRiteReps(4))
        assertEquals(5, normalizeRiteReps(5))
        assertEquals(5, normalizeRiteReps(6))
        assertEquals(19, normalizeRiteReps(20))
        assertEquals(21, normalizeRiteReps(21))
        assertEquals(21, normalizeRiteReps(99))

        assertEquals(5, nextRiteReps(3))
        assertEquals(21, nextRiteReps(21))
        assertEquals(3, previousRiteReps(3))
        assertEquals(19, previousRiteReps(21))
    }

    @Test
    fun fiveRitesEngine_skipRiteOne_startsAtRiteTwoAndExcludesRiteOneFromMask() {
        val config = FiveRitesConfig(
            targetReps = 5,
            riteOneMode = RiteOneMode.SKIP,
            repCadenceSec = 4,
            restBetweenRitesSec = 10
        )
        assertEquals(4, config.activeRites().size)
        assertEquals(TibetanRite.RITE_2, config.activeRites().first())
        assertEquals(0L, config.durationForRiteMs(TibetanRite.RITE_1))
        assertNull(FiveRitesEngine.elapsedMsForRiteStart(config, TibetanRite.RITE_1))
        assertEquals(0L, FiveRitesEngine.elapsedMsForRiteStart(config, TibetanRite.RITE_2))

        // 4 rites * (5 * 4s = 20s) + 3 rests * 10s = 80s + 30s = 110s
        assertEquals(110_000L, config.totalDurationMs())

        val start = FiveRitesEngine.evaluate(config, 0L)
        assertEquals(FiveRitesStage.ACTIVE_RITE, start.stage)
        assertEquals(TibetanRite.RITE_2, start.currentRite)
        assertEquals(4, start.totalActiveRites)
        assertEquals(1, start.currentRep)

        // During first rest (after Rite 2 completes at 20s)
        val rest = FiveRitesEngine.evaluate(config, 25_000L)
        assertEquals(FiveRitesStage.REST, rest.stage)
        assertEquals(TibetanRite.RITE_3, rest.nextRite)
        assertTrue(rest.isRiteCompleted(TibetanRite.RITE_2))
        assertFalse(rest.isRiteCompleted(TibetanRite.RITE_1))

        val end = FiveRitesEngine.evaluate(config, 110_000L)
        assertTrue(end.isCompleted)
        assertFalse(end.isRiteCompleted(TibetanRite.RITE_1))
        assertTrue(end.isRiteCompleted(TibetanRite.RITE_2))
        assertTrue(end.isRiteCompleted(TibetanRite.RITE_5))
    }

    @Test
    fun fiveRitesEngine_timedRiteOne_andZeroRest_transitionCleanly() {
        val config = FiveRitesConfig(
            targetReps = 3,
            riteOneMode = RiteOneMode.TIMED,
            riteOneDurationSec = 15,
            repCadenceSec = 5,
            restBetweenRitesSec = 0
        )
        // Rite 1 = 15s, Rites 2..5 = 4 * (3 * 5s) = 60s -> total 75s
        assertEquals(75_000L, config.totalDurationMs())

        val r1 = FiveRitesEngine.evaluate(config, 7_500L)
        assertEquals(TibetanRite.RITE_1, r1.currentRite)
        assertTrue(r1.isTimedRite)
        assertEquals(0, r1.targetReps)
        assertEquals(MovementDirection.CONTINUOUS_SPIN, r1.movementDirection)

        // At 15s with zero rest -> immediately starts Rite 2
        val r2Start = FiveRitesEngine.evaluate(config, 15_000L)
        assertEquals(FiveRitesStage.ACTIVE_RITE, r2Start.stage)
        assertEquals(TibetanRite.RITE_2, r2Start.currentRite)
        assertTrue(r2Start.isRiteCompleted(TibetanRite.RITE_1))

        val trans = FiveRitesEngine.detectTransition(r1, r2Start, config)
        assertTrue(trans.events.contains(FiveRitesEvent.RITE_COMPLETED))
        assertTrue(trans.events.contains(FiveRitesEvent.RITE_STARTED))
        assertTrue(trans.shouldPlayIntermediateBell)
        assertEquals(GuidedHapticCue.RITE_COMPLETE, trans.suggestedHaptic)
        assertTrue(trans.ttsCue is FiveRitesTtsCue.StartRite)
    }

    @Test
    fun fiveRitesEngine_movementCurveAndStageTransitions_areSmoothAndNaNFree() {
        // Check non-linear curve bounds and shape
        assertEquals(0f, FiveRitesEngine.computeRepMovementPhase(0f), 1e-5f)
        assertEquals(1f, FiveRitesEngine.computeRepMovementPhase(0.45f), 1e-4f)
        assertEquals(1f, FiveRitesEngine.computeRepMovementPhase(0.50f), 1e-4f)
        assertEquals(1f, FiveRitesEngine.computeRepMovementPhase(0.55f), 1e-4f)
        assertEquals(0f, FiveRitesEngine.computeRepMovementPhase(0.95f), 1e-4f)
        assertEquals(0f, FiveRitesEngine.computeRepMovementPhase(1.0f), 1e-4f)

        // Non-linear acceleration check: cosine ease-in-out at quarter ascent is < 0.25 (slower gentle start)
        val earlyAscent = FiveRitesEngine.computeRepMovementPhase(0.45f * 0.25f)
        assertTrue("Expected smooth ease-in < 0.25, was $earlyAscent", earlyAscent in 0.05f..0.24f)

        // NaN & extreme inputs
        for (bad in listOf(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, -10f, 10f)) {
            val v = FiveRitesEngine.computeRepMovementPhase(bad)
            assertTrue("Non-finite movementPhase for $bad: $v", v.isFinite() && v in 0f..1f)
        }

        val config = FiveRitesConfig(
            targetReps = 3,
            riteOneMode = RiteOneMode.REPS,
            repCadenceSec = 6,
            restBetweenRitesSec = 10
        )
        // Jump helper
        val rite2Start = FiveRitesEngine.elapsedMsForRiteStart(config, TibetanRite.RITE_2)
        assertEquals(28_000L, rite2Start) // 18s rite1 + 10s rest
        assertEquals(18_000L, FiveRitesEngine.elapsedMsForNextStage(config, 5_000L))
        assertEquals(28_000L, FiveRitesEngine.elapsedMsForNextStage(config, 20_000L))

        // Verify rep peak and rep increment cues on Rite 2
        val rep1Rise = FiveRitesEngine.evaluate(config, 28_000L + 1_000L)
        val rep1Peak = FiveRitesEngine.evaluate(config, 28_000L + 3_000L)
        val peakTrans = FiveRitesEngine.detectTransition(rep1Rise, rep1Peak, config)
        assertTrue(peakTrans.events.contains(FiveRitesEvent.REP_PEAK))
        assertEquals(GuidedHapticCue.RITE_PHASE_PEAK, peakTrans.suggestedHaptic)

        val rep2Start = FiveRitesEngine.evaluate(config, 28_000L + 6_000L)
        val repTrans = FiveRitesEngine.detectTransition(rep1Peak, rep2Start, config)
        assertTrue(repTrans.events.contains(FiveRitesEvent.REP_STARTED))
        assertEquals(GuidedHapticCue.RITE_REP_BEAT, repTrans.suggestedHaptic)
        assertEquals(
            FiveRitesTtsCue.CountRep(TibetanRite.RITE_2, rep = 2, isLastRep = false),
            repTrans.ttsCue
        )

        // Negative elapsed clamping & end-bell completion trigger
        val negSnap = FiveRitesEngine.evaluate(config, -999L)
        assertEquals(0L, negSnap.elapsedMs)
        val doneSnap = FiveRitesEngine.evaluate(config, config.totalDurationMs() + 5000L)
        val doneTrans = FiveRitesEngine.detectTransition(rep2Start, doneSnap, config)
        assertTrue(doneTrans.shouldPlayEndBell)
        assertEquals(FiveRitesTtsCue.SessionComplete, doneTrans.ttsCue)
    }

    @Test
    fun fiveRitesEngine_restPrepareSubPhase_activatesOnlyWhenRestAtLeast8sAndEmitsCountRep1() {
        val longRestConfig = FiveRitesConfig(
            targetReps = 3,
            riteOneMode = RiteOneMode.REPS,
            repCadenceSec = 5,
            restBetweenRitesSec = 15
        )
        // Rite 1 start (previous == null): StartRite + queued CountRep(1)
        val r1Start = FiveRitesEngine.evaluate(longRestConfig, 0L)
        val r1StartTrans = FiveRitesEngine.detectTransition(null, r1Start, longRestConfig)
        assertTrue(r1StartTrans.ttsCue is FiveRitesTtsCue.StartRite)
        assertEquals(
            FiveRitesTtsCue.CountRep(TibetanRite.RITE_1, rep = 1, isLastRep = false),
            r1StartTrans.followUpTtsCue
        )

        // Rite 1 ends at 15_000ms -> 15s REST (15_000..30_000ms)
        val restEarly = FiveRitesEngine.evaluate(longRestConfig, 17_000L)
        assertEquals(FiveRitesStage.REST, restEarly.stage)
        assertFalse(restEarly.isRestPreparing)

        val restBefore4s = FiveRitesEngine.evaluate(longRestConfig, 25_950L)
        assertEquals(5, restBefore4s.stageRemainingSec)
        assertFalse(restBefore4s.isRestPreparing)

        val restAt4s = FiveRitesEngine.evaluate(longRestConfig, 26_000L)
        assertEquals(4, restAt4s.stageRemainingSec)
        assertTrue(restAt4s.isRestPreparing)

        val prepTrans = FiveRitesEngine.detectTransition(restBefore4s, restAt4s, longRestConfig)
        assertTrue(prepTrans.events.contains(FiveRitesEvent.REST_PREPARE_STARTED))
        assertEquals(GuidedHapticCue.REST_PREPARE, prepTrans.suggestedHaptic)
        assertEquals(FiveRitesTtsCue.PrepareNextRite(TibetanRite.RITE_2), prepTrans.ttsCue)
        assertNull(prepTrans.followUpTtsCue)

        // Automatic end of REST after isRestPreparing -> direct CountRep(1), no duplicate StartRite
        val restLastTick = FiveRitesEngine.evaluate(longRestConfig, 29_950L)
        assertTrue(restLastTick.isRestPreparing)
        val r2Start = FiveRitesEngine.evaluate(longRestConfig, 30_000L)
        val autoR2Trans = FiveRitesEngine.detectTransition(restLastTick, r2Start, longRestConfig)
        assertTrue(autoR2Trans.events.contains(FiveRitesEvent.REST_ENDED))
        assertTrue(autoR2Trans.events.contains(FiveRitesEvent.RITE_STARTED))
        assertEquals(GuidedHapticCue.REST_END, autoR2Trans.suggestedHaptic)
        assertEquals(
            FiveRitesTtsCue.CountRep(TibetanRite.RITE_2, rep = 1, isLastRep = false),
            autoR2Trans.ttsCue
        )
        assertNull(autoR2Trans.followUpTtsCue)

        // Manual skip from early REST (before last 4s) -> StartRite + queued CountRep(1)
        val skipR2Trans = FiveRitesEngine.detectTransition(restEarly, r2Start, longRestConfig)
        assertTrue(skipR2Trans.ttsCue is FiveRitesTtsCue.StartRite)
        assertEquals(
            FiveRitesTtsCue.CountRep(TibetanRite.RITE_2, rep = 1, isLastRep = false),
            skipR2Trans.followUpTtsCue
        )

        // Short rest (5s < 8s): never activates isRestPreparing, emits StartRite + CountRep(1)
        val shortRestConfig = longRestConfig.copy(restBetweenRitesSec = 5)
        val shortRestStart = FiveRitesEngine.evaluate(shortRestConfig, 15_000L)
        val shortRestEnd = FiveRitesEngine.evaluate(shortRestConfig, 19_950L)
        assertFalse(shortRestStart.isRestPreparing)
        assertFalse(shortRestEnd.isRestPreparing)
        val shortRestMidTrans = FiveRitesEngine.detectTransition(shortRestStart, shortRestEnd, shortRestConfig)
        assertFalse(shortRestMidTrans.events.contains(FiveRitesEvent.REST_PREPARE_STARTED))

        val shortR2Start = FiveRitesEngine.evaluate(shortRestConfig, 20_000L)
        val shortR2Trans = FiveRitesEngine.detectTransition(shortRestEnd, shortR2Start, shortRestConfig)
        assertTrue(shortR2Trans.ttsCue is FiveRitesTtsCue.StartRite)
        assertEquals(
            FiveRitesTtsCue.CountRep(TibetanRite.RITE_2, rep = 1, isLastRep = false),
            shortR2Trans.followUpTtsCue
        )

        // Zero rest (0s): direct Rite 1 -> Rite 2 emits StartRite + CountRep(1)
        val zeroRestConfig = longRestConfig.copy(restBetweenRitesSec = 0)
        val zeroR1Last = FiveRitesEngine.evaluate(zeroRestConfig, 14_950L)
        val zeroR2Start = FiveRitesEngine.evaluate(zeroRestConfig, 15_000L)
        val zeroR2Trans = FiveRitesEngine.detectTransition(zeroR1Last, zeroR2Start, zeroRestConfig)
        assertTrue(zeroR2Trans.ttsCue is FiveRitesTtsCue.StartRite)
        assertEquals(
            FiveRitesTtsCue.CountRep(TibetanRite.RITE_2, rep = 1, isLastRep = false),
            zeroR2Trans.followUpTtsCue
        )
    }

    // --- PoseModel & PoseLibrary ---

    @Test
    fun poseLibrary_allRitesAndSamples_produceFiniteNormalizedSilhouettes() {
        val samplePhases = listOf(
            -1f, 0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1f, 2f,
            Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY
        )

        for (rite in TibetanRite.entries) {
            for (phase in samplePhases) {
                val pose = PoseLibrary.evaluateRitePose(rite, phase)
                assertPoseValid("Rite ${rite.number} @ $phase", pose)
            }
        }

        for (breath in listOf(-0.5f, 0f, 0.5f, 1f, 1.5f, Float.NaN)) {
            val restPose = PoseLibrary.neutralStandingPose(breath)
            assertPoseValid("Neutral @ $breath", restPose)
            val handsOnHips = PoseLibrary.restHandsOnHipsPose(breath)
            assertPoseValid("HandsOnHips @ $breath", handsOnHips)
            assertTrue(
                "Left elbow should flare outward of hip",
                handsOnHips.farArm.mid.x < handsOnHips.farArm.end.x
            )
            assertTrue(
                "Right elbow should flare outward of hip",
                handsOnHips.nearArm.mid.x > handsOnHips.nearArm.end.x
            )
        }
    }

    @Test
    fun poseLibrary_angularLimbInterpolation_preservesBoneLengthsDuringLargeRotations() {
        // Rite 2 swings legs 90 degrees from horizontal to vertical.
        // Cartesian lerp would shrink thigh length to ~70.7% at t = 0.5; angular lerp preserves length!
        val start = PoseLibrary.evaluateRitePose(TibetanRite.RITE_2, 0f)
        val mid = PoseLibrary.evaluateRitePose(TibetanRite.RITE_2, 0.5f)
        val peak = PoseLibrary.evaluateRitePose(TibetanRite.RITE_2, 1f)

        val startThigh = boneLength(start.nearLeg.root, start.nearLeg.mid)
        val midThigh = boneLength(mid.nearLeg.root, mid.nearLeg.mid)
        val peakThigh = boneLength(peak.nearLeg.root, peak.nearLeg.mid)
        val expectedMidThigh = (startThigh + peakThigh) / 2.0

        assertEquals(
            "Thigh length should stay anatomically preserved at t=0.5",
            expectedMidThigh,
            midThigh,
            0.005
        )

        val startShin = boneLength(start.nearLeg.mid, start.nearLeg.end)
        val midShin = boneLength(mid.nearLeg.mid, mid.nearLeg.end)
        val peakShin = boneLength(peak.nearLeg.mid, peak.nearLeg.end)
        val expectedMidShin = (startShin + peakShin) / 2.0

        assertEquals(
            "Shin length should stay anatomically preserved at t=0.5",
            expectedMidShin,
            midShin,
            0.005
        )
    }

    @Test
    fun poseLibrary_rite1Spin_updatesPerspectiveWidthAndDepthOrder() {
        val front = PoseLibrary.evaluateRitePose(TibetanRite.RITE_1, 0f)
        val sideQuarter = PoseLibrary.evaluateRitePose(TibetanRite.RITE_1, 0.25f)
        val sideThreeQuarters = PoseLibrary.evaluateRitePose(TibetanRite.RITE_1, 0.75f)

        assertTrue(
            "Torso should visually narrow when turning sideways",
            sideQuarter.torsoWidthScale < front.torsoWidthScale
        )
        // Hands converge horizontally toward center at 90° and 270°
        assertTrue(abs(sideQuarter.nearArm.end.x - 0.5f) < 0.02f)
        assertTrue(abs(sideThreeQuarters.nearArm.end.x - 0.5f) < 0.02f)
        // Near arm lifts slightly differently from far arm due to 3D depth cue
        assertTrue(sideQuarter.nearArm.end.y != sideQuarter.farArm.end.y)
    }

    @Test
    fun poseLibrary_rite3_locksKneesAndToesOnMatAndDrivesPelvisForward() {
        val start = PoseLibrary.evaluateRitePose(TibetanRite.RITE_3, 0f)
        val mid = PoseLibrary.evaluateRitePose(TibetanRite.RITE_3, 0.5f)
        val peak = PoseLibrary.evaluateRitePose(TibetanRite.RITE_3, 1f)

        // Knees, ankles, and curled toes remain completely planted on the mat across the whole motion
        for (sample in listOf(mid, peak)) {
            assertEquals(start.nearLeg.mid.x, sample.nearLeg.mid.x, 1e-4f)
            assertEquals(start.nearLeg.mid.y, sample.nearLeg.mid.y, 1e-4f)
            assertEquals(start.nearLeg.end.x, sample.nearLeg.end.x, 1e-4f)
            assertEquals(start.nearLeg.end.y, sample.nearLeg.end.y, 1e-4f)
            val startTip = requireNotNull(start.nearLeg.tip)
            val sampleTip = requireNotNull(sample.nearLeg.tip)
            assertEquals(startTip.x, sampleTip.x, 1e-4f)
            assertEquals(startTip.y, sampleTip.y, 1e-4f)
        }

        // Clear forward pelvic thrust driven by thigh rotation around fixed knees
        val pelvisForwardShift = peak.pelvis.x - start.pelvis.x
        assertTrue(
            "Expected unmistakable forward pelvis shift >= 0.09, was $pelvisForwardShift",
            pelvisForwardShift >= 0.09f
        )
        assertTrue("Mid pelvis should advance monotonically", mid.pelvis.x in start.pelvis.x..peak.pelvis.x)

        // Head traces a clean overhead arc (higher at t=0.5 than at peak) instead of cutting across torso
        assertTrue(
            "Head should rise overhead at mid-motion (midY=${mid.headCenter.y}, peakY=${peak.headCenter.y})",
            mid.headCenter.y < peak.headCenter.y - 0.05f
        )

        // Spine segment length remains constant (no artificial compression)
        val startLumbar = boneLength(start.pelvis, start.lowerBack)
        val midLumbar = boneLength(mid.pelvis, mid.lowerBack)
        val peakLumbar = boneLength(peak.pelvis, peak.lowerBack)
        assertEquals(startLumbar, midLumbar, 0.002)
        assertEquals(startLumbar, peakLumbar, 0.002)
    }

    @Test
    fun poseLibrary_rite4_locksHandsAndAnklesOnMatAndPreservesLegBoneLengths() {
        val start = PoseLibrary.evaluateRitePose(TibetanRite.RITE_4, 0f)
        val mid = PoseLibrary.evaluateRitePose(TibetanRite.RITE_4, 0.5f)
        val peak = PoseLibrary.evaluateRitePose(TibetanRite.RITE_4, 1f)

        // Hands and ankles remain fixed on the mat throughout the tabletop lift
        for (sample in listOf(mid, peak)) {
            assertEquals(start.nearArm.end.x, sample.nearArm.end.x, 1e-4f)
            assertEquals(start.nearArm.end.y, sample.nearArm.end.y, 1e-4f)
            assertEquals(start.nearLeg.end.x, sample.nearLeg.end.x, 1e-4f)
            assertEquals(start.nearLeg.end.y, sample.nearLeg.end.y, 1e-4f)
        }

        // Pelvis lifts clearly from seated to horizontal tabletop
        assertTrue(
            "Pelvis should rise decisively into tabletop",
            peak.pelvis.y < start.pelvis.y - 0.15f
        )
        assertTrue(
            "Pelvis should advance toward knees in tabletop",
            peak.pelvis.x > start.pelvis.x + 0.15f
        )

        // Two-bone IK preserves thigh and shin lengths across the motion
        val startThigh = boneLength(start.nearLeg.root, start.nearLeg.mid)
        val midThigh = boneLength(mid.nearLeg.root, mid.nearLeg.mid)
        val peakThigh = boneLength(peak.nearLeg.root, peak.nearLeg.mid)
        assertEquals(startThigh, midThigh, 0.004)
        assertEquals(startThigh, peakThigh, 0.004)
    }

    private fun boneLength(a: PosePoint, b: PosePoint): Double =
        hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())

    private fun assertPoseValid(label: String, pose: BodySilhouettePose) {
        assertEquals("$label: spine must have 4 points", 4, pose.spine.size)
        assertTrue("$label: headRadius invalid (${pose.headRadius})", pose.headRadius.isFinite() && pose.headRadius in 0.01f..0.2f)
        assertTrue("$label: groundY invalid (${pose.groundY})", pose.groundY.isFinite() && pose.groundY in 0f..1f)
        assertTrue("$label: farLayerAlpha invalid", pose.farLayerAlpha.isFinite() && pose.farLayerAlpha in 0f..1f)
        assertTrue("$label: torsoWidthScale invalid", pose.torsoWidthScale.isFinite() && pose.torsoWidthScale in 0.1f..1.5f)

        for (pt in pose.allPoints()) {
            assertTrue("$label: point x out of range (${pt.x})", pt.x.isFinite() && pt.x in 0f..1f)
            assertTrue("$label: point y out of range (${pt.y})", pt.y.isFinite() && pt.y in 0f..1f)
        }
    }
}
