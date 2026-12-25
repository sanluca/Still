package com.sanluca.still

import androidx.health.connect.client.feature.ExperimentalMindfulnessSessionApi
import androidx.health.connect.client.records.MindfulnessSessionRecord
import androidx.health.connect.client.records.metadata.Device
import com.sanluca.still.core.PracticeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class SessionHistoryStoreTest {

    private fun entryOn(
        date: LocalDate,
        hour: Int = 10,
        durationMinutes: Int = 10,
        zone: ZoneId = ZoneId.systemDefault(),
        startBpm: Int? = null,
        endBpm: Int? = null,
        avgBpm: Int? = null,
        practiceMode: PracticeMode = PracticeMode.MEDITATION
    ): SessionLogEntry {
        val startSec = date.atTime(LocalTime.of(hour, 0)).atZone(zone).toEpochSecond()
        val endSec = startSec + durationMinutes * 60L
        return SessionLogEntry(
            id = startSec * 1000L,
            dateFormatted = "",
            durationMinutes = durationMinutes,
            startEpochSec = startSec,
            endEpochSec = endSec,
            rawString = formatSessionHistoryRaw(
                timestamp = startSec * 1000L,
                minutes = durationMinutes,
                startSec = startSec,
                endSec = endSec,
                startBpm = startBpm,
                endBpm = endBpm,
                avgBpm = avgBpm,
                practiceMode = practiceMode
            ),
            startBpm = startBpm,
            endBpm = endBpm,
            avgBpm = avgBpm,
            practiceMode = practiceMode
        )
    }

    @Test
    fun calculateStreakDays_handlesEmptyTodayYesterdayGapAndDuplicates() {
        assertEquals(0, calculateStreakDays(emptyList()))

        val today = LocalDate.now(ZoneId.systemDefault())
        assertEquals(1, calculateStreakDays(listOf(entryOn(today))))

        // Multiple sessions on the same day count as a single day
        assertEquals(
            3,
            calculateStreakDays(
                listOf(
                    entryOn(today, hour = 8),
                    entryOn(today, hour = 19),
                    entryOn(today.minusDays(1)),
                    entryOn(today.minusDays(2)),
                    entryOn(today.minusDays(4)) // gap at -3 breaks streak
                )
            )
        )

        // Not yet meditated today: streak continues from yesterday
        assertEquals(
            2,
            calculateStreakDays(
                listOf(
                    entryOn(today.minusDays(1)),
                    entryOn(today.minusDays(2))
                )
            )
        )

        // Last session was 2 days ago: current streak is 0
        assertEquals(0, calculateStreakDays(listOf(entryOn(today.minusDays(2)))))
    }

    @Test
    fun calculateBestStreakDays_findsLongestHistoricalRun() {
        assertEquals(0, calculateBestStreakDays(emptyList()))

        val base = LocalDate.of(2025, 5, 1)
        val history = listOf(
            entryOn(base),
            entryOn(base, hour = 20), // duplicate day
            entryOn(base.plusDays(1)),
            entryOn(base.plusDays(2)),
            entryOn(base.plusDays(3)), // 4-day run
            entryOn(base.plusDays(10)),
            entryOn(base.plusDays(11)) // 2-day run
        )
        assertEquals(4, calculateBestStreakDays(history))
    }

    @Test
    fun formatHistoryAsCsv_andMergeRoundTrip_preservesSessionsAndHeartRate() {
        val utc = ZoneId.of("UTC")
        val e1 = entryOn(
            date = LocalDate.of(2026, 3, 10),
            hour = 7,
            durationMinutes = 15,
            zone = utc,
            startBpm = 68,
            endBpm = 61,
            avgBpm = 64
        )
        val e2 = entryOn(
            date = LocalDate.of(2026, 3, 11),
            hour = 21,
            durationMinutes = 20,
            zone = utc
        )

        val csv = formatHistoryAsCsv(listOf(e1, e2), zone = utc)
        val lines = csv.lines()
        assertEquals(3, lines.size)
        assertEquals(
            "date_time,duration_minutes,start_epoch_sec,end_epoch_sec,start_bpm,end_bpm,avg_bpm,practice_type,source,steps,note,group_id",
            lines[0]
        )
        assertEquals(
            "2026-03-10 07:00,15,${e1.startEpochSec},${e1.endEpochSec},68,61,64,meditation,,,,",
            lines[1]
        )
        assertEquals(
            "2026-03-11 21:00,20,${e2.startEpochSec},${e2.endEpochSec},,,,meditation,,,,",
            lines[2]
        )

        val (merged, result) = mergeCsvIntoHistory(emptySet(), csv, zone = utc)
        assertEquals(2, result.importedCount)
        assertEquals(0, result.skippedDuplicates)
        assertEquals(0, result.invalidCount)
        assertTrue(merged.contains("${e1.startEpochSec * 1000L}|15|${e1.startEpochSec}|${e1.endEpochSec}|68|61|64"))
        assertTrue(merged.contains("${e2.startEpochSec * 1000L}|20|${e2.startEpochSec}|${e2.endEpochSec}"))

        // Re-importing the same CSV skips both as duplicates
        val (mergedAgain, secondResult) = mergeCsvIntoHistory(merged, csv, zone = utc)
        assertEquals(0, secondResult.importedCount)
        assertEquals(2, secondResult.skippedDuplicates)
        assertEquals(0, secondResult.invalidCount)
        assertEquals(merged, mergedAgain)
    }

    @Test
    fun mergeCsvIntoHistory_supportsBomSemicolonFallbackDateAndValidatesBpm() {
        val utc = ZoneId.of("UTC")
        val csv = buildString {
            append('\uFEFF')
            appendLine("date_time;duration_minutes;start_epoch_sec;end_epoch_sec;start_bpm;end_bpm;avg_bpm")
            // Valid via fallback dd/MM/yyyy HH:mm + out-of-range BPM filtered out
            appendLine("\"15/04/2026 08:30\";12;;;20;250;65")
            // Duplicate of the same fallback timestamp inside the same file
            appendLine("2026-04-15 08:30;12;;;;;")
            // Invalid row (missing epoch and unparseable date)
            appendLine("not-a-date;0;;;;;")
        }

        val (updated, result) = mergeCsvIntoHistory(emptySet(), csv, zone = utc)
        assertEquals(1, result.importedCount)
        assertEquals(1, result.skippedDuplicates)
        assertEquals(1, result.invalidCount)

        val expectedStart = LocalDate.of(2026, 4, 15)
            .atTime(8, 30)
            .atZone(utc)
            .toEpochSecond()
        val expectedEnd = expectedStart + 12 * 60L
        assertEquals(
            setOf("${expectedStart * 1000L}|12|$expectedStart|$expectedEnd|0|0|65"),
            updated
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun mergeCsvIntoHistory_throwsOnEmptyContent() {
        mergeCsvIntoHistory(emptySet(), "   \n  ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun mergeCsvIntoHistory_throwsOnHeaderlessGarbage() {
        mergeCsvIntoHistory(emptySet(), "foo,bar,baz\ninvalid,row,here")
    }

    @Test
    fun mergeCsvIntoHistory_discardsCorruptedRowsButAcceptsShortChainedSegments() {
        val utc = ZoneId.of("UTC")
        val now = 1_800_000_000L
        val header =
            "date_time,duration_minutes,start_epoch_sec,end_epoch_sec,start_bpm,end_bpm,avg_bpm,practice_type,source,steps,note,group_id"
        fun row(start: Long, end: Long, minutes: Int = 1, type: String = "meditation") =
            ",$minutes,$start,$end,,,,$type,,,,"

        val shortSegmentStart = 1_790_000_000L // segmento concatenato da 15s: valido
        val exactly24hStart = 1_780_000_000L // durata esattamente 24h: valida
        val futureEdgeEnd = now + 86_400L // esattamente +24h da now: valido
        val csv = listOf(
            header,
            row(shortSegmentStart, shortSegmentStart + 15L, type = "five_rites"),
            row(exactly24hStart, exactly24hStart + 86_400L, minutes = 1440),
            row(futureEdgeEnd - 600L, futureEdgeEnd),
            row(1_790_100_000L, 1_790_100_000L), // end == start
            row(1_790_200_100L, 1_790_200_000L), // end < start
            row(1_770_000_000L, 1_770_000_000L + 86_401L, minutes = 1440), // > 24h
            row(now + 86_401L - 600L, now + 86_401L) // oltre +24h nel futuro
        ).joinToString("\n")

        val (merged, result) = mergeCsvIntoHistory(emptySet(), csv, zone = utc, nowEpochSec = now)

        assertEquals(3, result.importedCount)
        assertEquals(4, result.invalidCount)
        assertEquals(0, result.skippedDuplicates)
        assertEquals(3, merged.size)
        assertTrue(merged.any { it.contains("|$shortSegmentStart|${shortSegmentStart + 15L}") })
        assertTrue(merged.any { it.contains("|$exactly24hStart|${exactly24hStart + 86_400L}") })
        assertTrue(merged.any { it.contains("|${futureEdgeEnd - 600L}|$futureEdgeEnd") })
    }

    @Test
    fun historyAndPendingRawFormats_preserveBackwardCompatibilityAndPracticeModes() {
        // Legacy 4-field meditation entry
        val legacyMed = parseSessionHistoryRaw("1773126000000|10|1773126000|1773126600")
        assertNotNull(legacyMed)
        assertEquals(PracticeMode.MEDITATION, legacyMed!!.practiceMode)
        assertNull(legacyMed.avgBpm)

        // Legacy 7-field meditation entry with HR
        val legacyHr = parseSessionHistoryRaw("1773126000000|10|1773126000|1773126600|70|62|65")
        assertNotNull(legacyHr)
        assertEquals(PracticeMode.MEDITATION, legacyHr!!.practiceMode)
        assertEquals(65, legacyHr.avgBpm)

        // New 8-field breathing entry without HR
        val breathingRaw = formatSessionHistoryRaw(
            timestamp = 1773126000000L,
            minutes = 5,
            startSec = 1773126000L,
            endSec = 1773126300L,
            practiceMode = PracticeMode.BREATHING
        )
        val parsedBreathing = parseSessionHistoryRaw(breathingRaw)
        assertNotNull(parsedBreathing)
        assertEquals(PracticeMode.BREATHING, parsedBreathing!!.practiceMode)
        assertNull(parsedBreathing.avgBpm)

        // New 8-field five_rites entry with HR
        val ritesRaw = formatSessionHistoryRaw(
            timestamp = 1773127000000L,
            minutes = 8,
            startSec = 1773127000L,
            endSec = 1773127480L,
            startBpm = 72,
            endBpm = 94,
            avgBpm = 85,
            practiceMode = PracticeMode.FIVE_RITES
        )
        val parsedRites = parseSessionHistoryRaw(ritesRaw)
        assertNotNull(parsedRites)
        assertEquals(PracticeMode.FIVE_RITES, parsedRites!!.practiceMode)
        assertEquals(85, parsedRites.avgBpm)

        // Pending watch queue: legacy 3-field & new 4-field
        val legacyPending = parsePendingWatchSessionRaw("600|1773126000|1773126600")
        assertNotNull(legacyPending)
        assertEquals(PracticeMode.MEDITATION, legacyPending!!.practiceMode)

        val ritesPendingRaw = formatPendingWatchSessionRaw(480, 1773127000L, 1773127480L, PracticeMode.FIVE_RITES)
        assertEquals("480|1773127000|1773127480|five_rites", ritesPendingRaw)
        val parsedRitesPending = parsePendingWatchSessionRaw(ritesPendingRaw)
        assertNotNull(parsedRitesPending)
        assertEquals(PracticeMode.FIVE_RITES, parsedRitesPending!!.practiceMode)
    }

    @Test
    fun csvRoundTrip_preservesBreathingAndFiveRitesPracticeTypes() {
        val utc = ZoneId.of("UTC")
        val breathing = entryOn(
            date = LocalDate.of(2026, 6, 1),
            hour = 7,
            durationMinutes = 5,
            zone = utc,
            practiceMode = PracticeMode.BREATHING
        )
        val rites = entryOn(
            date = LocalDate.of(2026, 6, 1),
            hour = 8,
            durationMinutes = 9,
            zone = utc,
            avgBpm = 88,
            practiceMode = PracticeMode.FIVE_RITES
        )

        val csv = formatHistoryAsCsv(listOf(breathing, rites), zone = utc)
        val (merged, result) = mergeCsvIntoHistory(emptySet(), csv, zone = utc)
        assertEquals(2, result.importedCount)

        val parsed = merged.mapNotNull { parseSessionHistoryRaw(it) }.sortedBy { it.startEpochSec }
        assertEquals(2, parsed.size)
        assertEquals(PracticeMode.BREATHING, parsed[0].practiceMode)
        assertEquals(PracticeMode.FIVE_RITES, parsed[1].practiceMode)
        assertEquals(88, parsed[1].avgBpm)
    }

    @OptIn(ExperimentalMindfulnessSessionApi::class)
    @Test
    fun healthConnectSessionType_mapsEachPracticeModeCorrectly() {
        assertEquals(
            MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_MEDITATION,
            mindfulnessSessionTypeFor(PracticeMode.MEDITATION)
        )
        assertEquals(
            MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_BREATHING,
            mindfulnessSessionTypeFor(PracticeMode.BREATHING)
        )
        assertEquals(
            MindfulnessSessionRecord.MINDFULNESS_SESSION_TYPE_MOVEMENT,
            mindfulnessSessionTypeFor(PracticeMode.FIVE_RITES)
        )
    }

    @Test
    fun resolveHealthConnectDevice_mapsWatchAndPhoneCorrectly() {
        val watchDevice = resolveHealthConnectDevice(SessionSource.WATCH, "Google", "Pixel 9")
        assertEquals(Device.TYPE_WATCH, watchDevice.type)
        assertNull(watchDevice.manufacturer)
        assertNull(watchDevice.model)

        val phoneDevice = resolveHealthConnectDevice(SessionSource.PHONE, "Google", "Pixel 9")
        assertEquals(Device.TYPE_PHONE, phoneDevice.type)
        assertEquals("Google", phoneDevice.manufacturer)
        assertEquals("Pixel 9", phoneDevice.model)

        val legacyDevice = resolveHealthConnectDevice(null, "Google", "Pixel 9")
        assertEquals(Device.TYPE_PHONE, legacyDevice.type)
        assertEquals("Google", legacyDevice.manufacturer)
        assertEquals("Pixel 9", legacyDevice.model)
    }

    @Test
    fun healthConnectDeleteHelpers_buildDeterministicIdAndGuardChainedFallback() {
        assertEquals("still-1000-1600", healthClientRecordIdFor(1000L, 1600L))

        val utc = ZoneId.of("UTC")
        val legacySolo = entryOn(LocalDate.of(2025, 1, 10), hour = 8, durationMinutes = 10, zone = utc)
        val modernWithSource = legacySolo.copy(source = SessionSource.PHONE)
        val modernWithGroup = legacySolo.copy(groupId = "chain-1")
        val breathing = entryOn(
            LocalDate.of(2025, 1, 10), hour = 9, durationMinutes = 5, zone = utc,
            practiceMode = PracticeMode.BREATHING
        )
        val chainedRites = entryOn(
            LocalDate.of(2026, 6, 1), hour = 7, durationMinutes = 10, zone = utc,
            practiceMode = PracticeMode.FIVE_RITES
        )
        val chainedMeditation = SessionLogEntry(
            id = chainedRites.endEpochSec * 1000L,
            dateFormatted = "",
            durationMinutes = 15,
            startEpochSec = chainedRites.endEpochSec,
            endEpochSec = chainedRites.endEpochSec + 900L,
            rawString = formatSessionHistoryRaw(
                chainedRites.endEpochSec * 1000L, 15,
                chainedRites.endEpochSec, chainedRites.endEpochSec + 900L
            ),
            practiceMode = PracticeMode.MEDITATION
        )

        val history = listOf(legacySolo, breathing, chainedRites, chainedMeditation)
        assertTrue(shouldAllowLegacyTimeRangeDeleteFallback(legacySolo, history))
        assertFalse(shouldAllowLegacyTimeRangeDeleteFallback(modernWithSource, history))
        assertFalse(shouldAllowLegacyTimeRangeDeleteFallback(modernWithGroup, history))
        assertFalse(shouldAllowLegacyTimeRangeDeleteFallback(breathing, history))
        assertFalse(shouldAllowLegacyTimeRangeDeleteFallback(chainedRites, history))
        assertFalse(shouldAllowLegacyTimeRangeDeleteFallback(chainedMeditation, history))
    }

    @Test
    fun formatAndParseSessionHistoryRaw_legacyFormatsUnchangedAndSourceRemainsNull() {
        val raw4 = formatSessionHistoryRaw(1773126000000L, 10, 1773126000L, 1773126600L)
        assertEquals("1773126000000|10|1773126000|1773126600", raw4)
        val parsed4 = parseSessionHistoryRaw(raw4)!!
        assertNull(parsed4.source)
        assertNull(parsed4.steps)
        assertNull(parsed4.note)
        assertNull(parsed4.groupId)
        assertTrue(parsed4.extraFields.isEmpty())

        val raw7 = formatSessionHistoryRaw(
            1773126000000L, 10, 1773126000L, 1773126600L,
            startBpm = 70, endBpm = 62, avgBpm = 65
        )
        assertEquals("1773126000000|10|1773126000|1773126600|70|62|65", raw7)
        assertNull(parseSessionHistoryRaw(raw7)!!.source)

        val raw8 = formatSessionHistoryRaw(
            1773127000000L, 8, 1773127000L, 1773127480L,
            practiceMode = PracticeMode.FIVE_RITES
        )
        assertEquals("1773127000000|8|1773127000|1773127480|0|0|0|five_rites", raw8)
        assertNull(parseSessionHistoryRaw(raw8)!!.source)
    }

    @Test
    fun formatAndParseSessionHistoryRaw_extendedMeditationWatchAndSpecialCharsRoundTrip() {
        val trickyNote = "Calma | respiro, \"profondo\"; a&b=c èàùòì"
        val raw = formatSessionHistoryRaw(
            timestamp = 1773126000000L,
            minutes = 12,
            startSec = 1773126000L,
            endSec = 1773126720L,
            startBpm = 68,
            endBpm = 60,
            avgBpm = 63,
            practiceMode = PracticeMode.MEDITATION,
            source = SessionSource.WATCH,
            steps = 1250,
            note = "  $trickyNote\nseconda riga  ",
            groupId = "chain-1773126000"
        )

        val parts = raw.split("|")
        assertEquals(9, parts.size)
        assertEquals("meditation", parts[7]) // 8° campo esplicito anche per MEDITATION
        assertFalse(parts[8].contains("|"))

        val parsed = parseSessionHistoryRaw(raw)
        assertNotNull(parsed)
        assertEquals(PracticeMode.MEDITATION, parsed!!.practiceMode)
        assertEquals(SessionSource.WATCH, parsed.source)
        assertEquals(1250, parsed.steps)
        assertEquals("$trickyNote seconda riga", parsed.note)
        assertEquals("chain-1773126000", parsed.groupId)
        assertEquals(63, parsed.avgBpm)

        // Negativo in steps viene scartato, note > 200 caratteri troncate
        val rawSanitized = formatSessionHistoryRaw(
            timestamp = 1773126000000L,
            minutes = 5,
            startSec = 1773126000L,
            endSec = 1773126300L,
            source = SessionSource.PHONE,
            steps = -10,
            note = "a".repeat(250)
        )
        val parsedSanitized = parseSessionHistoryRaw(rawSanitized)!!
        assertNull(parsedSanitized.steps)
        assertEquals(MAX_SESSION_NOTE_LENGTH, parsedSanitized.note!!.length)
    }

    @Test
    fun parseAndUpdateSessionNote_preservesUnknownExtraFieldsAndLegacyRowsWithoutDuplicates() {
        val futureRaw =
            "1773126000000|15|1773126000|1773126900|70|64|66|meditation|source=watch&mood=calm&v=future&broken_token&bad=%ZZ"
        val parsed = parseSessionHistoryRaw(futureRaw)!!
        assertEquals(SessionSource.WATCH, parsed.source)
        assertEquals(linkedMapOf("mood" to "calm", "v" to "future"), parsed.extraFields)

        // Round-trip forward-compatible di extraFields in ordine stabile
        val legacyRow = "1773000000000|10|1773000000|1773000600"
        val untouchedLegacyOther = "1772000000000|20|1772000000|1772001200"
        val unparseableFutureRow = "corrupted_or_future_format_only"

        val initialSet = linkedSetOf(futureRaw, legacyRow, untouchedLegacyOther, unparseableFutureRow)

        // 1. updateSessionNote sulla riga con extraFields sconosciuti li preserva
        val afterFutureNote = updateSessionNoteInSet(
            existingSet = initialSet,
            startEpochSec = 1773126000L,
            endEpochSec = 1773126900L,
            newNote = "Mente quieta"
        )
        assertEquals(4, afterFutureNote.size)
        val updatedFuture = afterFutureNote
            .mapNotNull { parseSessionHistoryRaw(it) }
            .single { it.startEpochSec == 1773126000L }
        assertEquals("Mente quieta", updatedFuture.note)
        assertEquals(SessionSource.WATCH, updatedFuture.source)
        assertEquals(listOf("mood" to "calm", "v" to "future"), updatedFuture.extraFields.toList())
        assertTrue(afterFutureNote.contains(untouchedLegacyOther))
        assertTrue(afterFutureNote.contains(unparseableFutureRow))

        // 2. updateSessionNote su riga legacy a 4 campi: nessun duplicato, altre righe identiche
        val afterLegacyNote = updateSessionNoteInSet(
            existingSet = afterFutureNote,
            startEpochSec = 1773000000L,
            endEpochSec = 1773000600L,
            newNote = "Nota su sessione legacy"
        )
        assertEquals(4, afterLegacyNote.size)
        assertFalse(afterLegacyNote.contains(legacyRow))
        assertTrue(afterLegacyNote.contains(untouchedLegacyOther))
        assertTrue(afterLegacyNote.contains(unparseableFutureRow))
        val updatedLegacy = afterLegacyNote
            .mapNotNull { parseSessionHistoryRaw(it) }
            .single { it.startEpochSec == 1773000000L }
        assertEquals("Nota su sessione legacy", updatedLegacy.note)
        assertNull(updatedLegacy.source) // Non attribuisce erroneamente PHONE ai legacy
    }

    @Test
    fun pendingWatchSessionRaw_supportsLegacyAndExplicitSourceOnMeditation() {
        val legacy3 = formatPendingWatchSessionRaw(600, 1773126000L, 1773126600L)
        assertEquals("600|1773126000|1773126600", legacy3)
        val parsed3 = parsePendingWatchSessionRaw(legacy3)!!
        assertEquals(PracticeMode.MEDITATION, parsed3.practiceMode)
        assertNull(parsed3.source)

        val legacy4 = formatPendingWatchSessionRaw(300, 1773126000L, 1773126300L, PracticeMode.BREATHING)
        assertEquals("300|1773126000|1773126300|breathing", legacy4)
        val parsed4 = parsePendingWatchSessionRaw(legacy4)!!
        assertEquals(PracticeMode.BREATHING, parsed4.practiceMode)
        assertNull(parsed4.source)

        val watchMed = formatPendingWatchSessionRaw(
            durationSec = 600,
            startEpochSec = 1773126000L,
            endEpochSec = 1773126600L,
            practiceMode = PracticeMode.MEDITATION,
            source = SessionSource.WATCH
        )
        assertEquals("600|1773126000|1773126600|meditation|watch", watchMed)
        val parsedWatchMed = parsePendingWatchSessionRaw(watchMed)!!
        assertEquals(PracticeMode.MEDITATION, parsedWatchMed.practiceMode)
        assertEquals(SessionSource.WATCH, parsedWatchMed.source)
    }

    @Test
    fun csvImportAndMerge_handlesLegacy7And8ColsQuotedNotesAndNonDestructiveEnrichment() {
        val utc = ZoneId.of("UTC")

        // 1. Import legacy 8 colonne (senza source/steps/note/group_id)
        val legacyCsv8 = """
            date_time,duration_minutes,start_epoch_sec,end_epoch_sec,start_bpm,end_bpm,avg_bpm,practice_type
            2026-07-01 07:00,10,1782889200,1782889800,66,60,63,meditation
        """.trimIndent()
        val (afterLegacy8, res8) = mergeCsvIntoHistory(emptySet(), legacyCsv8, zone = utc)
        assertEquals(1, res8.importedCount)
        assertEquals(0, res8.updatedCount)
        assertNull(parseSessionHistoryRaw(afterLegacy8.single())!!.source)

        // 2. Import CSV 12 colonne con note quoted (virgole, virgolette doppie, ';', newline)
        val noteWithSpecials = "Respiro, \"calmo\"; ok"
        val csv12 = buildString {
            appendLine("date_time,duration_minutes,start_epoch_sec,end_epoch_sec,start_bpm,end_bpm,avg_bpm,practice_type,source,steps,note,group_id")
            appendLine("2026-07-02 08:00,15,1782979200,1782980100,70,62,65,meditation,watch,1400,\"Respiro, \"\"calmo\"\"; ok\",grp-1")
        }
        val (after12, res12) = mergeCsvIntoHistory(afterLegacy8, csv12, zone = utc)
        assertEquals(1, res12.importedCount)
        assertEquals(0, res12.updatedCount)
        assertEquals(2, after12.size)
        val imported12 = after12.mapNotNull { parseSessionHistoryRaw(it) }.single { it.startEpochSec == 1782979200L }
        assertEquals(SessionSource.WATCH, imported12.source)
        assertEquals(1400, imported12.steps)
        assertEquals(noteWithSpecials, imported12.note)
        assertEquals("grp-1", imported12.groupId)

        // Re-import idempotente dello stesso CSV 12 colonne
        val (afterReimport, resReimport) = mergeCsvIntoHistory(after12, csv12, zone = utc)
        assertEquals(0, resReimport.importedCount)
        assertEquals(0, resReimport.updatedCount)
        assertEquals(1, resReimport.skippedDuplicates)
        assertEquals(after12, afterReimport)

        // 3. Merge che arricchisce solo i campi estesi mancanti senza sovrascrivere quelli locali né extraFields
        val localWithExtras = formatSessionHistoryRaw(
            timestamp = 1783065600000L,
            minutes = 10,
            startSec = 1783065600L,
            endSec = 1783066200L,
            practiceMode = PracticeMode.FIVE_RITES,
            source = SessionSource.PHONE,
            note = "Nota locale originale",
            extraFields = linkedMapOf("mood" to "serene")
        )
        val enrichmentCsv = """
            date_time,duration_minutes,start_epoch_sec,end_epoch_sec,start_bpm,end_bpm,avg_bpm,practice_type,source,steps,note,group_id
            2026-07-03 08:00,10,1783065600,1783066200,,,,five_rites,watch,900,"Nota CSV che non deve sovrascrivere",grp-chain
        """.trimIndent()
        val (afterEnrich, resEnrich) = mergeCsvIntoHistory(setOf(localWithExtras), enrichmentCsv, zone = utc)
        assertEquals(0, resEnrich.importedCount)
        assertEquals(1, resEnrich.updatedCount)
        assertEquals(0, resEnrich.skippedDuplicates)
        assertEquals(1, afterEnrich.size)

        val enriched = parseSessionHistoryRaw(afterEnrich.single())!!
        assertEquals(SessionSource.PHONE, enriched.source)            // NON sovrascritto da watch
        assertEquals("Nota locale originale", enriched.note)          // NON sovrascritta da CSV
        assertEquals(900, enriched.steps)                             // Completato perché mancante
        assertEquals("grp-chain", enriched.groupId)                   // Completato perché mancante
        assertEquals(mapOf("mood" to "serene"), enriched.extraFields) // Intatto
    }
}
