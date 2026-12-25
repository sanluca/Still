package com.sanluca.still.core

import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos

const val FIVE_RITES_MIN_REPS = 3
const val FIVE_RITES_MAX_REPS = 21
const val FIVE_RITES_DEFAULT_REPS = 7
const val FIVE_RITES_MIN_CADENCE_SEC = 3
const val FIVE_RITES_MAX_CADENCE_SEC = 12
const val FIVE_RITES_DEFAULT_CADENCE_SEC = 6
const val FIVE_RITES_MIN_REST_SEC = 0
const val FIVE_RITES_MAX_REST_SEC = 60
const val FIVE_RITES_DEFAULT_REST_SEC = 15
const val FIVE_RITES_REST_PREPARE_SEC = 4
const val FIVE_RITES_MIN_REST_FOR_PREPARE_SEC = 8
const val FIVE_RITES_RITE1_MIN_TIMED_SEC = 10
const val FIVE_RITES_RITE1_MAX_TIMED_SEC = 120
const val FIVE_RITES_RITE1_DEFAULT_TIMED_SEC = 30
private const val FIVE_RITES_TIMED_SPIN_TURN_MS = 3000L

val FIVE_RITES_VALID_REPS: List<Int> = listOf(3, 5, 7, 9, 11, 13, 15, 17, 19, 21)

fun normalizeRiteReps(reps: Int): Int {
    val clamped = reps.coerceIn(FIVE_RITES_MIN_REPS, FIVE_RITES_MAX_REPS)
    return if (clamped % 2 == 0) (clamped - 1).coerceAtLeast(FIVE_RITES_MIN_REPS) else clamped
}

fun nextRiteReps(currentReps: Int): Int {
    val normalized = normalizeRiteReps(currentReps)
    return (normalized + 2).coerceAtMost(FIVE_RITES_MAX_REPS)
}

fun previousRiteReps(currentReps: Int): Int {
    val normalized = normalizeRiteReps(currentReps)
    return (normalized - 2).coerceAtLeast(FIVE_RITES_MIN_REPS)
}

enum class TibetanRite(val number: Int, val id: String) {
    RITE_1(1, "rite_1"),
    RITE_2(2, "rite_2"),
    RITE_3(3, "rite_3"),
    RITE_4(4, "rite_4"),
    RITE_5(5, "rite_5");

    val bitMask: Int
        get() = 1 shl (number - 1)

    companion object {
        fun fromNumber(number: Int): TibetanRite? = entries.firstOrNull { it.number == number }

        fun fromId(raw: String?): TibetanRite? {
            val normalized = raw?.trim()?.lowercase(Locale.US) ?: return null
            return entries.firstOrNull { it.id == normalized }
        }
    }
}

enum class RiteOneMode(val id: String) {
    REPS("reps"),
    TIMED("timed"),
    SKIP("skip");

    companion object {
        fun fromId(raw: String?): RiteOneMode {
            val normalized = raw?.trim()?.lowercase(Locale.US) ?: return REPS
            return entries.firstOrNull { it.id == normalized } ?: REPS
        }
    }
}

data class FiveRitesConfig(
    val targetReps: Int = FIVE_RITES_DEFAULT_REPS,
    val riteOneMode: RiteOneMode = RiteOneMode.REPS,
    val riteOneDurationSec: Int = FIVE_RITES_RITE1_DEFAULT_TIMED_SEC,
    val repCadenceSec: Int = FIVE_RITES_DEFAULT_CADENCE_SEC,
    val restBetweenRitesSec: Int = FIVE_RITES_DEFAULT_REST_SEC
) {
    fun normalized(): FiveRitesConfig = FiveRitesConfig(
        targetReps = normalizeRiteReps(targetReps),
        riteOneMode = riteOneMode,
        riteOneDurationSec = riteOneDurationSec.coerceIn(
            FIVE_RITES_RITE1_MIN_TIMED_SEC,
            FIVE_RITES_RITE1_MAX_TIMED_SEC
        ),
        repCadenceSec = repCadenceSec.coerceIn(
            FIVE_RITES_MIN_CADENCE_SEC,
            FIVE_RITES_MAX_CADENCE_SEC
        ),
        restBetweenRitesSec = restBetweenRitesSec.coerceIn(
            FIVE_RITES_MIN_REST_SEC,
            FIVE_RITES_MAX_REST_SEC
        )
    )

    fun activeRites(): List<TibetanRite> = if (riteOneMode == RiteOneMode.SKIP) {
        listOf(TibetanRite.RITE_2, TibetanRite.RITE_3, TibetanRite.RITE_4, TibetanRite.RITE_5)
    } else {
        TibetanRite.entries
    }

    fun durationForRiteMs(rite: TibetanRite): Long {
        val norm = normalized()
        return when {
            rite == TibetanRite.RITE_1 && norm.riteOneMode == RiteOneMode.SKIP -> 0L
            rite == TibetanRite.RITE_1 && norm.riteOneMode == RiteOneMode.TIMED ->
                norm.riteOneDurationSec * 1000L
            else -> norm.targetReps.toLong() * norm.repCadenceSec.toLong() * 1000L
        }
    }

    fun totalDurationMs(): Long {
        val norm = normalized()
        val rites = norm.activeRites()
        var total = 0L
        for (index in rites.indices) {
            total += norm.durationForRiteMs(rites[index])
            if (index < rites.lastIndex) {
                total += norm.restBetweenRitesSec * 1000L
            }
        }
        return total
    }
}

enum class FiveRitesStage {
    ACTIVE_RITE,
    REST,
    COMPLETED
}

enum class MovementDirection {
    TO_PEAK,
    HOLD_PEAK,
    TO_START,
    CONTINUOUS_SPIN,
    RESTING
}

data class FiveRitesSnapshot(
    val stage: FiveRitesStage,
    val currentRite: TibetanRite,
    val activeRiteIndex: Int,
    val totalActiveRites: Int,
    val completedRitesMask: Int,
    val currentRep: Int,
    val targetReps: Int,
    val isTimedRite: Boolean,
    val repProgress: Float,
    val movementPhase: Float,
    val movementDirection: MovementDirection,
    val stageRemainingMs: Long,
    val stageRemainingSec: Int,
    val nextRite: TibetanRite?,
    val elapsedMs: Long,
    val totalDurationMs: Long,
    val sessionProgress: Float,
    val isCompleted: Boolean,
    val isRestPreparing: Boolean = false
) {
    fun isRiteCompleted(rite: TibetanRite): Boolean = (completedRitesMask and rite.bitMask) != 0
}

enum class FiveRitesEvent {
    SESSION_STARTED,
    RITE_STARTED,
    REP_STARTED,
    REP_PEAK,
    RITE_COMPLETED,
    REST_STARTED,
    REST_PREPARE_STARTED,
    REST_ENDED,
    SESSION_COMPLETED
}

sealed interface FiveRitesTtsCue {
    data class StartRite(
        val rite: TibetanRite,
        val isTimed: Boolean,
        val targetReps: Int,
        val durationSec: Int
    ) : FiveRitesTtsCue

    data class CountRep(
        val rite: TibetanRite,
        val rep: Int,
        val isLastRep: Boolean
    ) : FiveRitesTtsCue

    data class RestBeforeRite(
        val nextRite: TibetanRite,
        val restSec: Int
    ) : FiveRitesTtsCue

    data class PrepareNextRite(
        val nextRite: TibetanRite
    ) : FiveRitesTtsCue

    data object SessionComplete : FiveRitesTtsCue
}

data class FiveRitesTransition(
    val events: List<FiveRitesEvent>,
    val suggestedHaptic: GuidedHapticCue?,
    val shouldPlayStartBell: Boolean,
    val shouldPlayIntermediateBell: Boolean,
    val shouldPlayEndBell: Boolean,
    val ttsCue: FiveRitesTtsCue?,
    val followUpTtsCue: FiveRitesTtsCue? = null
)

private data class TimelineSegment(
    val stage: FiveRitesStage,
    val rite: TibetanRite,
    val nextRite: TibetanRite?,
    val activeRiteIndex: Int,
    val startMs: Long,
    val durationMs: Long,
    val isTimed: Boolean,
    val completedMaskBefore: Int
)

object FiveRitesEngine {

    private fun buildTimeline(config: FiveRitesConfig): List<TimelineSegment> {
        val norm = config.normalized()
        val rites = norm.activeRites()
        val restMs = norm.restBetweenRitesSec * 1000L
        val segments = ArrayList<TimelineSegment>(rites.size * 2)
        var cursorMs = 0L
        var completedMask = 0

        for (index in rites.indices) {
            val rite = rites[index]
            val next = rites.getOrNull(index + 1)
            val riteDurationMs = norm.durationForRiteMs(rite).coerceAtLeast(1000L)
            val isTimed = rite == TibetanRite.RITE_1 && norm.riteOneMode == RiteOneMode.TIMED

            segments.add(
                TimelineSegment(
                    stage = FiveRitesStage.ACTIVE_RITE,
                    rite = rite,
                    nextRite = next,
                    activeRiteIndex = index,
                    startMs = cursorMs,
                    durationMs = riteDurationMs,
                    isTimed = isTimed,
                    completedMaskBefore = completedMask
                )
            )
            cursorMs += riteDurationMs
            completedMask = completedMask or rite.bitMask

            if (next != null && restMs > 0L) {
                segments.add(
                    TimelineSegment(
                        stage = FiveRitesStage.REST,
                        rite = rite,
                        nextRite = next,
                        activeRiteIndex = index,
                        startMs = cursorMs,
                        durationMs = restMs,
                        isTimed = false,
                        completedMaskBefore = completedMask
                    )
                )
                cursorMs += restMs
            }
        }
        return segments
    }

    fun evaluate(config: FiveRitesConfig, elapsedMs: Long): FiveRitesSnapshot {
        val norm = config.normalized()
        val rites = norm.activeRites()
        val segments = buildTimeline(norm)
        val totalDurationMs = segments.lastOrNull()?.let { it.startMs + it.durationMs } ?: 0L
        val safeElapsedMs = elapsedMs.coerceAtLeast(0L)

        val allCompletedMask = rites.fold(0) { acc, r -> acc or r.bitMask }
        if (segments.isEmpty() || totalDurationMs <= 0L || safeElapsedMs >= totalDurationMs) {
            val lastRite = rites.lastOrNull() ?: TibetanRite.RITE_5
            return FiveRitesSnapshot(
                stage = FiveRitesStage.COMPLETED,
                currentRite = lastRite,
                activeRiteIndex = (rites.size - 1).coerceAtLeast(0),
                totalActiveRites = rites.size,
                completedRitesMask = allCompletedMask,
                currentRep = norm.targetReps,
                targetReps = norm.targetReps,
                isTimedRite = false,
                repProgress = 1f,
                movementPhase = 0f,
                movementDirection = MovementDirection.RESTING,
                stageRemainingMs = 0L,
                stageRemainingSec = 0,
                nextRite = null,
                elapsedMs = totalDurationMs,
                totalDurationMs = totalDurationMs,
                sessionProgress = 1f,
                isCompleted = true
            )
        }

        val segment = segments.firstOrNull { safeElapsedMs < it.startMs + it.durationMs }
            ?: segments.last()
        val offsetInSegmentMs = (safeElapsedMs - segment.startMs).coerceAtLeast(0L)
        val stageRemainingMs = (segment.durationMs - offsetInSegmentMs).coerceAtLeast(0L)
        val stageRemainingSec = ceil(stageRemainingMs / 1000.0).toInt().coerceAtLeast(1)
        val sessionProgress = (safeElapsedMs.toDouble() / totalDurationMs.toDouble())
            .toFloat()
            .coerceIn(0f, 1f)

        if (segment.stage == FiveRitesStage.REST) {
            val restProgress = (offsetInSegmentMs.toDouble() / segment.durationMs.toDouble())
                .toFloat()
                .coerceIn(0f, 1f)
            val isRestPreparing =
                segment.durationMs >= FIVE_RITES_MIN_REST_FOR_PREPARE_SEC * 1000L &&
                    stageRemainingMs <= FIVE_RITES_REST_PREPARE_SEC * 1000L
            return FiveRitesSnapshot(
                stage = FiveRitesStage.REST,
                currentRite = segment.nextRite ?: segment.rite,
                activeRiteIndex = segment.activeRiteIndex,
                totalActiveRites = rites.size,
                completedRitesMask = segment.completedMaskBefore,
                currentRep = 0,
                targetReps = norm.targetReps,
                isTimedRite = false,
                repProgress = restProgress,
                movementPhase = 0f,
                movementDirection = MovementDirection.RESTING,
                stageRemainingMs = stageRemainingMs,
                stageRemainingSec = stageRemainingSec,
                nextRite = segment.nextRite,
                elapsedMs = safeElapsedMs,
                totalDurationMs = totalDurationMs,
                sessionProgress = sessionProgress,
                isCompleted = false,
                isRestPreparing = isRestPreparing
            )
        }

        if (segment.isTimed) {
            val spinTurnFraction = ((offsetInSegmentMs % FIVE_RITES_TIMED_SPIN_TURN_MS).toDouble() /
                FIVE_RITES_TIMED_SPIN_TURN_MS.toDouble()).toFloat().coerceIn(0f, 1f)
            return FiveRitesSnapshot(
                stage = FiveRitesStage.ACTIVE_RITE,
                currentRite = segment.rite,
                activeRiteIndex = segment.activeRiteIndex,
                totalActiveRites = rites.size,
                completedRitesMask = segment.completedMaskBefore,
                currentRep = 0,
                targetReps = 0,
                isTimedRite = true,
                repProgress = spinTurnFraction,
                movementPhase = spinTurnFraction,
                movementDirection = MovementDirection.CONTINUOUS_SPIN,
                stageRemainingMs = stageRemainingMs,
                stageRemainingSec = stageRemainingSec,
                nextRite = segment.nextRite,
                elapsedMs = safeElapsedMs,
                totalDurationMs = totalDurationMs,
                sessionProgress = sessionProgress,
                isCompleted = false
            )
        }

        val repDurationMs = norm.repCadenceSec.toLong().coerceAtLeast(1L) * 1000L
        val repZeroBased = (offsetInSegmentMs / repDurationMs)
            .toInt()
            .coerceIn(0, norm.targetReps - 1)
        val offsetInRepMs = (offsetInSegmentMs - repZeroBased * repDurationMs).coerceAtLeast(0L)
        val repProgress = (offsetInRepMs.toDouble() / repDurationMs.toDouble())
            .toFloat()
            .coerceIn(0f, 1f)

        val movementPhase: Float
        val direction: MovementDirection
        if (segment.rite == TibetanRite.RITE_1) {
            movementPhase = repProgress
            direction = MovementDirection.CONTINUOUS_SPIN
        } else {
            movementPhase = computeRepMovementPhase(repProgress)
            direction = computeMovementDirection(repProgress)
        }

        return FiveRitesSnapshot(
            stage = FiveRitesStage.ACTIVE_RITE,
            currentRite = segment.rite,
            activeRiteIndex = segment.activeRiteIndex,
            totalActiveRites = rites.size,
            completedRitesMask = segment.completedMaskBefore,
            currentRep = repZeroBased + 1,
            targetReps = norm.targetReps,
            isTimedRite = false,
            repProgress = repProgress,
            movementPhase = movementPhase,
            movementDirection = direction,
            stageRemainingMs = stageRemainingMs,
            stageRemainingSec = stageRemainingSec,
            nextRite = segment.nextRite,
            elapsedMs = safeElapsedMs,
            totalDurationMs = totalDurationMs,
            sessionProgress = sessionProgress,
            isCompleted = false
        )
    }

    fun elapsedMsForRiteStart(config: FiveRitesConfig, targetRite: TibetanRite): Long? {
        val segments = buildTimeline(config)
        return segments.firstOrNull {
            it.stage == FiveRitesStage.ACTIVE_RITE && it.rite == targetRite
        }?.startMs
    }

    fun elapsedMsForNextStage(config: FiveRitesConfig, currentElapsedMs: Long): Long {
        val segments = buildTimeline(config)
        if (segments.isEmpty()) return 0L
        val safeElapsedMs = currentElapsedMs.coerceAtLeast(0L)
        val totalDurationMs = segments.last().let { it.startMs + it.durationMs }
        val currentIdx = segments.indexOfFirst { safeElapsedMs < it.startMs + it.durationMs }
        if (currentIdx == -1 || currentIdx >= segments.lastIndex) {
            return totalDurationMs
        }
        return segments[currentIdx + 1].startMs
    }

    fun detectTransition(
        previous: FiveRitesSnapshot?,
        current: FiveRitesSnapshot,
        config: FiveRitesConfig
    ): FiveRitesTransition {
        val norm = config.normalized()
        val events = mutableListOf<FiveRitesEvent>()
        var suggestedHaptic: GuidedHapticCue? = null
        var playStartBell = false
        var playIntermediateBell = false
        var ttsCue: FiveRitesTtsCue? = null
        var followUpTtsCue: FiveRitesTtsCue? = null

        if (current.isCompleted && previous?.isCompleted != true) {
            if (previous != null && previous.stage == FiveRitesStage.ACTIVE_RITE) {
                events.add(FiveRitesEvent.RITE_COMPLETED)
            }
            events.add(FiveRitesEvent.SESSION_COMPLETED)
            return FiveRitesTransition(
                events = events,
                suggestedHaptic = GuidedHapticCue.RITE_COMPLETE,
                shouldPlayStartBell = false,
                shouldPlayIntermediateBell = false,
                shouldPlayEndBell = true,
                ttsCue = FiveRitesTtsCue.SessionComplete
            )
        }

        if (previous == null) {
            events.add(FiveRitesEvent.SESSION_STARTED)
            if (current.stage == FiveRitesStage.ACTIVE_RITE) {
                events.add(FiveRitesEvent.RITE_STARTED)
                if (!current.isTimedRite && current.currentRep > 0) {
                    events.add(FiveRitesEvent.REP_STARTED)
                }
                playStartBell = true
                suggestedHaptic = GuidedHapticCue.RITE_REP_BEAT
                ttsCue = FiveRitesTtsCue.StartRite(
                    rite = current.currentRite,
                    isTimed = current.isTimedRite,
                    targetReps = current.targetReps,
                    durationSec = if (current.isTimedRite) norm.riteOneDurationSec else 0
                )
                if (!current.isTimedRite && current.currentRep > 0) {
                    followUpTtsCue = FiveRitesTtsCue.CountRep(
                        rite = current.currentRite,
                        rep = current.currentRep,
                        isLastRep = current.currentRep == current.targetReps
                    )
                }
            }
            return FiveRitesTransition(
                events = events,
                suggestedHaptic = suggestedHaptic,
                shouldPlayStartBell = playStartBell,
                shouldPlayIntermediateBell = false,
                shouldPlayEndBell = false,
                ttsCue = ttsCue,
                followUpTtsCue = followUpTtsCue
            )
        }

        if (previous.stage == FiveRitesStage.ACTIVE_RITE && current.stage == FiveRitesStage.REST) {
            events.add(FiveRitesEvent.RITE_COMPLETED)
            events.add(FiveRitesEvent.REST_STARTED)
            playIntermediateBell = true
            suggestedHaptic = GuidedHapticCue.RITE_COMPLETE
            val upcoming = current.nextRite ?: current.currentRite
            ttsCue = FiveRitesTtsCue.RestBeforeRite(
                nextRite = upcoming,
                restSec = norm.restBetweenRitesSec
            )
        } else if (previous.stage == FiveRitesStage.REST && current.stage == FiveRitesStage.REST) {
            if (!previous.isRestPreparing && current.isRestPreparing) {
                events.add(FiveRitesEvent.REST_PREPARE_STARTED)
                suggestedHaptic = GuidedHapticCue.REST_PREPARE
                ttsCue = FiveRitesTtsCue.PrepareNextRite(
                    nextRite = current.nextRite ?: current.currentRite
                )
            }
        } else if (previous.stage == FiveRitesStage.REST && current.stage == FiveRitesStage.ACTIVE_RITE) {
            events.add(FiveRitesEvent.REST_ENDED)
            events.add(FiveRitesEvent.RITE_STARTED)
            if (!current.isTimedRite && current.currentRep > 0) {
                events.add(FiveRitesEvent.REP_STARTED)
            }
            suggestedHaptic = GuidedHapticCue.REST_END
            if (previous.isRestPreparing && !current.isTimedRite && current.currentRep > 0) {
                ttsCue = FiveRitesTtsCue.CountRep(
                    rite = current.currentRite,
                    rep = current.currentRep,
                    isLastRep = current.currentRep == current.targetReps
                )
            } else {
                ttsCue = FiveRitesTtsCue.StartRite(
                    rite = current.currentRite,
                    isTimed = current.isTimedRite,
                    targetReps = current.targetReps,
                    durationSec = if (current.isTimedRite) norm.riteOneDurationSec else 0
                )
                if (!current.isTimedRite && current.currentRep > 0) {
                    followUpTtsCue = FiveRitesTtsCue.CountRep(
                        rite = current.currentRite,
                        rep = current.currentRep,
                        isLastRep = current.currentRep == current.targetReps
                    )
                }
            }
        } else if (previous.stage == FiveRitesStage.ACTIVE_RITE &&
            current.stage == FiveRitesStage.ACTIVE_RITE &&
            previous.currentRite != current.currentRite
        ) {
            // Transizione diretta fra due riti quando restBetweenRitesSec == 0
            events.add(FiveRitesEvent.RITE_COMPLETED)
            events.add(FiveRitesEvent.RITE_STARTED)
            if (!current.isTimedRite && current.currentRep > 0) {
                events.add(FiveRitesEvent.REP_STARTED)
            }
            playIntermediateBell = true
            suggestedHaptic = GuidedHapticCue.RITE_COMPLETE
            ttsCue = FiveRitesTtsCue.StartRite(
                rite = current.currentRite,
                isTimed = current.isTimedRite,
                targetReps = current.targetReps,
                durationSec = if (current.isTimedRite) norm.riteOneDurationSec else 0
            )
            if (!current.isTimedRite && current.currentRep > 0) {
                followUpTtsCue = FiveRitesTtsCue.CountRep(
                    rite = current.currentRite,
                    rep = current.currentRep,
                    isLastRep = current.currentRep == current.targetReps
                )
            }
        } else if (current.stage == FiveRitesStage.ACTIVE_RITE && !current.isTimedRite) {
            if (current.currentRep > previous.currentRep) {
                events.add(FiveRitesEvent.REP_STARTED)
                suggestedHaptic = GuidedHapticCue.RITE_REP_BEAT
                ttsCue = FiveRitesTtsCue.CountRep(
                    rite = current.currentRite,
                    rep = current.currentRep,
                    isLastRep = current.currentRep == current.targetReps
                )
            } else if (current.currentRite != TibetanRite.RITE_1 &&
                previous.movementDirection == MovementDirection.TO_PEAK &&
                (current.movementDirection == MovementDirection.HOLD_PEAK ||
                    current.movementDirection == MovementDirection.TO_START)
            ) {
                events.add(FiveRitesEvent.REP_PEAK)
                suggestedHaptic = GuidedHapticCue.RITE_PHASE_PEAK
            }
        }

        return FiveRitesTransition(
            events = events,
            suggestedHaptic = suggestedHaptic,
            shouldPlayStartBell = playStartBell,
            shouldPlayIntermediateBell = playIntermediateBell,
            shouldPlayEndBell = false,
            ttsCue = ttsCue,
            followUpTtsCue = followUpTtsCue
        )
    }

    /**
     * Curva non lineare fluida per una ripetizione (0 -> 1 -> 0):
     * - 0.00..0.45: salita morbida cosine ease-in-out
     * - 0.45..0.55: breve tenuta al picco (1f)
     * - 0.55..0.95: ritorno controllato cosine ease-in-out
     * - 0.95..1.00: breve appoggio a riposo (0f)
     */
    internal fun computeRepMovementPhase(repProgress: Float): Float {
        val p = if (repProgress.isFinite()) repProgress.coerceIn(0f, 1f) else 0f
        return when {
            p < 0.45f -> cosineEaseInOut(p / 0.45f)
            p <= 0.55f -> 1f
            p < 0.95f -> 1f - cosineEaseInOut((p - 0.55f) / 0.40f)
            else -> 0f
        }.coerceIn(0f, 1f)
    }

    private fun computeMovementDirection(repProgress: Float): MovementDirection {
        val p = if (repProgress.isFinite()) repProgress.coerceIn(0f, 1f) else 0f
        return when {
            p < 0.45f -> MovementDirection.TO_PEAK
            p <= 0.55f -> MovementDirection.HOLD_PEAK
            else -> MovementDirection.TO_START
        }
    }

    private fun cosineEaseInOut(t: Float): Float {
        val clamped = if (t.isFinite()) t.coerceIn(0f, 1f) else 0f
        return (0.5 - 0.5 * cos(clamped.toDouble() * PI)).toFloat().coerceIn(0f, 1f)
    }
}
