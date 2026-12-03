package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class SantriRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nama: String = "",
    val nis: String = "",
    val kelas: String = "",
    val qrCode: String = "",
    val nfcUid: String = "",
    val nfcPayload: String = "",
    val nfcTech: String = "",
    val catatan: String = "",
    val sheetRowNumber: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    @get:Exclude
    val hasQr: Boolean
        get() = qrCode.isNotBlank()

    @get:Exclude
    val hasNfc: Boolean
        get() = nfcUid.isNotBlank()

    @get:Exclude
    val complete: Boolean
        get() = hasQr && hasNfc

    @get:Exclude
    val linkedToSheet: Boolean
        get() = sheetRowNumber >= 1L

    @get:Exclude
    val statusLabel: String
        get() = when {
            hasQr && hasNfc -> "Lengkap (QR + NFC)"
            hasQr -> "QR Saja"
            hasNfc -> "NFC Saja"
            else -> "Belum Dipindai"
        }
}

@Keep
@IgnoreExtraProperties
data class SheetConfig(
    @DocumentId val id: String = "",
    val userId: String = "",
    val spreadsheetId: String = "",
    val spreadsheetTitle: String = "",
    val sheetName: String = "",
    val nameColIndex: Long = 0L,
    val nisColIndex: Long = -1L,
    val kelasColIndex: Long = -1L,
    val qrColIndex: Long = 1L,
    val nfcUidColIndex: Long = 2L,
    val nfcPayloadColIndex: Long = 3L,
    val autoSyncOnScan: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class SantriImportDraft(
    val nama: String,
    val nis: String = "",
    val kelas: String = "",
    val catatan: String = ""
)

data class SheetMergeStats(
    val addedCount: Int,
    val updatedCount: Int
)

object SantriFieldLimits {
    const val MAX_NAMA = 120
    const val MAX_NIS = 60
    const val MAX_KELAS = 80
    const val MAX_QR = 1024
    const val MAX_NFC_UID = 128
    const val MAX_NFC_PAYLOAD = 2048
    const val MAX_NFC_TECH = 160
    const val MAX_CATATAN = 500
    const val MAX_SHEET_TITLE = 200
    const val MAX_SHEET_NAME = 120
}
