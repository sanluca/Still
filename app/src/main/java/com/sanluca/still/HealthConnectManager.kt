package com.sanluca.still

import android.content.Context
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

    // Registra una sessione Mindfulness su Google Salute (Health Connect) con registrazione ATTIVA
    suspend fun saveMeditationSession(
        startTime: Instant,
        endTime: Instant,
        practiceMode: PracticeMode = PracticeMode.MEDITATION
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
            val record = MindfulnessSessionRecord(
                startTime = startTime,
                startZoneOffset = ZoneOffset.systemDefault().rules.getOffset(startTime),
                endTime = endTime,
                endZoneOffset = ZoneOffset.systemDefault().rules.getOffset(endTime),
                metadata = Metadata.activelyRecorded(
                    device = Device(type = Device.TYPE_PHONE),
                    clientRecordId = "still-${startTime.epochSecond}-${endTime.epochSecond}"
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

    // Cancella una sessione specifica da Google Salute in base all'intervallo temporale
    suspend fun deleteMeditationSession(startTime: Instant, endTime: Instant): Boolean {
        return isMindfulnessFeatureAvailable() && try {
            healthConnectClient.deleteRecords(
                recordType = MindfulnessSessionRecord::class,
                timeRangeFilter = TimeRangeFilter.between(
                    startTime.minusSeconds(2),
                    endTime.plusSeconds(2)
                )
            )
            true
        } catch (_: Exception) {
            false
        }
    }
}