package com.example.myapplication.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.R
import com.example.myapplication.model.DeliveryColumn
import com.example.myapplication.model.DeliveryColumnKind
import com.example.myapplication.sheets.CsvExporter
import com.example.myapplication.ui.screens.BundleVerificationBottomSheet
import com.example.myapplication.ui.screens.BundlesTab
import com.example.myapplication.ui.screens.CameraScannerScreen
import com.example.myapplication.ui.screens.ExportSheetsTab
import com.example.myapplication.ui.screens.ReviewAddressesTab
import com.example.myapplication.ui.screens.StartScanningMetadataDialog
import kotlinx.coroutines.launch

private data class PendingSessionLaunch(
    val routeNumber: String,
    val postalCode: String,
    val totalBundles: Int,
    val newspaperNames: List<String>,
    val includeAds: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BundtScannerApp(
    viewModel: BundleScannerViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showNewWeekDialog by remember { mutableStateOf(false) }
    var showStartScanDialog by remember { mutableStateOf(false) }
    var pendingSessionStart by remember { mutableStateOf<PendingSessionLaunch?>(null) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingSessionStart
        pendingSessionStart = null
        if (granted && pending != null) {
            viewModel.startGuidedScanSession(
                routeNumber = pending.routeNumber,
                postalCode = pending.postalCode,
                totalBundles = pending.totalBundles,
                newspaperNames = pending.newspaperNames,
                includeAdsColumn = pending.includeAds
            )
        } else if (!granted) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Kameratilladelse er nødvendig for at scanne bundter.")
            }
        }
    }

    // Vælg flere billeder fra galleriet (Android Photo Picker — kræver ingen lagringstilladelse)
    val pickPhotosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 12)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.scanImages(uris)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    fun startCameraWithMetadata(
        routeNumber: String,
        postalCode: String,
        totalBundles: Int,
        newspaperNames: List<String>,
        includeAds: Boolean
    ) {
        val hasCameraPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCameraPermission) {
            viewModel.startGuidedScanSession(
                routeNumber = routeNumber,
                postalCode = postalCode,
                totalBundles = totalBundles,
                newspaperNames = newspaperNames,
                includeAdsColumn = includeAds
            )
        } else {
            pendingSessionStart = PendingSessionLaunch(
                routeNumber = routeNumber,
                postalCode = postalCode,
                totalBundles = totalBundles,
                newspaperNames = newspaperNames,
                includeAds = includeAds
            )
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val activeScan = uiState.activeScanSession
    if (activeScan != null) {
        // Full-screen focused CameraX capture with crop overlay & verification bottom sheet
        Box(modifier = Modifier.fillMaxSize()) {
            CameraScannerScreen(
                activeSession = activeScan,
                isProcessingOcr = uiState.isScanning,
                processingMessage = uiState.scanProgressText,
                onCapturedBitmap = viewModel::captureCroppedPhotoForCurrentBundle,
                onCaptureError = { errorMsg ->
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(errorMsg)
                    }
                },
                onNextBundleClick = viewModel::openCurrentBundleVerification,
                onCancelSession = viewModel::cancelGuidedScanSession
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 86.dp, start = 16.dp, end = 16.dp)
            )

            if (activeScan.isShowingVerification) {
                BundleVerificationBottomSheet(
                    activeSession = activeScan,
                    columns = uiState.session.columns,
                    onUpdatePendingRow = viewModel::updatePendingRow,
                    onTogglePendingDelivery = viewModel::togglePendingRowDelivery,
                    onDeletePendingRow = viewModel::deletePendingRow,
                    onAddPendingRow = viewModel::addPendingManualRow,
                    onInsertPendingRowAt = viewModel::insertPendingManualRowAt,
                    onDismissToTakeMorePhotos = viewModel::dismissCurrentBundleVerification,
                    onConfirmBundle = {
                        val sessionFinished = viewModel.confirmCurrentBundleAndAdvance()
                        if (sessionFinished) {
                            selectedTab = 2
                        }
                    }
                )
            }
        }
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_app_logo),
                                contentDescription = "BundtScanner logo",
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Text(
                                text = "BundtScanner",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = MaterialTheme.colorScheme.onPrimary,
                        actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    actions = {
                        if (uiState.session.bundles.isNotEmpty()) {
                            IconButton(onClick = { showNewWeekDialog = true }) {
                                Icon(
                                    Icons.Default.RestartAlt,
                                    contentDescription = "Start ny uge"
                                )
                            }
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                        label = { Text("Bundter (${uiState.session.bundles.size})") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null) },
                        label = { Text("Adresser (${uiState.session.combinedRows.size})") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                        label = { Text("Eksport") }
                    )
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                when (selectedTab) {
                    0 -> BundlesTab(
                        session = uiState.session,
                        isScanning = uiState.isScanning,
                        scanProgressText = uiState.scanProgressText,
                        onTakePhotoClick = { showStartScanDialog = true },
                        onPickPhotosClick = {
                            pickPhotosLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onUpdateBundleMetadata = viewModel::updateBundleMetadata,
                        onDeleteBundle = viewModel::deleteBundle,
                        onGoToReview = { selectedTab = 1 }
                    )

                    1 -> ReviewAddressesTab(
                        session = uiState.session,
                        onToggleDelivery = viewModel::toggleDelivery,
                        onUpdateRow = viewModel::updateRow,
                        onAddManualRow = viewModel::addManualRow,
                        onDeleteRow = viewModel::deleteRow,
                        onMoveRow = viewModel::moveRow,
                        onAddColumn = viewModel::addDeliveryColumn,
                        onRenameColumn = viewModel::renameDeliveryColumn,
                        onRemoveColumn = viewModel::removeDeliveryColumn,
                        onMoveColumn = viewModel::moveDeliveryColumn,
                        onSetAllForColumn = viewModel::setAllForColumn
                    )

                    2 -> ExportSheetsTab(
                        session = uiState.session,
                        defaultNewspaperName = uiState.defaultNewspaperName,
                        onCustomTabNameChange = viewModel::updateCustomTabName,
                        onDefaultNewspaperNameChange = viewModel::updateDefaultNewspaperName,
                        onShareCsv = {
                            val shareIntent = CsvExporter.createShareIntent(
                                context = context,
                                tabName = uiState.session.suggestedTabName(),
                                rows = uiState.session.toMultistopCsvRows(),
                                delimiter = ';'
                            )
                            context.startActivity(
                                android.content.Intent.createChooser(shareIntent, "Del leveringsliste som CSV")
                            )
                        },
                        onCsvCopied = { confirmationMsg ->
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(confirmationMsg)
                            }
                        }
                    )
                }
            }
        }
    }

    if (showStartScanDialog) {
        val existingNewspapers = uiState.session.columns
            .filter { it.kind != DeliveryColumnKind.ADS }
            .map { it.name }
            .filter { it != DeliveryColumn.DEFAULT_NEWSPAPER_NAME }
            .ifEmpty {
                uiState.defaultNewspaperName
                    .takeIf { it.isNotBlank() }
                    ?.let(::listOf)
                    ?: listOf("")
            }
        val existingHasAds = uiState.session.columns.any { it.kind == DeliveryColumnKind.ADS }

        StartScanningMetadataDialog(
            initialRouteNumber = uiState.session.primaryRouteNumber,
            initialPostalCode = uiState.session.primaryPostalCode,
            initialTotalBundles = uiState.session.expectedTotalBundles,
            initialNewspaperNames = existingNewspapers,
            initialIncludeAds = existingHasAds,
            onDismiss = { showStartScanDialog = false },
            onConfirm = { route, postalCode, totalBundles, newspaperNames, includeAds ->
                showStartScanDialog = false
                startCameraWithMetadata(route, postalCode, totalBundles, newspaperNames, includeAds)
            }
        )
    }

    if (showNewWeekDialog) {
        AlertDialog(
            onDismissRequest = { showNewWeekDialog = false },
            title = { Text("Start ny uge?") },
            text = {
                Text("Dette rydder alle scannede bundter og nulstiller leveringskolonnerne til dine standardindstillinger.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.startNewWeek()
                        showNewWeekDialog = false
                        selectedTab = 0
                    }
                ) {
                    Text("Ryd og start forfra")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showNewWeekDialog = false }) {
                    Text("Annuller")
                }
            }
        )
    }

    uiState.errorMessage?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text("Besked") },
            text = { Text(error) },
            confirmButton = {
                Button(onClick = viewModel::clearError) {
                    Text("OK")
                }
            }
        )
    }
}
