package com.sanluca.still.wear

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.wear.tiles.TileService
import com.sanluca.still.core.cancelGongVibration
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

private class PendingAmbientTick {
    var hasPending: Boolean = false
    var isPreparing: Boolean = false
    var prepLeft: Int = 0
    var timeLeft: Int = 0
    var isOvertime: Boolean = false
    var overtimeSeconds: Int = 0
    var initialTime: Int = 300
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

    var selectedTimeInSeconds by mutableIntStateOf(
        if (initialRunning || initialPaused) initialSnapshot.initialTime else getSavedSelectedTime(context)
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
        } else if (selectedTimeInSeconds == -1) {
            0
        } else {
            selectedTimeInSeconds
        }
    )
    var isOvertime by mutableStateOf(if (initialRunning || initialPaused) initialSnapshot.isOvertime else false)
    var overtimeSeconds by mutableIntStateOf(if (initialRunning || initialPaused) initialSnapshot.overtimeSeconds else 0)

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

    val progress: Float
        get() = if (selectedTimeInSeconds > 0) {
            timeLeftInSeconds.toFloat() / selectedTimeInSeconds.toFloat()
        } else {
            1f
        }

    val isInitialState: Boolean
        get() = !isTimerRunning &&
            !isOvertime &&
            sessionStartTime == null &&
            (timeLeftInSeconds == selectedTimeInSeconds || (selectedTimeInSeconds == -1 && timeLeftInSeconds == 0))

    val showSettingsPage: Boolean
        get() = !isTimerRunning && !isOvertime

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
            if (isAmbient && !(snapshot.isOvertime && !isOvertime)) {
                // In Ambient Mode evita ricomposizioni Compose ogni 500 ms: applica su onUpdateAmbient / onExitAmbient
                pendingAmbientTick.isPreparing = snapshot.isPreparing
                pendingAmbientTick.prepLeft = snapshot.prepLeft
                pendingAmbientTick.timeLeft = snapshot.timeLeft
                pendingAmbientTick.isOvertime = snapshot.isOvertime
                pendingAmbientTick.overtimeSeconds = snapshot.overtimeSeconds
                pendingAmbientTick.initialTime = snapshot.initialTime
                pendingAmbientTick.hasPending = true
            } else {
                pendingAmbientTick.hasPending = false
                applyTickState(
                    tickIsPreparing = snapshot.isPreparing,
                    tickPrepLeft = snapshot.prepLeft,
                    tickTimeLeft = snapshot.timeLeft,
                    tickIsOvertime = snapshot.isOvertime,
                    tickOvertimeSec = snapshot.overtimeSeconds,
                    tickInitialTime = snapshot.initialTime
                )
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
            applyTickState(
                tickIsPreparing = pendingAmbientTick.isPreparing,
                tickPrepLeft = pendingAmbientTick.prepLeft,
                tickTimeLeft = pendingAmbientTick.timeLeft,
                tickIsOvertime = pendingAmbientTick.isOvertime,
                tickOvertimeSec = pendingAmbientTick.overtimeSeconds,
                tickInitialTime = pendingAmbientTick.initialTime
            )
        }
    }

    fun onResume() {
        if (StillTimerService.isServiceRunning) {
            val snap = StillTimerService.timerState.value
            isTimerRunning = true
            if (snap.isRunning) {
                applyTickState(
                    tickIsPreparing = snap.isPreparing,
                    tickPrepLeft = snap.prepLeft,
                    tickTimeLeft = snap.timeLeft,
                    tickIsOvertime = snap.isOvertime,
                    tickOvertimeSec = snap.overtimeSeconds,
                    tickInitialTime = snap.initialTime
                )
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
                if (sessionStartTime == null) {
                    val serviceIntent = Intent(context, StillTimerService::class.java).apply {
                        action = StillTimerService.ACTION_START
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
                    }
                    context.startForegroundService(serviceIntent)
                } else {
                    // Resume
                    val elapsedBeforePause = when {
                        selectedTimeInSeconds == -1 -> timeLeftInSeconds.coerceAtLeast(0)
                        isOvertime -> selectedTimeInSeconds.coerceAtLeast(0) + overtimeSeconds.coerceAtLeast(0)
                        else -> (selectedTimeInSeconds - timeLeftInSeconds).coerceAtLeast(0)
                    }
                    val serviceIntent = Intent(context, StillTimerService::class.java).apply {
                        action = StillTimerService.ACTION_START
                        putExtra(StillTimerService.EXTRA_FREQ, gongFreqHz)
                        putExtra(StillTimerService.EXTRA_TIME, timeLeftInSeconds)
                        putExtra(StillTimerService.EXTRA_INITIAL_TIME, selectedTimeInSeconds)
                        putExtra(StillTimerService.EXTRA_PREP, -1) // -1 tells the service it's a resume so no start gong
                        putExtra(StillTimerService.EXTRA_ALERT_MODE, alertMode)
                        putExtra(StillTimerService.EXTRA_VOLUME, gongVolumePercent)
                        putExtra(StillTimerService.EXTRA_IS_OVERTIME, isOvertime)
                        putExtra(StillTimerService.EXTRA_OVERTIME_SECONDS, overtimeSeconds)
                        putExtra(StillTimerService.EXTRA_INTERVAL_MINS, intervalMins)
                        putExtra(StillTimerService.EXTRA_START_COUNT, startGongCount)
                        putExtra(StillTimerService.EXTRA_INTERVAL_COUNT, intervalGongCount)
                        putExtra(StillTimerService.EXTRA_END_COUNT, endGongCount)
                        putExtra(StillTimerService.EXTRA_ELAPSED_OFFSET, elapsedBeforePause)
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

    fun updateTimeSelection(newTime: Int) {
        selectedTimeInSeconds = newTime
        timeLeftInSeconds = if (newTime == -1) 0 else newTime
        saveSelectedTime(context, newTime)
        try {
            TileService.getUpdater(context.applicationContext).requestUpdate(StillTileService::class.java)
        } catch (_: Exception) {
        }
    }

    fun updateAlertMode(modeValue: Int) {
        alertMode = modeValue
        saveAlertMode(context, modeValue)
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
    }

    fun updateIntervalMins(newMins: Int) {
        val clamped = newMins.coerceIn(0, 999)
        intervalMins = clamped
        saveIntervalMins(context, clamped)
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
        StillTimerService.clearPausedSnapshot(selectedTimeInSeconds)
        pendingAmbientTick.hasPending = false

        isTimerRunning = false
        isOvertime = false
        overtimeSeconds = 0
        timeLeftInSeconds = if (selectedTimeInSeconds == -1) 0 else selectedTimeInSeconds
        sessionStartTime = null
    }

    fun saveAndFinishSession(includeExtra: Boolean) {
        val plannedSec = if (selectedTimeInSeconds > 0) {
            if (isOvertime) selectedTimeInSeconds else (selectedTimeInSeconds - timeLeftInSeconds)
        } else {
            timeLeftInSeconds
        }
        val totalSec = if (includeExtra && isOvertime) (plannedSec + overtimeSeconds) else plannedSec
        val end = Instant.now()
        val start = end.minusSeconds(totalSec.toLong())

        if (totalSec >= 10) {
            val hrSummary = StillTimerService.getHeartRateSummary()
            sendSessionToPhone(
                context = context,
                durationSec = totalSec,
                startInstant = start,
                endInstant = end,
                startBpm = hrSummary.startBpm,
                endBpm = hrSummary.endBpm,
                avgBpm = hrSummary.avgBpm
            )
            Toast.makeText(
                context,
                context.getString(R.string.toast_sync_success),
                Toast.LENGTH_SHORT
            ).show()
        }

        resetTimerState()
    }

    private fun applyTickState(
        tickIsPreparing: Boolean,
        tickPrepLeft: Int,
        tickTimeLeft: Int,
        tickIsOvertime: Boolean,
        tickOvertimeSec: Int,
        tickInitialTime: Int
    ) {
        isPreparing = tickIsPreparing
        prepTimeLeftSeconds = tickPrepLeft
        timeLeftInSeconds = tickTimeLeft
        isOvertime = tickIsOvertime
        overtimeSeconds = tickOvertimeSec
        selectedTimeInSeconds = tickInitialTime

        if (sessionStartTime == null && !tickIsPreparing && isTimerRunning) {
            sessionStartTime = Instant.now()
        }
    }
}

@Composable
internal fun rememberWearScreenStateHolder(context: Context): WearScreenStateHolder =
    remember(context) { WearScreenStateHolder(context) }
