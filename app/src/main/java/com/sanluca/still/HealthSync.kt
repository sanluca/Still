package com.sanluca.still

import android.content.Context
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

private val pendingSyncMutex = Mutex()

internal fun isValidCompletedSessionPayload(
    durationSec: Int,
    startEpochSec: Long,
    endEpochSec: Long
): Boolean = durationSec > 0 && startEpochSec > 0L && endEpochSec > startEpochSec

internal fun partitionPendingSessionsForHealthSync(
    pending: List<PendingSessionEntry>
): Pair<List<PendingSessionEntry>, List<String>> {
    val valid = mutableListOf<PendingSessionEntry>()
    val invalidRaws = mutableListOf<String>()
    for (session in pending) {
        if (session.startEpochSec > 0L && session.endEpochSec > session.startEpochSec) {
            valid.add(session)
        } else {
            invalidRaws.add(session.rawString)
        }
    }
    return valid to invalidRaws
}

internal suspend fun syncPendingSessionsToHealthConnect(context: Context, healthConnectManager: HealthConnectManager) {
    pendingSyncMutex.withLock {
        // La coda va letta DENTRO il lock: una seconda chiamata la trova già svuotata
        val pending = getPendingWatchSessions(context)
        if (pending.isEmpty()) return@withLock

        val (validPending, invalidRaws) = partitionPendingSessionsForHealthSync(pending)
        val rawsToClear = invalidRaws.toMutableList()

        if (validPending.isNotEmpty() && healthConnectManager.hasAllPermissions()) {
            for (session in validPending) {
                val start = Instant.ofEpochSecond(session.startEpochSec)
                val end = Instant.ofEpochSecond(session.endEpochSec)
                val saved = healthConnectManager.saveMeditationSession(start, end, session.practiceMode)
                if (saved) {
                    rawsToClear.add(session.rawString)
                }
            }
        }
        if (rawsToClear.isNotEmpty()) {
            clearPendingWatchSessions(context, rawsToClear)
        }
    }
}

internal suspend fun resyncHistoryToHealthConnect(context: Context, healthConnectManager: HealthConnectManager): Boolean {
    return pendingSyncMutex.withLock {
        if (!healthConnectManager.hasAllPermissions()) return@withLock false
        val history = getLocalSessionHistory(context)
        var allSaved = true
        val syncedKeys = mutableSetOf<Pair<Long, Long>>()
        for (session in history) {
            if (session.endEpochSec <= session.startEpochSec) continue
            val start = Instant.ofEpochSecond(session.startEpochSec)
            val end = Instant.ofEpochSecond(session.endEpochSec)
            // Cancella+reinserisce: evita duplicati anche per i record vecchi senza clientRecordId
            healthConnectManager.deleteMeditationSession(start, end)
            val saved = healthConnectManager.saveMeditationSession(start, end, session.practiceMode)
            if (saved) {
                syncedKeys.add(session.startEpochSec to session.endEpochSec)
            } else {
                allSaved = false
            }
        }
        val rawsToClear = getPendingWatchSessions(context)
            .filter {
                it.endEpochSec <= it.startEpochSec ||
                    (allSaved && (it.startEpochSec to it.endEpochSec) in syncedKeys)
            }
            .map { it.rawString }
        if (rawsToClear.isNotEmpty()) {
            clearPendingWatchSessions(context, rawsToClear)
        }
        allSaved
    }
}
