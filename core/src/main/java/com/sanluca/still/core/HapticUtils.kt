package com.sanluca.still.core

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

private fun getSystemVibrator(context: Context): Vibrator? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        vibratorManager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}

internal fun buildFallbackGongTimings(repeatCount: Int): LongArray {
    val count = repeatCount.coerceIn(1, 3)
    return LongArray(count * 2) { index ->
        when {
            index == 0 -> 0L
            index % 2 == 1 -> 220L
            else -> 750L
        }
    }
}

enum class GuidedHapticCue {
    BREATH_INHALE,
    BREATH_HOLD,
    BREATH_HOLD_OUT,
    BREATH_EXHALE,
    RITE_REP_BEAT,
    RITE_PHASE_PEAK,
    RITE_COMPLETE,
    REST_PREPARE,
    REST_END
}

internal class HapticWaveform(
    val timings: LongArray,
    val amplitudes: IntArray?
)

internal fun buildGuidedHapticWaveform(
    cue: GuidedHapticCue,
    hasAmplitudeControl: Boolean
): HapticWaveform {
    return if (hasAmplitudeControl) {
        when (cue) {
            GuidedHapticCue.BREATH_INHALE -> HapticWaveform(
                timings = longArrayOf(40L, 60L, 80L),
                amplitudes = intArrayOf(35, 85, 130)
            )
            GuidedHapticCue.BREATH_HOLD -> HapticWaveform(
                timings = longArrayOf(45L),
                amplitudes = intArrayOf(65)
            )
            GuidedHapticCue.BREATH_HOLD_OUT -> HapticWaveform(
                timings = longArrayOf(28L, 55L, 28L),
                amplitudes = intArrayOf(45, 0, 40)
            )
            GuidedHapticCue.BREATH_EXHALE -> HapticWaveform(
                timings = longArrayOf(70L, 70L, 50L, 55L, 65L),
                amplitudes = intArrayOf(115, 70, 0, 55, 25)
            )
            GuidedHapticCue.RITE_REP_BEAT -> HapticWaveform(
                timings = longArrayOf(35L, 45L),
                amplitudes = intArrayOf(95, 45)
            )
            GuidedHapticCue.RITE_PHASE_PEAK -> HapticWaveform(
                timings = longArrayOf(30L),
                amplitudes = intArrayOf(60)
            )
            GuidedHapticCue.RITE_COMPLETE -> HapticWaveform(
                timings = longArrayOf(55L, 75L, 120L, 55L, 75L),
                amplitudes = intArrayOf(70, 135, 0, 70, 135)
            )
            GuidedHapticCue.REST_PREPARE -> HapticWaveform(
                timings = longArrayOf(30L, 55L, 30L),
                amplitudes = intArrayOf(55, 0, 75)
            )
            GuidedHapticCue.REST_END -> HapticWaveform(
                timings = longArrayOf(40L, 70L, 40L, 70L, 55L),
                amplitudes = intArrayOf(65, 0, 90, 0, 120)
            )
        }
    } else {
        val fallbackTimings = when (cue) {
            GuidedHapticCue.BREATH_INHALE -> longArrayOf(0L, 140L)
            GuidedHapticCue.BREATH_HOLD -> longArrayOf(0L, 45L)
            GuidedHapticCue.BREATH_HOLD_OUT -> longArrayOf(0L, 28L, 55L, 28L)
            GuidedHapticCue.BREATH_EXHALE -> longArrayOf(0L, 90L, 60L, 70L)
            GuidedHapticCue.RITE_REP_BEAT -> longArrayOf(0L, 75L)
            GuidedHapticCue.RITE_PHASE_PEAK -> longArrayOf(0L, 35L)
            GuidedHapticCue.RITE_COMPLETE -> longArrayOf(0L, 130L, 120L, 130L)
            GuidedHapticCue.REST_PREPARE -> longArrayOf(0L, 35L, 60L, 35L)
            GuidedHapticCue.REST_END -> longArrayOf(0L, 45L, 70L, 45L, 70L, 60L)
        }
        HapticWaveform(timings = fallbackTimings, amplitudes = null)
    }
}

private fun dispatchVibrationEffect(vibrator: Vibrator, effect: VibrationEffect) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val vibrationAttributes = android.os.VibrationAttributes.createForUsage(
            android.os.VibrationAttributes.USAGE_ALARM
        )
        vibrator.vibrate(effect, vibrationAttributes)
    } else {
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .setUsage(AudioAttributes.USAGE_ALARM)
            .build()
        @Suppress("DEPRECATION")
        vibrator.vibrate(effect, audioAttributes)
    }
}

fun triggerHapticGong(context: Context, repeatCount: Int = 1) {
    try {
        val vibrator = getSystemVibrator(context)
        if (vibrator != null && vibrator.hasVibrator()) {
            val count = repeatCount.coerceIn(1, 3)
            val effect = if (vibrator.hasAmplitudeControl()) {
                val pulseTimings = longArrayOf(60, 80, 120, 90, 70)
                val pulseAmplitudes = intArrayOf(45, 105, 145, 90, 35)
                val gapMs = 750L
                val totalLen = count * pulseTimings.size + (count - 1)
                val timings = LongArray(totalLen)
                val amplitudes = IntArray(totalLen)
                var idx = 0
                for (i in 0 until count) {
                    if (i > 0) {
                        timings[idx] = gapMs
                        amplitudes[idx] = 0
                        idx++
                    }
                    for (j in pulseTimings.indices) {
                        timings[idx] = pulseTimings[j]
                        amplitudes[idx] = pulseAmplitudes[j]
                        idx++
                    }
                }
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(buildFallbackGongTimings(count), -1)
            }
            dispatchVibrationEffect(vibrator, effect)
        }
    } catch (_: Exception) {
    }
}

fun triggerGuidedHaptic(context: Context, cue: GuidedHapticCue) {
    try {
        val vibrator = getSystemVibrator(context)
        if (vibrator != null && vibrator.hasVibrator()) {
            val waveform = buildGuidedHapticWaveform(cue, vibrator.hasAmplitudeControl())
            val effect = if (waveform.amplitudes != null) {
                VibrationEffect.createWaveform(waveform.timings, waveform.amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(waveform.timings, -1)
            }
            dispatchVibrationEffect(vibrator, effect)
        }
    } catch (_: Exception) {
    }
}

fun cancelGongVibration(context: Context) {
    try {
        getSystemVibrator(context)?.cancel()
    } catch (_: Exception) {
    }
}
