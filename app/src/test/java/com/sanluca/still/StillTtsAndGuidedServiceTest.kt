package com.sanluca.still

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import com.sanluca.still.core.BREATHING_UNLIMITED_DURATION_SEC
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingEngine
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.RiteOneMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class StillTtsAndGuidedServiceTest {

    @Test
    fun resolveTtsLocale_keepsSupportedLanguagesAndFallsBackToEnglish() {
        assertEquals("it", resolveTtsLocaleForAppLanguage(Locale.ITALY).language)
        assertEquals("IT", resolveTtsLocaleForAppLanguage(Locale.ITALY).country)
        assertEquals("en", resolveTtsLocaleForAppLanguage(Locale.UK).language)
        assertEquals("GB", resolveTtsLocaleForAppLanguage(Locale.UK).country)
        assertEquals("es", resolveTtsLocaleForAppLanguage(Locale.forLanguageTag("es-ES")).language)
        assertEquals("fr", resolveTtsLocaleForAppLanguage(Locale.FRANCE).language)
        assertEquals("de", resolveTtsLocaleForAppLanguage(Locale.GERMANY).language)

        // Lingue non localizzate in strings.xml usano values/strings.xml (EN)
        assertEquals(Locale.ENGLISH, resolveTtsLocaleForAppLanguage(Locale.JAPAN))
        assertEquals(Locale.ENGLISH, resolveTtsLocaleForAppLanguage(Locale.forLanguageTag("pl-PL")))
    }

    @Test
    fun selectBestOfflineVoice_neverSelectsNetworkOrUninstalledVoices() {
        val candidates = listOf(
            OfflineVoiceDescriptor(
                name = "it-IT-network-high",
                language = "it",
                country = "IT",
                isNetworkRequired = true,
                isInstalled = true,
                quality = 500,
                latency = 100
            ),
            OfflineVoiceDescriptor(
                name = "it-IT-local-missing",
                language = "it",
                country = "IT",
                isNetworkRequired = false,
                isInstalled = false,
                quality = 500,
                latency = 100
            ),
            OfflineVoiceDescriptor(
                name = "it-IT-local-normal",
                language = "it",
                country = "IT",
                isNetworkRequired = false,
                isInstalled = true,
                quality = 300,
                latency = 200
            ),
            OfflineVoiceDescriptor(
                name = "it-IT-local-high",
                language = "it",
                country = "IT",
                isNetworkRequired = false,
                isInstalled = true,
                quality = 400,
                latency = 250
            )
        )

        assertEquals("it-IT-local-high", selectBestOfflineVoice(candidates, Locale.ITALY))
    }

    @Test
    fun selectBestOfflineVoice_prefersCountryMatchAndReturnsNullWhenOnlyNetworkAvailable() {
        val candidates = listOf(
            OfflineVoiceDescriptor("en-US-local", "en", "US", isNetworkRequired = false, isInstalled = true, quality = 400, latency = 200),
            OfflineVoiceDescriptor("en-GB-local", "en", "GB", isNetworkRequired = false, isInstalled = true, quality = 300, latency = 200),
            OfflineVoiceDescriptor("fr-FR-net", "fr", "FR", isNetworkRequired = true, isInstalled = true, quality = 500, latency = 100)
        )

        assertEquals("en-GB-local", selectBestOfflineVoice(candidates, Locale.UK))
        assertEquals("en-US-local", selectBestOfflineVoice(candidates, Locale.US))
        assertNull(selectBestOfflineVoice(candidates, Locale.FRANCE))
    }

    @Test
    fun computeTtsGain_isBoundedAndMonotonic() {
        assertEquals(0f, computeTtsGain(0), 0.0001f)
        assertEquals(0f, computeTtsGain(-20), 0.0001f)
        assertEquals(1f, computeTtsGain(100), 0.0001f)
        assertEquals(1f, computeTtsGain(150), 0.0001f)

        val low = computeTtsGain(25)
        val mid = computeTtsGain(50)
        val high = computeTtsGain(80)
        assertTrue(low in 0.2f..0.4f)
        assertTrue(low < mid && mid < high && high < 1f)
    }

    @Test
    fun ttsSpeakingTracker_emitsBalancedTransitionsUnderOverlapAndClear() {
        val events = mutableListOf<Boolean>()
        val tracker = TtsSpeakingTracker { events.add(it) }

        tracker.onStart("u1")
        tracker.onStart("u2")
        assertTrue(tracker.isSpeaking())
        assertEquals(listOf(true), events)

        tracker.onFinish("u1")
        assertTrue(tracker.isSpeaking())
        assertEquals(listOf(true), events)

        tracker.onFinish("u2")
        assertFalse(tracker.isSpeaking())
        assertEquals(listOf(true, false), events)

        // Finish duplicati o sconosciuti non generano falsi callback
        tracker.onFinish("u2")
        tracker.onFinish("unknown")
        assertEquals(listOf(true, false), events)

        // clearAll forza il rilascio una sola volta
        tracker.onStart("u3")
        tracker.clearAll()
        tracker.clearAll()
        assertFalse(tracker.isSpeaking())
        assertEquals(listOf(true, false, true, false), events)
    }

    @Test
    fun ambientDuckingCoordinator_handlesConcurrentGongAndTtsCleanly() {
        val duckEvents = mutableListOf<Boolean>()
        val coordinator = AmbientDuckingCoordinator { duckEvents.add(it) }

        coordinator.acquire() // gong
        coordinator.acquire() // tts
        assertTrue(coordinator.isDucked())
        assertEquals(listOf(true), duckEvents)

        coordinator.release() // tts termina ma gong ancora attivo
        assertTrue(coordinator.isDucked())
        assertEquals(listOf(true), duckEvents)

        coordinator.release() // gong termina
        assertFalse(coordinator.isDucked())
        assertEquals(listOf(true, false), duckEvents)

        // Extra release non va sotto zero
        coordinator.release()
        assertFalse(coordinator.isDucked())
        assertEquals(listOf(true, false), duckEvents)

        // Reset sblocca anche sorgenti multiple attive
        coordinator.acquire()
        coordinator.acquire()
        coordinator.reset()
        coordinator.reset()
        assertFalse(coordinator.isDucked())
        assertEquals(listOf(true, false, true, false), duckEvents)
    }

    @Test
    fun computePlannedGuidedSessionSeconds_includesFollowUpAndHandlesUnlimited() {
        val timedBreathing = BreathingConfig(pattern = BreathingPattern.BOX, totalDurationSec = 180)
        assertEquals(
            180,
            computePlannedGuidedSessionSeconds(PracticeMode.BREATHING, timedBreathing, FiveRitesConfig(), 0)
        )
        assertEquals(
            480,
            computePlannedGuidedSessionSeconds(PracticeMode.BREATHING, timedBreathing, FiveRitesConfig(), 300)
        )

        val unlimitedBreathing = BreathingConfig(
            pattern = BreathingPattern.COHERENT,
            totalDurationSec = BREATHING_UNLIMITED_DURATION_SEC
        )
        assertEquals(
            -1,
            computePlannedGuidedSessionSeconds(PracticeMode.BREATHING, unlimitedBreathing, FiveRitesConfig(), 300)
        )

        // 5 Riti (salta Rito 1 -> 4 riti * 3 rep * 5s = 60s + 3 pause * 10s = 90s) + 120s meditazione = 210s
        val ritesConfig = FiveRitesConfig(
            targetReps = 3,
            riteOneMode = RiteOneMode.SKIP,
            repCadenceSec = 5,
            restBetweenRitesSec = 10
        )
        assertEquals(
            90,
            computePlannedGuidedSessionSeconds(PracticeMode.FIVE_RITES, timedBreathing, ritesConfig, 0)
        )
        assertEquals(
            210,
            computePlannedGuidedSessionSeconds(PracticeMode.FIVE_RITES, timedBreathing, ritesConfig, 120)
        )
    }

    @Test
    fun computeGuidedWakeLockTimeoutMs_andDefaultTimerState_areBackwardCompatible() {
        val margin = 15 * 60 * 1000L
        assertEquals(
            (300 + 10) * 1000L + margin,
            computeGuidedWakeLockTimeoutMs(plannedSeconds = 300, prepSeconds = 10, marginMs = margin)
        )
        assertEquals(
            10 * 1000L + margin,
            computeGuidedWakeLockTimeoutMs(plannedSeconds = -1, prepSeconds = 10, marginMs = margin)
        )

        val defaultState = StillTimerState()
        assertEquals(PracticeMode.MEDITATION, defaultState.practiceMode)
        assertNull(defaultState.breathingSnapshot)
        assertNull(defaultState.fiveRitesSnapshot)
        assertEquals(0L, defaultState.guidedElapsedMs)
        assertEquals(0, defaultState.followUpMeditationSeconds)
        assertFalse(defaultState.isChainedMeditation)
        assertFalse(defaultState.isGuidedCompleted)
    }

    @Test
    fun computeSessionDurationSecondsForSave_handlesGuidedAndChainedSessions() {
        // Respirazione fermata a 145s (senza overtime)
        assertEquals(
            145,
            computeSessionDurationSecondsForSave(
                practiceMode = PracticeMode.BREATHING,
                activeSessionPlannedSeconds = 300,
                timeLeftInSeconds = 155,
                isOvertime = false,
                overtimeSeconds = 0,
                guidedElapsedMs = 145_400L,
                isChainedMeditation = false,
                includeExtra = false
            )
        )

        // 5 Riti completati (240s) + 35s di overtime inclusi / esclusi
        assertEquals(
            275,
            computeSessionDurationSecondsForSave(
                practiceMode = PracticeMode.FIVE_RITES,
                activeSessionPlannedSeconds = 240,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 35,
                guidedElapsedMs = 240_000L,
                isChainedMeditation = false,
                includeExtra = true
            )
        )
        assertEquals(
            240,
            computeSessionDurationSecondsForSave(
                practiceMode = PracticeMode.FIVE_RITES,
                activeSessionPlannedSeconds = 240,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 35,
                guidedElapsedMs = 240_000L,
                isChainedMeditation = false,
                includeExtra = false
            )
        )

        // 5 Riti (240s) + meditazione concatenata (300s) -> totale pianificato 540s, in overtime +60s
        assertEquals(
            600,
            computeSessionDurationSecondsForSave(
                practiceMode = PracticeMode.FIVE_RITES,
                activeSessionPlannedSeconds = 540,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 60,
                guidedElapsedMs = 240_000L,
                isChainedMeditation = true,
                includeExtra = true
            )
        )
    }

    @Test
    fun computeCenterStageProgress_usesChainedMeditationDurationDuringChainedPhase() {
        // 5 Riti (300s) + Meditazione (600s) -> totale 900s, ma la meditazione parte da 600/600 = 100%
        assertEquals(
            1.0f,
            computeCenterStageProgress(
                activeSessionPlannedSeconds = 900,
                timeLeftInSeconds = 600,
                isChainedMeditation = true,
                chainedMeditationPlannedSeconds = 600
            ),
            1e-4f
        )
        // A metà meditazione concatenata (300s rimanenti su 600s) -> 50%
        assertEquals(
            0.5f,
            computeCenterStageProgress(
                activeSessionPlannedSeconds = 900,
                timeLeftInSeconds = 300,
                isChainedMeditation = true,
                chainedMeditationPlannedSeconds = 600
            ),
            1e-4f
        )
        // Dopo +1m in meditazione concatenata (360s su 660s)
        assertEquals(
            360f / 660f,
            computeCenterStageProgress(
                activeSessionPlannedSeconds = 960,
                timeLeftInSeconds = 360,
                isChainedMeditation = true,
                chainedMeditationPlannedSeconds = 660
            ),
            1e-4f
        )
        // Meditazione normale continua a usare activeSessionPlannedSeconds
        assertEquals(
            0.25f,
            computeCenterStageProgress(
                activeSessionPlannedSeconds = 600,
                timeLeftInSeconds = 150,
                isChainedMeditation = false,
                chainedMeditationPlannedSeconds = 0
            ),
            1e-4f
        )
    }

    @Test
    fun resolveEffectivePresetForPractice_isolatesMeditationPresetsFromGuidedModes() {
        val samplePreset = MeditationPreset(name = "Sera", durationSeconds = 900)
        assertEquals(samplePreset, resolveEffectivePresetForPractice(PracticeMode.MEDITATION, samplePreset))
        assertNull(resolveEffectivePresetForPractice(PracticeMode.BREATHING, samplePreset))
        assertNull(resolveEffectivePresetForPractice(PracticeMode.FIVE_RITES, samplePreset))
        assertNull(resolveEffectivePresetForPractice(PracticeMode.MEDITATION, null))
    }

    @Test
    fun computeSessionDurationSecondsForSave_usesRealWallClockElapsedWhenRitesWereSkipped() {
        // Timeline virtuale avanzata a 300s saltando riti, ma solo 45s realmente praticati
        assertEquals(
            45,
            computeSessionDurationSecondsForSave(
                practiceMode = PracticeMode.FIVE_RITES,
                activeSessionPlannedSeconds = 300,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 20,
                guidedElapsedMs = 300_000L,
                isChainedMeditation = false,
                includeExtra = false,
                guidedActualElapsedMs = 45_600L
            )
        )
        assertEquals(
            65,
            computeSessionDurationSecondsForSave(
                practiceMode = PracticeMode.FIVE_RITES,
                activeSessionPlannedSeconds = 300,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 20,
                guidedElapsedMs = 300_000L,
                isChainedMeditation = false,
                includeExtra = true,
                guidedActualElapsedMs = 45_600L
            )
        )

        // 5 Riti (45s reali, 300s teorici) + Meditazione concatenata (600s pianificati, 200s rimanenti -> 400s medit.)
        assertEquals(
            445,
            computeSessionDurationSecondsForSave(
                practiceMode = PracticeMode.FIVE_RITES,
                activeSessionPlannedSeconds = 900,
                timeLeftInSeconds = 200,
                isOvertime = false,
                overtimeSeconds = 0,
                guidedElapsedMs = 300_000L,
                isChainedMeditation = true,
                includeExtra = false,
                guidedActualElapsedMs = 45_000L,
                chainedMeditationPlannedSeconds = 600
            )
        )

        // 5 Riti (45s reali) + Meditazione concatenata completata (600s) + 30s overtime
        assertEquals(
            645,
            computeSessionDurationSecondsForSave(
                practiceMode = PracticeMode.FIVE_RITES,
                activeSessionPlannedSeconds = 900,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 30,
                guidedElapsedMs = 300_000L,
                isChainedMeditation = true,
                includeExtra = false,
                guidedActualElapsedMs = 45_000L,
                chainedMeditationPlannedSeconds = 600
            )
        )
        assertEquals(
            675,
            computeSessionDurationSecondsForSave(
                practiceMode = PracticeMode.FIVE_RITES,
                activeSessionPlannedSeconds = 900,
                timeLeftInSeconds = 0,
                isOvertime = true,
                overtimeSeconds = 30,
                guidedElapsedMs = 300_000L,
                isChainedMeditation = true,
                includeExtra = true,
                guidedActualElapsedMs = 45_000L,
                chainedMeditationPlannedSeconds = 600
            )
        )
    }

    @Test
    fun computeTtsCueDelayMs_staggersOnlyWhenBellPlayedOnSameTick() {
        assertEquals(TTS_AFTER_BELL_DELAY_MS, computeTtsCueDelayMs(bellPlayedOnTick = true))
        assertEquals(400L, computeTtsCueDelayMs(bellPlayedOnTick = true))
        assertEquals(0L, computeTtsCueDelayMs(bellPlayedOnTick = false))
    }

    @Test
    fun ttsPendingCueQueue_preservesFollowUpCountRepWithoutOverwriteDuringInit() {
        val queue = TtsPendingCueQueue(maxAgeMs = 2500L)
        queue.enqueue(PendingTtsCue("Rito 1, Rotazione. 7 ripetizioni.", 80, flush = true, enqueuedAtMs = 1000L))
        queue.enqueue(PendingTtsCue("1", 80, flush = false, enqueuedAtMs = 1000L))

        val drained = queue.drainValid(nowMs = 1500L)
        assertEquals(2, drained.size)
        assertEquals("Rito 1, Rotazione. 7 ripetizioni.", drained[0].text)
        assertTrue(drained[0].flush)
        assertEquals("1", drained[1].text)
        assertFalse(drained[1].flush)
        assertTrue(queue.drainValid(nowMs = 1600L).isEmpty())

        // Flush=true rimpiazza i cue pendenti precedenti; i cue scaduti vengono scartati
        queue.enqueue(PendingTtsCue("Vecchio", 80, flush = true, enqueuedAtMs = 1000L))
        queue.enqueue(PendingTtsCue("Nuovo", 80, flush = true, enqueuedAtMs = 2000L))
        val afterFlush = queue.drainValid(nowMs = 2500L)
        assertEquals(listOf("Nuovo"), afterFlush.map { it.text })

        queue.enqueue(PendingTtsCue("Scaduto", 80, flush = true, enqueuedAtMs = 1000L))
        assertTrue(queue.drainValid(nowMs = 4000L).isEmpty())
    }

    @Test
    fun resolveHealthConnectAvailability_requiresMindfulnessFeatureWhenSdkAvailable() {
        assertEquals(
            HealthConnectAvailability.AVAILABLE,
            resolveHealthConnectAvailability(
                sdkStatus = HealthConnectClient.SDK_AVAILABLE,
                mindfulnessFeatureStatus = HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
            )
        )
        assertEquals(
            HealthConnectAvailability.MINDFULNESS_UNSUPPORTED,
            resolveHealthConnectAvailability(
                sdkStatus = HealthConnectClient.SDK_AVAILABLE,
                mindfulnessFeatureStatus = HealthConnectFeatures.FEATURE_STATUS_UNAVAILABLE
            )
        )
        assertEquals(
            HealthConnectAvailability.UPDATE_REQUIRED,
            resolveHealthConnectAvailability(
                sdkStatus = HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED,
                mindfulnessFeatureStatus = HealthConnectFeatures.FEATURE_STATUS_UNAVAILABLE
            )
        )
        assertEquals(
            HealthConnectAvailability.UNSUPPORTED,
            resolveHealthConnectAvailability(
                sdkStatus = HealthConnectClient.SDK_UNAVAILABLE,
                mindfulnessFeatureStatus = HealthConnectFeatures.FEATURE_STATUS_UNAVAILABLE
            )
        )
    }

    @Test
    fun syncValidation_discardsZeroOrNegativeDurationSessions() {
        assertTrue(isValidCompletedSessionPayload(durationSec = 60, startEpochSec = 1000L, endEpochSec = 1060L))
        assertFalse(isValidCompletedSessionPayload(durationSec = 60, startEpochSec = 1000L, endEpochSec = 1000L))
        assertFalse(isValidCompletedSessionPayload(durationSec = 60, startEpochSec = 1000L, endEpochSec = 999L))
        assertFalse(isValidCompletedSessionPayload(durationSec = 0, startEpochSec = 1000L, endEpochSec = 1060L))
        assertFalse(isValidCompletedSessionPayload(durationSec = 60, startEpochSec = 0L, endEpochSec = 60L))

        val entries = listOf(
            PendingSessionEntry(60, 1000L, 1060L, "60|1000|1060", PracticeMode.MEDITATION),
            PendingSessionEntry(60, 2000L, 2000L, "60|2000|2000", PracticeMode.BREATHING),
            PendingSessionEntry(60, 3000L, 2950L, "60|3000|2950", PracticeMode.FIVE_RITES),
            PendingSessionEntry(30, 0L, 30L, "30|0|30", PracticeMode.MEDITATION)
        )
        val (valid, invalidRaws) = partitionPendingSessionsForHealthSync(entries)
        assertEquals(listOf("60|1000|1060"), valid.map { it.rawString })
        assertEquals(listOf("60|2000|2000", "60|3000|2950", "30|0|30"), invalidRaws)
    }

    @Test
    fun ttsPendingCueQueue_enqueueIfAllowed_dropsCountdownWhenInitializing() {
        val queue = TtsPendingCueQueue(maxAgeMs = 2500L)
        val phaseCue = PendingTtsCue("Inspira", 80, flush = true, enqueuedAtMs = 1000L)
        val countdownCue = PendingTtsCue("3", 80, flush = false, enqueuedAtMs = 2000L)

        assertTrue(queue.enqueueIfAllowed(phaseCue, enqueueIfInitializing = true))
        assertFalse(queue.enqueueIfAllowed(countdownCue, enqueueIfInitializing = false))

        val drained = queue.drainValid(nowMs = 2100L)
        assertEquals(listOf("Inspira"), drained.map { it.text })
    }

    @Test
    fun breathingCountdownCueTracker_deduplicatesSkipsWhenSpeakingAndIgnoresTransitionsOrCompletion() {
        val tracker = BreathingCountdownCueTracker()
        val cfg = BreathingConfig(BreathingPattern.COHERENT, 30)

        // Su cambio fase: mai emettere cifre
        val sStart = BreathingEngine.evaluate(cfg, 0L)
        assertEquals(
            BreathingCountdownDecision.NONE to null,
            tracker.evaluate(sStart, phaseChangedOnTick = true, isCoachSpeaking = false)
        )

        // A t = 2000ms (rem = 3s): emette "3" una sola volta anche su tick ravvicinati da 100ms
        val s2000 = BreathingEngine.evaluate(cfg, 2_000L)
        val s2100 = BreathingEngine.evaluate(cfg, 2_100L)
        assertEquals(
            BreathingCountdownDecision.SPEAK to 3,
            tracker.evaluate(s2000, phaseChangedOnTick = false, isCoachSpeaking = false)
        )
        assertEquals(
            BreathingCountdownDecision.NONE to null,
            tracker.evaluate(s2100, phaseChangedOnTick = false, isCoachSpeaking = false)
        )

        // A t = 3000ms (rem = 2s) con coach occupato: salta silenziosamente e non riprova sul tick successivo
        val s3000 = BreathingEngine.evaluate(cfg, 3_000L)
        val s3100 = BreathingEngine.evaluate(cfg, 3_100L)
        assertEquals(
            BreathingCountdownDecision.SKIPPED_SPEAKING to 2,
            tracker.evaluate(s3000, phaseChangedOnTick = false, isCoachSpeaking = true)
        )
        assertEquals(
            BreathingCountdownDecision.NONE to null,
            tracker.evaluate(s3100, phaseChangedOnTick = false, isCoachSpeaking = false)
        )

        // A t = 4000ms (rem = 1s) con coach libero: emette "1"
        val s4000 = BreathingEngine.evaluate(cfg, 4_000L)
        assertEquals(
            BreathingCountdownDecision.SPEAK to 1,
            tracker.evaluate(s4000, phaseChangedOnTick = false, isCoachSpeaking = false)
        )

        // Fase successiva (EXHALE) nello stesso ciclo -> può emettere nuovamente 3, 2, 1
        val sExhale3 = BreathingEngine.evaluate(cfg, 7_000L)
        assertEquals(
            BreathingCountdownDecision.SPEAK to 3,
            tracker.evaluate(sExhale3, phaseChangedOnTick = false, isCoachSpeaking = false)
        )

        // Sessione completata -> mai emettere cifre
        val sDone = BreathingEngine.evaluate(cfg, 30_000L)
        assertEquals(
            BreathingCountdownDecision.NONE to null,
            tracker.evaluate(sDone, phaseChangedOnTick = false, isCoachSpeaking = false)
        )
    }
}
