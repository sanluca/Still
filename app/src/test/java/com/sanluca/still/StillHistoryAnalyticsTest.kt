package com.sanluca.still

import com.sanluca.still.core.PracticeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StillHistoryAnalyticsTest {

    private val utcZone = ZoneOffset.UTC

    private fun entry(
        startEpochSec: Long,
        durationMinutes: Int,
        practiceMode: PracticeMode = PracticeMode.MEDITATION,
        source: SessionSource? = null,
        steps: Int? = null,
        note: String? = null,
        groupId: String? = null,
        avgBpm: Int? = null,
        startBpm: Int? = null,
        endBpm: Int? = null
    ): SessionLogEntry {
        val endEpochSec = startEpochSec + durationMinutes * 60L
        return SessionLogEntry(
            id = startEpochSec * 1000L,
            dateFormatted = "01/01/2026 08:00",
            durationMinutes = durationMinutes,
            startEpochSec = startEpochSec,
            endEpochSec = endEpochSec,
            rawString = "$startEpochSec|$durationMinutes|$startEpochSec|$endEpochSec|0|0|${avgBpm ?: 0}|${practiceMode.id}",
            avgBpm = avgBpm,
            startBpm = startBpm,
            endBpm = endBpm,
            practiceMode = practiceMode,
            source = source,
            steps = steps,
            note = note,
            groupId = groupId
        )
    }

    @Test
    fun groupHistoryEntries_mergesContiguousFiveRitesAndMeditationWithoutGroupId() {
        val rites = entry(
            startEpochSec = 1_700_000_000L,
            durationMinutes = 10,
            practiceMode = PracticeMode.FIVE_RITES,
            source = SessionSource.PHONE
        )
        val meditation = entry(
            startEpochSec = rites.endEpochSec,
            durationMinutes = 15,
            practiceMode = PracticeMode.MEDITATION,
            source = SessionSource.PHONE
        )

        val grouped = groupHistoryEntriesForDisplay(listOf(meditation, rites), descending = true)

        assertEquals(1, grouped.size)
        val chained = grouped.single() as HistoryDisplayItem.Chained
        assertEquals(rites, chained.first)
        assertEquals(meditation, chained.second)
        assertEquals(25, chained.totalMinutes)
        assertEquals(rites.startEpochSec, chained.startEpochSec)
        assertEquals(meditation.endEpochSec, chained.endEpochSec)
        assertEquals(SessionSource.PHONE, chained.source)
    }

    @Test
    fun groupHistoryEntries_mergesMatchingNonNullGroupId() {
        val rites = entry(
            startEpochSec = 1_700_010_000L,
            durationMinutes = 12,
            practiceMode = PracticeMode.FIVE_RITES,
            source = SessionSource.WATCH,
            groupId = "chain-42"
        )
        // Even with a 2-second gap, shared groupId merges them
        val meditation = entry(
            startEpochSec = rites.endEpochSec + 2L,
            durationMinutes = 20,
            practiceMode = PracticeMode.MEDITATION,
            source = SessionSource.WATCH,
            groupId = "chain-42"
        )

        val grouped = groupHistoryEntriesForDisplay(listOf(rites, meditation), descending = false)

        assertEquals(1, grouped.size)
        val chained = grouped.single() as HistoryDisplayItem.Chained
        assertEquals(32, chained.totalMinutes)
        assertEquals(SessionSource.WATCH, chained.source)
    }

    @Test
    fun groupHistoryEntries_doesNotMergeNonContiguousOrSamePracticeWithoutGroupId() {
        val rites = entry(
            startEpochSec = 1_700_020_000L,
            durationMinutes = 10,
            practiceMode = PracticeMode.FIVE_RITES
        )
        val laterMeditation = entry(
            startEpochSec = rites.endEpochSec + 60L,
            durationMinutes = 15,
            practiceMode = PracticeMode.MEDITATION
        )
        val backToBackMeditation = entry(
            startEpochSec = laterMeditation.endEpochSec,
            durationMinutes = 10,
            practiceMode = PracticeMode.MEDITATION
        )

        val grouped = groupHistoryEntriesForDisplay(
            listOf(rites, laterMeditation, backToBackMeditation),
            descending = true
        )

        assertEquals(3, grouped.size)
        assertTrue(grouped.all { it is HistoryDisplayItem.Single })
        // Descending order check
        assertEquals(backToBackMeditation.startEpochSec, grouped[0].startEpochSec)
        assertEquals(laterMeditation.startEpochSec, grouped[1].startEpochSec)
        assertEquals(rites.startEpochSec, grouped[2].startEpochSec)
    }

    @Test
    fun groupHistoryEntries_preservesSingleLegacyEntryWithNullSource() {
        val legacy = entry(
            startEpochSec = 1_700_030_000L,
            durationMinutes = 20,
            practiceMode = PracticeMode.MEDITATION,
            source = null
        )

        val grouped = groupHistoryEntriesForDisplay(listOf(legacy))

        assertEquals(1, grouped.size)
        val single = grouped.single() as HistoryDisplayItem.Single
        assertEquals(legacy, single.entry)
        assertNull(single.entry.source)
    }

    @Test
    fun summaryMetricsAndBreakdown_countChainedPairAsOneLogicalSessionWithExactSegmentMinutes() {
        val rites = entry(
            startEpochSec = 1_700_040_000L,
            durationMinutes = 10,
            practiceMode = PracticeMode.FIVE_RITES,
            avgBpm = 74
        )
        val meditation = entry(
            startEpochSec = rites.endEpochSec,
            durationMinutes = 15,
            practiceMode = PracticeMode.MEDITATION,
            avgBpm = 62
        )
        val breathing = entry(
            startEpochSec = 1_700_100_000L,
            durationMinutes = 5,
            practiceMode = PracticeMode.BREATHING,
            avgBpm = 65
        )
        val all = listOf(rites, meditation, breathing)

        val metrics = computeHistorySummaryMetrics(all)
        assertEquals(30, metrics.totalMinutes)
        assertEquals(2, metrics.logicalSessionCount)
        assertEquals(67, metrics.avgBpm)

        val breakdown = computePracticeBreakdown(all)
        assertEquals(3, breakdown.size)
        assertEquals(PracticeMode.MEDITATION, breakdown[0].practiceMode)
        assertEquals(15, breakdown[0].minutes)
        assertEquals(50, breakdown[0].percentage)
        assertEquals(PracticeMode.BREATHING, breakdown[1].practiceMode)
        assertEquals(5, breakdown[1].minutes)
        assertEquals(17, breakdown[1].percentage)
        assertEquals(PracticeMode.FIVE_RITES, breakdown[2].practiceMode)
        assertEquals(10, breakdown[2].minutes)
        assertEquals(33, breakdown[2].percentage)
    }

    @Test
    fun filterHistoryEntries_filtersEachPracticeIndependently() {
        val rites = entry(1_700_040_000L, 10, PracticeMode.FIVE_RITES)
        val meditation = entry(rites.endEpochSec, 15, PracticeMode.MEDITATION)
        val breathing = entry(1_700_080_000L, 7, PracticeMode.BREATHING)
        val all = listOf(rites, meditation, breathing)

        assertEquals(3, filterHistoryEntries(all, HistoryPracticeFilter.ALL).size)
        assertEquals(listOf(meditation), filterHistoryEntries(all, HistoryPracticeFilter.MEDITATION))
        assertEquals(listOf(breathing), filterHistoryEntries(all, HistoryPracticeFilter.BREATHING))
        assertEquals(listOf(rites), filterHistoryEntries(all, HistoryPracticeFilter.FIVE_RITES))
    }

    @Test
    fun fourWeekChartBuckets_handlesEmptyHistoryAndExactDayBoundaries() {
        val today = LocalDate.of(2026, 6, 28)

        val emptyBuckets = computeFourWeekChartBuckets(emptyList(), today = today, zone = utcZone)
        assertEquals(4, emptyBuckets.size)
        assertTrue(emptyBuckets.all { it.totalMinutes == 0 })
        assertEquals(LocalDate.of(2026, 6, 1), emptyBuckets[0].weekStartDate)
        assertEquals(LocalDate.of(2026, 6, 7), emptyBuckets[0].weekEndDate)
        assertEquals(LocalDate.of(2026, 6, 22), emptyBuckets[3].weekStartDate)
        assertEquals(LocalDate.of(2026, 6, 28), emptyBuckets[3].weekEndDate)

        fun epochAtNoon(date: LocalDate): Long =
            date.atTime(12, 0).toEpochSecond(utcZone)

        val entries = listOf(
            // Out of range (28 days ago -> excluded)
            entry(epochAtNoon(today.minusDays(28)), 99, PracticeMode.MEDITATION),
            // Bucket 0: 27 days ago (oldest included day)
            entry(epochAtNoon(today.minusDays(27)), 10, PracticeMode.MEDITATION),
            // Bucket 1: 14 days ago
            entry(epochAtNoon(today.minusDays(14)), 20, PracticeMode.BREATHING),
            // Bucket 2: 7 days ago
            entry(epochAtNoon(today.minusDays(7)), 15, PracticeMode.FIVE_RITES),
            // Bucket 3: 6 days ago + today
            entry(epochAtNoon(today.minusDays(6)), 12, PracticeMode.MEDITATION),
            entry(epochAtNoon(today), 18, PracticeMode.MEDITATION),
            // Future date -> excluded
            entry(epochAtNoon(today.plusDays(1)), 50, PracticeMode.MEDITATION)
        )

        val buckets = computeFourWeekChartBuckets(entries, today = today, zone = utcZone)
        assertEquals(listOf(10, 20, 15, 30), buckets.map { it.totalMinutes })

        val meditationOnly = filterHistoryEntries(entries, HistoryPracticeFilter.MEDITATION)
        val filteredBuckets = computeFourWeekChartBuckets(meditationOnly, today = today, zone = utcZone)
        assertEquals(listOf(10, 0, 0, 30), filteredBuckets.map { it.totalMinutes })
    }

    @Test
    fun groupDisplayItemsByDate_ordersNewestDateFirstAndAggregatesDayTotals() {
        val day1 = LocalDate.of(2026, 6, 20)
        val day2 = LocalDate.of(2026, 6, 22)
        val day1RitesStart = day1.atTime(8, 0).toEpochSecond(utcZone)
        val day1Rites = entry(day1RitesStart, 10, PracticeMode.FIVE_RITES)
        val day1Med = entry(day1Rites.endEpochSec, 15, PracticeMode.MEDITATION)
        val day2Breath = entry(day2.atTime(9, 0).toEpochSecond(utcZone), 8, PracticeMode.BREATHING)

        val sections = groupDisplayItemsByDate(
            listOf(day1Rites, day1Med, day2Breath),
            zone = utcZone
        )

        assertEquals(2, sections.size)
        assertEquals(day2, sections[0].date)
        assertEquals(8, sections[0].totalMinutes)
        assertEquals(1, sections[0].items.size)
        assertTrue(sections[0].items.single() is HistoryDisplayItem.Single)

        assertEquals(day1, sections[1].date)
        assertEquals(25, sections[1].totalMinutes)
        assertEquals(1, sections[1].items.size)
        assertTrue(sections[1].items.single() is HistoryDisplayItem.Chained)
    }

    @Test
    fun computeHistorySummaryMetrics_countsIdenticalBpmOfChainedPairOnlyOnce() {
        val rites = entry(
            startEpochSec = 1_700_000_000L,
            durationMinutes = 10,
            practiceMode = PracticeMode.FIVE_RITES,
            avgBpm = 70,
            startBpm = 72,
            endBpm = 68
        )
        val meditation = entry(
            startEpochSec = rites.endEpochSec,
            durationMinutes = 15,
            practiceMode = PracticeMode.MEDITATION,
            avgBpm = 70,
            startBpm = 72,
            endBpm = 68
        )
        val single = entry(
            startEpochSec = 1_700_100_000L,
            durationMinutes = 10,
            practiceMode = PracticeMode.BREATHING,
            avgBpm = 60
        )

        val metrics = computeHistorySummaryMetrics(listOf(rites, meditation, single))

        // Coppia concatenata contata una volta sola: (70 + 60) / 2 = 65 (e non (70 + 70 + 60) / 3 = 67)
        assertEquals(65, metrics.avgBpm)
        assertEquals(2, metrics.logicalSessionCount)
        assertEquals(35, metrics.totalMinutes)
    }

    @Test
    fun computeHistorySummaryMetrics_keepsBothSegmentsWhenChainedBpmDiffers() {
        val rites = entry(
            startEpochSec = 1_700_000_000L,
            durationMinutes = 10,
            practiceMode = PracticeMode.FIVE_RITES,
            avgBpm = 70
        )
        val meditation = entry(
            startEpochSec = rites.endEpochSec,
            durationMinutes = 15,
            practiceMode = PracticeMode.MEDITATION,
            avgBpm = 80
        )
        val single = entry(
            startEpochSec = 1_700_100_000L,
            durationMinutes = 10,
            practiceMode = PracticeMode.BREATHING,
            avgBpm = 60
        )

        val metrics = computeHistorySummaryMetrics(listOf(rites, meditation, single))

        assertEquals(70, metrics.avgBpm) // (70 + 80 + 60) / 3
    }

    @Test
    fun computeHistorySummaryMetrics_dedupsChainedBpmByGroupIdAndIgnoresMissingBpm() {
        val first = entry(
            startEpochSec = 1_700_000_000L,
            durationMinutes = 10,
            practiceMode = PracticeMode.FIVE_RITES,
            groupId = "grp-1",
            startBpm = 66,
            endBpm = 62
        )
        val second = entry(
            startEpochSec = first.endEpochSec,
            durationMinutes = 20,
            practiceMode = PracticeMode.MEDITATION,
            groupId = "grp-1",
            startBpm = 66,
            endBpm = 62
        )
        val noBpmChain1 = entry(1_700_200_000L, 5, PracticeMode.FIVE_RITES)
        val noBpmChain2 = entry(noBpmChain1.endEpochSec, 5, PracticeMode.MEDITATION)

        val withBpm = computeHistorySummaryMetrics(listOf(first, second, noBpmChain1, noBpmChain2))
        assertEquals(64, withBpm.avgBpm) // un solo valore: (66 + 62) / 2

        val withoutBpm = computeHistorySummaryMetrics(listOf(noBpmChain1, noBpmChain2))
        assertNull(withoutBpm.avgBpm)
    }
}
