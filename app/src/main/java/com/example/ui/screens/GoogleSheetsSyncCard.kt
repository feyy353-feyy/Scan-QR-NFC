package com.example.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.SheetConfig
import com.example.sheets.GoogleSheetsApiClient
import com.example.sheets.GoogleSheetsAuthManager
import com.example.sheets.SheetsAuthOutcome
import com.example.sheets.SpreadsheetMetadata
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.StatusCompleteBg
import com.example.ui.theme.StatusCompleteFg
import kotlinx.coroutines.launch

private enum class PendingSheetAction {
    INSPECT,
    PULL_CONNECTED,
    PUSH_CONNECTED
}

@Composable
fun GoogleSheetsSyncCard(
    sheetConfig: SheetConfig?,
    sheetsAuthorized: Boolean,
    pendingMeta: SpreadsheetMetadata?,
    isSyncing: Boolean,
    onTokenAcquired: (String) -> Unit,
    onInspectSheet: (rawUrlOrId: String, tokenOverride: String?) -> Unit,
    onConnectAndPullTab: (spreadsheetId: String, title: String, sheetName: String, tokenOverride: String?) -> Unit,
    onPullConnected: (tokenOverride: String?) -> Unit,
    onPushConnected: (tokenOverride: String?) -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onDisconnect: () -> Unit,
    onClearPendingMeta: () -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sheetUrlInput by rememberSaveable { mutableStateOf(sheetConfig?.spreadsheetId.orEmpty()) }
    var selectedTabName by remember(pendingMeta) {
        mutableStateOf(pendingMeta?.sheetNames?.firstOrNull().orEmpty())
    }
    var pendingAction by remember { mutableStateOf<PendingSheetAction?>(null) }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val action = pendingAction
        pendingAction = null
        if (result.resultCode == Activity.RESULT_OK) {
            when (val outcome = GoogleSheetsAuthManager.extractTokenFromConsentResult(context, result.data)) {
                is SheetsAuthOutcome.Authorized -> {
                    onTokenAcquired(outcome.accessToken)
                    when (action) {
                        PendingSheetAction.INSPECT -> onInspectSheet(sheetUrlInput, outcome.accessToken)
                        PendingSheetAction.PULL_CONNECTED -> onPullConnected(outcome.accessToken)
                        PendingSheetAction.PUSH_CONNECTED -> onPushConnected(outcome.accessToken)
                        null -> onNotify("Izin Google Sheets berhasil diaktifkan.")
                    }
                }

                is SheetsAuthOutcome.Failed -> onNotify(outcome.message)
                is SheetsAuthOutcome.NeedsConsent -> onNotify("Persetujuan Google Sheets belum selesai.")
            }
        } else {
            onNotify("Izin Google Sheets dibatalkan.")
        }
    }

    fun runWithSheetsAuth(action: PendingSheetAction, onAuthorized: (String) -> Unit) {
        scope.launch {
            when (val outcome = GoogleSheetsAuthManager.requestSheetsAccess(context)) {
                is SheetsAuthOutcome.Authorized -> {
                    onTokenAcquired(outcome.accessToken)
                    onAuthorized(outcome.accessToken)
                }

                is SheetsAuthOutcome.NeedsConsent -> {
                    pendingAction = action
                    consentLauncher.launch(IntentSenderRequest.Builder(outcome.intentSender).build())
                }

                is SheetsAuthOutcome.Failed -> {
                    onNotify(outcome.message)
                }
            }
        }
    }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Link,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            text = "Sinkron Langsung Google Sheets",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tarik nama santri & tulis balik QR/NFC ke barisnya",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isSyncing) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                }
            }

            if (sheetConfig != null && pendingMeta == null) {
                // Connected State
                Surface(
                    color = StatusCompleteBg.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = StatusCompleteFg,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "${sheetConfig.spreadsheetTitle} • Tab: ${sheetConfig.sheetName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = StatusCompleteFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val colInfo = buildString {
                            append("Nama: Kol ${GoogleSheetsApiClient.columnIndexToLetter(sheetConfig.nameColIndex.toInt())}")
                            append(" • QR: Kol ${GoogleSheetsApiClient.columnIndexToLetter(sheetConfig.qrColIndex.toInt())}")
                            append(" • NFC: Kol ${GoogleSheetsApiClient.columnIndexToLetter(sheetConfig.nfcUidColIndex.toInt())}")
                        }
                        Text(
                            text = colInfo,
                            fontFamily = JetBrainsMonoFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusCompleteFg
                        )
                    }
                }

                if (!sheetsAuthorized) {
                    OutlinedButton(
                        onClick = {
                            runWithSheetsAuth(PendingSheetAction.PUSH_CONNECTED) { token ->
                                onNotify("Izin Google Sheets aktif. Siap sinkron otomatis saat pindai.")
                                onTokenAcquired(token)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("reauthorize_sheets_button")
                    ) {
                        Text("Aktifkan Sesi Izin Google Sheets")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Otomatis isi ke Google Sheet saat pindai",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Setiap pindai QR/NFC langsung ditulis ke baris santri",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = sheetConfig.autoSyncOnScan,
                        onCheckedChange = onToggleAutoSync,
                        modifier = Modifier.testTag("sheet_auto_sync_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            runWithSheetsAuth(PendingSheetAction.PULL_CONNECTED) { token ->
                                onPullConnected(token)
                            }
                        },
                        enabled = !isSyncing,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("pull_from_sheet_button")
                    ) {
                        Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Tarik Nama", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    Button(
                        onClick = {
                            runWithSheetsAuth(PendingSheetAction.PUSH_CONNECTED) { token ->
                                onPushConnected(token)
                            }
                        },
                        enabled = !isSyncing,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("push_to_sheet_button")
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Kirim QR & NFC", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDisconnect,
                        modifier = Modifier.testTag("disconnect_sheet_button")
                    ) {
                        Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Ganti / Putuskan Sheet")
                    }
                }
            } else {
                // Connect New Google Sheet Flow
                OutlinedTextField(
                    value = sheetUrlInput,
                    onValueChange = { sheetUrlInput = it },
                    label = { Text("Link atau ID Google Sheet") },
                    placeholder = { Text("https://docs.google.com/spreadsheets/d/...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("google_sheet_url_input")
                )

                Button(
                    onClick = {
                        if (GoogleSheetsApiClient.extractSpreadsheetId(sheetUrlInput) == null) {
                            onNotify("Tempel link Google Sheet yang valid terlebih dahulu.")
                        } else {
                            runWithSheetsAuth(PendingSheetAction.INSPECT) { token ->
                                onInspectSheet(sheetUrlInput, token)
                            }
                        }
                    },
                    enabled = !isSyncing && sheetUrlInput.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("connect_google_sheet_button")
                ) {
                    Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Hubungkan & Buka Daftar Tab", fontWeight = FontWeight.Bold)
                }

                if (pendingMeta != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "File ditemukan: ${pendingMeta.title}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Pilih tab yang berisi daftar nama santri:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pendingMeta.sheetNames.forEach { tab ->
                                    FilterChip(
                                        selected = selectedTabName == tab,
                                        onClick = { selectedTabName = tab },
                                        label = { Text(tab) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextButton(onClick = onClearPendingMeta) {
                                    Text("Batal")
                                }
                                Button(
                                    onClick = {
                                        val tab = selectedTabName.ifBlank { pendingMeta.sheetNames.first() }
                                        onConnectAndPullTab(
                                            pendingMeta.spreadsheetId,
                                            pendingMeta.title,
                                            tab,
                                            null
                                        )
                                    },
                                    enabled = !isSyncing && selectedTabName.isNotBlank(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("confirm_pull_sheet_tab_button")
                                ) {
                                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Tarik Nama Santri")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
