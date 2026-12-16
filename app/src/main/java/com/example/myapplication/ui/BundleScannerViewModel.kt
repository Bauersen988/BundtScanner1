package com.example.myapplication.ui

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.AppPreferencesRepository
import com.example.myapplication.data.DanishPostalCodes
import com.example.myapplication.model.DeliveryColumn
import com.example.myapplication.model.DeliveryColumnKind
import com.example.myapplication.model.DeliveryRow
import com.example.myapplication.model.DeliverySession
import com.example.myapplication.model.ScannedBundle
import com.example.myapplication.ocr.MlKitBundleScanner
import com.example.myapplication.sheets.GoogleSheetsClient
import com.example.myapplication.sheets.SheetsAuthResult
import com.example.myapplication.sheets.SheetsExportResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BundleScannerUiState(
    val session: DeliverySession = DeliverySession(),
    val spreadsheetUrlOrId: String = "",
    val defaultNewspaperName: String = DeliveryColumn.DEFAULT_NEWSPAPER_NAME,
    val isScanning: Boolean = false,
    val scanProgressText: String = "",
    val isExporting: Boolean = false,
    val pendingConsentIntent: PendingIntent? = null,
    val lastExportResult: SheetsExportResult? = null,
    val snackbarMessage: String? = null,
    val errorMessage: String? = null
)

class BundleScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AppPreferencesRepository(application)
    private val scanner = MlKitBundleScanner(application)
    private val sheetsClient = GoogleSheetsClient(application)

    private val _uiState = MutableStateFlow(
        BundleScannerUiState(
            session = repo.loadSession(),
            spreadsheetUrlOrId = repo.loadSpreadsheetUrlOrId(),
            defaultNewspaperName = repo.loadDefaultNewspaperName()
        )
    )
    val uiState: StateFlow<BundleScannerUiState> = _uiState.asStateFlow()

    private fun updateSession(transform: (DeliverySession) -> DeliverySession) {
        _uiState.update { state ->
            val updated = transform(state.session)
            repo.saveSession(updated)
            state.copy(session = updated)
        }
    }

    fun scanImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanning = true,
                    scanProgressText = "Scanner 1 af ${uris.size}...",
                    errorMessage = null
                )
            }
            val columns = _uiState.value.session.columns
            val newlyScanned = mutableListOf<ScannedBundle>()
            var failures = 0

            uris.forEachIndexed { index, uri ->
                _uiState.update {
                    it.copy(scanProgressText = "Scanner bundtoverligger ${index + 1} af ${uris.size}...")
                }
                runCatching {
                    scanner.scanBundleImage(uri, columns)
                }.onSuccess { bundle ->
                    newlyScanned += bundle
                }.onFailure {
                    failures++
                }
            }

            if (newlyScanned.isNotEmpty()) {
                val allDetectedCols = newlyScanned
                    .flatMap { it.detectedColumns }
                    .distinctBy { it.id }

                updateSession { session ->
                    // Merge detected symbol columns into the session while preserving user-defined names
                    val mergedColumns = if (allDetectedCols.isNotEmpty()) {
                        val existingById = session.columns.associateBy { it.id }
                        if (session.bundles.isEmpty()) {
                            // Fresh scan: start with the exact columns detected on the label
                            // (keeping any names the user already customized before scanning)
                            val fromScan = allDetectedCols.map { detected ->
                                existingById[detected.id]?.copy(markerSymbol = detected.markerSymbol)
                                    ?: detected
                            }
                            val extraUserAdded = session.columns.filter { col ->
                                fromScan.none { it.id == col.id } &&
                                    col.id != DeliveryColumn.DEFAULT_NEWSPAPER_ID &&
                                    col.id != DeliveryColumn.DEFAULT_ADS_ID
                            }
                            fromScan + extraUserAdded
                        } else {
                            // Subsequent bundle in same week: keep existing columns and add any newly seen columns
                            val existingIds = session.columns.map { it.id }.toSet()
                            val newCols = allDetectedCols.filter { it.id !in existingIds }
                            session.columns + newCols
                        }
                    } else {
                        session.columns
                    }

                    session.copy(
                        columns = mergedColumns,
                        bundles = session.bundles + newlyScanned
                    )
                }
                val totalRows = newlyScanned.sumOf { it.rows.size }
                val colCount = _uiState.value.session.columns.size
                val message = buildString {
                    append("Tilføjede ${newlyScanned.size} bundt(er) med $totalRows adresse(r) ($colCount kolonne(r) fundet).")
                    if (failures > 0) append(" ($failures foto(s) kunne ikke læses.)")
                }
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        scanProgressText = "",
                        snackbarMessage = message
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        scanProgressText = "",
                        errorMessage = "Kunne ikke læse tekst fra de valgte billeder. Prøv et skarpere og godt belyst foto af bundtoverliggeren."
                    )
                }
            }
        }
    }

    fun updateBundleMetadata(
        bundleId: String,
        routeNumber: String,
        bundleNumber: Int,
        totalBundles: Int,
        postalCode: String,
        city: String
    ) {
        val trimmedPost = postalCode.trim()
        val resolvedCity = city.trim().ifBlank {
            DanishPostalCodes.cityForPostalCode(trimmedPost).orEmpty()
        }
        updateSession { session ->
            val updatedBundles = session.bundles.map { bundle ->
                if (bundle.id != bundleId) {
                    bundle
                } else {
                    val updatedRows = bundle.rows.map { row ->
                        row.copy(
                            postalCode = trimmedPost.ifBlank { row.postalCode },
                            city = resolvedCity.ifBlank { row.city }
                        )
                    }
                    bundle.copy(
                        routeNumber = routeNumber.trim(),
                        bundleNumber = bundleNumber.coerceAtLeast(0),
                        totalBundles = totalBundles.coerceAtLeast(0),
                        postalCode = trimmedPost,
                        city = resolvedCity,
                        rows = updatedRows
                    )
                }
            }
            session.copy(bundles = updatedBundles)
        }
    }

    fun deleteBundle(bundleId: String) {
        updateSession { session ->
            session.copy(bundles = session.bundles.filterNot { it.id == bundleId })
        }
    }

    fun toggleDelivery(bundleId: String, rowId: String, columnId: String) {
        updateSession { session ->
            val updatedBundles = session.bundles.map { bundle ->
                if (bundle.id != bundleId) bundle
                else bundle.copy(
                    rows = bundle.rows.map { row ->
                        if (row.id != rowId) row
                        else {
                            val current = row.deliveries[columnId] == true
                            row.copy(deliveries = row.deliveries + (columnId to !current))
                        }
                    }
                )
            }
            session.copy(bundles = updatedBundles)
        }
    }

    fun setAllForColumn(columnId: String, value: Boolean) {
        updateSession { session ->
            val updatedBundles = session.bundles.map { bundle ->
                bundle.copy(
                    rows = bundle.rows.map { row ->
                        row.copy(deliveries = row.deliveries + (columnId to value))
                    }
                )
            }
            session.copy(bundles = updatedBundles)
        }
    }

    fun updateRow(bundleId: String, updatedRow: DeliveryRow) {
        updateSession { session ->
            val updatedBundles = session.bundles.map { bundle ->
                if (bundle.id != bundleId) bundle
                else bundle.copy(
                    rows = bundle.rows.map { row ->
                        if (row.id == updatedRow.id) updatedRow else row
                    }
                )
            }
            session.copy(bundles = updatedBundles)
        }
    }

    fun addManualRow(bundleId: String, street: String, houseNumber: String, note: String) {
        updateSession { session ->
            val targetBundle = session.bundles.firstOrNull { it.id == bundleId }
            val defaultDeliveries = session.columns.associate { col ->
                col.id to (col.kind == DeliveryColumnKind.NEWSPAPER)
            }
            val newRow = DeliveryRow(
                streetName = street.trim(),
                houseNumber = houseNumber.trim(),
                postalCode = targetBundle?.postalCode.orEmpty(),
                city = targetBundle?.city.orEmpty(),
                deliveries = defaultDeliveries,
                note = note.trim()
            )
            if (targetBundle != null) {
                session.copy(
                    bundles = session.bundles.map { b ->
                        if (b.id == bundleId) b.copy(rows = b.rows + newRow) else b
                    }
                )
            } else {
                val manualBundle = ScannedBundle(
                    bundleNumber = 1,
                    totalBundles = 1,
                    rows = listOf(newRow)
                )
                session.copy(bundles = session.bundles + manualBundle)
            }
        }
    }

    fun deleteRow(bundleId: String, rowId: String) {
        updateSession { session ->
            val updatedBundles = session.bundles.map { bundle ->
                if (bundle.id != bundleId) bundle
                else bundle.copy(rows = bundle.rows.filterNot { it.id == rowId })
            }
            session.copy(bundles = updatedBundles)
        }
    }

    fun moveRow(bundleId: String, rowId: String, moveUp: Boolean) {
        updateSession { session ->
            val updatedBundles = session.bundles.map { bundle ->
                if (bundle.id != bundleId) bundle
                else {
                    val list = bundle.rows.toMutableList()
                    val idx = list.indexOfFirst { it.id == rowId }
                    val target = if (moveUp) idx - 1 else idx + 1
                    if (idx >= 0 && target in list.indices) {
                        val item = list.removeAt(idx)
                        list.add(target, item)
                    }
                    bundle.copy(rows = list)
                }
            }
            session.copy(bundles = updatedBundles)
        }
    }

    // --- Variable weekly columns (Column D, E, F...) ---

    fun addDeliveryColumn(name: String, kind: DeliveryColumnKind = DeliveryColumnKind.CUSTOM) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val newCol = DeliveryColumn(name = trimmed, kind = kind)
        updateSession { session ->
            session.copy(columns = session.columns + newCol)
        }
    }

    fun renameDeliveryColumn(columnId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        updateSession { session ->
            session.copy(
                columns = session.columns.map { col ->
                    if (col.id == columnId) col.copy(name = trimmed) else col
                }
            )
        }
    }

    fun removeDeliveryColumn(columnId: String) {
        updateSession { session ->
            if (session.columns.size <= 1) return@updateSession session
            session.copy(columns = session.columns.filterNot { it.id == columnId })
        }
    }

    fun moveDeliveryColumn(columnId: String, moveLeft: Boolean) {
        updateSession { session ->
            val list = session.columns.toMutableList()
            val idx = list.indexOfFirst { it.id == columnId }
            val target = if (moveLeft) idx - 1 else idx + 1
            if (idx >= 0 && target in list.indices) {
                val item = list.removeAt(idx)
                list.add(target, item)
            }
            session.copy(columns = list)
        }
    }

    // --- Settings & Export ---

    fun updateCustomTabName(tabName: String) {
        updateSession { it.copy(customTabName = tabName) }
    }

    fun updateSpreadsheetUrlOrId(value: String) {
        repo.saveSpreadsheetUrlOrId(value)
        _uiState.update { it.copy(spreadsheetUrlOrId = value) }
    }

    fun updateDefaultNewspaperName(name: String) {
        val trimmed = name.trim()
        repo.saveDefaultNewspaperName(trimmed)
        _uiState.update { it.copy(defaultNewspaperName = trimmed) }
        val displayName = trimmed.ifBlank { DeliveryColumn.DEFAULT_NEWSPAPER_NAME }
        updateSession { session ->
            session.copy(
                columns = session.columns.map { col ->
                    if (col.id == DeliveryColumn.DEFAULT_NEWSPAPER_ID) col.copy(name = displayName) else col
                }
            )
        }
    }

    fun startNewWeek() {
        val defaultNewspaper = _uiState.value.defaultNewspaperName
        updateSession {
            DeliverySession(columns = DeliveryColumn.defaults(defaultNewspaper))
        }
        _uiState.update {
            it.copy(
                lastExportResult = null,
                snackbarMessage = "Startede en ny ugeliste."
            )
        }
    }

    fun beginGoogleSheetsExport() {
        val state = _uiState.value
        if (state.session.combinedRows.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Scan mindst én bundtoverligger før eksport.") }
            return
        }
        if (GoogleSheetsClient.extractSpreadsheetId(state.spreadsheetUrlOrId) == null) {
            _uiState.update {
                it.copy(
                    errorMessage = "Indsæt først linket til dit Google Sheet eller regneark-ID under fanen Google Sheets."
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, errorMessage = null, lastExportResult = null) }
            when (val auth = sheetsClient.requestAuthorization()) {
                is SheetsAuthResult.Authorized -> {
                    performExportWithToken(auth.accessToken)
                }
                is SheetsAuthResult.NeedsConsent -> {
                    _uiState.update {
                        it.copy(
                            isExporting = false,
                            pendingConsentIntent = auth.pendingIntent
                        )
                    }
                }
                is SheetsAuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isExporting = false,
                            errorMessage = auth.message
                        )
                    }
                }
            }
        }
    }

    fun onConsentIntentLaunched() {
        _uiState.update { it.copy(pendingConsentIntent = null) }
    }

    fun onGoogleConsentResult(resultCodeOk: Boolean, data: Intent?) {
        if (!resultCodeOk) {
            _uiState.update { it.copy(snackbarMessage = "Google-login blev annulleret.") }
            return
        }
        when (val auth = sheetsClient.parseAuthorizationIntent(data)) {
            is SheetsAuthResult.Authorized -> {
                viewModelScope.launch {
                    _uiState.update { it.copy(isExporting = true, errorMessage = null) }
                    performExportWithToken(auth.accessToken)
                }
            }
            is SheetsAuthResult.Error -> {
                _uiState.update { it.copy(errorMessage = auth.message) }
            }
            is SheetsAuthResult.NeedsConsent -> {
                _uiState.update { it.copy(pendingConsentIntent = auth.pendingIntent) }
            }
        }
    }

    private suspend fun performExportWithToken(accessToken: String) {
        val state = _uiState.value
        val tabName = state.session.suggestedTabName()
        val rows = state.session.toSpreadsheetRows()
        runCatching {
            sheetsClient.exportToNewTab(
                accessToken = accessToken,
                spreadsheetIdOrUrl = state.spreadsheetUrlOrId,
                requestedTabName = tabName,
                rows = rows
            )
        }.onSuccess { result ->
            _uiState.update {
                it.copy(
                    isExporting = false,
                    lastExportResult = result,
                    snackbarMessage = "Oprettede fanen \"${result.tabName}\" med ${result.rowCount} adresser!"
                )
            }
        }.onFailure { error ->
            _uiState.update {
                it.copy(
                    isExporting = false,
                    errorMessage = error.message ?: "Eksport til Google Sheets mislykkedes."
                )
            }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
