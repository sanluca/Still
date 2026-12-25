package com.sanluca.still.core

import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos

const val BREATHING_MIN_DURATION_SEC = 30
const val BREATHING_MAX_DURATION_SEC = 7200
const val BREATHING_DEFAULT_DURATION_SEC = 300
const val BREATHING_UNLIMITED_DURATION_SEC = -1
const val BREATHING_LAST_CYCLE_MAX_EXTENSION_SEC = 10

enum class BreathingPhase {
    INHALE,
    HOLD_IN,
    EXHALE,
    HOLD_OUT
}

data class BreathingPhaseStep(
    val phase: BreathingPhase,
    val durationSec: Int
) {
    val durationMs: Long
        get() = durationSec.coerceAtLeast(1) * 1000L
}

enum class BreathingPattern(
    val id: String,
    val inhaleSec: Int,
    val holdInSec: Int,
    val exhaleSec: Int,
    val holdOutSec: Int
) {
    COHERENT(
        id = "coherent",
        inhaleSec = 5,
        holdInSec = 0,
        exhaleSec = 5,
        holdOutSec = 0
    ),
    BOX(
        id = "box",
        inhaleSec = 4,
        holdInSec = 4,
        exhaleSec = 4,
        holdOutSec = 4
    ),
    RELAX_4_7_8(
        id = "4_7_8",
        inhaleSec = 4,
        holdInSec = 7,
        exhaleSec = 8,
        holdOutSec = 0
    );

    val cycleDurationSec: Int
        get() = inhaleSec + holdInSec + exhaleSec + holdOutSec

    val cycleDurationMs: Long
        get() = cycleDurationSec * 1000L

    fun activePhases(): List<BreathingPhaseStep> = buildList(4) {
        if (inhaleSec > 0) add(BreathingPhaseStep(BreathingPhase.INHALE, inhaleSec))
        if (holdInSec > 0) add(BreathingPhaseStep(BreathingPhase.HOLD_IN, holdInSec))
        if (exhaleSec > 0) add(BreathingPhaseStep(BreathingPhase.EXHALE, exhaleSec))
        if (holdOutSec > 0) add(BreathingPhaseStep(BreathingPhase.HOLD_OUT, holdOutSec))
    }

    companion object {
        fun fromId(raw: String?): BreathingPattern {
            val normalized = raw?.trim()?.lowercase(Locale.US) ?: return COHERENT
            return entries.firstOrNull { it.id == normalized } ?: COHERENT
        }
    }
}

data class BreathingConfig(
    val pattern: BreathingPattern = BreathingPattern.COHERENT,
    val totalDurationSec: Int = BREATHING_DEFAULT_DURATION_SEC
) {
    val isUnlimited: Boolean
        get() = totalDurationSec == BREATHING_UNLIMITED_DURATION_SEC

    val totalDurationMs: Long
        get() = if (isUnlimited) {
            0L
        } else {
            normalized().totalDurationSec * 1000L
        }

    fun normalized(): BreathingConfig {
        val safeDuration = if (totalDurationSec == BREATHING_UNLIMITED_DURATION_SEC) {
            BREATHING_UNLIMITED_DURATION_SEC
        } else {
            totalDurationSec.coerceIn(BREATHING_MIN_DURATION_SEC, BREATHING_MAX_DURATION_SEC)
        }
        return copy(totalDurationSec = safeDuration)
    }

    fun estimatedTotalCycles(): Int {
        val norm = normalized()
        if (norm.isUnlimited) return 0
        val cycleSec = norm.pattern.cycleDurationSec.coerceAtLeast(1)
        return ((norm.totalDurationSec + cycleSec - 1) / cycleSec).coerceAtLeast(1)
    }
}

data class BreathingSnapshot(
    val pattern: BreathingPattern,
    val phase: BreathingPhase,
    val phaseProgress: Float,
    val smoothExpansion: Float,
    val phaseRemainingSec: Int,
    val phaseDurationSec: Int,
    val elapsedMs: Long,
    val remainingMs: Long,
    val sessionProgress: Float,
    val completedCycles: Int,
    val currentCycle: Int,
    val isCompleted: Boolean,
    val isUnlimited: Boolean,
    val isFinishingLastCycle: Boolean = false
)

/**
 * Calcola la durata effettiva della sessione includendo l'eventuale completamento dell'ultimo ciclo:
 * - nessuna estensione se illimitata, se `plannedMs < cycleMs` o se già allineata (`plannedMs % cycleMs == 0`);
 * - estende a fine ciclo (`plannedMs + cycleRemainingMs`) solo se `remainderMs >= inhaleMs`
 *   e `cycleRemainingMs <= BREATHING_LAST_CYCLE_MAX_EXTENSION_SEC * 1000L`.
 */
fun computeEffectiveBreathingDurationMs(
    plannedMs: Long,
    pattern: BreathingPattern,
    isUnlimited: Boolean = false
): Long {
    if (isUnlimited || plannedMs <= 0L) return 0L
    val cycleMs = pattern.cycleDurationMs.coerceAtLeast(1000L)
    if (plannedMs < cycleMs) return plannedMs
    val remainderMs = plannedMs % cycleMs
    if (remainderMs == 0L) return plannedMs
    val cycleRemainingMs = cycleMs - remainderMs
    val inhaleMs = pattern.inhaleSec.coerceAtLeast(0) * 1000L
    val maxExtMs = BREATHING_LAST_CYCLE_MAX_EXTENSION_SEC * 1000L
    return if (remainderMs >= inhaleMs && cycleRemainingMs <= maxExtMs) {
        plannedMs + cycleRemainingMs
    } else {
        plannedMs
    }
}

fun computeEffectiveBreathingDurationMs(config: BreathingConfig): Long {
    val norm = config.normalized()
    return computeEffectiveBreathingDurationMs(
        plannedMs = norm.totalDurationMs,
        pattern = norm.pattern,
        isUnlimited = norm.isUnlimited
    )
}

/**
 * Restituisce il numero da pronunciare negli ultimi secondi prima del cambio fase:
 * - fasi < 4s: `null` (nessun conteggio, evita sovrapposizioni col nome fase);
 * - fasi da 4s: ultimi 2 secondi (`2`, `1`);
 * - fasi >= 5s: ultimi 3 secondi (`3`, `2`, `1`).
 */
fun resolveBreathingCountdownNumber(
    phaseDurationSec: Int,
    phaseRemainingSec: Int
): Int? {
    if (phaseRemainingSec <= 0) return null
    val maxCountdown = when {
        phaseDurationSec < 4 -> 0
        phaseDurationSec == 4 -> 2
        else -> 3
    }
    return if (phaseRemainingSec in 1..maxCountdown) phaseRemainingSec else null
}

data class BreathingTransition(
    val phaseChanged: Boolean,
    val newPhase: BreathingPhase,
    val cycleCompleted: Boolean,
    val sessionCompleted: Boolean,
    val suggestedHaptic: GuidedHapticCue?
)

object BreathingEngine {

    fun evaluate(config: BreathingConfig, elapsedMs: Long): BreathingSnapshot {
        val normalizedConfig = config.normalized()
        val pattern = normalizedConfig.pattern
        val phases = pattern.activePhases()
        val cycleMs = pattern.cycleDurationMs.coerceAtLeast(1000L)
        val safeElapsedMs = elapsedMs.coerceAtLeast(0L)

        val isUnlimited = normalizedConfig.isUnlimited
        val plannedMs = normalizedConfig.totalDurationMs
        val effectiveTotalMs = computeEffectiveBreathingDurationMs(normalizedConfig)
        val isCompleted = !isUnlimited && safeElapsedMs >= effectiveTotalMs
        val effectiveElapsedMs = if (isCompleted) effectiveTotalMs else safeElapsedMs
        val isFinishingLastCycle = !isUnlimited && !isCompleted && effectiveElapsedMs >= plannedMs
        val remainingMs = if (isUnlimited || isCompleted) 0L else (plannedMs - effectiveElapsedMs).coerceAtLeast(0L)
        val sessionProgress = when {
            isUnlimited -> 0f
            effectiveTotalMs <= 0L -> 1f
            isCompleted -> 1f
            else -> (effectiveElapsedMs.toDouble() / effectiveTotalMs.toDouble()).toFloat().coerceIn(0f, 1f)
        }

        val completedCycles = (effectiveElapsedMs / cycleMs).toInt()
        val currentCycle = completedCycles + 1

        if (isCompleted) {
            val lastPhase = phases.last()
            return BreathingSnapshot(
                pattern = pattern,
                phase = lastPhase.phase,
                phaseProgress = 1f,
                smoothExpansion = 0f,
                phaseRemainingSec = 0,
                phaseDurationSec = lastPhase.durationSec,
                elapsedMs = effectiveElapsedMs,
                remainingMs = 0L,
                sessionProgress = 1f,
                completedCycles = completedCycles,
                currentCycle = completedCycles.coerceAtLeast(1),
                isCompleted = true,
                isUnlimited = false,
                isFinishingLastCycle = false
            )
        }

        val cycleOffsetMs = effectiveElapsedMs % cycleMs
        var accumulatedMs = 0L
        var activeStep = phases.first()
        var offsetInPhaseMs = 0L

        for (step in phases) {
            val stepDurationMs = step.durationMs
            if (cycleOffsetMs < accumulatedMs + stepDurationMs) {
                activeStep = step
                offsetInPhaseMs = (cycleOffsetMs - accumulatedMs).coerceAtLeast(0L)
                break
            }
            accumulatedMs += stepDurationMs
        }

        val stepDurationMs = activeStep.durationMs
        val phaseProgress = (offsetInPhaseMs.toDouble() / stepDurationMs.toDouble())
            .toFloat()
            .coerceIn(0f, 1f)
        val phaseRemainingMs = (stepDurationMs - offsetInPhaseMs).coerceAtLeast(0L)
        val phaseRemainingSec = ceil(phaseRemainingMs / 1000.0)
            .toInt()
            .coerceIn(1, activeStep.durationSec)

        val smoothExpansion = computeSmoothExpansion(activeStep.phase, phaseProgress)

        return BreathingSnapshot(
            pattern = pattern,
            phase = activeStep.phase,
            phaseProgress = phaseProgress,
            smoothExpansion = smoothExpansion,
            phaseRemainingSec = phaseRemainingSec,
            phaseDurationSec = activeStep.durationSec,
            elapsedMs = effectiveElapsedMs,
            remainingMs = remainingMs,
            sessionProgress = sessionProgress,
            completedCycles = completedCycles,
            currentCycle = currentCycle,
            isCompleted = false,
            isUnlimited = isUnlimited,
            isFinishingLastCycle = isFinishingLastCycle
        )
    }

    fun detectTransition(
        previous: BreathingSnapshot?,
        current: BreathingSnapshot
    ): BreathingTransition {
        if (current.isCompleted && previous?.isCompleted != true) {
            return BreathingTransition(
                phaseChanged = previous != null && previous.phase != current.phase,
                newPhase = current.phase,
                cycleCompleted = previous != null && current.completedCycles > previous.completedCycles,
                sessionCompleted = true,
                suggestedHaptic = GuidedHapticCue.RITE_COMPLETE
            )
        }

        if (previous == null) {
            return BreathingTransition(
                phaseChanged = true,
                newPhase = current.phase,
                cycleCompleted = false,
                sessionCompleted = false,
                suggestedHaptic = hapticForPhase(current.phase)
            )
        }

        val phaseChanged = previous.phase != current.phase ||
            (current.completedCycles > previous.completedCycles && current.phase == BreathingPhase.INHALE)
        val cycleCompleted = current.completedCycles > previous.completedCycles
        val suggestedHaptic = if (phaseChanged) hapticForPhase(current.phase) else null

        return BreathingTransition(
            phaseChanged = phaseChanged,
            newPhase = current.phase,
            cycleCompleted = cycleCompleted,
            sessionCompleted = false,
            suggestedHaptic = suggestedHaptic
        )
    }

    internal fun computeSmoothExpansion(phase: BreathingPhase, phaseProgress: Float): Float {
        val t = when {
            phaseProgress.isNaN() -> 0f
            phaseProgress == Float.POSITIVE_INFINITY -> 1f
            phaseProgress == Float.NEGATIVE_INFINITY -> 0f
            else -> phaseProgress.coerceIn(0f, 1f)
        }
        val eased = (0.5 - 0.5 * cos(t.toDouble() * PI)).toFloat().coerceIn(0f, 1f)
        return when (phase) {
            BreathingPhase.INHALE -> eased
            BreathingPhase.HOLD_IN -> 1f
            BreathingPhase.EXHALE -> (1f - eased).coerceIn(0f, 1f)
            BreathingPhase.HOLD_OUT -> 0f
        }
    }

    private fun hapticForPhase(phase: BreathingPhase): GuidedHapticCue = when (phase) {
        BreathingPhase.INHALE -> GuidedHapticCue.BREATH_INHALE
        BreathingPhase.HOLD_IN -> GuidedHapticCue.BREATH_HOLD
        BreathingPhase.EXHALE -> GuidedHapticCue.BREATH_EXHALE
        BreathingPhase.HOLD_OUT -> GuidedHapticCue.BREATH_HOLD_OUT
    }
}
