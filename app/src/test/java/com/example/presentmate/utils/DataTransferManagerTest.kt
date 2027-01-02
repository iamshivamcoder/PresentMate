package com.example.presentmate.utils

import com.example.presentmate.db.AttendanceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class DataTransferManagerTest {

    private val zone: ZoneId = ZoneId.of("UTC")

    private fun epochDate(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun epochDateTime(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): Long =
        LocalDate.of(year, month, day).atTime(LocalTime.of(hour, minute, second)).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `parseCsvLine handles quoted commas escaped quotes and trailing empty fields`() {
        val parsed = DataTransferManager.parseCsvLine("01/04/2026,\"Wednesday, \"\"Focus\"\"\",9:30 am,8:40 pm,")
        assertEquals(
            listOf("01/04/2026", "Wednesday, \"Focus\"", "9:30 am", "8:40 pm", ""),
            parsed
        )
    }

    @Test
    fun `parseCsvContent parses PresentMate export format`() {
        val csv = """
            ID,Date,TimeIn,TimeOut,DurationMinutes
            1,2026-04-01,09:30:00,17:45:00,495
            2,2026-04-02,10:00:00,,0
        """.trimIndent()

        val result = DataTransferManager.parseCsvContent(csv, currentUserId = "user1", zoneId = zone)

        assertEquals(0, result.skippedRows)
        assertEquals(2, result.records.size)

        val first = result.records[0]
        assertEquals("user1", first.userId)
        assertEquals(epochDate(2026, 4, 1), first.date)
        assertEquals(epochDateTime(2026, 4, 1, 9, 30), first.timeIn)
        assertEquals(epochDateTime(2026, 4, 1, 17, 45), first.timeOut)

        val ongoing = result.records[1]
        assertEquals(epochDate(2026, 4, 2), ongoing.date)
        assertEquals(epochDateTime(2026, 4, 2, 10, 0), ongoing.timeIn)
        assertNull(ongoing.timeOut)
    }

    @Test
    fun `parseCsvContent parses schedule csv format with dd MM yyyy and lowercase am pm`() {
        val csv = """
            Date,Day,Entry,Exit
            01/04/2026,Wednesday,9:30 am,8:40 pm
            05/04/2026,Sunday,2:15 PM,8:55 PM
        """.trimIndent()

        val result = DataTransferManager.parseCsvContent(csv, currentUserId = "u42", zoneId = zone)

        assertEquals(0, result.skippedRows)
        assertEquals(2, result.records.size)

        val r1 = result.records[0]
        assertEquals(epochDate(2026, 4, 1), r1.date)
        assertEquals(epochDateTime(2026, 4, 1, 9, 30), r1.timeIn)
        assertEquals(epochDateTime(2026, 4, 1, 20, 40), r1.timeOut)

        val r2 = result.records[1]
        assertEquals(epochDate(2026, 4, 5), r2.date)
        assertEquals(epochDateTime(2026, 4, 5, 14, 15), r2.timeIn)
        assertEquals(epochDateTime(2026, 4, 5, 20, 55), r2.timeOut)
    }

    @Test
    fun `parseCsvContent parses three column header variants and alternate date time formats`() {
        val csvA = """
            Date,TimeIn,TimeOut
            1/4/2026,09:15,12:30
        """.trimIndent()
        val csvB = """
            Date,Start,End
            2026/04/02,08:05 am,04:10 pm
        """.trimIndent()
        val csvC = """
            date,time_in,time_out
            2026-04-03,9:00,17:30
        """.trimIndent()

        val resA = DataTransferManager.parseCsvContent(csvA, "u", zone)
        assertEquals(1, resA.records.size)
        assertEquals(epochDateTime(2026, 4, 1, 9, 15), resA.records[0].timeIn)
        assertEquals(epochDateTime(2026, 4, 1, 12, 30), resA.records[0].timeOut)

        val resB = DataTransferManager.parseCsvContent(csvB, "u", zone)
        assertEquals(1, resB.records.size)
        assertEquals(epochDateTime(2026, 4, 2, 8, 5), resB.records[0].timeIn)
        assertEquals(epochDateTime(2026, 4, 2, 16, 10), resB.records[0].timeOut)

        val resC = DataTransferManager.parseCsvContent(csvC, "u", zone)
        assertEquals(1, resC.records.size)
        assertEquals(epochDateTime(2026, 4, 3, 9, 0), resC.records[0].timeIn)
        assertEquals(epochDateTime(2026, 4, 3, 17, 30), resC.records[0].timeOut)
    }

    @Test
    fun `parseCsvContent handles quoted commas and strips UTF-8 BOM`() {
        val csv = "\uFEFFDate,Day,Entry,Exit\r\n" +
            "01/04/2026,\"Wednesday, Lab\",9:30 am,11:30 am\r\n"

        val result = DataTransferManager.parseCsvContent(csv, currentUserId = "bom_user", zoneId = zone)

        assertEquals(0, result.skippedRows)
        assertEquals(1, result.records.size)
        assertEquals(epochDateTime(2026, 4, 1, 9, 30), result.records[0].timeIn)
        assertEquals(epochDateTime(2026, 4, 1, 11, 30), result.records[0].timeOut)
    }

    @Test
    fun `parseCsvContent advances timeOut to next day for cross midnight sessions`() {
        val csv = """
            ID,Date,TimeIn,TimeOut,DurationMinutes
            1,2026-04-01,23:00:00,01:30:00,150
        """.trimIndent()

        val result = DataTransferManager.parseCsvContent(csv, currentUserId = "night_user", zoneId = zone)

        assertEquals(0, result.skippedRows)
        assertEquals(1, result.records.size)
        val record = result.records[0]
        assertNotNull(record.timeIn)
        assertNotNull(record.timeOut)
        assertEquals(epochDateTime(2026, 4, 1, 23, 0), record.timeIn)
        assertEquals(epochDateTime(2026, 4, 2, 1, 30), record.timeOut)
        val durationMinutes = (record.timeOut!! - record.timeIn!!) / 60_000L
        assertEquals(150L, durationMinutes)
        assertEquals(LocalDate.of(2026, 4, 2), Instant.ofEpochMilli(record.timeOut!!).atZone(zone).toLocalDate())
    }

    @Test
    fun `parseCsvContent skips malformed rows and reports skippedRows count`() {
        val csv = """
            Date,Day,Entry,Exit
            01/04/2026,Wednesday,9:30 am,8:40 pm
            31/02/2026,InvalidDate,9:30 am,8:40 pm
            02/04/2026,Thursday,,
            03/04/2026,Friday,badtime,5:00 pm
            only_one_column
            04/04/2026,Saturday,10:00 am,12:00 pm
        """.trimIndent()

        val result = DataTransferManager.parseCsvContent(csv, currentUserId = "u1", zoneId = zone)

        assertEquals(2, result.records.size)
        assertEquals(4, result.skippedRows)
    }

    @Test
    fun `parseCsvContent rejects binary doc OLE2 header and NUL bytes`() {
        val ole2Content = "\u00D0\u00CF\u0011\u00E0\u00A1\u00B1\u001A\u00E1binary payload"
        val ole2Error = assertThrows(IllegalArgumentException::class.java) {
            DataTransferManager.parseCsvContent(ole2Content, currentUserId = "u1", zoneId = zone)
        }
        assertEquals(
            "This looks like a binary .doc file. Please select a .csv attendance file.",
            ole2Error.message
        )

        val nulContent = "Date,TimeIn,TimeOut\u00002026-04-01,09:00,10:00"
        val nulError = assertThrows(IllegalArgumentException::class.java) {
            DataTransferManager.parseCsvContent(nulContent, currentUserId = "u1", zoneId = zone)
        }
        assertEquals(
            "This looks like a binary .doc file. Please select a .csv attendance file.",
            nulError.message
        )
    }

    @Test
    fun `parseCsvContent rejects missing or unrecognized headers`() {
        val missingError = assertThrows(IllegalArgumentException::class.java) {
            DataTransferManager.parseCsvContent("   \n\n  ", currentUserId = "u1", zoneId = zone)
        }
        assertTrue(missingError.message!!.contains("Invalid CSV format"))

        val wrongHeaderError = assertThrows(IllegalArgumentException::class.java) {
            DataTransferManager.parseCsvContent("ID,Name,Email\n1,Alice,a@example.com", currentUserId = "u1", zoneId = zone)
        }
        assertTrue(wrongHeaderError.message!!.contains("Invalid CSV format"))
    }

    @Test
    fun `deduplicateRecords removes exact, minute-matching, and intra-batch duplicates`() {
        val existingExact = AttendanceRecord(
            id = 1,
            userId = "u1",
            date = epochDate(2026, 4, 1),
            timeIn = epochDateTime(2026, 4, 1, 9, 30, 0),
            timeOut = epochDateTime(2026, 4, 1, 17, 0, 0)
        )
        val existingMinuteMatch = AttendanceRecord(
            id = 2,
            userId = "u1",
            date = epochDate(2026, 4, 2),
            timeIn = epochDateTime(2026, 4, 2, 10, 15, 12),
            timeOut = epochDateTime(2026, 4, 2, 14, 45, 50)
        )

        val incoming = listOf(
            // Exact duplicate of existingExact
            AttendanceRecord(
                userId = "u1",
                date = epochDate(2026, 4, 1),
                timeIn = epochDateTime(2026, 4, 1, 9, 30, 0),
                timeOut = epochDateTime(2026, 4, 1, 17, 0, 0)
            ),
            // Same local day + same minute (different seconds)
            AttendanceRecord(
                userId = "u1",
                date = epochDate(2026, 4, 2),
                timeIn = epochDateTime(2026, 4, 2, 10, 15, 0),
                timeOut = epochDateTime(2026, 4, 2, 14, 45, 0)
            ),
            // Unique record
            AttendanceRecord(
                userId = "u1",
                date = epochDate(2026, 4, 3),
                timeIn = epochDateTime(2026, 4, 3, 9, 30, 0),
                timeOut = epochDateTime(2026, 4, 3, 17, 0, 0)
            ),
            // Duplicate of the unique record inside incoming batch
            AttendanceRecord(
                userId = "u1",
                date = epochDate(2026, 4, 3),
                timeIn = epochDateTime(2026, 4, 3, 9, 30, 30),
                timeOut = epochDateTime(2026, 4, 3, 17, 0, 20)
            ),
            // Distinct session on same day as existingExact
            AttendanceRecord(
                userId = "u1",
                date = epochDate(2026, 4, 1),
                timeIn = epochDateTime(2026, 4, 1, 18, 0, 0),
                timeOut = epochDateTime(2026, 4, 1, 20, 0, 0)
            )
        )

        val (unique, duplicates) = DataTransferManager.deduplicateRecords(
            incoming = incoming,
            existing = listOf(existingExact, existingMinuteMatch),
            zoneId = zone
        )

        assertEquals(2, unique.size)
        assertEquals(3, duplicates)
        assertEquals(epochDate(2026, 4, 3), unique[0].date)
        assertEquals(epochDateTime(2026, 4, 1, 18, 0, 0), unique[1].timeIn)
    }
}
