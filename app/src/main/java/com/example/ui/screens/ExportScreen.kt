package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SantriRecord
import com.example.data.SheetConfig
import com.example.sheets.SpreadsheetMetadata
import com.example.spreadsheet.ExportFormat
import com.example.spreadsheet.SpreadsheetExporter
import com.example.ui.ExportFilter
import com.example.ui.theme.JetBrainsMonoFamily

@Composable
fun ExportScreen(
    allRecords: List<SantriRecord>,
    filteredRecords: List<SantriRecord>,
    activeFilter: ExportFilter,
    sheetConfig: SheetConfig?,
    sheetsAuthorized: Boolean,
    pendingSpreadsheetMeta: SpreadsheetMetadata?,
    isSyncingSheet: Boolean,
    onTokenAcquired: (String) -> Unit,
    onInspectSheet: (rawUrlOrId: String, tokenOverride: String?) -> Unit,
    onConnectAndPullTab: (spreadsheetId: String, title: String, sheetName: String, tokenOverride: String?) -> Unit,
    onPullConnected: (tokenOverride: String?) -> Unit,
    onPushConnected: (tokenOverride: String?) -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onDisconnectSheet: () -> Unit,
    onClearPendingMeta: () -> Unit,
    onFilterChange: (ExportFilter) -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current

    val saveXlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.XLSX.mimeType)
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    SpreadsheetExporter.writeXlsx(filteredRecords, out)
                }
                onNotify("File Excel (.xlsx) berhasil disimpan (${filteredRecords.size} baris).")
            } catch (e: Exception) {
                onNotify("Gagal menyimpan Excel: ${e.localizedMessage ?: "error"}")
            }
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.CSV.mimeType)
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    SpreadsheetExporter.writeCsv(filteredRecords, out)
                }
                onNotify("File CSV berhasil disimpan (${filteredRecords.size} baris).")
            } catch (e: Exception) {
                onNotify("Gagal menyimpan CSV: ${e.localizedMessage ?: "error"}")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Direct Two-Way Google Sheets Sync Card
        GoogleSheetsSyncCard(
            sheetConfig = sheetConfig,
            sheetsAuthorized = sheetsAuthorized,
            pendingMeta = pendingSpreadsheetMeta,
            isSyncing = isSyncingSheet,
            onTokenAcquired = onTokenAcquired,
            onInspectSheet = onInspectSheet,
            onConnectAndPullTab = onConnectAndPullTab,
            onPullConnected = onPullConnected,
            onPushConnected = onPushConnected,
            onToggleAutoSync = onToggleAutoSync,
            onDisconnect = onDisconnectSheet,
            onClearPendingMeta = onClearPendingMeta,
            onNotify = onNotify
        )

        // 2. Offline Excel (.xlsx) & CSV Export Controls Card
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.TableChart,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column {
                        Text(
                            text = "Ekspor ke Excel & Google Sheets",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${filteredRecords.size} dari ${allRecords.size} santri siap diekspor",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExportFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { onFilterChange(filter) },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("export_filter_${filter.name.lowercase()}")
                        )
                    }
                }

                // Primary Excel Export Actions
                Button(
                    onClick = {
                        saveXlsxLauncher.launch(SpreadsheetExporter.suggestedFileName(ExportFormat.XLSX))
                    },
                    enabled = filteredRecords.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("export_xlsx_button")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_export_xlsx), fontWeight = FontWeight.Bold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            try {
                                val intent = SpreadsheetExporter.createShareIntent(
                                    context = context,
                                    records = filteredRecords,
                                    format = ExportFormat.XLSX
                                )
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                onNotify("Gagal membagikan file: ${e.localizedMessage ?: "error"}")
                            }
                        },
                        enabled = filteredRecords.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("share_xlsx_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Bagikan", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    OutlinedButton(
                        onClick = {
                            saveCsvLauncher.launch(SpreadsheetExporter.suggestedFileName(ExportFormat.CSV))
                        },
                        enabled = filteredRecords.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("export_csv_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Simpan CSV", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                OutlinedButton(
                    onClick = {
                        val tsv = SpreadsheetExporter.buildTsv(filteredRecords)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Tabel Kartu Santri", tsv))
                        onNotify("Tabel disalin! Tempel (Paste) langsung ke Google Sheets atau Excel.")
                    },
                    enabled = filteredRecords.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("copy_tsv_button")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_copy_tsv))
                }
            }
        }

        // Live Spreadsheet Table Preview
        Text(
            text = "Pratinjau Tabel Spreadsheet",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        if (filteredRecords.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Belum ada data santri pada filter ini untuk ditampilkan di tabel.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp)
                )
            }
        } else {
            val previewRows = remember(filteredRecords) { filteredRecords.take(50) }
            SpreadsheetPreviewTable(records = previewRows)
            if (filteredRecords.size > 50) {
                Text(
                    text = "Menampilkan 50 dari ${filteredRecords.size} baris. Seluruh ${filteredRecords.size} baris akan disertakan saat ekspor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun SpreadsheetPreviewTable(records: List<SantriRecord>) {
    val hScroll = rememberScrollState()
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .horizontalScroll(hScroll)
    ) {
        // Header row
        Row(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.primary)
                .padding(vertical = 10.dp)
        ) {
            TableCell("No", 44.dp, isHeader = true)
            TableCell("Nama Santri", 160.dp, isHeader = true)
            TableCell("NIS", 95.dp, isHeader = true)
            TableCell("Kelas", 115.dp, isHeader = true)
            TableCell("Isi Kode QR", 170.dp, isHeader = true)
            TableCell("UID Chip NFC", 165.dp, isHeader = true)
            TableCell("Isi NDEF NFC", 150.dp, isHeader = true)
            TableCell("Status", 130.dp, isHeader = true)
        }

        records.forEachIndexed { idx, santri ->
            val rowBg = if (idx % 2 == 0) {
                MaterialTheme.colorScheme.surfaceContainerLowest
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
            Row(
                modifier = Modifier
                    .background(rowBg)
                    .padding(vertical = 9.dp)
            ) {
                TableCell((idx + 1).toString(), 44.dp, monospace = true)
                TableCell(santri.nama, 160.dp)
                TableCell(santri.nis.ifBlank { "-" }, 95.dp, monospace = true)
                TableCell(santri.kelas.ifBlank { "-" }, 115.dp)
                TableCell(santri.qrCode.ifBlank { "-" }, 170.dp, monospace = true)
                TableCell(santri.nfcUid.ifBlank { "-" }, 165.dp, monospace = true)
                TableCell(santri.nfcPayload.ifBlank { "-" }, 150.dp, monospace = true)
                TableCell(santri.statusLabel, 130.dp)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

@Composable
private fun TableCell(
    text: String,
    width: Dp,
    isHeader: Boolean = false,
    monospace: Boolean = false
) {
    Text(
        text = text,
        fontFamily = if (monospace && !isHeader) JetBrainsMonoFamily else null,
        style = if (isHeader) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
        fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
        color = if (isHeader) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 10.dp)
    )
}
