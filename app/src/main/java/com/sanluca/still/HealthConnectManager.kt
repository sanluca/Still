package com.sanluca.still

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.feature.ExperimentalMindfulnessSessionApi
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.MindfulnessSessionRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.time.TimeRangeFilter
import com.sanluca.still.core.PracticeMode
import java.time.Instant
import java.time.ZoneOffset
import kotlin.coroutines.cancellation.CancellationException

internal enum class HealthConnectAvailability {
    AVAILABLE,
    UPDATE_REQUIRED,
    MINDFULNESS_UNSUPPORTED,
    UNSUPPORTED
}

internal fun resolveHealthConnectAvailability(
    sdkStatus: Int,
    mindfulnessFeatureStatus: Int
): HealthConnectAvailability = when (sdkStatus) {
    HealthConnectClient.SDK_AVAILABLE -> {
        if (mindfulnessFeatureStatus == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE) {
            HealthConnectAvailability.AVAILABLE
        } else {
            HealthConnectAvailability.MINDFULNESS_UNSUPPORTED
        }
    }
    HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
        HealthConnectAvailability.UPDATE_REQUIRED
    }
    else -> HealthConnectAvailability.UNSUPPORTED
}

@OptIn(ExperimentalMindfulnessSessionApi::class)
internal fun mindfulnessSessionTypeFor(practiceMode: PracticeMode): Int = when (practiceMode) {
    PracticeMode.MEDITATION -> MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_MEDITATION
    PracticeMode.BREATHING -> MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_BREATHING
    PracticeMode.FIVE_RITES -> MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_MOVEMENT
}

internal fun resolveHealthConnectDevice(
    source: SessionSource?,
    phoneManufacturer: String? = Build.MANUFACTURER,
    phoneModel: String? = Build.MODEL
): Device = when (source) {
    SessionSource.WATCH -> Device(type = Device.TYPE_WATCH)
    SessionSource.PHONE, null -> Device(
        type = Device.TYPE_PHONE,
        manufacturer = phoneManufacturer?.takeIf { it.isNotBlank() },
        model = phoneModel?.takeIf { it.isNotBlank() }
    )
}

/** `clientRecordId` deterministico dei record Mindfulness scritti da Still (idempotenza + eliminazione mirata). */
internal fun healthClientRecordIdFor(startEpochSec: Long, endEpochSec: Long): String =
    "still-$startEpochSec-$endEpochSec"

/**
 * Stabilisce se in `deleteMeditationSession` è sicuro consentire il fallback su `TimeRangeFilter`
 * qualora la cancellazione per `clientRecordId` fallisca:
 * - Solo i record solitari di Meditazione pre-2.0.0 possono essere privi di `clientRecordId`
 *   (Respirazione, 5 Riti, `source` e `groupId` sono stati introdotti in 5.0–5.2 e hanno sempre `clientRecordId`).
 * - Disabilita inoltre il fallback se nello storico esiste un qualsiasi altro segmento contiguo
 *   (`other.endEpochSec == session.startEpochSec || other.startEpochSec == session.endEpochSec`),
 *   azzerando qualsiasi rischio su sessioni concatenate.
 */
internal fun shouldAllowLegacyTimeRangeDeleteFallback(
    session: SessionLogEntry,
    allSessions: List<SessionLogEntry>
): Boolean {
    if (session.practiceMode != PracticeMode.MEDITATION) return false
    if (session.source != null || !session.groupId.isNullOrBlank()) return false
    val hasAdjacent = allSessions.any { other ->
        other.rawString != session.rawString &&
            (other.endEpochSec == session.startEpochSec || other.startEpochSec == session.endEpochSec)
    }
    return !hasAdjacent
}

@OptIn(ExperimentalMindfulnessSessionApi::class)
internal class HealthConnectManager(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val healthConnectClient by lazy { HealthConnectClient.getOrCreate(appContext) }

    // Richiediamo ESCLUSIVAMENTE il permesso di SCRITTURA per le sessioni Mindfulness
    val permissions = setOf(
        HealthPermission.getWritePermission(MindfulnessSessionRecord::class)
    )

    // Ottiene lo stato dettagliato dell'SDK di Health Connect sul dispositivo
    fun getHealthConnectStatus(): Int {
        return HealthConnectClient.getSdkStatus(appContext)
    }

    // Verifica la disponibilità completa di Health Connect e della feature MindfulnessSessionRecord
    fun getMindfulnessAvailability(): HealthConnectAvailability {
        val sdkStatus = getHealthConnectStatus()
        val featureStatus = if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
            try {
                healthConnectClient.features.getFeatureStatus(
                    HealthConnectFeatures.FEATURE_MINDFULNESS_SESSION
                )
            } catch (_: Exception) {
                HealthConnectFeatures.FEATURE_STATUS_UNAVAILABLE
            }
        } else {
            HealthConnectFeatures.FEATURE_STATUS_UNAVAILABLE
        }
        return resolveHealthConnectAvailability(sdkStatus, featureStatus)
    }

    fun isMindfulnessFeatureAvailable(): Boolean {
        return getMindfulnessAvailability() == HealthConnectAvailability.AVAILABLE
    }

    // Verifica se l'utente ha già concesso il permesso di scrittura per la meditazione
    suspend fun hasAllPermissions(): Boolean {
        return isMindfulnessFeatureAvailable() && try {
            val granted = healthConnectClient.permissionController.getGrantedPermissions()
            granted.containsAll(permissions)
        } catch (_: Exception) {
            false
        }
    }

    // Registra una sessione Mindfulness su Connessione Salute (Health Connect) con registrazione ATTIVA
    suspend fun saveMeditationSession(
        startTime: Instant,
        endTime: Instant,
        practiceMode: PracticeMode = PracticeMode.MEDITATION,
        source: SessionSource? = null,
        clientRecordVersion: Long = 0L
    ): Boolean {
        if (!endTime.isAfter(startTime)) return false
        return isMindfulnessFeatureAvailable() && try {
            val title = when (practiceMode) {
                PracticeMode.MEDITATION -> "Still"
                PracticeMode.BREATHING -> appContext.getString(R.string.health_session_title_breathing)
                PracticeMode.FIVE_RITES -> appContext.getString(R.string.health_session_title_five_rites)
            }
            val notes = when (practiceMode) {
                PracticeMode.MEDITATION -> appContext.getString(R.string.health_session_notes)
                PracticeMode.BREATHING -> appContext.getString(R.string.health_session_notes_breathing)
                PracticeMode.FIVE_RITES -> appContext.getString(R.string.health_session_notes_five_rites)
            }
            val device = resolveHealthConnectDevice(source)
            if (BuildConfig.DEBUG) {
                Log.d(
                    "HealthConnectManager",
                    "Inserting HC record mode=${practiceMode.id} source=${source?.id ?: "legacy"} deviceType=${device.type}"
                )
            }
            val record = MindfulnessSessionRecord(
                startTime = startTime,
                startZoneOffset = ZoneOffset.systemDefault().rules.getOffset(startTime),
                endTime = endTime,
                endZoneOffset = ZoneOffset.systemDefault().rules.getOffset(endTime),
                metadata = Metadata.activelyRecorded(
                    device = device,
                    clientRecordId = healthClientRecordIdFor(startTime.epochSecond, endTime.epochSecond),
                    clientRecordVersion = clientRecordVersion
                ),
                mindfulnessSessionType = mindfulnessSessionTypeFor(practiceMode),
                title = title,
                notes = notes
            )
            healthConnectClient.insertRecords(listOf(record))
            true
        } catch (_: Exception) {
            false
        }
    }

    // Cancella SOLO il record con `clientRecordId` deterministico `still-<start>-<end>`: non può mai
    // toccare un segmento contiguo. Per KDoc di `deleteRecords`, un identificatore inesistente può
    // sollevare un errore IPC: in tal caso ritorna false (nessun record da cancellare / errore).
    suspend fun deleteMeditationSessionByClientRecordId(startTime: Instant, endTime: Instant): Boolean {
        if (!endTime.isAfter(startTime)) return false
        return isMindfulnessFeatureAvailable() && deleteByClientRecordIdUnchecked(startTime, endTime)
    }

    private suspend fun deleteByClientRecordIdUnchecked(startTime: Instant, endTime: Instant): Boolean = try {
        healthConnectClient.deleteRecords(
            recordType = MindfulnessSessionRecord::class,
            recordIdsList = emptyList(),
            clientRecordIdsList = listOf(
                healthClientRecordIdFor(startTime.epochSecond, endTime.epochSecond)
            )
        )
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    // Cancella una sessione da Connessione Salute: prima per `clientRecordId` (sicuro per i segmenti
    // concatenati); solo se l'identificatore non esiste (es. record legacy pre-2.0.0) e `allowTimeRangeFallback`
    // è true, ripiega su `TimeRangeFilter.between(startTime, endTime)` (`[startTime, endTime)`, fine esclusa).
    suspend fun deleteMeditationSession(
        startTime: Instant,
        endTime: Instant,
        allowTimeRangeFallback: Boolean = true
    ): Boolean {
        if (!endTime.isAfter(startTime)) return false
        if (!isMindfulnessFeatureAvailable()) return false
        if (deleteByClientRecordIdUnchecked(startTime, endTime)) return true
        if (!allowTimeRangeFallback) return false
        return try {
            healthConnectClient.deleteRecords(
                recordType = MindfulnessSessionRecord::class,
                timeRangeFilter = TimeRangeFilter.between(startTime, endTime)
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
}