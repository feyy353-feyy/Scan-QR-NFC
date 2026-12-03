package com.example.data

import android.content.Context
import com.example.R
import com.example.sheets.SheetPulledSantri
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SantriRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")
    }

    private fun santriCollection(uid: String) =
        db.collection("users").document(uid).collection("santri")

    private fun sheetConfigDoc(uid: String) =
        db.collection("users").document(uid).collection("sheetConfig").document(ACTIVE_SHEET_CONFIG_ID)

    fun observeSantri(expectedUserId: String): Flow<List<SantriRecord>> = flow {
        val uid = requireUserId()
        check(uid == expectedUserId) { "Sesi pengguna berubah." }
        val path = "users/$uid/santri"
        emitAll(
            santriCollection(uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SantriRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<SantriRecord> { if (it.sheetRowNumber > 0L) 0 else 1 }
                            .thenBy { if (it.sheetRowNumber > 0L) it.sheetRowNumber else Long.MAX_VALUE }
                            .thenBy { it.nama.lowercase() }
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSheetConfig(expectedUserId: String): Flow<SheetConfig?> = flow {
        val uid = requireUserId()
        check(uid == expectedUserId) { "Sesi pengguna berubah." }
        val path = "users/$uid/sheetConfig/$ACTIVE_SHEET_CONFIG_ID"
        emitAll(
            sheetConfigDoc(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            SheetConfig::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else {
                        null
                    }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveSheetConfig(config: SheetConfig): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/sheetConfig/$ACTIVE_SHEET_CONFIG_ID"
        return try {
            val uid = requireUserId()
            val ref = sheetConfigDoc(uid)
            docPath = ref.path
            val existingSnap = ref.get().await()
            val common = mapOf(
                "spreadsheetId" to config.spreadsheetId.trim().take(128),
                "spreadsheetTitle" to config.spreadsheetTitle.trim().take(SantriFieldLimits.MAX_SHEET_TITLE),
                "sheetName" to config.sheetName.trim().take(SantriFieldLimits.MAX_SHEET_NAME),
                "nameColIndex" to config.nameColIndex.coerceIn(0L, 50L),
                "nisColIndex" to config.nisColIndex.coerceIn(-1L, 50L),
                "kelasColIndex" to config.kelasColIndex.coerceIn(-1L, 50L),
                "qrColIndex" to config.qrColIndex.coerceIn(0L, 50L),
                "nfcUidColIndex" to config.nfcUidColIndex.coerceIn(0L, 50L),
                "nfcPayloadColIndex" to config.nfcPayloadColIndex.coerceIn(-1L, 50L),
                "autoSyncOnScan" to config.autoSyncOnScan,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (existingSnap.exists()) {
                ref.update(common).await()
            } else {
                val createPayload = common + mapOf(
                    "userId" to uid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                ref.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearSheetConfig(): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/sheetConfig/$ACTIVE_SHEET_CONFIG_ID"
        return try {
            val uid = requireUserId()
            val ref = sheetConfigDoc(uid)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addSantri(
        nama: String,
        nis: String = "",
        kelas: String = "",
        catatan: String = "",
        qrCode: String = "",
        nfcUid: String = "",
        nfcPayload: String = "",
        nfcTech: String = "",
        sheetRowNumber: Long = 0L
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/santri"
        return try {
            val uid = requireUserId()
            val cleanNama = nama.trim().take(SantriFieldLimits.MAX_NAMA)
            require(cleanNama.isNotEmpty()) { "Nama santri tidak boleh kosong." }

            val docRef = santriCollection(uid).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "nama" to cleanNama,
                "nis" to nis.trim().take(SantriFieldLimits.MAX_NIS),
                "kelas" to kelas.trim().take(SantriFieldLimits.MAX_KELAS),
                "qrCode" to qrCode.trim().take(SantriFieldLimits.MAX_QR),
                "nfcUid" to nfcUid.trim().take(SantriFieldLimits.MAX_NFC_UID),
                "nfcPayload" to nfcPayload.trim().take(SantriFieldLimits.MAX_NFC_PAYLOAD),
                "nfcTech" to nfcTech.trim().take(SantriFieldLimits.MAX_NFC_TECH),
                "catatan" to catatan.trim().take(SantriFieldLimits.MAX_CATATAN),
                "sheetRowNumber" to sheetRowNumber.coerceIn(0L, 100000L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun batchImportSantri(drafts: List<SantriImportDraft>): Result<Int> {
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uid/santri"
        return try {
            val activeUid = requireUserId()
            val validDrafts = drafts.mapNotNull { draft ->
                val cleanNama = draft.nama.trim().take(SantriFieldLimits.MAX_NAMA)
                if (cleanNama.isEmpty()) null else draft.copy(
                    nama = cleanNama,
                    nis = draft.nis.trim().take(SantriFieldLimits.MAX_NIS),
                    kelas = draft.kelas.trim().take(SantriFieldLimits.MAX_KELAS),
                    catatan = draft.catatan.trim().take(SantriFieldLimits.MAX_CATATAN)
                )
            }
            require(validDrafts.isNotEmpty()) { "Tidak ada nama santri yang valid untuk diimpor." }

            val col = santriCollection(activeUid)
            validDrafts.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { item ->
                    val docRef = col.document()
                    batch.set(
                        docRef,
                        mapOf(
                            "userId" to activeUid,
                            "nama" to item.nama,
                            "nis" to item.nis,
                            "kelas" to item.kelas,
                            "qrCode" to "",
                            "nfcUid" to "",
                            "nfcPayload" to "",
                            "nfcTech" to "",
                            "catatan" to item.catatan,
                            "sheetRowNumber" to 0L,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(validDrafts.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Merges rows pulled from Google Sheets into Firestore without creating duplicates.
     * Matches existing records by sheetRowNumber first, then by normalized name.
     */
    suspend fun upsertFromGoogleSheet(
        pulledRows: List<SheetPulledSantri>,
        existingRecords: List<SantriRecord>
    ): Result<SheetMergeStats> {
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uid/santri"
        return try {
            val activeUid = requireUserId()
            val col = santriCollection(activeUid)

            val byRow = existingRecords
                .filter { it.sheetRowNumber >= 1L }
                .associateBy { it.sheetRowNumber }
                .toMutableMap()
            val byName = existingRecords
                .associateBy { it.nama.trim().lowercase() }
                .toMutableMap()

            var addedCount = 0
            var updatedCount = 0

            val createOps = mutableListOf<Map<String, Any>>()
            val updateOps = mutableListOf<Pair<String, Map<String, Any>>>()

            pulledRows.forEach { row ->
                val normalized = row.nama.trim().lowercase()
                val matched = byRow[row.rowNumber] ?: byName[normalized]
                if (matched != null) {
                    byRow.remove(matched.sheetRowNumber)
                    byName.remove(matched.nama.trim().lowercase())
                    val mergedQr = matched.qrCode.ifBlank { row.qrCode }
                    val mergedNfcUid = matched.nfcUid.ifBlank { row.nfcUid }
                    val mergedNfcPayload = matched.nfcPayload.ifBlank { row.nfcPayload }
                    updateOps.add(
                        matched.id to mapOf(
                            "nama" to row.nama.take(SantriFieldLimits.MAX_NAMA),
                            "nis" to row.nis.ifBlank { matched.nis }.take(SantriFieldLimits.MAX_NIS),
                            "kelas" to row.kelas.ifBlank { matched.kelas }.take(SantriFieldLimits.MAX_KELAS),
                            "qrCode" to mergedQr.take(SantriFieldLimits.MAX_QR),
                            "nfcUid" to mergedNfcUid.take(SantriFieldLimits.MAX_NFC_UID),
                            "nfcPayload" to mergedNfcPayload.take(SantriFieldLimits.MAX_NFC_PAYLOAD),
                            "sheetRowNumber" to row.rowNumber.coerceIn(1L, 100000L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    updatedCount++
                } else {
                    createOps.add(
                        mapOf(
                            "userId" to activeUid,
                            "nama" to row.nama.take(SantriFieldLimits.MAX_NAMA),
                            "nis" to row.nis.take(SantriFieldLimits.MAX_NIS),
                            "kelas" to row.kelas.take(SantriFieldLimits.MAX_KELAS),
                            "qrCode" to row.qrCode.take(SantriFieldLimits.MAX_QR),
                            "nfcUid" to row.nfcUid.take(SantriFieldLimits.MAX_NFC_UID),
                            "nfcPayload" to row.nfcPayload.take(SantriFieldLimits.MAX_NFC_PAYLOAD),
                            "nfcTech" to "",
                            "catatan" to "",
                            "sheetRowNumber" to row.rowNumber.coerceIn(1L, 100000L),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    addedCount++
                }
            }

            createOps.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { payload ->
                    batch.set(col.document(), payload)
                }
                batch.commit().await()
            }

            updateOps.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (docId, payload) ->
                    batch.update(col.document(docId), payload)
                }
                batch.commit().await()
            }

            Result.success(SheetMergeStats(addedCount = addedCount, updatedCount = updatedCount))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSheetRowNumbers(assignments: Map<String, Long>): Result<Unit> {
        if (assignments.isEmpty()) return Result.success(Unit)
        val uid = auth.currentUser?.uid ?: "unauthenticated"
        val path = "users/$uid/santri"
        return try {
            val activeUid = requireUserId()
            val col = santriCollection(activeUid)
            assignments.entries.toList().chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (santriId, rowNum) ->
                    batch.update(
                        col.document(santriId),
                        mapOf(
                            "sheetRowNumber" to rowNum.coerceIn(0L, 100000L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSantriProfile(
        santriId: String,
        nama: String,
        nis: String,
        kelas: String,
        catatan: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/santri/$santriId"
        return try {
            val uid = requireUserId()
            require(santriId.isNotBlank()) { "ID santri tidak valid." }
            val cleanNama = nama.trim().take(SantriFieldLimits.MAX_NAMA)
            require(cleanNama.isNotEmpty()) { "Nama santri tidak boleh kosong." }

            val docRef = santriCollection(uid).document(santriId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "nama" to cleanNama,
                    "nis" to nis.trim().take(SantriFieldLimits.MAX_NIS),
                    "kelas" to kelas.trim().take(SantriFieldLimits.MAX_KELAS),
                    "catatan" to catatan.trim().take(SantriFieldLimits.MAX_CATATAN),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateQrCode(santriId: String, qrCode: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/santri/$santriId"
        return try {
            val uid = requireUserId()
            require(santriId.isNotBlank()) { "ID santri tidak valid." }
            val docRef = santriCollection(uid).document(santriId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "qrCode" to qrCode.trim().take(SantriFieldLimits.MAX_QR),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateNfcData(
        santriId: String,
        nfcUid: String,
        nfcPayload: String,
        nfcTech: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/santri/$santriId"
        return try {
            val uid = requireUserId()
            require(santriId.isNotBlank()) { "ID santri tidak valid." }
            val docRef = santriCollection(uid).document(santriId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "nfcUid" to nfcUid.trim().take(SantriFieldLimits.MAX_NFC_UID),
                    "nfcPayload" to nfcPayload.trim().take(SantriFieldLimits.MAX_NFC_PAYLOAD),
                    "nfcTech" to nfcTech.trim().take(SantriFieldLimits.MAX_NFC_TECH),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSantri(santriId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/santri/$santriId"
        return try {
            val uid = requireUserId()
            require(santriId.isNotBlank()) { "ID santri tidak valid." }
            val docRef = santriCollection(uid).document(santriId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private companion object {
        const val ACTIVE_SHEET_CONFIG_ID = "active"
    }
}
