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

fun formatTime(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}
