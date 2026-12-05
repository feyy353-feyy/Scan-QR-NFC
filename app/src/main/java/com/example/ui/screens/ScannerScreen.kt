package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.SantriRecord
import com.example.scanner.NfcHardwareStatus
import com.example.scanner.NfcReadMode
import com.example.scanner.NfcScanResult
import com.example.scanner.QrCameraScannerView
import com.example.ui.PendingScanConflict
import com.example.ui.UnassignedCardCapture
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusCompleteBg
import com.example.ui.theme.StatusCompleteFg

@Composable
fun ScannerScreen(
    records: List<SantriRecord>,
    selectedSantri: SantriRecord?,
    nfcStatus: NfcHardwareStatus,
    nfcReadMode: NfcReadMode,
    lastNfcScan: NfcScanResult?,
    autoAdvanceEnabled: Boolean,
    pendingConflict: PendingScanConflict?,
    unassignedCapture: UnassignedCardCapture?,
    onChangeNfcReadMode: (NfcReadMode) -> Unit,
    onSelectSantri: (SantriRecord) -> Unit,
    onNextSantri: () -> Unit,
    onToggleAutoAdvance: (Boolean) -> Unit,
    onQrDetected: (String) -> Unit,
    onClearQr: (String) -> Unit,
    onClearNfc: (String) -> Unit,
    onResolveConflictReassign: () -> Unit,
    onDismissConflict: () -> Unit,
    onAssignCaptureToExisting: (SantriRecord) -> Unit,
    onCreateSantriWithCapture: (nama: String, nis: String, kelas: String, catatan: String, capture: UnassignedCardCapture) -> Unit,
    onDismissUnassignedCapture: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var showSantriPicker by remember { mutableStateOf(false) }
    var showAssignPicker by remember { mutableStateOf(false) }
    var showCreateForCapture by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Active Target Santri Bar
        ActiveTargetSantriCard(
            selectedSantri = selectedSantri,
            totalSantri = records.size,
            autoAdvanceEnabled = autoAdvanceEnabled,
            onPickSantri = { showSantriPicker = true },
            onNextSantri = onNextSantri,
            onToggleAutoAdvance = onToggleAutoAdvance
        )

        // 2. Live CameraX QR Scanner Section
        if (hasCameraPermission) {
            QrCameraScannerView(
                onQrDetected = { qrValue ->
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onQrDetected(qrValue)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
            )
        } else {
            CameraPermissionCard(
                onRequestPermission = {
                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                }
            )
        }

        // 3. Live NFC Reader Status & Tap Zone
        NfcTapZoneCard(
            nfcStatus = nfcStatus,
            nfcReadMode = nfcReadMode,
            capturedNfcUid = selectedSantri?.nfcUid.orEmpty(),
            lastNfcScan = lastNfcScan,
            onChangeNfcReadMode = onChangeNfcReadMode,
            onOpenNfcSettings = {
                try {
                    context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
                } catch (_: Exception) {
                    context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                }
            }
        )

        // 4. Live Captured Results Card for Active Santri
        if (selectedSantri != null) {
            CapturedCardDetailsPanel(
                santri = selectedSantri,
                onClearQr = { onClearQr(selectedSantri.id) },
                onClearNfc = { onClearNfc(selectedSantri.id) }
            )
        } else {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Mode Pindai Cepat aktif: Pindai QR atau tempelkan kartu NFC untuk mencari pemilik kartu, atau pilih santri di atas untuk mengisi datanya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showSantriPicker) {
        SantriPickerDialog(
            title = "Pilih Santri untuk Dipindai",
            records = records,
            selectedId = selectedSantri?.id,
            onDismiss = { showSantriPicker = false },
            onSelect = { santri ->
                showSantriPicker = false
                onSelectSantri(santri)
            }
        )
    }

    // Duplicate Card Warning Dialog
    pendingConflict?.let { conflict ->
        val cardDesc = when (conflict) {
            is PendingScanConflict.QrConflict -> "Kode QR \"${conflict.qrCode}\""
            is PendingScanConflict.NfcConflict -> "Chip NFC (${conflict.nfcResult.uidHex})"
        }
        AlertDialog(
            onDismissRequest = onDismissConflict,
            icon = {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Kartu Sudah Terdaftar") },
            text = {
                Text(
                    "$cardDesc saat ini sudah terhubung dengan ${conflict.existingOwner.nama}. " +
                        "Apakah Anda ingin memindahkannya ke ${conflict.targetSantri.nama}?"
                )
            },
            confirmButton = {
                Button(
                    onClick = onResolveConflictReassign,
                    modifier = Modifier.testTag("confirm_reassign_card_button")
                ) {
                    Text("Pindahkan Kartu")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissConflict) {
                    Text("Batal")
                }
            }
        )
    }

    // Unassigned Card Captured when no Santri was selected
    unassignedCapture?.let { capture ->
        if (!showAssignPicker && !showCreateForCapture) {
            val capturedSummary = when (capture) {
                is UnassignedCardCapture.QrOnly -> "Kode QR: ${capture.qrCode}"
                is UnassignedCardCapture.NfcOnly -> buildString {
                    append("UID NFC: ${capture.nfcResult.uidHex}")
                    if (capture.nfcResult.payloadText.isNotBlank()) {
                        append("\nNDEF: ${capture.nfcResult.payloadText}")
                    }
                }
            }
            AlertDialog(
                onDismissRequest = onDismissUnassignedCapture,
                title = { Text("Kartu Baru Terdeteksi") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = capturedSummary,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Kartu ini belum terdaftar pada santri mana pun. Pilih santri yang ada atau buat data santri baru.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                },
                confirmButton = {
                    if (records.isNotEmpty()) {
                        Button(onClick = { showAssignPicker = true }) {
                            Text("Pilih Santri")
                        }
                    } else {
                        Button(onClick = { showCreateForCapture = true }) {
                            Text("Buat Santri Baru")
                        }
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (records.isNotEmpty()) {
                            TextButton(onClick = { showCreateForCapture = true }) {
                                Text("Santri Baru")
                            }
                        }
                        TextButton(onClick = onDismissUnassignedCapture) {
                            Text("Tutup")
                        }
                    }
                }
            )
        }

        if (showAssignPicker) {
            SantriPickerDialog(
                title = "Hubungkan Kartu ke Santri",
                records = records,
                selectedId = null,
                onDismiss = {
                    showAssignPicker = false
                    onDismissUnassignedCapture()
                },
                onSelect = { santri ->
                    showAssignPicker = false
                    onAssignCaptureToExisting(santri)
                }
            )
        }

        if (showCreateForCapture) {
            AddOrEditSantriDialog(
                onDismiss = {
                    showCreateForCapture = false
                    onDismissUnassignedCapture()
                },
                onSave = { nama, nis, kelas, catatan ->
                    showCreateForCapture = false
                    onCreateSantriWithCapture(nama, nis, kelas, catatan, capture)
                }
            )
        }
    }
}

@Composable
private fun ActiveTargetSantriCard(
    selectedSantri: SantriRecord?,
    totalSantri: Int,
    autoAdvanceEnabled: Boolean,
    onPickSantri: () -> Unit,
    onNextSantri: () -> Unit,
    onToggleAutoAdvance: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SANTRI AKTIF",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = selectedSantri?.nama ?: "Belum dipilih (Mode Pindai Cepat)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selectedSantri != null) {
                        val sub = listOf(selectedSantri.nis, selectedSantri.kelas, selectedSantri.statusLabel)
                            .filter { it.isNotBlank() }
                            .joinToString(" • ")
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (selectedSantri?.complete == true) {
                    Surface(
                        color = StatusCompleteBg,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = StatusCompleteFg,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Lengkap",
                                style = MaterialTheme.typography.labelMedium,
                                color = StatusCompleteFg
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onPickSantri,
                    enabled = totalSantri > 0,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("pick_target_santri_button")
                ) {
                    Icon(Icons.Filled.PersonSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Pilih Santri")
                }

                FilledTonalButton(
                    onClick = onNextSantri,
                    enabled = totalSantri > 0,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("next_santri_button")
                ) {
                    Text("Berikutnya")
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Otomatis lanjut santri berikutnya",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Berpindah otomatis setelah QR & NFC keduanya terekam",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoAdvanceEnabled,
                    onCheckedChange = onToggleAutoAdvance,
                    modifier = Modifier.testTag("auto_advance_switch")
                )
            }
        }
    }
}

@Composable
private fun CameraPermissionCard(
    onRequestPermission: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(28.dp)
                )
            }
            Text(
                text = stringResource(R.string.camera_permission_title),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(R.string.camera_permission_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onRequestPermission,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("grant_camera_permission_button")
            ) {
                Text(stringResource(R.string.camera_permission_grant))
            }
        }
    }
}

@Composable
private fun NfcTapZoneCard(
    nfcStatus: NfcHardwareStatus,
    nfcReadMode: NfcReadMode,
    capturedNfcUid: String,
    lastNfcScan: NfcScanResult?,
    onChangeNfcReadMode: (NfcReadMode) -> Unit,
    onOpenNfcSettings: () -> Unit
) {
    val pulse = rememberInfiniteTransition(label = "nfc_pulse")
    val scale by pulse.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "nfc_pulse_scale"
    )

    val containerColor = when (nfcStatus) {
        NfcHardwareStatus.READY -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        NfcHardwareStatus.DISABLED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        NfcHardwareStatus.UNSUPPORTED -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .scale(if (nfcStatus == NfcHardwareStatus.READY) scale else 1f)
                        .clip(CircleShape)
                        .background(
                            when (nfcStatus) {
                                NfcHardwareStatus.READY -> MaterialTheme.colorScheme.secondary
                                NfcHardwareStatus.DISABLED -> MaterialTheme.colorScheme.error
                                NfcHardwareStatus.UNSUPPORTED -> MaterialTheme.colorScheme.outline
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Nfc,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondary,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = when (nfcStatus) {
                            NfcHardwareStatus.READY -> "Sensor NFC Aktif (${nfcReadMode.label})"
                            NfcHardwareStatus.DISABLED -> "NFC Belum Diaktifkan"
                            NfcHardwareStatus.UNSUPPORTED -> "NFC Tidak Tersedia"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when (nfcStatus) {
                            NfcHardwareStatus.READY -> stringResource(R.string.nfc_ready)
                            NfcHardwareStatus.DISABLED -> stringResource(R.string.nfc_disabled)
                            NfcHardwareStatus.UNSUPPORTED -> stringResource(R.string.nfc_unsupported)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val displayUid = capturedNfcUid.ifBlank { lastNfcScan?.uidHex.orEmpty() }
                    if (displayUid.isNotBlank()) {
                        val techInfo = lastNfcScan?.techList?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                        Text(
                            text = "Terbaca: $displayUid$techInfo",
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (nfcStatus == NfcHardwareStatus.DISABLED) {
                    IconButton(
                        onClick = onOpenNfcSettings,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_nfc_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.cd_open_nfc_settings)
                        )
                    }
                }
            }

            if (nfcStatus == NfcHardwareStatus.READY) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NfcReadMode.entries.forEach { mode ->
                        val selected = nfcReadMode == mode
                        if (selected) {
                            FilledTonalButton(
                                onClick = { onChangeNfcReadMode(mode) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("nfc_mode_${mode.name.lowercase()}")
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = { onChangeNfcReadMode(mode) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("nfc_mode_${mode.name.lowercase()}")
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapturedCardDetailsPanel(
    santri: SantriRecord,
    onClearQr: () -> Unit,
    onClearNfc: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Hasil Pindai Kartu — ${santri.nama}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            // QR result block
            CapturedFieldRow(
                icon = Icons.Filled.QrCode2,
                title = "Isi Kode QR / Barcode",
                value = santri.qrCode.ifBlank { "Belum dipindai" },
                filled = santri.hasQr,
                onClear = if (santri.hasQr) onClearQr else null
            )

            // NFC result block
            val nfcDisplay = buildString {
                if (santri.hasNfc) {
                    append("UID: ${santri.nfcUid}")
                    if (santri.nfcPayload.isNotBlank()) {
                        append("\nNDEF: ${santri.nfcPayload}")
                    }
                    if (santri.nfcTech.isNotBlank()) {
                        append("\nChip: ${santri.nfcTech}")
                    }
                } else {
                    append("Tempelkan kartu NFC ke belakang HP")
                }
            }
            CapturedFieldRow(
                icon = Icons.Filled.Nfc,
                title = "Data Chip NFC",
                value = nfcDisplay,
                filled = santri.hasNfc,
                onClear = if (santri.hasNfc) onClearNfc else null
            )
        }
    }
}

@Composable
private fun CapturedFieldRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    value: String,
    filled: Boolean,
    onClear: (() -> Unit)?
) {
    Surface(
        color = if (filled) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    fontFamily = if (filled) JetBrainsMonoFamily else null,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (onClear != null) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Kosongkan",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
