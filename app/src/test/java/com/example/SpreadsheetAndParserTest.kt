package com.example

import com.example.data.SantriRecord
import com.example.sheets.GoogleSheetsApiClient
import com.example.spreadsheet.SantriImportParser
import com.example.spreadsheet.SpreadsheetExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class SpreadsheetAndParserTest {

    @Test
    fun parseNumberedPlainListStripsIndexes() {
        val input = """
            1. Ahmad Fauzi
            2) Siti Aminah
            3 - Muhammad Bilal
        """.trimIndent()

        val result = SantriImportParser.parse(input)
        assertEquals(3, result.size)
        assertEquals("Ahmad Fauzi", result[0].nama)
        assertEquals("Siti Aminah", result[1].nama)
        assertEquals("Muhammad Bilal", result[2].nama)
    }

    @Test
    fun parseCsvWithHeadersMapsColumnsAccurately() {
        val csv = """
            Nama Santri,NIS,Kelas,Catatan
            "Ahmad, Fauzi",2026001,XII IPA 1,Aktif
            Siti Aminah,2026002,XI Putri,Baru
        """.trimIndent()

        val result = SantriImportParser.parse(csv)
        assertEquals(2, result.size)
        assertEquals("Ahmad, Fauzi", result[0].nama)
        assertEquals("2026001", result[0].nis)
        assertEquals("XII IPA 1", result[0].kelas)
        assertEquals("Aktif", result[0].catatan)
    }

    @Test
    fun writeXlsxProducesValidOoxmlArchiveWithSheetData() {
        val records = listOf(
            SantriRecord(
                id = "s1",
                nama = "Ahmad & Fauzi",
                nis = "2026001",
                kelas = "XII IPA 1",
                qrCode = "QR-2026-001",
                nfcUid = "04:A2:3F:1B:9C:5E:80",
                nfcPayload = "NIS:2026001",
                nfcTech = "NfcA, Ndef"
            )
        )
        val out = ByteArrayOutputStream()
        SpreadsheetExporter.writeXlsx(records, out)

        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                entry = zip.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/styles.xml"))
        val sheetXml = entries["xl/worksheets/sheet1.xml"] ?: ""
        assertTrue(sheetXml.contains("Ahmad &amp; Fauzi"))
        assertTrue(sheetXml.contains("QR-2026-001"))
        assertTrue(sheetXml.contains("04:A2:3F:1B:9C:5E:80"))
    }

    @Test
    fun extractSpreadsheetIdHandlesUrlsRawIdsAndRejectsInvalidInput() {
        val url = "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/edit#gid=0"
        assertEquals(
            "1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms",
            GoogleSheetsApiClient.extractSpreadsheetId(url)
        )
        assertEquals(
            "1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms",
            GoogleSheetsApiClient.extractSpreadsheetId("1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms")
        )
        assertNull(GoogleSheetsApiClient.extractSpreadsheetId("../etc/passwd"))
        assertNull(GoogleSheetsApiClient.extractSpreadsheetId("https://evil.example.com/sheet"))
        assertEquals("A", GoogleSheetsApiClient.columnIndexToLetter(0))
        assertEquals("AA", GoogleSheetsApiClient.columnIndexToLetter(26))
    }
}
