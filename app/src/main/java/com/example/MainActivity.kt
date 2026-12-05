package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.nfc.NfcAdapter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.TableView
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.TableView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.auth.signOutUser
import com.example.data.SantriRepository
import com.example.scanner.NfcCardReader
import com.example.scanner.NfcReadMode
import com.example.ui.SantriViewModel
import com.example.ui.UiState
import com.example.ui.UnassignedCardCapture
import com.example.ui.screens.AddOrEditSantriDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.SantriListScreen
import com.example.ui.screens.ScannerScreen
import com.example.ui.theme.KartuSantriTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    private val nfcCardReader = NfcCardReader()
    private var isActivityResumed = false
    private var nfcStateReceiverRegistered = false

    private val nfcStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == NfcAdapter.ACTION_ADAPTER_STATE_CHANGED) {
                if (isActivityResumed) {
                    nfcCardReader.enable(this@MainActivity)
                } else {
                    nfcCardReader.refreshStatus(this@MainActivity)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        nfcCardReader.handleIntent(intent)
        setContent {
            KartuSantriTheme {
                KartuSantriRoot(
                    nfcCardReader = nfcCardReader,
                    onChangeNfcReadMode = { mode -> nfcCardReader.setReadMode(this, mode) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        nfcCardReader.handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        if (!nfcStateReceiverRegistered) {
            try {
                ContextCompat.registerReceiver(
                    this,
                    nfcStateReceiver,
                    IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED
                )
                nfcStateReceiverRegistered = true
            } catch (_: Exception) {
            }
        }
    }

    override fun onStop() {
        if (nfcStateReceiverRegistered) {
            try {
                unregisterReceiver(nfcStateReceiver)
            } catch (_: Exception) {
            }
            nfcStateReceiverRegistered = false
        }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        nfcCardReader.enable(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && isActivityResumed) {
            nfcCardReader.enable(this)
        }
    }

    override fun onPause() {
        isActivityResumed = false
        nfcCardReader.disable(this)
        super.onPause()
    }
}

private enum class AppDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTagName: String
) {
    SANTRI(R.string.nav_santri, Icons.Filled.Groups, Icons.Outlined.Groups, "nav_tab_santri"),
    SCAN(R.string.nav_scan, Icons.Filled.QrCodeScanner, Icons.Outlined.QrCodeScanner, "nav_tab_scan"),
    EXPORT(R.string.nav_export, Icons.Filled.TableView, Icons.Outlined.TableView, "nav_tab_export")
}

@Composable
private fun KartuSantriRoot(
    nfcCardReader: NfcCardReader,
    onChangeNfcReadMode: (NfcReadMode) -> Unit
) {
    val context = LocalContext.current
    val auth = remember(context) {
        try {
            val ready = FirebaseApp.getApps(context).isNotEmpty() ||
                FirebaseApp.initializeApp(context) != null
            if (ready) Firebase.auth else null
        } catch (_: Exception) {
            null
        }
    }

    if (auth == null) {
        FirebaseConfigRequiredScreen()
        return
    }

    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedWorkspace(
                currentUserId = user.uid,
                userEmail = user.email.orEmpty(),
                nfcCardReader = nfcCardReader,
                onChangeNfcReadMode = onChangeNfcReadMode
            )
        }
    }
}

@Composable
private fun FirebaseConfigRequiredScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudOff,
                    contentDescription = "Konfigurasi Firebase belum tersedia",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(56.dp)
                )
                Text(
                    text = "Konfigurasi Firebase Belum Tersedia",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "APK ini dibangun tanpa file app/google-services.json sehingga login Google dan sinkronisasi cloud belum aktif.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Cara memperbaiki rilis GitHub:\n" +
                        "1. Salin isi file app/google-services.json dari editor AI Studio.\n" +
                        "2. Di GitHub repo, buka Settings -> Secrets and variables -> Actions.\n" +
                        "3. Tambahkan secret bernama GOOGLE_SERVICES_JSON dengan isi file tersebut.\n" +
                        "4. Jalankan ulang workflow Auto Release Android di tab Actions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedWorkspace(
    currentUserId: String,
    userEmail: String,
    nfcCardReader: NfcCardReader,
    onChangeNfcReadMode: (NfcReadMode) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: SantriViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                SantriViewModel(SantriRepository(db), currentUserId)
            }
        }
    )

    val santriState by viewModel.santriState.collectAsStateWithLifecycle()
    val sheetConfig by viewModel.sheetConfig.collectAsStateWithLifecycle()
    val sheetsAuthorized by viewModel.sheetsAuthorized.collectAsStateWithLifecycle()
    val pendingSpreadsheetMeta by viewModel.pendingSpreadsheetMeta.collectAsStateWithLifecycle()
    val isSyncingSheet by viewModel.isSyncingSheet.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val activeFilter by viewModel.activeFilter.collectAsStateWithLifecycle()
    val exportFilter by viewModel.exportFilter.collectAsStateWithLifecycle()
    val selectedSantriId by viewModel.selectedSantriId.collectAsStateWithLifecycle()
    val autoAdvanceEnabled by viewModel.autoAdvanceEnabled.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val pendingConflict by viewModel.pendingConflict.collectAsStateWithLifecycle()
    val unassignedCapture by viewModel.unassignedCapture.collectAsStateWithLifecycle()
    val nfcStatus by nfcCardReader.hardwareStatus.collectAsStateWithLifecycle()
    val nfcReadMode by nfcCardReader.readMode.collectAsStateWithLifecycle()
    val lastNfcScan by nfcCardReader.lastScan.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var activeTab by rememberSaveable { mutableStateOf(AppDestination.SANTRI) }
    var showQuickAddDialog by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }

    // Return to Santri tab when pressing Back on secondary tabs
    BackHandler(enabled = activeTab != AppDestination.SANTRI) {
        activeTab = AppDestination.SANTRI
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Listen to real NFC card taps globally while signed in
    LaunchedEffect(nfcCardReader, viewModel) {
        nfcCardReader.scans.collect { scan ->
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            viewModel.onNfcScanned(scan)
            if (activeTab != AppDestination.SCAN) {
                activeTab = AppDestination.SCAN
            }
        }
    }

    val allRecords = (santriState as? UiState.Success)?.data.orEmpty()
    val selectedSantri = remember(allRecords, selectedSantriId) {
        allRecords.firstOrNull { it.id == selectedSantriId }
    }
    val exportRecords = remember(allRecords, exportFilter) {
        viewModel.filterRecordsForExport(allRecords, exportFilter)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when (activeTab) {
                                AppDestination.SANTRI -> stringResource(R.string.app_name)
                                AppDestination.SCAN -> "Pindai QR & NFC"
                                AppDestination.EXPORT -> "Google Sheet & Excel"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { showSignOutConfirm = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = stringResource(R.string.cd_sign_out)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            },
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (activeTab == AppDestination.SANTRI) {
                    FloatingActionButton(
                        onClick = { showQuickAddDialog = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_add_santri")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(R.string.action_add_santri)
                        )
                    }
                }
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar {
                        AppDestination.entries.forEach { dest ->
                            val selected = activeTab == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTagName)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        AppDestination.entries.forEach { dest ->
                            val selected = activeTab == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = dest },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag(dest.testTagName)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                    ) {
                        when (activeTab) {
                            AppDestination.SANTRI -> {
                                SantriListScreen(
                                    uiState = santriState,
                                    sheetConfig = sheetConfig,
                                    searchQuery = searchQuery,
                                    activeFilter = activeFilter,
                                    isBusy = isBusy,
                                    onSearchChange = viewModel::updateSearchQuery,
                                    onFilterChange = viewModel::updateFilter,
                                    onAddSantri = { nama, nis, kelas, catatan ->
                                        viewModel.addSantri(nama, nis, kelas, catatan)
                                    },
                                    onImportSantri = viewModel::importSantriList,
                                    onEditSantri = { rec, nama, nis, kelas, catatan ->
                                        viewModel.updateSantriProfile(rec.id, nama, nis, kelas, catatan)
                                    },
                                    onDeleteSantri = viewModel::deleteSantri,
                                    onOpenScannerForSantri = { santri ->
                                        viewModel.selectSantriForScanning(santri.id)
                                        activeTab = AppDestination.SCAN
                                    },
                                    onStartSequentialScan = {
                                        viewModel.selectNextIncompleteSantri(afterSantriId = null)
                                        activeTab = AppDestination.SCAN
                                    },
                                    onOpenGoogleSheetTab = {
                                        activeTab = AppDestination.EXPORT
                                    }
                                )
                            }

                            AppDestination.SCAN -> {
                                ScannerScreen(
                                    records = allRecords,
                                    selectedSantri = selectedSantri,
                                    nfcStatus = nfcStatus,
                                    nfcReadMode = nfcReadMode,
                                    lastNfcScan = lastNfcScan,
                                    autoAdvanceEnabled = autoAdvanceEnabled,
                                    pendingConflict = pendingConflict,
                                    unassignedCapture = unassignedCapture,
                                    onChangeNfcReadMode = onChangeNfcReadMode,
                                    onSelectSantri = { viewModel.selectSantriForScanning(it.id) },
                                    onNextSantri = { viewModel.selectNextIncompleteSantri() },
                                    onToggleAutoAdvance = viewModel::toggleAutoAdvance,
                                    onQrDetected = viewModel::onQrScanned,
                                    onClearQr = viewModel::clearQrForSantri,
                                    onClearNfc = viewModel::clearNfcForSantri,
                                    onResolveConflictReassign = viewModel::resolveConflictByReassigning,
                                    onDismissConflict = viewModel::dismissConflict,
                                    onAssignCaptureToExisting = viewModel::assignCapturedCardToSantri,
                                    onCreateSantriWithCapture = { nama, nis, kelas, catatan, capture ->
                                        when (capture) {
                                            is UnassignedCardCapture.QrOnly -> viewModel.addSantri(
                                                nama = nama,
                                                nis = nis,
                                                kelas = kelas,
                                                catatan = catatan,
                                                qrCode = capture.qrCode,
                                                selectAfterCreate = true
                                            )

                                            is UnassignedCardCapture.NfcOnly -> viewModel.addSantri(
                                                nama = nama,
                                                nis = nis,
                                                kelas = kelas,
                                                catatan = catatan,
                                                nfcUid = capture.nfcResult.uidHex,
                                                nfcPayload = capture.nfcResult.payloadText,
                                                nfcTech = capture.nfcResult.techList,
                                                selectAfterCreate = true
                                            )
                                        }
                                    },
                                    onDismissUnassignedCapture = viewModel::dismissUnassignedCapture
                                )
                            }

                            AppDestination.EXPORT -> {
                                ExportScreen(
                                    allRecords = allRecords,
                                    filteredRecords = exportRecords,
                                    activeFilter = exportFilter,
                                    sheetConfig = sheetConfig,
                                    sheetsAuthorized = sheetsAuthorized,
                                    pendingSpreadsheetMeta = pendingSpreadsheetMeta,
                                    isSyncingSheet = isSyncingSheet,
                                    onTokenAcquired = viewModel::setSheetsAccessToken,
                                    onInspectSheet = viewModel::inspectGoogleSheet,
                                    onConnectAndPullTab = viewModel::connectAndPullFromSheet,
                                    onPullConnected = viewModel::pullFromConnectedSheet,
                                    onPushConnected = viewModel::pushAllToConnectedSheet,
                                    onToggleAutoSync = viewModel::toggleAutoSyncOnScan,
                                    onDisconnectSheet = viewModel::disconnectGoogleSheet,
                                    onClearPendingMeta = viewModel::clearPendingSpreadsheetMeta,
                                    onFilterChange = viewModel::updateExportFilter,
                                    onNotify = viewModel::notifyMessage
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQuickAddDialog) {
        AddOrEditSantriDialog(
            onDismiss = { showQuickAddDialog = false },
            onSave = { nama, nis, kelas, catatan ->
                showQuickAddDialog = false
                viewModel.addSantri(nama, nis, kelas, catatan)
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Keluar dari Akun?") },
            text = {
                Text(
                    if (userEmail.isNotBlank()) "Anda sedang masuk sebagai $userEmail. Data santri tetap aman tersimpan di cloud."
                    else "Data santri Anda tetap aman tersimpan di cloud."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutConfirm = false
                        signOutUser(credentialManager = credentialManager, scope = scope)
                    },
                    modifier = Modifier.testTag("confirm_sign_out_button")
                ) {
                    Text(stringResource(R.string.action_sign_out))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text("Batal")
                }
            }
        )
    }
}
