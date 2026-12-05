package com.example.scanner

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.content.IntentCompat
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

enum class NfcReadMode(val label: String) {
    FOREGROUND_DISPATCH("Mode Universal"),
    READER_MODE("Mode Reader Langsung")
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

    private val _readMode = MutableStateFlow(NfcReadMode.FOREGROUND_DISPATCH)
    val readMode: StateFlow<NfcReadMode> = _readMode.asStateFlow()

    private val _lastScan = MutableStateFlow<NfcScanResult?>(null)
    val lastScan: StateFlow<NfcScanResult?> = _lastScan.asStateFlow()

    private val _scans = MutableSharedFlow<NfcScanResult>(extraBufferCapacity = 8)
    val scans: SharedFlow<NfcScanResult> = _scans.asSharedFlow()

    @Volatile
    private var lastEmitKey: String = ""

    @Volatile
    private var lastEmitTimeMs: Long = 0L

    private val readerCallback = NfcAdapter.ReaderCallback { tag ->
        val parsed = parseTag(tag = tag, fallbackId = null, intentMessages = null)
        emitScan(parsed)
    }

    fun setReadMode(activity: Activity, mode: NfcReadMode) {
        if (_readMode.value == mode) return
        disable(activity)
        _readMode.value = mode
        enable(activity)
    }

    fun refreshStatus(activity: Activity) {
        val adapter = safeAdapter(activity)
        _hardwareStatus.value = when {
            adapter == null -> NfcHardwareStatus.UNSUPPORTED
            !safeIsEnabled(adapter) -> NfcHardwareStatus.DISABLED
            else -> NfcHardwareStatus.READY
        }
    }

    fun enable(activity: Activity) {
        val adapter = safeAdapter(activity)
        if (adapter == null) {
            _hardwareStatus.value = NfcHardwareStatus.UNSUPPORTED
            return
        }
        if (!safeIsEnabled(adapter)) {
            _hardwareStatus.value = NfcHardwareStatus.DISABLED
            return
        }
        _hardwareStatus.value = NfcHardwareStatus.READY

        when (_readMode.value) {
            NfcReadMode.FOREGROUND_DISPATCH -> {
                val fgOk = enableForegroundDispatchInternal(activity, adapter)
                if (!fgOk) {
                    enableReaderModeInternal(activity, adapter)
                }
            }

            NfcReadMode.READER_MODE -> {
                val readerOk = enableReaderModeInternal(activity, adapter)
                if (!readerOk) {
                    enableForegroundDispatchInternal(activity, adapter)
                }
            }
        }
    }

    fun disable(activity: Activity) {
        val adapter = safeAdapter(activity) ?: return
        try {
            adapter.disableReaderMode(activity)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to disable NFC reader mode", e)
        }
        try {
            adapter.disableForegroundDispatch(activity)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to disable NFC foreground dispatch", e)
        }
    }

    fun handleIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        val action = intent.action
        val isNfcAction = action == NfcAdapter.ACTION_TAG_DISCOVERED ||
            action == NfcAdapter.ACTION_TECH_DISCOVERED ||
            action == NfcAdapter.ACTION_NDEF_DISCOVERED

        val tag = IntentCompat.getParcelableExtra(intent, NfcAdapter.EXTRA_TAG, Tag::class.java)
        val rawId = intent.getByteArrayExtra(NfcAdapter.EXTRA_ID)
        if (!isNfcAction && tag == null && rawId == null) return false

        val rawMessages = IntentCompat.getParcelableArrayExtra(
            intent,
            NfcAdapter.EXTRA_NDEF_MESSAGES,
            NdefMessage::class.java
        )
        val ndefMessages = rawMessages?.mapNotNull { it as? NdefMessage }

        val parsed = parseTag(tag = tag, fallbackId = rawId, intentMessages = ndefMessages)
        emitScan(parsed)
        return true
    }

    private fun enableForegroundDispatchInternal(activity: Activity, adapter: NfcAdapter): Boolean {
        return try {
            // Make sure reader mode is off so foreground dispatch receives all tag intents
            try {
                adapter.disableReaderMode(activity)
            } catch (_: Exception) {
            }
            val intent = Intent(activity, activity.javaClass).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }
            val pendingIntent = PendingIntent.getActivity(activity, 0, intent, pendingIntentFlags)
            // null filters & techLists intercepts ALL NFC technologies (MifareClassic, NfcA/B/F/V, IsoDep, Ndef)
            adapter.enableForegroundDispatch(activity, pendingIntent, null, null)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enable NFC foreground dispatch", e)
            false
        }
    }

    private fun enableReaderModeInternal(activity: Activity, adapter: NfcAdapter): Boolean {
        return try {
            try {
                adapter.disableForegroundDispatch(activity)
            } catch (_: Exception) {
            }
            // SKIP_NDEF_CHECK ensures non-NDEF Mifare Classic / ISO14443A school cards are detected instantly
            val flags = NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK
            val extras = Bundle().apply {
                putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 500)
            }
            adapter.enableReaderMode(activity, readerCallback, flags, extras)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enable NFC reader mode", e)
            false
        }
    }

    private fun safeAdapter(activity: Activity): NfcAdapter? = try {
        NfcAdapter.getDefaultAdapter(activity)
    } catch (e: Exception) {
        Log.w(TAG, "Failed to access NfcAdapter", e)
        null
    }

    private fun safeIsEnabled(adapter: NfcAdapter): Boolean = try {
        adapter.isEnabled
    } catch (e: Exception) {
        Log.w(TAG, "Failed to query NFC state", e)
        false
    }

    private fun emitScan(result: NfcScanResult) {
        val effectiveUid = result.uidHex.ifBlank { result.payloadText }
        if (effectiveUid.isBlank()) return
        val normalized = if (result.uidHex.isBlank()) result.copy(uidHex = effectiveUid) else result

        val now = System.currentTimeMillis()
        val key = "${normalized.uidHex}|${normalized.payloadText}"
        if (key == lastEmitKey && (now - lastEmitTimeMs) < DUPLICATE_TAP_DEBOUNCE_MS) {
            return
        }
        lastEmitKey = key
        lastEmitTimeMs = now
        _lastScan.value = normalized
        _scans.tryEmit(normalized)
    }

    private fun parseTag(
        tag: Tag?,
        fallbackId: ByteArray?,
        intentMessages: List<NdefMessage>?
    ): NfcScanResult {
        val idBytes = tag?.id?.takeIf { it.isNotEmpty() } ?: fallbackId
        val uidHex = idBytes?.joinToString(":") { byte ->
            "%02X".format(byte.toInt() and 0xFF)
        } ?: ""

        val techList = tag?.techList
            ?.map { it.substringAfterLast('.') }
            ?.distinct()
            ?.joinToString(", ")
            ?: ""

        val payloadFromIntent = intentMessages
            ?.flatMap { it.records.toList() }
            ?.mapNotNull { decodeNdefRecord(it)?.takeIf { text -> text.isNotBlank() } }
            ?.joinToString(" | ")
            .orEmpty()

        val payloadText = payloadFromIntent.ifBlank {
            if (tag != null) readNdefPayloadSafely(tag) else ""
        }

        return NfcScanResult(
            uidHex = uidHex,
            payloadText = payloadText,
            techList = techList
        )
    }

    private fun readNdefPayloadSafely(tag: Tag): String {
        val ndef = try {
            Ndef.get(tag)
        } catch (_: Exception) {
            null
        } ?: return ""

        // Check cached NDEF message first (zero RF I/O, never throws TagLostException)
        val cached = try {
            ndef.cachedNdefMessage
        } catch (_: Exception) {
            null
        }
        if (cached != null) {
            val decoded = cached.records
                ?.mapNotNull { decodeNdefRecord(it)?.takeIf { text -> text.isNotBlank() } }
                .orEmpty()
                .joinToString(" | ")
            if (decoded.isNotBlank()) return decoded
        }

        return try {
            ndef.connect()
            val message = ndef.ndefMessage ?: ndef.cachedNdefMessage
            message?.records
                ?.mapNotNull { decodeNdefRecord(it)?.takeIf { text -> text.isNotBlank() } }
                .orEmpty()
                .joinToString(" | ")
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
        const val DUPLICATE_TAP_DEBOUNCE_MS = 700L
        val URI_PREFIXES = listOf(
            "", "http://www.", "https://www.", "http://", "https://", "tel:", "mailto:",
            "ftp://anonymous:anonymous@", "ftp://ftp.", "ftps://", "sftp://", "smb://",
            "nfs://", "ftp://", "dav://", "news:", "telnet://", "imap:", "rtsp://",
            "urn:", "pop:", "sip:", "sips:", "tftp://", "btspp://", "btl2cap://",
            "btgoep://", "tcpobex://", "irdaobex://", "file://", "urn:epc:id:",
            "urn:epc:tag:", "urn:epc:pat:", "urn:epc:raw:", "urn:epc:", "urn:nfc:"
        )
    }
}
