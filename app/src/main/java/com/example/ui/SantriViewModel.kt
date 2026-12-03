package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SantriImportDraft
import com.example.data.SantriRecord
import com.example.data.SantriRepository
import com.example.data.SheetConfig
import com.example.scanner.NfcScanResult
import com.example.sheets.GoogleSheetsApiClient
import com.example.sheets.SpreadsheetMetadata
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class SantriFilter(val label: String) {
    ALL("Semua"),
    INCOMPLETE("Belum Lengkap"),
    HAS_QR("Ada QR"),
    HAS_NFC("Ada NFC"),
    COMPLETE("Lengkap")
}

enum class ExportFilter(val label: String) {
    ALL("Semua Santri"),
    ANY_SCANNED("Sudah Dipindai"),
    COMPLETE("Lengkap (QR + NFC)"),
    INCOMPLETE("Belum Lengkap")
}

sealed interface PendingScanConflict {
    val existingOwner: SantriRecord
    val targetSantri: SantriRecord

    data class QrConflict(
        override val existingOwner: SantriRecord,
        override val targetSantri: SantriRecord,
        val qrCode: String
    ) : PendingScanConflict

    data class NfcConflict(
        override val existingOwner: SantriRecord,
        override val targetSantri: SantriRecord,
        val nfcResult: NfcScanResult
    ) : PendingScanConflict
}

sealed interface UnassignedCardCapture {
    data class QrOnly(val qrCode: String) : UnassignedCardCapture
    data class NfcOnly(val nfcResult: NfcScanResult) : UnassignedCardCapture
}

class SantriViewModel(
    private val repository: SantriRepository,
    private val currentUserId: String
) : ViewModel() {

    val santriState: StateFlow<UiState<List<SantriRecord>>> = repository
        .observeSantri(currentUserId)
        .map<List<SantriRecord>, UiState<List<SantriRecord>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing santri collection", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Gagal memuat data santri."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val sheetConfig: StateFlow<SheetConfig?> = repository
        .observeSheetConfig(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing sheet config", firestoreError ?: error)
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null
        )

    // OAuth access token stays strictly in memory (never written to Firestore or logs)
    @Volatile
    private var inMemorySheetsToken: String? = null

    private val _sheetsAuthorized = MutableStateFlow(false)
    val sheetsAuthorized: StateFlow<Boolean> = _sheetsAuthorized.asStateFlow()

    private val _pendingSpreadsheetMeta = MutableStateFlow<SpreadsheetMetadata?>(null)
    val pendingSpreadsheetMeta: StateFlow<SpreadsheetMetadata?> = _pendingSpreadsheetMeta.asStateFlow()

    private val _isSyncingSheet = MutableStateFlow(false)
    val isSyncingSheet: StateFlow<Boolean> = _isSyncingSheet.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activeFilter = MutableStateFlow(SantriFilter.ALL)
    val activeFilter: StateFlow<SantriFilter> = _activeFilter.asStateFlow()

    private val _exportFilter = MutableStateFlow(ExportFilter.ALL)
    val exportFilter: StateFlow<ExportFilter> = _exportFilter.asStateFlow()

    private val _selectedSantriId = MutableStateFlow<String?>(null)
    val selectedSantriId: StateFlow<String?> = _selectedSantriId.asStateFlow()

    private val _autoAdvanceEnabled = MutableStateFlow(true)
    val autoAdvanceEnabled: StateFlow<Boolean> = _autoAdvanceEnabled.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _pendingConflict = MutableStateFlow<PendingScanConflict?>(null)
    val pendingConflict: StateFlow<PendingScanConflict?> = _pendingConflict.asStateFlow()

    private val _unassignedCapture = MutableStateFlow<UnassignedCardCapture?>(null)
    val unassignedCapture: StateFlow<UnassignedCardCapture?> = _unassignedCapture.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private fun currentRecords(): List<SantriRecord> =
        (santriState.value as? UiState.Success)?.data.orEmpty()

    fun setSheetsAccessToken(token: String) {
        inMemorySheetsToken = token
        _sheetsAuthorized.value = token.isNotBlank()
    }

    fun inspectGoogleSheet(rawUrlOrId: String, tokenOverride: String? = null) {
        val token = tokenOverride ?: inMemorySheetsToken
        if (token.isNullOrBlank()) {
            _snackbarEvents.tryEmit("Silakan izinkan akses Google Sheets terlebih dahulu.")
            return
        }
        val spreadsheetId = GoogleSheetsApiClient.extractSpreadsheetId(rawUrlOrId)
        if (spreadsheetId == null) {
            _snackbarEvents.tryEmit("Link atau ID Google Sheet tidak valid.")
            return
        }
        viewModelScope.launch {
            _isSyncingSheet.value = true
            val result = GoogleSheetsApiClient.fetchSpreadsheetMetadata(token, spreadsheetId)
            _isSyncingSheet.value = false
            result.onSuccess { meta ->
                _pendingSpreadsheetMeta.value = meta
                _snackbarEvents.tryEmit("Terhubung ke \"${meta.title}\". Pilih tab lalu tarik nama santri.")
            }.onFailure { err ->
                if (err.message?.contains("kedaluwarsa", ignoreCase = true) == true) {
                    inMemorySheetsToken = null
                    _sheetsAuthorized.value = false
                }
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal membuka Google Sheet.")
            }
        }
    }

    fun clearPendingSpreadsheetMeta() {
        _pendingSpreadsheetMeta.value = null
    }

    fun connectAndPullFromSheet(
        spreadsheetId: String,
        spreadsheetTitle: String,
        sheetName: String,
        tokenOverride: String? = null
    ) {
        val token = tokenOverride ?: inMemorySheetsToken
        if (token.isNullOrBlank()) {
            _snackbarEvents.tryEmit("Silakan izinkan akses Google Sheets terlebih dahulu.")
            return
        }
        viewModelScope.launch {
            _isSyncingSheet.value = true
            val pullResult = GoogleSheetsApiClient.pullSantriFromSheet(
                accessToken = token,
                spreadsheetId = spreadsheetId,
                sheetName = sheetName
            )
            pullResult.onFailure { err ->
                _isSyncingSheet.value = false
                if (err.message?.contains("kedaluwarsa", ignoreCase = true) == true) {
                    inMemorySheetsToken = null
                    _sheetsAuthorized.value = false
                }
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal menarik data dari Google Sheet.")
                return@launch
            }

            val pulled = pullResult.getOrThrow()
            val newConfig = SheetConfig(
                spreadsheetId = spreadsheetId,
                spreadsheetTitle = spreadsheetTitle,
                sheetName = sheetName,
                nameColIndex = pulled.columns.nameColIndex.toLong(),
                nisColIndex = pulled.columns.nisColIndex.toLong(),
                kelasColIndex = pulled.columns.kelasColIndex.toLong(),
                qrColIndex = pulled.columns.qrColIndex.toLong(),
                nfcUidColIndex = pulled.columns.nfcUidColIndex.toLong(),
                nfcPayloadColIndex = pulled.columns.nfcPayloadColIndex.toLong(),
                autoSyncOnScan = sheetConfig.value?.autoSyncOnScan ?: true
            )

            repository.saveSheetConfig(newConfig)
            val mergeResult = repository.upsertFromGoogleSheet(
                pulledRows = pulled.rows,
                existingRecords = currentRecords()
            )
            _isSyncingSheet.value = false
            _pendingSpreadsheetMeta.value = null

            mergeResult.onSuccess { stats ->
                val headerNote = if (pulled.headersCreated) " Kolom Kode QR & UID NFC otomatis dibuat." else ""
                _snackbarEvents.tryEmit(
                    "Selesai tarik dari \"$sheetName\": ${stats.addedCount} baru, ${stats.updatedCount} terhubung.$headerNote"
                )
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal menyimpan daftar santri dari Sheet.")
            }
        }
    }

    fun pullFromConnectedSheet(tokenOverride: String? = null) {
        val config = sheetConfig.value ?: run {
            _snackbarEvents.tryEmit("Belum ada Google Sheet yang terhubung.")
            return
        }
        connectAndPullFromSheet(
            spreadsheetId = config.spreadsheetId,
            spreadsheetTitle = config.spreadsheetTitle,
            sheetName = config.sheetName,
            tokenOverride = tokenOverride
        )
    }

    fun pushAllToConnectedSheet(tokenOverride: String? = null) {
        val token = tokenOverride ?: inMemorySheetsToken
        val config = sheetConfig.value
        if (config == null) {
            _snackbarEvents.tryEmit("Hubungkan Google Sheet terlebih dahulu.")
            return
        }
        if (token.isNullOrBlank()) {
            _snackbarEvents.tryEmit("Silakan ketuk Izinkan Google Sheets terlebih dahulu.")
            return
        }
        val records = currentRecords()
        if (records.isEmpty()) {
            _snackbarEvents.tryEmit("Belum ada data santri untuk dikirim ke Google Sheet.")
            return
        }

        viewModelScope.launch {
            _isSyncingSheet.value = true
            val result = GoogleSheetsApiClient.batchSyncAllRecords(token, config, records)
            result.onSuccess { syncRes ->
                if (syncRes.appendedAssignments.isNotEmpty()) {
                    repository.updateSheetRowNumbers(syncRes.appendedAssignments)
                }
                _isSyncingSheet.value = false
                _snackbarEvents.tryEmit(
                    "${syncRes.updatedCount} baris santri (QR & NFC) berhasil disinkronkan ke Google Sheet!"
                )
            }.onFailure { err ->
                _isSyncingSheet.value = false
                if (err.message?.contains("kedaluwarsa", ignoreCase = true) == true) {
                    inMemorySheetsToken = null
                    _sheetsAuthorized.value = false
                }
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal mengirim data ke Google Sheet.")
            }
        }
    }

    fun toggleAutoSyncOnScan(enabled: Boolean) {
        val current = sheetConfig.value ?: return
        viewModelScope.launch {
            repository.saveSheetConfig(current.copy(autoSyncOnScan = enabled))
        }
    }

    fun disconnectGoogleSheet() {
        viewModelScope.launch {
            repository.clearSheetConfig()
                .onSuccess {
                    _pendingSpreadsheetMeta.value = null
                    _snackbarEvents.tryEmit("Koneksi Google Sheet diputuskan.")
                }
                .onFailure {
                    _snackbarEvents.tryEmit("Gagal memutuskan koneksi Google Sheet.")
                }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateFilter(filter: SantriFilter) {
        _activeFilter.value = filter
    }

    fun updateExportFilter(filter: ExportFilter) {
        _exportFilter.value = filter
    }

    fun selectSantriForScanning(santriId: String?) {
        _selectedSantriId.value = santriId
        _unassignedCapture.value = null
    }

    fun toggleAutoAdvance(enabled: Boolean) {
        _autoAdvanceEnabled.value = enabled
    }

    fun selectNextIncompleteSantri(afterSantriId: String? = _selectedSantriId.value): Boolean {
        val records = currentRecords()
        if (records.isEmpty()) return false
        val currentIndex = records.indexOfFirst { it.id == afterSantriId }
        val orderedCandidates = if (currentIndex >= 0) {
            records.drop(currentIndex + 1) + records.take(currentIndex)
        } else {
            records
        }
        val next = orderedCandidates.firstOrNull { !it.complete }
            ?: orderedCandidates.firstOrNull()
        if (next != null) {
            _selectedSantriId.value = next.id
            return true
        }
        return false
    }

    fun addSantri(
        nama: String,
        nis: String,
        kelas: String,
        catatan: String,
        qrCode: String = "",
        nfcUid: String = "",
        nfcPayload: String = "",
        nfcTech: String = "",
        selectAfterCreate: Boolean = false
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.addSantri(
                nama = nama,
                nis = nis,
                kelas = kelas,
                catatan = catatan,
                qrCode = qrCode,
                nfcUid = nfcUid,
                nfcPayload = nfcPayload,
                nfcTech = nfcTech
            )
            _isBusy.value = false
            result.onSuccess { newId ->
                if (selectAfterCreate) {
                    _selectedSantriId.value = newId
                }
                _unassignedCapture.value = null
                _snackbarEvents.tryEmit("Santri \"$nama\" berhasil ditambahkan.")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal menyimpan data santri.")
            }
        }
    }

    fun importSantriList(drafts: List<SantriImportDraft>) {
        if (drafts.isEmpty()) {
            _snackbarEvents.tryEmit("Daftar nama santri masih kosong.")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.batchImportSantri(drafts)
            _isBusy.value = false
            result.onSuccess { count ->
                _snackbarEvents.tryEmit("$count nama santri berhasil diimpor.")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal mengimpor daftar santri.")
            }
        }
    }

    fun updateSantriProfile(
        santriId: String,
        nama: String,
        nis: String,
        kelas: String,
        catatan: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateSantriProfile(santriId, nama, nis, kelas, catatan)
            _isBusy.value = false
            result.onSuccess {
                _snackbarEvents.tryEmit("Data santri diperbarui.")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal memperbarui santri.")
            }
        }
    }

    fun deleteSantri(santri: SantriRecord) {
        viewModelScope.launch {
            val result = repository.deleteSantri(santri.id)
            result.onSuccess {
                if (_selectedSantriId.value == santri.id) {
                    _selectedSantriId.value = null
                }
                _snackbarEvents.tryEmit("Data \"${santri.nama}\" dihapus.")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal menghapus santri.")
            }
        }
    }

    fun clearQrForSantri(santriId: String) {
        val target = currentRecords().firstOrNull { it.id == santriId }
        viewModelScope.launch {
            repository.updateQrCode(santriId, "")
                .onSuccess {
                    if (target != null) {
                        syncRowIfConnected(target, qrCode = "", nfcUid = null, nfcPayload = null)
                    }
                    _snackbarEvents.tryEmit("Kode QR dikosongkan.")
                }
                .onFailure { _snackbarEvents.tryEmit("Gagal menghapus kode QR.") }
        }
    }

    fun clearNfcForSantri(santriId: String) {
        val target = currentRecords().firstOrNull { it.id == santriId }
        viewModelScope.launch {
            repository.updateNfcData(santriId, "", "", "")
                .onSuccess {
                    if (target != null) {
                        syncRowIfConnected(target, qrCode = null, nfcUid = "", nfcPayload = "")
                    }
                    _snackbarEvents.tryEmit("Data chip NFC dikosongkan.")
                }
                .onFailure { _snackbarEvents.tryEmit("Gagal menghapus data NFC.") }
        }
    }

    fun onQrScanned(rawQrValue: String) {
        val cleanQr = rawQrValue.trim()
        if (cleanQr.isEmpty()) return

        val records = currentRecords()
        val target = records.firstOrNull { it.id == _selectedSantriId.value }

        if (target == null) {
            val existingOwner = records.firstOrNull { it.qrCode.equals(cleanQr, ignoreCase = true) }
            if (existingOwner != null) {
                _selectedSantriId.value = existingOwner.id
                _snackbarEvents.tryEmit("Kartu QR milik ${existingOwner.nama}")
            } else {
                _unassignedCapture.value = UnassignedCardCapture.QrOnly(cleanQr)
            }
            return
        }

        if (target.qrCode == cleanQr) {
            _snackbarEvents.tryEmit("Kode QR sudah tersimpan untuk ${target.nama}.")
            return
        }

        val duplicateOwner = records.firstOrNull {
            it.id != target.id && it.qrCode.equals(cleanQr, ignoreCase = true)
        }
        if (duplicateOwner != null) {
            _pendingConflict.value = PendingScanConflict.QrConflict(
                existingOwner = duplicateOwner,
                targetSantri = target,
                qrCode = cleanQr
            )
            return
        }

        saveQrToTarget(target, cleanQr)
    }

    fun onNfcScanned(scan: NfcScanResult) {
        val cleanUid = scan.uidHex.trim()
        if (cleanUid.isEmpty()) return

        val records = currentRecords()
        val target = records.firstOrNull { it.id == _selectedSantriId.value }

        if (target == null) {
            val existingOwner = records.firstOrNull { it.nfcUid.equals(cleanUid, ignoreCase = true) }
            if (existingOwner != null) {
                _selectedSantriId.value = existingOwner.id
                _snackbarEvents.tryEmit("Chip NFC milik ${existingOwner.nama}")
            } else {
                _unassignedCapture.value = UnassignedCardCapture.NfcOnly(scan)
            }
            return
        }

        if (target.nfcUid == cleanUid && target.nfcPayload == scan.payloadText) {
            _snackbarEvents.tryEmit("Chip NFC sudah tersimpan untuk ${target.nama}.")
            return
        }

        val duplicateOwner = records.firstOrNull {
            it.id != target.id && it.nfcUid.equals(cleanUid, ignoreCase = true)
        }
        if (duplicateOwner != null) {
            _pendingConflict.value = PendingScanConflict.NfcConflict(
                existingOwner = duplicateOwner,
                targetSantri = target,
                nfcResult = scan
            )
            return
        }

        saveNfcToTarget(target, scan)
    }

    fun resolveConflictByReassigning() {
        val conflict = _pendingConflict.value ?: return
        _pendingConflict.value = null
        viewModelScope.launch {
            when (conflict) {
                is PendingScanConflict.QrConflict -> {
                    repository.updateQrCode(conflict.existingOwner.id, "")
                    syncRowIfConnected(conflict.existingOwner, qrCode = "", nfcUid = null, nfcPayload = null)
                    saveQrToTarget(conflict.targetSantri, conflict.qrCode)
                }

                is PendingScanConflict.NfcConflict -> {
                    repository.updateNfcData(conflict.existingOwner.id, "", "", "")
                    syncRowIfConnected(conflict.existingOwner, qrCode = null, nfcUid = "", nfcPayload = "")
                    saveNfcToTarget(conflict.targetSantri, conflict.nfcResult)
                }
            }
        }
    }

    fun dismissConflict() {
        _pendingConflict.value = null
    }

    fun assignCapturedCardToSantri(santri: SantriRecord) {
        val capture = _unassignedCapture.value ?: return
        _unassignedCapture.value = null
        _selectedSantriId.value = santri.id
        when (capture) {
            is UnassignedCardCapture.QrOnly -> saveQrToTarget(santri, capture.qrCode)
            is UnassignedCardCapture.NfcOnly -> saveNfcToTarget(santri, capture.nfcResult)
        }
    }

    fun dismissUnassignedCapture() {
        _unassignedCapture.value = null
    }

    private fun saveQrToTarget(target: SantriRecord, qrCode: String) {
        viewModelScope.launch {
            val result = repository.updateQrCode(target.id, qrCode)
            result.onSuccess {
                val syncedToSheet = syncRowIfConnected(target, qrCode = qrCode, nfcUid = null, nfcPayload = null)
                val sheetSuffix = if (syncedToSheet) " & ditulis ke Sheet baris ${target.sheetRowNumber}" else ""

                val nowComplete = target.hasNfc
                if (nowComplete && _autoAdvanceEnabled.value) {
                    val moved = selectNextIncompleteSantri(afterSantriId = target.id)
                    if (moved) {
                        _snackbarEvents.tryEmit("QR & NFC ${target.nama} lengkap$sheetSuffix! Lanjut santri berikutnya.")
                    } else {
                        _snackbarEvents.tryEmit("QR tersimpan untuk ${target.nama}$sheetSuffix.")
                    }
                } else {
                    _snackbarEvents.tryEmit("Kode QR tersimpan untuk ${target.nama}$sheetSuffix.")
                }
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal menyimpan kode QR.")
            }
        }
    }

    private fun saveNfcToTarget(target: SantriRecord, scan: NfcScanResult) {
        viewModelScope.launch {
            val result = repository.updateNfcData(
                santriId = target.id,
                nfcUid = scan.uidHex,
                nfcPayload = scan.payloadText,
                nfcTech = scan.techList
            )
            result.onSuccess {
                val syncedToSheet = syncRowIfConnected(
                    target = target,
                    qrCode = null,
                    nfcUid = scan.uidHex,
                    nfcPayload = scan.payloadText
                )
                val sheetSuffix = if (syncedToSheet) " & ditulis ke Sheet baris ${target.sheetRowNumber}" else ""

                val nowComplete = target.hasQr
                if (nowComplete && _autoAdvanceEnabled.value) {
                    val moved = selectNextIncompleteSantri(afterSantriId = target.id)
                    if (moved) {
                        _snackbarEvents.tryEmit("NFC & QR ${target.nama} lengkap$sheetSuffix! Lanjut santri berikutnya.")
                    } else {
                        _snackbarEvents.tryEmit("Chip NFC tersimpan untuk ${target.nama}$sheetSuffix.")
                    }
                } else {
                    _snackbarEvents.tryEmit("Chip NFC (${scan.uidHex}) tersimpan untuk ${target.nama}$sheetSuffix.")
                }
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.localizedMessage ?: "Gagal menyimpan data NFC.")
            }
        }
    }

    private suspend fun syncRowIfConnected(
        target: SantriRecord,
        qrCode: String?,
        nfcUid: String?,
        nfcPayload: String?
    ): Boolean {
        val config = sheetConfig.value ?: return false
        if (!config.autoSyncOnScan || target.sheetRowNumber < 1L) return false
        val token = inMemorySheetsToken ?: return false

        val writeResult = GoogleSheetsApiClient.updateRowCardData(
            accessToken = token,
            config = config,
            rowNumber = target.sheetRowNumber,
            qrCode = qrCode,
            nfcUid = nfcUid,
            nfcPayload = nfcPayload
        )
        writeResult.onFailure { err ->
            Log.w(TAG, "Auto-sync to Google Sheet failed: ${err.message}")
            if (err.message?.contains("kedaluwarsa", ignoreCase = true) == true) {
                inMemorySheetsToken = null
                _sheetsAuthorized.value = false
            }
        }
        return writeResult.isSuccess
    }

    fun filterRecordsForExport(records: List<SantriRecord>, filter: ExportFilter): List<SantriRecord> =
        when (filter) {
            ExportFilter.ALL -> records
            ExportFilter.ANY_SCANNED -> records.filter { it.hasQr || it.hasNfc }
            ExportFilter.COMPLETE -> records.filter { it.complete }
            ExportFilter.INCOMPLETE -> records.filter { !it.complete }
        }

    fun notifyMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    private companion object {
        const val TAG = "SantriViewModel"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
