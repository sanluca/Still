package com.sanluca.still

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.sanluca.still.core.BREATHING_DEFAULT_DURATION_SEC
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.cancelGongVibration
import com.sanluca.still.core.splitChainedSessionSegments
import com.sanluca.still.ui.theme.StillColorPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate

internal fun computeCenterStageProgress(
    activeSessionPlannedSeconds: Int,
    timeLeftInSeconds: Int,
    isChainedMeditation: Boolean,
    chainedMeditationPlannedSeconds: Int
): Float {
    val denominator = if (isChainedMeditation && chainedMeditationPlannedSeconds > 0) {
        chainedMeditationPlannedSeconds
    } else {
        activeSessionPlannedSeconds
    }
    return if (denominator > 0) {
        (timeLeftInSeconds.toFloat() / denominator.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
}

internal fun resolveEffectivePresetForPractice(
    practiceMode: PracticeMode,
    activePreset: MeditationPreset?
): MeditationPreset? = if (practiceMode == PracticeMode.MEDITATION) activePreset else null

internal fun computeSessionDurationSecondsForSave(
    practiceMode: PracticeMode,
    activeSessionPlannedSeconds: Int,
    timeLeftInSeconds: Int,
    isOvertime: Boolean,
    overtimeSeconds: Int,
    guidedElapsedMs: Long,
    isChainedMeditation: Boolean,
    includeExtra: Boolean,
    guidedActualElapsedMs: Long = guidedElapsedMs,
    chainedMeditationPlannedSeconds: Int = 0
): Int {
    val realGuidedSec = (guidedActualElapsedMs / 1000L).toInt().coerceAtLeast(0)
    val plannedSec = if (practiceMode == PracticeMode.MEDITATION) {
        if (activeSessionPlannedSeconds > 0) {
            if (isOvertime) activeSessionPlannedSeconds else (activeSessionPlannedSeconds - timeLeftInSeconds).coerceAtLeast(0)
        } else {
            timeLeftInSeconds
        }
    } else if (isChainedMeditation) {
        if (chainedMeditationPlannedSeconds > 0) {
            val meditationElapsedSec = if (isOvertime) {
                chainedMeditationPlannedSeconds
            } else {
                (chainedMeditationPlannedSeconds - timeLeftInSeconds).coerceAtLeast(0)
            }
            realGuidedSec + meditationElapsedSec
        } else if (activeSessionPlannedSeconds > 0) {
            if (isOvertime) activeSessionPlannedSeconds else (activeSessionPlannedSeconds - timeLeftInSeconds).coerceAtLeast(0)
        } else {
            realGuidedSec + timeLeftInSeconds.coerceAtLeast(0)
        }
    } else {
        realGuidedSec
    }
    return if (includeExtra && isOvertime) {
        (plannedSec + overtimeSeconds.coerceAtLeast(0)).coerceAtLeast(0)
    } else {
        plannedSec.coerceAtLeast(0)
    }
}

@Stable
internal class StillScreenStateHolder(
    private val context: Context,
    private val coroutineScope: CoroutineScope,
    val healthConnectManager: HealthConnectManager,
    initialShowHealthRationale: Boolean
) {
    private val appContext: Context = context.applicationContext ?: context
    private val initialServiceSnapshot: StillTimerState = StillTimerService.timerState.value
    private val hasActiveServiceSession: Boolean =
        initialServiceSnapshot.isRunning || initialServiceSnapshot.isPaused

    var showPrivacyDialog by mutableStateOf(initialShowHealthRationale)
    var showGuideDialog by mutableStateOf(false)
    var showWhatsNewDialog by mutableStateOf(false)
    var hasEvaluatedWhatsNew by mutableStateOf(false)
    var isNotificationPromptInFlight by mutableStateOf(false)

    var showSettingsDialog by mutableStateOf(false)
    var showGuidedOptionsDialog by mutableStateOf(false)
    var showPresetPickerDialog by mutableStateOf(false)
    var showPresetManagerDialog by mutableStateOf(false)
    var showReminderDialog by mutableStateOf(false)
    var showStatsDialog by mutableStateOf(false)
    var statsPracticeFilter by mutableStateOf(HistoryPracticeFilter.ALL)
    var selectedCalendarDate by mutableStateOf<LocalDate?>(null)
    var sessionToDelete by mutableStateOf<SessionLogEntry?>(null)
    var chainedSessionToDelete by mutableStateOf<HistoryDisplayItem.Chained?>(null)
    var sessionForNoteEdit by mutableStateOf<SessionLogEntry?>(null)

    var isHealthConnected by mutableStateOf(isHealthConnectedStateSaved(context))
    var isResyncing by mutableStateOf(false)
    var dndGranted by mutableStateOf(isDndPermissionGranted(context))
    var sessionHistoryList by mutableStateOf(getLocalSessionHistory(context))

    var reminderSettings by mutableStateOf(getSavedReminderSettings(context))
    var presets by mutableStateOf(getSavedPresets(context))
    var activePresetId by mutableStateOf(getActivePresetId(context))

    val activePreset: MeditationPreset?
        get() = presets.firstOrNull { it.id == activePresetId }

    var selectedTimeInSeconds by mutableIntStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.selectedTimeSeconds
        else activePreset?.durationSeconds ?: getSavedSelectedTime(context)
    )
    var activeSessionPlannedSeconds by mutableIntStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.activeSessionPlannedSeconds
        else selectedTimeInSeconds
    )
    var lastTimedSeconds by mutableIntStateOf(
        if (selectedTimeInSeconds > 0) selectedTimeInSeconds
        else getSavedSelectedTime(context).takeIf { it > 0 } ?: 600
    )

    var prepTimeSeconds by mutableIntStateOf(getSavedPrepTime(context))
    var gongFreqHz by mutableDoubleStateOf(getSavedGongFrequency(context))
    var intervalGongFreqHz by mutableDoubleStateOf(getSavedIntervalGongFrequency(context))
    var gongVolumePercent by mutableIntStateOf(getSavedGongVolume(context))
    var alertMode by mutableIntStateOf(getSavedAlertMode(context))
    var intervalMins by mutableIntStateOf(getSavedIntervalMins(context))
    var startGongCount by mutableIntStateOf(getSavedStartGongCount(context))
    var intervalGongCount by mutableIntStateOf(getSavedIntervalGongCount(context))
    var endGongCount by mutableIntStateOf(getSavedEndGongCount(context))
    var autoDndEnabled by mutableStateOf(getSavedAutoDnd(context))
    var timerStyle by mutableIntStateOf(getSavedTimerStyle(context))
    var ambientSoundscape by mutableStateOf(getSavedAmbientSoundscape(context))
    var ambientVolumePercent by mutableIntStateOf(getSavedAmbientVolume(context))
    var customAmbientUri by mutableStateOf(getSavedCustomAmbientUri(context))
    var customAmbientName by mutableStateOf(getSavedCustomAmbientName(context))

    var practiceMode by mutableStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.practiceMode
        else getSavedPracticeMode(context)
    )
    var breathingConfig by mutableStateOf(getSavedBreathingConfig(context))
    var fiveRitesConfig by mutableStateOf(getSavedFiveRitesConfig(context))
    var guidedTtsEnabled by mutableStateOf(isGuidedTtsEnabled(context))
    var guidedFollowUpMeditationSec by mutableIntStateOf(getSavedGuidedFollowUpMeditationSec(context))
    var lastTimedBreathingSeconds by mutableIntStateOf(
        breathingConfig.totalDurationSec.takeIf { it > 0 } ?: BREATHING_DEFAULT_DURATION_SEC
    )

    var breathingSnapshot by mutableStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.breathingSnapshot else null
    )
    var fiveRitesSnapshot by mutableStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.fiveRitesSnapshot else null
    )
    var guidedElapsedMs by mutableLongStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.guidedElapsedMs else 0L
    )
    var guidedActualElapsedMs by mutableLongStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.guidedActualElapsedMs else 0L
    )
    var chainedMeditationPlannedSeconds by mutableIntStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.chainedMeditationPlannedSeconds else 0
    )
    var isChainedMeditation by mutableStateOf(
        hasActiveServiceSession && initialServiceSnapshot.isChainedMeditation
    )
    var isGuidedCompleted by mutableStateOf(
        hasActiveServiceSession && initialServiceSnapshot.isGuidedCompleted
    )

    var isPreparing by mutableStateOf(hasActiveServiceSession && initialServiceSnapshot.isPreparing)
    var prepTimeLeftSeconds by mutableIntStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.prepLeftSeconds else 0
    )
    var timeLeftInSeconds by mutableIntStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.timeLeftSeconds
        else if (selectedTimeInSeconds == -1) 0 else selectedTimeInSeconds
    )
    var isOvertime by mutableStateOf(hasActiveServiceSession && initialServiceSnapshot.isOvertime)
    var overtimeSeconds by mutableIntStateOf(
        if (hasActiveServiceSession) initialServiceSnapshot.overtimeSeconds else 0
    )
    var isTimerRunning by mutableStateOf(initialServiceSnapshot.isRunning)
    var hasStartedFromUi by mutableStateOf(hasActiveServiceSession)
    var hideTimerNumbers by mutableStateOf(false)
    var sessionStartTime by mutableStateOf(
        initialServiceSnapshot.sessionStartEpochMilli?.let { Instant.ofEpochMilli(it) }
    )

    val effectiveActivePreset: MeditationPreset?
        get() = resolveEffectivePresetForPractice(practiceMode, activePreset)

    val effectivePrepSeconds: Int
        get() = effectiveActivePreset?.prepSeconds ?: prepTimeSeconds
    val effectiveGongFreqHz: Double
        get() = effectiveActivePreset?.gongFreqHz ?: gongFreqHz
    val effectiveIntervalGongFreqHz: Double
        get() = effectiveActivePreset?.intervalGongFreqHz ?: intervalGongFreqHz
    val effectiveGongVolumePercent: Int
        get() = effectiveActivePreset?.gongVolumePercent ?: gongVolumePercent
    val effectiveAlertMode: Int
        get() = effectiveActivePreset?.alertMode ?: alertMode
    val effectiveIntervalMins: Int
        get() = effectiveActivePreset?.intervalMins ?: intervalMins
    val effectiveStartGongCount: Int
        get() = (effectiveActivePreset?.startGongCount ?: startGongCount).coerceIn(1, 3)
    val effectiveIntervalGongCount: Int
        get() = (effectiveActivePreset?.intervalGongCount ?: intervalGongCount).coerceIn(1, 3)
    val effectiveEndGongCount: Int
        get() = (effectiveActivePreset?.endGongCount ?: endGongCount).coerceIn(1, 3)
    val effectiveAutoDndEnabled: Boolean
        get() = effectiveActivePreset?.autoDndEnabled ?: autoDndEnabled
    val effectiveTimerStyle: Int
        get() = effectiveActivePreset?.timerStyle ?: timerStyle
    val effectiveAmbientSoundscape: AmbientSoundscape
        get() = effectiveActivePreset?.effectiveAmbientSoundscape() ?: ambientSoundscape
    val effectiveAmbientVolumePercent: Int
        get() = effectiveActivePreset?.ambientVolumePercent ?: ambientVolumePercent
    val effectiveCustomAmbientUri: String?
        get() = if (effectiveActivePreset?.ambientSoundId != null) {
            if (effectiveAmbientSoundscape == AmbientSoundscape.CUSTOM) {
                effectiveActivePreset?.customAmbientUri ?: customAmbientUri
            } else {
                null
            }
        } else {
            customAmbientUri
        }

    val centerStageSelectedTimeSeconds: Int
        get() = if (isChainedMeditation && guidedFollowUpMeditationSec > 0) {
            guidedFollowUpMeditationSec
        } else {
            selectedTimeInSeconds
        }

    val centerStagePlannedSeconds: Int
        get() = if (isChainedMeditation && chainedMeditationPlannedSeconds > 0) {
            chainedMeditationPlannedSeconds
        } else {
            activeSessionPlannedSeconds
        }

    val progress: Float
        get() = computeCenterStageProgress(
            activeSessionPlannedSeconds = activeSessionPlannedSeconds,
            timeLeftInSeconds = timeLeftInSeconds,
            isChainedMeditation = isChainedMeditation,
            chainedMeditationPlannedSeconds = chainedMeditationPlannedSeconds
        )

    val isInitialState: Boolean
        get() = !isTimerRunning && !isOvertime && sessionStartTime == null

    val candleSessionSeed: Long
        get() = sessionStartTime?.toEpochMilli() ?: 0L

    val keepScreenAwake: Boolean
        get() = isTimerRunning || isOvertime

    fun syncFromServiceState(serviceState: StillTimerState) {
        if (serviceState.isRunning || serviceState.isPaused) {
            isTimerRunning = serviceState.isRunning
            hasStartedFromUi = true
            practiceMode = serviceState.practiceMode
            isPreparing = serviceState.isPreparing
            prepTimeLeftSeconds = serviceState.prepLeftSeconds
            activeSessionPlannedSeconds = serviceState.activeSessionPlannedSeconds
            timeLeftInSeconds = serviceState.timeLeftSeconds
            isOvertime = serviceState.isOvertime
            overtimeSeconds = serviceState.overtimeSeconds
            sessionStartTime = serviceState.sessionStartEpochMilli?.let { Instant.ofEpochMilli(it) }
            breathingSnapshot = serviceState.breathingSnapshot
            fiveRitesSnapshot = serviceState.fiveRitesSnapshot
            guidedElapsedMs = serviceState.guidedElapsedMs
            guidedActualElapsedMs = serviceState.guidedActualElapsedMs
            chainedMeditationPlannedSeconds = serviceState.chainedMeditationPlannedSeconds
            isChainedMeditation = serviceState.isChainedMeditation
            isGuidedCompleted = serviceState.isGuidedCompleted
        } else if (hasStartedFromUi && isTimerRunning) {
            isTimerRunning = false
            isPreparing = false
            prepTimeLeftSeconds = 0
        }
    }

    fun syncIdleTimeWhenSelectedTimeChanges() {
        if (!isTimerRunning && sessionStartTime == null && !isOvertime) {
            activeSessionPlannedSeconds = selectedTimeInSeconds
            timeLeftInSeconds = if (selectedTimeInSeconds == -1) 0 else selectedTimeInSeconds
            isOvertime = false
            overtimeSeconds = 0
        }
    }

    fun refreshDndPermission() {
        dndGranted = isDndPermissionGranted(context)
    }

    fun openSettings() {
        refreshDndPermission()
        showSettingsDialog = true
    }

    fun refreshOnResume() {
        sessionHistoryList = getLocalSessionHistory(context)
        refreshDndPermission()
        coroutineScope.launch {
            if (healthConnectManager.hasAllPermissions()) {
                isHealthConnected = true
                saveHealthConnectedState(context, true)
                syncPendingSessionsToHealthConnect(context, healthConnectManager)
            } else {
                isHealthConnected = false
                saveHealthConnectedState(context, false)
            }
        }
    }

    fun checkInitialHealthConnection() {
        coroutineScope.launch {
            if (healthConnectManager.hasAllPermissions()) {
                isHealthConnected = true
                saveHealthConnectedState(context, true)
                syncPendingSessionsToHealthConnect(context, healthConnectManager)
            }
        }
    }

    fun onSharedPreferenceChanged(key: String?, isLifecycleStarted: Boolean) {
        if (key == KEY_SESSION_HISTORY) {
            sessionHistoryList = getLocalSessionHistory(context)
        } else if (key == KEY_PENDING_HEALTH_SESSIONS && isLifecycleStarted) {
            coroutineScope.launch {
                if (healthConnectManager.hasAllPermissions()) {
                    syncPendingSessionsToHealthConnect(context, healthConnectManager)
                }
            }
        }
    }

    fun openStats() {
        sessionHistoryList = getLocalSessionHistory(context)
        coroutineScope.launch {
            syncPendingSessionsToHealthConnect(context, healthConnectManager)
        }
        showStatsDialog = true
    }

    fun startOrResumeTimer(onRequestNotificationPermission: (String) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            isNotificationPromptInFlight = true
            onRequestNotificationPermission(Manifest.permission.POST_NOTIFICATIONS)
        }

        val isResuming = sessionStartTime != null
        val intent = if (!isResuming) {
            Intent(context, StillTimerService::class.java).apply {
                action = StillTimerService.ACTION_START
                putExtra(StillTimerService.EXTRA_PRACTICE_MODE, practiceMode.id)
                putExtra("FREQ", effectiveGongFreqHz)
                putExtra("INTERVAL_FREQ", effectiveIntervalGongFreqHz)
                putExtra("VOLUME", effectiveGongVolumePercent)
                putExtra("ALERT_MODE", effectiveAlertMode)
                putExtra("INTERVAL", effectiveIntervalMins)
                putExtra("START_COUNT", effectiveStartGongCount)
                putExtra("INTERVAL_COUNT", effectiveIntervalGongCount)
                putExtra("END_COUNT", effectiveEndGongCount)
                putExtra("TIME", selectedTimeInSeconds)
                putExtra("PLANNED_TIME", selectedTimeInSeconds)
                putExtra("SELECTED_TIME", selectedTimeInSeconds)
                putExtra("PREP", effectivePrepSeconds)
                putExtra("DND", effectiveAutoDndEnabled)
                putExtra("AMBIENT_SOUND", effectiveAmbientSoundscape.id)
                putExtra("AMBIENT_VOLUME", effectiveAmbientVolumePercent)
                putExtra("AMBIENT_CUSTOM_URI", effectiveCustomAmbientUri)
                if (practiceMode == PracticeMode.BREATHING) {
                    putExtra(StillTimerService.EXTRA_BREATHING_PATTERN, breathingConfig.pattern.id)
                    putExtra(StillTimerService.EXTRA_BREATHING_DURATION_SEC, breathingConfig.totalDurationSec)
                    putExtra(StillTimerService.EXTRA_GUIDED_TTS, guidedTtsEnabled)
                    putExtra(StillTimerService.EXTRA_FOLLOW_UP_MEDITATION_SEC, guidedFollowUpMeditationSec)
                } else if (practiceMode == PracticeMode.FIVE_RITES) {
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_REPS, fiveRitesConfig.targetReps)
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_RITE1_MODE, fiveRitesConfig.riteOneMode.id)
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_RITE1_DURATION_SEC, fiveRitesConfig.riteOneDurationSec)
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_CADENCE_SEC, fiveRitesConfig.repCadenceSec)
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_REST_SEC, fiveRitesConfig.restBetweenRitesSec)
                    putExtra(StillTimerService.EXTRA_GUIDED_TTS, guidedTtsEnabled)
                    putExtra(StillTimerService.EXTRA_FOLLOW_UP_MEDITATION_SEC, guidedFollowUpMeditationSec)
                }
            }
        } else {
            val elapsedBeforePause = if (activeSessionPlannedSeconds == -1) {
                timeLeftInSeconds
            } else {
                (activeSessionPlannedSeconds - timeLeftInSeconds).coerceAtLeast(0)
            }
            val chainedBasis = if (chainedMeditationPlannedSeconds > 0) {
                chainedMeditationPlannedSeconds
            } else {
                guidedFollowUpMeditationSec
            }
            val chainedElapsedOffset = if (isChainedMeditation && chainedBasis > 0) {
                (chainedBasis - timeLeftInSeconds).coerceAtLeast(0)
            } else {
                elapsedBeforePause
            }
            Intent(context, StillTimerService::class.java).apply {
                action = StillTimerService.ACTION_START
                putExtra(StillTimerService.EXTRA_PRACTICE_MODE, practiceMode.id)
                putExtra("RESUME", true)
                putExtra("ELAPSED_OFFSET", chainedElapsedOffset)
                putExtra("FREQ", effectiveGongFreqHz)
                putExtra("INTERVAL_FREQ", effectiveIntervalGongFreqHz)
                putExtra("VOLUME", effectiveGongVolumePercent)
                putExtra("ALERT_MODE", effectiveAlertMode)
                putExtra("INTERVAL", effectiveIntervalMins)
                putExtra("START_COUNT", effectiveStartGongCount)
                putExtra("INTERVAL_COUNT", effectiveIntervalGongCount)
                putExtra("END_COUNT", effectiveEndGongCount)
                putExtra("TIME", if (activeSessionPlannedSeconds == -1) -1 else timeLeftInSeconds)
                putExtra("PLANNED_TIME", activeSessionPlannedSeconds)
                putExtra("SELECTED_TIME", selectedTimeInSeconds)
                putExtra("DND", effectiveAutoDndEnabled)
                putExtra("AMBIENT_SOUND", effectiveAmbientSoundscape.id)
                putExtra("AMBIENT_VOLUME", effectiveAmbientVolumePercent)
                putExtra("AMBIENT_CUSTOM_URI", effectiveCustomAmbientUri)
                if (practiceMode == PracticeMode.BREATHING) {
                    putExtra(StillTimerService.EXTRA_BREATHING_PATTERN, breathingConfig.pattern.id)
                    putExtra(StillTimerService.EXTRA_BREATHING_DURATION_SEC, breathingConfig.totalDurationSec)
                    putExtra(StillTimerService.EXTRA_GUIDED_TTS, guidedTtsEnabled)
                    putExtra(StillTimerService.EXTRA_FOLLOW_UP_MEDITATION_SEC, guidedFollowUpMeditationSec)
                    putExtra(StillTimerService.EXTRA_GUIDED_ELAPSED_MS, guidedElapsedMs)
                    putExtra(StillTimerService.EXTRA_GUIDED_ACTUAL_ELAPSED_MS, guidedActualElapsedMs)
                    putExtra(StillTimerService.EXTRA_CHAINED_MEDITATION, isChainedMeditation)
                    putExtra(StillTimerService.EXTRA_CHAINED_PLANNED_SEC, chainedMeditationPlannedSeconds)
                } else if (practiceMode == PracticeMode.FIVE_RITES) {
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_REPS, fiveRitesConfig.targetReps)
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_RITE1_MODE, fiveRitesConfig.riteOneMode.id)
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_RITE1_DURATION_SEC, fiveRitesConfig.riteOneDurationSec)
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_CADENCE_SEC, fiveRitesConfig.repCadenceSec)
                    putExtra(StillTimerService.EXTRA_FIVE_RITES_REST_SEC, fiveRitesConfig.restBetweenRitesSec)
                    putExtra(StillTimerService.EXTRA_GUIDED_TTS, guidedTtsEnabled)
                    putExtra(StillTimerService.EXTRA_FOLLOW_UP_MEDITATION_SEC, guidedFollowUpMeditationSec)
                    putExtra(StillTimerService.EXTRA_GUIDED_ELAPSED_MS, guidedElapsedMs)
                    putExtra(StillTimerService.EXTRA_GUIDED_ACTUAL_ELAPSED_MS, guidedActualElapsedMs)
                    putExtra(StillTimerService.EXTRA_CHAINED_MEDITATION, isChainedMeditation)
                    putExtra(StillTimerService.EXTRA_CHAINED_PLANNED_SEC, chainedMeditationPlannedSeconds)
                }
            }
        }

        try {
            hasStartedFromUi = true
            isTimerRunning = true
            if (!isResuming && effectivePrepSeconds > 0) {
                isPreparing = true
                prepTimeLeftSeconds = effectivePrepSeconds
            }
            context.startForegroundService(intent)
        } catch (_: Exception) {
            isTimerRunning = false
            isPreparing = false
        }
    }

    fun pauseActiveTimer() {
        isTimerRunning = false
        isPreparing = false
        if (StillTimerService.isRunning) {
            val pauseIntent = Intent(context, StillTimerService::class.java).apply {
                action = "PAUSE"
            }
            context.startService(pauseIntent)
        }
    }

    fun toggleHideTimerNumbers() {
        if (isTimerRunning || isOvertime) {
            hideTimerNumbers = !hideTimerNumbers
        }
    }

    fun updateTimeSelection(newTime: Int) {
        if (newTime > 0) {
            lastTimedSeconds = newTime
        }
        selectedTimeInSeconds = newTime
        activeSessionPlannedSeconds = newTime
        timeLeftInSeconds = if (newTime == -1) 0 else newTime
        isOvertime = false
        overtimeSeconds = 0
        sessionStartTime = null
        if (activePreset == null) {
            saveSelectedTime(context, newTime)
        }
    }

    fun adjustActiveTimer(deltaSeconds: Int) {
        if (activeSessionPlannedSeconds <= 0 || isOvertime || isPreparing) return
        if (deltaSeconds < 0 && timeLeftInSeconds <= -deltaSeconds) return

        activeSessionPlannedSeconds = (activeSessionPlannedSeconds + deltaSeconds).coerceAtLeast(1)
        if (isChainedMeditation && chainedMeditationPlannedSeconds > 0) {
            chainedMeditationPlannedSeconds = (chainedMeditationPlannedSeconds + deltaSeconds).coerceAtLeast(1)
        }
        timeLeftInSeconds = (timeLeftInSeconds + deltaSeconds).coerceAtLeast(1)

        if (isTimerRunning) {
            if (StillTimerService.isRunning) {
                val adjustIntent = Intent(context, StillTimerService::class.java).apply {
                    action = "ADJUST_TIME"
                    putExtra("DELTA_SECONDS", deltaSeconds)
                }
                context.startService(adjustIntent)
            }
        } else if (sessionStartTime != null) {
            StillTimerService.adjustPausedState(deltaSeconds)
        }
    }

    fun skipGuidedStage() {
        if (isTimerRunning && practiceMode == PracticeMode.FIVE_RITES && !isChainedMeditation && StillTimerService.isRunning) {
            val skipIntent = Intent(context, StillTimerService::class.java).apply {
                action = StillTimerService.ACTION_SKIP_GUIDED_STAGE
            }
            context.startService(skipIntent)
        }
    }

    fun updatePracticeMode(mode: PracticeMode) {
        if (!isInitialState) return
        practiceMode = mode
        savePracticeMode(context, mode)
        breathingSnapshot = null
        fiveRitesSnapshot = null
        guidedElapsedMs = 0L
        guidedActualElapsedMs = 0L
        chainedMeditationPlannedSeconds = 0
        isChainedMeditation = false
        isGuidedCompleted = false
        if (!StillTimerService.isRunning && !StillTimerService.timerState.value.isPaused) {
            StillTimerService.resetState(selectedTimeInSeconds, mode)
        }
    }

    /**
     * Seleziona una delle 4 pratiche dirette dal menu Impostazioni:
     * - Meditazione
     * - Respirazione Guidata
     * - 5 Riti Tibetani (soli, follow-up azzerato)
     * - 5 Riti + Meditazione (attiva automaticamente la meditazione silenziosa finale)
     */
    fun selectPracticeChoice(mode: PracticeMode, withFollowUpMeditation: Boolean) {
        if (!isInitialState) return
        if (mode == PracticeMode.FIVE_RITES) {
            if (withFollowUpMeditation) {
                if (guidedFollowUpMeditationSec <= 0) {
                    val defaultMeditationSec = (if (selectedTimeInSeconds > 0) selectedTimeInSeconds else lastTimedSeconds)
                        .coerceIn(60, 7200)
                    updateGuidedFollowUpMeditationSec(defaultMeditationSec)
                }
            } else {
                updateGuidedFollowUpMeditationSec(0)
            }
        }
        updatePracticeMode(mode)
    }

    fun updateBreathingConfig(updated: BreathingConfig) {
        if (!isInitialState) return
        val norm = updated.normalized()
        breathingConfig = norm
        if (norm.totalDurationSec > 0) {
            lastTimedBreathingSeconds = norm.totalDurationSec
        }
        saveBreathingConfig(context, norm)
    }

    fun updateFiveRitesConfig(updated: FiveRitesConfig) {
        if (!isInitialState) return
        val norm = updated.normalized()
        fiveRitesConfig = norm
        saveFiveRitesConfig(context, norm)
    }

    fun updateGuidedTtsEnabled(enabled: Boolean) {
        guidedTtsEnabled = enabled
        saveGuidedTtsEnabled(context, enabled)
        if (StillTimerService.isRunning) {
            val updateIntent = Intent(context, StillTimerService::class.java).apply {
                action = StillTimerService.ACTION_UPDATE_GUIDED_TTS
                putExtra(StillTimerService.EXTRA_GUIDED_TTS, enabled)
            }
            context.startService(updateIntent)
        }
    }

    fun updateGuidedFollowUpMeditationSec(seconds: Int) {
        if (!isInitialState) return
        val clamped = seconds.coerceIn(0, 7200)
        guidedFollowUpMeditationSec = clamped
        saveGuidedFollowUpMeditationSec(context, clamped)
    }

    fun resetTimerState() {
        cancelGongVibration(context)
        if (StillTimerService.isRunning) {
            val stopIntent = Intent(context, StillTimerService::class.java).apply {
                action = "STOP"
            }
            context.startService(stopIntent)
        } else {
            StillTimerService.resetState(selectedTimeInSeconds, practiceMode)
        }
        isTimerRunning = false
        hasStartedFromUi = false
        isPreparing = false
        prepTimeLeftSeconds = 0
        isOvertime = false
        overtimeSeconds = 0
        hideTimerNumbers = false
        breathingSnapshot = null
        fiveRitesSnapshot = null
        guidedElapsedMs = 0L
        guidedActualElapsedMs = 0L
        chainedMeditationPlannedSeconds = 0
        isChainedMeditation = false
        isGuidedCompleted = false
        activeSessionPlannedSeconds = selectedTimeInSeconds
        timeLeftInSeconds = if (selectedTimeInSeconds == -1) 0 else selectedTimeInSeconds
        sessionStartTime = null
    }

    fun saveAndFinishSession(includeExtra: Boolean) {
        val sessionPracticeMode = practiceMode
        val totalSec = computeSessionDurationSecondsForSave(
            practiceMode = sessionPracticeMode,
            activeSessionPlannedSeconds = activeSessionPlannedSeconds,
            timeLeftInSeconds = timeLeftInSeconds,
            isOvertime = isOvertime,
            overtimeSeconds = overtimeSeconds,
            guidedElapsedMs = guidedElapsedMs,
            isChainedMeditation = isChainedMeditation,
            includeExtra = includeExtra,
            guidedActualElapsedMs = guidedActualElapsedMs,
            chainedMeditationPlannedSeconds = chainedMeditationPlannedSeconds
        )
        val meditationElapsedSec = if (sessionPracticeMode == PracticeMode.FIVE_RITES && isChainedMeditation) {
            val extraSec = if (includeExtra && isOvertime) overtimeSeconds.coerceAtLeast(0) else 0
            val baseMedSec = if (chainedMeditationPlannedSeconds > 0) {
                if (isOvertime) {
                    chainedMeditationPlannedSeconds
                } else {
                    (chainedMeditationPlannedSeconds - timeLeftInSeconds).coerceAtLeast(0)
                }
            } else if (activeSessionPlannedSeconds > 0) {
                val realGuidedSec = (guidedActualElapsedMs / 1000L).toInt().coerceAtLeast(0)
                (totalSec - realGuidedSec - extraSec).coerceAtLeast(0)
            } else {
                timeLeftInSeconds.coerceAtLeast(0)
            }
            (baseMedSec + extraSec).coerceAtLeast(0)
        } else {
            0
        }
        val end = Instant.now()
        val segments = splitChainedSessionSegments(
            practiceMode = sessionPracticeMode,
            isChainedMeditation = isChainedMeditation,
            totalDurationSec = totalSec,
            guidedActualElapsedMs = guidedActualElapsedMs,
            meditationElapsedSec = meditationElapsedSec,
            endEpochSec = end.epochSecond
        )

        if (segments.isNotEmpty()) {
            if (BuildConfig.DEBUG) {
                Log.d(
                    "StillScreenStateHolder",
                    "Saving ${segments.size} session segment(s): " +
                        segments.joinToString {
                            "${it.practiceMode.id}[${it.startEpochSec}..${it.endEpochSec}](${it.durationSec}s)"
                        }
                )
            }
            for (segment in segments) {
                val segStart = Instant.ofEpochSecond(segment.startEpochSec)
                val segEnd = Instant.ofEpochSecond(segment.endEpochSec)
                addSessionToLocalHistory(
                    context = appContext,
                    durationSeconds = segment.durationSec,
                    startInstant = segStart,
                    endInstant = segEnd,
                    practiceMode = segment.practiceMode,
                    source = SessionSource.PHONE
                )
                savePendingWatchSession(
                    context = appContext,
                    durationSec = segment.durationSec,
                    startInstant = segStart,
                    endInstant = segEnd,
                    practiceMode = segment.practiceMode,
                    source = SessionSource.PHONE
                )
            }
            sessionHistoryList = getLocalSessionHistory(appContext)

            val savedKeys = segments.map { it.startEpochSec to it.endEpochSec }.toSet()
            val savedTotalSec = segments.sumOf { it.durationSec }
            CoroutineScope(Dispatchers.IO).launch {
                syncPendingSessionsToHealthConnect(appContext, healthConnectManager)
                val stillPending = getPendingWatchSessions(appContext).any {
                    (it.startEpochSec to it.endEpochSec) in savedKeys
                }
                withContext(Dispatchers.Main) {
                    if (!stillPending) {
                        Toast.makeText(
                            appContext,
                            appContext.getString(R.string.toast_session_saved_health, savedTotalSec),
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        Toast.makeText(
                            appContext,
                            appContext.getString(R.string.toast_session_saved_history, savedTotalSec),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }

        resetTimerState()
    }

    fun deleteLoggedSession(session: SessionLogEntry) {
        deleteLoggedSessions(listOf(session))
    }

    fun deleteLoggedSessions(sessions: List<SessionLogEntry>) {
        if (sessions.isEmpty()) return
        coroutineScope.launch {
            val pending = getPendingWatchSessions(context)
            val pendingToClear = mutableListOf<String>()
            val currentHistorySnapshot = sessionHistoryList
            for (session in sessions) {
                healthConnectManager.deleteMeditationSession(
                    startTime = Instant.ofEpochSecond(session.startEpochSec),
                    endTime = Instant.ofEpochSecond(session.endEpochSec),
                    allowTimeRangeFallback = shouldAllowLegacyTimeRangeDeleteFallback(
                        session = session,
                        allSessions = currentHistorySnapshot
                    )
                )
                deleteSessionFromLocalHistory(context, session.rawString)
                pending
                    .filter {
                        it.startEpochSec == session.startEpochSec &&
                            it.endEpochSec == session.endEpochSec
                    }
                    .mapTo(pendingToClear) { it.rawString }
            }
            if (pendingToClear.isNotEmpty()) {
                clearPendingWatchSessions(context, pendingToClear.distinct())
            }
            sessionHistoryList = getLocalSessionHistory(appContext)
            sessionToDelete = null
            chainedSessionToDelete = null
            Toast.makeText(
                appContext,
                appContext.getString(R.string.toast_session_deleted),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun saveSessionNote(session: SessionLogEntry, newNote: String?) {
        updateSessionNote(
            context = appContext,
            startEpochSec = session.startEpochSec,
            endEpochSec = session.endEpochSec,
            newNote = newNote
        )
        sessionHistoryList = getLocalSessionHistory(appContext)
        sessionForNoteEdit = null
    }

    fun sendAmbientUpdateToService(
        sound: AmbientSoundscape,
        volume: Int,
        customUri: String? = customAmbientUri
    ) {
        if (StillTimerService.isRunning) {
            val updateIntent = Intent(context, StillTimerService::class.java).apply {
                action = "UPDATE_AMBIENT"
                putExtra("AMBIENT_SOUND", sound.id)
                putExtra("AMBIENT_VOLUME", volume)
                putExtra("AMBIENT_CUSTOM_URI", customUri)
            }
            context.startService(updateIntent)
        }
    }

    fun handlePickedCustomAudio(uri: Uri?) {
        if (uri == null) return
        val displayName = resolveAudioDisplayName(appContext, uri)
            ?: appContext.getString(R.string.ambient_sound_custom)
        if (!isSupportedCustomAudio(appContext, uri, displayName)) {
            Toast.makeText(
                appContext,
                appContext.getString(R.string.toast_custom_audio_unsupported),
                Toast.LENGTH_LONG
            ).show()
            return
        }
        try {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
        val uriString = uri.toString()
        saveCustomAmbientAudio(appContext, uriString, displayName)
        customAmbientUri = uriString
        customAmbientName = displayName
        ambientSoundscape = AmbientSoundscape.CUSTOM
        saveAmbientSoundscape(appContext, AmbientSoundscape.CUSTOM)
        if (effectiveActivePreset?.ambientSoundId == null) {
            sendAmbientUpdateToService(AmbientSoundscape.CUSTOM, effectiveAmbientVolumePercent, uriString)
        }
    }

    fun exportHistoryToUri(uri: Uri?) {
        if (uri == null) return
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val csv = exportSessionHistoryToCsv(appContext)
                val exportedCount = getLocalSessionHistory(appContext).size
                val outputStream = appContext.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Cannot open output stream for $uri")
                outputStream.use { stream ->
                    stream.write(csv.toByteArray(Charsets.UTF_8))
                    stream.flush()
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        appContext,
                        appContext.getString(R.string.toast_backup_export_success, exportedCount),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        appContext,
                        appContext.getString(R.string.toast_backup_export_error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun importHistoryFromUri(uri: Uri?) {
        if (uri == null) return
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val csvContent = appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                } ?: throw IllegalStateException("Cannot open input stream for $uri")

                val result = importSessionHistoryFromCsv(appContext, csvContent)
                val updatedHistory = getLocalSessionHistory(appContext)
                withContext(Dispatchers.Main) {
                    sessionHistoryList = updatedHistory
                    val appliedCount = result.importedCount + result.updatedCount
                    val msg = if (appliedCount > 0) {
                        appContext.getString(
                            R.string.toast_backup_import_success,
                            appliedCount,
                            result.skippedDuplicates
                        )
                    } else {
                        appContext.getString(
                            R.string.toast_backup_import_none,
                            result.skippedDuplicates
                        )
                    }
                    Toast.makeText(appContext, msg, Toast.LENGTH_LONG).show()
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        appContext,
                        appContext.getString(R.string.toast_backup_import_error),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun onHealthPermissionsResult(grantedPermissions: Set<String>) {
        if (grantedPermissions.containsAll(healthConnectManager.permissions)) {
            isHealthConnected = true
            saveHealthConnectedState(context, true)
            coroutineScope.launch {
                syncPendingSessionsToHealthConnect(context, healthConnectManager)
            }
            Toast.makeText(context, context.getString(R.string.toast_health_connected), Toast.LENGTH_SHORT).show()
        } else {
            isHealthConnected = false
            saveHealthConnectedState(context, false)
            Toast.makeText(context, context.getString(R.string.toast_health_permission_denied), Toast.LENGTH_SHORT).show()
        }
    }

    fun connectToHealth(launchPermissions: (Set<String>) -> Unit) {
        when (healthConnectManager.getMindfulnessAvailability()) {
            HealthConnectAvailability.AVAILABLE -> {
                launchPermissions(healthConnectManager.permissions)
            }
            HealthConnectAvailability.UPDATE_REQUIRED -> {
                Toast.makeText(
                    context,
                    context.getString(R.string.toast_health_install),
                    Toast.LENGTH_LONG
                ).show()
                openHealthConnectInPlayStore()
            }
            HealthConnectAvailability.MINDFULNESS_UNSUPPORTED -> {
                Toast.makeText(
                    context,
                    context.getString(R.string.toast_health_mindfulness_unsupported),
                    Toast.LENGTH_LONG
                ).show()
            }
            HealthConnectAvailability.UNSUPPORTED -> {
                Toast.makeText(
                    context,
                    context.getString(R.string.toast_health_unsupported),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun resyncHealth() {
        if (isResyncing) return
        isResyncing = true
        coroutineScope.launch {
            try {
                val ok = resyncHistoryToHealthConnect(context, healthConnectManager)
                val msg = if (ok) {
                    context.getString(R.string.toast_health_resync_done)
                } else {
                    context.getString(R.string.toast_health_permission_denied)
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            } finally {
                isResyncing = false
            }
        }
    }

    fun updatePrepTime(secs: Int) {
        prepTimeSeconds = secs
        savePrepTime(context, secs)
    }

    fun updateIntervalMins(mins: Int) {
        intervalMins = mins
        saveIntervalMins(context, mins)
    }

    fun updateGongFreq(freq: Double) {
        gongFreqHz = freq
        saveGongFrequency(context, freq)
    }

    fun updateIntervalGongFreq(freq: Double) {
        intervalGongFreqHz = freq
        saveIntervalGongFrequency(context, freq)
    }

    fun updateGongVolume(vol: Int) {
        gongVolumePercent = vol
        saveGongVolume(context, vol)
    }

    fun updateAlertMode(mode: Int) {
        alertMode = mode
        saveAlertMode(context, mode)
    }

    fun updateStartGongCount(count: Int) {
        val clamped = count.coerceIn(1, 3)
        startGongCount = clamped
        saveStartGongCount(context, clamped)
    }

    fun updateIntervalGongCount(count: Int) {
        val clamped = count.coerceIn(1, 3)
        intervalGongCount = clamped
        saveIntervalGongCount(context, clamped)
    }

    fun updateEndGongCount(count: Int) {
        val clamped = count.coerceIn(1, 3)
        endGongCount = clamped
        saveEndGongCount(context, clamped)
    }

    fun updateTimerStyle(style: Int) {
        timerStyle = style
        saveTimerStyle(context, style)
    }

    fun updateAutoDnd(enabled: Boolean) {
        val granted = isDndPermissionGranted(context)
        dndGranted = granted
        autoDndEnabled = enabled
        saveAutoDnd(context, enabled)
        if (enabled && !granted) {
            requestDndAccess(context)
        }
    }

    fun updateAmbientSoundscape(sound: AmbientSoundscape) {
        ambientSoundscape = sound
        saveAmbientSoundscape(context, sound)
        if (effectiveActivePreset?.ambientSoundId == null) {
            sendAmbientUpdateToService(sound, effectiveAmbientVolumePercent, customAmbientUri)
        }
    }

    fun updateAmbientVolume(vol: Int) {
        ambientVolumePercent = vol
        saveAmbientVolume(context, vol)
        if (effectiveActivePreset?.ambientVolumePercent == null) {
            sendAmbientUpdateToService(effectiveAmbientSoundscape, vol, effectiveCustomAmbientUri)
        }
    }

    fun updateReminderSettings(updated: MeditationReminderSettings) {
        reminderSettings = updated
        saveReminderSettings(context, updated)
        scheduleMeditationReminder(
            context,
            updated,
            afterTrigger = false,
            preserveExistingFuture = false
        )
    }

    fun syncIdleDurationForPreset(targetPreset: MeditationPreset?) {
        if (!isInitialState) return
        val targetTime = targetPreset?.durationSeconds ?: getSavedSelectedTime(context)
        if (targetTime > 0) {
            lastTimedSeconds = targetTime
        }
        selectedTimeInSeconds = targetTime
        activeSessionPlannedSeconds = targetTime
        timeLeftInSeconds = if (targetTime == -1) 0 else targetTime
        isOvertime = false
        overtimeSeconds = 0
        sessionStartTime = null
        if (!StillTimerService.isRunning && !StillTimerService.timerState.value.isPaused) {
            StillTimerService.resetState(targetTime, practiceMode)
        }
    }

    fun applyPresetSelection(presetId: String?) {
        activePresetId = presetId
        saveActivePresetId(context, presetId)
        syncIdleDurationForPreset(presets.firstOrNull { it.id == presetId })
    }

    fun saveEditedPreset(editedPreset: MeditationPreset) {
        val updated = savePreset(context, editedPreset)
        presets = updated
        if (editedPreset.id == activePresetId) {
            val refreshed = updated.firstOrNull { it.id == editedPreset.id }
            syncIdleDurationForPreset(refreshed)
            if (StillTimerService.isRunning && effectiveActivePreset != null && refreshed != null) {
                val liveSound = refreshed.effectiveAmbientSoundscape() ?: ambientSoundscape
                val liveVolume = refreshed.ambientVolumePercent ?: ambientVolumePercent
                val liveCustomUri = if (refreshed.ambientSoundId != null) {
                    if (liveSound == AmbientSoundscape.CUSTOM) {
                        refreshed.customAmbientUri ?: customAmbientUri
                    } else {
                        null
                    }
                } else {
                    customAmbientUri
                }
                sendAmbientUpdateToService(liveSound, liveVolume, liveCustomUri)
            }
        }
    }

    fun deletePresetById(deletedId: String) {
        val updated = deletePreset(context, deletedId)
        presets = updated
        if (activePresetId == deletedId) {
            activePresetId = null
            syncIdleDurationForPreset(null)
        }
    }

    fun buildCurrentGlobalSnapshot(selectedPalette: StillColorPalette): MeditationPreset =
        MeditationPreset(
            name = "",
            durationSeconds = getSavedSelectedTime(context),
            prepSeconds = prepTimeSeconds,
            gongFreqHz = gongFreqHz,
            gongVolumePercent = gongVolumePercent,
            alertMode = alertMode,
            intervalMins = intervalMins,
            intervalGongFreqHz = intervalGongFreqHz,
            ambientSoundId = ambientSoundscape.id,
            ambientVolumePercent = ambientVolumePercent,
            customAmbientUri = if (ambientSoundscape == AmbientSoundscape.CUSTOM) customAmbientUri else null,
            customAmbientName = if (ambientSoundscape == AmbientSoundscape.CUSTOM) customAmbientName else null,
            timerStyle = timerStyle,
            colorPaletteId = selectedPalette.id,
            autoDndEnabled = autoDndEnabled,
            startGongCount = startGongCount,
            intervalGongCount = intervalGongCount,
            endGongCount = endGongCount
        )

    private fun openHealthConnectInPlayStore() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))
            context.startActivity(intent)
        } catch (_: Exception) {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"))
            context.startActivity(webIntent)
        }
    }
}

@Composable
internal fun rememberStillScreenStateHolder(
    context: Context,
    initialShowHealthRationale: Boolean
): StillScreenStateHolder {
    val coroutineScope = rememberCoroutineScope()
    val healthConnectManager = remember(context) { HealthConnectManager(context) }
    return remember(context, coroutineScope, healthConnectManager) {
        StillScreenStateHolder(
            context = context,
            coroutineScope = coroutineScope,
            healthConnectManager = healthConnectManager,
            initialShowHealthRationale = initialShowHealthRationale
        )
    }
}
