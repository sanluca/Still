package com.sanluca.still.wear

import android.content.Context
import android.content.pm.PackageManager
import com.sanluca.still.core.ALERT_MODE_BOTH
import com.sanluca.still.core.ALERT_MODE_VIBRATION
import com.sanluca.still.core.BREATHING_DEFAULT_DURATION_SEC
import com.sanluca.still.core.BellSound
import com.sanluca.still.core.BreathingConfig
import com.sanluca.still.core.BreathingPattern
import com.sanluca.still.core.FIVE_RITES_DEFAULT_CADENCE_SEC
import com.sanluca.still.core.FIVE_RITES_DEFAULT_REPS
import com.sanluca.still.core.FIVE_RITES_DEFAULT_REST_SEC
import com.sanluca.still.core.FIVE_RITES_RITE1_DEFAULT_TIMED_SEC
import com.sanluca.still.core.FiveRitesConfig
import com.sanluca.still.core.PracticeMode
import com.sanluca.still.core.RiteOneMode
import com.sanluca.still.wear.ui.theme.StillColorPalette

internal const val PREFS_NAME = "still_wear_prefs"
private const val KEY_SELECTED_TIME = "selected_time_seconds"
private const val KEY_PREP_TIME = "prep_time_seconds"
private const val KEY_GONG_FREQ = "gong_frequency_hz"
private const val KEY_GONG_VOLUME = "gong_volume_percent"
private const val KEY_ALERT_MODE = "alert_mode"
private const val KEY_INTERVAL_MINS = "interval_gong_mins"
private const val KEY_START_GONG_COUNT = "start_gong_count"
private const val KEY_INTERVAL_GONG_COUNT = "interval_gong_count"
private const val KEY_END_GONG_COUNT = "end_gong_count"
private const val KEY_COLOR_PALETTE = "color_palette"
private const val KEY_HEART_RATE_ENABLED = "heart_rate_enabled"
private const val KEY_PRACTICE_MODE = "practice_mode"
private const val KEY_BREATHING_PATTERN = "breathing_pattern"
private const val KEY_BREATHING_DURATION_SEC = "breathing_duration_sec"
private const val KEY_FIVE_RITES_REPS = "five_rites_reps"
private const val KEY_FIVE_RITES_RITE1_MODE = "five_rites_rite1_mode"
private const val KEY_FIVE_RITES_RITE1_DURATION_SEC = "five_rites_rite1_duration_sec"
private const val KEY_FIVE_RITES_CADENCE_SEC = "five_rites_cadence_sec"
private const val KEY_FIVE_RITES_REST_SEC = "five_rites_rest_sec"
private const val KEY_FIVE_RITES_FOLLOW_UP_MEDITATION = "five_rites_follow_up_meditation"
private const val KEY_GUIDED_KEEP_SCREEN_ON = "guided_keep_screen_on"

internal enum class WearPracticeChoice(
    val practiceMode: PracticeMode,
    val withFollowUpMeditation: Boolean
) {
    MEDITATION(PracticeMode.MEDITATION, false),
    BREATHING(PracticeMode.BREATHING, false),
    FIVE_RITES(PracticeMode.FIVE_RITES, false),
    FIVE_RITES_MEDITATION(PracticeMode.FIVE_RITES, true);

    fun next(): WearPracticeChoice = when (this) {
        MEDITATION -> BREATHING
        BREATHING -> FIVE_RITES
        FIVE_RITES -> FIVE_RITES_MEDITATION
        FIVE_RITES_MEDITATION -> MEDITATION
    }

    companion object {
        fun from(mode: PracticeMode, followUpMeditation: Boolean): WearPracticeChoice = when (mode) {
            PracticeMode.MEDITATION -> MEDITATION
            PracticeMode.BREATHING -> BREATHING
            PracticeMode.FIVE_RITES -> if (followUpMeditation) FIVE_RITES_MEDITATION else FIVE_RITES
        }
    }
}

internal fun getSavedSelectedTime(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val saved = prefs.getInt(KEY_SELECTED_TIME, 300)
    return if (saved == -1 || saved > 0) saved else 300
}

internal fun saveSelectedTime(context: Context, timeInSeconds: Int) {
    val valid = if (timeInSeconds == -1 || timeInSeconds > 0) timeInSeconds else 300
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putInt(KEY_SELECTED_TIME, valid).apply()
}

internal fun getSavedColorPalette(context: Context): StillColorPalette {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return StillColorPalette.fromId(prefs.getString(KEY_COLOR_PALETTE, StillColorPalette.AUTUMN.id))
}

internal fun saveColorPalette(context: Context, palette: StillColorPalette) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putString(KEY_COLOR_PALETTE, palette.id).apply()
}

internal fun getSavedPrepTime(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getInt(KEY_PREP_TIME, 0)
}

internal fun savePrepTime(context: Context, secs: Int) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putInt(KEY_PREP_TIME, secs).apply()
}

internal fun getSavedGongFrequency(context: Context): Double {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getFloat(KEY_GONG_FREQ, BellSound.CLASSIC_BOWL.code.toFloat()).toDouble()
    return BellSound.fromCode(raw, BellSound.CLASSIC_BOWL).code
}

internal fun saveGongFrequency(context: Context, freqHz: Double) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putFloat(KEY_GONG_FREQ, freqHz.toFloat()).apply()
}

internal fun getSavedGongVolume(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getInt(KEY_GONG_VOLUME, 100).coerceIn(20, 100)
}

internal fun saveGongVolume(context: Context, volumePercent: Int) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putInt(KEY_GONG_VOLUME, volumePercent.coerceIn(20, 100)).apply()
}

internal fun getSavedAlertMode(context: Context): Int {
    val hasAudioHardware = context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)
    val defaultMode = if (hasAudioHardware) ALERT_MODE_BOTH else ALERT_MODE_VIBRATION
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getInt(KEY_ALERT_MODE, defaultMode)
}

internal fun saveAlertMode(context: Context, mode: Int) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putInt(KEY_ALERT_MODE, mode).apply()
}

internal fun getSavedIntervalMins(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getInt(KEY_INTERVAL_MINS, 0).coerceIn(0, 999)
}

internal fun saveIntervalMins(context: Context, mins: Int) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putInt(KEY_INTERVAL_MINS, mins.coerceIn(0, 999)).apply()
}

internal fun getSavedStartGongCount(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getInt(KEY_START_GONG_COUNT, 1).coerceIn(1, 3)
}

internal fun saveStartGongCount(context: Context, count: Int) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putInt(KEY_START_GONG_COUNT, count.coerceIn(1, 3)).apply()
}

internal fun getSavedIntervalGongCount(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getInt(KEY_INTERVAL_GONG_COUNT, 1).coerceIn(1, 3)
}

internal fun saveIntervalGongCount(context: Context, count: Int) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putInt(KEY_INTERVAL_GONG_COUNT, count.coerceIn(1, 3)).apply()
}

internal fun getSavedEndGongCount(context: Context): Int {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getInt(KEY_END_GONG_COUNT, 3).coerceIn(1, 3)
}

internal fun saveEndGongCount(context: Context, count: Int) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putInt(KEY_END_GONG_COUNT, count.coerceIn(1, 3)).apply()
}

internal fun isHeartRateTrackingEnabled(context: Context): Boolean {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return if (prefs.contains(KEY_HEART_RATE_ENABLED)) {
        prefs.getBoolean(KEY_HEART_RATE_ENABLED, false)
    } else {
        hasHeartRatePermission(context)
    }
}

internal fun setHeartRateTrackingEnabled(context: Context, enabled: Boolean) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(KEY_HEART_RATE_ENABLED, enabled).apply()
}

internal fun shouldTrackHeartRate(context: Context): Boolean =
    isHeartRateTrackingEnabled(context) && hasHeartRatePermission(context)

internal fun getSavedPracticeMode(context: Context): PracticeMode {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return PracticeMode.fromId(prefs.getString(KEY_PRACTICE_MODE, PracticeMode.MEDITATION.id))
}

internal fun savePracticeMode(context: Context, mode: PracticeMode) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putString(KEY_PRACTICE_MODE, mode.id).apply()
}

internal fun getSavedBreathingConfig(context: Context): BreathingConfig {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val pattern = BreathingPattern.fromId(
        prefs.getString(KEY_BREATHING_PATTERN, BreathingPattern.COHERENT.id)
    )
    val durationSec = prefs.getInt(KEY_BREATHING_DURATION_SEC, BREATHING_DEFAULT_DURATION_SEC)
    return BreathingConfig(pattern = pattern, totalDurationSec = durationSec).normalized()
}

internal fun saveBreathingConfig(context: Context, config: BreathingConfig) {
    val norm = config.normalized()
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
        .putString(KEY_BREATHING_PATTERN, norm.pattern.id)
        .putInt(KEY_BREATHING_DURATION_SEC, norm.totalDurationSec)
        .apply()
}

internal fun getSavedFiveRitesConfig(context: Context): FiveRitesConfig {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return FiveRitesConfig(
        targetReps = prefs.getInt(KEY_FIVE_RITES_REPS, FIVE_RITES_DEFAULT_REPS),
        riteOneMode = RiteOneMode.fromId(
            prefs.getString(KEY_FIVE_RITES_RITE1_MODE, RiteOneMode.REPS.id)
        ),
        riteOneDurationSec = prefs.getInt(
            KEY_FIVE_RITES_RITE1_DURATION_SEC,
            FIVE_RITES_RITE1_DEFAULT_TIMED_SEC
        ),
        repCadenceSec = prefs.getInt(KEY_FIVE_RITES_CADENCE_SEC, FIVE_RITES_DEFAULT_CADENCE_SEC),
        restBetweenRitesSec = prefs.getInt(KEY_FIVE_RITES_REST_SEC, FIVE_RITES_DEFAULT_REST_SEC)
    ).normalized()
}

internal fun saveFiveRitesConfig(context: Context, config: FiveRitesConfig) {
    val norm = config.normalized()
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
        .putInt(KEY_FIVE_RITES_REPS, norm.targetReps)
        .putString(KEY_FIVE_RITES_RITE1_MODE, norm.riteOneMode.id)
        .putInt(KEY_FIVE_RITES_RITE1_DURATION_SEC, norm.riteOneDurationSec)
        .putInt(KEY_FIVE_RITES_CADENCE_SEC, norm.repCadenceSec)
        .putInt(KEY_FIVE_RITES_REST_SEC, norm.restBetweenRitesSec)
        .apply()
}

internal fun isFiveRitesFollowUpMeditationEnabled(context: Context): Boolean {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getBoolean(KEY_FIVE_RITES_FOLLOW_UP_MEDITATION, false)
}

internal fun setFiveRitesFollowUpMeditationEnabled(context: Context, enabled: Boolean) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(KEY_FIVE_RITES_FOLLOW_UP_MEDITATION, enabled).apply()
}

internal fun getSavedWearPracticeChoice(context: Context): WearPracticeChoice =
    WearPracticeChoice.from(
        mode = getSavedPracticeMode(context),
        followUpMeditation = isFiveRitesFollowUpMeditationEnabled(context)
    )

internal fun saveWearPracticeChoice(context: Context, choice: WearPracticeChoice) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
        .putString(KEY_PRACTICE_MODE, choice.practiceMode.id)
        .putBoolean(KEY_FIVE_RITES_FOLLOW_UP_MEDITATION, choice.withFollowUpMeditation)
        .apply()
}

internal fun isGuidedKeepScreenOnEnabled(context: Context): Boolean {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getBoolean(KEY_GUIDED_KEEP_SCREEN_ON, false)
}

internal fun setGuidedKeepScreenOnEnabled(context: Context, enabled: Boolean) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(KEY_GUIDED_KEEP_SCREEN_ON, enabled).apply()
}
