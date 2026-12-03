package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.SantriFieldLimits
import com.example.data.SantriImportDraft
import com.example.data.SantriRecord
import com.example.spreadsheet.SantriImportParser

@Composable
fun AddOrEditSantriDialog(
    initialRecord: SantriRecord? = null,
    onDismiss: () -> Unit,
    onSave: (nama: String, nis: String, kelas: String, catatan: String) -> Unit
) {
    var nama by remember(initialRecord) { mutableStateOf(initialRecord?.nama.orEmpty()) }
    var nis by remember(initialRecord) { mutableStateOf(initialRecord?.nis.orEmpty()) }
    var kelas by remember(initialRecord) { mutableStateOf(initialRecord?.kelas.orEmpty()) }
    var catatan by remember(initialRecord) { mutableStateOf(initialRecord?.catatan.orEmpty()) }
    var showError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialRecord == null) "Tambah Santri" else "Ubah Data Santri",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = nama,
                    onValueChange = {
                        nama = it.take(SantriFieldLimits.MAX_NAMA)
                        showError = false
                    },
                    label = { Text("Nama Lengkap Santri *") },
                    placeholder = { Text("Contoh: Ahmad Fauzi") },
                    singleLine = true,
                    isError = showError && nama.isBlank(),
                    supportingText = if (showError && nama.isBlank()) {
                        { Text("Nama santri wajib diisi") }
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("santri_nama_input")
                )

                OutlinedTextField(
                    value = nis,
                    onValueChange = { nis = it.take(SantriFieldLimits.MAX_NIS) },
                    label = { Text("NIS / ID Santri (Opsional)") },
                    placeholder = { Text("Contoh: 2026001") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("santri_nis_input")
                )

                OutlinedTextField(
                    value = kelas,
                    onValueChange = { kelas = it.take(SantriFieldLimits.MAX_KELAS) },
                    label = { Text("Kelas / Asrama (Opsional)") },
                    placeholder = { Text("Contoh: XII IPA 1 / Kamar Al-Falah") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("santri_kelas_input")
                )

                OutlinedTextField(
                    value = catatan,
                    onValueChange = { catatan = it.take(SantriFieldLimits.MAX_CATATAN) },
                    label = { Text("Catatan (Opsional)") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("santri_catatan_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (nama.isBlank()) {
                        showError = true
                    } else {
                        onSave(nama.trim(), nis.trim(), kelas.trim(), catatan.trim())
                    }
                },
                modifier = Modifier.testTag("save_santri_button")
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun BulkImportSantriDialog(
    onDismiss: () -> Unit,
    onImport: (List<SantriImportDraft>) -> Unit
) {
    val context = LocalContext.current
    var rawText by remember { mutableStateOf("") }
    var fileFeedback by remember { mutableStateOf<String?>(null) }

    val parsedPreview = remember(rawText) { SantriImportParser.parse(rawText) }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val content = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    .orEmpty()
                if (content.isNotBlank()) {
                    rawText = content
                    fileFeedback = "File berhasil dimuat. Periksa pratinjau di bawah."
                } else {
                    fileFeedback = "File kosong atau tidak terbaca."
                }
            } catch (e: Exception) {
                fileFeedback = "Gagal membaca file: ${e.localizedMessage ?: "error"}"
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Impor Daftar Santri",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Tempel daftar nama dari WhatsApp/Excel (1 baris per santri, atau format Nama, NIS, Kelas) atau pilih file CSV/TXT.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedButton(
                    onClick = {
                        openDocLauncher.launch(
                            arrayOf("text/csv", "text/comma-separated-values", "text/plain", "text/*")
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("pick_csv_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Pilih File CSV / TXT")
                }

                fileFeedback?.let { feedback ->
                    Text(
                        text = feedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Daftar Nama Santri") },
                    placeholder = {
                        Text(
                            "1. Ahmad Fauzi\n2. Siti Aminah, 2026002, XI Putri\n3. Muhammad Bilal, 2026003, XII Putra"
                        )
                    },
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bulk_import_text_input")
                )

                if (parsedPreview.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Terdeteksi ${parsedPreview.size} santri siap diimpor",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            parsedPreview.take(4).forEach { draft ->
                                val detail = listOf(draft.nis, draft.kelas)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • ")
                                Text(
                                    text = if (detail.isNotEmpty()) "• ${draft.nama} ($detail)" else "• ${draft.nama}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            if (parsedPreview.size > 4) {
                                Text(
                                    text = "...dan ${parsedPreview.size - 4} santri lainnya",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onImport(parsedPreview) },
                enabled = parsedPreview.isNotEmpty(),
                modifier = Modifier.testTag("confirm_bulk_import_button")
            ) {
                Text("Impor (${parsedPreview.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        }
    )
}

@Composable
fun SantriPickerDialog(
    title: String,
    records: List<SantriRecord>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onSelect: (SantriRecord) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(records, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) records
        else records.filter {
            it.nama.lowercase().contains(q) ||
                it.nis.lowercase().contains(q) ||
                it.kelas.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Cari nama / NIS / kelas...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (filtered.isEmpty()) {
                    Text(
                        text = "Santri tidak ditemukan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                    ) {
                        items(filtered, key = { it.id }) { santri ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(santri) }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = santri.nama,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val meta = listOf(santri.nis, santri.kelas, santri.statusLabel)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (santri.id == selectedId) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Terpilih",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}
