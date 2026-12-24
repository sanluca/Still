package com.sanluca.still.wear

import com.sanluca.still.core.PracticeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearTimerStateLogicTest {

    private data class IdleMeditationState(
        val selectedTimeInSeconds: Int,
        val timeLeftInSeconds: Int,
        val isTimerRunning: Boolean = false,
        val isOvertime: Boolean = false,
        val hasSessionStartTime: Boolean = false,
        val isChainedMeditation: Boolean = false,
        val isGuidedCompleted: Boolean = false,
        val guidedActualElapsedMs: Long = 0L,
        val practiceMode: PracticeMode = PracticeMode.MEDITATION
    ) {
        val isInitialState: Boolean
            get() = isWearTimerInitialState(
                isTimerRunning = isTimerRunning,
                isOvertime = isOvertime,
                hasSessionStartTime = hasSessionStartTime,
                isChainedMeditation = isChainedMeditation,
                isGuidedCompleted = isGuidedCompleted,
                guidedActualElapsedMs = guidedActualElapsedMs,
                practiceMode = practiceMode,
                selectedTimeInSeconds = selectedTimeInSeconds,
                timeLeftInSeconds = timeLeftInSeconds
            )

        fun applySelectionUpdate(newTime: Int): IdleMeditationState {
            val wasInitial = isInitialState
            val updatedTimeLeft = resolveTimeLeftAfterMeditationSelection(
                practiceMode = practiceMode,
                wasInitialState = wasInitial,
                newSelectedTimeInSeconds = newTime,
                currentTimeLeftInSeconds = timeLeftInSeconds
            )
            return copy(
                selectedTimeInSeconds = newTime,
                timeLeftInSeconds = updatedTimeLeft
            )
        }
    }

    @Test
    fun consecutivePlusAndMinusTaps_keepInitialStateAndSyncTimeLeft() {
        var state = IdleMeditationState(selectedTimeInSeconds = 300, timeLeftInSeconds = 300)
        assertTrue(state.isInitialState)

        // Consecutive +1m taps: 5m -> 6m -> 7m -> 8m
        for (expected in listOf(360, 420, 480)) {
            state = state.applySelectionUpdate(expected)
            assertEquals(expected, state.selectedTimeInSeconds)
            assertEquals(expected, state.timeLeftInSeconds)
            assertTrue("Expected isInitialState=true after + tap to $expected", state.isInitialState)
        }

        // Consecutive -1m taps: 8m -> 7m -> 6m -> 5m
        for (expected in listOf(420, 360, 300)) {
            state = state.applySelectionUpdate(expected)
            assertEquals(expected, state.selectedTimeInSeconds)
            assertEquals(expected, state.timeLeftInSeconds)
            assertTrue("Expected isInitialState=true after - tap to $expected", state.isInitialState)
        }
    }

    @Test
    fun unlimitedTransitions_60sToUnlimitedAndBack_keepInitialStateAndConsistentTimeLeft() {
        var state = IdleMeditationState(selectedTimeInSeconds = 60, timeLeftInSeconds = 60)
        assertTrue(state.isInitialState)

        // 60s -> ∞ (-1)
        state = state.applySelectionUpdate(-1)
        assertEquals(-1, state.selectedTimeInSeconds)
        assertEquals(0, state.timeLeftInSeconds)
        assertTrue(state.isInitialState)

        // ∞ (-1) -> 60s
        state = state.applySelectionUpdate(60)
        assertEquals(60, state.selectedTimeInSeconds)
        assertEquals(60, state.timeLeftInSeconds)
        assertTrue(state.isInitialState)

        // 60s -> 120s
        state = state.applySelectionUpdate(120)
        assertEquals(120, state.selectedTimeInSeconds)
        assertEquals(120, state.timeLeftInSeconds)
        assertTrue(state.isInitialState)
    }

    @Test
    fun updateTimeSelection_whenSessionPaused_doesNotOverwriteRemainingTime() {
        val paused = IdleMeditationState(
            selectedTimeInSeconds = 300,
            timeLeftInSeconds = 180,
            hasSessionStartTime = true
        )
        assertFalse(paused.isInitialState)

        val updated = paused.applySelectionUpdate(360)
        assertEquals(360, updated.selectedTimeInSeconds)
        assertEquals(180, updated.timeLeftInSeconds)
        assertFalse(updated.isInitialState)
    }

    @Test
    fun hasStartedWearSession_blocksUnstartedSessionAndAllowsAllActivePractices() {
        // Idle / unstarted session (even if timeLeft diverged) must NOT be saved
        assertFalse(
            hasStartedWearSession(
                hasSessionStartTime = false,
                isOvertime = false,
                isChainedMeditation = false,
                isGuidedCompleted = false,
                guidedActualElapsedMs = 0L
            )
        )

        // Standard meditation or guided session with sessionStartTime set
        assertTrue(
            hasStartedWearSession(
                hasSessionStartTime = true,
                isOvertime = false,
                isChainedMeditation = false,
                isGuidedCompleted = false,
                guidedActualElapsedMs = 0L
            )
        )

        // Overtime session
        assertTrue(
            hasStartedWearSession(
                hasSessionStartTime = false,
                isOvertime = true,
                isChainedMeditation = false,
                isGuidedCompleted = false,
                guidedActualElapsedMs = 0L
            )
        )

        // Guided Breathing / Five Rites with elapsed guided ms
        assertTrue(
            hasStartedWearSession(
                hasSessionStartTime = false,
                isOvertime = false,
                isChainedMeditation = false,
                isGuidedCompleted = false,
                guidedActualElapsedMs = 15_000L
            )
        )

        // Five Rites + chained meditation
        assertTrue(
            hasStartedWearSession(
                hasSessionStartTime = false,
                isOvertime = false,
                isChainedMeditation = true,
                isGuidedCompleted = false,
                guidedActualElapsedMs = 0L
            )
        )

        // Completed guided practice
        assertTrue(
            hasStartedWearSession(
                hasSessionStartTime = false,
                isOvertime = false,
                isChainedMeditation = false,
                isGuidedCompleted = true,
                guidedActualElapsedMs = 0L
            )
        )
    }
}
