package com.sanluca.still.wear

import com.sanluca.still.core.PracticeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WearPhoneSyncPayloadTest {

    @Test
    fun formatAndParseWatchSessionRaw_preservesLegacyMeditationFormats() {
        val rawNoHr = formatWatchSessionRaw(
            durationSec = 600,
            startEpochSec = 1773126000L,
            endEpochSec = 1773126600L
        )
        assertEquals("600|1773126000|1773126600", rawNoHr)
        val parsedNoHr = parseWatchSessionRaw(rawNoHr)
        assertNotNull(parsedNoHr)
        assertEquals(PracticeMode.MEDITATION, parsedNoHr!!.practiceMode)
        assertNull(parsedNoHr.avgBpm)

        val rawWithHr = formatWatchSessionRaw(
            durationSec = 600,
            startEpochSec = 1773126000L,
            endEpochSec = 1773126600L,
            startBpm = 72,
            endBpm = 64,
            avgBpm = 67
        )
        assertEquals("600|1773126000|1773126600|72|64|67", rawWithHr)
        val parsedWithHr = parseWatchSessionRaw(rawWithHr)
        assertNotNull(parsedWithHr)
        assertEquals(PracticeMode.MEDITATION, parsedWithHr!!.practiceMode)
        assertEquals(67, parsedWithHr.avgBpm)
    }

    @Test
    fun formatAndParseWatchSessionRaw_roundTripsBreathingAndFiveRites() {
        val breathingRaw = formatWatchSessionRaw(
            durationSec = 300,
            startEpochSec = 1773128000L,
            endEpochSec = 1773128300L,
            practiceMode = PracticeMode.BREATHING
        )
        assertEquals("300|1773128000|1773128300|0|0|0|breathing", breathingRaw)
        val parsedBreathing = parseWatchSessionRaw(breathingRaw)
        assertNotNull(parsedBreathing)
        assertEquals(PracticeMode.BREATHING, parsedBreathing!!.practiceMode)
        assertNull(parsedBreathing.startBpm)

        val ritesRaw = formatWatchSessionRaw(
            durationSec = 420,
            startEpochSec = 1773129000L,
            endEpochSec = 1773129420L,
            startBpm = 75,
            endBpm = 98,
            avgBpm = 88,
            practiceMode = PracticeMode.FIVE_RITES
        )
        assertEquals("420|1773129000|1773129420|75|98|88|five_rites", ritesRaw)
        val parsedRites = parseWatchSessionRaw(ritesRaw)
        assertNotNull(parsedRites)
        assertEquals(PracticeMode.FIVE_RITES, parsedRites!!.practiceMode)
        assertEquals(75, parsedRites.startBpm)
        assertEquals(98, parsedRites.endBpm)
        assertEquals(88, parsedRites.avgBpm)
    }

    @Test
    fun parseWatchSessionRaw_rejectsMalformedAndFiltersOutOfRangeBpm() {
        assertNull(parseWatchSessionRaw("invalid"))
        assertNull(parseWatchSessionRaw("0|1773126000|1773126600"))
        assertNull(parseWatchSessionRaw("600|1773126600|1773126000"))

        val parsed = parseWatchSessionRaw("300|1773126000|1773126300|10|300|65|unknown_mode")
        assertNotNull(parsed)
        assertNull(parsed!!.startBpm)
        assertNull(parsed.endBpm)
        assertEquals(65, parsed.avgBpm)
        assertEquals(PracticeMode.MEDITATION, parsed.practiceMode)
    }
}
