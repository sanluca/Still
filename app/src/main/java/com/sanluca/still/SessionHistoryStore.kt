package com.sanluca.still

import android.content.Context
import com.sanluca.still.core.PracticeMode
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Date
import java.util.Locale

// Lock condiviso da MainActivity e WearListenerService per i read-modify-write su storico e coda Health Connect
private val historyPrefsLock = Any()

internal data class SessionLogEntry(
    val id: Long,
    val dateFormatted: String,
    val durationMinutes: Int,
    val startEpochSec: Long,
    val endEpochSec: Long,
    val rawString: String,
    val startBpm: Int? = null,
    val endBpm: Int? = null,
    val avgBpm: Int? = null,
    val practiceMode: PracticeMode = PracticeMode.MEDITATION
)

internal data class PendingSessionEntry(
    val durationSec: Int,
    val startEpochSec: Long,
    val endEpochSec: Long,
    val rawString: String,
    val practiceMode: PracticeMode = PracticeMode.MEDITATION
)

internal fun formatPendingWatchSessionRaw(
    durationSec: Int,
    startEpochSec: Long,
    endEpochSec: Long,
    practiceMode: PracticeMode = PracticeMode.MEDITATION
): String = if (practiceMode == PracticeMode.MEDITATION) {
    "$durationSec|$startEpochSec|$endEpochSec"
} else {
    "$durationSec|$startEpochSec|$endEpochSec|${practiceMode.id}"
}

internal fun parsePendingWatchSessionRaw(raw: String): PendingSessionEntry? {
    val parts = raw.split("|")
    if (parts.size < 3) return null
    val dur = parts[0].toIntOrNull() ?: 0
    val start = parts[1].toLongOrNull() ?: 0L
    val end = parts[2].toLongOrNull() ?: 0L
    val mode = PracticeMode.fromId(parts.getOrNull(3))
    return PendingSessionEntry(dur, start, end, raw, mode)
}

internal fun formatSessionHistoryRaw(
    timestamp: Long,
    minutes: Int,
    startSec: Long,
    endSec: Long,
    startBpm: Int? = null,
    endBpm: Int? = null,
    avgBpm: Int? = null,
    practiceMode: PracticeMode = PracticeMode.MEDITATION
): String {
    val validStartBpm = startBpm?.takeIf { it in 30..220 }
    val validEndBpm = endBpm?.takeIf { it in 30..220 }
    val validAvgBpm = avgBpm?.takeIf { it in 30..220 }
    val hasHr = validStartBpm != null || validEndBpm != null || validAvgBpm != null
    return when {
        practiceMode != PracticeMode.MEDITATION ->
            "$timestamp|$minutes|$startSec|$endSec|${validStartBpm ?: 0}|${validEndBpm ?: 0}|${validAvgBpm ?: 0}|${practiceMode.id}"
        hasHr ->
            "$timestamp|$minutes|$startSec|$endSec|${validStartBpm ?: 0}|${validEndBpm ?: 0}|${validAvgBpm ?: 0}"
        else ->
            "$timestamp|$minutes|$startSec|$endSec"
    }
}

internal fun parseSessionHistoryRaw(
    raw: String,
    sdf: SimpleDateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
): SessionLogEntry? {
    val parts = raw.split("|")
    if (parts.size < 2) return null
    val ts = parts[0].toLongOrNull() ?: 0L
    val mins = parts[1].toIntOrNull() ?: 0
    val startSec = if (parts.size >= 4) parts[2].toLongOrNull() ?: (ts / 1000) else (ts / 1000)
    val endSec = if (parts.size >= 4) parts[3].toLongOrNull() ?: ((ts / 1000) + mins * 60) else ((ts / 1000) + mins * 60)
    val startBpm = parts.getOrNull(4)?.toIntOrNull()?.takeIf { it in 30..220 }
    val endBpm = parts.getOrNull(5)?.toIntOrNull()?.takeIf { it in 30..220 }
    val avgBpm = parts.getOrNull(6)?.toIntOrNull()?.takeIf { it in 30..220 }
    val practiceMode = PracticeMode.fromId(parts.getOrNull(7))

    return SessionLogEntry(
        id = ts,
        dateFormatted = sdf.format(Date(startSec * 1000L)), // Mostra l'Ora di INIZIO della meditazione per allinearsi a Google Salute
        durationMinutes = mins,
        startEpochSec = startSec,
        endEpochSec = endSec,
        rawString = raw,
        startBpm = startBpm,
        endBpm = endBpm,
        avgBpm = avgBpm,
        practiceMode = practiceMode
    )
}

internal fun savePendingWatchSession(
    context: Context,
    durationSec: Int,
    startInstant: Instant,
    endInstant: Instant,
    practiceMode: PracticeMode = PracticeMode.MEDITATION
) {
    if (durationSec <= 0 || startInstant.epochSecond <= 0L || endInstant.epochSecond <= startInstant.epochSecond) {
        return
    }
    val appContext = context.applicationContext ?: context
    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_PENDING_HEALTH_SESSIONS, emptySet()) ?: emptySet()
        val raw = formatPendingWatchSessionRaw(
            durationSec = durationSec,
            startEpochSec = startInstant.epochSecond,
            endEpochSec = endInstant.epochSecond,
            practiceMode = practiceMode
        )
        val updatedList = existingSet.toMutableList()
        if (!updatedList.contains(raw)) {
            updatedList.add(raw)
            if (updatedList.size > 100) {
                updatedList.sortBy { entry ->
                    entry.split("|").getOrNull(1)?.toLongOrNull() ?: 0L
                }
                while (updatedList.size > 100) {
                    updatedList.removeAt(0)
                }
            }
            prefs.edit().putStringSet(KEY_PENDING_HEALTH_SESSIONS, updatedList.toSet()).apply()
        }
    }
}

internal fun getPendingWatchSessions(context: Context): List<PendingSessionEntry> {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val set = synchronized(historyPrefsLock) {
        (prefs.getStringSet(KEY_PENDING_HEALTH_SESSIONS, emptySet()) ?: emptySet()).toSet()
    }
    return set.mapNotNull(::parsePendingWatchSessionRaw)
}

internal fun clearPendingWatchSessions(context: Context, rawList: List<String>) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_PENDING_HEALTH_SESSIONS, emptySet()) ?: emptySet()
        val updatedSet = existingSet.toMutableSet()
        updatedSet.removeAll(rawList.toSet())
        prefs.edit().putStringSet(KEY_PENDING_HEALTH_SESSIONS, updatedSet).apply()
    }
}

internal fun addSessionToLocalHistory(
    context: Context,
    durationSeconds: Int,
    startInstant: Instant,
    endInstant: Instant,
    startBpm: Int? = null,
    endBpm: Int? = null,
    avgBpm: Int? = null,
    practiceMode: PracticeMode = PracticeMode.MEDITATION
) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val timestamp = startInstant.toEpochMilli()
    val minutes = (durationSeconds / 60).coerceAtLeast(1)
    val startSec = startInstant.epochSecond
    val endSec = endInstant.epochSecond
    val newEntry = formatSessionHistoryRaw(
        timestamp = timestamp,
        minutes = minutes,
        startSec = startSec,
        endSec = endSec,
        startBpm = startBpm,
        endBpm = endBpm,
        avgBpm = avgBpm,
        practiceMode = practiceMode
    )

    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_SESSION_HISTORY, emptySet()) ?: emptySet()
        val updatedSet = existingSet.toMutableSet()
        updatedSet.add(newEntry)
        prefs.edit().putStringSet(KEY_SESSION_HISTORY, updatedSet).apply()
    }
}

internal fun deleteSessionFromLocalHistory(context: Context, rawString: String) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_SESSION_HISTORY, emptySet()) ?: emptySet()
        val updatedSet = existingSet.toMutableSet()
        updatedSet.remove(rawString)
        prefs.edit().putStringSet(KEY_SESSION_HISTORY, updatedSet).apply()
    }
}

internal fun getLocalSessionHistory(context: Context): List<SessionLogEntry> {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val set = synchronized(historyPrefsLock) {
        (prefs.getStringSet(KEY_SESSION_HISTORY, emptySet()) ?: emptySet()).toSet()
    }
    val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    return set.mapNotNull { raw ->
        parseSessionHistoryRaw(raw, sdf)
    }.sortedByDescending { it.startEpochSec }
}

internal fun calculateStreakDays(history: List<SessionLogEntry>): Int {
    if (history.isEmpty()) return 0

    val zone = ZoneId.systemDefault()
    val sessionDates = history.mapTo(HashSet()) {
        Instant.ofEpochSecond(it.startEpochSec).atZone(zone).toLocalDate()
    }

    var streak = 0
    var currentDate = LocalDate.now(zone)

    // Se oggi non si è ancora meditato, partiamo a verificare da ieri senza interrompere la striscia
    if (!sessionDates.contains(currentDate)) {
        currentDate = currentDate.minusDays(1)
    }

    while (sessionDates.contains(currentDate)) {
        streak++
        currentDate = currentDate.minusDays(1)
    }
    return streak
}

internal fun calculateBestStreakDays(history: List<SessionLogEntry>): Int {
    if (history.isEmpty()) return 0

    val zone = ZoneId.systemDefault()
    val sortedDates = history
        .map { Instant.ofEpochSecond(it.startEpochSec).atZone(zone).toLocalDate() }
        .distinct()
        .sorted()

    if (sortedDates.isEmpty()) return 0

    var bestStreak = 1
    var currentStreak = 1

    for (i in 1 until sortedDates.size) {
        if (sortedDates[i] == sortedDates[i - 1].plusDays(1)) {
            currentStreak++
            if (currentStreak > bestStreak) {
                bestStreak = currentStreak
            }
        } else {
            currentStreak = 1
        }
    }
    return bestStreak
}

internal data class HistoryImportResult(
    val importedCount: Int,
    val skippedDuplicates: Int,
    val invalidCount: Int
)

private const val CSV_HEADER =
    "date_time,duration_minutes,start_epoch_sec,end_epoch_sec,start_bpm,end_bpm,avg_bpm,practice_type"

private val CSV_DATE_TIME_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)

private val CSV_PARSE_DATE_TIME_FORMATTERS: List<DateTimeFormatter> = listOf(
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US),
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US),
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss", Locale.US),
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm", Locale.US),
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss", Locale.US),
    DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US)
)

private fun escapeCsvField(value: String): String {
    val needsQuotes = value.any { it == ',' || it == ';' || it == '"' || it == '\n' || it == '\r' }
    return if (needsQuotes) {
        "\"" + value.replace("\"", "\"\"") + "\""
    } else {
        value
    }
}

private fun detectCsvDelimiter(line: String): Char {
    var inQuotes = false
    var commaCount = 0
    var semicolonCount = 0
    var i = 0
    while (i < line.length) {
        val ch = line[i]
        if (ch == '"') {
            if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                i += 2
                continue
            }
            inQuotes = !inQuotes
        } else if (!inQuotes) {
            if (ch == ',') commaCount++
            else if (ch == ';') semicolonCount++
        }
        i++
    }
    return if (semicolonCount > commaCount) ';' else ','
}

private fun parseCsvLine(line: String, delimiter: Char): List<String> {
    val fields = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < line.length) {
        val ch = line[i]
        if (inQuotes) {
            if (ch == '"') {
                if (i + 1 < line.length && line[i + 1] == '"') {
                    current.append('"')
                    i += 2
                    continue
                } else {
                    inQuotes = false
                }
            } else {
                current.append(ch)
            }
        } else {
            when (ch) {
                '"' -> inQuotes = true
                delimiter -> {
                    fields.add(current.toString().trim())
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
        }
        i++
    }
    fields.add(current.toString().trim())
    return fields
}

private fun parseDateTimeToEpochSec(raw: String, zone: ZoneId): Long? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    try {
        return Instant.parse(trimmed).epochSecond
    } catch (_: DateTimeParseException) {
    }
    for (formatter in CSV_PARSE_DATE_TIME_FORMATTERS) {
        try {
            return LocalDateTime.parse(trimmed, formatter).atZone(zone).toEpochSecond()
        } catch (_: DateTimeParseException) {
        }
    }
    return null
}

internal fun formatHistoryAsCsv(
    history: List<SessionLogEntry>,
    zone: ZoneId = ZoneId.systemDefault()
): String {
    val builder = StringBuilder()
    builder.append(CSV_HEADER)
    for (entry in history) {
        val dateTime = Instant.ofEpochSecond(entry.startEpochSec)
            .atZone(zone)
            .format(CSV_DATE_TIME_FORMATTER)
        val fields = listOf(
            dateTime,
            entry.durationMinutes.toString(),
            entry.startEpochSec.toString(),
            entry.endEpochSec.toString(),
            entry.startBpm?.toString().orEmpty(),
            entry.endBpm?.toString().orEmpty(),
            entry.avgBpm?.toString().orEmpty(),
            entry.practiceMode.id
        )
        builder.append('\n')
        builder.append(fields.joinToString(",") { escapeCsvField(it) })
    }
    return builder.toString()
}

internal fun exportSessionHistoryToCsv(context: Context): String {
    val history = getLocalSessionHistory(context)
    return formatHistoryAsCsv(history)
}

internal fun mergeCsvIntoHistory(
    existingSet: Set<String>,
    csvContent: String,
    zone: ZoneId = ZoneId.systemDefault()
): Pair<Set<String>, HistoryImportResult> {
    val cleanedContent = csvContent.removePrefix("\uFEFF")
    val nonEmptyLines = cleanedContent
        .lineSequence()
        .map { it.trimEnd('\r') }
        .filter { it.isNotBlank() }
        .toList()
    if (nonEmptyLines.isEmpty()) {
        throw IllegalArgumentException("Empty CSV content")
    }

    val delimiter = detectCsvDelimiter(nonEmptyLines.first())
    val firstRow = parseCsvLine(nonEmptyLines.first(), delimiter)
    val normalizedHeader = firstRow.map { it.trim().lowercase(Locale.US) }
    val knownHeaders = setOf(
        "date_time",
        "duration_minutes",
        "start_epoch_sec",
        "end_epoch_sec",
        "start_bpm",
        "end_bpm",
        "avg_bpm",
        "practice_type"
    )
    val hasHeader = normalizedHeader.any { it in knownHeaders }

    val dateTimeIdx = if (hasHeader) normalizedHeader.indexOf("date_time") else 0
    val durationIdx = if (hasHeader) normalizedHeader.indexOf("duration_minutes") else 1
    val startEpochIdx = if (hasHeader) normalizedHeader.indexOf("start_epoch_sec") else 2
    val endEpochIdx = if (hasHeader) normalizedHeader.indexOf("end_epoch_sec") else 3
    val startBpmIdx = if (hasHeader) normalizedHeader.indexOf("start_bpm") else 4
    val endBpmIdx = if (hasHeader) normalizedHeader.indexOf("end_bpm") else 5
    val avgBpmIdx = if (hasHeader) normalizedHeader.indexOf("avg_bpm") else 6
    val practiceTypeIdx = if (hasHeader) normalizedHeader.indexOf("practice_type") else 7

    val dataLines = if (hasHeader) nonEmptyLines.drop(1) else nonEmptyLines

    var importedCount = 0
    var skippedDuplicates = 0
    var invalidCount = 0

    val updatedSet = existingSet.toMutableSet()
    val existingKeys = HashSet<Pair<Long, Long>>(existingSet.size)

    for (raw in existingSet) {
        val parts = raw.split("|")
        if (parts.size >= 2) {
            val ts = parts[0].toLongOrNull() ?: 0L
            val mins = parts[1].toIntOrNull() ?: 0
            val startSec = if (parts.size >= 4) parts[2].toLongOrNull() ?: (ts / 1000L) else (ts / 1000L)
            val endSec = if (parts.size >= 4) parts[3].toLongOrNull() ?: ((ts / 1000L) + mins * 60L) else ((ts / 1000L) + mins * 60L)
            if (startSec > 0L && endSec >= startSec) {
                existingKeys.add(startSec to endSec)
            }
        }
    }

    for (line in dataLines) {
        val cells = parseCsvLine(line, delimiter)
        fun cell(index: Int): String = if (index in cells.indices) cells[index].trim() else ""

        val rawDateTime = cell(dateTimeIdx)
        val rawDuration = cell(durationIdx).toIntOrNull()
        var startEpochSec = cell(startEpochIdx).toLongOrNull() ?: -1L
        var endEpochSec = cell(endEpochIdx).toLongOrNull() ?: -1L

        if ((startEpochSec <= 0L || endEpochSec < startEpochSec) &&
            rawDateTime.isNotEmpty() &&
            rawDuration != null &&
            rawDuration > 0
        ) {
            val parsedStart = parseDateTimeToEpochSec(rawDateTime, zone)
            if (parsedStart != null && parsedStart > 0L) {
                startEpochSec = parsedStart
                endEpochSec = parsedStart + rawDuration * 60L
            }
        }

        if (startEpochSec <= 0L || endEpochSec < startEpochSec) {
            invalidCount++
            continue
        }

        val durationMinutes = if (rawDuration != null && rawDuration > 0) {
            rawDuration
        } else {
            ((endEpochSec - startEpochSec) / 60L).toInt().coerceAtLeast(1)
        }
        val timestamp = startEpochSec * 1000L
        val startBpm = cell(startBpmIdx).toIntOrNull()?.takeIf { it in 30..220 }
        val endBpm = cell(endBpmIdx).toIntOrNull()?.takeIf { it in 30..220 }
        val avgBpm = cell(avgBpmIdx).toIntOrNull()?.takeIf { it in 30..220 }
        val practiceMode = PracticeMode.fromId(cell(practiceTypeIdx))

        val dedupKey = startEpochSec to endEpochSec
        if (!existingKeys.add(dedupKey)) {
            skippedDuplicates++
            continue
        }

        val rawEntry = formatSessionHistoryRaw(
            timestamp = timestamp,
            minutes = durationMinutes,
            startSec = startEpochSec,
            endSec = endEpochSec,
            startBpm = startBpm,
            endBpm = endBpm,
            avgBpm = avgBpm,
            practiceMode = practiceMode
        )
        updatedSet.add(rawEntry)
        importedCount++
    }

    if (!hasHeader && importedCount == 0 && skippedDuplicates == 0 && invalidCount > 0) {
        throw IllegalArgumentException("No valid CSV session rows found")
    }

    val result = HistoryImportResult(
        importedCount = importedCount,
        skippedDuplicates = skippedDuplicates,
        invalidCount = invalidCount
    )
    return updatedSet to result
}

internal fun importSessionHistoryFromCsv(context: Context, csvContent: String): HistoryImportResult {
    val appContext = context.applicationContext ?: context
    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_SESSION_HISTORY, emptySet()) ?: emptySet()
        val (updatedSet, result) = mergeCsvIntoHistory(existingSet, csvContent)
        if (result.importedCount > 0) {
            prefs.edit().putStringSet(KEY_SESSION_HISTORY, updatedSet).apply()
        }
        return result
    }
}
