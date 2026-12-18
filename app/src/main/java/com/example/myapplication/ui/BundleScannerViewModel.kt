package com.example.myapplication.ui

import android.app.Application
import android.graphics.Bitmap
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
import com.example.myapplication.ocr.NormalizedCropRect
import com.example.myapplication.ocr.ScanMetadataOverride
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Holds temporary state for an active guided multi-bundle camera scanning session.
 * [routeNumber] is strictly internal metadata for organizing/tagging bundles and is
 * never written into CSV exports.
 */
data class ActiveScanSession(
    val routeNumber: String,
    val postalCode: String,
    val city: String,
    val totalBundles: Int,
    val currentBundleNumber: Int = 1,
    val pendingRows: List<DeliveryRow> = emptyList(),
    val pendingDetectedColumns: List<DeliveryColumn> = emptyList(),
    val pendingRawOcrBlocks: List<String> = emptyList(),
    val photosCapturedForCurrentBundle: Int = 0,
    val lastPhotoExtractedCount: Int? = null,
    val isShowingVerification: Boolean = false
)

data class BundleScannerUiState(
    val session: DeliverySession = DeliverySession(),
    val activeScanSession: ActiveScanSession? = null,
    val defaultNewspaperName: String = "",
    val isScanning: Boolean = false,
    val scanProgressText: String = "",
    val snackbarMessage: String? = null,
    val errorMessage: String? = null
)

class BundleScannerViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AppPreferencesRepository(application)
    private val scanner = MlKitBundleScanner(application)

    private val _uiState = MutableStateFlow(
        BundleScannerUiState(
            session = repo.loadSession(),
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

    // --- Guided Multi-Bundle Camera Scanning Workflow ---

    fun startGuidedScanSession(
        routeNumber: String,
        postalCode: String,
        totalBundles: Int,
        newspaperNames: List<String>,
        includeAdsColumn: Boolean = true
    ) {
        val cleanRoute = routeNumber.trim()
        val cleanPost = postalCode.trim()
        val resolvedCity = DanishPostalCodes.cityForPostalCode(cleanPost).orEmpty()
        val safeTotal = totalBundles.coerceAtLeast(1)

        // Build exact weekly columns from the user's manually entered newspapers + optional Reklamesæt (R)
        val cleanedNewspapers = newspaperNames.map { it.trim() }.filter { it.isNotEmpty() }
        val configuredColumns = buildList {
            cleanedNewspapers.forEachIndexed { idx, name ->
                add(
                    DeliveryColumn(
                        id = if (idx == 0) DeliveryColumn.DEFAULT_NEWSPAPER_ID else "newspaper_${idx + 1}",
                        name = name,
                        kind = DeliveryColumnKind.NEWSPAPER,
                        markerSymbol = "A"
                    )
                )
            }
            if (includeAdsColumn) {
                add(
                    DeliveryColumn(
                        id = DeliveryColumn.DEFAULT_ADS_ID,
                        name = DeliveryColumn.DEFAULT_ADS_NAME,
                        kind = DeliveryColumnKind.ADS,
                        markerSymbol = "R"
                    )
                )
            }
        }.ifEmpty { DeliveryColumn.defaults() }

        updateSession { session ->
            session.copy(columns = configuredColumns)
        }

        _uiState.update { state ->
            state.copy(
                activeScanSession = ActiveScanSession(
                    routeNumber = cleanRoute,
                    postalCode = cleanPost,
                    city = resolvedCity,
                    totalBundles = safeTotal,
                    currentBundleNumber = 1,
                    pendingDetectedColumns = configuredColumns
                ),
                errorMessage = null
            )
        }
    }

    fun captureCroppedPhotoForCurrentBundle(
        rawBitmap: Bitmap,
        rotationDegrees: Int,
        previewWidth: Int,
        previewHeight: Int,
        overlayRect: NormalizedCropRect
    ) {
        val active = _uiState.value.activeScanSession
        if (active == null) {
            rawBitmap.recycle()
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanning = true,
                    scanProgressText = "Aflæser adresseblok for bundt ${active.currentBundleNumber}/${active.totalBundles}...",
                    errorMessage = null
                )
            }
            try {
                val currentColumns = _uiState.value.session.columns
                val carryOverStreet = active.pendingRows
                    .lastOrNull { it.streetName.isNotBlank() }
                    ?.streetName
                    .orEmpty()

                val scanned = scanner.scanCroppedBitmap(
                    rawBitmap = rawBitmap,
                    rotationDegrees = rotationDegrees,
                    previewWidth = previewWidth,
                    previewHeight = previewHeight,
                    overlayRect = overlayRect,
                    columns = currentColumns,
                    metadataOverride = ScanMetadataOverride(
                        routeNumber = active.routeNumber,
                        postalCode = active.postalCode,
                        city = active.city,
                        bundleNumber = active.currentBundleNumber,
                        totalBundles = active.totalBundles,
                        carryOverStreet = carryOverStreet,
                        isCroppedAddressBlock = true,
                        useStrictExistingColumns = true
                    )
                )

                _uiState.update { state ->
                    val latestActive = state.activeScanSession ?: return@update state.copy(
                        isScanning = false,
                        scanProgressText = ""
                    )
                    val updatedBlocks = if (scanned.rawOcrText.isNotBlank()) {
                        latestActive.pendingRawOcrBlocks + "--- Foto ${latestActive.photosCapturedForCurrentBundle + 1} ---\n${scanned.rawOcrText}"
                    } else {
                        latestActive.pendingRawOcrBlocks
                    }
                    state.copy(
                        isScanning = false,
                        scanProgressText = "",
                        activeScanSession = latestActive.copy(
                            pendingRows = latestActive.pendingRows + scanned.rows,
                            pendingDetectedColumns = currentColumns,
                            pendingRawOcrBlocks = updatedBlocks,
                            photosCapturedForCurrentBundle = latestActive.photosCapturedForCurrentBundle + 1,
                            lastPhotoExtractedCount = scanned.rows.size
                        ),
                        snackbarMessage = if (scanned.rows.isNotEmpty()) {
                            "+${scanned.rows.size} adresse(r) tilføjet til bundt ${latestActive.currentBundleNumber}/${latestActive.totalBundles}"
                        } else {
                            "Ingen adresser fundet i rammen — prøv at holde kameraet roligt og tættere på adresserne."
                        }
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        scanProgressText = "",
                        errorMessage = "Kunne ikke aflæse billedet: ${e.message ?: "Ukendt fejl"}"
                    )
                }
            } finally {
                if (!rawBitmap.isRecycled) {
                    rawBitmap.recycle()
                }
            }
        }
    }

    fun openCurrentBundleVerification() {
        _uiState.update { state ->
            val active = state.activeScanSession ?: return@update state
            state.copy(activeScanSession = active.copy(isShowingVerification = true))
        }
    }

    fun dismissCurrentBundleVerification() {
        _uiState.update { state ->
            val active = state.activeScanSession ?: return@update state
            state.copy(activeScanSession = active.copy(isShowingVerification = false))
        }
    }

    fun updatePendingRow(updatedRow: DeliveryRow) {
        _uiState.update { state ->
            val active = state.activeScanSession ?: return@update state
            state.copy(
                activeScanSession = active.copy(
                    pendingRows = active.pendingRows.map { row ->
                        if (row.id == updatedRow.id) updatedRow else row
                    }
                )
            )
        }
    }

    fun togglePendingRowDelivery(rowId: String, columnId: String) {
        _uiState.update { state ->
            val active = state.activeScanSession ?: return@update state
            state.copy(
                activeScanSession = active.copy(
                    pendingRows = active.pendingRows.map { row ->
                        if (row.id != rowId) row
                        else {
                            val current = row.deliveries[columnId] == true
                            row.copy(deliveries = row.deliveries + (columnId to !current))
                        }
                    }
                )
            )
        }
    }

    fun deletePendingRow(rowId: String) {
        _uiState.update { state ->
            val active = state.activeScanSession ?: return@update state
            state.copy(
                activeScanSession = active.copy(
                    pendingRows = active.pendingRows.filterNot { it.id == rowId }
                )
            )
        }
    }

    fun addPendingManualRow(street: String, houseNumber: String) {
        val currentSize = _uiState.value.activeScanSession?.pendingRows?.size ?: 0
        insertPendingManualRowAt(currentSize, street, houseNumber)
    }

    fun insertPendingManualRowAt(index: Int, street: String, houseNumber: String) {
        _uiState.update { state ->
            val active = state.activeScanSession ?: return@update state
            val defaultDeliveries = state.session.columns.associate { col ->
                col.id to (col.kind == DeliveryColumnKind.NEWSPAPER)
            }
            val newRow = DeliveryRow(
                streetName = street.trim(),
                houseNumber = houseNumber.trim(),
                postalCode = active.postalCode,
                city = active.city,
                deliveries = defaultDeliveries
            )
            val updatedList = active.pendingRows.toMutableList()
            val safeIndex = index.coerceIn(0, updatedList.size)
            updatedList.add(safeIndex, newRow)
            state.copy(
                activeScanSession = active.copy(
                    pendingRows = updatedList
                )
            )
        }
    }

    /**
     * Confirms and saves the verified bundle into [DeliverySession], then either advances
     * to the next bundle in the camera overlay or completes the scanning session.
     *
     * @return true if the final bundle was confirmed and the session is now complete.
     */
    fun confirmCurrentBundleAndAdvance(): Boolean {
        val state = _uiState.value
        val active = state.activeScanSession ?: return false

        val normalizedRows = active.pendingRows.map { row ->
            row.copy(
                postalCode = row.postalCode.ifBlank { active.postalCode },
                city = row.city.ifBlank { active.city }
            )
        }

        val savedBundle = ScannedBundle(
            routeNumber = active.routeNumber,
            bundleNumber = active.currentBundleNumber,
            totalBundles = active.totalBundles,
            postalCode = active.postalCode,
            city = active.city,
            detectedColumns = active.pendingDetectedColumns,
            rows = normalizedRows,
            rawOcrText = active.pendingRawOcrBlocks.joinToString("\n\n")
        )

        updateSession { session ->
            val mergedCols = mergeDetectedColumns(
                existingSession = session,
                newlyDetected = savedBundle.detectedColumns,
                treatAsFreshIfEmpty = session.bundles.isEmpty()
            )
            session.copy(
                columns = mergedCols,
                bundles = session.bundles + savedBundle
            )
        }

        val isLastBundle = active.currentBundleNumber >= active.totalBundles
        if (isLastBundle) {
            _uiState.update { current ->
                current.copy(
                    activeScanSession = null,
                    snackbarMessage = "Alle ${active.totalBundles} bundter for rute ${active.routeNumber} er gemt (${normalizedRows.size} adresser i sidste bundt)!"
                )
            }
            return true
        } else {
            val nextNumber = active.currentBundleNumber + 1
            _uiState.update { current ->
                current.copy(
                    activeScanSession = active.copy(
                        currentBundleNumber = nextNumber,
                        pendingRows = emptyList(),
                        pendingDetectedColumns = emptyList(),
                        pendingRawOcrBlocks = emptyList(),
                        photosCapturedForCurrentBundle = 0,
                        lastPhotoExtractedCount = null,
                        isShowingVerification = false
                    ),
                    snackbarMessage = "Bundt ${active.currentBundleNumber}/${active.totalBundles} gemt (${normalizedRows.size} adresser). Klar til bundt $nextNumber!"
                )
            }
            return false
        }
    }

    fun cancelGuidedScanSession() {
        _uiState.update { it.copy(activeScanSession = null) }
    }

    // --- Gallery Import Scanning ---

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
                    val mergedColumns = mergeDetectedColumns(
                        existingSession = session,
                        newlyDetected = allDetectedCols,
                        treatAsFreshIfEmpty = session.bundles.isEmpty()
                    )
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

    private fun mergeDetectedColumns(
        existingSession: DeliverySession,
        newlyDetected: List<DeliveryColumn>,
        treatAsFreshIfEmpty: Boolean
    ): List<DeliveryColumn> {
        if (newlyDetected.isEmpty()) return existingSession.columns
        val existingById = existingSession.columns.associateBy { it.id }
        return if (treatAsFreshIfEmpty) {
            val fromScan = newlyDetected.map { detected ->
                existingById[detected.id]?.copy(markerSymbol = detected.markerSymbol) ?: detected
            }
            val extraUserAdded = existingSession.columns.filter { col ->
                fromScan.none { it.id == col.id } &&
                    col.id != DeliveryColumn.DEFAULT_NEWSPAPER_ID &&
                    col.id != DeliveryColumn.DEFAULT_ADS_ID
            }
            fromScan + extraUserAdded
        } else {
            val existingIds = existingSession.columns.map { it.id }.toSet()
            val newCols = newlyDetected.filter { it.id !in existingIds }
            existingSession.columns + newCols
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

    // --- Settings ---

    fun updateCustomTabName(tabName: String) {
        updateSession { it.copy(customTabName = tabName) }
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
                activeScanSession = null,
                snackbarMessage = "Startede en ny ugeliste."
            )
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
