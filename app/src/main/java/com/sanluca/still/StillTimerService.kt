package com.sanluca.still

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import com.sanluca.still.core.ALERT_MODE_BOTH
import com.sanluca.still.core.ALERT_MODE_SOUND
import com.sanluca.still.core.ALERT_MODE_VIBRATION
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingEngine
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.BreathingSnapshot
import com.sanluca.still.core.computeEffectiveBreathingDurationMs
import com.sanluca.still.core.FIVE_RITES_REST_PREPARE_SEC
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.FiveRitesEngine
import com.sanluca.still.core.FiveRitesSnapshot
import com.sanluca.still.core.FiveRitesTtsCue
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.RiteOneMode
import com.sanluca.still.core.TINGSHA_FREQ_HZ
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil

internal data class StillTimerState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val isPreparing: Boolean = false,
    val isOvertime: Boolean = false,
    val selectedTimeSeconds: Int = 600,
    val activeSessionPlannedSeconds: Int = 600,
    val prepLeftSeconds: Int = 0,
    val timeLeftSeconds: Int = 600,
    val overtimeSeconds: Int = 0,
    val sessionStartEpochMilli: Long? = null,
    val practiceMode: PracticeMode = PracticeMode.MEDITATION,
    val breathingSnapshot: BreathingSnapshot? = null,
    val fiveRitesSnapshot: FiveRitesSnapshot? = null,
    val guidedElapsedMs: Long = 0L,
    val guidedActualElapsedMs: Long = 0L,
    val followUpMeditationSeconds: Int = 0,
    val chainedMeditationPlannedSeconds: Int = 0,
    val isChainedMeditation: Boolean = false,
    val isGuidedCompleted: Boolean = false
)

/**
 * Coordina il ducking del sottofondo audio tra più sorgenti concorrenti (campane e TTS),
 * garantendo l'attivazione sul primo acquire e il rilascio solo quando tutte le sorgenti terminano.
 */
internal class AmbientDuckingCoordinator(
    private val onDuckingChanged: (Boolean) -> Unit
) {
    private val lock = Any()
    private var activeSources = 0

    fun acquire() {
        val shouldDuck: Boolean
        synchronized(lock) {
            activeSources++
            shouldDuck = activeSources == 1
        }
        if (shouldDuck) {
            onDuckingChanged(true)
        }
    }

    fun release() {
        val shouldUnduck: Boolean
        synchronized(lock) {
            if (activeSources <= 0) {
                activeSources = 0
                shouldUnduck = false
            } else {
                activeSources--
                shouldUnduck = activeSources == 0
            }
        }
        if (shouldUnduck) {
            onDuckingChanged(false)
        }
    }

    fun reset() {
        val shouldUnduck: Boolean
        synchronized(lock) {
            shouldUnduck = activeSources > 0
            activeSources = 0
        }
        if (shouldUnduck) {
            onDuckingChanged(false)
        }
    }

    fun isDucked(): Boolean = synchronized(lock) { activeSources > 0 }
}

internal fun computePlannedGuidedSessionSeconds(
    practiceMode: PracticeMode,
    breathingConfig: BreathingConfig,
    fiveRitesConfig: FiveRitesConfig,
    followUpMeditationSeconds: Int
): Int {
    val safeFollowUp = followUpMeditationSeconds.coerceAtLeast(0)
    return when (practiceMode) {
        PracticeMode.MEDITATION -> 0
        PracticeMode.BREATHING -> {
            val norm = breathingConfig.normalized()
            if (norm.isUnlimited) -1 else norm.totalDurationSec + safeFollowUp
        }
        PracticeMode.FIVE_RITES -> {
            val guidedSec = ceil(fiveRitesConfig.normalized().totalDurationMs() / 1000.0).toInt().coerceAtLeast(1)
            guidedSec + safeFollowUp
        }
    }
}

internal const val TTS_AFTER_BELL_DELAY_MS = 400L

internal fun computeTtsCueDelayMs(bellPlayedOnTick: Boolean): Long =
    if (bellPlayedOnTick) TTS_AFTER_BELL_DELAY_MS else 0L

internal fun computeGuidedWakeLockTimeoutMs(
    plannedSeconds: Int,
    prepSeconds: Int,
    marginMs: Long
): Long {
    val safePrepMs = prepSeconds.coerceAtLeast(0) * 1000L
    val safeMarginMs = marginMs.coerceAtLeast(60_000L)
    return if (plannedSeconds > 0) {
        plannedSeconds * 1000L + safePrepMs + safeMarginMs
    } else {
        safePrepMs + safeMarginMs
    }
}

class StillTimerService : Service() {
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.Default + serviceJob)
    private val ambientPlayer = AmbientSoundPlayer(serviceScope)
    private val duckingCoordinator = AmbientDuckingCoordinator { ducked ->
        ambientPlayer.setDucking(ducked)
    }
    private var ttsCoach: StillTtsCoach? = null

    @Volatile private var isTimerRunning = false
    private var autoDndEnabled = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var timerJob: Job? = null
    private var gongJob: Job? = null
    private var delayedTtsJob: Job? = null
    private var stopAfterFadeJob: Job? = null
    private var serviceVolumeLeaseId: Long = SystemMediaVolumeGuard.NO_LEASE

    @Volatile private var currentPracticeMode: PracticeMode = PracticeMode.MEDITATION
    @Volatile private var currentTargetSeconds = 0
    @Volatile private var currentElapsedSeconds = 0
    @Volatile private var currentPlannedSeconds = 0
    @Volatile private var currentChainedPlannedSeconds = 0
    @Volatile private var currentSelectedSeconds = 600
    @Volatile private var currentAmbientSoundscape = AmbientSoundscape.OFF
    @Volatile private var currentAmbientVolume = 50
    @Volatile private var currentCustomAmbientUri: String? = null
    @Volatile private var currentGuidedTtsEnabled = false
    @Volatile private var currentAlertPlaysSound = false
    @Volatile private var isInPreparationPhase = false
    @Volatile private var isStoppingForPause = false
    @Volatile private var isInChainedMeditationPhase = false

    // Supporto salto fase (SKIP_GUIDED_STAGE) per i 5 Riti Tibetani
    @Volatile private var activeFiveRitesConfig: FiveRitesConfig? = null
    @Volatile private var activeGuidedBaseRealtimeMs: Long = 0L
    @Volatile private var activeGuidedStartOffsetMs: Long = 0L
    private val guidedStageJumpDeltaMs = AtomicLong(0L)

    companion object {
        // true solo finché il timer del service è realmente attivo (delegato a StillSessionRunFlag)
        internal var isRunning: Boolean
            get() = StillSessionRunFlag.isRunning
            set(value) {
                StillSessionRunFlag.isRunning = value
            }

        internal const val ACTION_START = "START"
        internal const val ACTION_UPDATE_AMBIENT = "UPDATE_AMBIENT"
        internal const val ACTION_UPDATE_GUIDED_TTS = "UPDATE_GUIDED_TTS"
        internal const val ACTION_ADJUST_TIME = "ADJUST_TIME"
        internal const val ACTION_SKIP_GUIDED_STAGE = "SKIP_GUIDED_STAGE"
        internal const val ACTION_PAUSE = "PAUSE"
        internal const val ACTION_STOP = "STOP"

        internal const val EXTRA_PRACTICE_MODE = "PRACTICE_MODE"
        internal const val EXTRA_BREATHING_PATTERN = "BREATHING_PATTERN"
        internal const val EXTRA_BREATHING_DURATION_SEC = "BREATHING_DURATION_SEC"
        internal const val EXTRA_FIVE_RITES_REPS = "FIVE_RITES_REPS"
        internal const val EXTRA_FIVE_RITES_RITE1_MODE = "FIVE_RITES_RITE1_MODE"
        internal const val EXTRA_FIVE_RITES_RITE1_DURATION_SEC = "FIVE_RITES_RITE1_DURATION_SEC"
        internal const val EXTRA_FIVE_RITES_CADENCE_SEC = "FIVE_RITES_CADENCE_SEC"
        internal const val EXTRA_FIVE_RITES_REST_SEC = "FIVE_RITES_REST_SEC"
        internal const val EXTRA_GUIDED_TTS = "GUIDED_TTS"
        internal const val EXTRA_FOLLOW_UP_MEDITATION_SEC = "FOLLOW_UP_MEDITATION_SEC"
        internal const val EXTRA_GUIDED_ELAPSED_MS = "GUIDED_ELAPSED_MS"
        internal const val EXTRA_GUIDED_ACTUAL_ELAPSED_MS = "GUIDED_ACTUAL_ELAPSED_MS"
        internal const val EXTRA_CHAINED_MEDITATION = "CHAINED_MEDITATION"
        internal const val EXTRA_CHAINED_PLANNED_SEC = "CHAINED_PLANNED_SEC"

        private const val CHANNEL_ID = "still_timer"
        private const val NOTIFICATION_ID = 1
        private const val WAKELOCK_MARGIN_MS = 15 * 60 * 1000L
        private const val WAKELOCK_RENEW_SEC = 10 * 60
        private const val GUIDED_TICK_MS = 100L

        private val _timerState = MutableStateFlow(StillTimerState())
        internal val timerState: StateFlow<StillTimerState> = _timerState.asStateFlow()

        internal fun resetState(
            selectedTimeSeconds: Int = 600,
            practiceMode: PracticeMode = PracticeMode.MEDITATION
        ) {
            _timerState.value = StillTimerState(
                isRunning = false,
                isPaused = false,
                isPreparing = false,
                isOvertime = false,
                selectedTimeSeconds = selectedTimeSeconds,
                activeSessionPlannedSeconds = selectedTimeSeconds,
                prepLeftSeconds = 0,
                timeLeftSeconds = if (selectedTimeSeconds == -1) 0 else selectedTimeSeconds,
                overtimeSeconds = 0,
                sessionStartEpochMilli = null,
                practiceMode = practiceMode,
                breathingSnapshot = null,
                fiveRitesSnapshot = null,
                guidedElapsedMs = 0L,
                guidedActualElapsedMs = 0L,
                followUpMeditationSeconds = 0,
                chainedMeditationPlannedSeconds = 0,
                isChainedMeditation = false,
                isGuidedCompleted = false
            )
        }

        internal fun adjustPausedState(deltaSeconds: Int) {
            val current = _timerState.value
            if (!current.isPaused || current.activeSessionPlannedSeconds <= 0 || current.isOvertime || deltaSeconds == 0) {
                return
            }
            if (current.practiceMode.isGuided && !current.isChainedMeditation) {
                return
            }
            if (deltaSeconds < 0 && current.timeLeftSeconds <= -deltaSeconds) return
            val updatedPlanned = (current.activeSessionPlannedSeconds + deltaSeconds).coerceAtLeast(1)
            val updatedLeft = (current.timeLeftSeconds + deltaSeconds).coerceAtLeast(1)
            val updatedChainedPlanned = if (current.isChainedMeditation && current.chainedMeditationPlannedSeconds > 0) {
                (current.chainedMeditationPlannedSeconds + deltaSeconds).coerceAtLeast(1)
            } else {
                current.chainedMeditationPlannedSeconds
            }
            _timerState.value = current.copy(
                activeSessionPlannedSeconds = updatedPlanned,
                chainedMeditationPlannedSeconds = updatedChainedPlanned,
                timeLeftSeconds = updatedLeft
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL_ID, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun getOrCreateTtsCoach(): StillTtsCoach {
        val existing = ttsCoach
        if (existing != null) return existing
        val created = StillTtsCoach(this) { speaking ->
            if (speaking) {
                duckingCoordinator.acquire()
            } else {
                duckingCoordinator.release()
            }
        }
        ttsCoach = created
        return created
    }

    private fun buildNotification(statusText: String): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_still_notification)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    private fun updateNotification(statusText: String) {
        if (!isTimerRunning) return
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, buildNotification(statusText))
        } catch (_: Exception) {
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> handleStartAction(intent)
            ACTION_UPDATE_AMBIENT -> handleUpdateAmbientAction(intent)
            ACTION_UPDATE_GUIDED_TTS -> handleUpdateGuidedTtsAction(intent)
            ACTION_ADJUST_TIME -> handleAdjustTimeAction(intent)
            ACTION_SKIP_GUIDED_STAGE -> handleSkipGuidedStageAction()
            ACTION_PAUSE -> {
                isStoppingForPause = true
                val fadeJob = pauseTimer()
                scheduleStopSelfAfterFade(startId, fadeJob)
            }
            ACTION_STOP -> {
                isStoppingForPause = false
                val fadeJob = stopTimer()
                scheduleStopSelfAfterFade(startId, fadeJob)
            }
        }
        return START_NOT_STICKY
    }

    private fun handleStartAction(intent: Intent) {
        stopAfterFadeJob?.cancel()
        stopAfterFadeJob = null

        val practiceMode = PracticeMode.fromId(intent.getStringExtra(EXTRA_PRACTICE_MODE))
        val freq = intent.getDoubleExtra("FREQ", 432.0)
        val intervalFreq = intent.getDoubleExtra("INTERVAL_FREQ", TINGSHA_FREQ_HZ)
        val intervalMins = intent.getIntExtra("INTERVAL", 0)
        val selectedTime = intent.getIntExtra("TIME", 600)
        val isResume = intent.getBooleanExtra("RESUME", false) // ripresa dopo pausa: TIME è il tempo rimanente
        val elapsedOffset = intent.getIntExtra("ELAPSED_OFFSET", 0)
        val prepSeconds = if (isResume) 0 else intent.getIntExtra("PREP", 0).coerceAtLeast(0)
        autoDndEnabled = intent.getBooleanExtra("DND", false)
        val gongVolume = intent.getIntExtra("VOLUME", 100)
        val alertMode = intent.getIntExtra("ALERT_MODE", ALERT_MODE_BOTH)
        val startCount = intent.getIntExtra("START_COUNT", 1).coerceIn(1, 3)
        val intervalCount = intent.getIntExtra("INTERVAL_COUNT", 1).coerceIn(1, 3)
        val endCount = intent.getIntExtra("END_COUNT", 3).coerceIn(1, 3)
        currentAmbientSoundscape = AmbientSoundscape.fromId(intent.getStringExtra("AMBIENT_SOUND"))
        currentAmbientVolume = intent.getIntExtra("AMBIENT_VOLUME", 50).coerceIn(10, 100)
        currentCustomAmbientUri = intent.getStringExtra("AMBIENT_CUSTOM_URI") ?: getSavedCustomAmbientUri(this)

        val plannedTime = intent.getIntExtra("PLANNED_TIME", selectedTime)
        val originalSelectedTime = intent.getIntExtra("SELECTED_TIME", plannedTime)
        currentPracticeMode = practiceMode
        currentPlannedSeconds = plannedTime
        currentSelectedSeconds = originalSelectedTime
        isStoppingForPause = false

        val initialNotificationText = when {
            prepSeconds > 0 -> getString(R.string.notification_preparing)
            practiceMode == PracticeMode.BREATHING -> getString(R.string.notification_breathing)
            practiceMode == PracticeMode.FIVE_RITES -> getString(R.string.notification_five_rites)
            plannedTime == -1 -> getString(R.string.notification_no_limit)
            else -> getString(R.string.notification_meditating)
        }
        val notification = buildNotification(initialNotificationText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        when (practiceMode) {
            PracticeMode.MEDITATION -> startMeditationTimer(
                gongFreqHz = freq,
                intervalMins = intervalMins,
                selectedTimeInSeconds = selectedTime,
                isResume = isResume,
                elapsedOffset = elapsedOffset,
                gongVolume = gongVolume,
                alertMode = alertMode,
                intervalGongFreqHz = intervalFreq,
                prepSeconds = prepSeconds,
                startGongCount = startCount,
                intervalGongCount = intervalCount,
                endGongCount = endCount
            )
            PracticeMode.BREATHING -> {
                val saved = getSavedBreathingConfig(this)
                val breathingConfig = BreathingConfig(
                    pattern = if (intent.hasExtra(EXTRA_BREATHING_PATTERN)) {
                        BreathingPattern.fromId(intent.getStringExtra(EXTRA_BREATHING_PATTERN))
                    } else {
                        saved.pattern
                    },
                    totalDurationSec = if (intent.hasExtra(EXTRA_BREATHING_DURATION_SEC)) {
                        intent.getIntExtra(EXTRA_BREATHING_DURATION_SEC, saved.totalDurationSec)
                    } else {
                        saved.totalDurationSec
                    }
                ).normalized()
                val ttsEnabled = intent.getBooleanExtra(EXTRA_GUIDED_TTS, isGuidedTtsEnabled(this))
                val followUpSec = intent.getIntExtra(
                    EXTRA_FOLLOW_UP_MEDITATION_SEC,
                    getSavedGuidedFollowUpMeditationSec(this)
                ).coerceAtLeast(0)
                val resumeElapsedMs = if (isResume) {
                    intent.getLongExtra(EXTRA_GUIDED_ELAPSED_MS, _timerState.value.guidedElapsedMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                val resumeActualElapsedMs = if (isResume) {
                    intent.getLongExtra(EXTRA_GUIDED_ACTUAL_ELAPSED_MS, _timerState.value.guidedActualElapsedMs)
                        .coerceAtLeast(0L)
                } else {
                    0L
                }
                val resumeInChained = isResume && (
                    intent.getBooleanExtra(EXTRA_CHAINED_MEDITATION, _timerState.value.isChainedMeditation)
                    )
                val resumeChainedPlannedSec = if (resumeInChained) {
                    intent.getIntExtra(
                        EXTRA_CHAINED_PLANNED_SEC,
                        _timerState.value.chainedMeditationPlannedSeconds.takeIf { it > 0 } ?: followUpSec
                    ).coerceAtLeast(1)
                } else {
                    followUpSec
                }
                startBreathingSession(
                    config = breathingConfig,
                    gongFreqHz = freq,
                    intervalGongFreqHz = intervalFreq,
                    intervalMins = intervalMins,
                    gongVolume = gongVolume,
                    alertMode = alertMode,
                    prepSeconds = prepSeconds,
                    startGongCount = startCount,
                    intervalGongCount = intervalCount,
                    endGongCount = endCount,
                    ttsEnabled = ttsEnabled,
                    followUpMeditationSeconds = followUpSec,
                    isResume = isResume,
                    resumeElapsedMs = resumeElapsedMs,
                    resumeActualElapsedMs = resumeActualElapsedMs,
                    resumeInChainedMeditation = resumeInChained,
                    resumeChainedPlannedSec = resumeChainedPlannedSec,
                    resumeRemainingMeditationSec = selectedTime,
                    resumeMeditationElapsedOffset = elapsedOffset
                )
            }
            PracticeMode.FIVE_RITES -> {
                val saved = getSavedFiveRitesConfig(this)
                val fiveRitesConfig = FiveRitesConfig(
                    targetReps = if (intent.hasExtra(EXTRA_FIVE_RITES_REPS)) {
                        intent.getIntExtra(EXTRA_FIVE_RITES_REPS, saved.targetReps)
                    } else {
                        saved.targetReps
                    },
                    riteOneMode = if (intent.hasExtra(EXTRA_FIVE_RITES_RITE1_MODE)) {
                        RiteOneMode.fromId(intent.getStringExtra(EXTRA_FIVE_RITES_RITE1_MODE))
                    } else {
                        saved.riteOneMode
                    },
                    riteOneDurationSec = if (intent.hasExtra(EXTRA_FIVE_RITES_RITE1_DURATION_SEC)) {
                        intent.getIntExtra(EXTRA_FIVE_RITES_RITE1_DURATION_SEC, saved.riteOneDurationSec)
                    } else {
                        saved.riteOneDurationSec
                    },
                    repCadenceSec = if (intent.hasExtra(EXTRA_FIVE_RITES_CADENCE_SEC)) {
                        intent.getIntExtra(EXTRA_FIVE_RITES_CADENCE_SEC, saved.repCadenceSec)
                    } else {
                        saved.repCadenceSec
                    },
                    restBetweenRitesSec = if (intent.hasExtra(EXTRA_FIVE_RITES_REST_SEC)) {
                        intent.getIntExtra(EXTRA_FIVE_RITES_REST_SEC, saved.restBetweenRitesSec)
                    } else {
                        saved.restBetweenRitesSec
                    }
                ).normalized()
                val ttsEnabled = intent.getBooleanExtra(EXTRA_GUIDED_TTS, isGuidedTtsEnabled(this))
                val followUpSec = intent.getIntExtra(
                    EXTRA_FOLLOW_UP_MEDITATION_SEC,
                    getSavedGuidedFollowUpMeditationSec(this)
                ).coerceAtLeast(0)
                val resumeElapsedMs = if (isResume) {
                    intent.getLongExtra(EXTRA_GUIDED_ELAPSED_MS, _timerState.value.guidedElapsedMs).coerceAtLeast(0L)
                } else {
                    0L
                }
                val resumeActualElapsedMs = if (isResume) {
                    intent.getLongExtra(EXTRA_GUIDED_ACTUAL_ELAPSED_MS, _timerState.value.guidedActualElapsedMs)
                        .coerceAtLeast(0L)
                } else {
                    0L
                }
                val resumeInChained = isResume && (
                    intent.getBooleanExtra(EXTRA_CHAINED_MEDITATION, _timerState.value.isChainedMeditation)
                    )
                val resumeChainedPlannedSec = if (resumeInChained) {
                    intent.getIntExtra(
                        EXTRA_CHAINED_PLANNED_SEC,
                        _timerState.value.chainedMeditationPlannedSeconds.takeIf { it > 0 } ?: followUpSec
                    ).coerceAtLeast(1)
                } else {
                    followUpSec
                }
                startFiveRitesSession(
                    config = fiveRitesConfig,
                    gongFreqHz = freq,
                    intervalGongFreqHz = intervalFreq,
                    intervalMins = intervalMins,
                    gongVolume = gongVolume,
                    alertMode = alertMode,
                    prepSeconds = prepSeconds,
                    startGongCount = startCount,
                    intervalGongCount = intervalCount,
                    endGongCount = endCount,
                    ttsEnabled = ttsEnabled,
                    followUpMeditationSeconds = followUpSec,
                    isResume = isResume,
                    resumeElapsedMs = resumeElapsedMs,
                    resumeActualElapsedMs = resumeActualElapsedMs,
                    resumeInChainedMeditation = resumeInChained,
                    resumeChainedPlannedSec = resumeChainedPlannedSec,
                    resumeRemainingMeditationSec = selectedTime,
                    resumeMeditationElapsedOffset = elapsedOffset
                )
            }
        }
    }

    private fun handleUpdateAmbientAction(intent: Intent) {
        val newSoundscape = AmbientSoundscape.fromId(intent.getStringExtra("AMBIENT_SOUND"))
        val newVolume = intent.getIntExtra("AMBIENT_VOLUME", currentAmbientVolume).coerceIn(10, 100)
        val newCustomUri = intent.getStringExtra("AMBIENT_CUSTOM_URI") ?: getSavedCustomAmbientUri(this)
        currentAmbientSoundscape = newSoundscape
        currentAmbientVolume = newVolume
        currentCustomAmbientUri = newCustomUri
        if (isTimerRunning) {
            if (newSoundscape != AmbientSoundscape.OFF) {
                ensureServiceVolumeLease()
            }
            if (!isInPreparationPhase) {
                when {
                    newSoundscape == AmbientSoundscape.OFF -> ambientPlayer.stop()
                    ambientPlayer.isPlayingSoundscape(newSoundscape, newCustomUri) -> ambientPlayer.setVolumePercent(newVolume)
                    else -> ambientPlayer.switchSoundscape(
                        context = this,
                        soundscape = newSoundscape,
                        volumePercent = newVolume,
                        customUri = newCustomUri
                    )
                }
            }
        }
    }

    private fun handleUpdateGuidedTtsAction(intent: Intent) {
        val enabled = intent.getBooleanExtra(EXTRA_GUIDED_TTS, isGuidedTtsEnabled(this))
        currentGuidedTtsEnabled = enabled
        if (!enabled) {
            delayedTtsJob?.cancel()
            delayedTtsJob = null
            ttsCoach?.stop()
        } else if (isTimerRunning && currentPracticeMode.isGuided && currentAlertPlaysSound) {
            getOrCreateTtsCoach().warmUp()
        }
    }

    private fun handleAdjustTimeAction(intent: Intent) {
        val deltaSeconds = intent.getIntExtra("DELTA_SECONDS", 0)
        val canAdjustTime = currentPracticeMode == PracticeMode.MEDITATION || isInChainedMeditationPhase
        if (isTimerRunning && canAdjustTime && currentTargetSeconds > 0 && deltaSeconds != 0) {
            val minTarget = currentElapsedSeconds + 1
            val updated = (currentTargetSeconds + deltaSeconds).coerceAtLeast(minTarget)
            val appliedDelta = updated - currentTargetSeconds
            currentTargetSeconds = updated
            currentPlannedSeconds = (currentPlannedSeconds + appliedDelta).coerceAtLeast(1)
            if (isInChainedMeditationPhase && currentChainedPlannedSeconds > 0) {
                currentChainedPlannedSeconds = (currentChainedPlannedSeconds + appliedDelta).coerceAtLeast(1)
            }
            val updatedRemaining = (currentTargetSeconds - currentElapsedSeconds).coerceAtLeast(1)
            _timerState.value = _timerState.value.copy(
                activeSessionPlannedSeconds = currentPlannedSeconds,
                chainedMeditationPlannedSeconds = if (isInChainedMeditationPhase) currentChainedPlannedSeconds else 0,
                timeLeftSeconds = updatedRemaining
            )
            if (deltaSeconds > 0) {
                val remainingMs = (updated - currentElapsedSeconds).coerceAtLeast(0) * 1000L
                acquireWakeLock(remainingMs + WAKELOCK_MARGIN_MS)
            }
        }
    }

    private fun handleSkipGuidedStageAction() {
        val config = activeFiveRitesConfig ?: return
        if (!isTimerRunning ||
            currentPracticeMode != PracticeMode.FIVE_RITES ||
            isInPreparationPhase ||
            isInChainedMeditationPhase ||
            _timerState.value.isGuidedCompleted
        ) {
            return
        }
        val baseRealtime = activeGuidedBaseRealtimeMs
        if (baseRealtime <= 0L) return
        val currentElapsedMs = (
            activeGuidedStartOffsetMs +
                (SystemClock.elapsedRealtime() - baseRealtime) +
                guidedStageJumpDeltaMs.get()
            ).coerceAtLeast(0L)
        val nextStageElapsedMs = FiveRitesEngine.elapsedMsForNextStage(config, currentElapsedMs)
        val deltaMs = (nextStageElapsedMs - currentElapsedMs).coerceAtLeast(0L)
        if (deltaMs > 0L) {
            guidedStageJumpDeltaMs.addAndGet(deltaMs)
        }
    }

    private fun scheduleStopSelfAfterFade(startId: Int, fadeJob: Job?) {
        stopAfterFadeJob?.cancel()
        stopAfterFadeJob = null
        if (fadeJob == null) {
            if (!isTimerRunning) {
                releaseServiceVolumeLease()
                stopForeground(STOP_FOREGROUND_REMOVE)
            }
            stopSelf(startId)
        } else {
            stopAfterFadeJob = serviceScope.launch(Dispatchers.Main.immediate) {
                fadeJob.join()
                if (isActive && !isTimerRunning) {
                    releaseServiceVolumeLease()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
        }
    }

    private fun launchGongWithDucking(freqHz: Double, repeatCount: Int, volumePercent: Int) {
        gongJob?.cancel()
        gongJob = serviceScope.launch(Dispatchers.Default) {
            duckingCoordinator.acquire()
            try {
                playGongSound(
                    this@StillTimerService,
                    freqHz,
                    repeatCount = repeatCount,
                    volumePercent = volumePercent,
                    requestAudioFocus = !ambientPlayer.isPlaying()
                )
            } finally {
                duckingCoordinator.release()
            }
        }
    }

    private fun speakGuidedCueIfEnabled(
        shouldPlaySound: Boolean,
        volumePercent: Int,
        text: String,
        delayMs: Long = 0L,
        followUpText: String? = null
    ) {
        delayedTtsJob?.cancel()
        delayedTtsJob = null
        if (!currentGuidedTtsEnabled || !shouldPlaySound || !isTimerRunning) return
        val coach = getOrCreateTtsCoach()
        if (delayMs <= 0L) {
            if (BuildConfig.DEBUG) {
                Log.d(
                    "StillTimerService",
                    "TTS immediate: text='$text' followUp='${followUpText.orEmpty()}'"
                )
            }
            coach.speak(text = text, volumePercent = volumePercent, flush = true)
            if (!followUpText.isNullOrBlank()) {
                coach.speak(text = followUpText, volumePercent = volumePercent, flush = false)
            }
        } else {
            delayedTtsJob = serviceScope.launch {
                delay(delayMs)
                if (isActive && currentGuidedTtsEnabled && isTimerRunning) {
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            "StillTimerService",
                            "TTS delayed(${delayMs}ms): text='$text' followUp='${followUpText.orEmpty()}'"
                        )
                    }
                    coach.speak(text = text, volumePercent = volumePercent, flush = true)
                    if (!followUpText.isNullOrBlank()) {
                        coach.speak(text = followUpText, volumePercent = volumePercent, flush = false)
                    }
                }
            }
        }
    }

    private fun startAmbientIfConfigured() {
        val ambientChoice = currentAmbientSoundscape
        if (ambientChoice != AmbientSoundscape.OFF && isTimerRunning) {
            ambientPlayer.start(
                context = this@StillTimerService,
                soundscape = ambientChoice,
                volumePercent = currentAmbientVolume,
                customUri = currentCustomAmbientUri
            )
        }
    }

    private suspend fun runPreparationPhase(
        prepSeconds: Int,
        onRemainingSecond: ((Int) -> Unit)? = null
    ): Boolean {
        if (prepSeconds <= 0) {
            isInPreparationPhase = false
            return isTimerRunning
        }
        isInPreparationPhase = true
        val prepEndRealtime = SystemClock.elapsedRealtime() + prepSeconds * 1000L
        var lastNotifiedSec = -1
        while (isTimerRunning) {
            val remainingMs = prepEndRealtime - SystemClock.elapsedRealtime()
            if (remainingMs <= 0L) break
            val remainingSec = ((remainingMs + 999L) / 1000L).toInt().coerceIn(1, prepSeconds)
            if (_timerState.value.prepLeftSeconds != remainingSec) {
                _timerState.value = _timerState.value.copy(
                    isPreparing = true,
                    prepLeftSeconds = remainingSec
                )
            }
            if (remainingSec != lastNotifiedSec) {
                lastNotifiedSec = remainingSec
                onRemainingSecond?.invoke(remainingSec)
            }
            delay(minOf(250L, remainingMs))
        }
        isInPreparationPhase = false
        return isTimerRunning
    }

    private suspend fun runSilentMeditationLoop(
        gongFreqHz: Double,
        intervalGongFreqHz: Double,
        intervalMins: Int,
        targetMeditationSeconds: Int,
        elapsedOffset: Int,
        gongVolume: Int,
        shouldPlaySound: Boolean,
        shouldVibrate: Boolean,
        startGongCount: Int,
        intervalGongCount: Int,
        endGongCount: Int,
        playStartGong: Boolean,
        isChained: Boolean
    ) {
        currentTargetSeconds = targetMeditationSeconds
        currentElapsedSeconds = 0
        isInChainedMeditationPhase = isChained

        if (playStartGong) {
            val safeStartCount = startGongCount.coerceIn(1, 3)
            if (shouldVibrate) {
                triggerHapticGong(this@StillTimerService, repeatCount = safeStartCount)
            }
            if (shouldPlaySound) {
                launchGongWithDucking(gongFreqHz, repeatCount = safeStartCount, volumePercent = gongVolume)
            }
        }

        val startRealtime = SystemClock.elapsedRealtime()
        val intervalSec = if (intervalMins > 0) intervalMins * 60 else 0
        var lastIntervalIndex = if (intervalSec > 0) elapsedOffset / intervalSec else 0
        var lastWakeLockRenewSec = 0
        var isOvertime = false
        var overtimeStartRealtime = 0L

        while (isTimerRunning) {
            delay(250L)
            if (!isTimerRunning) break
            val nowRealtime = SystemClock.elapsedRealtime()
            val elapsedSeconds = ((nowRealtime - startRealtime) / 1000L).toInt()
            currentElapsedSeconds = elapsedSeconds
            val totalElapsedSeconds = elapsedOffset + elapsedSeconds
            val targetSeconds = currentTargetSeconds

            // Sessione senza limite o in overtime: rinnovo a finestre di 15 min (mai un lock "infinito")
            if ((targetSeconds == -1 || isOvertime) &&
                elapsedSeconds - lastWakeLockRenewSec >= WAKELOCK_RENEW_SEC
            ) {
                lastWakeLockRenewSec = elapsedSeconds
                acquireWakeLock(WAKELOCK_MARGIN_MS)
            }

            val isReachingEndNow = targetSeconds != -1 && !isOvertime && (targetSeconds - elapsedSeconds) <= 0

            if (!isOvertime && !isReachingEndNow && intervalSec > 0 && totalElapsedSeconds > 0) {
                val currentIntervalIndex = totalElapsedSeconds / intervalSec
                if (currentIntervalIndex > lastIntervalIndex) {
                    lastIntervalIndex = currentIntervalIndex
                    val safeIntervalCount = intervalGongCount.coerceIn(1, 3)
                    if (shouldVibrate) {
                        triggerHapticGong(this@StillTimerService, repeatCount = safeIntervalCount)
                    }
                    if (shouldPlaySound) {
                        launchGongWithDucking(intervalGongFreqHz, repeatCount = safeIntervalCount, volumePercent = gongVolume)
                    }
                }
            }

            if (isReachingEndNow) {
                isOvertime = true
                overtimeStartRealtime = startRealtime + (targetSeconds * 1000L)
                updateNotification(getString(R.string.notification_overtime))
                val safeEndCount = endGongCount.coerceIn(1, 3)
                if (shouldVibrate) {
                    triggerHapticGong(this@StillTimerService, repeatCount = safeEndCount)
                }
                if (shouldPlaySound) {
                    launchGongWithDucking(gongFreqHz, repeatCount = safeEndCount, volumePercent = gongVolume)
                }
            }

            val currentState = _timerState.value
            val nextState = when {
                targetSeconds == -1 -> currentState.copy(
                    isRunning = true,
                    isPaused = false,
                    isPreparing = false,
                    isOvertime = false,
                    activeSessionPlannedSeconds = -1,
                    timeLeftSeconds = totalElapsedSeconds,
                    overtimeSeconds = 0,
                    isChainedMeditation = isChained
                )
                isOvertime -> {
                    val extraSec = ((nowRealtime - overtimeStartRealtime) / 1000L).toInt().coerceAtLeast(0)
                    currentState.copy(
                        isRunning = true,
                        isPaused = false,
                        isPreparing = false,
                        isOvertime = true,
                        activeSessionPlannedSeconds = currentPlannedSeconds,
                        chainedMeditationPlannedSeconds = if (isChained) currentChainedPlannedSeconds else 0,
                        timeLeftSeconds = 0,
                        overtimeSeconds = extraSec,
                        isChainedMeditation = isChained
                    )
                }
                else -> {
                    val remaining = (targetSeconds - elapsedSeconds).coerceAtLeast(0)
                    currentState.copy(
                        isRunning = true,
                        isPaused = false,
                        isPreparing = false,
                        isOvertime = false,
                        activeSessionPlannedSeconds = currentPlannedSeconds,
                        chainedMeditationPlannedSeconds = if (isChained) currentChainedPlannedSeconds else 0,
                        timeLeftSeconds = remaining,
                        overtimeSeconds = 0,
                        isChainedMeditation = isChained
                    )
                }
            }
            if (nextState != currentState) {
                _timerState.value = nextState
            }
        }
    }

    private suspend fun runGuidedOvertimeLoop() {
        val overtimeStartRealtime = SystemClock.elapsedRealtime()
        var lastWakeLockRenewSec = 0
        while (isTimerRunning) {
            delay(250L)
            if (!isTimerRunning) break
            val extraSec = ((SystemClock.elapsedRealtime() - overtimeStartRealtime) / 1000L).toInt().coerceAtLeast(0)
            if (extraSec - lastWakeLockRenewSec >= WAKELOCK_RENEW_SEC) {
                lastWakeLockRenewSec = extraSec
                acquireWakeLock(WAKELOCK_MARGIN_MS)
            }
            val currentState = _timerState.value
            if (currentState.overtimeSeconds != extraSec || !currentState.isOvertime || !currentState.isGuidedCompleted) {
                _timerState.value = currentState.copy(
                    isRunning = true,
                    isPaused = false,
                    isPreparing = false,
                    isOvertime = true,
                    isGuidedCompleted = true,
                    timeLeftSeconds = 0,
                    overtimeSeconds = extraSec
                )
            }
        }
    }

    private fun startMeditationTimer(
        gongFreqHz: Double,
        intervalMins: Int,
        selectedTimeInSeconds: Int,
        isResume: Boolean = false,
        elapsedOffset: Int = 0,
        gongVolume: Int = 100,
        alertMode: Int = ALERT_MODE_BOTH,
        intervalGongFreqHz: Double = gongFreqHz,
        prepSeconds: Int = 0,
        startGongCount: Int = 1,
        intervalGongCount: Int = 1,
        endGongCount: Int = 3
    ) {
        if (isTimerRunning) return
        isTimerRunning = true
        isRunning = true
        isInPreparationPhase = prepSeconds > 0
        isInChainedMeditationPhase = false
        currentChainedPlannedSeconds = 0
        activeFiveRitesConfig = null
        currentTargetSeconds = selectedTimeInSeconds
        currentElapsedSeconds = 0

        val shouldPlaySound = alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_SOUND
        val shouldVibrate = alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_VIBRATION
        currentGuidedTtsEnabled = false
        currentAlertPlaysSound = shouldPlaySound

        if (shouldPlaySound || currentAmbientSoundscape != AmbientSoundscape.OFF) {
            ensureServiceVolumeLease()
        } else {
            releaseServiceVolumeLease()
        }

        if (autoDndEnabled) {
            enableDoNotDisturb(this)
        }

        val wakeLockTimeoutMs = computeGuidedWakeLockTimeoutMs(
            plannedSeconds = selectedTimeInSeconds,
            prepSeconds = prepSeconds,
            marginMs = WAKELOCK_MARGIN_MS
        )
        acquireWakeLock(wakeLockTimeoutMs)

        val initialSessionStartMs = if (isResume) {
            _timerState.value.sessionStartEpochMilli ?: (System.currentTimeMillis() - elapsedOffset * 1000L)
        } else {
            null
        }
        val initialDisplaySeconds = if (currentPlannedSeconds == -1) {
            elapsedOffset
        } else {
            selectedTimeInSeconds.coerceAtLeast(0)
        }
        _timerState.value = StillTimerState(
            isRunning = true,
            isPaused = false,
            isPreparing = prepSeconds > 0,
            isOvertime = false,
            selectedTimeSeconds = currentSelectedSeconds,
            activeSessionPlannedSeconds = currentPlannedSeconds,
            prepLeftSeconds = prepSeconds,
            timeLeftSeconds = initialDisplaySeconds,
            overtimeSeconds = 0,
            sessionStartEpochMilli = initialSessionStartMs,
            practiceMode = PracticeMode.MEDITATION
        )

        timerJob = serviceScope.launch {
            try {
                if (!runPreparationPhase(prepSeconds)) return@launch

                val activeSessionStartMs = initialSessionStartMs ?: System.currentTimeMillis()
                _timerState.value = _timerState.value.copy(
                    isRunning = true,
                    isPaused = false,
                    isPreparing = false,
                    prepLeftSeconds = 0,
                    sessionStartEpochMilli = activeSessionStartMs
                )

                if (prepSeconds > 0) {
                    val activeText = if (currentPlannedSeconds == -1) {
                        getString(R.string.notification_no_limit)
                    } else {
                        getString(R.string.notification_meditating)
                    }
                    updateNotification(activeText)
                }

                startAmbientIfConfigured()

                runSilentMeditationLoop(
                    gongFreqHz = gongFreqHz,
                    intervalGongFreqHz = intervalGongFreqHz,
                    intervalMins = intervalMins,
                    targetMeditationSeconds = selectedTimeInSeconds,
                    elapsedOffset = elapsedOffset,
                    gongVolume = gongVolume,
                    shouldPlaySound = shouldPlaySound,
                    shouldVibrate = shouldVibrate,
                    startGongCount = startGongCount,
                    intervalGongCount = intervalGongCount,
                    endGongCount = endGongCount,
                    playStartGong = !isResume,
                    isChained = false
                )
            } finally {
                // Pulizia gestita da pauseTimer / stopTimer
            }
        }
    }

    private fun startBreathingSession(
        config: BreathingConfig,
        gongFreqHz: Double,
        intervalGongFreqHz: Double,
        intervalMins: Int,
        gongVolume: Int,
        alertMode: Int,
        prepSeconds: Int,
        startGongCount: Int,
        intervalGongCount: Int,
        endGongCount: Int,
        ttsEnabled: Boolean,
        followUpMeditationSeconds: Int,
        isResume: Boolean,
        resumeElapsedMs: Long,
        resumeActualElapsedMs: Long,
        resumeInChainedMeditation: Boolean,
        resumeChainedPlannedSec: Int,
        resumeRemainingMeditationSec: Int,
        resumeMeditationElapsedOffset: Int
    ) {
        if (isTimerRunning) return
        isTimerRunning = true
        isRunning = true
        isInPreparationPhase = prepSeconds > 0
        isInChainedMeditationPhase = resumeInChainedMeditation
        activeFiveRitesConfig = null
        guidedStageJumpDeltaMs.set(0L)

        val normConfig = config.normalized()
        val safeFollowUp = if (normConfig.isUnlimited) 0 else followUpMeditationSeconds.coerceAtLeast(0)
        val totalPlannedSec = computePlannedGuidedSessionSeconds(
            practiceMode = PracticeMode.BREATHING,
            breathingConfig = normConfig,
            fiveRitesConfig = FiveRitesConfig(),
            followUpMeditationSeconds = safeFollowUp
        )
        currentPlannedSeconds = totalPlannedSec
        currentChainedPlannedSeconds = if (resumeInChainedMeditation) {
            resumeChainedPlannedSec.coerceAtLeast(1)
        } else {
            safeFollowUp
        }
        currentSelectedSeconds = totalPlannedSec

        val shouldPlaySound = alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_SOUND
        val shouldVibrate = alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_VIBRATION
        currentGuidedTtsEnabled = ttsEnabled
        currentAlertPlaysSound = shouldPlaySound

        if (shouldPlaySound || currentAmbientSoundscape != AmbientSoundscape.OFF) {
            ensureServiceVolumeLease()
        } else {
            releaseServiceVolumeLease()
        }
        if (ttsEnabled && shouldPlaySound) {
            getOrCreateTtsCoach().warmUp()
        }
        if (autoDndEnabled) {
            enableDoNotDisturb(this)
        }

        val effectiveBreathingMs = computeEffectiveBreathingDurationMs(normConfig)
        val wakeLockPlannedSec = if (normConfig.isUnlimited) {
            -1
        } else {
            ceil(effectiveBreathingMs / 1000.0).toInt().coerceAtLeast(1) + safeFollowUp
        }
        if (BuildConfig.DEBUG && !normConfig.isUnlimited && effectiveBreathingMs > normConfig.totalDurationMs) {
            Log.d(
                "StillTimerService",
                "Breathing last-cycle extension: planned=${normConfig.totalDurationMs}ms -> effective=${effectiveBreathingMs}ms (${normConfig.pattern.id})"
            )
        }

        acquireWakeLock(
            computeGuidedWakeLockTimeoutMs(
                plannedSeconds = wakeLockPlannedSec,
                prepSeconds = prepSeconds,
                marginMs = WAKELOCK_MARGIN_MS
            )
        )

        val initialSessionStartMs = if (isResume) {
            _timerState.value.sessionStartEpochMilli ?: (System.currentTimeMillis() - resumeElapsedMs)
        } else {
            null
        }
        val initialSnapshot = BreathingEngine.evaluate(normConfig, if (isResume) resumeElapsedMs else 0L)
        val initialDisplaySec = if (resumeInChainedMeditation) {
            resumeRemainingMeditationSec.coerceAtLeast(0)
        } else if (normConfig.isUnlimited) {
            (initialSnapshot.elapsedMs / 1000L).toInt()
        } else {
            ceil(initialSnapshot.remainingMs / 1000.0).toInt().coerceAtLeast(0)
        }

        _timerState.value = StillTimerState(
            isRunning = true,
            isPaused = false,
            isPreparing = prepSeconds > 0,
            isOvertime = false,
            selectedTimeSeconds = totalPlannedSec,
            activeSessionPlannedSeconds = totalPlannedSec,
            prepLeftSeconds = prepSeconds,
            timeLeftSeconds = initialDisplaySec,
            overtimeSeconds = 0,
            sessionStartEpochMilli = initialSessionStartMs,
            practiceMode = PracticeMode.BREATHING,
            breathingSnapshot = initialSnapshot,
            fiveRitesSnapshot = null,
            guidedElapsedMs = if (isResume) resumeElapsedMs else 0L,
            guidedActualElapsedMs = if (isResume) resumeActualElapsedMs else 0L,
            followUpMeditationSeconds = safeFollowUp,
            chainedMeditationPlannedSeconds = if (resumeInChainedMeditation) currentChainedPlannedSeconds else 0,
            isChainedMeditation = resumeInChainedMeditation,
            isGuidedCompleted = resumeInChainedMeditation
        )

        timerJob = serviceScope.launch {
            try {
                if (!runPreparationPhase(prepSeconds)) return@launch

                val activeSessionStartMs = initialSessionStartMs ?: System.currentTimeMillis()
                _timerState.value = _timerState.value.copy(
                    isRunning = true,
                    isPaused = false,
                    isPreparing = false,
                    prepLeftSeconds = 0,
                    sessionStartEpochMilli = activeSessionStartMs
                )

                startAmbientIfConfigured()

                if (resumeInChainedMeditation) {
                    updateNotification(getString(R.string.notification_meditating))
                    runSilentMeditationLoop(
                        gongFreqHz = gongFreqHz,
                        intervalGongFreqHz = intervalGongFreqHz,
                        intervalMins = intervalMins,
                        targetMeditationSeconds = resumeRemainingMeditationSec.coerceAtLeast(1),
                        elapsedOffset = resumeMeditationElapsedOffset,
                        gongVolume = gongVolume,
                        shouldPlaySound = shouldPlaySound,
                        shouldVibrate = shouldVibrate,
                        startGongCount = startGongCount,
                        intervalGongCount = intervalGongCount,
                        endGongCount = endGongCount,
                        playStartGong = false,
                        isChained = true
                    )
                    return@launch
                }

                if (prepSeconds > 0) {
                    updateNotification(getString(R.string.notification_breathing))
                }

                var pendingInitialBellTtsDelay = false
                if (!isResume) {
                    val safeStartCount = startGongCount.coerceIn(1, 3)
                    if (shouldPlaySound) {
                        launchGongWithDucking(gongFreqHz, repeatCount = safeStartCount, volumePercent = gongVolume)
                        pendingInitialBellTtsDelay = true
                    }
                    if (shouldVibrate) {
                        triggerHapticGong(this@StillTimerService, repeatCount = safeStartCount)
                    }
                }

                val baseRealtimeMs = SystemClock.elapsedRealtime()
                val startOffsetMs = if (isResume) resumeElapsedMs else 0L
                var previousSnapshot: BreathingSnapshot? = if (isResume) {
                    BreathingEngine.evaluate(normConfig, startOffsetMs)
                } else {
                    null
                }
                var lastWakeLockRenewSec = 0
                val countdownTracker = BreathingCountdownCueTracker()
                var loggedFinishingLastCycle = false

                while (isTimerRunning) {
                    val elapsedMs = (startOffsetMs + (SystemClock.elapsedRealtime() - baseRealtimeMs)).coerceAtLeast(0L)
                    val elapsedSec = (elapsedMs / 1000L).toInt()
                    if (normConfig.isUnlimited && elapsedSec - lastWakeLockRenewSec >= WAKELOCK_RENEW_SEC) {
                        lastWakeLockRenewSec = elapsedSec
                        acquireWakeLock(WAKELOCK_MARGIN_MS)
                    }

                    val snapshot = BreathingEngine.evaluate(normConfig, elapsedMs)
                    val transition = BreathingEngine.detectTransition(previousSnapshot, snapshot)
                    val isInitialEvaluation = previousSnapshot == null
                    previousSnapshot = snapshot

                    if (snapshot.isFinishingLastCycle && !loggedFinishingLastCycle) {
                        loggedFinishingLastCycle = true
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "StillTimerService",
                                "Breathing finishing last cycle at elapsed=${snapshot.elapsedMs}ms (phase=${snapshot.phase}, rem=${snapshot.phaseRemainingSec}s)"
                            )
                        }
                    }

                    val displaySec = if (snapshot.isUnlimited) {
                        (snapshot.elapsedMs / 1000L).toInt()
                    } else {
                        ceil(snapshot.remainingMs / 1000.0).toInt().coerceAtLeast(0)
                    }

                    _timerState.value = _timerState.value.copy(
                        isRunning = true,
                        isPaused = false,
                        isPreparing = false,
                        isOvertime = false,
                        timeLeftSeconds = displaySec,
                        overtimeSeconds = 0,
                        breathingSnapshot = snapshot,
                        guidedElapsedMs = snapshot.elapsedMs,
                        guidedActualElapsedMs = snapshot.elapsedMs,
                        isGuidedCompleted = snapshot.isCompleted
                    )

                    if (snapshot.isCompleted && !snapshot.isFinishingLastCycle) {
                        if (safeFollowUp > 0) {
                            updateNotification(getString(R.string.notification_meditating))
                            acquireWakeLock(safeFollowUp * 1000L + WAKELOCK_MARGIN_MS)
                            speakGuidedCueIfEnabled(
                                shouldPlaySound = shouldPlaySound,
                                volumePercent = gongVolume,
                                text = getString(R.string.tts_chained_meditation_start),
                                delayMs = computeTtsCueDelayMs(bellPlayedOnTick = shouldPlaySound)
                            )
                            currentChainedPlannedSeconds = safeFollowUp
                            _timerState.value = _timerState.value.copy(
                                isChainedMeditation = true,
                                isGuidedCompleted = true,
                                chainedMeditationPlannedSeconds = safeFollowUp,
                                timeLeftSeconds = safeFollowUp,
                                overtimeSeconds = 0,
                                isOvertime = false
                            )
                            runSilentMeditationLoop(
                                gongFreqHz = gongFreqHz,
                                intervalGongFreqHz = intervalGongFreqHz,
                                intervalMins = intervalMins,
                                targetMeditationSeconds = safeFollowUp,
                                elapsedOffset = 0,
                                gongVolume = gongVolume,
                                shouldPlaySound = shouldPlaySound,
                                shouldVibrate = shouldVibrate,
                                startGongCount = 1,
                                intervalGongCount = intervalGongCount,
                                endGongCount = endGongCount,
                                playStartGong = true,
                                isChained = true
                            )
                            return@launch
                        } else {
                            updateNotification(getString(R.string.notification_overtime))
                            val safeEndCount = endGongCount.coerceIn(1, 3)
                            if (shouldVibrate) {
                                triggerHapticGong(this@StillTimerService, repeatCount = safeEndCount)
                            }
                            if (shouldPlaySound) {
                                launchGongWithDucking(gongFreqHz, repeatCount = safeEndCount, volumePercent = gongVolume)
                            }
                            speakGuidedCueIfEnabled(
                                shouldPlaySound = shouldPlaySound,
                                volumePercent = gongVolume,
                                text = getString(R.string.tts_session_complete),
                                delayMs = computeTtsCueDelayMs(bellPlayedOnTick = shouldPlaySound)
                            )
                            runGuidedOvertimeLoop()
                            return@launch
                        }
                    } else if (transition.phaseChanged) {
                        // Al tick iniziale la campana d'inizio ha già vibrato; evitiamo sovrapposizione aptica
                        if (shouldVibrate && !isInitialEvaluation) {
                            transition.suggestedHaptic?.let { cue ->
                                triggerGuidedHaptic(this@StillTimerService, cue)
                            }
                        }
                        val ttsDelayMs = computeTtsCueDelayMs(bellPlayedOnTick = pendingInitialBellTtsDelay)
                        pendingInitialBellTtsDelay = false
                        speakGuidedCueIfEnabled(
                            shouldPlaySound = shouldPlaySound,
                            volumePercent = gongVolume,
                            text = formatBreathingPhaseCue(this@StillTimerService, transition.newPhase),
                            delayMs = ttsDelayMs
                        )
                    } else {
                        pendingInitialBellTtsDelay = false
                        if (currentGuidedTtsEnabled && shouldPlaySound && isTimerRunning) {
                            val coach = getOrCreateTtsCoach()
                            val isBusy = coach.isSpeaking() || (delayedTtsJob?.isActive == true)
                            val (decision, number) = countdownTracker.evaluate(
                                snapshot = snapshot,
                                phaseChangedOnTick = false,
                                isCoachSpeaking = isBusy
                            )
                            when (decision) {
                                BreathingCountdownDecision.SPEAK -> if (number != null) {
                                    if (BuildConfig.DEBUG) {
                                        Log.d(
                                            "StillTimerService",
                                            "Breathing countdown TTS: '$number' (cycle=${snapshot.currentCycle}, phase=${snapshot.phase})"
                                        )
                                    }
                                    coach.speak(
                                        text = number.toString(),
                                        volumePercent = gongVolume,
                                        flush = false,
                                        enqueueIfInitializing = false
                                    )
                                }
                                BreathingCountdownDecision.SKIPPED_SPEAKING -> if (BuildConfig.DEBUG) {
                                    Log.d(
                                        "StillTimerService",
                                        "Breathing countdown TTS skipped (busy): '$number' (cycle=${snapshot.currentCycle}, phase=${snapshot.phase})"
                                    )
                                }
                                BreathingCountdownDecision.NONE -> Unit
                            }
                        }
                    }

                    delay(GUIDED_TICK_MS)
                }
            } finally {
                // Pulizia gestita da pauseTimer / stopTimer
            }
        }
    }

    private fun startFiveRitesSession(
        config: FiveRitesConfig,
        gongFreqHz: Double,
        intervalGongFreqHz: Double,
        intervalMins: Int,
        gongVolume: Int,
        alertMode: Int,
        prepSeconds: Int,
        startGongCount: Int,
        intervalGongCount: Int,
        endGongCount: Int,
        ttsEnabled: Boolean,
        followUpMeditationSeconds: Int,
        isResume: Boolean,
        resumeElapsedMs: Long,
        resumeActualElapsedMs: Long,
        resumeInChainedMeditation: Boolean,
        resumeChainedPlannedSec: Int,
        resumeRemainingMeditationSec: Int,
        resumeMeditationElapsedOffset: Int
    ) {
        if (isTimerRunning) return
        isTimerRunning = true
        isRunning = true
        isInPreparationPhase = prepSeconds > 0
        isInChainedMeditationPhase = resumeInChainedMeditation

        val normConfig = config.normalized()
        activeFiveRitesConfig = normConfig
        guidedStageJumpDeltaMs.set(0L)

        val safeFollowUp = followUpMeditationSeconds.coerceAtLeast(0)
        val totalPlannedSec = computePlannedGuidedSessionSeconds(
            practiceMode = PracticeMode.FIVE_RITES,
            breathingConfig = BreathingConfig(),
            fiveRitesConfig = normConfig,
            followUpMeditationSeconds = safeFollowUp
        )
        currentPlannedSeconds = totalPlannedSec
        currentChainedPlannedSeconds = if (resumeInChainedMeditation) {
            resumeChainedPlannedSec.coerceAtLeast(1)
        } else {
            safeFollowUp
        }
        currentSelectedSeconds = totalPlannedSec

        val shouldPlaySound = alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_SOUND
        val shouldVibrate = alertMode == ALERT_MODE_BOTH || alertMode == ALERT_MODE_VIBRATION
        currentGuidedTtsEnabled = ttsEnabled
        currentAlertPlaysSound = shouldPlaySound

        if (shouldPlaySound || currentAmbientSoundscape != AmbientSoundscape.OFF) {
            ensureServiceVolumeLease()
        } else {
            releaseServiceVolumeLease()
        }
        if (ttsEnabled && shouldPlaySound) {
            getOrCreateTtsCoach().warmUp()
        }
        if (autoDndEnabled) {
            enableDoNotDisturb(this)
        }

        acquireWakeLock(
            computeGuidedWakeLockTimeoutMs(
                plannedSeconds = totalPlannedSec,
                prepSeconds = prepSeconds,
                marginMs = WAKELOCK_MARGIN_MS
            )
        )

        val initialSessionStartMs = if (isResume) {
            _timerState.value.sessionStartEpochMilli ?: (System.currentTimeMillis() - resumeElapsedMs)
        } else {
            null
        }
        val initialSnapshot = FiveRitesEngine.evaluate(normConfig, if (isResume) resumeElapsedMs else 0L)
        val initialDisplaySec = if (resumeInChainedMeditation) {
            resumeRemainingMeditationSec.coerceAtLeast(0)
        } else {
            ceil((initialSnapshot.totalDurationMs - initialSnapshot.elapsedMs).coerceAtLeast(0L) / 1000.0)
                .toInt()
                .coerceAtLeast(0)
        }

        _timerState.value = StillTimerState(
            isRunning = true,
            isPaused = false,
            isPreparing = prepSeconds > 0,
            isOvertime = false,
            selectedTimeSeconds = totalPlannedSec,
            activeSessionPlannedSeconds = totalPlannedSec,
            prepLeftSeconds = prepSeconds,
            timeLeftSeconds = initialDisplaySec,
            overtimeSeconds = 0,
            sessionStartEpochMilli = initialSessionStartMs,
            practiceMode = PracticeMode.FIVE_RITES,
            breathingSnapshot = null,
            fiveRitesSnapshot = initialSnapshot,
            guidedElapsedMs = if (isResume) resumeElapsedMs else 0L,
            guidedActualElapsedMs = if (isResume) resumeActualElapsedMs else 0L,
            followUpMeditationSeconds = safeFollowUp,
            chainedMeditationPlannedSeconds = if (resumeInChainedMeditation) currentChainedPlannedSeconds else 0,
            isChainedMeditation = resumeInChainedMeditation,
            isGuidedCompleted = resumeInChainedMeditation
        )

        timerJob = serviceScope.launch {
            try {
                var announcedFirstRiteDuringPrep = false
                val canAnnounceFirstRiteInPrep = !isResume &&
                    !resumeInChainedMeditation &&
                    prepSeconds >= FIVE_RITES_REST_PREPARE_SEC &&
                    !initialSnapshot.isTimedRite
                if (!runPreparationPhase(prepSeconds) { remainingSec ->
                        if (canAnnounceFirstRiteInPrep &&
                            !announcedFirstRiteDuringPrep &&
                            remainingSec <= FIVE_RITES_REST_PREPARE_SEC &&
                            currentGuidedTtsEnabled &&
                            shouldPlaySound
                        ) {
                            announcedFirstRiteDuringPrep = true
                            val prepCue = FiveRitesTtsCue.PrepareNextRite(initialSnapshot.currentRite)
                            if (BuildConfig.DEBUG) {
                                Log.d(
                                    "StillTimerService",
                                    "FiveRites prep TTS (${remainingSec}s left): $prepCue"
                                )
                            }
                            speakGuidedCueIfEnabled(
                                shouldPlaySound = shouldPlaySound,
                                volumePercent = gongVolume,
                                text = formatFiveRitesTtsCue(this@StillTimerService, prepCue)
                            )
                        }
                    }
                ) return@launch

                val activeSessionStartMs = initialSessionStartMs ?: System.currentTimeMillis()
                _timerState.value = _timerState.value.copy(
                    isRunning = true,
                    isPaused = false,
                    isPreparing = false,
                    prepLeftSeconds = 0,
                    sessionStartEpochMilli = activeSessionStartMs
                )

                startAmbientIfConfigured()

                if (resumeInChainedMeditation) {
                    updateNotification(getString(R.string.notification_meditating))
                    runSilentMeditationLoop(
                        gongFreqHz = gongFreqHz,
                        intervalGongFreqHz = intervalGongFreqHz,
                        intervalMins = intervalMins,
                        targetMeditationSeconds = resumeRemainingMeditationSec.coerceAtLeast(1),
                        elapsedOffset = resumeMeditationElapsedOffset,
                        gongVolume = gongVolume,
                        shouldPlaySound = shouldPlaySound,
                        shouldVibrate = shouldVibrate,
                        startGongCount = startGongCount,
                        intervalGongCount = intervalGongCount,
                        endGongCount = endGongCount,
                        playStartGong = false,
                        isChained = true
                    )
                    return@launch
                }

                if (prepSeconds > 0) {
                    updateNotification(getString(R.string.notification_five_rites))
                }

                val baseRealtimeMs = SystemClock.elapsedRealtime()
                val startOffsetMs = if (isResume) resumeElapsedMs else 0L
                val actualStartOffsetMs = if (isResume) resumeActualElapsedMs else 0L
                activeGuidedBaseRealtimeMs = baseRealtimeMs
                activeGuidedStartOffsetMs = startOffsetMs

                var previousSnapshot: FiveRitesSnapshot? = if (isResume) {
                    FiveRitesEngine.evaluate(normConfig, startOffsetMs)
                } else {
                    null
                }

                while (isTimerRunning) {
                    val wallDeltaMs = (SystemClock.elapsedRealtime() - baseRealtimeMs).coerceAtLeast(0L)
                    val actualElapsedMs = (actualStartOffsetMs + wallDeltaMs).coerceAtLeast(0L)
                    val elapsedMs = (
                        startOffsetMs +
                            wallDeltaMs +
                            guidedStageJumpDeltaMs.get()
                        ).coerceAtLeast(0L)

                    val isFirstActiveTick = previousSnapshot == null
                    val snapshot = FiveRitesEngine.evaluate(normConfig, elapsedMs)
                    val transition = FiveRitesEngine.detectTransition(previousSnapshot, snapshot, normConfig)
                    previousSnapshot = snapshot

                    if (BuildConfig.DEBUG &&
                        (transition.events.isNotEmpty() || transition.ttsCue != null || transition.followUpTtsCue != null)
                    ) {
                        Log.d(
                            "StillTimerService",
                            "FiveRites transition: stage=${snapshot.stage} rite=${snapshot.currentRite.number} " +
                                "rep=${snapshot.currentRep}/${snapshot.targetReps} restPrep=${snapshot.isRestPreparing} " +
                                "events=${transition.events} tts=${transition.ttsCue} followUp=${transition.followUpTtsCue}"
                        )
                    }

                    val guidedRemainingSec = ceil(
                        (snapshot.totalDurationMs - snapshot.elapsedMs).coerceAtLeast(0L) / 1000.0
                    ).toInt().coerceAtLeast(0)

                    _timerState.value = _timerState.value.copy(
                        isRunning = true,
                        isPaused = false,
                        isPreparing = false,
                        isOvertime = false,
                        timeLeftSeconds = guidedRemainingSec,
                        overtimeSeconds = 0,
                        fiveRitesSnapshot = snapshot,
                        guidedElapsedMs = snapshot.elapsedMs,
                        guidedActualElapsedMs = actualElapsedMs,
                        isGuidedCompleted = snapshot.isCompleted
                    )

                    if (snapshot.isCompleted) {
                        if (safeFollowUp > 0) {
                            updateNotification(getString(R.string.notification_meditating))
                            acquireWakeLock(safeFollowUp * 1000L + WAKELOCK_MARGIN_MS)
                            speakGuidedCueIfEnabled(
                                shouldPlaySound = shouldPlaySound,
                                volumePercent = gongVolume,
                                text = getString(R.string.tts_chained_meditation_start),
                                delayMs = computeTtsCueDelayMs(bellPlayedOnTick = shouldPlaySound)
                            )
                            currentChainedPlannedSeconds = safeFollowUp
                            _timerState.value = _timerState.value.copy(
                                isChainedMeditation = true,
                                isGuidedCompleted = true,
                                chainedMeditationPlannedSeconds = safeFollowUp,
                                timeLeftSeconds = safeFollowUp,
                                overtimeSeconds = 0,
                                isOvertime = false
                            )
                            runSilentMeditationLoop(
                                gongFreqHz = gongFreqHz,
                                intervalGongFreqHz = intervalGongFreqHz,
                                intervalMins = intervalMins,
                                targetMeditationSeconds = safeFollowUp,
                                elapsedOffset = 0,
                                gongVolume = gongVolume,
                                shouldPlaySound = shouldPlaySound,
                                shouldVibrate = shouldVibrate,
                                startGongCount = 1,
                                intervalGongCount = intervalGongCount,
                                endGongCount = endGongCount,
                                playStartGong = true,
                                isChained = true
                            )
                            return@launch
                        } else {
                            updateNotification(getString(R.string.notification_overtime))
                            val safeEndCount = endGongCount.coerceIn(1, 3)
                            if (shouldVibrate) {
                                triggerHapticGong(this@StillTimerService, repeatCount = safeEndCount)
                            }
                            if (shouldPlaySound) {
                                launchGongWithDucking(gongFreqHz, repeatCount = safeEndCount, volumePercent = gongVolume)
                            }
                            speakGuidedCueIfEnabled(
                                shouldPlaySound = shouldPlaySound,
                                volumePercent = gongVolume,
                                text = formatFiveRitesTtsCue(this@StillTimerService, FiveRitesTtsCue.SessionComplete),
                                delayMs = computeTtsCueDelayMs(bellPlayedOnTick = shouldPlaySound)
                            )
                            runGuidedOvertimeLoop()
                            return@launch
                        }
                    } else {
                        var bellPlayedOnTick = false
                        var bellVibrated = false
                        if (transition.shouldPlayStartBell) {
                            val safeStartCount = startGongCount.coerceIn(1, 3)
                            if (shouldPlaySound) {
                                launchGongWithDucking(gongFreqHz, repeatCount = safeStartCount, volumePercent = gongVolume)
                                bellPlayedOnTick = true
                            }
                            if (shouldVibrate) {
                                triggerHapticGong(this@StillTimerService, repeatCount = safeStartCount)
                                bellVibrated = true
                            }
                        } else if (transition.shouldPlayIntermediateBell) {
                            val safeIntervalCount = intervalGongCount.coerceIn(1, 3)
                            if (shouldPlaySound) {
                                launchGongWithDucking(intervalGongFreqHz, repeatCount = safeIntervalCount, volumePercent = gongVolume)
                                bellPlayedOnTick = true
                            }
                            if (shouldVibrate) {
                                triggerHapticGong(this@StillTimerService, repeatCount = safeIntervalCount)
                                bellVibrated = true
                            }
                        }

                        if (!bellVibrated && shouldVibrate) {
                            transition.suggestedHaptic?.let { cue ->
                                triggerGuidedHaptic(this@StillTimerService, cue)
                            }
                        }

                        val primaryCue: FiveRitesTtsCue?
                        val followUpCue: FiveRitesTtsCue?
                        if (isFirstActiveTick &&
                            announcedFirstRiteDuringPrep &&
                            transition.ttsCue is FiveRitesTtsCue.StartRite &&
                            transition.followUpTtsCue != null
                        ) {
                            primaryCue = transition.followUpTtsCue
                            followUpCue = null
                        } else {
                            primaryCue = transition.ttsCue
                            followUpCue = transition.followUpTtsCue
                        }

                        primaryCue?.let { cue ->
                            speakGuidedCueIfEnabled(
                                shouldPlaySound = shouldPlaySound,
                                volumePercent = gongVolume,
                                text = formatFiveRitesTtsCue(this@StillTimerService, cue),
                                delayMs = computeTtsCueDelayMs(bellPlayedOnTick = bellPlayedOnTick),
                                followUpText = followUpCue?.let { nextCue ->
                                    formatFiveRitesTtsCue(this@StillTimerService, nextCue)
                                }
                            )
                        }
                    }

                    delay(GUIDED_TICK_MS)
                }
            } finally {
                // Pulizia gestita da pauseTimer / stopTimer
            }
        }
    }

    private fun pauseTimer(): Job? {
        isTimerRunning = false
        isRunning = false
        isInPreparationPhase = false
        timerJob?.cancel()
        timerJob = null
        gongJob?.cancel()
        gongJob = null
        delayedTtsJob?.cancel()
        delayedTtsJob = null
        ttsCoach?.stop()
        duckingCoordinator.reset()
        val fadeJob = ambientPlayer.stop()
        cancelGongVibration(this)
        disableDoNotDisturb(this)
        releaseWakeLock()

        val snapshot = _timerState.value
        if (snapshot.sessionStartEpochMilli != null) {
            _timerState.value = snapshot.copy(
                isRunning = false,
                isPaused = true,
                isPreparing = false,
                prepLeftSeconds = 0
            )
        } else {
            resetState(currentSelectedSeconds, currentPracticeMode)
        }
        return fadeJob
    }

    private fun stopTimer(immediateAmbientStop: Boolean = false): Job? {
        isTimerRunning = false
        isRunning = false
        isInPreparationPhase = false
        isInChainedMeditationPhase = false
        currentChainedPlannedSeconds = 0
        currentGuidedTtsEnabled = false
        currentAlertPlaysSound = false
        activeFiveRitesConfig = null
        activeGuidedBaseRealtimeMs = 0L
        activeGuidedStartOffsetMs = 0L
        guidedStageJumpDeltaMs.set(0L)
        timerJob?.cancel()
        timerJob = null
        gongJob?.cancel()
        gongJob = null
        delayedTtsJob?.cancel()
        delayedTtsJob = null
        ttsCoach?.stop()
        duckingCoordinator.reset()
        val fadeJob = if (immediateAmbientStop) {
            ambientPlayer.stopImmediate()
            null
        } else {
            ambientPlayer.stop()
        }
        cancelGongVibration(this)
        disableDoNotDisturb(this)
        releaseWakeLock()
        resetState(currentSelectedSeconds, currentPracticeMode)
        return fadeJob
    }

    @Synchronized
    private fun acquireWakeLock(timeoutMs: Long) {
        if (!isTimerRunning) return // il service è già stato fermato: non creare lock orfani
        wakeLock?.let { if (it.isHeld) it.release() }
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Still::ServiceWakeLock").apply {
            acquire(timeoutMs)
        }
    }

    @Synchronized
    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) wakeLock?.release()
        wakeLock = null
    }

    @Synchronized
    private fun ensureServiceVolumeLease() {
        if (serviceVolumeLeaseId == SystemMediaVolumeGuard.NO_LEASE) {
            serviceVolumeLeaseId = SystemMediaVolumeGuard.acquire(this)
        }
    }

    @Synchronized
    private fun releaseServiceVolumeLease() {
        val lease = serviceVolumeLeaseId
        if (lease != SystemMediaVolumeGuard.NO_LEASE) {
            serviceVolumeLeaseId = SystemMediaVolumeGuard.NO_LEASE
            SystemMediaVolumeGuard.release(this, lease)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopAfterFadeJob?.cancel()
        stopAfterFadeJob = null
        if (!isStoppingForPause) {
            stopTimer(immediateAmbientStop = true)
        } else {
            ttsCoach?.stop()
            ambientPlayer.stopImmediate()
        }
        ttsCoach?.shutdown()
        ttsCoach = null
        releaseServiceVolumeLease()
        serviceJob.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
