package com.example.myapplication.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.DanishPostalCodes
import com.example.myapplication.model.DeliveryColumn
import com.example.myapplication.model.DeliveryRow
import com.example.myapplication.ui.ActiveScanSession

/**
 * Step 1 modal dialog: requires manual Route number (internal only),
 * Postal code (used for validating/attaching postal codes to scanned stops),
 * and Total number of bundles before launching the camera scanner.
 */
@Composable
fun StartScanningMetadataDialog(
    initialRouteNumber: String,
    initialPostalCode: String,
    initialTotalBundles: Int,
    initialNewspaperNames: List<String>,
    initialIncludeAds: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: (
        routeNumber: String,
        postalCode: String,
        totalBundles: Int,
        newspaperNames: List<String>,
        includeAds: Boolean
    ) -> Unit
) {
    var routeNumber by remember { mutableStateOf(initialRouteNumber) }
    var postalCode by remember { mutableStateOf(initialPostalCode) }
    var totalBundlesText by remember {
        mutableStateOf(if (initialTotalBundles > 0) initialTotalBundles.toString() else "")
    }
    var newspaperNames by remember {
        mutableStateOf(
            initialNewspaperNames.ifEmpty { listOf("") }
        )
    }
    var includeAds by remember { mutableStateOf(initialIncludeAds) }
    var attemptedSubmit by remember { mutableStateOf(false) }

    val routeValid = routeNumber.trim().isNotEmpty()
    val postalValid = postalCode.trim().matches(Regex("""^\d{4}$"""))
    val totalBundlesInt = totalBundlesText.trim().toIntOrNull() ?: 0
    val totalBundlesValid = totalBundlesInt in 1..99
    val cleanedNewspapers = newspaperNames.map { it.trim() }.filter { it.isNotEmpty() }
    val deliveriesValid = cleanedNewspapers.isNotEmpty() || includeAds
    val detectedCity = if (postalValid) DanishPostalCodes.cityForPostalCode(postalCode.trim()) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Start scanning") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Indtast ugens oplysninger og aviser før kameraet åbner:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = routeNumber,
                    onValueChange = { routeNumber = it },
                    label = { Text("Rutenummer *") },
                    placeholder = { Text("f.eks. 86") },
                    supportingText = {
                        if (attemptedSubmit && !routeValid) {
                            Text("Indtast et rutenummer", color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Kun intern organisering i appen (ekskluderes fra CSV)")
                        }
                    },
                    isError = attemptedSubmit && !routeValid,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = postalCode,
                    onValueChange = { input ->
                        postalCode = input.filter(Char::isDigit).take(4)
                    },
                    label = { Text("Postnummer *") },
                    placeholder = { Text("f.eks. 9520") },
                    supportingText = {
                        when {
                            attemptedSubmit && !postalValid -> {
                                Text("Indtast et gyldigt 4-cifret postnummer", color = MaterialTheme.colorScheme.error)
                            }
                            detectedCity != null -> {
                                Text("By: $detectedCity (tilknyttes automatisk alle scannede adresser)")
                            }
                            else -> {
                                Text("Tilknyttes automatisk alle scannede adresser i sessionen")
                            }
                        }
                    },
                    isError = attemptedSubmit && !postalValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = totalBundlesText,
                    onValueChange = { input ->
                        totalBundlesText = input.filter(Char::isDigit).take(2)
                    },
                    label = { Text("Antal bundter i alt *") },
                    placeholder = { Text("f.eks. 3") },
                    supportingText = {
                        if (attemptedSubmit && !totalBundlesValid) {
                            Text("Indtast mindst 1 bundt", color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Bruges til trinvis scanning (1/Y, 2/Y, ...)")
                        }
                    },
                    isError = attemptedSubmit && !totalBundlesValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                Text(
                    text = "Ugens aviser (A-kolonner, fra venstre mod højre)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Skriv de aviser, der skal omdeles denne uge, i samme rækkefølge som på bundtoverliggeren.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                newspaperNames.forEachIndexed { idx, name ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { updated ->
                                newspaperNames = newspaperNames.toMutableList().apply {
                                    set(idx, updated)
                                }
                            },
                            label = { Text("Avis ${idx + 1} (A)") },
                            placeholder = {
                                Text(if (idx == 0) "f.eks. Vores samfund" else "f.eks. Specialavis")
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        if (newspaperNames.size > 1) {
                            IconButton(
                                onClick = {
                                    newspaperNames = newspaperNames.toMutableList().apply {
                                        removeAt(idx)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Fjern avis",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                TextButton(
                    onClick = { newspaperNames = newspaperNames + "" }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Tilføj avis")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Reklamesæt (R)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Inkludér kolonne for reklamesæt",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = includeAds,
                        onCheckedChange = { includeAds = it }
                    )
                }

                if (attemptedSubmit && !deliveriesValid) {
                    Text(
                        text = "Tilføj mindst én avis eller aktivér Reklamesæt (R).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    attemptedSubmit = true
                    if (routeValid && postalValid && totalBundlesValid && deliveriesValid) {
                        onConfirm(
                            routeNumber.trim(),
                            postalCode.trim(),
                            totalBundlesInt,
                            cleanedNewspapers,
                            includeAds
                        )
                    }
                }
            ) {
                Text("Åbn kamera")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Annuller")
            }
        }
    )
}

/**
 * Step 3 Quick Verification bottom sheet shown when the user taps "Næste bundt (X/Y)".
 * Displays every extracted address for the current bundle with inline street/house-number
 * editing, 1-tap Ja/Nej delivery toggles, delete buttons, and a manual quick-add bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BundleVerificationBottomSheet(
    activeSession: ActiveScanSession,
    columns: List<DeliveryColumn>,
    onUpdatePendingRow: (DeliveryRow) -> Unit,
    onTogglePendingDelivery: (rowId: String, columnId: String) -> Unit,
    onDeletePendingRow: (rowId: String) -> Unit,
    onAddPendingRow: (street: String, houseNumber: String) -> Unit,
    onInsertPendingRowAt: (index: Int, street: String, houseNumber: String) -> Unit,
    onDismissToTakeMorePhotos: () -> Unit,
    onConfirmBundle: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var newStreet by remember {
        mutableStateOf(activeSession.pendingRows.lastOrNull()?.streetName.orEmpty())
    }
    var newHouse by remember { mutableStateOf("") }

    val isLastBundle = activeSession.currentBundleNumber >= activeSession.totalBundles

    ModalBottomSheet(
        onDismissRequest = onDismissToTakeMorePhotos,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "Verificér Bundt ${activeSession.currentBundleNumber} af ${activeSession.totalBundles}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = buildString {
                    append("Rute ${activeSession.routeNumber} • ${activeSession.postalCode}")
                    if (activeSession.city.isNotBlank()) append(" ${activeSession.city}")
                    append(" • ${activeSession.pendingRows.size} adresse(r)")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(10.dp))
            HorizontalDivider()

            if (activeSession.pendingRows.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Ingen adresser scannet i dette bundt endnu",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Gå tilbage til kameraet for at tage et foto af adresseblokken, eller tilføj adresser manuelt nedenfor.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item(key = "insert_top") {
                        InsertBetweenDivider(
                            label = "Indsæt adresse øverst",
                            onClick = {
                                val firstStreet = activeSession.pendingRows.firstOrNull()?.streetName.orEmpty()
                                onInsertPendingRowAt(0, firstStreet, "")
                            }
                        )
                    }

                    itemsIndexed(activeSession.pendingRows, key = { _, row -> row.id }) { idx, row ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            VerificationRowCard(
                                stopIndex = idx + 1,
                                row = row,
                                columns = columns,
                                onUpdate = onUpdatePendingRow,
                                onToggleDelivery = { colId -> onTogglePendingDelivery(row.id, colId) },
                                onDelete = { onDeletePendingRow(row.id) }
                            )
                            InsertBetweenDivider(
                                label = if (idx < activeSession.pendingRows.lastIndex) {
                                    "Indsæt mellem #${idx + 1} og #${idx + 2}"
                                } else {
                                    "Indsæt adresse nederst"
                                },
                                onClick = {
                                    onInsertPendingRowAt(idx + 1, row.streetName, "")
                                }
                            )
                        }
                    }
                }
            }

            HorizontalDivider()
            Spacer(Modifier.height(8.dp))

            // Quick manual add row bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = newStreet,
                    onValueChange = { newStreet = it },
                    label = { Text("Vejnavn") },
                    singleLine = true,
                    modifier = Modifier.weight(1.4f)
                )
                OutlinedTextField(
                    value = newHouse,
                    onValueChange = { newHouse = it },
                    label = { Text("Nr.") },
                    singleLine = true,
                    modifier = Modifier.weight(0.75f)
                )
                IconButton(
                    onClick = {
                        if (newStreet.isNotBlank() || newHouse.isNotBlank()) {
                            onAddPendingRow(newStreet, newHouse)
                            newHouse = ""
                        }
                    },
                    enabled = newStreet.isNotBlank() || newHouse.isNotBlank()
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Tilføj adresse")
                }
            }

            Spacer(Modifier.height(10.dp))

            // Confirmation action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismissToTakeMorePhotos,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Flere fotos")
                }
                Button(
                    onClick = onConfirmBundle,
                    modifier = Modifier.weight(1.4f)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isLastBundle) {
                            "Bekræft & afslut"
                        } else {
                            "Bekræft & bundt ${activeSession.currentBundleNumber + 1}/${activeSession.totalBundles}"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun VerificationRowCard(
    stopIndex: Int,
    row: DeliveryRow,
    columns: List<DeliveryColumn>,
    onUpdate: (DeliveryRow) -> Unit,
    onToggleDelivery: (String) -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#$stopIndex",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = row.streetName,
                    onValueChange = { onUpdate(row.copy(streetName = it)) },
                    label = { Text("Vejnavn") },
                    singleLine = true,
                    modifier = Modifier.weight(1.5f)
                )
                OutlinedTextField(
                    value = row.houseNumber,
                    onValueChange = { onUpdate(row.copy(houseNumber = it)) },
                    label = { Text("Nr.") },
                    singleLine = true,
                    modifier = Modifier.weight(0.75f)
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Slet adresse",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                columns.forEach { col ->
                    val isYes = row.deliveries[col.id] == true
                    FilterChip(
                        selected = isYes,
                        onClick = { onToggleDelivery(col.id) },
                        label = { Text("${col.name}: ${if (isYes) "Ja" else "Nej"}") },
                        leadingIcon = if (isYes) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null
                    )
                }
            }
        }
    }
}

@Composable
private fun InsertBetweenDivider(
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), thickness = 0.5.dp)
        TextButton(
            onClick = onClick,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            modifier = Modifier.height(30.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
        HorizontalDivider(modifier = Modifier.weight(1f), thickness = 0.5.dp)
    }
}
