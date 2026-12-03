package com.example.sheets

import com.example.data.SantriFieldLimits
import com.example.data.SantriRecord
import com.example.data.SheetConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SpreadsheetMetadata(
    val spreadsheetId: String,
    val title: String,
    val sheetNames: List<String>
)

data class SheetColumnMapping(
    val nameColIndex: Int,
    val nisColIndex: Int,
    val kelasColIndex: Int,
    val qrColIndex: Int,
    val nfcUidColIndex: Int,
    val nfcPayloadColIndex: Int
)

data class SheetPulledSantri(
    val rowNumber: Long,
    val nama: String,
    val nis: String,
    val kelas: String,
    val qrCode: String,
    val nfcUid: String,
    val nfcPayload: String
)

data class SheetPullResult(
    val sheetName: String,
    val columns: SheetColumnMapping,
    val headersCreated: Boolean,
    val rows: List<SheetPulledSantri>
)

data class SheetBatchSyncResult(
    val updatedCount: Int,
    val appendedAssignments: Map<String, Long>
)

object GoogleSheetsApiClient {
    private val SPREADSHEET_URL_REGEX = Regex("/spreadsheets/d/([a-zA-Z0-9_\\-]{10,128})")
    private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{10,128}$")
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Extracts and validates a Google Spreadsheet ID from either a full URL or raw ID.
     */
    fun extractSpreadsheetId(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val fromUrl = SPREADSHEET_URL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
        val candidate = fromUrl ?: trimmed
        return candidate.takeIf { VALID_ID_REGEX.matches(it) }
    }

    fun columnIndexToLetter(zeroBasedIndex: Int): String {
        var idx = zeroBasedIndex + 1
        val sb = StringBuilder()
        while (idx > 0) {
            val rem = (idx - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            idx = (idx - 1) / 26
        }
        return sb.toString()
    }

    private fun quoteSheetName(sheetName: String): String {
        val escaped = sheetName.replace("'", "''")
        return "'$escaped'"
    }

    suspend fun fetchSpreadsheetMetadata(
        accessToken: String,
        spreadsheetId: String
    ): Result<SpreadsheetMetadata> = withContext(Dispatchers.IO) {
        runCatching {
            require(VALID_ID_REGEX.matches(spreadsheetId)) { "ID Google Sheet tidak valid." }

            val url = HttpUrl.Builder()
                .scheme("https")
                .host("sheets.googleapis.com")
                .addPathSegments("v4/spreadsheets")
                .addPathSegment(spreadsheetId)
                .addQueryParameter("fields", "properties.title,sheets.properties.title")
                .build()

            val body = executeJsonRequest(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
            )
            val title = body.optJSONObject("properties")?.optString("title").orEmpty()
            val sheetsArray = body.optJSONArray("sheets") ?: JSONArray()
            val sheetNames = mutableListOf<String>()
            for (i in 0 until sheetsArray.length()) {
                val name = sheetsArray.optJSONObject(i)
                    ?.optJSONObject("properties")
                    ?.optString("title")
                    .orEmpty()
                if (name.isNotBlank()) sheetNames.add(name)
            }
            require(sheetNames.isNotEmpty()) { "Spreadsheet tidak memiliki tab/sheet." }
            SpreadsheetMetadata(
                spreadsheetId = spreadsheetId,
                title = title.ifBlank { "Google Sheet" },
                sheetNames = sheetNames
            )
        }
    }

    /**
     * Reads existing santri rows from the chosen sheet tab.
     * Automatically detects Nama/NIS/Kelas/QR/NFC columns and appends missing QR/NFC headers to Row 1.
     */
    suspend fun pullSantriFromSheet(
        accessToken: String,
        spreadsheetId: String,
        sheetName: String
    ): Result<SheetPullResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(VALID_ID_REGEX.matches(spreadsheetId)) { "ID Google Sheet tidak valid." }
            val range = "${quoteSheetName(sheetName)}!A1:Z2000"
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("sheets.googleapis.com")
                .addPathSegments("v4/spreadsheets")
                .addPathSegment(spreadsheetId)
                .addPathSegment("values")
                .addPathSegment(range)
                .build()

            val body = executeJsonRequest(
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
            )

            val rawRows = parseValuesGrid(body.optJSONArray("values"))
            require(rawRows.isNotEmpty()) { "Tab \"$sheetName\" masih kosong. Pastikan sudah ada daftar nama santri." }

            val firstRow = rawRows.first()
            val hasHeaderRow = looksLikeHeaderRow(firstRow)

            val headerCells: MutableList<String> = if (hasHeaderRow) {
                firstRow.toMutableList()
            } else {
                // Sheet has names starting at Row 1 with no header; keep row 1 as data only if not header
                // Better UX: detect column indices based on columns present without clobbering Row 1 data.
                MutableList(maxOf(firstRow.size, 1)) { "" }
            }

            var nameCol = if (hasHeaderRow) findColumn(headerCells, "nama", "name", "santri") else 0
            if (nameCol < 0) {
                // Fallback: if col 0 looks like row numbers ("No" / "#"), pick col 1
                val firstHeader = headerCells.getOrNull(0)?.trim()?.lowercase().orEmpty()
                nameCol = if (firstHeader == "no" || firstHeader == "no." || firstHeader == "#") 1 else 0
            }

            val nisCol = if (hasHeaderRow) findColumn(headerCells, "nis", "induk", "id santri") else -1
            val kelasCol = if (hasHeaderRow) findColumn(headerCells, "kelas", "asrama", "kamar", "rombel") else -1
            var qrCol = if (hasHeaderRow) findColumn(headerCells, "qr", "kode qr", "qrcode", "barcode") else -1
            var nfcUidCol = if (hasHeaderRow) findColumn(headerCells, "nfc", "uid", "chip") else -1
            var nfcPayloadCol = if (hasHeaderRow) findColumn(headerCells, "ndef", "isi nfc", "payload") else -1

            val maxUsedCol = rawRows.maxOfOrNull { it.size } ?: 1
            var nextCol = maxOf(headerCells.size, maxUsedCol, nameCol + 1)
            val newHeaderWrites = mutableListOf<Pair<Int, String>>()

            if (qrCol < 0) {
                qrCol = nextCol++
                newHeaderWrites.add(qrCol to "Kode QR")
            }
            if (nfcUidCol < 0) {
                nfcUidCol = nextCol++
                newHeaderWrites.add(nfcUidCol to "UID NFC")
            }
            if (nfcPayloadCol < 0) {
                nfcPayloadCol = nextCol++
                newHeaderWrites.add(nfcPayloadCol to "Isi NDEF NFC")
            }

            // If row 1 is a header row and QR/NFC columns didn't exist yet, add those headers cleanly
            var headersCreated = false
            if (hasHeaderRow && newHeaderWrites.isNotEmpty()) {
                val updates = newHeaderWrites.map { (colIdx, headerTitle) ->
                    val cellRef = "${quoteSheetName(sheetName)}!${columnIndexToLetter(colIdx)}1"
                    cellRef to headerTitle
                }
                batchUpdateCells(accessToken, spreadsheetId, updates)
                headersCreated = true
            }

            val startRowIdx = if (hasHeaderRow) 1 else 0
            val pulled = mutableListOf<SheetPulledSantri>()
            for (i in startRowIdx until rawRows.size) {
                val row = rawRows[i]
                val nama = row.getOrNull(nameCol)?.trim().orEmpty().take(SantriFieldLimits.MAX_NAMA)
                if (nama.isEmpty()) continue

                pulled.add(
                    SheetPulledSantri(
                        rowNumber = (i + 1).toLong(), // 1-based Google Sheets row number
                        nama = nama,
                        nis = if (nisCol >= 0) row.getOrNull(nisCol)?.trim().orEmpty().take(SantriFieldLimits.MAX_NIS) else "",
                        kelas = if (kelasCol >= 0) row.getOrNull(kelasCol)?.trim().orEmpty().take(SantriFieldLimits.MAX_KELAS) else "",
                        qrCode = row.getOrNull(qrCol)?.trim().orEmpty().take(SantriFieldLimits.MAX_QR),
                        nfcUid = row.getOrNull(nfcUidCol)?.trim().orEmpty().take(SantriFieldLimits.MAX_NFC_UID),
                        nfcPayload = if (nfcPayloadCol >= 0) row.getOrNull(nfcPayloadCol)?.trim().orEmpty().take(SantriFieldLimits.MAX_NFC_PAYLOAD) else ""
                    )
                )
            }

            SheetPullResult(
                sheetName = sheetName,
                columns = SheetColumnMapping(
                    nameColIndex = nameCol,
                    nisColIndex = nisCol,
                    kelasColIndex = kelasCol,
                    qrColIndex = qrCol,
                    nfcUidColIndex = nfcUidCol,
                    nfcPayloadColIndex = nfcPayloadCol
                ),
                headersCreated = headersCreated,
                rows = pulled
            )
        }
    }

    /**
     * Writes QR and/or NFC values straight into the target santri's exact row in Google Sheets.
     * Uses valueInputOption=RAW to prevent formula injection from QR/NFC payloads.
     */
    suspend fun updateRowCardData(
        accessToken: String,
        config: SheetConfig,
        rowNumber: Long,
        qrCode: String?,
        nfcUid: String?,
        nfcPayload: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(VALID_ID_REGEX.matches(config.spreadsheetId)) { "ID Google Sheet tidak valid." }
            require(rowNumber >= 1L) { "Nomor baris Google Sheet tidak valid." }

            val sheetPrefix = quoteSheetName(config.sheetName)
            val updates = mutableListOf<Pair<String, String>>()
            if (qrCode != null && config.qrColIndex >= 0L) {
                updates.add("$sheetPrefix!${columnIndexToLetter(config.qrColIndex.toInt())}$rowNumber" to qrCode)
            }
            if (nfcUid != null && config.nfcUidColIndex >= 0L) {
                updates.add("$sheetPrefix!${columnIndexToLetter(config.nfcUidColIndex.toInt())}$rowNumber" to nfcUid)
            }
            if (nfcPayload != null && config.nfcPayloadColIndex >= 0L) {
                updates.add("$sheetPrefix!${columnIndexToLetter(config.nfcPayloadColIndex.toInt())}$rowNumber" to nfcPayload)
            }
            if (updates.isNotEmpty()) {
                batchUpdateCells(accessToken, config.spreadsheetId, updates)
            }
        }
    }

    /**
     * Batch-writes all linked santri QR/NFC values to their exact rows and appends any unlinked santri.
     */
    suspend fun batchSyncAllRecords(
        accessToken: String,
        config: SheetConfig,
        records: List<SantriRecord>
    ): Result<SheetBatchSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(VALID_ID_REGEX.matches(config.spreadsheetId)) { "ID Google Sheet tidak valid." }
            val sheetPrefix = quoteSheetName(config.sheetName)

            val linked = records.filter { it.sheetRowNumber >= 1L }
            val unlinked = records.filter { it.sheetRowNumber <= 0L }

            val updates = mutableListOf<Pair<String, String>>()
            linked.forEach { rec ->
                val row = rec.sheetRowNumber
                if (config.qrColIndex >= 0L) {
                    updates.add("$sheetPrefix!${columnIndexToLetter(config.qrColIndex.toInt())}$row" to rec.qrCode)
                }
                if (config.nfcUidColIndex >= 0L) {
                    updates.add("$sheetPrefix!${columnIndexToLetter(config.nfcUidColIndex.toInt())}$row" to rec.nfcUid)
                }
                if (config.nfcPayloadColIndex >= 0L) {
                    updates.add("$sheetPrefix!${columnIndexToLetter(config.nfcPayloadColIndex.toInt())}$row" to rec.nfcPayload)
                }
            }

            if (updates.isNotEmpty()) {
                updates.chunked(300).forEach { chunk ->
                    batchUpdateCells(accessToken, config.spreadsheetId, chunk)
                }
            }

            val appendedAssignments = mutableMapOf<String, Long>()
            if (unlinked.isNotEmpty()) {
                val maxCol = listOf(
                    config.nameColIndex,
                    config.nisColIndex,
                    config.kelasColIndex,
                    config.qrColIndex,
                    config.nfcUidColIndex,
                    config.nfcPayloadColIndex
                ).maxOf { it.toInt() }.coerceAtLeast(0)

                val valuesArray = JSONArray()
                unlinked.forEach { rec ->
                    val cells = MutableList(maxCol + 1) { "" }
                    if (config.nameColIndex >= 0) cells[config.nameColIndex.toInt()] = rec.nama
                    if (config.nisColIndex >= 0) cells[config.nisColIndex.toInt()] = rec.nis
                    if (config.kelasColIndex >= 0) cells[config.kelasColIndex.toInt()] = rec.kelas
                    if (config.qrColIndex >= 0) cells[config.qrColIndex.toInt()] = rec.qrCode
                    if (config.nfcUidColIndex >= 0) cells[config.nfcUidColIndex.toInt()] = rec.nfcUid
                    if (config.nfcPayloadColIndex >= 0) cells[config.nfcPayloadColIndex.toInt()] = rec.nfcPayload
                    valuesArray.put(JSONArray(cells))
                }

                val appendRange = "$sheetPrefix!A1:${columnIndexToLetter(maxCol)}1"
                val url = HttpUrl.Builder()
                    .scheme("https")
                    .host("sheets.googleapis.com")
                    .addPathSegments("v4/spreadsheets")
                    .addPathSegment(config.spreadsheetId)
                    .addPathSegment("values")
                    .addPathSegment("$appendRange:append")
                    .addQueryParameter("valueInputOption", "RAW")
                    .addQueryParameter("insertDataOption", "INSERT_ROWS")
                    .build()

                val payload = JSONObject().put("values", valuesArray).toString()
                val response = executeJsonRequest(
                    Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer $accessToken")
                        .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                        .build()
                )

                val updatedRange = response.optJSONObject("updates")?.optString("updatedRange").orEmpty()
                val firstAppendedRow = parseFirstRowFromRange(updatedRange)
                if (firstAppendedRow != null) {
                    unlinked.forEachIndexed { idx, rec ->
                        appendedAssignments[rec.id] = firstAppendedRow + idx
                    }
                }
            }

            SheetBatchSyncResult(
                updatedCount = linked.size + unlinked.size,
                appendedAssignments = appendedAssignments
            )
        }
    }

    private fun batchUpdateCells(
        accessToken: String,
        spreadsheetId: String,
        cellUpdates: List<Pair<String, String>>
    ) {
        val dataArray = JSONArray()
        cellUpdates.forEach { (range, value) ->
            val rowArray = JSONArray().put(JSONArray().put(value))
            dataArray.put(
                JSONObject()
                    .put("range", range)
                    .put("values", rowArray)
            )
        }

        val payload = JSONObject()
            .put("valueInputOption", "RAW")
            .put("data", dataArray)
            .toString()

        val url = HttpUrl.Builder()
            .scheme("https")
            .host("sheets.googleapis.com")
            .addPathSegments("v4/spreadsheets")
            .addPathSegment(spreadsheetId)
            .addPathSegment("values:batchUpdate")
            .build()

        executeJsonRequest(
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    private fun executeJsonRequest(request: Request): JSONObject {
        httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val apiError = try {
                    JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
                } catch (_: Exception) {
                    ""
                }
                val friendly = when (response.code) {
                    401 -> "Sesi izin Google Sheets kedaluwarsa. Ketuk 'Izinkan Google Sheets' kembali."
                    403 -> "Akun Anda belum memiliki izin Edit pada Google Sheet ini."
                    404 -> "Google Sheet tidak ditemukan. Periksa kembali link atau ID spreadsheet."
                    else -> apiError.ifBlank { "Gagal terhubung ke Google Sheets (HTTP ${response.code})." }
                }
                throw IllegalStateException(friendly)
            }
            return if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
        }
    }

    private fun parseValuesGrid(valuesArray: JSONArray?): List<List<String>> {
        if (valuesArray == null) return emptyList()
        val rows = mutableListOf<List<String>>()
        for (r in 0 until valuesArray.length()) {
            val rowJson = valuesArray.optJSONArray(r) ?: JSONArray()
            val row = mutableListOf<String>()
            for (c in 0 until rowJson.length()) {
                row.add(rowJson.optString(c, ""))
            }
            rows.add(row)
        }
        return rows
    }

    private fun looksLikeHeaderRow(cells: List<String>): Boolean {
        val lowered = cells.map { it.trim().lowercase() }
        return lowered.any { cell ->
            cell.contains("nama") || cell == "name" || cell == "santri" ||
                cell == "no" || cell == "no." || cell == "nis" ||
                cell.contains("kelas") || cell.contains("asrama") ||
                cell.contains("qr") || cell.contains("nfc")
        }
    }

    private fun findColumn(headers: List<String>, vararg keywords: String): Int {
        val lowered = headers.map { it.trim().lowercase() }
        for (keyword in keywords) {
            val exact = lowered.indexOfFirst { it == keyword }
            if (exact >= 0) return exact
        }
        for (keyword in keywords) {
            val partial = lowered.indexOfFirst { it.contains(keyword) }
            if (partial >= 0) return partial
        }
        return -1
    }

    private fun parseFirstRowFromRange(updatedRange: String): Long? {
        val match = Regex("![A-Z]+(\\d+)").find(updatedRange) ?: return null
        return match.groupValues.getOrNull(1)?.toLongOrNull()
    }
}
