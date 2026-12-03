package com.example.spreadsheet

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.SantriRecord
import java.io.File
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportFormat(
    val extension: String,
    val mimeType: String,
    val label: String
) {
    XLSX(
        extension = "xlsx",
        mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        label = "Excel (.xlsx)"
    ),
    CSV(
        extension = "csv",
        mimeType = "text/csv",
        label = "CSV / Google Sheets (.csv)"
    )
}

object SpreadsheetExporter {
    private val HEADERS = listOf(
        "No",
        "Nama Santri",
        "NIS",
        "Kelas / Asrama",
        "Isi Kode QR",
        "UID Chip NFC",
        "Isi NDEF NFC",
        "Teknologi NFC",
        "Status Kartu",
        "Waktu Pembaruan",
        "Catatan"
    )

    private val COLUMN_WIDTHS = listOf(
        6.0, 28.0, 16.0, 22.0, 32.0, 26.0, 30.0, 22.0, 20.0, 22.0, 26.0
    )

    fun suggestedFileName(format: ExportFormat): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        return "KartuSantri_$stamp.${format.extension}"
    }

    fun writeCsv(records: List<SantriRecord>, outputStream: OutputStream) {
        OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
            // UTF-8 BOM ensures Microsoft Excel opens Indonesian characters cleanly
            writer.write("\uFEFF")
            writer.write(HEADERS.joinToString(",") { escapeCsv(it) })
            writer.write("\r\n")

            records.forEachIndexed { index, record ->
                val row = recordToCells(index + 1, record)
                writer.write(row.joinToString(",") { escapeCsv(it) })
                writer.write("\r\n")
            }
            writer.flush()
        }
    }

    fun buildTsv(records: List<SantriRecord>): String {
        val sb = StringBuilder()
        sb.append(HEADERS.joinToString("\t")).append('\n')
        records.forEachIndexed { index, record ->
            val row = recordToCells(index + 1, record).map { cell ->
                cell.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ')
            }
            sb.append(row.joinToString("\t")).append('\n')
        }
        return sb.toString()
    }

    /**
     * Generates a standards-compliant OpenXML .xlsx workbook natively without heavy POI dependencies.
     * Compatible with Microsoft Excel, Google Sheets, WPS Office, and LibreOffice Calc.
     */
    fun writeXlsx(records: List<SantriRecord>, outputStream: OutputStream) {
        ZipOutputStream(outputStream).use { zip ->
            addZipEntry(zip, "[Content_Types].xml", CONTENT_TYPES_XML)
            addZipEntry(zip, "_rels/.rels", ROOT_RELS_XML)
            addZipEntry(zip, "xl/workbook.xml", WORKBOOK_XML)
            addZipEntry(zip, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS_XML)
            addZipEntry(zip, "xl/styles.xml", STYLES_XML)
            addZipEntry(zip, "xl/worksheets/sheet1.xml", buildWorksheetXml(records))
        }
    }

    fun createShareIntent(
        context: Context,
        records: List<SantriRecord>,
        format: ExportFormat
    ): Intent {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(exportDir, suggestedFileName(format))
        file.outputStream().use { out ->
            when (format) {
                ExportFormat.XLSX -> writeXlsx(records, out)
                ExportFormat.CSV -> writeCsv(records, out)
            }
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Data Kartu Santri (QR & NFC)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Bagikan ${format.label}")
    }

    private fun recordToCells(number: Int, record: SantriRecord): List<String> {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val updatedDate = (record.updatedAt ?: record.createdAt)?.toDate()
        val timeText = if (updatedDate != null) dateFormat.format(updatedDate) else ""
        return listOf(
            number.toString(),
            record.nama,
            record.nis,
            record.kelas,
            record.qrCode,
            record.nfcUid,
            record.nfcPayload,
            record.nfcTech,
            record.statusLabel,
            timeText,
            record.catatan
        )
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(',') || value.contains('"') ||
            value.contains('\n') || value.contains('\r')
        if (!needsQuotes) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    private fun escapeXml(value: String): String {
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\t', '\n', '\r' -> sb.append(ch)
                else -> if (ch.code >= 0x20) sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun columnRef(zeroBasedIndex: Int): String {
        var idx = zeroBasedIndex + 1
        val sb = StringBuilder()
        while (idx > 0) {
            val rem = (idx - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            idx = (idx - 1) / 26
        }
        return sb.toString()
    }

    private fun buildWorksheetXml(records: List<SantriRecord>): String {
        val lastCol = columnRef(HEADERS.lastIndex)
        val lastRow = records.size + 1

        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append(
            """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">"""
        )
        sb.append("""<sheetViews><sheetView tabSelected="1" workbookViewId="0">""")
        sb.append("""<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""")
        sb.append("""</sheetView></sheetViews>""")
        sb.append("""<cols>""")
        COLUMN_WIDTHS.forEachIndexed { i, width ->
            val colNum = i + 1
            sb.append("""<col min="$colNum" max="$colNum" width="$width" customWidth="1"/>""")
        }
        sb.append("""</cols>""")
        sb.append("""<sheetData>""")

        // Header row (style index 1 = bold white on emerald background)
        sb.append("""<row r="1" ht="24" customHeight="1">""")
        HEADERS.forEachIndexed { colIndex, title ->
            val ref = "${columnRef(colIndex)}1"
            sb.append("""<c r="$ref" t="inlineStr" s="1"><is><t>${escapeXml(title)}</t></is></c>""")
        }
        sb.append("""</row>""")

        // Data rows
        records.forEachIndexed { rowIdx, record ->
            val excelRow = rowIdx + 2
            val cells = recordToCells(rowIdx + 1, record)
            sb.append("""<row r="$excelRow">""")
            cells.forEachIndexed { colIndex, cellValue ->
                val ref = "${columnRef(colIndex)}$excelRow"
                if (colIndex == 0) {
                    sb.append("""<c r="$ref" s="2"><v>$cellValue</v></c>""")
                } else {
                    sb.append(
                        """<c r="$ref" t="inlineStr" s="2"><is><t xml:space="preserve">${escapeXml(cellValue)}</t></is></c>"""
                    )
                }
            }
            sb.append("""</row>""")
        }

        sb.append("""</sheetData>""")
        sb.append("""<autoFilter ref="A1:$lastCol$lastRow"/>""")
        sb.append("""</worksheet>""")
        return sb.toString()
    }

    private fun addZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private const val CONTENT_TYPES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""

    private const val ROOT_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private const val WORKBOOK_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Data Kartu Santri" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

    private const val WORKBOOK_RELS_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

    private const val STYLES_XML =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><color rgb="FF17211E"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0B5D46"/><bgColor indexed="64"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFD5DDD9"/></left>
      <right style="thin"><color rgb="FFD5DDD9"/></right>
      <top style="thin"><color rgb="FFD5DDD9"/></top>
      <bottom style="thin"><color rgb="FFD5DDD9"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="3">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>
  </cellXfs>
</styleSheet>"""
}
