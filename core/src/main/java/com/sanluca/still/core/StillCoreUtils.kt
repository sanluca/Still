package com.sanluca.still.core

import java.util.Locale

const val ALERT_MODE_BOTH = 0
const val ALERT_MODE_SOUND = 1
const val ALERT_MODE_VIBRATION = 2

enum class PracticeMode(val id: String) {
    MEDITATION("meditation"),
    BREATHING("breathing"),
    FIVE_RITES("five_rites");

    val isGuided: Boolean
        get() = this != MEDITATION

    companion object {
        fun fromId(raw: String?): PracticeMode {
            val normalized = raw?.trim()?.lowercase(Locale.US) ?: return MEDITATION
            return when (normalized) {
                MEDITATION.id -> MEDITATION
                BREATHING.id -> BREATHING
                FIVE_RITES.id, "movement", "rites" -> FIVE_RITES
                else -> MEDITATION
            }
        }
    }
}

const val WEAR_MEDITATION_COMPLETED_PATH = "/meditation_completed"
const val WEAR_KEY_DURATION_SEC = "duration_sec"
const val WEAR_KEY_START_EPOCH_SEC = "start_epoch_sec"
const val WEAR_KEY_END_EPOCH_SEC = "end_epoch_sec"
const val WEAR_KEY_START_BPM = "start_bpm"
const val WEAR_KEY_END_BPM = "end_bpm"
const val WEAR_KEY_AVG_BPM = "avg_bpm"
const val WEAR_KEY_PRACTICE_TYPE = "practice_type"
const val WEAR_KEY_RAW = "raw"
const val WEAR_KEY_TIMESTAMP = "timestamp"
const val WEAR_VALID_BPM_MIN = 30
const val WEAR_VALID_BPM_MAX = 220
const val MIN_SAVE_SESSION_SECONDS = 10

data class SessionSegment(
    val practiceMode: PracticeMode,
    val durationSec: Int,
    val startEpochSec: Long,
    val endEpochSec: Long
)

/**
 * Divide una sessione concatenata `5 Riti + Meditazione` in 2 segmenti contigui non sovrapposti
 * (`FIVE_RITES` su `[start, split]` e `MEDITATION` su `[split, end]`), includendo solo i segmenti
 * che raggiungono `minDurationSec` (default 10s).
 * Per qualsiasi altra pratica o sessione non concatenata restituisce un singolo segmento invariato.
 */
fun splitChainedSessionSegments(
    practiceMode: PracticeMode,
    isChainedMeditation: Boolean,
    totalDurationSec: Int,
    guidedActualElapsedMs: Long,
    meditationElapsedSec: Int,
    endEpochSec: Long,
    minDurationSec: Int = MIN_SAVE_SESSION_SECONDS
): List<SessionSegment> {
    if (endEpochSec <= 0L) return emptyList()
    val safeMinSec = minDurationSec.coerceAtLeast(1)

    if (practiceMode == PracticeMode.FIVE_RITES && isChainedMeditation) {
        val ritesSec = (guidedActualElapsedMs / 1000L).toInt().coerceAtLeast(0)
        val medSec = meditationElapsedSec.coerceAtLeast(0)
        val splitEpochSec = (endEpochSec - medSec.toLong()).coerceAtLeast(0L)
        val ritesStartEpochSec = (splitEpochSec - ritesSec.toLong()).coerceAtLeast(0L)

        val segments = ArrayList<SessionSegment>(2)
        if (ritesSec >= safeMinSec && splitEpochSec > ritesStartEpochSec) {
            segments.add(
                SessionSegment(
                    practiceMode = PracticeMode.FIVE_RITES,
                    durationSec = ritesSec,
                    startEpochSec = ritesStartEpochSec,
                    endEpochSec = splitEpochSec
                )
            )
        }
        if (medSec >= safeMinSec && endEpochSec > splitEpochSec) {
            segments.add(
                SessionSegment(
                    practiceMode = PracticeMode.MEDITATION,
                    durationSec = medSec,
                    startEpochSec = splitEpochSec,
                    endEpochSec = endEpochSec
                )
            )
        }
        return segments
    }

    val safeTotal = totalDurationSec.coerceAtLeast(0)
    if (safeTotal < safeMinSec) return emptyList()
    val startEpochSec = (endEpochSec - safeTotal.toLong()).coerceAtLeast(0L)
    if (endEpochSec <= startEpochSec) return emptyList()
    return listOf(
        SessionSegment(
            practiceMode = practiceMode,
            durationSec = safeTotal,
            startEpochSec = startEpochSec,
            endEpochSec = endEpochSec
        )
    )
}

fun formatTime(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}
