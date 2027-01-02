package com.example.presentmate.utils

import android.content.Context
import android.net.Uri
import com.example.presentmate.db.AttendanceRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale

/**
 * Handles import/export of attendance data using CSV format
 * via Android's Storage Access Framework (SAF)
 */
object DataTransferManager {

    private const val BINARY_DOC_ERROR =
        "This looks like a binary .doc file. Please select a .csv attendance file."

    private val localDateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val localTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
    private val exportFileNameFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm", Locale.US)

    private val supportedDateFormatters: List<DateTimeFormatter> = listOf(
        DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("d/M/uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT),
        DateTimeFormatter.ofPattern("uuuu/MM/dd", Locale.US).withResolverStyle(ResolverStyle.STRICT)
    )

    private val supportedTimeFormatters: List<DateTimeFormatter> = listOf(
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("HH:mm:ss").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("HH:mm").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("H:mm").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("h:mm:ss a").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("h:mm a").toFormatter(Locale.US),
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("hh:mm a").toFormatter(Locale.US)
    )

    private val dateHeaderAliases = setOf("date", "daydate", "attendancedate")
    private val timeInHeaderAliases = setOf("timein", "entry", "start", "starttime", "checkin", "in", "from")
    private val timeOutHeaderAliases = setOf("timeout", "exit", "end", "endtime", "checkout", "out", "to")

    data class CsvImportResult(
        val records: List<AttendanceRecord>,
        val skippedRows: Int = 0,
        val duplicateRows: Int = 0
    )

    /**
     * Generates a timestamped filename for export
     */
    fun generateExportFileName(): String {
        return "presentmate_backup_${LocalDateTime.now().format(exportFileNameFormatter)}.csv"
    }

    /**
     * Exports attendance records to CSV format at the specified URI
     *
     * @param context Application context
     * @param uri Target URI obtained from SAF file picker
     * @param records List of attendance records to export
     * @return Result with success status or error message
     */
    suspend fun exportToCSV(
        context: Context,
        uri: Uri,
        records: List<AttendanceRecord>
    ): ExportResult = withContext(Dispatchers.IO) {
        try {
            val zone = ZoneId.systemDefault()
            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
                    // Write CSV header
                    writer.write("ID,Date,TimeIn,TimeOut,DurationMinutes\n")

                    for (record in records) {
                        val dateStr = Instant.ofEpochMilli(record.date)
                            .atZone(zone)
                            .toLocalDate()
                            .format(localDateFormatter)
                        val timeInStr = record.timeIn?.let {
                            Instant.ofEpochMilli(it).atZone(zone).toLocalTime().format(localTimeFormatter)
                        } ?: ""
                        val timeOutStr = record.timeOut?.let {
                            Instant.ofEpochMilli(it).atZone(zone).toLocalTime().format(localTimeFormatter)
                        } ?: ""

                        val durationMinutes = if (record.timeIn != null && record.timeOut != null) {
                            maxOf(0L, (record.timeOut - record.timeIn) / 60_000L)
                        } else {
                            0L
                        }

                        writer.write("${record.id},$dateStr,$timeInStr,$timeOutStr,$durationMinutes\n")
                    }
                }
            } ?: return@withContext ExportResult.Error("Could not open output stream")

            ExportResult.Success(records.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ExportResult.Error("Export failed: ${e.message}")
        }
    }

    /**
     * Imports attendance records from a CSV file with detailed counts.
     */
    suspend fun importCsvWithDetails(
        context: Context,
        uri: Uri,
        currentUserId: String
    ): Result<CsvImportResult> = withContext(Dispatchers.IO) {
        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                inputStream.readBytes()
            } ?: return@withContext Result.failure(IllegalStateException("Could not open input stream"))

            if (isBinaryDocBytes(rawBytes)) {
                return@withContext Result.failure(IllegalArgumentException(BINARY_DOC_ERROR))
            }

            val rawContent = String(rawBytes, Charsets.UTF_8)
            val parsed = parseCsvContent(rawContent = rawContent, currentUserId = currentUserId)
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Imports attendance records from a CSV file
     *
     * @param context Application context
     * @param uri Source URI obtained from SAF file picker
     * @return Result with parsed records or error message
     */
    suspend fun importFromCSV(
        context: Context,
        uri: Uri,
        userId: String
    ): ImportResult {
        val result = importCsvWithDetails(context, uri, userId)
        return result.fold(
            onSuccess = { parsed ->
                if (parsed.records.isEmpty()) {
                    val skippedSuffix = if (parsed.skippedRows > 0) {
                        " (${parsed.skippedRows} row(s) skipped)"
                    } else {
                        ""
                    }
                    ImportResult.Error("No valid records found in file$skippedSuffix")
                } else {
                    ImportResult.Success(
                        records = parsed.records,
                        skippedRows = parsed.skippedRows,
                        duplicateRows = parsed.duplicateRows
                    )
                }
            },
            onFailure = { error ->
                val message = error.message ?: "Unknown error"
                if (message == BINARY_DOC_ERROR || message.startsWith("Invalid CSV format")) {
                    ImportResult.Error(message)
                } else if (message == "Could not open input stream") {
                    ImportResult.Error(message)
                } else {
                    ImportResult.Error("Import failed: $message")
                }
            }
        )
    }

    /**
     * Parses a single RFC-4180 CSV line, supporting quoted commas and escaped quotes ("").
     */
    internal fun parseCsvLine(line: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < line.length && line[i + 1] == '"') {
                            current.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        current.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == ',' -> {
                    fields.add(current.toString())
                    current.setLength(0)
                }
                else -> current.append(ch)
            }
            i++
        }
        fields.add(current.toString())
        return fields
    }

    /**
     * Parses full CSV text content into attendance records using case-insensitive header mapping.
     */
    internal fun parseCsvContent(
        rawContent: String,
        currentUserId: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): CsvImportResult {
        if (isBinaryDocContent(rawContent)) {
            throw IllegalArgumentException(BINARY_DOC_ERROR)
        }

        val cleanedContent = rawContent.removePrefix("\uFEFF")
        if (isBinaryDocContent(cleanedContent)) {
            throw IllegalArgumentException(BINARY_DOC_ERROR)
        }

        val lines = cleanedContent.lineSequence().iterator()
        var headerLine: String? = null
        while (lines.hasNext()) {
            val candidate = lines.next()
            if (candidate.isNotBlank()) {
                headerLine = candidate
                break
            }
        }

        if (headerLine == null) {
            throw IllegalArgumentException("Invalid CSV format: missing header")
        }

        val normalizedHeaders = parseCsvLine(headerLine).map { normalizeHeader(it) }
        val dateIdx = normalizedHeaders.indexOfFirst { it in dateHeaderAliases }
        val timeInIdx = normalizedHeaders.indexOfFirst { it in timeInHeaderAliases }
        val timeOutIdx = normalizedHeaders.indexOfFirst { it in timeOutHeaderAliases }

        if (dateIdx < 0 || (timeInIdx < 0 && timeOutIdx < 0)) {
            throw IllegalArgumentException(
                "Invalid CSV format: expected Date and TimeIn/Entry or TimeOut/Exit columns"
            )
        }

        val records = mutableListOf<AttendanceRecord>()
        var skippedRows = 0

        while (lines.hasNext()) {
            val rawLine = lines.next()
            if (rawLine.isBlank()) continue

            val parts = parseCsvLine(rawLine)
            val dateStr = parts.getOrNull(dateIdx)?.trim().orEmpty()
            if (dateStr.isEmpty()) {
                skippedRows++
                continue
            }

            val localDate = parseDate(dateStr)
            if (localDate == null) {
                skippedRows++
                continue
            }

            val timeInStr = if (timeInIdx >= 0) parts.getOrNull(timeInIdx)?.trim().orEmpty() else ""
            val timeOutStr = if (timeOutIdx >= 0) parts.getOrNull(timeOutIdx)?.trim().orEmpty() else ""

            if (timeInStr.isEmpty() && timeOutStr.isEmpty()) {
                skippedRows++
                continue
            }

            val localTimeIn = if (timeInStr.isNotEmpty()) parseTime(timeInStr) else null
            if (timeInStr.isNotEmpty() && localTimeIn == null) {
                skippedRows++
                continue
            }

            val localTimeOut = if (timeOutStr.isNotEmpty()) parseTime(timeOutStr) else null
            if (timeOutStr.isNotEmpty() && localTimeOut == null) {
                skippedRows++
                continue
            }

            val dateMillis = localDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val timeInMillis = localTimeIn?.let {
                localDate.atTime(it).atZone(zoneId).toInstant().toEpochMilli()
            }
            val timeOutMillis = localTimeOut?.let { outTime ->
                // Preserve cross-midnight sessions (e.g. 23:00 -> 01:30 next day)
                val outDate = if (localTimeIn != null && outTime.isBefore(localTimeIn)) {
                    localDate.plusDays(1)
                } else {
                    localDate
                }
                outDate.atTime(outTime).atZone(zoneId).toInstant().toEpochMilli()
            }

            records.add(
                AttendanceRecord(
                    userId = currentUserId,
                    date = dateMillis,
                    timeIn = timeInMillis,
                    timeOut = timeOutMillis
                )
            )
        }

        return CsvImportResult(records = records, skippedRows = skippedRows)
    }

    /**
     * Filters out incoming records that already exist in [existing] (or repeat inside [incoming]),
     * matching on exact `(date, timeIn, timeOut)` or same local day + minute-floored `timeIn`/`timeOut`.
     *
     * @return Pair of `(uniqueRecordsToImport, duplicateCount)`
     */
    fun deduplicateRecords(
        incoming: List<AttendanceRecord>,
        existing: List<AttendanceRecord>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<List<AttendanceRecord>, Int> {
        val seenExact = HashSet<Triple<Long, Long?, Long?>>(existing.size + incoming.size)
        val seenMinute = HashSet<Triple<LocalDate, Long?, Long?>>(existing.size + incoming.size)

        for (record in existing) {
            seenExact.add(Triple(record.date, record.timeIn, record.timeOut))
            seenMinute.add(toMinuteKey(record, zoneId))
        }

        val unique = mutableListOf<AttendanceRecord>()
        var duplicates = 0

        for (record in incoming) {
            val exactKey = Triple(record.date, record.timeIn, record.timeOut)
            val minuteKey = toMinuteKey(record, zoneId)
            if (exactKey in seenExact || minuteKey in seenMinute) {
                duplicates++
            } else {
                seenExact.add(exactKey)
                seenMinute.add(minuteKey)
                unique.add(record)
            }
        }

        return unique to duplicates
    }

    private fun toMinuteKey(record: AttendanceRecord, zoneId: ZoneId): Triple<LocalDate, Long?, Long?> {
        val localDate = Instant.ofEpochMilli(record.date).atZone(zoneId).toLocalDate()
        val timeInMinute = record.timeIn?.let { Math.floorDiv(it, 60_000L) }
        val timeOutMinute = record.timeOut?.let { Math.floorDiv(it, 60_000L) }
        return Triple(localDate, timeInMinute, timeOutMinute)
    }

    private fun normalizeHeader(raw: String): String {
        return raw.removePrefix("\uFEFF")
            .trim()
            .lowercase(Locale.US)
            .replace(Regex("[\\s_-]+"), "")
    }

    private fun parseDate(raw: String): LocalDate? {
        val value = raw.trim()
        for (formatter in supportedDateFormatters) {
            try {
                return LocalDate.parse(value, formatter)
            } catch (_: DateTimeParseException) {
                // Try next format
            }
        }
        return null
    }

    private fun parseTime(raw: String): LocalTime? {
        val value = raw.trim().replace(Regex("[\\s\\u00A0]+"), " ")
        for (formatter in supportedTimeFormatters) {
            try {
                return LocalTime.parse(value, formatter)
            } catch (_: DateTimeParseException) {
                // Try next format
            }
        }
        return null
    }

    private fun isBinaryDocBytes(bytes: ByteArray): Boolean {
        val hasOle2Header = bytes.size >= 4 &&
            bytes[0] == 0xD0.toByte() &&
            bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() &&
            bytes[3] == 0xE0.toByte()
        return hasOle2Header || bytes.any { it == 0.toByte() }
    }

    private fun isBinaryDocContent(content: String): Boolean {
        return content.startsWith("\u00D0\u00CF\u0011\u00E0") || content.contains('\u0000')
    }

    sealed class ExportResult {
        data class Success(val recordCount: Int) : ExportResult()
        data class Error(val message: String) : ExportResult()
    }

    sealed class ImportResult {
        data class Success(
            val records: List<AttendanceRecord>,
            val skippedRows: Int = 0,
            val duplicateRows: Int = 0
        ) : ImportResult()
        data class Error(val message: String) : ImportResult()
    }
}
