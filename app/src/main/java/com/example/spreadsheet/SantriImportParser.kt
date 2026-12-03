package com.example.spreadsheet

import com.example.data.SantriFieldLimits
import com.example.data.SantriImportDraft

object SantriImportParser {
    private val LEADING_INDEX_REGEX = Regex("^\\s*\\d+\\s*[.)\\-]\\s+")

    /**
     * Parses pasted text or CSV/TSV content into SantriImportDraft items.
     * Supports:
     * - Plain list (one name per line, stripping numbering like "1. Ahmad Fauzi")
     * - Comma, semicolon, or tab separated columns with optional header row
     *   (e.g., Nama, NIS, Kelas, Catatan)
     */
    fun parse(rawInput: String): List<SantriImportDraft> {
        val cleaned = rawInput.removePrefix("\uFEFF")
        val lines = cleaned.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()

        val delimiter = detectDelimiter(lines)
        if (delimiter == null) {
            return lines.mapNotNull { line ->
                val name = line.replace(LEADING_INDEX_REGEX, "").trim()
                if (name.isEmpty()) null else SantriImportDraft(
                    nama = name.take(SantriFieldLimits.MAX_NAMA)
                )
            }
        }

        val rows = lines.map { splitDelimitedLine(it, delimiter) }
        val firstRowLower = rows.first().map { it.trim().lowercase() }

        var nameCol = 0
        var nisCol = 1
        var kelasCol = 2
        var catatanCol = 3
        var startIndex = 0

        val hasHeader = firstRowLower.any { cell ->
            cell.contains("nama") || cell == "name" || cell == "santri" ||
                cell == "nis" || cell.contains("kelas") || cell.contains("asrama")
        }

        if (hasHeader) {
            startIndex = 1
            val foundName = firstRowLower.indexOfFirst { it.contains("nama") || it == "name" || it == "santri" }
            val foundNis = firstRowLower.indexOfFirst { it == "nis" || it.contains("induk") || it == "id" }
            val foundKelas = firstRowLower.indexOfFirst {
                it.contains("kelas") || it.contains("asrama") || it.contains("kamar") || it.contains("rombongan")
            }
            val foundCatatan = firstRowLower.indexOfFirst { it.contains("catatan") || it.contains("ket") || it.contains("note") }

            nameCol = if (foundName >= 0) foundName else 0
            nisCol = foundNis
            kelasCol = foundKelas
            catatanCol = foundCatatan
        }

        val result = mutableListOf<SantriImportDraft>()
        for (i in startIndex until rows.size) {
            val cols = rows[i]
            val rawName = cols.getOrNull(nameCol)?.replace(LEADING_INDEX_REGEX, "")?.trim().orEmpty()
            if (rawName.isEmpty()) continue

            val nis = if (nisCol >= 0) cols.getOrNull(nisCol)?.trim().orEmpty() else ""
            val kelas = if (kelasCol >= 0) cols.getOrNull(kelasCol)?.trim().orEmpty() else ""
            val catatan = if (catatanCol >= 0) cols.getOrNull(catatanCol)?.trim().orEmpty() else ""

            result.add(
                SantriImportDraft(
                    nama = rawName.take(SantriFieldLimits.MAX_NAMA),
                    nis = nis.take(SantriFieldLimits.MAX_NIS),
                    kelas = kelas.take(SantriFieldLimits.MAX_KELAS),
                    catatan = catatan.take(SantriFieldLimits.MAX_CATATAN)
                )
            )
        }
        return result
    }

    private fun detectDelimiter(lines: List<String>): Char? {
        val sample = lines.take(10)
        val candidates = listOf('\t', ';', ',')
        return candidates.maxByOrNull { delim ->
            sample.count { it.contains(delim) }
        }?.takeIf { delim ->
            sample.any { it.contains(delim) }
        }
    }

    private fun splitDelimitedLine(line: String, delimiter: Char): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    fields.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        fields.add(current.toString())
        return fields
    }
}
