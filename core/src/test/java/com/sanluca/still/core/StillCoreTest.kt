package com.sanluca.still.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class StillCoreTest {

    @Test
    fun bellSound_hasThirteenUniqueEntriesAndDistinctCodes() {
        val entries = BellSound.entries
        assertEquals(13, entries.size)
        assertEquals(entries.size, entries.map { it.code }.toSet().size)
        assertEquals(entries.size, entries.map { it.rawResId }.toSet().size)
        assertEquals(entries.size, entries.map { it.labelRes }.toSet().size)

        // Ensure pairwise distance prevents any tolerance overlap (regression guard for 1001..1004 bug)
        for (i in entries.indices) {
            for (j in i + 1 until entries.size) {
                val distance = abs(entries[i].code - entries[j].code)
                assertTrue(
                    "Codes too close: ${entries[i]} (${entries[i].code}) vs ${entries[j]} (${entries[j].code})",
                    distance > 1.0
                )
            }
        }
    }

    @Test
    fun bellSound_fromCode_roundTripsExactAndFloatValues() {
        for (bell in BellSound.entries) {
            assertEquals(bell, BellSound.fromCode(bell.code))
            val floatRoundTrip = bell.code.toFloat().toDouble()
            assertEquals(bell, BellSound.fromCode(floatRoundTrip))
        }
    }

    @Test
    fun bellSound_fromCode_handlesToleranceLegacyAndInvalidValues() {
        assertEquals(BellSound.CLASSIC_BOWL, BellSound.fromCode(432.49))
        assertEquals(BellSound.TEMPLE_BOWL, BellSound.fromCode(432.51, defaultBell = BellSound.TEMPLE_BOWL))
        assertEquals(BellSound.PURE_BELL, BellSound.fromCode(2500.1))
        assertEquals(BellSound.PURE_BELL, BellSound.fromCode(3200.0))
        assertEquals(BellSound.MONK_GONG, BellSound.fromCode(Double.NaN, defaultBell = BellSound.MONK_GONG))
        assertEquals(BellSound.MONK_GONG, BellSound.fromCode(Double.POSITIVE_INFINITY, defaultBell = BellSound.MONK_GONG))
        assertEquals(BellSound.MONK_GONG, BellSound.fromCode(Double.NEGATIVE_INFINITY, defaultBell = BellSound.MONK_GONG))
        assertEquals(BellSound.CLASSIC_BOWL, BellSound.fromCode(999.0))
    }

    @Test
    fun formatTime_formatsMinutesAndSeconds() {
        assertEquals("00:00", formatTime(0))
        assertEquals("00:05", formatTime(5))
        assertEquals("00:59", formatTime(59))
        assertEquals("01:00", formatTime(60))
        assertEquals("05:00", formatTime(300))
        assertEquals("10:00", formatTime(600))
        assertEquals("61:01", formatTime(3661))
    }

    @Test
    fun alertModeConstants_haveExpectedValues() {
        assertEquals(0, ALERT_MODE_BOTH)
        assertEquals(1, ALERT_MODE_SOUND)
        assertEquals(2, ALERT_MODE_VIBRATION)
    }

    @Test
    fun buildFallbackGongTimings_supportsOneTwoAndThreeStrikesWithClamping() {
        org.junit.Assert.assertArrayEquals(longArrayOf(0L, 220L), buildFallbackGongTimings(1))
        org.junit.Assert.assertArrayEquals(longArrayOf(0L, 220L, 750L, 220L), buildFallbackGongTimings(2))
        org.junit.Assert.assertArrayEquals(longArrayOf(0L, 220L, 750L, 220L, 750L, 220L), buildFallbackGongTimings(3))
        org.junit.Assert.assertArrayEquals(longArrayOf(0L, 220L), buildFallbackGongTimings(0))
        org.junit.Assert.assertArrayEquals(longArrayOf(0L, 220L, 750L, 220L, 750L, 220L), buildFallbackGongTimings(9))
    }

    @Test
    fun splitChainedSessionSegments_normalSession_returnsSingleUnchangedSegment() {
        val end = 1_700_001_000L
        val meditation = splitChainedSessionSegments(
            practiceMode = PracticeMode.MEDITATION,
            isChainedMeditation = false,
            totalDurationSec = 600,
            guidedActualElapsedMs = 0L,
            meditationElapsedSec = 0,
            endEpochSec = end
        )
        assertEquals(
            listOf(SessionSegment(PracticeMode.MEDITATION, 600, end - 600L, end)),
            meditation
        )

        val ritesOnly = splitChainedSessionSegments(
            practiceMode = PracticeMode.FIVE_RITES,
            isChainedMeditation = false,
            totalDurationSec = 180,
            guidedActualElapsedMs = 180_500L,
            meditationElapsedSec = 0,
            endEpochSec = end
        )
        assertEquals(
            listOf(SessionSegment(PracticeMode.FIVE_RITES, 180, end - 180L, end)),
            ritesOnly
        )

        val tooShort = splitChainedSessionSegments(
            practiceMode = PracticeMode.MEDITATION,
            isChainedMeditation = false,
            totalDurationSec = 9,
            guidedActualElapsedMs = 0L,
            meditationElapsedSec = 0,
            endEpochSec = end
        )
        assertTrue(tooShort.isEmpty())
    }

    @Test
    fun splitChainedSessionSegments_completeChainedFiveRites_returnsTwoContiguousSegments() {
        val end = 1_700_001_000L
        val segments = splitChainedSessionSegments(
            practiceMode = PracticeMode.FIVE_RITES,
            isChainedMeditation = true,
            totalDurationSec = 810,
            guidedActualElapsedMs = 180_700L, // 180s reali (coerente con floor /1000L)
            meditationElapsedSec = 630,       // 600s + 30s overtime
            endEpochSec = end
        )

        assertEquals(2, segments.size)
        val rites = segments[0]
        val meditation = segments[1]
        assertEquals(PracticeMode.FIVE_RITES, rites.practiceMode)
        assertEquals(180, rites.durationSec)
        assertEquals(end - 810L, rites.startEpochSec)
        assertEquals(end - 630L, rites.endEpochSec)

        assertEquals(PracticeMode.MEDITATION, meditation.practiceMode)
        assertEquals(630, meditation.durationSec)
        assertEquals(end - 630L, meditation.startEpochSec)
        assertEquals(end, meditation.endEpochSec)

        // Contiguità esatta senza sovrapposizioni
        assertEquals(rites.endEpochSec, meditation.startEpochSec)
        assertEquals(rites.durationSec.toLong(), rites.endEpochSec - rites.startEpochSec)
        assertEquals(meditation.durationSec.toLong(), meditation.endEpochSec - meditation.startEpochSec)
    }

    @Test
    fun splitChainedSessionSegments_enforcesMinThresholdPerSegmentIndependently() {
        val end = 1_700_001_000L

        // Interruzione a <10s nella meditazione -> salva solo FIVE_RITES
        val onlyRites = splitChainedSessionSegments(
            practiceMode = PracticeMode.FIVE_RITES,
            isChainedMeditation = true,
            totalDurationSec = 185,
            guidedActualElapsedMs = 180_000L,
            meditationElapsedSec = 5,
            endEpochSec = end
        )
        assertEquals(
            listOf(SessionSegment(PracticeMode.FIVE_RITES, 180, end - 185L, end - 5L)),
            onlyRites
        )

        // Riti saltati in <10s ma meditazione >=10s -> salva solo MEDITATION
        val onlyMeditation = splitChainedSessionSegments(
            practiceMode = PracticeMode.FIVE_RITES,
            isChainedMeditation = true,
            totalDurationSec = 304,
            guidedActualElapsedMs = 4_900L,
            meditationElapsedSec = 300,
            endEpochSec = end
        )
        assertEquals(
            listOf(SessionSegment(PracticeMode.MEDITATION, 300, end - 300L, end)),
            onlyMeditation
        )

        // Entrambi <10s (anche se somma >= 10s) -> nessun record salvato
        val neither = splitChainedSessionSegments(
            practiceMode = PracticeMode.FIVE_RITES,
            isChainedMeditation = true,
            totalDurationSec = 12,
            guidedActualElapsedMs = 6_000L,
            meditationElapsedSec = 6,
            endEpochSec = end
        )
        assertTrue(neither.isEmpty())
    }
}
