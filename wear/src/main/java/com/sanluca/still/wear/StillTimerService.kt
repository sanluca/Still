package com.sanluca.still.wear

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.wear.tiles.TileService
import com.sanluca.still.core.ALERT_MODE_BOTH
import com.sanluca.still.core.ALERT_MODE_SOUND
import com.sanluca.still.core.ALERT_MODE_VIBRATION
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingEngine
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.BreathingSnapshot
import com.sanluca.still.core.computeEffectiveBreathingDurationMs
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesEngine
import com.sanluca.still.core.FiveRitesEvent
import com.sanluca.still.core.FiveRitesSnapshot
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.RiteOneMode
import com.sanluca.still.core.cancelGongVibration
import com.sanluca.still.core.playGongSound
import com.sanluca.still.core.triggerGuidedHaptic
import com.sanluca.still.core.triggerHapticGong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class WearTimerSnapshot(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val isPreparing: Boolean = false,
    val prepLeft: Int = 0,
    val timeLeft: Int = 300,
    val isOvertime: Boolean = false,
    val overtimeSeconds: Int = 0,
    val initialTime: Int = 300,
    val sessionStartEpochMilli: Long? = null,
    val practiceMode: PracticeMode = PracticeMode.MEDITATION,
    val isChainedMeditation: Boolean = false,
    val chainedMeditationPlannedSeconds: Int = 0,
    val breathingSnapshot: BreathingSnapshot? = null,
    val fiveRitesSnapshot: FiveRitesSnapshot? = null,
    val guidedElapsedMs: Long = 0L,
    val guidedActualElapsedMs: Long = 0L,
    val isGuidedCompleted: Boolean = false
)

class StillTimerService : Service() {
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Default + serviceJob)
    private val heartRateTracker by lazy { WearHeartRateTracker(applicationContext, serviceScope) }
    private val ongoingActivityHelper by lazy { WearOngoingActivityHelper(this) }

    @Volatile private var isTimerRunning = false
    @Volatile private var isCurrentlyPreparing = false
    @Volatile private var isStoppingForPause = false
    @Volatile private var activeSessionStartEpochMilli: Long? = null
    @Volatile private var activePracticeMode: PracticeMode = PracticeMode.MEDITATION
    @Volatile private var isInChainedMeditation: Boolean = false
    @Volatile private var activeFiveRitesConfig: FiveRitesConfig? = null
    @Volatile private var activeGuidedBaseRealtimeMs: Long = 0L
    @Volatile private var activeGuidedStartOffsetMs: Long = 0L
    @Volatile private var guidedStageJumpDeltaMs: Long = 0L
    private var wakeLock: PowerManager.WakeLock? = null
    private var timerJob: Job? = null
    private var gongJob: Job? = null

    companion object {
        @Volatile internal var isServiceRunning = false
            private set
        private val _timerState = MutableStateFlow(WearTimerSnapshot())
        internal val timerState: StateFlow<WearTimerSnapshot> = _timerState.asStateFlow()

        internal fun clearPausedSnapshot(
            selectedTimeSeconds: Int = 300,
            practiceMode: PracticeMode = PracticeMode.MEDITATION
        ) {
            _timerState.value = WearTimerSnapshot(
                isRunning = false,
                isPaused = false,
                isPreparing = false,
                prepLeft = 0,
                timeLeft = if (selectedTimeSeconds == -1) 0 else selectedTimeSeconds,
                isOvertime = false,
                overtimeSeconds = 0,
                initialTime = selectedTimeSeconds,
                sessionStartEpochMilli = null,
                practiceMode = practiceMode,
                isChainedMeditation = false,
                chainedMeditationPlannedSeconds = 0,
                breathingSnapshot = null,
                fiveRitesSnapshot = null,
                guidedElapsedMs = 0L,
                guidedActualElapsedMs = 0L,
                isGuidedCompleted = false
            )
        }

        internal fun getHeartRateSummary(): HeartRateSummary = WearHeartRateStore.getSummary()

        internal fun clearHeartRateSamples() = WearHeartRateStore.clear()

        internal fun recordHeartRateSample(bpm: Int) = WearHeartRateStore.recordSample(bpm)

        private const val WAKELOCK_MARGIN_MS = 15 * 60 * 1000L
        private const val WAKELOCK_RENEW_SEC = 10 * 60
        private const val GUIDED_TICK_MS = 100L

        internal const val ACTION_START = "START"
        internal const val ACTION_PAUSE = "PAUSE"
        internal const val ACTION_STOP = "STOP"
        internal const val ACTION_SKIP_GUIDED_STAGE = "SKIP_GUIDED_STAGE"

        internal const val EXTRA_FREQ = "FREQ"
        internal const val EXTRA_TIME = "TIME"
        internal const val EXTRA_PREP = "PREP"
        internal const val EXTRA_ALERT_MODE = "ALERT_MODE"
        internal const val EXTRA_VOLUME = "VOLUME"
        internal const val EXTRA_IS_OVERTIME = "IS_OVERTIME_START"
        internal const val EXTRA_OVERTIME_SECONDS = "OVERTIME_SECONDS_START"
        internal const val EXTRA_INITIAL_TIME = "INITIAL_TIME"
        internal const val EXTRA_INTERVAL_MINS = "INTERVAL_MINS"
        internal const val EXTRA_START_COUNT = "START_COUNT"
        internal const val EXTRA_INTERVAL_COUNT = "INTERVAL_COUNT"
        internal const val EXTRA_END_COUNT = "END_COUNT"
        internal const val EXTRA_ELAPSED_OFFSET = "ELAPSED_OFFSET"

        internal const val EXTRA_PRACTICE_MODE = "PRACTICE_MODE"
        internal const val EXTRA_BREATHING_PATTERN = "BREATHING_PATTERN"
        internal const val EXTRA_BREATHING_DURATION_SEC = "BREATHING_DURATION_SEC"
        internal const val EXTRA_FIVE_RITES_REPS = "FIVE_RITES_REPS"
        internal const val EXTRA_FIVE_RITES_RITE1_MODE = "FIVE_RITES_RITE1_MODE"
        internal const val EXTRA_FIVE_RITES_RITE1_DURATION_SEC = "FIVE_RITES_RITE1_DURATION_SEC"
        internal const val EXTRA_FIVE_RITES_CADENCE_SEC = "FIVE_RITES_CADENCE_SEC"
        internal const val EXTRA_FIVE_RITES_REST_SEC = "FIVE_RITES_REST_SEC"
        internal const val EXTRA_GUIDED_ELAPSED_MS = "GUIDED_ELAPSED_MS"
        internal const val EXTRA_GUIDED_ACTUAL_ELAPSED_MS = "GUIDED_ACTUAL_ELAPSED_MS"
        internal const val EXTRA_FOLLOW_UP_MEDITATION_SEC = "FOLLOW_UP_MEDITATION_SEC"
        internal const val EXTRA_IS_CHAINED_MEDITATION = "IS_CHAINED_MEDITATION"
        internal const val EXTRA_CHAINED_PLANNED_SEC = "CHAINED_PLANNED_SEC"
    }

    override fun onCreate() {
        super.onCreate()
        ongoingActivityHelper.createNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStartAction(intent)
            ACTION_SKIP_GUIDED_STAGE -> handleSkipGuidedStage()
            ACTION_PAUSE -> {
                isStoppingForPause = true
                stopTimer(keepPausedState = true)
                stopSelf(startId)
            }
            ACTION_STOP -> {
                isStoppingForPause = false
                stopTimer(keepPausedState = false)
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    private fun handleStartAction(intent: Intent) {
        val hrEnabledAndGranted = shouldTrackHeartRate(this)
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (hrEnabledAndGranted) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
        } else {
            0
        }

        if (isTimerRunning) {
            val existingNotification = ongoingActivityHelper.buildExistingNotificationOrNull()
            if (existingNotification != null) {
                startForegroundCompat(existingNotification, fgsType)
                return
            }
        }

        val practiceMode = if (intent.hasExtra(EXTRA_PRACTICE_MODE)) {
            PracticeMode.fromId(intent.getStringExtra(EXTRA_PRACTICE_MODE))
        } else {
            getSavedPracticeMode(this)
        }
        val freq = intent.getDoubleExtra(EXTRA_FREQ, 432.0)
        val selectedTime = intent.getIntExtra(EXTRA_TIME, 300)
        val initialTime = intent.getIntExtra(EXTRA_INITIAL_TIME, selectedTime)
        val prepTime = intent.getIntExtra(EXTRA_PREP, 0)
        val alertMode = intent.getIntExtra(EXTRA_ALERT_MODE, ALERT_MODE_BOTH)
        val gongVolume = intent.getIntExtra(EXTRA_VOLUME, 100)
        val isOvertimeStart = intent.getBooleanExtra(EXTRA_IS_OVERTIME, false)
        val overtimeSecsStart = intent.getIntExtra(EXTRA_OVERTIME_SECONDS, 0)
        val intervalMins = intent.getIntExtra(EXTRA_INTERVAL_MINS, 0).coerceIn(0, 999)
        val startCount = intent.getIntExtra(EXTRA_START_COUNT, 1).coerceIn(1, 3)
        val intervalCount = intent.getIntExtra(EXTRA_INTERVAL_COUNT, 1).coerceIn(1, 3)
        val endCount = intent.getIntExtra(EXTRA_END_COUNT, 3).coerceIn(1, 3)
        val isResume = prepTime < 0
        val resumeInChained = isResume && intent.getBooleanExtra(
            EXTRA_IS_CHAINED_MEDITATION,
            _timerState.value.isChainedMeditation
        )
        val followUpMeditationSec = intent.getIntExtra(EXTRA_FOLLOW_UP_MEDITATION_SEC, 0)
        val resumeChainedPlannedSec = if (resumeInChained) {
            intent.getIntExtra(
                EXTRA_CHAINED_PLANNED_SEC,
                _timerState.value.chainedMeditationPlannedSeconds.takeIf { it != 0 } ?: followUpMeditationSec
            )
        } else {
            followUpMeditationSec
        }

        val fallbackElapsedOffset = if (isResume) {
            when {
                initialTime == -1 -> selectedTime.coerceAtLeast(0)
                isOvertimeStart -> initialTime.coerceAtLeast(0) + overtimeSecsStart.coerceAtLeast(0)
                else -> (initialTime - selectedTime).coerceAtLeast(0)
            }
        } else {
            0
        }
        val elapsedOffset = intent.getIntExtra(EXTRA_ELAPSED_OFFSET, fallbackElapsedOffset).coerceAtLeast(0)
        val resumeGuidedElapsedMs = if (isResume) {
            intent.getLongExtra(EXTRA_GUIDED_ELAPSED_MS, _timerState.value.guidedElapsedMs).coerceAtLeast(0L)
        } else {
            0L
        }
        val resumeGuidedActualElapsedMs = if (isResume) {
            intent.getLongExtra(EXTRA_GUIDED_ACTUAL_ELAPSED_MS, _timerState.value.guidedActualElapsedMs).coerceAtLeast(0L)
        } else {
            0L
        }

        val savedBreathing = getSavedBreathingConfig(this)
        val breathingConfig = BreathingConfig(
            pattern = if (intent.hasExtra(EXTRA_BREATHING_PATTERN)) {
                BreathingPattern.fromId(intent.getStringExtra(EXTRA_BREATHING_PATTERN))
            } else {
                savedBreathing.pattern
            },
            totalDurationSec = if (intent.hasExtra(EXTRA_BREATHING_DURATION_SEC)) {
                intent.getIntExtra(EXTRA_BREATHING_DURATION_SEC, savedBreathing.totalDurationSec)
            } else {
                savedBreathing.totalDurationSec
            }
        ).normalized()

        val savedFiveRites = getSavedFiveRitesConfig(this)
        val fiveRitesConfig = FiveRitesConfig(
            targetReps = if (intent.hasExtra(EXTRA_FIVE_RITES_REPS)) {
                intent.getIntExtra(EXTRA_FIVE_RITES_REPS, savedFiveRites.targetReps)
            } else {
                savedFiveRites.targetReps
            },
            riteOneMode = if (intent.hasExtra(EXTRA_FIVE_RITES_RITE1_MODE)) {
                RiteOneMode.fromId(intent.getStringExtra(EXTRA_FIVE_RITES_RITE1_MODE))
            } else {
                savedFiveRites.riteOneMode
            },
            riteOneDurationSec = if (intent.hasExtra(EXTRA_FIVE_RITES_RITE1_DURATION_SEC)) {
                intent.getIntExtra(EXTRA_FIVE_RITES_RITE1_DURATION_SEC, savedFiveRites.riteOneDurationSec)
            } else {
                savedFiveRites.riteOneDurationSec
            },
            repCadenceSec = if (intent.hasExtra(EXTRA_FIVE_RITES_CADENCE_SEC)) {
                intent.getIntExtra(EXTRA_FIVE_RITES_CADENCE_SEC, savedFiveRites.repCadenceSec)
            } else {
                savedFiveRites.repCadenceSec
            },
            restBetweenRitesSec = if (intent.hasExtra(EXTRA_FIVE_RITES_REST_SEC)) {
                intent.getIntExtra(EXTRA_FIVE_RITES_REST_SEC, savedFiveRites.restBetweenRitesSec)
            } else {
                savedFiveRites.restBetweenRitesSec
            }
        ).normalized()

        val notificationInitialTime = when {
            resumeInChained -> resumeChainedPlannedSec
            practiceMode == PracticeMode.BREATHING -> breathingConfig.totalDurationSec
            practiceMode == PracticeMode.FIVE_RITES ->
                ((fiveRitesConfig.totalDurationMs() + 999L) / 1000L).toInt().coerceAtLeast(1)
            else -> initialTime
        }
        val notificationSelectedTime = when {
            resumeInChained -> selectedTime
            practiceMode == PracticeMode.BREATHING -> if (breathingConfig.isUnlimited) {
                (resumeGuidedElapsedMs / 1000L).toInt()
            } else {
                ((breathingConfig.totalDurationMs - resumeGuidedElapsedMs).coerceAtLeast(0L) / 1000L).toInt()
            }
            practiceMode == PracticeMode.FIVE_RITES ->
                ((fiveRitesConfig.totalDurationMs() - resumeGuidedElapsedMs).coerceAtLeast(0L) / 1000L).toInt()
            else -> selectedTime
        }

        val notification = ongoingActivityHelper.buildInitialForegroundNotification(
            prepTime = prepTime,
            isOvertimeStart = isOvertimeStart,
            overtimeSecsStart = overtimeSecsStart,
            selectedTime = notificationSelectedTime,
            initialTime = notificationInitialTime,
            practiceMode = practiceMode,
            isChainedMeditation = resumeInChained
        )

        if (!hrEnabledAndGranted) {
            clearHeartRateSamples()
        }

        isStoppingForPause = false
        startForegroundCompat(notification, fgsType)

        when (practiceMode) {
            PracticeMode.MEDITATION -> startMeditationTimer(
                gongFreqHz = freq,
                startingTimeLeft = selectedTime,
                prepTimeSeconds = prepTime,
                isOvertimeStart = isOvertimeStart,
                overtimeSecsStart = overtimeSecsStart,
                initialSelectedTime = initialTime,
                alertMode = alertMode,
                gongVolume = gongVolume,
                intervalMins = intervalMins,
                startGongCount = startCount,
                intervalGongCount = intervalCount,
                endGongCount = endCount,
                elapsedOffset = elapsedOffset
            )

            PracticeMode.BREATHING -> startBreathingTimer(
                config = breathingConfig,
                gongFreqHz = freq,
                prepTimeSeconds = prepTime,
                isOvertimeStart = isOvertimeStart,
                overtimeSecsStart = overtimeSecsStart,
                alertMode = alertMode,
                gongVolume = gongVolume,
                startGongCount = startCount,
                endGongCount = endCount,
                resumeElapsedMs = resumeGuidedElapsedMs,
                resumeActualElapsedMs = resumeGuidedActualElapsedMs
            )

            PracticeMode.FIVE_RITES -> startFiveRitesTimer(
                config = fiveRitesConfig,
                gongFreqHz = freq,
                prepTimeSeconds = prepTime,
                isOvertimeStart = isOvertimeStart,
                overtimeSecsStart = overtimeSecsStart,
                alertMode = alertMode,
                gongVolume = gongVolume,
                intervalMins = intervalMins,
                startGongCount = startCount,
                intervalGongCount = intervalCount,
                endGongCount = endCount,
                followUpMeditationSec = followUpMeditationSec,
                resumeElapsedMs = resumeGuidedElapsedMs,
                resumeActualElapsedMs = resumeGuidedActualElapsedMs,
                resumeInChainedMeditation = resumeInChained,
                resumeChainedPlannedSec = resumeChainedPlannedSec,
                resumeRemainingMeditationSec = selectedTime,
                resumeMeditationElapsedOffset = elapsedOffset
            )
        }
    }

    private fun handleSkipGuidedStage() {
        val config = activeFiveRitesConfig ?: return
        if (!isTimerRunning ||
            activePracticeMode != PracticeMode.FIVE_RITES ||
            isCurrentlyPreparing ||
            isInChainedMeditation ||
            _timerState.value.isGuidedCompleted
        ) {
            return
        }
        val baseRealtime = activeGuidedBaseRealtimeMs
        if (baseRealtime <= 0L) return
        val currentVirtualElapsedMs = (
            activeGuidedStartOffsetMs +
                (SystemClock.elapsedRealtime() - baseRealtime) +
                guidedStageJumpDeltaMs
            ).coerceAtLeast(0L)
        val nextStageElapsedMs = FiveRitesEngine.elapsedMsForNextStage(config, currentVirtualElapsedMs)
        if (nextStageElapsedMs > currentVirtualElapsedMs) {
            guidedStageJumpDeltaMs += (nextStageElapsedMs - currentVirtualElapsedMs)
        }
    }

    private fun startForegroundCompat(notification: Notification, fgsType: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                startForeground(WearOngoingActivityHelper.NOTIFICATION_ID_TIMER, notification, fgsType)
            } catch (_: SecurityException) {
                startForeground(
                    WearOngoingActivityHelper.NOTIFICATION_ID_TIMER,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            }
        } else {
            startForeground(WearOngoingActivityHelper.NOTIFICATION_ID_TIMER, notification)
        }
    }

    private fun requestTileUpdate() {
        try {
            TileService.getUpdater(applicationContext).requestUpdate(StillTileService::class.java)
        } catch (_: Exception) {
        }
    }

    private fun playBellStrike(
        gongFreqHz: Double,
        repeatCount: Int,
        gongVolume: Int,
        shouldPlaySound: Boolean,
        shouldVibrate: Boolean
    ) {
        val safeCount = repeatCount.coerceIn(1, 3)
        if (shouldVibrate) {
            triggerHapticGong(this@StillTimerService, repeatCount = safeCount)
        }
        if (shouldPlaySound) {
            gongJob?.cancel()
            gongJob = serviceScope.launch(Dispatchers.Default) {
                playGongSound(
                    context = this@StillTimerService,
                    frequencyHz = gongFreqHz,
                    repeatCount = safeCount,
                    volumePercent = gongVolume,
                    requestAudioFocus = false,
                    usage = AudioAttributes.USAGE_ALARM,
                    contentType = AudioAttributes.CONTENT_TYPE_SONIFICATION
                )
            }
        }
    }

    private fun publishState(
        isPreparing: Boolean,
        prepLeft: Int,
        timeLeft: Int,
        isOvertime: Boolean,
        overtimeSec: Int,
        initialTime: Int,
        practiceMode: PracticeMode = activePracticeMode,
        isChainedMeditation: Boolean = isInChainedMeditation,
        chainedMeditationPlannedSeconds: Int = _timerState.value.chainedMeditationPlannedSeconds,
        breathingSnapshot: BreathingSnapshot? = null,
        fiveRitesSnapshot: FiveRitesSnapshot? = null,
        guidedElapsedMs: Long = _timerState.value.guidedElapsedMs,
        guidedActualElapsedMs: Long = _timerState.value.guidedActualElapsedMs,
        isGuidedCompleted: Boolean = _timerState.value.isGuidedCompleted
    ) {
        if (!isPreparing && activeSessionStartEpochMilli == null && isTimerRunning) {
            activeSessionStartEpochMilli = System.currentTimeMillis()
        }
        _timerState.value = WearTimerSnapshot(
            isRunning = isTimerRunning,
            isPaused = false,
            isPreparing = isPreparing,
            prepLeft = prepLeft,
            timeLeft = timeLeft,
            isOvertime = isOvertime,
            overtimeSeconds = overtimeSec,
            initialTime = initialTime,
            sessionStartEpochMilli = activeSessionStartEpochMilli,
            practiceMode = practiceMode,
            isChainedMeditation = isChainedMeditation,
            chainedMeditationPlannedSeconds = chainedMeditationPlannedSeconds,
            breathingSnapshot = breathingSnapshot,
            fiveRitesSnapshot = fiveRitesSnapshot,
            guidedElapsedMs = guidedElapsedMs,
            guidedActualElapsedMs = guidedActualElapsedMs,
            isGuidedCompleted = isGuidedCompleted
        )
    }

    private fun initSessionCommon(
        practiceMode: PracticeMode,
        prepTimeSeconds: Int,
        inChained: Boolean
    ): Boolean {
        isTimerRunning = true
        isServiceRunning = true
        isCurrentlyPreparing = prepTimeSeconds > 0
        activePracticeMode = practiceMode
        isInChainedMeditation = inChained
        guidedStageJumpDeltaMs = 0L
        activeGuidedBaseRealtimeMs = 0L
        activeGuidedStartOffsetMs = 0L
        activeSessionStartEpochMilli = if (prepTimeSeconds < 0) {
            _timerState.value.sessionStartEpochMilli ?: System.currentTimeMillis()
        } else if (prepTimeSeconds == 0) {
            System.currentTimeMillis()
        } else {
            null
        }
        if (prepTimeSeconds >= 0) {
            clearHeartRateSamples()
        }

        return packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)
    }

    private suspend fun runPreparationCountdown(
        prepTimeSeconds: Int,
        onTick: (Int) -> Unit
    ): Boolean {
        if (prepTimeSeconds <= 0) {
            isCurrentlyPreparing = false
            return isTimerRunning
        }
        val prepEndRealtime = SystemClock.elapsedRealtime() + prepTimeSeconds * 1000L
        var lastPublishedPrep = -1
        while (isTimerRunning) {
            val remainingMs = prepEndRealtime - SystemClock.elapsedRealtime()
            if (remainingMs <= 0L) break
            val remainingSec = ((remainingMs + 999L) / 1000L).toInt().coerceIn(1, prepTimeSeconds)
            if (remainingSec != lastPublishedPrep) {
                lastPublishedPrep = remainingSec
                onTick(remainingSec)
            }
            delay(minOf(250L, remainingMs))
        }
        isCurrentlyPreparing = false
        return isTimerRunning
    }

    private suspend fun runOvertimeLoop(
        initialOvertimeSec: Int,
        initialTime: Int,
        practiceMode: PracticeMode,
        isChained: Boolean,
        chainedPlannedSec: Int,
        finalBreathingSnapshot: BreathingSnapshot?,
        finalFiveRitesSnapshot: FiveRitesSnapshot?,
        guidedElapsedMs: Long,
        guidedActualElapsedMs: Long
    ) {
        val overtimeStartRealtime = SystemClock.elapsedRealtime()
        var lastWakeLockRenewSec = 0
        while (isTimerRunning) {
            val extraSec = ((SystemClock.elapsedRealtime() - overtimeStartRealtime) / 1000L).toInt() + initialOvertimeSec
            if (extraSec - lastWakeLockRenewSec >= WAKELOCK_RENEW_SEC) {
                lastWakeLockRenewSec = extraSec
                acquireWakeLock(WAKELOCK_MARGIN_MS)
            }
            publishState(
                isPreparing = false,
                prepLeft = 0,
                timeLeft = 0,
                isOvertime = true,
                overtimeSec = extraSec.coerceAtLeast(0),
                initialTime = initialTime,
                practiceMode = practiceMode,
                isChainedMeditation = isChained,
                chainedMeditationPlannedSeconds = chainedPlannedSec,
                breathingSnapshot = finalBreathingSnapshot,
                fiveRitesSnapshot = finalFiveRitesSnapshot,
                guidedElapsedMs = guidedElapsedMs,
                guidedActualElapsedMs = guidedActualElapsedMs,
                isGuidedCompleted = practiceMode.isGuided
            )
            delay(500L)
        }
    }

    private fun startMeditationTimer(
        gongFreqHz: Double,
        startingTimeLeft: Int,
        prepTimeSeconds: Int,
        isOvertimeStart: Boolean,
        overtimeSecsStart: Int,
        initialSelectedTime: Int,
        alertMode: Int,
        gongVolume: Int,
        intervalMins: Int = 0,
        startGongCount: Int = 1,
        intervalGongCount: Int = 1,
        endGongCount: Int = 3,
        elapsedOffset: Int = 0
    ) {
        if (isTimerRunning) return
        val hasAudioHardware = initSessionCommon(
            practiceMode = PracticeMode.MEDITATION,
            prepTimeSeconds = prepTimeSeconds,
            inChained = false
        )
        activeFiveRitesConfig = null
        val shouldPlaySound = (alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_SOUND) && hasAudioHardware
        val shouldVibrate = (alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_VIBRATION) || !hasAudioHardware

        val wakeLockTimeoutMs = if (initialSelectedTime > 0 && !isOvertimeStart) {
            (startingTimeLeft + prepTimeSeconds.coerceAtLeast(0)) * 1000L + WAKELOCK_MARGIN_MS
        } else {
            WAKELOCK_MARGIN_MS
        }
        acquireWakeLock(wakeLockTimeoutMs)

        val baseTimeLeft = if (initialSelectedTime == -1) startingTimeLeft.coerceAtLeast(0) else startingTimeLeft

        publishState(
            isPreparing = prepTimeSeconds > 0,
            prepLeft = prepTimeSeconds.coerceAtLeast(0),
            timeLeft = baseTimeLeft,
            isOvertime = isOvertimeStart,
            overtimeSec = overtimeSecsStart,
            initialTime = initialSelectedTime,
            practiceMode = PracticeMode.MEDITATION,
            isChainedMeditation = false,
            chainedMeditationPlannedSeconds = 0,
            guidedElapsedMs = 0L,
            guidedActualElapsedMs = 0L,
            isGuidedCompleted = false
        )
        requestTileUpdate()

        timerJob = serviceScope.launch {
            if (!runPreparationCountdown(prepTimeSeconds) { remainingPrep ->
                    publishState(
                        isPreparing = true,
                        prepLeft = remainingPrep,
                        timeLeft = baseTimeLeft,
                        isOvertime = false,
                        overtimeSec = 0,
                        initialTime = initialSelectedTime,
                        practiceMode = PracticeMode.MEDITATION
                    )
                }
            ) {
                return@launch
            }

            if (prepTimeSeconds > 0) {
                val activeStatus = if (initialSelectedTime == -1) {
                    ongoingActivityHelper.buildUnlimitedOngoingStatus(baseTimeLeft)
                } else {
                    ongoingActivityHelper.buildCountdownOngoingStatus(baseTimeLeft, initialSelectedTime)
                }
                ongoingActivityHelper.updateOngoingActivityStatus(
                    isTimerRunning = isTimerRunning,
                    status = activeStatus,
                    contentText = getString(R.string.status_still)
                )
                publishState(
                    isPreparing = false,
                    prepLeft = 0,
                    timeLeft = baseTimeLeft,
                    isOvertime = isOvertimeStart,
                    overtimeSec = overtimeSecsStart,
                    initialTime = initialSelectedTime,
                    practiceMode = PracticeMode.MEDITATION
                )
                requestTileUpdate()
            }

            if (prepTimeSeconds >= 0) {
                playBellStrike(gongFreqHz, startGongCount, gongVolume, shouldPlaySound, shouldVibrate)
            }

            startHeartRateSamplingIfPermitted()

            runMeditationLoop(
                gongFreqHz = gongFreqHz,
                startingTimeLeft = baseTimeLeft,
                isOvertimeStart = isOvertimeStart,
                overtimeSecsStart = overtimeSecsStart,
                initialSelectedTime = initialSelectedTime,
                gongVolume = gongVolume,
                shouldPlaySound = shouldPlaySound,
                shouldVibrate = shouldVibrate,
                intervalMins = intervalMins,
                intervalGongCount = intervalGongCount,
                endGongCount = endGongCount,
                elapsedOffset = elapsedOffset,
                practiceMode = PracticeMode.MEDITATION,
                isChained = false,
                chainedPlannedSec = 0,
                finalFiveRitesSnapshot = null,
                guidedElapsedMs = 0L,
                guidedActualElapsedMs = 0L
            )
        }
    }

    private suspend fun runMeditationLoop(
        gongFreqHz: Double,
        startingTimeLeft: Int,
        isOvertimeStart: Boolean,
        overtimeSecsStart: Int,
        initialSelectedTime: Int,
        gongVolume: Int,
        shouldPlaySound: Boolean,
        shouldVibrate: Boolean,
        intervalMins: Int,
        intervalGongCount: Int,
        endGongCount: Int,
        elapsedOffset: Int,
        practiceMode: PracticeMode,
        isChained: Boolean,
        chainedPlannedSec: Int,
        finalFiveRitesSnapshot: FiveRitesSnapshot?,
        guidedElapsedMs: Long,
        guidedActualElapsedMs: Long
    ) {
        val baseTimeLeft = if (initialSelectedTime == -1) startingTimeLeft.coerceAtLeast(0) else startingTimeLeft
        val startRealtime = SystemClock.elapsedRealtime()
        val intervalSec = if (intervalMins > 0) intervalMins * 60 else 0
        var lastIntervalIndex = if (intervalSec > 0) elapsedOffset / intervalSec else 0
        var timeLeft = baseTimeLeft
        var isOvertime = isOvertimeStart
        var overtimeSec = overtimeSecsStart
        var lastWakeLockRenewSec = 0

        while (isTimerRunning) {
            publishState(
                isPreparing = false,
                prepLeft = 0,
                timeLeft = timeLeft,
                isOvertime = isOvertime,
                overtimeSec = overtimeSec,
                initialTime = initialSelectedTime,
                practiceMode = practiceMode,
                isChainedMeditation = isChained,
                chainedMeditationPlannedSeconds = chainedPlannedSec,
                fiveRitesSnapshot = finalFiveRitesSnapshot,
                guidedElapsedMs = guidedElapsedMs,
                guidedActualElapsedMs = guidedActualElapsedMs,
                isGuidedCompleted = isChained
            )
            delay(500L)
            if (!isTimerRunning) break
            val elapsedSeconds = ((SystemClock.elapsedRealtime() - startRealtime) / 1000L).toInt()
            val totalElapsedSeconds = elapsedOffset + elapsedSeconds

            if ((initialSelectedTime == -1 || isOvertime) &&
                elapsedSeconds - lastWakeLockRenewSec >= WAKELOCK_RENEW_SEC
            ) {
                lastWakeLockRenewSec = elapsedSeconds
                acquireWakeLock(WAKELOCK_MARGIN_MS)
            }

            val isReachingEndNow = initialSelectedTime != -1 && !isOvertime && (baseTimeLeft - elapsedSeconds) <= 0

            if (!isOvertime && !isReachingEndNow && intervalSec > 0 && totalElapsedSeconds > 0) {
                val currentIntervalIndex = totalElapsedSeconds / intervalSec
                if (currentIntervalIndex > lastIntervalIndex) {
                    lastIntervalIndex = currentIntervalIndex
                    playBellStrike(gongFreqHz, intervalGongCount, gongVolume, shouldPlaySound, shouldVibrate)
                }
            }

            if (initialSelectedTime == -1) {
                timeLeft = baseTimeLeft + elapsedSeconds
            } else if (!isOvertime) {
                val remaining = baseTimeLeft - elapsedSeconds
                if (remaining > 0) {
                    timeLeft = remaining
                } else {
                    timeLeft = 0
                    isOvertime = true
                    overtimeSec = 0
                    ongoingActivityHelper.updateOngoingActivityStatus(
                        isTimerRunning = isTimerRunning,
                        status = ongoingActivityHelper.buildOvertimeOngoingStatus(0),
                        contentText = getString(R.string.status_extra)
                    )
                    publishState(
                        isPreparing = false,
                        prepLeft = 0,
                        timeLeft = 0,
                        isOvertime = true,
                        overtimeSec = 0,
                        initialTime = initialSelectedTime,
                        practiceMode = practiceMode,
                        isChainedMeditation = isChained,
                        chainedMeditationPlannedSeconds = chainedPlannedSec,
                        fiveRitesSnapshot = finalFiveRitesSnapshot,
                        guidedElapsedMs = guidedElapsedMs,
                        guidedActualElapsedMs = guidedActualElapsedMs,
                        isGuidedCompleted = isChained
                    )
                    requestTileUpdate()

                    playBellStrike(gongFreqHz, endGongCount, gongVolume, shouldPlaySound, shouldVibrate)
                    ongoingActivityHelper.notifySessionEndAlarm()
                }
            } else {
                val overtimeStartRealtime = startRealtime + (if (isOvertimeStart) 0 else (baseTimeLeft * 1000L))
                val extraSec = ((SystemClock.elapsedRealtime() - overtimeStartRealtime) / 1000L).toInt() + overtimeSecsStart
                overtimeSec = extraSec.coerceAtLeast(0)
            }
        }
    }

    private fun startBreathingTimer(
        config: BreathingConfig,
        gongFreqHz: Double,
        prepTimeSeconds: Int,
        isOvertimeStart: Boolean,
        overtimeSecsStart: Int,
        alertMode: Int,
        gongVolume: Int,
        startGongCount: Int,
        endGongCount: Int,
        resumeElapsedMs: Long,
        resumeActualElapsedMs: Long
    ) {
        if (isTimerRunning) return
        val normConfig = config.normalized()
        val hasAudioHardware = initSessionCommon(
            practiceMode = PracticeMode.BREATHING,
            prepTimeSeconds = prepTimeSeconds,
            inChained = false
        )
        activeFiveRitesConfig = null
        val shouldPlaySound = (alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_SOUND) && hasAudioHardware
        val shouldVibrate = (alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_VIBRATION) || !hasAudioHardware

        val totalSec = normConfig.totalDurationSec
        val effectiveTotalMs = computeEffectiveBreathingDurationMs(normConfig)
        val initialSnap = BreathingEngine.evaluate(normConfig, resumeElapsedMs)
        val initialTimeLeft = if (normConfig.isUnlimited) {
            (resumeElapsedMs / 1000L).toInt()
        } else {
            ((initialSnap.remainingMs + 999L) / 1000L).toInt()
        }

        if (BuildConfig.DEBUG && !normConfig.isUnlimited && effectiveTotalMs > normConfig.totalDurationMs) {
            Log.d(
                "WearStillTimerService",
                "Breathing last-cycle extension: planned=${normConfig.totalDurationMs}ms -> effective=${effectiveTotalMs}ms (${normConfig.pattern.id})"
            )
        }

        val effectiveRemainingMs = if (normConfig.isUnlimited) {
            0L
        } else {
            (effectiveTotalMs - resumeElapsedMs).coerceAtLeast(0L)
        }
        val wakeLockTimeoutMs = if (!normConfig.isUnlimited && !isOvertimeStart) {
            effectiveRemainingMs + prepTimeSeconds.coerceAtLeast(0) * 1000L + WAKELOCK_MARGIN_MS
        } else {
            WAKELOCK_MARGIN_MS
        }
        acquireWakeLock(wakeLockTimeoutMs)

        publishState(
            isPreparing = prepTimeSeconds > 0,
            prepLeft = prepTimeSeconds.coerceAtLeast(0),
            timeLeft = initialTimeLeft,
            isOvertime = isOvertimeStart,
            overtimeSec = overtimeSecsStart,
            initialTime = totalSec,
            practiceMode = PracticeMode.BREATHING,
            breathingSnapshot = initialSnap,
            guidedElapsedMs = resumeElapsedMs,
            guidedActualElapsedMs = resumeActualElapsedMs,
            isGuidedCompleted = isOvertimeStart || initialSnap.isCompleted
        )
        requestTileUpdate()

        timerJob = serviceScope.launch {
            if (!runPreparationCountdown(prepTimeSeconds) { remainingPrep ->
                    publishState(
                        isPreparing = true,
                        prepLeft = remainingPrep,
                        timeLeft = initialTimeLeft,
                        isOvertime = false,
                        overtimeSec = 0,
                        initialTime = totalSec,
                        practiceMode = PracticeMode.BREATHING,
                        breathingSnapshot = initialSnap,
                        guidedElapsedMs = resumeElapsedMs,
                        guidedActualElapsedMs = resumeActualElapsedMs,
                        isGuidedCompleted = false
                    )
                }
            ) {
                return@launch
            }

            if (prepTimeSeconds > 0) {
                val activeStatus = if (normConfig.isUnlimited) {
                    ongoingActivityHelper.buildUnlimitedOngoingStatus(initialTimeLeft)
                } else {
                    ongoingActivityHelper.buildCountdownOngoingStatus(initialTimeLeft, totalSec)
                }
                ongoingActivityHelper.updateOngoingActivityStatus(
                    isTimerRunning = isTimerRunning,
                    status = activeStatus,
                    contentText = getString(R.string.status_breathing)
                )
                requestTileUpdate()
            }

            if (prepTimeSeconds >= 0) {
                playBellStrike(gongFreqHz, startGongCount, gongVolume, shouldPlaySound, shouldVibrate)
            }

            startHeartRateSamplingIfPermitted()

            if (isOvertimeStart || initialSnap.isCompleted) {
                runOvertimeLoop(
                    initialOvertimeSec = overtimeSecsStart,
                    initialTime = totalSec,
                    practiceMode = PracticeMode.BREATHING,
                    isChained = false,
                    chainedPlannedSec = 0,
                    finalBreathingSnapshot = initialSnap,
                    finalFiveRitesSnapshot = null,
                    guidedElapsedMs = resumeElapsedMs,
                    guidedActualElapsedMs = resumeActualElapsedMs
                )
                return@launch
            }

            val startRealtime = SystemClock.elapsedRealtime()
            var previousSnapshot: BreathingSnapshot? = if (prepTimeSeconds < 0) initialSnap else null
            var lastWakeLockRenewSec = 0
            var loggedFinishingLastCycle = false

            while (isTimerRunning) {
                val deltaMs = (SystemClock.elapsedRealtime() - startRealtime).coerceAtLeast(0L)
                val currentElapsedMs = resumeElapsedMs + deltaMs
                val currentActualElapsedMs = resumeActualElapsedMs + deltaMs
                val currentSnapshot = BreathingEngine.evaluate(normConfig, currentElapsedMs)
                val transition = BreathingEngine.detectTransition(previousSnapshot, currentSnapshot)
                previousSnapshot = currentSnapshot

                if (currentSnapshot.isFinishingLastCycle && !loggedFinishingLastCycle) {
                    loggedFinishingLastCycle = true
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            "WearStillTimerService",
                            "Breathing finishing last cycle at elapsed=${currentSnapshot.elapsedMs}ms (phase=${currentSnapshot.phase}, rem=${currentSnapshot.phaseRemainingSec}s)"
                        )
                    }
                }

                val elapsedSecNow = (deltaMs / 1000L).toInt()
                if (normConfig.isUnlimited && elapsedSecNow - lastWakeLockRenewSec >= WAKELOCK_RENEW_SEC) {
                    lastWakeLockRenewSec = elapsedSecNow
                    acquireWakeLock(WAKELOCK_MARGIN_MS)
                }

                if (currentSnapshot.isCompleted && !currentSnapshot.isFinishingLastCycle) {
                    ongoingActivityHelper.updateOngoingActivityStatus(
                        isTimerRunning = isTimerRunning,
                        status = ongoingActivityHelper.buildOvertimeOngoingStatus(0),
                        contentText = getString(R.string.status_extra)
                    )
                    publishState(
                        isPreparing = false,
                        prepLeft = 0,
                        timeLeft = 0,
                        isOvertime = true,
                        overtimeSec = 0,
                        initialTime = totalSec,
                        practiceMode = PracticeMode.BREATHING,
                        breathingSnapshot = currentSnapshot,
                        guidedElapsedMs = currentElapsedMs,
                        guidedActualElapsedMs = currentActualElapsedMs,
                        isGuidedCompleted = true
                    )
                    requestTileUpdate()

                    playBellStrike(gongFreqHz, endGongCount, gongVolume, shouldPlaySound, shouldVibrate)
                    ongoingActivityHelper.notifySessionEndAlarm()

                    runOvertimeLoop(
                        initialOvertimeSec = 0,
                        initialTime = totalSec,
                        practiceMode = PracticeMode.BREATHING,
                        isChained = false,
                        chainedPlannedSec = 0,
                        finalBreathingSnapshot = currentSnapshot,
                        finalFiveRitesSnapshot = null,
                        guidedElapsedMs = currentElapsedMs,
                        guidedActualElapsedMs = currentActualElapsedMs
                    )
                    return@launch
                }

                if (transition.phaseChanged && shouldVibrate) {
                    transition.suggestedHaptic?.let { cue ->
                        // Evita sovrapposizione col gong iniziale al t = 0
                        if (deltaMs > 400L || prepTimeSeconds < 0) {
                            triggerGuidedHaptic(this@StillTimerService, cue)
                        }
                    }
                }

                val displayTimeLeft = if (normConfig.isUnlimited) {
                    (currentElapsedMs / 1000L).toInt()
                } else {
                    ((currentSnapshot.remainingMs + 999L) / 1000L).toInt().coerceAtLeast(0)
                }

                publishState(
                    isPreparing = false,
                    prepLeft = 0,
                    timeLeft = displayTimeLeft,
                    isOvertime = false,
                    overtimeSec = 0,
                    initialTime = totalSec,
                    practiceMode = PracticeMode.BREATHING,
                    breathingSnapshot = currentSnapshot,
                    guidedElapsedMs = currentElapsedMs,
                    guidedActualElapsedMs = currentActualElapsedMs,
                    isGuidedCompleted = false
                )

                delay(GUIDED_TICK_MS)
            }
        }
    }

    private fun startFiveRitesTimer(
        config: FiveRitesConfig,
        gongFreqHz: Double,
        prepTimeSeconds: Int,
        isOvertimeStart: Boolean,
        overtimeSecsStart: Int,
        alertMode: Int,
        gongVolume: Int,
        intervalMins: Int,
        startGongCount: Int,
        intervalGongCount: Int,
        endGongCount: Int,
        followUpMeditationSec: Int,
        resumeElapsedMs: Long,
        resumeActualElapsedMs: Long,
        resumeInChainedMeditation: Boolean,
        resumeChainedPlannedSec: Int,
        resumeRemainingMeditationSec: Int,
        resumeMeditationElapsedOffset: Int
    ) {
        if (isTimerRunning) return
        val normConfig = config.normalized()
        val hasAudioHardware = initSessionCommon(
            practiceMode = PracticeMode.FIVE_RITES,
            prepTimeSeconds = prepTimeSeconds,
            inChained = resumeInChainedMeditation
        )
        activeFiveRitesConfig = normConfig
        val shouldPlaySound = (alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_SOUND) && hasAudioHardware
        val shouldVibrate = (alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_VIBRATION) || !hasAudioHardware

        val totalRitesSec = ((normConfig.totalDurationMs() + 999L) / 1000L).toInt().coerceAtLeast(1)
        val initialSnap = FiveRitesEngine.evaluate(normConfig, resumeElapsedMs)
        val initialRitesRemainingSec = ((normConfig.totalDurationMs() - resumeElapsedMs).coerceAtLeast(0L) + 999L).toInt() / 1000

        val wakeLockTimeoutMs = if (resumeInChainedMeditation) {
            if (resumeChainedPlannedSec > 0 && !isOvertimeStart) {
                resumeRemainingMeditationSec.coerceAtLeast(0) * 1000L + WAKELOCK_MARGIN_MS
            } else {
                WAKELOCK_MARGIN_MS
            }
        } else {
            val extraChainedMs = if (followUpMeditationSec > 0) followUpMeditationSec * 1000L else 0L
            (normConfig.totalDurationMs() - resumeElapsedMs).coerceAtLeast(0L) +
                extraChainedMs +
                prepTimeSeconds.coerceAtLeast(0) * 1000L +
                WAKELOCK_MARGIN_MS
        }
        acquireWakeLock(wakeLockTimeoutMs)

        publishState(
            isPreparing = prepTimeSeconds > 0 && !resumeInChainedMeditation,
            prepLeft = if (resumeInChainedMeditation) 0 else prepTimeSeconds.coerceAtLeast(0),
            timeLeft = if (resumeInChainedMeditation) resumeRemainingMeditationSec else initialRitesRemainingSec,
            isOvertime = isOvertimeStart,
            overtimeSec = overtimeSecsStart,
            initialTime = if (resumeInChainedMeditation) resumeChainedPlannedSec else totalRitesSec,
            practiceMode = PracticeMode.FIVE_RITES,
            isChainedMeditation = resumeInChainedMeditation,
            chainedMeditationPlannedSeconds = if (resumeInChainedMeditation) resumeChainedPlannedSec else 0,
            fiveRitesSnapshot = initialSnap,
            guidedElapsedMs = resumeElapsedMs,
            guidedActualElapsedMs = resumeActualElapsedMs,
            isGuidedCompleted = resumeInChainedMeditation || isOvertimeStart || initialSnap.isCompleted
        )
        requestTileUpdate()

        timerJob = serviceScope.launch {
            if (resumeInChainedMeditation) {
                startHeartRateSamplingIfPermitted()
                runMeditationLoop(
                    gongFreqHz = gongFreqHz,
                    startingTimeLeft = resumeRemainingMeditationSec,
                    isOvertimeStart = isOvertimeStart,
                    overtimeSecsStart = overtimeSecsStart,
                    initialSelectedTime = resumeChainedPlannedSec,
                    gongVolume = gongVolume,
                    shouldPlaySound = shouldPlaySound,
                    shouldVibrate = shouldVibrate,
                    intervalMins = intervalMins,
                    intervalGongCount = intervalGongCount,
                    endGongCount = endGongCount,
                    elapsedOffset = resumeMeditationElapsedOffset,
                    practiceMode = PracticeMode.FIVE_RITES,
                    isChained = true,
                    chainedPlannedSec = resumeChainedPlannedSec,
                    finalFiveRitesSnapshot = initialSnap,
                    guidedElapsedMs = resumeElapsedMs,
                    guidedActualElapsedMs = resumeActualElapsedMs
                )
                return@launch
            }

            if (!runPreparationCountdown(prepTimeSeconds) { remainingPrep ->
                    publishState(
                        isPreparing = true,
                        prepLeft = remainingPrep,
                        timeLeft = initialRitesRemainingSec,
                        isOvertime = false,
                        overtimeSec = 0,
                        initialTime = totalRitesSec,
                        practiceMode = PracticeMode.FIVE_RITES,
                        fiveRitesSnapshot = initialSnap,
                        guidedElapsedMs = resumeElapsedMs,
                        guidedActualElapsedMs = resumeActualElapsedMs,
                        isGuidedCompleted = false
                    )
                }
            ) {
                return@launch
            }

            if (prepTimeSeconds > 0) {
                ongoingActivityHelper.updateOngoingActivityStatus(
                    isTimerRunning = isTimerRunning,
                    status = ongoingActivityHelper.buildCountdownOngoingStatus(initialRitesRemainingSec, totalRitesSec),
                    contentText = getString(R.string.status_five_rites)
                )
                requestTileUpdate()
            }

            if (prepTimeSeconds >= 0) {
                playBellStrike(gongFreqHz, startGongCount, gongVolume, shouldPlaySound, shouldVibrate)
            }

            startHeartRateSamplingIfPermitted()

            if (isOvertimeStart || initialSnap.isCompleted) {
                runOvertimeLoop(
                    initialOvertimeSec = overtimeSecsStart,
                    initialTime = totalRitesSec,
                    practiceMode = PracticeMode.FIVE_RITES,
                    isChained = false,
                    chainedPlannedSec = 0,
                    finalBreathingSnapshot = null,
                    finalFiveRitesSnapshot = initialSnap,
                    guidedElapsedMs = resumeElapsedMs,
                    guidedActualElapsedMs = resumeActualElapsedMs
                )
                return@launch
            }

            val startRealtime = SystemClock.elapsedRealtime()
            activeGuidedBaseRealtimeMs = startRealtime
            activeGuidedStartOffsetMs = resumeElapsedMs
            guidedStageJumpDeltaMs = 0L

            var previousSnapshot: FiveRitesSnapshot? = if (prepTimeSeconds < 0) initialSnap else null

            while (isTimerRunning) {
                val wallDeltaMs = (SystemClock.elapsedRealtime() - startRealtime).coerceAtLeast(0L)
                val currentVirtualElapsedMs = (resumeElapsedMs + wallDeltaMs + guidedStageJumpDeltaMs).coerceAtLeast(0L)
                val currentActualElapsedMs = resumeActualElapsedMs + wallDeltaMs
                val currentSnapshot = FiveRitesEngine.evaluate(normConfig, currentVirtualElapsedMs)
                val transition = FiveRitesEngine.detectTransition(previousSnapshot, currentSnapshot, normConfig)
                previousSnapshot = currentSnapshot

                if (FiveRitesEvent.SESSION_COMPLETED in transition.events || currentSnapshot.isCompleted) {
                    if (followUpMeditationSec != 0) {
                        isInChainedMeditation = true
                        val chainedStartTimeLeft = if (followUpMeditationSec == -1) 0 else followUpMeditationSec
                        val chainedStatus = if (followUpMeditationSec == -1) {
                            ongoingActivityHelper.buildUnlimitedOngoingStatus(0)
                        } else {
                            ongoingActivityHelper.buildCountdownOngoingStatus(chainedStartTimeLeft, followUpMeditationSec)
                        }
                        ongoingActivityHelper.updateOngoingActivityStatus(
                            isTimerRunning = isTimerRunning,
                            status = chainedStatus,
                            contentText = getString(R.string.status_chained_meditation)
                        )
                        publishState(
                            isPreparing = false,
                            prepLeft = 0,
                            timeLeft = chainedStartTimeLeft,
                            isOvertime = false,
                            overtimeSec = 0,
                            initialTime = followUpMeditationSec,
                            practiceMode = PracticeMode.FIVE_RITES,
                            isChainedMeditation = true,
                            chainedMeditationPlannedSeconds = followUpMeditationSec,
                            fiveRitesSnapshot = currentSnapshot,
                            guidedElapsedMs = currentVirtualElapsedMs,
                            guidedActualElapsedMs = currentActualElapsedMs,
                            isGuidedCompleted = true
                        )
                        requestTileUpdate()

                        playBellStrike(gongFreqHz, 1, gongVolume, shouldPlaySound, shouldVibrate)

                        runMeditationLoop(
                            gongFreqHz = gongFreqHz,
                            startingTimeLeft = chainedStartTimeLeft,
                            isOvertimeStart = false,
                            overtimeSecsStart = 0,
                            initialSelectedTime = followUpMeditationSec,
                            gongVolume = gongVolume,
                            shouldPlaySound = shouldPlaySound,
                            shouldVibrate = shouldVibrate,
                            intervalMins = intervalMins,
                            intervalGongCount = intervalGongCount,
                            endGongCount = endGongCount,
                            elapsedOffset = 0,
                            practiceMode = PracticeMode.FIVE_RITES,
                            isChained = true,
                            chainedPlannedSec = followUpMeditationSec,
                            finalFiveRitesSnapshot = currentSnapshot,
                            guidedElapsedMs = currentVirtualElapsedMs,
                            guidedActualElapsedMs = currentActualElapsedMs
                        )
                        return@launch
                    } else {
                        ongoingActivityHelper.updateOngoingActivityStatus(
                            isTimerRunning = isTimerRunning,
                            status = ongoingActivityHelper.buildOvertimeOngoingStatus(0),
                            contentText = getString(R.string.status_extra)
                        )
                        publishState(
                            isPreparing = false,
                            prepLeft = 0,
                            timeLeft = 0,
                            isOvertime = true,
                            overtimeSec = 0,
                            initialTime = totalRitesSec,
                            practiceMode = PracticeMode.FIVE_RITES,
                            fiveRitesSnapshot = currentSnapshot,
                            guidedElapsedMs = currentVirtualElapsedMs,
                            guidedActualElapsedMs = currentActualElapsedMs,
                            isGuidedCompleted = true
                        )
                        requestTileUpdate()

                        playBellStrike(gongFreqHz, endGongCount, gongVolume, shouldPlaySound, shouldVibrate)
                        ongoingActivityHelper.notifySessionEndAlarm()

                        runOvertimeLoop(
                            initialOvertimeSec = 0,
                            initialTime = totalRitesSec,
                            practiceMode = PracticeMode.FIVE_RITES,
                            isChained = false,
                            chainedPlannedSec = 0,
                            finalBreathingSnapshot = null,
                            finalFiveRitesSnapshot = currentSnapshot,
                            guidedElapsedMs = currentVirtualElapsedMs,
                            guidedActualElapsedMs = currentActualElapsedMs
                        )
                        return@launch
                    }
                }

                if (shouldVibrate) {
                    transition.suggestedHaptic?.let { cue ->
                        if (wallDeltaMs > 400L || prepTimeSeconds < 0) {
                            triggerGuidedHaptic(this@StillTimerService, cue)
                        }
                    }
                }
                if (transition.shouldPlayIntermediateBell && shouldPlaySound) {
                    playBellStrike(
                        gongFreqHz = gongFreqHz,
                        repeatCount = 1,
                        gongVolume = gongVolume,
                        shouldPlaySound = true,
                        shouldVibrate = false
                    )
                }
                if (FiveRitesEvent.RITE_COMPLETED in transition.events || FiveRitesEvent.RITE_STARTED in transition.events) {
                    requestTileUpdate()
                }

                val remainingSec = ((normConfig.totalDurationMs() - currentVirtualElapsedMs).coerceAtLeast(0L) + 999L).toInt() / 1000
                publishState(
                    isPreparing = false,
                    prepLeft = 0,
                    timeLeft = remainingSec,
                    isOvertime = false,
                    overtimeSec = 0,
                    initialTime = totalRitesSec,
                    practiceMode = PracticeMode.FIVE_RITES,
                    fiveRitesSnapshot = currentSnapshot,
                    guidedElapsedMs = currentVirtualElapsedMs,
                    guidedActualElapsedMs = currentActualElapsedMs,
                    isGuidedCompleted = false
                )

                delay(GUIDED_TICK_MS)
            }
        }
    }

    private fun startHeartRateSamplingIfPermitted() {
        heartRateTracker.startSamplingIfPermitted { isTimerRunning && !isCurrentlyPreparing }
    }

    private fun stopTimer(keepPausedState: Boolean = false) {
        val wasRunning = isTimerRunning || isServiceRunning
        val snapshot = _timerState.value
        val canRemainPaused = keepPausedState && snapshot.sessionStartEpochMilli != null
        isTimerRunning = false
        isServiceRunning = false
        isCurrentlyPreparing = false
        activeGuidedBaseRealtimeMs = 0L
        guidedStageJumpDeltaMs = 0L
        _timerState.value = if (canRemainPaused) {
            snapshot.copy(
                isRunning = false,
                isPaused = true,
                isPreparing = false,
                prepLeft = 0
            )
        } else {
            activeSessionStartEpochMilli = null
            isInChainedMeditation = false
            activeFiveRitesConfig = null
            snapshot.copy(
                isRunning = false,
                isPaused = false,
                isPreparing = false,
                prepLeft = 0,
                sessionStartEpochMilli = null,
                isChainedMeditation = false,
                chainedMeditationPlannedSeconds = 0,
                breathingSnapshot = null,
                fiveRitesSnapshot = null,
                guidedElapsedMs = 0L,
                guidedActualElapsedMs = 0L,
                isGuidedCompleted = false
            )
        }
        timerJob?.cancel()
        timerJob = null
        gongJob?.cancel()
        gongJob = null
        heartRateTracker.stop()
        ongoingActivityHelper.clearState()
        cancelGongVibration(this)
        ongoingActivityHelper.cancelAlarmNotification()
        stopForeground(STOP_FOREGROUND_REMOVE)
        ongoingActivityHelper.cancelTimerNotification()
        releaseWakeLock()
        if (wasRunning) {
            requestTileUpdate()
        }
    }

    @Synchronized
    private fun acquireWakeLock(timeoutMs: Long) {
        if (!isTimerRunning) return
        wakeLock?.let { if (it.isHeld) it.release() }
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StillWear::ServiceWakeLock").apply {
            acquire(timeoutMs)
        }
    }

    @Synchronized
    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) wakeLock?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        super.onDestroy()
        stopTimer(keepPausedState = isStoppingForPause)
        serviceJob.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
