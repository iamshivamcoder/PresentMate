package com.example.presentmate.utils

import android.content.Context
import android.net.Uri
import com.example.presentmate.db.AttendanceRecord
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * Handles import/export of attendance data using CSV format
 * via Android's Storage Access Framework (SAF)
 */
object DataTransferManager {
    
    private val localDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val localTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
    private val exportDateFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US)
    
    /**
     * Generates a timestamped filename for export
     */
    fun generateExportFileName(): String {
        return "presentmate_backup_${exportDateFormat.format(Date())}.csv"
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
    ): ExportResult {
        return try {
            val zone = ZoneId.systemDefault()
            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
                    // Write CSV header
                    writer.write("ID,Date,TimeIn,TimeOut,DurationMinutes\n")
                    
                    for (record in records) {
                        val dateStr = Instant.ofEpochMilli(record.date).atZone(zone).toLocalDate().format(localDateFormatter)
                        val timeInStr = record.timeIn?.let {
                            Instant.ofEpochMilli(it).atZone(zone).toLocalTime().format(localTimeFormatter)
                        } ?: ""
                        val timeOutStr = record.timeOut?.let {
                            Instant.ofEpochMilli(it).atZone(zone).toLocalTime().format(localTimeFormatter)
                        } ?: ""
                        
                        val durationMinutes = if (record.timeIn != null && record.timeOut != null) {
                            maxOf(0L, (record.timeOut - record.timeIn) / (1000 * 60))
                        } else {
                            0L
                        }
                        
                        writer.write("${record.id},$dateStr,$timeInStr,$timeOutStr,$durationMinutes\n")
                    }
                }
            } ?: return ExportResult.Error("Could not open output stream")
            
            ExportResult.Success(records.size)
        } catch (e: Exception) {
            ExportResult.Error("Export failed: ${e.message}")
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
        return try {
            val records = mutableListOf<AttendanceRecord>()
            val zone = ZoneId.systemDefault()
            
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).use { reader ->
                    // Skip header line
                    val header = reader.readLine()
                    if (header == null || !header.startsWith("ID") && !header.contains("Date")) {
                        return ImportResult.Error("Invalid CSV format: missing header")
                    }
                    
                    var lineNumber = 1
                    while (true) {
                        val line = reader.readLine() ?: break
                        lineNumber++
                        val parts = line.split(",")
                        
                        if (parts.size < 4) {
                            continue // Skip malformed lines
                        }
                        
                        try {
                            // Parse date (column 1)
                            val localDate = LocalDate.parse(parts[1].trim(), localDateFormatter)
                            val date = localDate.atStartOfDay(zone).toInstant().toEpochMilli()
                            
                            // Parse timeIn (column 2) anchored to record date - may be empty
                            val timeInStr = parts[2].trim()
                            val timeIn = if (timeInStr.isNotEmpty()) {
                                val localTime = LocalTime.parse(timeInStr, localTimeFormatter)
                                localDate.atTime(localTime).atZone(zone).toInstant().toEpochMilli()
                            } else null
                            
                            // Parse timeOut (column 3) anchored to record date - may be empty
                            val timeOutStr = parts[3].trim()
                            val timeOut = if (timeOutStr.isNotEmpty()) {
                                val localTime = LocalTime.parse(timeOutStr, localTimeFormatter)
                                localDate.atTime(localTime).atZone(zone).toInstant().toEpochMilli()
                            } else null
                            
                            records.add(
                                AttendanceRecord(userId = userId, 
                                    date = date,
                                    timeIn = timeIn,
                                    timeOut = timeOut
                                )
                            )
                        } catch (e: Exception) {
                            // Skip lines that can't be parsed
                            continue
                        }
                    }
                }
            } ?: return ImportResult.Error("Could not open input stream")
            
            if (records.isEmpty()) {
                ImportResult.Error("No valid records found in file")
            } else {
                ImportResult.Success(records)
            }
        } catch (e: Exception) {
            ImportResult.Error("Import failed: ${e.message}")
        }
    }
    
    sealed class ExportResult {
        data class Success(val recordCount: Int) : ExportResult()
        data class Error(val message: String) : ExportResult()
    }
    
    sealed class ImportResult {
        data class Success(val records: List<AttendanceRecord>) : ImportResult()
        data class Error(val message: String) : ImportResult()
    }
}
