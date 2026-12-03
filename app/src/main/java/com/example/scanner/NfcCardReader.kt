package com.example.scanner

import android.app.Activity
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Bundle
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.Charset

enum class NfcHardwareStatus {
    READY,
    DISABLED,
    UNSUPPORTED
}

data class NfcScanResult(
    val uidHex: String,
    val payloadText: String,
    val techList: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

class NfcCardReader {
    private val _hardwareStatus = MutableStateFlow(NfcHardwareStatus.UNSUPPORTED)
    val hardwareStatus: StateFlow<NfcHardwareStatus> = _hardwareStatus.asStateFlow()

    private val _scans = MutableSharedFlow<NfcScanResult>(extraBufferCapacity = 4)
    val scans: SharedFlow<NfcScanResult> = _scans.asSharedFlow()

    private val readerCallback = NfcAdapter.ReaderCallback { tag ->
        val parsed = parseTag(tag)
        _scans.tryEmit(parsed)
    }

    fun enable(activity: Activity) {
        val adapter = try {
            NfcAdapter.getDefaultAdapter(activity)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to access NfcAdapter", e)
            null
        }
        if (adapter == null) {
            _hardwareStatus.value = NfcHardwareStatus.UNSUPPORTED
            return
        }
        val enabled = try {
            adapter.isEnabled
        } catch (e: Exception) {
            Log.w(TAG, "Failed to query NFC state", e)
            false
        }
        if (!enabled) {
            _hardwareStatus.value = NfcHardwareStatus.DISABLED
            return
        }
        _hardwareStatus.value = NfcHardwareStatus.READY
        val flags = NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_NFC_BARCODE
        val extras = Bundle().apply {
            putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250)
        }
        try {
            adapter.enableReaderMode(activity, readerCallback, flags, extras)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enable NFC reader mode", e)
        }
    }

    fun disable(activity: Activity) {
        val adapter = try {
            NfcAdapter.getDefaultAdapter(activity)
        } catch (_: Exception) {
            null
        } ?: return
        try {
            adapter.disableReaderMode(activity)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to disable NFC reader mode", e)
        }
    }

    private fun parseTag(tag: Tag): NfcScanResult {
        val uidHex = tag.id?.joinToString(":") { byte ->
            "%02X".format(byte.toInt() and 0xFF)
        } ?: ""

        val techList = tag.techList
            ?.map { it.substringAfterLast('.') }
            ?.distinct()
            ?.joinToString(", ")
            ?: ""

        val payloadText = readNdefPayload(tag)
        return NfcScanResult(
            uidHex = uidHex,
            payloadText = payloadText,
            techList = techList
        )
    }

    private fun readNdefPayload(tag: Tag): String {
        val ndef = Ndef.get(tag) ?: return ""
        return try {
            ndef.connect()
            val message = ndef.ndefMessage ?: ndef.cachedNdefMessage
            val parts = message?.records?.mapNotNull { record ->
                decodeNdefRecord(record)?.takeIf { it.isNotBlank() }
            }.orEmpty()
            parts.joinToString(" | ")
        } catch (e: Exception) {
            Log.d(TAG, "Tag has no readable NDEF message: ${e.message}")
            ""
        } finally {
            try {
                ndef.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun decodeNdefRecord(record: NdefRecord): String? {
        val payload = record.payload ?: return null
        if (payload.isEmpty()) return null

        return when {
            record.tnf == NdefRecord.TNF_WELL_KNOWN &&
                record.type.contentEquals(NdefRecord.RTD_TEXT) -> {
                val status = payload[0].toInt() and 0xFF
                val encoding = if ((status and 0x80) == 0) Charsets.UTF_8 else Charset.forName("UTF-16")
                val languageLength = status and 0x3F
                if (1 + languageLength <= payload.size) {
                    String(payload, 1 + languageLength, payload.size - 1 - languageLength, encoding)
                } else null
            }

            record.tnf == NdefRecord.TNF_WELL_KNOWN &&
                record.type.contentEquals(NdefRecord.RTD_URI) -> {
                val prefixCode = payload[0].toInt() and 0xFF
                val prefix = URI_PREFIXES.getOrElse(prefixCode) { "" }
                val body = String(payload, 1, payload.size - 1, Charsets.UTF_8)
                prefix + body
            }

            else -> {
                val raw = String(payload, Charsets.UTF_8).trim()
                if (raw.any { it.isLetterOrDigit() }) raw else null
            }
        }
    }

    private companion object {
        const val TAG = "NfcCardReader"
        val URI_PREFIXES = listOf(
            "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:",
            "ftp://anonymous:anonymous@", "ftp://ftp.", "ftps://", "sftp://", "smb://",
            "nfs://", "ftp://", "dav://", "news:", "telnet://", "imap:", "rtsp://",
            "urn:", "pop:", "sip:", "sips:", "tftp:", "btspp://", "btl2cap://",
            "btgoep://", "tcpobex://", "irdaobex://", "file://", "urn:epc:id:",
            "urn:epc:tag:", "urn:epc:pat:", "urn:epc:raw:", "urn:epc:", "urn:nfc:"
        )
    }
}
