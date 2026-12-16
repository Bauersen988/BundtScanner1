package com.example.myapplication.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.CloudUpload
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
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.myapplication.R
import com.example.myapplication.sheets.CsvExporter
import com.example.myapplication.ui.screens.BundlesTab
import com.example.myapplication.ui.screens.ExportSheetsTab
import com.example.myapplication.ui.screens.ReviewAddressesTab
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BundtScannerApp(
    viewModel: BundleScannerViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showNewWeekDialog by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // Kamera-optagelse
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            viewModel.scanImages(listOf(uri))
        }
        pendingCameraUri = null
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempPhotoUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        }
    }

    // Vælg flere billeder fra galleriet
    val pickPhotosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 12)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.scanImages(uris)
        }
    }

    // Google Identity OAuth-samtykke
    val googleAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onGoogleConsentResult(
            resultCodeOk = result.resultCode == Activity.RESULT_OK,
            data = result.data
        )
    }

    LaunchedEffect(uiState.pendingConsentIntent) {
        val pending = uiState.pendingConsentIntent ?: return@LaunchedEffect
        viewModel.onConsentIntentLaunched()
        googleAuthLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbar()
    }

    fun launchCamera() {
        val hasCameraPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCameraPermission) {
            val uri = createTempPhotoUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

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
                    icon = { Icon(Icons.Default.CloudUpload, contentDescription = null) },
                    label = { Text("Google Sheets") }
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
                    onTakePhotoClick = ::launchCamera,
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
                    spreadsheetUrlOrId = uiState.spreadsheetUrlOrId,
                    defaultNewspaperName = uiState.defaultNewspaperName,
                    isExporting = uiState.isExporting,
                    lastExportResult = uiState.lastExportResult,
                    onSpreadsheetUrlChange = viewModel::updateSpreadsheetUrlOrId,
                    onCustomTabNameChange = viewModel::updateCustomTabName,
                    onDefaultNewspaperNameChange = viewModel::updateDefaultNewspaperName,
                    onExportToGoogleSheets = viewModel::beginGoogleSheetsExport,
                    onShareCsv = {
                        val shareIntent = CsvExporter.createShareIntent(
                            context = context,
                            tabName = uiState.session.suggestedTabName(),
                            rows = uiState.session.toSpreadsheetRows()
                        )
                        context.startActivity(
                            android.content.Intent.createChooser(shareIntent, "Del leveringsliste som CSV")
                        )
                    }
                )
            }
        }
    }

    if (showNewWeekDialog) {
        AlertDialog(
            onDismissRequest = { showNewWeekDialog = false },
            title = { Text("Start ny uge?") },
            text = {
                Text("Dette rydder alle scannede bundter og nulstiller leveringskolonnerne til dine standardindstillinger. Dit gemte Google Sheet-link bevares.")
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

private fun createTempPhotoUri(context: Context): Uri {
    val dir = File(context.cacheDir, "captured_bundles").apply { mkdirs() }
    val photoFile = File(dir, "bundle_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        photoFile
    )
}
