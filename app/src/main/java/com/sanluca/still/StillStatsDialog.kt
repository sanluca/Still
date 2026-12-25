package com.sanluca.still

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sanluca.still.core.PracticeMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

private enum class HistoryViewMode {
    CALENDAR,
    LIST
}

@Composable
internal fun StillStatsDialog(
    sessionHistoryList: List<SessionLogEntry>,
    onSelectDate: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    onExportHistory: (() -> Unit)? = null,
    onImportHistory: (() -> Unit)? = null,
    selectedFilter: HistoryPracticeFilter = HistoryPracticeFilter.ALL,
    onSelectFilter: ((HistoryPracticeFilter) -> Unit)? = null,
    onRequestDeleteSession: ((SessionLogEntry) -> Unit)? = null,
    onRequestDeleteChainedSession: ((HistoryDisplayItem.Chained) -> Unit)? = null,
    onRequestEditNote: ((SessionLogEntry) -> Unit)? = null
) {
    var internalFilter by remember { mutableStateOf(selectedFilter) }
    val activeFilter = if (onSelectFilter != null) selectedFilter else internalFilter
    val updateFilter: (HistoryPracticeFilter) -> Unit = { newFilter ->
        if (onSelectFilter != null) {
            onSelectFilter(newFilter)
        } else {
            internalFilter = newFilter
        }
    }

    var viewMode by remember { mutableStateOf(HistoryViewMode.CALENDAR) }

    val zone = remember { ZoneId.systemDefault() }
    val locale = Locale.getDefault()
    val today = remember(zone) { LocalDate.now(zone) }
    val timeFormatter = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }
    val dateHeaderFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }

    val filteredHistory = remember(sessionHistoryList, activeFilter) {
        filterHistoryEntries(sessionHistoryList, activeFilter)
    }
    val metrics = remember(filteredHistory) {
        computeHistorySummaryMetrics(filteredHistory)
    }
    val practiceBreakdown = remember(filteredHistory) {
        computePracticeBreakdown(filteredHistory)
    }
    val fourWeekBuckets = remember(filteredHistory, today, zone) {
        computeFourWeekChartBuckets(filteredHistory, today = today, zone = zone)
    }
    val sessionsByDate = remember(filteredHistory, zone) {
        filteredHistory.groupBy {
            Instant.ofEpochSecond(it.startEpochSec).atZone(zone).toLocalDate()
        }
    }
    val dateSections = remember(filteredHistory, zone) {
        groupDisplayItemsByDate(filteredHistory, zone = zone)
    }

    var displayedYearMonth by remember { mutableStateOf(YearMonth.now(zone)) }

    StillAdaptiveDialog(
        title = stringResource(R.string.dialog_stats_title),
        onDismissRequest = onDismiss,
        maxDialogWidth = 540.dp,
        actions = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(stringResource(R.string.button_close))
            }
        }
    ) {
        val kpiLabelAutoSize = TextAutoSize.StepBased(
            minFontSize = 9.sp,
            maxFontSize = 12.sp,
            stepSize = 0.5.sp
        )
        val kpiValueAutoSize = TextAutoSize.StepBased(
            minFontSize = 11.sp,
            maxFontSize = 16.sp,
            stepSize = 0.5.sp
        )
        val kpiBestAutoSize = TextAutoSize.StepBased(
            minFontSize = 8.sp,
            maxFontSize = 11.sp,
            stepSize = 0.5.sp
        )

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // --- FILTRI PER PRATICA ---
            item(key = "filter_chips") {
                HistoryPracticeFilterRow(
                    activeFilter = activeFilter,
                    onSelectFilter = updateFilter
                )
            }

            // --- KPI PRINCIPALI ---
            item(key = "kpi_row") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = stringResource(R.string.stats_minutes),
                                style = MaterialTheme.typography.labelMedium,
                                autoSize = kpiLabelAutoSize,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.stats_min_format, metrics.totalMinutes),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                autoSize = kpiValueAutoSize,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = stringResource(R.string.stats_sessions),
                                style = MaterialTheme.typography.labelMedium,
                                autoSize = kpiLabelAutoSize,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${metrics.logicalSessionCount}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                autoSize = kpiValueAutoSize,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = stringResource(R.string.stats_streak),
                                style = MaterialTheme.typography.labelMedium,
                                autoSize = kpiLabelAutoSize,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.stats_streak_format, metrics.streakDays),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                autoSize = kpiValueAutoSize,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.stats_best_streak_format, metrics.bestStreakDays),
                                style = MaterialTheme.typography.labelSmall,
                                autoSize = kpiBestAutoSize,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (metrics.avgBpm != null) {
                item(key = "avg_bpm") {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.stats_overall_hr_avg, metrics.avgBpm),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            // --- RIPARTIZIONE MINUTI PER PRATICA ---
            if (practiceBreakdown.isNotEmpty()) {
                item(key = "practice_breakdown") {
                    HistoryPracticeBreakdownCard(items = practiceBreakdown)
                }
            }

            // --- GRAFICO ULTIME 4 SETTIMANE ---
            item(key = "four_week_chart") {
                HistoryFourWeekChartCard(
                    buckets = fourWeekBuckets,
                    activeFilter = activeFilter,
                    locale = locale
                )
            }

            // --- SWITCHER CALENDARIO / LISTA ---
            item(key = "view_switcher") {
                HistoryViewModeSwitcher(
                    viewMode = viewMode,
                    onSelectViewMode = { viewMode = it }
                )
            }

            // --- VISTA CALENDARIO O LISTA ---
            if (viewMode == HistoryViewMode.CALENDAR) {
                item(key = "calendar_card") {
                    HistoryCalendarCard(
                        displayedYearMonth = displayedYearMonth,
                        onPreviousMonth = { displayedYearMonth = displayedYearMonth.minusMonths(1) },
                        onNextMonth = { displayedYearMonth = displayedYearMonth.plusMonths(1) },
                        sessionsByDate = sessionsByDate,
                        today = today,
                        locale = locale,
                        onSelectDate = onSelectDate
                    )
                }

                if (sessionHistoryList.isEmpty()) {
                    item(key = "calendar_empty") {
                        Text(
                            text = stringResource(R.string.stats_history_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else if (filteredHistory.isEmpty()) {
                    item(key = "calendar_empty_filtered") {
                        Text(
                            text = stringResource(R.string.stats_list_empty_filtered),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                if (sessionHistoryList.isEmpty()) {
                    item(key = "list_empty") {
                        Text(
                            text = stringResource(R.string.stats_history_empty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        )
                    }
                } else if (dateSections.isEmpty()) {
                    item(key = "list_empty_filtered") {
                        Text(
                            text = stringResource(R.string.stats_list_empty_filtered),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        )
                    }
                } else {
                    dateSections.forEach { section ->
                        item(key = "date_header:${section.date}") {
                            val dateLabel = remember(section.date, locale) {
                                section.date.format(dateHeaderFormatter)
                                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 2.dp, start = 2.dp, end = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = dateLabel,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = stringResource(R.string.stats_min_format, section.totalMinutes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        items(
                            items = section.items,
                            key = { "list:${it.stableKey}" }
                        ) { displayItem ->
                            HistoryDisplayItemCard(
                                item = displayItem,
                                zone = zone,
                                timeFormatter = timeFormatter,
                                onRequestDeleteSession = onRequestDeleteSession,
                                onRequestDeleteChainedSession = onRequestDeleteChainedSession,
                                onRequestEditNote = onRequestEditNote
                            )
                        }
                    }
                }
            }

            // --- EXPORT / IMPORT CSV (sempre su storico completo) ---
            if (onExportHistory != null || onImportHistory != null) {
                item(key = "csv_actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (onExportHistory != null) {
                            OutlinedButton(
                                onClick = onExportHistory,
                                enabled = sessionHistoryList.isNotEmpty(),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.button_export_history),
                                    style = MaterialTheme.typography.labelMedium,
                                    autoSize = kpiLabelAutoSize,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (onImportHistory != null) {
                            OutlinedButton(
                                onClick = onImportHistory,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.button_import_history),
                                    style = MaterialTheme.typography.labelMedium,
                                    autoSize = kpiLabelAutoSize,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryPracticeFilterRow(
    activeFilter: HistoryPracticeFilter,
    onSelectFilter: (HistoryPracticeFilter) -> Unit
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val options = listOf(
            HistoryPracticeFilter.ALL to stringResource(R.string.stats_filter_all),
            HistoryPracticeFilter.MEDITATION to stringResource(R.string.practice_mode_meditation),
            HistoryPracticeFilter.BREATHING to stringResource(R.string.practice_mode_breathing),
            HistoryPracticeFilter.FIVE_RITES to stringResource(R.string.practice_mode_five_rites)
        )
        options.forEach { (filter, label) ->
            val selected = activeFilter == filter
            FilterChip(
                selected = selected,
                onClick = { onSelectFilter(filter) },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                shape = RoundedCornerShape(12.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    }
}

@Composable
private fun HistoryPracticeBreakdownCard(
    items: List<PracticeBreakdownItem>
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.stats_breakdown_title),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items.forEach { item ->
                    val segmentColor = practiceAccentColor(item.practiceMode)
                    Box(
                        modifier = Modifier
                            .weight(item.fraction.coerceAtLeast(0.03f))
                            .fillMaxHeight()
                            .background(segmentColor)
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items.forEach { item ->
                    val dotColor = practiceAccentColor(item.practiceMode)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(dotColor, CircleShape)
                        )
                        Text(
                            text = "${practiceShortLabel(item.practiceMode)} · ${
                                stringResource(
                                    R.string.stats_breakdown_item_format,
                                    item.minutes,
                                    item.percentage
                                )
                            }",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryFourWeekChartCard(
    buckets: List<WeeklyChartBucket>,
    activeFilter: HistoryPracticeFilter,
    locale: Locale
) {
    val totalFourWeeks = buckets.sumOf { it.totalMinutes }
    val maxMinutes = buckets.maxOfOrNull { it.totalMinutes } ?: 0
    val shortDateFormatter = remember(locale) { DateTimeFormatter.ofPattern("d/M", locale) }
    val barColor = when (activeFilter) {
        HistoryPracticeFilter.ALL, HistoryPracticeFilter.MEDITATION -> MaterialTheme.colorScheme.primary
        HistoryPracticeFilter.BREATHING -> MaterialTheme.colorScheme.secondary
        HistoryPracticeFilter.FIVE_RITES -> MaterialTheme.colorScheme.tertiary
    }
    val mutedBarColor = barColor.copy(alpha = 0.62f)
    val emptyStubColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val baselineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)

    val valueAutoSize = TextAutoSize.StepBased(
        minFontSize = 8.sp,
        maxFontSize = 11.sp,
        stepSize = 0.5.sp
    )

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.stats_chart_4weeks_title),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (totalFourWeeks > 0) {
                    Text(
                        text = stringResource(R.string.stats_min_format, totalFourWeeks),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = barColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (totalFourWeeks <= 0) {
                Text(
                    text = stringResource(R.string.stats_chart_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                )
            } else {
                // Valori minuti sopra le barre
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    buckets.forEachIndexed { idx, bucket ->
                        val isLatest = idx == buckets.lastIndex
                        Text(
                            text = if (bucket.totalMinutes > 0) {
                                stringResource(R.string.guided_followup_min, bucket.totalMinutes)
                            } else {
                                "0"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isLatest && bucket.totalMinutes > 0) FontWeight.Bold else FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (bucket.totalMinutes > 0) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            },
                            autoSize = valueAutoSize,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Barre Canvas leggere
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                ) {
                    val count = buckets.size
                    if (count == 0) return@Canvas
                    val baselineY = size.height - 1.dp.toPx()
                    drawLine(
                        color = baselineColor,
                        start = Offset(0f, baselineY),
                        end = Offset(size.width, baselineY),
                        strokeWidth = 1.dp.toPx()
                    )

                    val slotWidth = size.width / count
                    val barWidth = (slotWidth * 0.46f).coerceAtMost(38.dp.toPx())
                    val maxBarHeight = (baselineY - 4.dp.toPx()).coerceAtLeast(1f)
                    val minStubHeight = 3.dp.toPx()
                    val cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())

                    buckets.forEachIndexed { index, bucket ->
                        val centerX = slotWidth * index + slotWidth * 0.5f
                        val left = centerX - barWidth * 0.5f
                        if (bucket.totalMinutes > 0 && maxMinutes > 0) {
                            val ratio = bucket.totalMinutes.toFloat() / maxMinutes.toFloat()
                            val barHeight = (maxBarHeight * ratio).coerceAtLeast(6.dp.toPx())
                            drawRoundRect(
                                color = if (index == buckets.lastIndex) barColor else mutedBarColor,
                                topLeft = Offset(left, baselineY - barHeight),
                                size = Size(barWidth, barHeight),
                                cornerRadius = cornerRadius
                            )
                        } else {
                            drawRoundRect(
                                color = emptyStubColor,
                                topLeft = Offset(left, baselineY - minStubHeight),
                                size = Size(barWidth, minStubHeight),
                                cornerRadius = cornerRadius
                            )
                        }
                    }
                }

                // Etichette date inizio settimana sotto le barre
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    buckets.forEach { bucket ->
                        Text(
                            text = bucket.weekStartDate.format(shortDateFormatter),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            autoSize = valueAutoSize,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryViewModeSwitcher(
    viewMode: HistoryViewMode,
    onSelectViewMode: (HistoryViewMode) -> Unit
) {
    val labelAutoSize = TextAutoSize.StepBased(
        minFontSize = 10.sp,
        maxFontSize = 13.sp,
        stepSize = 0.5.sp
    )
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                HistoryViewMode.CALENDAR to stringResource(R.string.stats_view_calendar),
                HistoryViewMode.LIST to stringResource(R.string.stats_view_list)
            ).forEach { (mode, label) ->
                val selected = viewMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer
                            else Color.Transparent
                        )
                        .clickable { onSelectViewMode(mode) }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        autoSize = labelAutoSize,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryCalendarCard(
    displayedYearMonth: YearMonth,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    sessionsByDate: Map<LocalDate, List<SessionLogEntry>>,
    today: LocalDate,
    locale: Locale,
    onSelectDate: (LocalDate) -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
            val monthTitle = remember(displayedYearMonth, locale) {
                val mName = displayedYearMonth.month
                    .getDisplayName(JavaTextStyle.FULL_STANDALONE, locale)
                    .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
                "$mName ${displayedYearMonth.year}"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPreviousMonth,
                    modifier = Modifier.size(34.dp)
                ) {
                    Text(
                        text = "‹",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Text(
                    text = monthTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 11.sp,
                        maxFontSize = 15.sp,
                        stepSize = 0.5.sp
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                )

                IconButton(
                    onClick = onNextMonth,
                    modifier = Modifier.size(34.dp)
                ) {
                    Text(
                        text = "›",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            val weekdayAutoSize = TextAutoSize.StepBased(
                minFontSize = 8.sp,
                maxFontSize = 11.sp,
                stepSize = 0.5.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                DayOfWeek.entries.forEach { dow ->
                    val label = dow
                        .getDisplayName(JavaTextStyle.SHORT_STANDALONE, locale)
                        .take(3)
                        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            autoSize = weekdayAutoSize,
                            maxLines = 1,
                            softWrap = false,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            val firstOfMonth = displayedYearMonth.atDay(1)
            val leadingEmptyCells = firstOfMonth.dayOfWeek.value - 1
            val daysInMonth = displayedYearMonth.lengthOfMonth()
            val totalCells = ((leadingEmptyCells + daysInMonth + 6) / 7) * 7

            for (week in 0 until (totalCells / 7)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    for (col in 0..6) {
                        val cellIndex = week * 7 + col
                        val dayNumber = cellIndex - leadingEmptyCells + 1
                        if (dayNumber in 1..daysInMonth) {
                            val cellDate = displayedYearMonth.atDay(dayNumber)
                            val daySessions = sessionsByDate[cellDate].orEmpty()
                            val hasSession = daySessions.isNotEmpty()
                            val dayTotalMins = daySessions.sumOf { it.durationMinutes }
                            val isToday = cellDate == today

                            val circleBgColor = when {
                                !hasSession -> Color.Transparent
                                dayTotalMins >= 30 -> MaterialTheme.colorScheme.primary
                                dayTotalMins >= 15 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                                else -> MaterialTheme.colorScheme.primaryContainer
                            }
                            val dayTextColor = when {
                                !hasSession && isToday -> MaterialTheme.colorScheme.primary
                                !hasSession -> MaterialTheme.colorScheme.onSurface
                                dayTotalMins >= 15 -> MaterialTheme.colorScheme.onPrimary
                                else -> MaterialTheme.colorScheme.onPrimaryContainer
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 34.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .sizeIn(maxWidth = 32.dp, maxHeight = 32.dp)
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .background(circleBgColor, CircleShape)
                                        .then(
                                            if (hasSession) {
                                                Modifier.border(
                                                    width = 1.dp,
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                                    shape = CircleShape
                                                )
                                            } else if (isToday) {
                                                Modifier.border(
                                                    width = 1.dp,
                                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                                                    shape = CircleShape
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clickable(enabled = hasSession) {
                                            onSelectDate(cellDate)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "$dayNumber",
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        autoSize = TextAutoSize.StepBased(
                                            minFontSize = 8.sp,
                                            maxFontSize = 13.sp,
                                            stepSize = 0.5.sp
                                        ),
                                        fontWeight = if (hasSession || isToday) FontWeight.Bold else FontWeight.Normal,
                                        color = dayTextColor,
                                        style = TextStyle(fontFeatureSettings = "tnum")
                                    )
                                }
                            }
                        } else {
                            Spacer(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 34.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StillDayDetailDialog(
    selectedDate: LocalDate,
    sessionHistoryList: List<SessionLogEntry>,
    onRequestDeleteSession: (SessionLogEntry) -> Unit,
    onDismiss: () -> Unit,
    onRequestDeleteChainedSession: ((HistoryDisplayItem.Chained) -> Unit)? = null,
    onRequestEditNote: ((SessionLogEntry) -> Unit)? = null
) {
    val zone = remember { ZoneId.systemDefault() }
    val locale = Locale.getDefault()
    val timeFormatter = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }
    val dateTitleFormatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)
    }
    val daySessions = remember(sessionHistoryList, selectedDate, zone) {
        sessionHistoryList
            .filter { Instant.ofEpochSecond(it.startEpochSec).atZone(zone).toLocalDate() == selectedDate }
            .sortedBy { it.startEpochSec }
    }
    val dayItems = remember(daySessions) {
        groupHistoryEntriesForDisplay(daySessions, descending = false)
    }

    if (dayItems.isEmpty()) {
        LaunchedEffect(Unit) {
            onDismiss()
        }
    } else {
        val dayTotalMinutes = daySessions.sumOf { it.durationMinutes }
        val dayTitle = selectedDate.format(dateTitleFormatter)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
        val daySubtitle = if (dayItems.size == 1) {
            stringResource(R.string.stats_day_single_summary, dayTotalMinutes)
        } else {
            stringResource(R.string.stats_day_total_summary, dayItems.size, dayTotalMinutes)
        }
        StillAdaptiveDialog(
            title = dayTitle,
            subtitle = daySubtitle,
            onDismissRequest = onDismiss,
            actions = {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(stringResource(R.string.button_close))
                }
            }
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(dayItems, key = { it.stableKey }) { displayItem ->
                    HistoryDisplayItemCard(
                        item = displayItem,
                        zone = zone,
                        timeFormatter = timeFormatter,
                        onRequestDeleteSession = onRequestDeleteSession,
                        onRequestDeleteChainedSession = onRequestDeleteChainedSession,
                        onRequestEditNote = onRequestEditNote
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryDisplayItemCard(
    item: HistoryDisplayItem,
    zone: ZoneId,
    timeFormatter: DateTimeFormatter,
    onRequestDeleteSession: ((SessionLogEntry) -> Unit)?,
    onRequestDeleteChainedSession: ((HistoryDisplayItem.Chained) -> Unit)?,
    onRequestEditNote: ((SessionLogEntry) -> Unit)?
) {
    when (item) {
        is HistoryDisplayItem.Single -> HistorySingleSessionCard(
            session = item.entry,
            zone = zone,
            timeFormatter = timeFormatter,
            onRequestDelete = onRequestDeleteSession?.let { cb -> { cb(item.entry) } },
            onRequestEditNote = onRequestEditNote?.let { cb -> { cb(item.entry) } }
        )

        is HistoryDisplayItem.Chained -> HistoryChainedSessionCard(
            chained = item,
            zone = zone,
            timeFormatter = timeFormatter,
            onRequestDelete = {
                when {
                    onRequestDeleteChainedSession != null -> onRequestDeleteChainedSession(item)
                    onRequestDeleteSession != null -> onRequestDeleteSession(item.first)
                }
            },
            canDelete = onRequestDeleteChainedSession != null || onRequestDeleteSession != null,
            onRequestEditNote = onRequestEditNote
        )
    }
}

@Composable
private fun HistorySingleSessionCard(
    session: SessionLogEntry,
    zone: ZoneId,
    timeFormatter: DateTimeFormatter,
    onRequestDelete: (() -> Unit)?,
    onRequestEditNote: (() -> Unit)?
) {
    val startStr = Instant.ofEpochSecond(session.startEpochSec).atZone(zone).format(timeFormatter)
    val endStr = Instant.ofEpochSecond(session.endEpochSec).atZone(zone).format(timeFormatter)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.stats_min_format, session.durationMinutes),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                HistoryPracticeBadge(practiceMode = session.practiceMode)
                session.source?.let { src ->
                    HistorySourceBadge(source = src)
                }
            }

            Text(
                text = stringResource(R.string.stats_session_time_range, startStr, endStr),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HistorySessionBiometricsRow(session = session)

            if (!session.note.isNullOrBlank()) {
                HistorySessionNoteBanner(
                    note = session.note,
                    onClick = onRequestEditNote
                )
            }

            if (onRequestEditNote != null || onRequestDelete != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (onRequestEditNote != null) {
                        TextButton(
                            onClick = onRequestEditNote,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (session.note.isNullOrBlank()) R.string.stats_note_add
                                    else R.string.stats_note_edit
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    if (onRequestDelete != null) {
                        TextButton(
                            onClick = onRequestDelete,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 32.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.button_delete),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryChainedSessionCard(
    chained: HistoryDisplayItem.Chained,
    zone: ZoneId,
    timeFormatter: DateTimeFormatter,
    onRequestDelete: () -> Unit,
    canDelete: Boolean,
    onRequestEditNote: ((SessionLogEntry) -> Unit)?
) {
    val startStr = Instant.ofEpochSecond(chained.startEpochSec).atZone(zone).format(timeFormatter)
    val endStr = Instant.ofEpochSecond(chained.endEpochSec).atZone(zone).format(timeFormatter)
    val combinedTitle = if (
        chained.first.practiceMode == PracticeMode.FIVE_RITES &&
        chained.second.practiceMode == PracticeMode.MEDITATION
    ) {
        stringResource(R.string.practice_mode_five_rites_meditation)
    } else {
        "${practiceShortLabel(chained.first.practiceMode)} + ${practiceShortLabel(chained.second.practiceMode)}"
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.stats_min_format, chained.totalMinutes),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                HistoryTagPill(
                    text = combinedTitle,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
                chained.source?.let { src ->
                    HistorySourceBadge(source = src)
                }
            }

            Text(
                text = stringResource(R.string.stats_session_time_range, startStr, endStr),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Due sotto-blocchi indipendenti (es. 5 Riti + Meditazione)
            chained.entries.forEach { segment ->
                HistoryChainedSubBlock(
                    segment = segment,
                    parentSource = chained.source,
                    zone = zone,
                    timeFormatter = timeFormatter,
                    onRequestEditNote = onRequestEditNote?.let { cb -> { cb(segment) } }
                )
            }

            if (canDelete) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onRequestDelete,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 32.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.button_delete),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryChainedSubBlock(
    segment: SessionLogEntry,
    parentSource: SessionSource?,
    zone: ZoneId,
    timeFormatter: DateTimeFormatter,
    onRequestEditNote: (() -> Unit)?
) {
    val startStr = Instant.ofEpochSecond(segment.startEpochSec).atZone(zone).format(timeFormatter)
    val endStr = Instant.ofEpochSecond(segment.endEpochSec).atZone(zone).format(timeFormatter)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    HistoryPracticeBadge(practiceMode = segment.practiceMode)
                    Text(
                        text = stringResource(R.string.stats_min_format, segment.durationMinutes),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (segment.source != null && segment.source != parentSource) {
                        HistorySourceBadge(source = segment.source)
                    }
                }

                if (onRequestEditNote != null) {
                    TextButton(
                        onClick = onRequestEditNote,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 28.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (segment.note.isNullOrBlank()) R.string.stats_note_add
                                else R.string.stats_note_edit
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.stats_session_time_range, startStr, endStr),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HistorySessionBiometricsRow(session = segment)

            if (!segment.note.isNullOrBlank()) {
                HistorySessionNoteBanner(
                    note = segment.note,
                    onClick = onRequestEditNote
                )
            }
        }
    }
}

@Composable
private fun HistorySessionBiometricsRow(session: SessionLogEntry) {
    val hrLabel = when {
        session.startBpm != null && session.endBpm != null && session.startBpm != session.endBpm -> {
            stringResource(R.string.stats_session_hr_range, session.startBpm, session.endBpm)
        }
        session.avgBpm != null -> {
            stringResource(R.string.stats_session_hr_avg, session.avgBpm)
        }
        session.startBpm != null -> {
            stringResource(R.string.stats_session_hr_avg, session.startBpm)
        }
        session.endBpm != null -> {
            stringResource(R.string.stats_session_hr_avg, session.endBpm)
        }
        else -> null
    }
    val stepsLabel = session.steps?.let { stepsCount ->
        stringResource(R.string.stats_steps_format, stepsCount)
    }
    if (hrLabel == null && stepsLabel == null) return

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (hrLabel != null) {
            Text(
                text = hrLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (stepsLabel != null) {
            Text(
                text = stepsLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.secondary
            )
        }
    }
}

@Composable
private fun HistorySessionNoteBanner(
    note: String,
    onClick: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Text(
            text = note,
            style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun HistoryPracticeBadge(practiceMode: PracticeMode) {
    val containerColor = when (practiceMode) {
        PracticeMode.MEDITATION -> MaterialTheme.colorScheme.primaryContainer
        PracticeMode.BREATHING -> MaterialTheme.colorScheme.secondaryContainer
        PracticeMode.FIVE_RITES -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = when (practiceMode) {
        PracticeMode.MEDITATION -> MaterialTheme.colorScheme.onPrimaryContainer
        PracticeMode.BREATHING -> MaterialTheme.colorScheme.onSecondaryContainer
        PracticeMode.FIVE_RITES -> MaterialTheme.colorScheme.onTertiaryContainer
    }
    HistoryTagPill(
        text = practiceShortLabel(practiceMode),
        containerColor = containerColor,
        contentColor = contentColor
    )
}

@Composable
private fun HistorySourceBadge(source: SessionSource) {
    val label = when (source) {
        SessionSource.WATCH -> stringResource(R.string.stats_source_watch)
        SessionSource.PHONE -> stringResource(R.string.stats_source_phone)
    }
    HistoryTagPill(
        text = label,
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        borderColor = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
private fun HistoryTagPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    borderColor: Color? = null
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(0.75.dp, borderColor, RoundedCornerShape(8.dp))
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun practiceAccentColor(practiceMode: PracticeMode): Color = when (practiceMode) {
    PracticeMode.MEDITATION -> MaterialTheme.colorScheme.primary
    PracticeMode.BREATHING -> MaterialTheme.colorScheme.secondary
    PracticeMode.FIVE_RITES -> MaterialTheme.colorScheme.tertiary
}

@Composable
private fun practiceShortLabel(practiceMode: PracticeMode): String = when (practiceMode) {
    PracticeMode.MEDITATION -> stringResource(R.string.practice_mode_meditation)
    PracticeMode.BREATHING -> stringResource(R.string.practice_mode_breathing)
    PracticeMode.FIVE_RITES -> stringResource(R.string.practice_mode_five_rites)
}

@Composable
internal fun StillDeleteSessionDialog(
    session: SessionLogEntry,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    StillAdaptiveDialog(
        title = stringResource(R.string.dialog_delete_title),
        onDismissRequest = onDismiss,
        maxDialogWidth = 420.dp,
        actions = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(stringResource(R.string.button_cancel))
            }
            Button(
                onClick = onConfirmDelete,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text(stringResource(R.string.button_delete))
            }
        }
    ) {
        Text(
            text = stringResource(R.string.dialog_delete_message, session.durationMinutes, session.dateFormatted),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun StillDeleteChainedSessionDialog(
    chained: HistoryDisplayItem.Chained,
    onDeleteFirstOnly: () -> Unit,
    onDeleteSecondOnly: () -> Unit,
    onDeleteBoth: () -> Unit,
    onDismiss: () -> Unit
) {
    val firstLabel = practiceShortLabel(chained.first.practiceMode)
    val secondLabel = practiceShortLabel(chained.second.practiceMode)

    StillAdaptiveDialog(
        title = stringResource(R.string.dialog_delete_chained_title),
        onDismissRequest = onDismiss,
        maxDialogWidth = 440.dp,
        actions = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(stringResource(R.string.button_cancel))
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(R.string.dialog_delete_chained_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedButton(
                onClick = onDeleteFirstOnly,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(
                        R.string.dialog_delete_only_part,
                        firstLabel,
                        chained.first.durationMinutes
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onDeleteSecondOnly,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(
                        R.string.dialog_delete_only_part,
                        secondLabel,
                        chained.second.durationMinutes
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Button(
                onClick = onDeleteBoth,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.dialog_delete_both_parts, chained.totalMinutes),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun StillEditSessionNoteDialog(
    session: SessionLogEntry,
    onSaveNote: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    val locale = Locale.getDefault()
    val timeFormatter = remember(locale) { DateTimeFormatter.ofPattern("HH:mm", locale) }
    val startStr = Instant.ofEpochSecond(session.startEpochSec).atZone(zone).format(timeFormatter)
    val endStr = Instant.ofEpochSecond(session.endEpochSec).atZone(zone).format(timeFormatter)
    val subtitle = "${practiceShortLabel(session.practiceMode)} · ${
        stringResource(R.string.stats_min_format, session.durationMinutes)
    } · ${stringResource(R.string.stats_session_time_range, startStr, endStr)}"

    var noteText by remember(session.rawString) { mutableStateOf(session.note.orEmpty()) }

    StillAdaptiveDialog(
        title = stringResource(R.string.stats_note_dialog_title),
        subtitle = subtitle,
        onDismissRequest = onDismiss,
        maxDialogWidth = 440.dp,
        actions = {
            if (noteText.isNotEmpty() || !session.note.isNullOrBlank()) {
                TextButton(
                    onClick = { onSaveNote(null) }
                ) {
                    Text(
                        text = stringResource(R.string.stats_note_clear),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(stringResource(R.string.button_cancel))
            }
            Button(
                onClick = { onSaveNote(sanitizeSessionNote(noteText)) },
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(stringResource(R.string.preset_button_save))
            }
        }
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = noteText,
                onValueChange = { raw ->
                    val singleLine = raw
                        .replace("\r\n", " ")
                        .replace('\r', ' ')
                        .replace('\n', ' ')
                    noteText = singleLine.take(MAX_SESSION_NOTE_LENGTH)
                },
                placeholder = {
                    Text(
                        text = stringResource(R.string.stats_note_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = stringResource(R.string.stats_note_counter, noteText.length, MAX_SESSION_NOTE_LENGTH),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
