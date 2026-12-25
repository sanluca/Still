package com.sanluca.still

import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.WEAR_KEY_AVG_BPM
import com.sanluca.still.core.WEAR_KEY_DURATION_SEC
import com.sanluca.still.core.WEAR_KEY_END_BPM
import com.sanluca.still.core.WEAR_KEY_END_EPOCH_SEC
import com.sanluca.still.core.WEAR_KEY_PRACTICE_TYPE
import com.sanluca.still.core.WEAR_KEY_RAW
import com.sanluca.still.core.WEAR_KEY_START_BPM
import com.sanluca.still.core.WEAR_KEY_START_EPOCH_SEC
import com.sanluca.still.core.WEAR_MEDITATION_COMPLETED_PATH
import com.sanluca.still.core.WEAR_VALID_BPM_MAX
import com.sanluca.still.core.WEAR_VALID_BPM_MIN
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.util.concurrent.TimeUnit

class WearListenerService : WearableListenerService() {

    companion object {
        // Mutex condiviso a livello di processo: il sistema può istanziare più volte il service
        private val sessionMutex = Mutex()
    }

    // Ricezione affidabile offline / background tramite DataClient
    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val validBpmRange = WEAR_VALID_BPM_MIN..WEAR_VALID_BPM_MAX
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED) {
                val uri = event.dataItem.uri
                val path = uri.path ?: ""
                if (path.startsWith(WEAR_MEDITATION_COMPLETED_PATH)) {
                    val dataMap = try {
                        DataMapItem.fromDataItem(event.dataItem).dataMap
                    } catch (_: Exception) {
                        continue
                    }
                    val durationSec = dataMap.getInt(WEAR_KEY_DURATION_SEC, 0)
                    val startEpochSec = dataMap.getLong(WEAR_KEY_START_EPOCH_SEC, 0L)
                    val endEpochSec = dataMap.getLong(WEAR_KEY_END_EPOCH_SEC, 0L)
                    val mapStartBpm = dataMap.getInt(WEAR_KEY_START_BPM, 0).takeIf { it in validBpmRange }
                    val mapEndBpm = dataMap.getInt(WEAR_KEY_END_BPM, 0).takeIf { it in validBpmRange }
                    val mapAvgBpm = dataMap.getInt(WEAR_KEY_AVG_BPM, 0).takeIf { it in validBpmRange }
                    val rawParts = dataMap.getString(WEAR_KEY_RAW)?.split("|").orEmpty()
                    val startBpm = mapStartBpm ?: rawParts.getOrNull(3)?.toIntOrNull()?.takeIf { it in validBpmRange }
                    val endBpm = mapEndBpm ?: rawParts.getOrNull(4)?.toIntOrNull()?.takeIf { it in validBpmRange }
                    val avgBpm = mapAvgBpm ?: rawParts.getOrNull(5)?.toIntOrNull()?.takeIf { it in validBpmRange }
                    val practiceMode = PracticeMode.fromId(
                        dataMap.getString(WEAR_KEY_PRACTICE_TYPE) ?: rawParts.getOrNull(6)
                    )

                    if (isValidCompletedSessionPayload(durationSec, startEpochSec, endEpochSec)) {
                        processCompletedSession(
                            durationSec,
                            startEpochSec,
                            endEpochSec,
                            uri,
                            startBpm,
                            endBpm,
                            avgBpm,
                            practiceMode
                        )
                    } else if (rawParts.size >= 3) {
                        val d = rawParts[0].toIntOrNull() ?: 0
                        val s = rawParts[1].toLongOrNull() ?: 0L
                        val e = rawParts[2].toLongOrNull() ?: 0L
                        if (isValidCompletedSessionPayload(d, s, e)) {
                            processCompletedSession(d, s, e, uri, startBpm, endBpm, avgBpm, practiceMode)
                        }
                    }
                }
            }
        }
    }

    private fun processCompletedSession(
        durationSec: Int,
        startEpochSec: Long,
        endEpochSec: Long,
        dataItemUri: Uri? = null,
        startBpm: Int? = null,
        endBpm: Int? = null,
        avgBpm: Int? = null,
        practiceMode: PracticeMode = PracticeMode.MEDITATION
    ) {
        val startInstant = Instant.ofEpochSecond(startEpochSec)
        val endInstant = Instant.ofEpochSecond(endEpochSec)

        runBlocking(Dispatchers.IO) {
            try {
                sessionMutex.withLock {
                    // Leggiamo lo storico locale per de-duplicare
                    val history = getLocalSessionHistory(applicationContext)

                    // Controlliamo in modo atomico se esiste già una sessione con gli stessi timestamp di inizio e fine
                    val alreadyExists = history.any {
                        it.startEpochSec == startEpochSec && it.endEpochSec == endEpochSec
                    }

                    if (!alreadyExists) {
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "WearListenerService",
                                "Received watch session mode=${practiceMode.id} source=watch [$startEpochSec..$endEpochSec] (${durationSec}s)"
                            )
                        }
                        // 1. Aggiungiamo la sessione allo storico interno dell'app (inclusi eventuali BPM dall'orologio)
                        addSessionToLocalHistory(
                            applicationContext,
                            durationSec,
                            startInstant,
                            endInstant,
                            startBpm = startBpm,
                            endBpm = endBpm,
                            avgBpm = avgBpm,
                            practiceMode = practiceMode,
                            source = SessionSource.WATCH
                        )

                        // 2. Accodiamo sempre per Health Connect: si sincronizzerà appena Google Salute viene collegato
                        savePendingWatchSession(
                            applicationContext,
                            durationSec,
                            startInstant,
                            endInstant,
                            practiceMode = practiceMode,
                            source = SessionSource.WATCH
                        )
                    }
                }

                // Puliamo il DataItem elaborato dal Data Layer per evitare accumulo
                if (dataItemUri != null) {
                    try {
                        Tasks.await(
                            Wearable.getDataClient(applicationContext).deleteDataItems(dataItemUri),
                            5,
                            TimeUnit.SECONDS
                        )
                    } catch (_: Exception) {
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}