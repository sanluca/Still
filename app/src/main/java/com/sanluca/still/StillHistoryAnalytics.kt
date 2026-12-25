package com.sanluca.still

import com.sanluca.still.core.PracticeMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

internal enum class HistoryPracticeFilter {
    ALL,
    MEDITATION,
    BREATHING,
    FIVE_RITES
}

internal sealed interface HistoryDisplayItem {
    val startEpochSec: Long
    val endEpochSec: Long
    val totalMinutes: Int
    val entries: List<SessionLogEntry>
    val stableKey: String

    data class Single(val entry: SessionLogEntry) : HistoryDisplayItem {
        override val startEpochSec: Long get() = entry.startEpochSec
        override val endEpochSec: Long get() = entry.endEpochSec
        override val totalMinutes: Int get() = entry.durationMinutes
        override val entries: List<SessionLogEntry> get() = listOf(entry)
        override val stableKey: String get() = "single:${entry.startEpochSec}:${entry.endEpochSec}:${entry.rawString}"
    }

    data class Chained(
        val first: SessionLogEntry,
        val second: SessionLogEntry
    ) : HistoryDisplayItem {
        override val startEpochSec: Long get() = minOf(first.startEpochSec, second.startEpochSec)
        override val endEpochSec: Long get() = maxOf(first.endEpochSec, second.endEpochSec)
        override val totalMinutes: Int get() = first.durationMinutes + second.durationMinutes
        override val entries: List<SessionLogEntry> get() = listOf(first, second)
        override val stableKey: String
            get() = "chained:${first.startEpochSec}:${second.endEpochSec}:${first.rawString}|${second.rawString}"

        val source: SessionSource?
            get() = first.source ?: second.source
    }
}

internal data class HistorySummaryMetrics(
    val totalMinutes: Int,
    val logicalSessionCount: Int,
    val streakDays: Int,
    val bestStreakDays: Int,
    val avgBpm: Int?
)

internal data class PracticeBreakdownItem(
    val practiceMode: PracticeMode,
    val minutes: Int,
    val fraction: Float,
    val percentage: Int
)

internal data class WeeklyChartBucket(
    val weekStartDate: LocalDate,
    val weekEndDate: LocalDate,
    val totalMinutes: Int
)

internal data class HistoryDateSection(
    val date: LocalDate,
    val items: List<HistoryDisplayItem>,
    val totalMinutes: Int
)

internal fun filterHistoryEntries(
    entries: List<SessionLogEntry>,
    filter: HistoryPracticeFilter
): List<SessionLogEntry> = when (filter) {
    HistoryPracticeFilter.ALL -> entries
    HistoryPracticeFilter.MEDITATION -> entries.filter { it.practiceMode == PracticeMode.MEDITATION }
    HistoryPracticeFilter.BREATHING -> entries.filter { it.practiceMode == PracticeMode.BREATHING }
    HistoryPracticeFilter.FIVE_RITES -> entries.filter { it.practiceMode == PracticeMode.FIVE_RITES }
}

/**
 * Raggruppa visivamente in un unico elemento [HistoryDisplayItem.Chained] le coppie di record
 * collegati (stesso `groupId` non nullo oppure coppia contigua `FIVE_RITES` -> `MEDITATION`
 * con `first.endEpochSec == second.startEpochSec`), lasciando invariati i record sottostanti.
 */
internal fun groupHistoryEntriesForDisplay(
    entries: List<SessionLogEntry>,
    descending: Boolean = true
): List<HistoryDisplayItem> {
    if (entries.isEmpty()) return emptyList()

    val sorted = entries.sortedWith(
        compareBy<SessionLogEntry>({ it.startEpochSec }, { it.endEpochSec }, { it.id })
    )
    val consumed = BooleanArray(sorted.size)
    val items = ArrayList<HistoryDisplayItem>(sorted.size)

    for (i in sorted.indices) {
        if (consumed[i]) continue
        val first = sorted[i]
        var partnerIndex = -1

        val firstGroupId = first.groupId?.takeIf { it.isNotBlank() }
        if (firstGroupId != null) {
            for (j in (i + 1) until sorted.size) {
                if (consumed[j]) continue
                if (sorted[j].groupId == firstGroupId) {
                    partnerIndex = j
                    break
                }
            }
        }

        if (partnerIndex == -1 && first.practiceMode == PracticeMode.FIVE_RITES) {
            for (j in (i + 1) until sorted.size) {
                if (consumed[j]) continue
                val candidate = sorted[j]
                if (candidate.startEpochSec > first.endEpochSec) break
                val candidateGroupId = candidate.groupId?.takeIf { it.isNotBlank() }
                val compatibleGroup = firstGroupId == null || candidateGroupId == null || firstGroupId == candidateGroupId
                if (
                    candidate.practiceMode == PracticeMode.MEDITATION &&
                    first.endEpochSec == candidate.startEpochSec &&
                    compatibleGroup
                ) {
                    partnerIndex = j
                    break
                }
            }
        }

        consumed[i] = true
        if (partnerIndex != -1) {
            consumed[partnerIndex] = true
            items.add(HistoryDisplayItem.Chained(first = first, second = sorted[partnerIndex]))
        } else {
            items.add(HistoryDisplayItem.Single(entry = first))
        }
    }

    return if (descending) {
        items.sortedWith(
            compareByDescending<HistoryDisplayItem> { it.startEpochSec }
                .thenByDescending { it.endEpochSec }
        )
    } else {
        items
    }
}

private fun sessionHrValueOf(entry: SessionLogEntry): Int? = entry.avgBpm ?: when {
    entry.startBpm != null && entry.endBpm != null -> ((entry.startBpm + entry.endBpm) / 2.0).roundToInt()
    entry.startBpm != null -> entry.startBpm
    entry.endBpm != null -> entry.endBpm
    else -> null
}

internal fun computeHistorySummaryMetrics(
    entries: List<SessionLogEntry>
): HistorySummaryMetrics {
    val totalMinutes = entries.sumOf { it.durationMinutes }
    val displayItems = groupHistoryEntriesForDisplay(entries, descending = false)
    val logicalSessionCount = displayItems.size
    val streakDays = calculateStreakDays(entries)
    val bestStreakDays = calculateBestStreakDays(entries)
    // Sulle sessioni concatenate Wear OS invia lo stesso riepilogo BPM su entrambi i segmenti:
    // se identico lo contiamo una sola volta, altrimenti ogni segmento pesa con il proprio valore.
    val sessionHrValues = ArrayList<Int>(entries.size)
    for (item in displayItems) {
        when (item) {
            is HistoryDisplayItem.Single -> sessionHrValueOf(item.entry)?.let { sessionHrValues.add(it) }
            is HistoryDisplayItem.Chained -> {
                val first = item.first
                val second = item.second
                val sameSummary = (first.startBpm != null || first.endBpm != null || first.avgBpm != null) &&
                    first.startBpm == second.startBpm &&
                    first.endBpm == second.endBpm &&
                    first.avgBpm == second.avgBpm
                sessionHrValueOf(first)?.let { sessionHrValues.add(it) }
                if (!sameSummary) {
                    sessionHrValueOf(second)?.let { sessionHrValues.add(it) }
                }
            }
        }
    }
    val avgBpm = if (sessionHrValues.isNotEmpty()) sessionHrValues.average().roundToInt() else null
    return HistorySummaryMetrics(
        totalMinutes = totalMinutes,
        logicalSessionCount = logicalSessionCount,
        streakDays = streakDays,
        bestStreakDays = bestStreakDays,
        avgBpm = avgBpm
    )
}

internal fun computePracticeBreakdown(
    entries: List<SessionLogEntry>
): List<PracticeBreakdownItem> {
    val totalMinutes = entries.sumOf { it.durationMinutes }
    if (totalMinutes <= 0) return emptyList()

    val orderedModes = listOf(
        PracticeMode.MEDITATION,
        PracticeMode.BREATHING,
        PracticeMode.FIVE_RITES
    )
    val minutesByMode = entries.groupingBy { it.practiceMode }.fold(0) { acc, entry ->
        acc + entry.durationMinutes
    }

    return orderedModes.mapNotNull { mode ->
        val minutes = minutesByMode[mode] ?: 0
        if (minutes <= 0) {
            null
        } else {
            val fraction = minutes.toFloat() / totalMinutes.toFloat()
            PracticeBreakdownItem(
                practiceMode = mode,
                minutes = minutes,
                fraction = fraction,
                percentage = (fraction * 100f).roundToInt()
            )
        }
    }
}

/**
 * Calcola i 4 bucket settimanali (ultimi 28 giorni, dal più vecchio a sinistra al più recente a destra).
 */
internal fun computeFourWeekChartBuckets(
    entries: List<SessionLogEntry>,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault()
): List<WeeklyChartBucket> {
    val totals = IntArray(4)
    for (entry in entries) {
        val entryDate = Instant.ofEpochSecond(entry.startEpochSec).atZone(zone).toLocalDate()
        val daysAgo = ChronoUnit.DAYS.between(entryDate, today)
        if (daysAgo in 0L..27L) {
            val bucketIndex = 3 - (daysAgo / 7L).toInt()
            totals[bucketIndex] += entry.durationMinutes
        }
    }
    return List(4) { index ->
        val weeksBack = 3 - index
        val endDate = today.minusDays(weeksBack * 7L)
        val startDate = endDate.minusDays(6L)
        WeeklyChartBucket(
            weekStartDate = startDate,
            weekEndDate = endDate,
            totalMinutes = totals[index]
        )
    }
}

internal fun groupDisplayItemsByDate(
    entries: List<SessionLogEntry>,
    zone: ZoneId = ZoneId.systemDefault()
): List<HistoryDateSection> {
    val displayItems = groupHistoryEntriesForDisplay(entries, descending = true)
    if (displayItems.isEmpty()) return emptyList()

    val grouped = LinkedHashMap<LocalDate, MutableList<HistoryDisplayItem>>()
    for (item in displayItems) {
        val date = Instant.ofEpochSecond(item.startEpochSec).atZone(zone).toLocalDate()
        grouped.getOrPut(date) { mutableListOf() }.add(item)
    }

    return grouped.entries.map { (date, items) ->
        HistoryDateSection(
            date = date,
            items = items,
            totalMinutes = items.sumOf { it.totalMinutes }
        )
    }
}
