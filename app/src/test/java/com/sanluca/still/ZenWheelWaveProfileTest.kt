package com.sanluca.still

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ZenWheelWaveProfileTest {

    @Test
    fun waveEnvelope_vanishesExactlyAtLoopBoundaries() {
        assertEquals(0.0, ZenWheelWaveProfile.waveTimeEnvelope(0.0), 1e-12)
        assertEquals(0.0, ZenWheelWaveProfile.waveTimeEnvelope(1.0), 1e-12)
        assertTrue(ZenWheelWaveProfile.waveTimeEnvelope(0.35) > 0.7)

        for (i in 0..40) {
            val r = i / 40.0
            val start = ZenWheelWaveProfile.evaluatePrimaryTrain(r, 0.0)
            val end = ZenWheelWaveProfile.evaluatePrimaryTrain(r, 1.0)
            assertEquals("Height at phase=0 must be 0 (r=$r)", 0.0, start.height, 1e-12)
            assertEquals("Slope at phase=0 must be 0 (r=$r)", 0.0, start.dhdr, 1e-12)
            assertEquals("Height at phase=1 must be 0 (r=$r)", 0.0, end.height, 1e-12)
            assertEquals("Slope at phase=1 must be 0 (r=$r)", 0.0, end.dhdr, 1e-12)
        }
    }

    @Test
    fun waveProfile_isFiniteAcrossEntireDomainIncludingOrigin() {
        for (pIdx in 0..50) {
            val phase = pIdx / 50.0
            for (rIdx in 0..50) {
                val r = rIdx / 50.0
                val sample = ZenWheelWaveProfile.evaluatePrimaryTrain(r, phase)
                assertTrue("Height finite at r=$r, phase=$phase", sample.height.isFinite())
                assertTrue("dhdr finite at r=$r, phase=$phase", sample.dhdr.isFinite())
                assertTrue("crestFocus finite at r=$r, phase=$phase", sample.crestFocus.isFinite())
                assertTrue("crestFocus non-negative at r=$r, phase=$phase", sample.crestFocus >= 0.0)
            }
        }
    }

    @Test
    fun radialEnergyDecay_decreasesStrictlyWithRadius() {
        var prev = ZenWheelWaveProfile.radialEnergyDecay(0.0)
        for (i in 1..100) {
            val r = i / 100.0
            val cur = ZenWheelWaveProfile.radialEnergyDecay(r)
            assertTrue("Radial decay must stay positive at r=$r", cur > 0.0)
            assertTrue("Radial decay must decrease strictly at r=$r ($cur < $prev)", cur < prev)
            prev = cur
        }
    }

    @Test
    fun analyticDerivative_matchesCentralFiniteDifferenceAcrossPhasesAndRadii() {
        val eps = 1e-5
        val phases = listOf(0.04, 0.10, 0.25, 0.50, 0.72, 0.86)
        val radii = listOf(0.03, 0.08, 0.20, 0.38, 0.55, 0.68, 0.80, 0.91, 0.96)

        for (phase in phases) {
            for (r in radii) {
                val analytic = ZenWheelWaveProfile.evaluatePrimaryTrain(r, phase).dhdr
                val hPlus = ZenWheelWaveProfile.evaluatePrimaryTrain(r + eps, phase).height
                val hMinus = ZenWheelWaveProfile.evaluatePrimaryTrain(r - eps, phase).height
                val numeric = (hPlus - hMinus) / (2.0 * eps)
                val diff = abs(analytic - numeric)
                assertTrue(
                    "Analytic dh/dr ($analytic) must match numerical ($numeric) at r=$r, phase=$phase (diff=$diff)",
                    diff < 1e-4
                )
            }
        }
    }

    @Test
    fun advanceWrappedTime_preservesPhaseContinuityAfterTwoHours() {
        var t = 0.0
        val step = 1.0 / 60.0
        val totalSteps = 7500 * 60 // > 2 hours at 60 FPS
        repeat(totalSteps) {
            t = ZenWheelWaveProfile.advanceWrappedTime(t, step)
        }
        assertTrue("Wrapped time must stay in [0, WRAP_CYCLE_SEC)", t >= 0.0 && t < ZenWheelWaveProfile.WRAP_CYCLE_SEC)

        // Exact phase continuity across wrap boundary (420s = 20 * 21s = 10 * 42s)
        val beforeWrap = ZenWheelWaveProfile.advanceWrappedTime(ZenWheelWaveProfile.WRAP_CYCLE_SEC - 0.01, 0.0)
        val afterWrap = ZenWheelWaveProfile.advanceWrappedTime(beforeWrap, 0.02)
        val wavePhaseDelta = ((afterWrap % ZenWheelWaveProfile.WAVE_PERIOD_SEC) - (beforeWrap % ZenWheelWaveProfile.WAVE_PERIOD_SEC) + ZenWheelWaveProfile.WAVE_PERIOD_SEC) % ZenWheelWaveProfile.WAVE_PERIOD_SEC
        val breezePhaseDelta = ((afterWrap % ZenWheelWaveProfile.BREEZE_PERIOD_SEC) - (beforeWrap % ZenWheelWaveProfile.BREEZE_PERIOD_SEC) + ZenWheelWaveProfile.BREEZE_PERIOD_SEC) % ZenWheelWaveProfile.BREEZE_PERIOD_SEC
        assertEquals(0.02, wavePhaseDelta, 1e-9)
        assertEquals(0.02, breezePhaseDelta, 1e-9)
    }
}
