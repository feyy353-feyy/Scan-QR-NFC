package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SantriImportDraft
import com.example.data.SantriRecord
import com.example.data.SheetConfig
import com.example.ui.SantriFilter
import com.example.ui.UiState
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusCompleteBg
import com.example.ui.theme.StatusCompleteFg

@Composable
fun SantriListScreen(
    uiState: UiState<List<SantriRecord>>,
    sheetConfig: SheetConfig?,
    searchQuery: String,
    activeFilter: SantriFilter,
    isBusy: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterChange: (SantriFilter) -> Unit,
    onAddSantri: (nama: String, nis: String, kelas: String, catatan: String) -> Unit,
    onImportSantri: (List<SantriImportDraft>) -> Unit,
    onEditSantri: (SantriRecord, nama: String, nis: String, kelas: String, catatan: String) -> Unit,
    onDeleteSantri: (SantriRecord) -> Unit,
    onOpenScannerForSantri: (SantriRecord) -> Unit,
    onStartSequentialScan: () -> Unit,
    onOpenGoogleSheetTab: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var editingRecord by remember { mutableStateOf<SantriRecord?>(null) }
    var deletingRecord by remember { mutableStateOf<SantriRecord?>(null) }

    when (uiState) {
        is UiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "Memuat daftar santri...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Gagal memuat data santri",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = uiState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
        }

        is UiState.Success -> {
            val allRecords = uiState.data
            val filteredRecords = remember(allRecords, searchQuery, activeFilter) {
                val q = searchQuery.trim().lowercase()
                allRecords.filter { item ->
                    val matchesFilter = when (activeFilter) {
                        SantriFilter.ALL -> true
                        SantriFilter.INCOMPLETE -> !item.complete
                        SantriFilter.HAS_QR -> item.hasQr
                        SantriFilter.HAS_NFC -> item.hasNfc
                        SantriFilter.COMPLETE -> item.complete
                    }
                    val matchesSearch = q.isEmpty() ||
                        item.nama.lowercase().contains(q) ||
                        item.nis.lowercase().contains(q) ||
                        item.kelas.lowercase().contains(q) ||
                        item.qrCode.lowercase().contains(q) ||
                        item.nfcUid.lowercase().contains(q)
                    matchesFilter && matchesSearch
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "summary_header") {
                    SantriSummaryCard(
                        records = allRecords,
                        isBusy = isBusy,
                        onOpenImport = { showImportDialog = true },
                        onOpenAdd = { showAddDialog = true },
                        onStartSequentialScan = onStartSequentialScan
                    )
                }

                item(key = "google_sheet_shortcut") {
                    Surface(
                        color = if (sheetConfig != null) StatusCompleteBg.copy(alpha = 0.65f)
                        else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenGoogleSheetTab() }
                            .testTag("google_sheet_shortcut_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Link,
                                contentDescription = null,
                                tint = if (sheetConfig != null) StatusCompleteFg else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (sheetConfig != null) {
                                        "Terhubung: ${sheetConfig.spreadsheetTitle} (${sheetConfig.sheetName})"
                                    } else {
                                        "Sudah punya daftar nama di Google Sheet?"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (sheetConfig != null) StatusCompleteFg else MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (sheetConfig != null) {
                                        "Ketuk untuk tarik nama terbaru atau kirim semua QR & NFC"
                                    } else {
                                        "Ketuk untuk hubungkan, tarik nama santri & isi QR/NFC langsung ke Sheet"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (sheetConfig != null) StatusCompleteFg.copy(alpha = 0.85f)
                                    else MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }

                if (allRecords.isEmpty()) {
                    item(key = "empty_state") {
                        EmptySantriStateCard(
                            onImportClick = { showImportDialog = true },
                            onAddClick = { showAddDialog = true }
                        )
                    }
                } else {
                    item(key = "search_and_filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = onSearchChange,
                                placeholder = { Text("Cari nama, NIS, kelas, QR, atau NFC...") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = stringResource(R.string.cd_search)
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { onSearchChange("") }) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = stringResource(R.string.cd_clear_search)
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("santri_search_input")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SantriFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = activeFilter == filter,
                                        onClick = { onFilterChange(filter) },
                                        label = { Text(filter.label) },
                                        modifier = Modifier.testTag("filter_chip_${filter.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }

                    if (filteredRecords.isEmpty()) {
                        item(key = "no_match") {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Tidak ada santri yang cocok dengan filter atau pencarian ini.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(20.dp)
                                )
                            }
                        }
                    } else {
                        items(filteredRecords, key = { it.id }) { santri ->
                            SantriListItemCard(
                                santri = santri,
                                onScanClick = { onOpenScannerForSantri(santri) },
                                onEditClick = { editingRecord = santri },
                                onDeleteClick = { deletingRecord = santri }
                            )
                        }
                    }

                    item(key = "bottom_spacer") {
                        Spacer(Modifier.height(72.dp))
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddOrEditSantriDialog(
            onDismiss = { showAddDialog = false },
            onSave = { nama, nis, kelas, catatan ->
                showAddDialog = false
                onAddSantri(nama, nis, kelas, catatan)
            }
        )
    }

    if (showImportDialog) {
        BulkImportSantriDialog(
            onDismiss = { showImportDialog = false },
            onImport = { drafts ->
                showImportDialog = false
                onImportSantri(drafts)
            }
        )
    }

    editingRecord?.let { target ->
        AddOrEditSantriDialog(
            initialRecord = target,
            onDismiss = { editingRecord = null },
            onSave = { nama, nis, kelas, catatan ->
                editingRecord = null
                onEditSantri(target, nama, nis, kelas, catatan)
            }
        )
    }

    deletingRecord?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingRecord = null },
            title = { Text("Hapus Data Santri?") },
            text = {
                Text(
                    "Data \"${target.nama}\" beserta hasil pindai QR dan NFC miliknya akan dihapus permanen."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deletingRecord = null
                        onDeleteSantri(target)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Hapus")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRecord = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun SantriSummaryCard(
    records: List<SantriRecord>,
    isBusy: Boolean,
    onOpenImport: () -> Unit,
    onOpenAdd: () -> Unit,
    onStartSequentialScan: () -> Unit
) {
    val total = records.size
    val qrCount = records.count { it.hasQr }
    val nfcCount = records.count { it.hasNfc }
    val completeCount = records.count { it.complete }
    val progress = if (total == 0) 0f else completeCount.toFloat() / total.toFloat()

    Card(
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.tertiary
                        )
                    )
                )
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Progres Pemindaian Kartu",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Text(
                        text = "$completeCount dari $total santri lengkap QR & NFC",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                    )
                }
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = MaterialTheme.colorScheme.secondaryContainer,
                trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SummaryStatChip(label = "Total", value = total.toString(), modifier = Modifier.weight(1f))
                SummaryStatChip(label = "QR", value = qrCount.toString(), modifier = Modifier.weight(1f))
                SummaryStatChip(label = "NFC", value = nfcCount.toString(), modifier = Modifier.weight(1f))
                SummaryStatChip(label = "Lengkap", value = completeCount.toString(), modifier = Modifier.weight(1f))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenImport,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("open_bulk_import_button")
                ) {
                    Icon(Icons.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Impor Daftar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                Button(
                    onClick = if (total > 0) onStartSequentialScan else onOpenAdd,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        contentColor = MaterialTheme.colorScheme.primary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("start_sequential_scan_button")
                ) {
                    Icon(
                        imageVector = if (total > 0) Icons.Filled.QrCodeScanner else Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (total > 0) "Mulai Pindai" else "Tambah 1",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
            )
        }
    }
}

@Composable
private fun EmptySantriStateCard(
    onImportClick: () -> Unit,
    onAddClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_santri_1796263016981),
                contentDescription = stringResource(R.string.cd_empty_santri),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .clip(RoundedCornerShape(18.dp))
            )
            Text(
                text = "Belum Ada Daftar Santri",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Tempel daftar nama santri Anda sekaligus atau impor dari file CSV, lalu mulai pindai QR dan chip NFC dari setiap kartu.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onImportClick,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("empty_import_button")
                ) {
                    Text("Impor Banyak")
                }
                OutlinedButton(
                    onClick = onAddClick,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("empty_add_button")
                ) {
                    Text("Tambah Manual")
                }
            }
        }
    }
}

@Composable
private fun SantriListItemCard(
    santri: SantriRecord,
    onScanClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val initial = santri.nama.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "S"
    val subtitle = listOfNotNull(
        santri.sheetRowNumber.takeIf { it >= 1L }?.let { "Sheet Baris $it" },
        santri.nis.takeIf { it.isNotBlank() }?.let { "NIS $it" },
        santri.kelas.takeIf { it.isNotBlank() }
    ).joinToString(" • ")

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onScanClick() }
            .testTag("santri_card_${santri.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (santri.complete) StatusCompleteBg
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (santri.complete) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = "Lengkap",
                            tint = StatusCompleteFg,
                            modifier = Modifier.size(24.dp)
                        )
                    } else {
                        Text(
                            text = initial,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = santri.nama,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onScanClick,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("scan_santri_btn_${santri.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.QrCodeScanner,
                        contentDescription = stringResource(R.string.cd_scan_card),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Pindai")
                }
            }

            // QR & NFC data badges
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CardDataPill(
                    icon = Icons.Filled.QrCode2,
                    label = if (santri.hasQr) santri.qrCode else "QR belum dipindai",
                    filled = santri.hasQr,
                    modifier = Modifier.weight(1f)
                )
                CardDataPill(
                    icon = Icons.Filled.Nfc,
                    label = if (santri.hasNfc) santri.nfcUid else "NFC belum ditempel",
                    filled = santri.hasNfc,
                    modifier = Modifier.weight(1f)
                )
            }

            AnimatedVisibility(visible = santri.nfcPayload.isNotBlank() || santri.catatan.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (santri.nfcPayload.isNotBlank()) {
                        Text(
                            text = "NDEF: ${santri.nfcPayload}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (santri.catatan.isNotBlank()) {
                        Text(
                            text = santri.catatan,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = stringResource(R.string.cd_edit_santri),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_santri),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CardDataPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    filled: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (filled) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val fg = if (filled) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                fontFamily = if (filled) JetBrainsMonoFamily else null,
                style = MaterialTheme.typography.bodySmall,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
