package com.sanluca.still

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class HourglassGeometryProfileTest {

    @Test
    fun closedGlassProfile_hasExactPolesSymmetryAndUnitNormals() {
        val profile = HourglassGeometryProfile.buildClosedGlassProfile()
        val n = profile.profileR.size
        assertTrue("Profile should contain enough rings for smooth curves", n >= 60)

        // Exact closed bottom & top poles with exact vertical normals (0, +-1)
        assertEquals(HourglassGeometryProfile.POLE_RADIUS, profile.profileR.first(), 1e-6f)
        assertEquals(-HourglassGeometryProfile.BULB_HALF_HEIGHT, profile.profileY.first(), 1e-6f)
        assertEquals(0f, profile.profileNr.first(), 1e-6f)
        assertEquals(-1f, profile.profileNy.first(), 1e-6f)

        assertEquals(HourglassGeometryProfile.POLE_RADIUS, profile.profileR.last(), 1e-6f)
        assertEquals(HourglassGeometryProfile.BULB_HALF_HEIGHT, profile.profileY.last(), 1e-6f)
        assertEquals(0f, profile.profileNr.last(), 1e-6f)
        assertEquals(1f, profile.profileNy.last(), 1e-6f)

        // Monotonic Y, unit-length normals, and exact top/bottom symmetry
        for (i in 0 until n) {
            val r = profile.profileR[i]
            val y = profile.profileY[i]
            val nr = profile.profileNr[i]
            val ny = profile.profileNy[i]

            assertTrue("Non-finite value at ring $i", r.isFinite() && y.isFinite() && nr.isFinite() && ny.isFinite())
            val normLen = sqrt(nr * nr + ny * ny)
            assertEquals("Normal at ring $i must be unit length", 1f, normLen, 1e-4f)

            if (i > 0) {
                assertTrue(
                    "Profile Y must be monotonically non-decreasing at ring $i",
                    y >= profile.profileY[i - 1] - 1e-6f
                )
            }

            val mirror = n - 1 - i
            assertEquals("Symmetric radius at ring $i", r, profile.profileR[mirror], 1e-4f)
            assertEquals("Symmetric Y at ring $i", -y, profile.profileY[mirror], 1e-4f)
            assertEquals("Symmetric radial normal at ring $i", nr, profile.profileNr[mirror], 1e-4f)
            assertEquals("Anti-symmetric Y normal at ring $i", -ny, profile.profileNy[mirror], 1e-4f)
        }
    }

    @Test
    fun innerSandRadius_maintainsClearanceInsideOuterGlassAcrossEntireCavity() {
        val steps = 200
        var minClearance = Float.MAX_VALUE
        for (i in 0..steps) {
            val y = (i.toFloat() / steps) * HourglassGeometryProfile.CAVITY_HALF_HEIGHT
            val outer = HourglassGeometryProfile.outerBulbRadius(y)
            val inner = HourglassGeometryProfile.innerSandRadius(y)
            val clearance = outer - inner
            if (clearance < minClearance) minClearance = clearance
            assertTrue(
                "Sand radius ($inner) must stay strictly inside outer glass ($outer) at y=$y",
                clearance >= HourglassGeometryProfile.WALL_THICKNESS - 1e-4f
            )
        }
        assertTrue("Minimum radial clearance should be at least wall thickness", minClearance >= 0.0175f)
    }

    @Test
    fun upperSandAndFunnel_stayStrictlyInsideClosedGlassForAllFractions() {
        val maxUpperTop = HourglassGeometryProfile.computeUpperSandTopY(1f)
        val cavityCeiling = HourglassGeometryProfile.CAVITY_HALF_HEIGHT
        assertTrue(
            "Max upper sand Y ($maxUpperTop) must remain well below inner ceiling ($cavityCeiling)",
            maxUpperTop < cavityCeiling - 0.08f
        )

        val fractions = listOf(0.005f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1.0f)
        for (f in fractions) {
            val sandTopY = HourglassGeometryProfile.computeUpperSandTopY(f)
            assertTrue(sandTopY <= HourglassGeometryProfile.MAX_UPPER_SAND_Y + 1e-6f)
            assertTrue(sandTopY >= HourglassGeometryProfile.UPPER_SAND_MIN_Y + 0.02f)

            val topRimR = HourglassGeometryProfile.innerSandRadius(sandTopY)
            val outerRAtTop = HourglassGeometryProfile.outerBulbRadius(sandTopY)
            assertTrue("Upper sand rim must clear glass at f=$f", outerRAtTop - topRimR >= HourglassGeometryProfile.WALL_THICKNESS)

            val funnelDepth = (0.115f * sin(f * PI).toFloat() + 0.032f * (1f - f))
                .coerceAtMost(sandTopY - HourglassGeometryProfile.UPPER_SAND_MIN_Y - 0.008f)
                .coerceAtLeast(0.014f)
            for (k in 0..7) {
                val capFrac = 1f - k / 7f
                val y = sandTopY - (1f - capFrac * capFrac).pow(1.35f) * funnelDepth
                val r = (topRimR * capFrac).coerceAtMost(HourglassGeometryProfile.innerSandRadius(y) * 0.995f)
                assertTrue(
                    "Upper funnel point (r=$r, y=$y) must stay inside outer glass at f=$f",
                    r < HourglassGeometryProfile.outerBulbRadius(y) - 0.015f
                )
            }
        }
    }

    @Test
    fun lowerSandAndGrains_stayStrictlyInsideClosedGlassAndAboveGroundShadow() {
        val (emptyFloorY, _) = HourglassGeometryProfile.computeLowerSandHeights(0f)
        val outerBottomY = HourglassGeometryProfile.buildClosedGlassProfile().profileY.first()
        assertTrue(
            "Lower sand floor ($emptyFloorY) must stay above outer glass bottom ($outerBottomY) by solid base thickness",
            emptyFloorY > outerBottomY + HourglassGeometryProfile.BASE_GLASS_THICKNESS
        )
        assertTrue(
            "Ground shadow disc must sit cleanly below outer glass bottom without z-fighting",
            HourglassGeometryProfile.GROUND_SHADOW_Y < outerBottomY - 0.004f
        )

        val fractions = listOf(0.005f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1.0f)
        for (bf in fractions) {
            val (sideWallY, moundPeakY) = HourglassGeometryProfile.computeLowerSandHeights(bf)
            assertTrue("sideWallY >= floor at bf=$bf", sideWallY >= HourglassGeometryProfile.LOWER_SAND_FLOOR_Y - 1e-6f)
            assertTrue("moundPeakY <= neck clearance at bf=$bf", moundPeakY <= -0.045f + 1e-6f)

            val rimR = HourglassGeometryProfile.innerSandRadius(abs(sideWallY))
            for (k in 0..7) {
                val capFrac = 1f - k / 7f
                val rawR = (rimR * capFrac).coerceAtLeast(HourglassGeometryProfile.POLE_RADIUS)
                val y = HourglassGeometryProfile.coneSurfaceYAt(rawR, sideWallY, moundPeakY)
                val clampedR = rawR.coerceAtMost(HourglassGeometryProfile.innerSandRadius(abs(y)) * 0.99f)
                assertTrue(
                    "Lower cone point (r=$clampedR, y=$y) must clear outer glass at bf=$bf",
                    clampedR < HourglassGeometryProfile.outerBulbRadius(abs(y)) - 0.015f
                )
            }
        }

        // Verify max-radius falling grain stays inside glass even with its own 3D radius added
        val maxGrainRadius = 0.0128f
        val steps = 100
        for (i in 0..steps) {
            val minY = HourglassGeometryProfile.LOWER_SAND_FLOOR_Y + maxGrainRadius
            val gy = minY + (i.toFloat() / steps) * (-0.008f - minY)
            val maxGrainCenterR = (HourglassGeometryProfile.innerSandRadius(abs(gy)) - maxGrainRadius)
                .coerceAtLeast(0f) * 0.94f
            val outerEdgeOfGrain = maxGrainCenterR + maxGrainRadius
            assertTrue(
                "Falling grain outer edge ($outerEdgeOfGrain) must stay inside outer glass at y=$gy",
                outerEdgeOfGrain < HourglassGeometryProfile.outerBulbRadius(abs(gy)) - 0.015f
            )
        }
    }
}
