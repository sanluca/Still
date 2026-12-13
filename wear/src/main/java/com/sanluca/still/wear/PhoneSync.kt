package com.sanluca.still.wear

import android.content.Context
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.sanluca.still.core.WEAR_KEY_AVG_BPM
import com.sanluca.still.core.WEAR_KEY_DURATION_SEC
import com.sanluca.still.core.WEAR_KEY_END_BPM
import com.sanluca.still.core.WEAR_KEY_END_EPOCH_SEC
import com.sanluca.still.core.WEAR_KEY_RAW
import com.sanluca.still.core.WEAR_KEY_START_BPM
import com.sanluca.still.core.WEAR_KEY_START_EPOCH_SEC
import com.sanluca.still.core.WEAR_KEY_TIMESTAMP
import com.sanluca.still.core.WEAR_MEDITATION_COMPLETED_PATH
import com.sanluca.still.core.WEAR_VALID_BPM_MAX
import com.sanluca.still.core.WEAR_VALID_BPM_MIN
import java.time.Instant

private const val KEY_PENDING_SESSIONS = "pending_watch_sessions"
private val watchSyncLock = Any()

private fun savePendingSessionOnWatch(context: Context, raw: String) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    synchronized(watchSyncLock) {
        val existingList = prefs.getStringSet(KEY_PENDING_SESSIONS, emptySet())?.toMutableList() ?: mutableListOf()
        if (!existingList.contains(raw)) {
            existingList.add(raw)
            if (existingList.size > 20) {
                existingList.sortBy { entry ->
                    entry.split("|").getOrNull(1)?.toLongOrNull() ?: 0L
                }
                while (existingList.size > 20) {
                    existingList.removeAt(0)
                }
            }
            prefs.edit().putStringSet(KEY_PENDING_SESSIONS, existingList.toSet()).apply()
        }
    }
}

private fun removePendingSessionOnWatch(context: Context, raw: String) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    synchronized(watchSyncLock) {
        val existingSet = prefs.getStringSet(KEY_PENDING_SESSIONS, emptySet()) ?: emptySet()
        if (existingSet.contains(raw)) {
            val updatedSet = existingSet.toMutableSet()
            updatedSet.remove(raw)
            if (updatedSet.isEmpty()) {
                prefs.edit().remove(KEY_PENDING_SESSIONS).apply()
            } else {
                prefs.edit().putStringSet(KEY_PENDING_SESSIONS, updatedSet).apply()
            }
        }
    }
}

private fun enqueueSessionDataItem(
    dataClient: DataClient,
    appContext: Context,
    raw: String,
    durationSec: Int,
    startEpochSec: Long,
    endEpochSec: Long,
    startBpm: Int?,
    endBpm: Int?,
    avgBpm: Int?
) {
    val putDataMapReq = PutDataMapRequest.create("$WEAR_MEDITATION_COMPLETED_PATH/$startEpochSec").apply {
        dataMap.putInt(WEAR_KEY_DURATION_SEC, durationSec)
        dataMap.putLong(WEAR_KEY_START_EPOCH_SEC, startEpochSec)
        dataMap.putLong(WEAR_KEY_END_EPOCH_SEC, endEpochSec)
        if (startBpm != null) dataMap.putInt(WEAR_KEY_START_BPM, startBpm)
        if (endBpm != null) dataMap.putInt(WEAR_KEY_END_BPM, endBpm)
        if (avgBpm != null) dataMap.putInt(WEAR_KEY_AVG_BPM, avgBpm)
        dataMap.putString(WEAR_KEY_RAW, raw)
        dataMap.putLong(WEAR_KEY_TIMESTAMP, System.currentTimeMillis())
    }
    val putDataReq = putDataMapReq.asPutDataRequest().setUrgent()
    dataClient.putDataItem(putDataReq).addOnSuccessListener {
        removePendingSessionOnWatch(appContext, raw)
    }
}

internal fun flushPendingSessionsToPhone(context: Context) {
    val appContext = context.applicationContext ?: context
    try {
        val pendingSnapshot = synchronized(watchSyncLock) {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            (prefs.getStringSet(KEY_PENDING_SESSIONS, emptySet()) ?: emptySet()).toList()
        }
        if (pendingSnapshot.isNotEmpty()) {
            val validBpmRange = WEAR_VALID_BPM_MIN..WEAR_VALID_BPM_MAX
            val dataClient = Wearable.getDataClient(appContext)
            for (raw in pendingSnapshot) {
                val parts = raw.split("|")
                val durationSec = parts.getOrNull(0)?.toIntOrNull() ?: 0
                val startEpochSec = parts.getOrNull(1)?.toLongOrNull() ?: 0L
                val endEpochSec = parts.getOrNull(2)?.toLongOrNull() ?: 0L
                val startBpm = parts.getOrNull(3)?.toIntOrNull()?.takeIf { it in validBpmRange }
                val endBpm = parts.getOrNull(4)?.toIntOrNull()?.takeIf { it in validBpmRange }
                val avgBpm = parts.getOrNull(5)?.toIntOrNull()?.takeIf { it in validBpmRange }
                if (parts.size >= 3 && durationSec > 0 && startEpochSec > 0 && endEpochSec > 0) {
                    enqueueSessionDataItem(
                        dataClient = dataClient,
                        appContext = appContext,
                        raw = raw,
                        durationSec = durationSec,
                        startEpochSec = startEpochSec,
                        endEpochSec = endEpochSec,
                        startBpm = startBpm,
                        endBpm = endBpm,
                        avgBpm = avgBpm
                    )
                } else {
                    removePendingSessionOnWatch(appContext, raw)
                }
            }
        }
    } catch (_: Exception) {
    }
}

internal fun sendSessionToPhone(
    context: Context,
    durationSec: Int,
    startInstant: Instant,
    endInstant: Instant,
    startBpm: Int? = null,
    endBpm: Int? = null,
    avgBpm: Int? = null
) {
    val appContext = context.applicationContext ?: context
    val validBpmRange = WEAR_VALID_BPM_MIN..WEAR_VALID_BPM_MAX
    val startEpochSec = startInstant.epochSecond
    val endEpochSec = endInstant.epochSecond
    val validStartBpm = startBpm?.takeIf { it in validBpmRange }
    val validEndBpm = endBpm?.takeIf { it in validBpmRange }
    val validAvgBpm = avgBpm?.takeIf { it in validBpmRange }
    val hasHr = validStartBpm != null || validEndBpm != null || validAvgBpm != null
    val raw = if (hasHr) {
        "$durationSec|$startEpochSec|$endEpochSec|${validStartBpm ?: 0}|${validEndBpm ?: 0}|${validAvgBpm ?: 0}"
    } else {
        "$durationSec|$startEpochSec|$endEpochSec"
    }

    savePendingSessionOnWatch(appContext, raw)

    try {
        // Invio affidabile offline/background con DataClient: Play Services accoda e sincronizza
        // automaticamente appena il telefono torna raggiungibile.
        enqueueSessionDataItem(
            dataClient = Wearable.getDataClient(appContext),
            appContext = appContext,
            raw = raw,
            durationSec = durationSec,
            startEpochSec = startEpochSec,
            endEpochSec = endEpochSec,
            startBpm = validStartBpm,
            endBpm = validEndBpm,
            avgBpm = validAvgBpm
        )
    } catch (_: Exception) {
    }
}
