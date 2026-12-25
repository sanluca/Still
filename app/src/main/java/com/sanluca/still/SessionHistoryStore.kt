package com.sanluca.still

import android.content.Context
import android.util.Log
import com.sanluca.still.core.PracticeMode
import java.io.ByteArrayOutputStream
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

internal const val MAX_SESSION_NOTE_LENGTH = 200
private const val MAX_SESSION_GROUP_ID_LENGTH = 64

private const val EXT_KEY_SOURCE = "source"
private const val EXT_KEY_STEPS = "steps"
private const val EXT_KEY_NOTE = "note"
private const val EXT_KEY_GROUP = "group"
private val KNOWN_EXT_KEYS = setOf(EXT_KEY_SOURCE, EXT_KEY_STEPS, EXT_KEY_NOTE, EXT_KEY_GROUP)
private val PERCENT_HEX_CHARS = "0123456789ABCDEF".toCharArray()

private fun debugLogHistory(message: String) {
    if (BuildConfig.DEBUG) {
        try {
            Log.d("SessionHistoryStore", message)
        } catch (_: Throwable) {
            // Safe no-op in host JVM unit tests where android.util.Log is unmocked
        }
    }
}

internal enum class SessionSource(val id: String) {
    PHONE("phone"),
    WATCH("watch");

    companion object {
        fun fromId(raw: String?): SessionSource? {
            val normalized = raw?.trim()?.lowercase(Locale.US) ?: return null
            if (normalized.isEmpty()) return null
            return entries.firstOrNull { it.id == normalized }
        }
    }
}

internal fun sanitizeSessionSteps(raw: Int?): Int? = raw?.takeIf { it >= 0 }

internal fun sanitizeSessionNote(raw: String?): String? {
    if (raw == null) return null
    val singleLine = raw
        .replace("\r\n", " ")
        .replace('\r', ' ')
        .replace('\n', ' ')
        .trim()
    if (singleLine.isEmpty()) return null
    return singleLine.take(MAX_SESSION_NOTE_LENGTH).trimEnd().takeIf { it.isNotEmpty() }
}

internal fun sanitizeSessionGroupId(raw: String?): String? {
    if (raw == null) return null
    val cleaned = raw
        .replace("\r\n", "")
        .replace('\r', ' ')
        .replace('\n', ' ')
        .trim()
    if (cleaned.isEmpty()) return null
    return cleaned.take(MAX_SESSION_GROUP_ID_LENGTH).trimEnd().takeIf { it.isNotEmpty() }
}

internal fun percentEncodeUtf8(value: String): String {
    val bytes = value.toByteArray(Charsets.UTF_8)
    val sb = StringBuilder(bytes.size)
    for (b in bytes) {
        val code = b.toInt() and 0xFF
        val isUnreserved = (code in 'A'.code..'Z'.code) ||
            (code in 'a'.code..'z'.code) ||
            (code in '0'.code..'9'.code) ||
            code == '-'.code || code == '_'.code || code == '.'.code || code == '~'.code
        if (isUnreserved) {
            sb.append(code.toChar())
        } else {
            sb.append('%')
            sb.append(PERCENT_HEX_CHARS[code ushr 4])
            sb.append(PERCENT_HEX_CHARS[code and 0x0F])
        }
    }
    return sb.toString()
}

internal fun percentDecodeUtf8(encoded: String): String? {
    val buffer = ByteArrayOutputStream(encoded.length)
    var i = 0
    while (i < encoded.length) {
        val ch = encoded[i]
        if (ch == '%') {
            if (i + 2 >= encoded.length) return null
            val hi = Character.digit(encoded[i + 1], 16)
            val lo = Character.digit(encoded[i + 2], 16)
            if (hi == -1 || lo == -1) return null
            buffer.write((hi shl 4) or lo)
            i += 3
        } else if (ch.code < 0x80) {
            buffer.write(ch.code)
            i++
        } else {
            val bytes = ch.toString().toByteArray(Charsets.UTF_8)
            buffer.write(bytes, 0, bytes.size)
            i++
        }
    }
    return buffer.toString(Charsets.UTF_8.name())
}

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
    val practiceMode: PracticeMode = PracticeMode.MEDITATION,
    val source: SessionSource? = null,
    val steps: Int? = null,
    val note: String? = null,
    val groupId: String? = null,
    val extraFields: Map<String, String> = emptyMap()
)

internal data class PendingSessionEntry(
    val durationSec: Int,
    val startEpochSec: Long,
    val endEpochSec: Long,
    val rawString: String,
    val practiceMode: PracticeMode = PracticeMode.MEDITATION,
    val source: SessionSource? = null,
    val steps: Int? = null,
    val note: String? = null,
    val groupId: String? = null
)

internal fun formatPendingWatchSessionRaw(
    durationSec: Int,
    startEpochSec: Long,
    endEpochSec: Long,
    practiceMode: PracticeMode = PracticeMode.MEDITATION,
    source: SessionSource? = null
): String = when {
    source != null ->
        "$durationSec|$startEpochSec|$endEpochSec|${practiceMode.id}|${source.id}"
    practiceMode == PracticeMode.MEDITATION ->
        "$durationSec|$startEpochSec|$endEpochSec"
    else ->
        "$durationSec|$startEpochSec|$endEpochSec|${practiceMode.id}"
}

internal fun parsePendingWatchSessionRaw(raw: String): PendingSessionEntry? {
    val parts = raw.split("|")
    if (parts.size < 3) return null
    val dur = parts[0].toIntOrNull() ?: 0
    val start = parts[1].toLongOrNull() ?: 0L
    val end = parts[2].toLongOrNull() ?: 0L
    val mode = PracticeMode.fromId(parts.getOrNull(3))
    val source = SessionSource.fromId(parts.getOrNull(4))
    return PendingSessionEntry(
        durationSec = dur,
        startEpochSec = start,
        endEpochSec = end,
        rawString = raw,
        practiceMode = mode,
        source = source
    )
}

internal fun formatSessionHistoryRaw(
    timestamp: Long,
    minutes: Int,
    startSec: Long,
    endSec: Long,
    startBpm: Int? = null,
    endBpm: Int? = null,
    avgBpm: Int? = null,
    practiceMode: PracticeMode = PracticeMode.MEDITATION,
    source: SessionSource? = null,
    steps: Int? = null,
    note: String? = null,
    groupId: String? = null,
    extraFields: Map<String, String> = emptyMap()
): String {
    val validStartBpm = startBpm?.takeIf { it in 30..220 }
    val validEndBpm = endBpm?.takeIf { it in 30..220 }
    val validAvgBpm = avgBpm?.takeIf { it in 30..220 }
    val hasHr = validStartBpm != null || validEndBpm != null || validAvgBpm != null

    val cleanSteps = sanitizeSessionSteps(steps)
    val cleanNote = sanitizeSessionNote(note)
    val cleanGroupId = sanitizeSessionGroupId(groupId)
    val cleanExtraFields = LinkedHashMap<String, String>()
    for ((rawKey, value) in extraFields) {
        val key = rawKey.trim()
        if (key.isNotEmpty() && key !in KNOWN_EXT_KEYS) {
            cleanExtraFields[key] = value
        }
    }

    val hasExtended = source != null ||
        cleanSteps != null ||
        cleanNote != null ||
        cleanGroupId != null ||
        cleanExtraFields.isNotEmpty()

    if (hasExtended) {
        val extTokens = ArrayList<String>(4 + cleanExtraFields.size)
        if (source != null) {
            extTokens.add("$EXT_KEY_SOURCE=${percentEncodeUtf8(source.id)}")
        }
        if (cleanSteps != null) {
            extTokens.add("$EXT_KEY_STEPS=$cleanSteps")
        }
        if (cleanNote != null) {
            extTokens.add("$EXT_KEY_NOTE=${percentEncodeUtf8(cleanNote)}")
        }
        if (cleanGroupId != null) {
            extTokens.add("$EXT_KEY_GROUP=${percentEncodeUtf8(cleanGroupId)}")
        }
        for ((key, value) in cleanExtraFields) {
            extTokens.add("${percentEncodeUtf8(key)}=${percentEncodeUtf8(value)}")
        }
        val extField = extTokens.joinToString("&")
        return "$timestamp|$minutes|$startSec|$endSec|${validStartBpm ?: 0}|${validEndBpm ?: 0}|${validAvgBpm ?: 0}|${practiceMode.id}|$extField"
    }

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

    var source: SessionSource? = null
    var steps: Int? = null
    var note: String? = null
    var groupId: String? = null
    val extraFields = LinkedHashMap<String, String>()

    val extRaw = parts.getOrNull(8)
    if (!extRaw.isNullOrBlank()) {
        for (token in extRaw.split("&")) {
            if (token.isEmpty()) continue
            val eqIdx = token.indexOf('=')
            if (eqIdx <= 0) {
                debugLogHistory("Ignoring malformed extended token in history entry: '$token'")
                continue
            }
            val decodedKey = percentDecodeUtf8(token.substring(0, eqIdx))?.trim()
            val decodedVal = percentDecodeUtf8(token.substring(eqIdx + 1))
            if (decodedKey.isNullOrEmpty() || decodedVal == null) {
                debugLogHistory("Ignoring invalid percent-encoded extended token in history entry")
                continue
            }
            when (decodedKey) {
                EXT_KEY_SOURCE -> source = SessionSource.fromId(decodedVal)
                EXT_KEY_STEPS -> steps = sanitizeSessionSteps(decodedVal.toIntOrNull())
                EXT_KEY_NOTE -> note = sanitizeSessionNote(decodedVal)
                EXT_KEY_GROUP -> groupId = sanitizeSessionGroupId(decodedVal)
                else -> extraFields[decodedKey] = decodedVal
            }
        }
    }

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
        practiceMode = practiceMode,
        source = source,
        steps = steps,
        note = note,
        groupId = groupId,
        extraFields = if (extraFields.isEmpty()) emptyMap() else extraFields
    )
}

internal fun savePendingWatchSession(
    context: Context,
    durationSec: Int,
    startInstant: Instant,
    endInstant: Instant,
    practiceMode: PracticeMode = PracticeMode.MEDITATION,
    source: SessionSource? = null
) {
    if (durationSec <= 0 || startInstant.epochSecond <= 0L || endInstant.epochSecond <= startInstant.epochSecond) {
        return
    }
    val appContext = context.applicationContext ?: context
    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_PENDING_HEALTH_SESSIONS, emptySet())?.toSet() ?: emptySet()
        val raw = formatPendingWatchSessionRaw(
            durationSec = durationSec,
            startEpochSec = startInstant.epochSecond,
            endEpochSec = endInstant.epochSecond,
            practiceMode = practiceMode,
            source = source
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
            debugLogHistory("Queued pending HC session mode=${practiceMode.id} source=${source?.id ?: "legacy"} [${startInstant.epochSecond}..${endInstant.epochSecond}]")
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
        val existingSet = prefs.getStringSet(KEY_PENDING_HEALTH_SESSIONS, emptySet())?.toSet() ?: emptySet()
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
    practiceMode: PracticeMode = PracticeMode.MEDITATION,
    source: SessionSource? = null,
    steps: Int? = null,
    note: String? = null,
    groupId: String? = null,
    extraFields: Map<String, String> = emptyMap()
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
        practiceMode = practiceMode,
        source = source,
        steps = steps,
        note = note,
        groupId = groupId,
        extraFields = extraFields
    )

    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_SESSION_HISTORY, emptySet())?.toSet() ?: emptySet()
        val updatedSet = existingSet.toMutableSet()
        updatedSet.add(newEntry)
        prefs.edit().putStringSet(KEY_SESSION_HISTORY, updatedSet).apply()
        debugLogHistory("Saved local history mode=${practiceMode.id} source=${source?.id ?: "legacy"} [$startSec..$endSec]")
    }
}

internal fun updateSessionNoteInSet(
    existingSet: Set<String>,
    startEpochSec: Long,
    endEpochSec: Long,
    newNote: String?
): Set<String> {
    val updatedSet = LinkedHashSet<String>(existingSet.size)
    var matchedEntry: SessionLogEntry? = null
    for (raw in existingSet) {
        val parsed = parseSessionHistoryRaw(raw)
        if (parsed != null &&
            parsed.startEpochSec == startEpochSec &&
            parsed.endEpochSec == endEpochSec
        ) {
            if (matchedEntry == null) {
                matchedEntry = parsed
            }
        } else {
            // Preserva intatte tutte le altre righe, incluse legacy o non parsabili
            updatedSet.add(raw)
        }
    }
    val target = matchedEntry ?: return existingSet.toSet()
    val updatedRaw = formatSessionHistoryRaw(
        timestamp = target.id,
        minutes = target.durationMinutes,
        startSec = target.startEpochSec,
        endSec = target.endEpochSec,
        startBpm = target.startBpm,
        endBpm = target.endBpm,
        avgBpm = target.avgBpm,
        practiceMode = target.practiceMode,
        source = target.source,
        steps = target.steps,
        note = newNote,
        groupId = target.groupId,
        extraFields = target.extraFields
    )
    updatedSet.add(updatedRaw)
    return updatedSet
}

internal fun updateSessionNote(
    context: Context,
    startEpochSec: Long,
    endEpochSec: Long,
    newNote: String?
): Boolean {
    val appContext = context.applicationContext ?: context
    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_SESSION_HISTORY, emptySet())?.toSet() ?: emptySet()
        val updatedSet = updateSessionNoteInSet(existingSet, startEpochSec, endEpochSec, newNote)
        if (updatedSet == existingSet) return false
        prefs.edit().putStringSet(KEY_SESSION_HISTORY, updatedSet).apply()
        debugLogHistory("Updated note for session [$startEpochSec..$endEpochSec]")
        return true
    }
}

internal fun deleteSessionFromLocalHistory(context: Context, rawString: String) {
    val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_SESSION_HISTORY, emptySet())?.toSet() ?: emptySet()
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
    val invalidCount: Int,
    val updatedCount: Int = 0
)

private const val CSV_HEADER =
    "date_time,duration_minutes,start_epoch_sec,end_epoch_sec,start_bpm,end_bpm,avg_bpm,practice_type,source,steps,note,group_id"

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

private fun detectCsvDelimiter(content: String): Char {
    var inQuotes = false
    var commaCount = 0
    var semicolonCount = 0
    var i = 0
    while (i < content.length) {
        val ch = content[i]
        if (ch == '"') {
            if (inQuotes && i + 1 < content.length && content[i + 1] == '"') {
                i += 2
                continue
            }
            inQuotes = !inQuotes
        } else if (!inQuotes) {
            if (ch == '\n' || ch == '\r') {
                if (commaCount > 0 || semicolonCount > 0) break
            } else if (ch == ',') {
                commaCount++
            } else if (ch == ';') {
                semicolonCount++
            }
        }
        i++
    }
    return if (semicolonCount > commaCount) ';' else ','
}

private fun parseCsvRecords(content: String, delimiter: Char): List<List<String>> {
    val records = mutableListOf<List<String>>()
    var fields = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var i = 0

    while (i < content.length) {
        val ch = content[i]
        if (inQuotes) {
            if (ch == '"') {
                if (i + 1 < content.length && content[i + 1] == '"') {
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
                '"' -> {
                    if (current.isBlank()) {
                        current.setLength(0)
                        inQuotes = true
                    } else {
                        current.append(ch)
                    }
                }
                delimiter -> {
                    fields.add(current.toString().trim())
                    current.setLength(0)
                }
                '\r', '\n' -> {
                    if (ch == '\r' && i + 1 < content.length && content[i + 1] == '\n') {
                        i++
                    }
                    fields.add(current.toString().trim())
                    current.setLength(0)
                    if (fields.any { it.isNotEmpty() }) {
                        records.add(fields)
                    }
                    fields = mutableListOf()
                }
                else -> current.append(ch)
            }
        }
        i++
    }

    if (current.isNotEmpty() || fields.isNotEmpty()) {
        fields.add(current.toString().trim())
        if (fields.any { it.isNotEmpty() }) {
            records.add(fields)
        }
    }
    return records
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
            entry.practiceMode.id,
            entry.source?.id.orEmpty(),
            sanitizeSessionSteps(entry.steps)?.toString().orEmpty(),
            sanitizeSessionNote(entry.note).orEmpty(),
            sanitizeSessionGroupId(entry.groupId).orEmpty()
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

/** Limiti di sanità per l'import CSV: durata massima di una sessione e margine massimo nel futuro (24h). */
internal const val MAX_IMPORTED_SESSION_DURATION_SEC = 86_400L
internal const val MAX_IMPORTED_SESSION_FUTURE_MARGIN_SEC = 86_400L

internal fun mergeCsvIntoHistory(
    existingSet: Set<String>,
    csvContent: String,
    zone: ZoneId = ZoneId.systemDefault(),
    nowEpochSec: Long = Instant.now().epochSecond
): Pair<Set<String>, HistoryImportResult> {
    val cleanedContent = csvContent.removePrefix("\uFEFF")
    if (cleanedContent.isBlank()) {
        throw IllegalArgumentException("Empty CSV content")
    }

    val delimiter = detectCsvDelimiter(cleanedContent)
    val allRows = parseCsvRecords(cleanedContent, delimiter)
    if (allRows.isEmpty()) {
        throw IllegalArgumentException("Empty CSV content")
    }

    val firstRow = allRows.first()
    val normalizedHeader = firstRow.map { it.trim().lowercase(Locale.US) }
    val knownHeaders = setOf(
        "date_time",
        "duration_minutes",
        "start_epoch_sec",
        "end_epoch_sec",
        "start_bpm",
        "end_bpm",
        "avg_bpm",
        "practice_type",
        "source",
        "steps",
        "note",
        "group_id"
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
    val sourceIdx = if (hasHeader) normalizedHeader.indexOf("source") else 8
    val stepsIdx = if (hasHeader) normalizedHeader.indexOf("steps") else 9
    val noteIdx = if (hasHeader) normalizedHeader.indexOf("note") else 10
    val groupIdIdx = if (hasHeader) normalizedHeader.indexOf("group_id") else 11

    val dataRows = if (hasHeader) allRows.drop(1) else allRows

    var importedCount = 0
    var skippedDuplicates = 0
    var invalidCount = 0
    var updatedCount = 0

    val updatedSet = existingSet.toMutableSet()
    val existingRawByKey = HashMap<Pair<Long, Long>, String>(existingSet.size)

    for (raw in existingSet) {
        val parsed = parseSessionHistoryRaw(raw)
        if (parsed != null && parsed.startEpochSec > 0L && parsed.endEpochSec >= parsed.startEpochSec) {
            existingRawByKey.putIfAbsent(parsed.startEpochSec to parsed.endEpochSec, raw)
        }
    }

    for (cells in dataRows) {
        fun cell(index: Int): String = if (index in cells.indices) cells[index].trim() else ""

        val rawDateTime = cell(dateTimeIdx)
        val rawDuration = cell(durationIdx).toIntOrNull()
        var startEpochSec = cell(startEpochIdx).toLongOrNull() ?: -1L
        var endEpochSec = cell(endEpochIdx).toLongOrNull() ?: -1L

        if ((startEpochSec <= 0L || endEpochSec <= startEpochSec) &&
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

        // Scarta righe corrotte: end <= start, durata > 24h o timestamp oltre +24h da adesso.
        // Nessuna soglia minima: i segmenti concatenati da 10..59s sono validi.
        if (startEpochSec <= 0L ||
            endEpochSec <= startEpochSec ||
            endEpochSec - startEpochSec > MAX_IMPORTED_SESSION_DURATION_SEC ||
            endEpochSec > nowEpochSec + MAX_IMPORTED_SESSION_FUTURE_MARGIN_SEC
        ) {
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
        val source = SessionSource.fromId(cell(sourceIdx))
        val steps = sanitizeSessionSteps(cell(stepsIdx).toIntOrNull())
        val note = sanitizeSessionNote(cell(noteIdx))
        val groupId = sanitizeSessionGroupId(cell(groupIdIdx))

        val dedupKey = startEpochSec to endEpochSec
        val existingRaw = existingRawByKey[dedupKey]
        if (existingRaw != null) {
            val existingEntry = parseSessionHistoryRaw(existingRaw)
            if (existingEntry != null) {
                val mergedSource = existingEntry.source ?: source
                val mergedSteps = existingEntry.steps ?: steps
                val mergedNote = existingEntry.note ?: note
                val mergedGroupId = existingEntry.groupId ?: groupId
                val enriched = mergedSource != existingEntry.source ||
                    mergedSteps != existingEntry.steps ||
                    mergedNote != existingEntry.note ||
                    mergedGroupId != existingEntry.groupId
                if (enriched) {
                    val enrichedRaw = formatSessionHistoryRaw(
                        timestamp = existingEntry.id,
                        minutes = existingEntry.durationMinutes,
                        startSec = existingEntry.startEpochSec,
                        endSec = existingEntry.endEpochSec,
                        startBpm = existingEntry.startBpm,
                        endBpm = existingEntry.endBpm,
                        avgBpm = existingEntry.avgBpm,
                        practiceMode = existingEntry.practiceMode,
                        source = mergedSource,
                        steps = mergedSteps,
                        note = mergedNote,
                        groupId = mergedGroupId,
                        extraFields = existingEntry.extraFields
                    )
                    updatedSet.remove(existingRaw)
                    updatedSet.add(enrichedRaw)
                    existingRawByKey[dedupKey] = enrichedRaw
                    updatedCount++
                    continue
                }
            }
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
            practiceMode = practiceMode,
            source = source,
            steps = steps,
            note = note,
            groupId = groupId
        )
        updatedSet.add(rawEntry)
        existingRawByKey[dedupKey] = rawEntry
        importedCount++
    }

    if (!hasHeader && importedCount == 0 && updatedCount == 0 && skippedDuplicates == 0 && invalidCount > 0) {
        throw IllegalArgumentException("No valid CSV session rows found")
    }

    val result = HistoryImportResult(
        importedCount = importedCount,
        skippedDuplicates = skippedDuplicates,
        invalidCount = invalidCount,
        updatedCount = updatedCount
    )
    debugLogHistory(
        "CSV merge complete: imported=$importedCount updated=$updatedCount skipped=$skippedDuplicates invalid=$invalidCount"
    )
    return updatedSet to result
}

internal fun importSessionHistoryFromCsv(context: Context, csvContent: String): HistoryImportResult {
    val appContext = context.applicationContext ?: context
    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    synchronized(historyPrefsLock) {
        val existingSet = prefs.getStringSet(KEY_SESSION_HISTORY, emptySet())?.toSet() ?: emptySet()
        val (updatedSet, result) = mergeCsvIntoHistory(existingSet, csvContent)
        if (result.importedCount > 0 || result.updatedCount > 0) {
            prefs.edit().putStringSet(KEY_SESSION_HISTORY, updatedSet).apply()
        }
        return result
    }
}
