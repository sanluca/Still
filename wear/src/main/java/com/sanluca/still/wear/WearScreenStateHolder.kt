package com.sanluca.still.wear

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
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
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.wear.tiles.TileService
import com.sanluca.still.core.BREATHING_UNLIMITED_DURATION_SEC
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.BreathingSnapshot
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesSnapshot
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.RiteOneMode
import com.sanluca.still.core.TibetanRite
import com.sanluca.still.core.cancelGongVibration
import com.sanluca.still.core.splitChainedSessionSegments
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

internal fun computeWearSessionDurationSeconds(
    practiceMode: PracticeMode,
    isChainedMeditation: Boolean,
    chainedMeditationPlannedSeconds: Int,
    selectedTimeInSeconds: Int,
    timeLeftInSeconds: Int,
    isOvertime: Boolean,
    overtimeSeconds: Int,
    guidedActualElapsedMs: Long,
    includeExtra: Boolean
): Int {
    val extraSec = if (includeExtra && isOvertime) overtimeSeconds.coerceAtLeast(0) else 0
    return when {
        practiceMode == PracticeMode.MEDITATION -> {
            val plannedSec = if (selectedTimeInSeconds > 0) {
                if (isOvertime) selectedTimeInSeconds else (selectedTimeInSeconds - timeLeftInSeconds).coerceAtLeast(0)
            } else {
                timeLeftInSeconds.coerceAtLeast(0)
            }
            plannedSec + extraSec
        }
        practiceMode == PracticeMode.FIVE_RITES && isChainedMeditation -> {
            val ritesRealSec = (guidedActualElapsedMs / 1000L).toInt().coerceAtLeast(0)
            val meditationSec = if (chainedMeditationPlannedSeconds > 0) {
                if (isOvertime) chainedMeditationPlannedSeconds else (chainedMeditationPlannedSeconds - timeLeftInSeconds).coerceAtLeast(0)
            } else {
                timeLeftInSeconds.coerceAtLeast(0)
            }
            ritesRealSec + meditationSec + extraSec
        }
        else -> {
            val guidedRealSec = (guidedActualElapsedMs / 1000L).toInt().coerceAtLeast(0)
            guidedRealSec + extraSec
        }
    }
}

internal fun isWearTimerInitialState(
    isTimerRunning: Boolean,
    isOvertime: Boolean,
    hasSessionStartTime: Boolean,
    isChainedMeditation: Boolean,
    isGuidedCompleted: Boolean,
    guidedActualElapsedMs: Long,
    practiceMode: PracticeMode,
    selectedTimeInSeconds: Int,
    timeLeftInSeconds: Int
): Boolean = !isTimerRunning &&
    !isOvertime &&
    !hasSessionStartTime &&
    !isChainedMeditation &&
    !isGuidedCompleted &&
    guidedActualElapsedMs == 0L &&
    (practiceMode != PracticeMode.MEDITATION ||
        timeLeftInSeconds == selectedTimeInSeconds ||
        (selectedTimeInSeconds == -1 && timeLeftInSeconds == 0))

internal fun resolveTimeLeftAfterMeditationSelection(
    practiceMode: PracticeMode,
    wasInitialState: Boolean,
    newSelectedTimeInSeconds: Int,
    currentTimeLeftInSeconds: Int
): Int = if (practiceMode == PracticeMode.MEDITATION && wasInitialState) {
    if (newSelectedTimeInSeconds == -1) 0 else newSelectedTimeInSeconds
} else {
    currentTimeLeftInSeconds
}

internal fun hasStartedWearSession(
    hasSessionStartTime: Boolean,
    isOvertime: Boolean,
    isChainedMeditation: Boolean,
    isGuidedCompleted: Boolean,
    guidedActualElapsedMs: Long
): Boolean = hasSessionStartTime ||
    isOvertime ||
    isChainedMeditation ||
    isGuidedCompleted ||
    guidedActualElapsedMs > 0L

private class PendingAmbientTick {
    var hasPending: Boolean = false
    var snapshot: WearTimerSnapshot = WearTimerSnapshot()
}

@Stable
internal class WearScreenStateHolder(
    private val context: Context
) {
    private val initialSnapshot: WearTimerSnapshot = StillTimerService.timerState.value
    private val initialRunning: Boolean = StillTimerService.isServiceRunning || initialSnapshot.isRunning
    private val initialPaused: Boolean = !initialRunning && initialSnapshot.isPaused
    private var serviceCommandActive: Boolean = initialRunning
    private var lastClockIs24Hour: Boolean = DateFormat.is24HourFormat(context)
    private var lastClockLocale: Locale = Locale.getDefault()
    private var clockFormatter: SimpleDateFormat = createClockFormatter(lastClockIs24Hour, lastClockLocale)
    private val pendingAmbientTick = PendingAmbientTick()

    var practiceMode by mutableStateOf(
        if (initialRunning || initialPaused) initialSnapshot.practiceMode else getSavedPracticeMode(context)
    )
    var fiveRitesFollowUpMeditation by mutableStateOf(isFiveRitesFollowUpMeditationEnabled(context))
    var breathingConfig by mutableStateOf(getSavedBreathingConfig(context))
    var fiveRitesConfig by mutableStateOf(getSavedFiveRitesConfig(context))
    var guidedKeepScreenOn by mutableStateOf(isGuidedKeepScreenOnEnabled(context))
    var previewRiteIndex by mutableIntStateOf(0)

    var selectedTimeInSeconds by mutableIntStateOf(
        if ((initialRunning || initialPaused) && initialSnapshot.practiceMode == PracticeMode.MEDITATION) {
            initialSnapshot.initialTime
        } else {
            getSavedSelectedTime(context)
        }
    )
    var prepTimeSeconds by mutableIntStateOf(getSavedPrepTime(context))
    var gongFreqHz by mutableDoubleStateOf(getSavedGongFrequency(context))
    var gongVolumePercent by mutableIntStateOf(getSavedGongVolume(context))
    var alertMode by mutableIntStateOf(getSavedAlertMode(context))
    var intervalMins by mutableIntStateOf(getSavedIntervalMins(context))
    var startGongCount by mutableIntStateOf(getSavedStartGongCount(context))
    var intervalGongCount by mutableIntStateOf(getSavedIntervalGongCount(context))
    var endGongCount by mutableIntStateOf(getSavedEndGongCount(context))
    var currentClockText by mutableStateOf(clockFormatter.format(Date()))

    var isPreparing by mutableStateOf(if (initialRunning) initialSnapshot.isPreparing else false)
    var prepTimeLeftSeconds by mutableIntStateOf(if (initialRunning) initialSnapshot.prepLeft else 0)
    var timeLeftInSeconds by mutableIntStateOf(
        if (initialRunning || initialPaused) {
            initialSnapshot.timeLeft
        } else {
            idleDisplayTimeSeconds()
        }
    )
    var isOvertime by mutableStateOf(if (initialRunning || initialPaused) initialSnapshot.isOvertime else false)
    var overtimeSeconds by mutableIntStateOf(if (initialRunning || initialPaused) initialSnapshot.overtimeSeconds else 0)

    var isChainedMeditation by mutableStateOf(
        if (initialRunning || initialPaused) initialSnapshot.isChainedMeditation else false
    )
    var chainedMeditationPlannedSeconds by mutableIntStateOf(
        if (initialRunning || initialPaused) initialSnapshot.chainedMeditationPlannedSeconds else 0
    )
    var breathingSnapshot by mutableStateOf(
        if (initialRunning || initialPaused) initialSnapshot.breathingSnapshot else null
    )
    var fiveRitesSnapshot by mutableStateOf(
        if (initialRunning || initialPaused) initialSnapshot.fiveRitesSnapshot else null
    )
    var guidedElapsedMs by mutableLongStateOf(
        if (initialRunning || initialPaused) initialSnapshot.guidedElapsedMs else 0L
    )
    var guidedActualElapsedMs by mutableLongStateOf(
        if (initialRunning || initialPaused) initialSnapshot.guidedActualElapsedMs else 0L
    )
    var isGuidedCompleted by mutableStateOf(
        if (initialRunning || initialPaused) initialSnapshot.isGuidedCompleted else false
    )

    var isTimerRunning by mutableStateOf(initialRunning)
    var hasObservedRunningService by mutableStateOf(initialRunning)
    var pendingStartAfterNotificationPermission by mutableStateOf(false)
    var sessionStartTime by mutableStateOf<Instant?>(
        when {
            (initialRunning && !initialSnapshot.isPreparing) || initialPaused ->
                initialSnapshot.sessionStartEpochMilli?.let(Instant::ofEpochMilli) ?: Instant.now()
            else -> null
        }
    )

    val practiceChoice: WearPracticeChoice
        get() = WearPracticeChoice.from(practiceMode, fiveRitesFollowUpMeditation)

    val activePreviewRite: TibetanRite
        get() {
            val activeRites = fiveRitesConfig.normalized().activeRites()
            return activeRites.getOrElse(previewRiteIndex.mod(activeRites.size.coerceAtLeast(1))) {
                activeRites.firstOrNull() ?: TibetanRite.RITE_1
            }
        }

    val effectiveSelectedTimeForDisplay: Int
        get() = when {
            isChainedMeditation -> chainedMeditationPlannedSeconds
            practiceMode == PracticeMode.BREATHING -> breathingConfig.totalDurationSec
            practiceMode == PracticeMode.FIVE_RITES ->
                ((fiveRitesConfig.totalDurationMs() + 999L) / 1000L).toInt().coerceAtLeast(1)
            else -> selectedTimeInSeconds
        }

    val progress: Float
        get() = when {
            isChainedMeditation -> if (chainedMeditationPlannedSeconds > 0) {
                (timeLeftInSeconds.toFloat() / chainedMeditationPlannedSeconds.toFloat()).coerceIn(0f, 1f)
            } else {
                1f
            }
            practiceMode == PracticeMode.BREATHING -> breathingSnapshot?.let { snap ->
                if (snap.isUnlimited) 1f else (1f - snap.sessionProgress).coerceIn(0f, 1f)
            } ?: 1f
            practiceMode == PracticeMode.FIVE_RITES -> fiveRitesSnapshot?.let { snap ->
                (1f - snap.sessionProgress).coerceIn(0f, 1f)
            } ?: 1f
            else -> if (selectedTimeInSeconds > 0) {
                (timeLeftInSeconds.toFloat() / selectedTimeInSeconds.toFloat()).coerceIn(0f, 1f)
            } else {
                1f
            }
        }

    val isInitialState: Boolean
        get() = isWearTimerInitialState(
            isTimerRunning = isTimerRunning,
            isOvertime = isOvertime,
            hasSessionStartTime = sessionStartTime != null,
            isChainedMeditation = isChainedMeditation,
            isGuidedCompleted = isGuidedCompleted,
            guidedActualElapsedMs = guidedActualElapsedMs,
            practiceMode = practiceMode,
            selectedTimeInSeconds = selectedTimeInSeconds,
            timeLeftInSeconds = timeLeftInSeconds
        )

    val showSettingsPage: Boolean
        get() = !isTimerRunning && !isOvertime && sessionStartTime == null

    private fun idleDisplayTimeSeconds(): Int = when (practiceMode) {
        PracticeMode.MEDITATION -> if (selectedTimeInSeconds == -1) 0 else selectedTimeInSeconds
        PracticeMode.BREATHING -> if (breathingConfig.isUnlimited) 0 else breathingConfig.totalDurationSec
        PracticeMode.FIVE_RITES -> ((fiveRitesConfig.totalDurationMs() + 999L) / 1000L).toInt().coerceAtLeast(1)
    }

    private fun requestTileRefresh() {
        try {
            TileService.getUpdater(context.applicationContext).requestUpdate(StillTileService::class.java)
        } catch (_: Exception) {
        }
    }

    private fun createClockFormatter(is24Hour: Boolean, locale: Locale): SimpleDateFormat =
        SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm", locale)

    fun refreshClock() {
        val is24Hour = DateFormat.is24HourFormat(context)
        val locale = Locale.getDefault()
        if (is24Hour != lastClockIs24Hour || locale != lastClockLocale) {
            lastClockIs24Hour = is24Hour
            lastClockLocale = locale
            clockFormatter = createClockFormatter(is24Hour, locale)
        }
        currentClockText = clockFormatter.format(Date())
    }

    fun onServiceSnapshot(snapshot: WearTimerSnapshot, isAmbient: Boolean) {
        if (snapshot.isRunning) {
            hasObservedRunningService = true
            if (!isTimerRunning) {
                isTimerRunning = true
            }
            val urgentTransition = (snapshot.isOvertime && !isOvertime) ||
                (snapshot.isChainedMeditation && !isChainedMeditation)
            if (isAmbient && !urgentTransition) {
                // In Ambient Mode evita ricomposizioni Compose ad alta frequenza
                pendingAmbientTick.snapshot = snapshot
                pendingAmbientTick.hasPending = true
            } else {
                pendingAmbientTick.hasPending = false
                applySnapshot(snapshot)
            }
        } else if (hasObservedRunningService && !StillTimerService.isServiceRunning && isTimerRunning) {
            hasObservedRunningService = false
            serviceCommandActive = false
            isTimerRunning = false
            isPreparing = false
        }
    }

    fun flushAmbientTickIfNeeded() {
        refreshClock()
        if (pendingAmbientTick.hasPending && isTimerRunning) {
            pendingAmbientTick.hasPending = false
            applySnapshot(pendingAmbientTick.snapshot)
        }
    }

    fun onResume() {
        if (StillTimerService.isServiceRunning) {
            val snap = StillTimerService.timerState.value
            isTimerRunning = true
            if (snap.isRunning) {
                applySnapshot(snap)
            }
        } else if (isInitialState) {
            // Sincronizza eventuali cambi di pratica effettuati direttamente dal Wear OS Tile
            val savedChoice = getSavedWearPracticeChoice(context)
            if (savedChoice != practiceChoice) {
                practiceMode = savedChoice.practiceMode
                fiveRitesFollowUpMeditation = savedChoice.withFollowUpMeditation
                previewRiteIndex = 0
                timeLeftInSeconds = idleDisplayTimeSeconds()
            }
        }
        try {
            flushPendingSessionsToPhone(context)
        } catch (_: Exception) {
        }
    }

    fun syncServiceForRunningState() {
        if (isTimerRunning) {
            if (!serviceCommandActive && !StillTimerService.isServiceRunning) {
                serviceCommandActive = true
                val followUpSec = if (practiceMode == PracticeMode.FIVE_RITES && fiveRitesFollowUpMeditation) {
                    selectedTimeInSeconds
                } else {
                    0
                }
                if (sessionStartTime == null) {
                    val serviceIntent = Intent(context, StillTimerService::class.java).apply {
                        action = StillTimerService.ACTION_START
                        putExtra(StillTimerService.EXTRA_PRACTICE_MODE, practiceMode.id)
                        putExtra(StillTimerService.EXTRA_FREQ, gongFreqHz)
                        putExtra(StillTimerService.EXTRA_TIME, selectedTimeInSeconds)
                        putExtra(StillTimerService.EXTRA_INITIAL_TIME, selectedTimeInSeconds)
                        putExtra(StillTimerService.EXTRA_PREP, prepTimeSeconds)
                        putExtra(StillTimerService.EXTRA_ALERT_MODE, alertMode)
                        putExtra(StillTimerService.EXTRA_VOLUME, gongVolumePercent)
                        putExtra(StillTimerService.EXTRA_INTERVAL_MINS, intervalMins)
                        putExtra(StillTimerService.EXTRA_START_COUNT, startGongCount)
                        putExtra(StillTimerService.EXTRA_INTERVAL_COUNT, intervalGongCount)
                        putExtra(StillTimerService.EXTRA_END_COUNT, endGongCount)
                        putExtra(StillTimerService.EXTRA_BREATHING_PATTERN, breathingConfig.pattern.id)
                        putExtra(StillTimerService.EXTRA_BREATHING_DURATION_SEC, breathingConfig.totalDurationSec)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_REPS, fiveRitesConfig.targetReps)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_RITE1_MODE, fiveRitesConfig.riteOneMode.id)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_RITE1_DURATION_SEC, fiveRitesConfig.riteOneDurationSec)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_CADENCE_SEC, fiveRitesConfig.repCadenceSec)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_REST_SEC, fiveRitesConfig.restBetweenRitesSec)
                        putExtra(StillTimerService.EXTRA_FOLLOW_UP_MEDITATION_SEC, followUpSec)
                    }
                    context.startForegroundService(serviceIntent)
                } else {
                    // Resume
                    val plannedForElapsed = if (isChainedMeditation) chainedMeditationPlannedSeconds else selectedTimeInSeconds
                    val elapsedBeforePause = when {
                        plannedForElapsed == -1 -> timeLeftInSeconds.coerceAtLeast(0)
                        isOvertime -> plannedForElapsed.coerceAtLeast(0) + overtimeSeconds.coerceAtLeast(0)
                        else -> (plannedForElapsed - timeLeftInSeconds).coerceAtLeast(0)
                    }
                    val serviceIntent = Intent(context, StillTimerService::class.java).apply {
                        action = StillTimerService.ACTION_START
                        putExtra(StillTimerService.EXTRA_PRACTICE_MODE, practiceMode.id)
                        putExtra(StillTimerService.EXTRA_FREQ, gongFreqHz)
                        putExtra(StillTimerService.EXTRA_TIME, timeLeftInSeconds)
                        putExtra(StillTimerService.EXTRA_INITIAL_TIME, selectedTimeInSeconds)
                        putExtra(StillTimerService.EXTRA_PREP, -1)
                        putExtra(StillTimerService.EXTRA_ALERT_MODE, alertMode)
                        putExtra(StillTimerService.EXTRA_VOLUME, gongVolumePercent)
                        putExtra(StillTimerService.EXTRA_IS_OVERTIME, isOvertime)
                        putExtra(StillTimerService.EXTRA_OVERTIME_SECONDS, overtimeSeconds)
                        putExtra(StillTimerService.EXTRA_INTERVAL_MINS, intervalMins)
                        putExtra(StillTimerService.EXTRA_START_COUNT, startGongCount)
                        putExtra(StillTimerService.EXTRA_INTERVAL_COUNT, intervalGongCount)
                        putExtra(StillTimerService.EXTRA_END_COUNT, endGongCount)
                        putExtra(StillTimerService.EXTRA_ELAPSED_OFFSET, elapsedBeforePause)
                        putExtra(StillTimerService.EXTRA_BREATHING_PATTERN, breathingConfig.pattern.id)
                        putExtra(StillTimerService.EXTRA_BREATHING_DURATION_SEC, breathingConfig.totalDurationSec)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_REPS, fiveRitesConfig.targetReps)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_RITE1_MODE, fiveRitesConfig.riteOneMode.id)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_RITE1_DURATION_SEC, fiveRitesConfig.riteOneDurationSec)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_CADENCE_SEC, fiveRitesConfig.repCadenceSec)
                        putExtra(StillTimerService.EXTRA_FIVE_RITES_REST_SEC, fiveRitesConfig.restBetweenRitesSec)
                        putExtra(StillTimerService.EXTRA_FOLLOW_UP_MEDITATION_SEC, followUpSec)
                        putExtra(StillTimerService.EXTRA_GUIDED_ELAPSED_MS, guidedElapsedMs)
                        putExtra(StillTimerService.EXTRA_GUIDED_ACTUAL_ELAPSED_MS, guidedActualElapsedMs)
                        putExtra(StillTimerService.EXTRA_IS_CHAINED_MEDITATION, isChainedMeditation)
                        putExtra(StillTimerService.EXTRA_CHAINED_PLANNED_SEC, chainedMeditationPlannedSeconds)
                    }
                    context.startForegroundService(serviceIntent)
                }
            }
        } else {
            hasObservedRunningService = false
            if (serviceCommandActive || StillTimerService.isServiceRunning) {
                serviceCommandActive = false
                val pauseIntent = Intent(context, StillTimerService::class.java).apply {
                    action = if (sessionStartTime != null) {
                        StillTimerService.ACTION_PAUSE
                    } else {
                        StillTimerService.ACTION_STOP
                    }
                }
                context.startService(pauseIntent)
            }
            isPreparing = false
        }
    }

    fun selectPracticeChoice(choice: WearPracticeChoice) {
        if (!isInitialState) return
        practiceMode = choice.practiceMode
        fiveRitesFollowUpMeditation = choice.withFollowUpMeditation
        previewRiteIndex = 0
        saveWearPracticeChoice(context, choice)
        timeLeftInSeconds = idleDisplayTimeSeconds()
        requestTileRefresh()
    }

    fun cycleIdlePreviewRite() {
        val count = fiveRitesConfig.normalized().activeRites().size.coerceAtLeast(1)
        previewRiteIndex = (previewRiteIndex + 1) % count
    }

    fun skipCurrentGuidedStage() {
        if (!isTimerRunning || practiceMode != PracticeMode.FIVE_RITES || isPreparing || isChainedMeditation) return
        val skipIntent = Intent(context, StillTimerService::class.java).apply {
            action = StillTimerService.ACTION_SKIP_GUIDED_STAGE
        }
        context.startService(skipIntent)
    }

    fun updateTimeSelection(newTime: Int) {
        val wasInitial = isInitialState
        selectedTimeInSeconds = newTime
        saveSelectedTime(context, newTime)
        timeLeftInSeconds = resolveTimeLeftAfterMeditationSelection(
            practiceMode = practiceMode,
            wasInitialState = wasInitial,
            newSelectedTimeInSeconds = newTime,
            currentTimeLeftInSeconds = timeLeftInSeconds
        )
        requestTileRefresh()
    }

    fun updateBreathingPattern(pattern: BreathingPattern) {
        val updated = breathingConfig.copy(pattern = pattern).normalized()
        breathingConfig = updated
        saveBreathingConfig(context, updated)
        requestTileRefresh()
    }

    fun updateBreathingDurationSec(durationSec: Int) {
        val updated = breathingConfig.copy(totalDurationSec = durationSec).normalized()
        breathingConfig = updated
        saveBreathingConfig(context, updated)
        if (practiceMode == PracticeMode.BREATHING && isInitialState) {
            timeLeftInSeconds = if (updated.isUnlimited) 0 else updated.totalDurationSec
        }
        requestTileRefresh()
    }

    fun stepBreathingDuration(deltaSec: Int) {
        val current = breathingConfig.totalDurationSec
        val next = when {
            deltaSec < 0 && current == BREATHING_UNLIMITED_DURATION_SEC -> BREATHING_UNLIMITED_DURATION_SEC
            deltaSec < 0 && current <= 60 -> BREATHING_UNLIMITED_DURATION_SEC
            deltaSec < 0 -> (current + deltaSec).coerceAtLeast(60)
            deltaSec > 0 && current == BREATHING_UNLIMITED_DURATION_SEC -> 60
            else -> (current + deltaSec).coerceAtMost(3600)
        }
        updateBreathingDurationSec(next)
    }

    fun updateFiveRitesConfig(updated: FiveRitesConfig) {
        val norm = updated.normalized()
        fiveRitesConfig = norm
        saveFiveRitesConfig(context, norm)
        if (practiceMode == PracticeMode.FIVE_RITES && isInitialState) {
            timeLeftInSeconds = ((norm.totalDurationMs() + 999L) / 1000L).toInt().coerceAtLeast(1)
        }
        requestTileRefresh()
    }

    fun updateGuidedKeepScreenOn(enabled: Boolean) {
        guidedKeepScreenOn = enabled
        setGuidedKeepScreenOnEnabled(context, enabled)
    }

    fun updateAlertMode(modeValue: Int) {
        alertMode = modeValue
        saveAlertMode(context, modeValue)
        requestTileRefresh()
    }

    fun updateGongFreq(freq: Double) {
        gongFreqHz = freq
        saveGongFrequency(context, freq)
    }

    fun updateGongVolume(newVol: Int) {
        gongVolumePercent = newVol
        saveGongVolume(context, newVol)
    }

    fun updatePrepTime(newPrep: Int) {
        prepTimeSeconds = newPrep
        savePrepTime(context, newPrep)
        requestTileRefresh()
    }

    fun updateIntervalMins(newMins: Int) {
        val clamped = newMins.coerceIn(0, 999)
        intervalMins = clamped
        saveIntervalMins(context, clamped)
        requestTileRefresh()
    }

    fun updateStartGongCount(newCount: Int) {
        val clamped = newCount.coerceIn(1, 3)
        startGongCount = clamped
        saveStartGongCount(context, clamped)
    }

    fun updateIntervalGongCount(newCount: Int) {
        val clamped = newCount.coerceIn(1, 3)
        intervalGongCount = clamped
        saveIntervalGongCount(context, clamped)
    }

    fun updateEndGongCount(newCount: Int) {
        val clamped = newCount.coerceIn(1, 3)
        endGongCount = clamped
        saveEndGongCount(context, clamped)
    }

    fun toggleTimer(onRequestNotificationPermission: (String) -> Unit) {
        if (!isTimerRunning) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                pendingStartAfterNotificationPermission = true
                onRequestNotificationPermission(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                isTimerRunning = true
            }
        } else {
            isTimerRunning = false
        }
    }

    fun onNotificationPermissionResult() {
        if (pendingStartAfterNotificationPermission) {
            pendingStartAfterNotificationPermission = false
            isTimerRunning = true
        }
    }

    fun resetTimerState() {
        cancelGongVibration(context)
        if (serviceCommandActive || StillTimerService.isServiceRunning) {
            serviceCommandActive = false
            val stopIntent = Intent(context, StillTimerService::class.java).apply {
                action = StillTimerService.ACTION_STOP
            }
            context.startService(stopIntent)
        }
        hasObservedRunningService = false
        StillTimerService.clearHeartRateSamples()
        StillTimerService.clearPausedSnapshot(selectedTimeInSeconds, practiceMode)
        pendingAmbientTick.hasPending = false

        isTimerRunning = false
        isOvertime = false
        overtimeSeconds = 0
        isChainedMeditation = false
        chainedMeditationPlannedSeconds = 0
        breathingSnapshot = null
        fiveRitesSnapshot = null
        guidedElapsedMs = 0L
        guidedActualElapsedMs = 0L
        isGuidedCompleted = false
        timeLeftInSeconds = idleDisplayTimeSeconds()
        sessionStartTime = null
    }

    fun saveAndFinishSession(includeExtra: Boolean) {
        if (!hasStartedWearSession(
                hasSessionStartTime = sessionStartTime != null,
                isOvertime = isOvertime,
                isChainedMeditation = isChainedMeditation,
                isGuidedCompleted = isGuidedCompleted,
                guidedActualElapsedMs = guidedActualElapsedMs
            )
        ) {
            resetTimerState()
            return
        }
        val sessionPracticeMode = practiceMode
        val totalSec = computeWearSessionDurationSeconds(
            practiceMode = sessionPracticeMode,
            isChainedMeditation = isChainedMeditation,
            chainedMeditationPlannedSeconds = chainedMeditationPlannedSeconds,
            selectedTimeInSeconds = selectedTimeInSeconds,
            timeLeftInSeconds = timeLeftInSeconds,
            isOvertime = isOvertime,
            overtimeSeconds = overtimeSeconds,
            guidedActualElapsedMs = guidedActualElapsedMs,
            includeExtra = includeExtra
        )
        val meditationElapsedSec = if (sessionPracticeMode == PracticeMode.FIVE_RITES && isChainedMeditation) {
            val extraSec = if (includeExtra && isOvertime) overtimeSeconds.coerceAtLeast(0) else 0
            val baseMedSec = if (chainedMeditationPlannedSeconds > 0) {
                if (isOvertime) {
                    chainedMeditationPlannedSeconds
                } else {
                    (chainedMeditationPlannedSeconds - timeLeftInSeconds).coerceAtLeast(0)
                }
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
            val hrSummary = StillTimerService.getHeartRateSummary()
            if (BuildConfig.DEBUG) {
                Log.d(
                    "WearScreenStateHolder",
                    "Sending ${segments.size} session segment(s) to phone: " +
                        segments.joinToString {
                            "${it.practiceMode.id}[${it.startEpochSec}..${it.endEpochSec}](${it.durationSec}s)"
                        }
                )
            }
            for (segment in segments) {
                sendSessionToPhone(
                    context = context,
                    durationSec = segment.durationSec,
                    startInstant = Instant.ofEpochSecond(segment.startEpochSec),
                    endInstant = Instant.ofEpochSecond(segment.endEpochSec),
                    startBpm = hrSummary.startBpm,
                    endBpm = hrSummary.endBpm,
                    avgBpm = hrSummary.avgBpm,
                    practiceMode = segment.practiceMode
                )
            }
            Toast.makeText(
                context,
                context.getString(R.string.toast_sync_success),
                Toast.LENGTH_SHORT
            ).show()
        }

        resetTimerState()
    }

    private fun applySnapshot(snapshot: WearTimerSnapshot) {
        practiceMode = snapshot.practiceMode
        isPreparing = snapshot.isPreparing
        prepTimeLeftSeconds = snapshot.prepLeft
        timeLeftInSeconds = snapshot.timeLeft
        isOvertime = snapshot.isOvertime
        overtimeSeconds = snapshot.overtimeSeconds
        isChainedMeditation = snapshot.isChainedMeditation
        chainedMeditationPlannedSeconds = snapshot.chainedMeditationPlannedSeconds
        breathingSnapshot = snapshot.breathingSnapshot
        fiveRitesSnapshot = snapshot.fiveRitesSnapshot
        guidedElapsedMs = snapshot.guidedElapsedMs
        guidedActualElapsedMs = snapshot.guidedActualElapsedMs
        isGuidedCompleted = snapshot.isGuidedCompleted
        if (snapshot.practiceMode == PracticeMode.MEDITATION) {
            selectedTimeInSeconds = snapshot.initialTime
        }

        if (sessionStartTime == null && !snapshot.isPreparing && isTimerRunning) {
            sessionStartTime = snapshot.sessionStartEpochMilli?.let(Instant::ofEpochMilli) ?: Instant.now()
        }
    }
}

@Composable
internal fun rememberWearScreenStateHolder(context: Context): WearScreenStateHolder =
    remember(context) { WearScreenStateHolder(context) }
