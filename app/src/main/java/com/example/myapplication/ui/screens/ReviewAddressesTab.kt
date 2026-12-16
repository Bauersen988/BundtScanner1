package com.example.myapplication.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.DanishPostalCodes
import com.example.myapplication.model.DeliveryColumn
import com.example.myapplication.model.DeliveryColumnKind
import com.example.myapplication.model.DeliveryRow
import com.example.myapplication.model.DeliverySession

private data class IndexedDeliveryRow(
    val globalStopNumber: Int,
    val bundleId: String,
    val bundleHeader: String,
    val indexInBundle: Int,
    val bundleRowCount: Int,
    val row: DeliveryRow
)

@Composable
fun ReviewAddressesTab(
    session: DeliverySession,
    onToggleDelivery: (bundleId: String, rowId: String, columnId: String) -> Unit,
    onUpdateRow: (bundleId: String, row: DeliveryRow) -> Unit,
    onAddManualRow: (bundleId: String, street: String, houseNumber: String, note: String) -> Unit,
    onDeleteRow: (bundleId: String, rowId: String) -> Unit,
    onMoveRow: (bundleId: String, rowId: String, moveUp: Boolean) -> Unit,
    onAddColumn: (name: String, kind: DeliveryColumnKind) -> Unit,
    onRenameColumn: (columnId: String, newName: String) -> Unit,
    onRemoveColumn: (columnId: String) -> Unit,
    onMoveColumn: (columnId: String, moveLeft: Boolean) -> Unit,
    onSetAllForColumn: (columnId: String, value: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var showColumnsDialog by remember { mutableStateOf(false) }
    var quickRenamingColumn by remember { mutableStateOf<DeliveryColumn?>(null) }
    var editingTarget by remember { mutableStateOf<Pair<String, DeliveryRow>?>(null) }
    var addingToBundleId by remember { mutableStateOf<String?>(null) }

    val sortedBundles = session.sortedBundles
    val flattenedRows = remember(sortedBundles) {
        var stopCounter = 1
        buildList {
            for (bundle in sortedBundles) {
                val label = buildString {
                    append(bundle.bundleLabel())
                    if (bundle.routeNumber.isNotBlank()) append(" • Rute ${bundle.routeNumber}")
                }
                bundle.rows.forEachIndexed { idx, row ->
                    add(
                        IndexedDeliveryRow(
                            globalStopNumber = stopCounter++,
                            bundleId = bundle.id,
                            bundleHeader = label,
                            indexInBundle = idx,
                            bundleRowCount = bundle.rows.size,
                            row = row
                        )
                    )
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Variable ugekolonner
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Ugens leveringskolonner (${session.columns.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    TextButton(onClick = { showColumnsDialog = true }) {
                        Icon(Icons.Default.ViewColumn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Rediger kolonner")
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AssistChip(onClick = {}, label = { Text("A: Adresse") })
                    AssistChip(onClick = {}, label = { Text("B: Postnummer") })
                    AssistChip(onClick = {}, label = { Text("C: By") })
                    session.columns.forEachIndexed { idx, col ->
                        val colLetter = ('D'.code + idx).toChar()
                        val markerSuffix = col.markerSymbol.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
                        AssistChip(
                            onClick = { quickRenamingColumn = col },
                            label = { Text("$colLetter: ${col.name}$markerSuffix") },
                            trailingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = "Omdøb", modifier = Modifier.size(14.dp))
                            }
                        )
                    }
                    val noteLetter = ('D'.code + session.columns.size).toChar()
                    AssistChip(onClick = {}, label = { Text("$noteLetter: Henvendelse/Bemærkning") })
                }
            }
        }

        if (flattenedRows.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Ingen adresser endnu",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Scan bundtoverliggere under fanen Bundter, eller tilføj et stop manuelt.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = { addingToBundleId = sortedBundles.firstOrNull()?.id.orEmpty() }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Tilføj adresse manuelt")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(flattenedRows, key = { _, item -> item.row.id }) { idx, item ->
                    val showBundleHeader = idx == 0 || flattenedRows[idx - 1].bundleId != item.bundleId
                    if (showBundleHeader) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = if (idx == 0) 0.dp else 8.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.bundleHeader,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            TextButton(onClick = { addingToBundleId = item.bundleId }) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Tilføj stop")
                            }
                        }
                    }

                    AddressDeliveryCard(
                        item = item,
                        columns = session.columns,
                        onToggleColumn = { colId ->
                            onToggleDelivery(item.bundleId, item.row.id, colId)
                        },
                        onEdit = { editingTarget = item.bundleId to item.row },
                        onMoveUp = { onMoveRow(item.bundleId, item.row.id, true) },
                        onMoveDown = { onMoveRow(item.bundleId, item.row.id, false) },
                        onDelete = { onDeleteRow(item.bundleId, item.row.id) }
                    )
                }
            }
        }
    }

    if (showColumnsDialog) {
        ManageColumnsDialog(
            columns = session.columns,
            onDismiss = { showColumnsDialog = false },
            onAddColumn = onAddColumn,
            onRenameColumn = onRenameColumn,
            onRemoveColumn = onRemoveColumn,
            onMoveColumn = onMoveColumn,
            onSetAllForColumn = onSetAllForColumn
        )
    }

    quickRenamingColumn?.let { col ->
        var text by remember(col.id) { mutableStateOf(col.name) }
        AlertDialog(
            onDismissRequest = { quickRenamingColumn = null },
            title = { Text("Navngiv kolonne") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Kolonneoverskrift (f.eks. Vores samfund)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameColumn(col.id, text)
                        quickRenamingColumn = null
                    },
                    enabled = text.isNotBlank()
                ) {
                    Text("Gem")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { quickRenamingColumn = null }) {
                    Text("Annuller")
                }
            }
        )
    }

    editingTarget?.let { target ->
        EditAddressRowDialog(
            row = target.second,
            columns = session.columns,
            onDismiss = { editingTarget = null },
            onSave = { updated ->
                onUpdateRow(target.first, updated)
                editingTarget = null
            }
        )
    }

    addingToBundleId?.let { bundleId ->
        AddManualRowDialog(
            onDismiss = { addingToBundleId = null },
            onAdd = { street, house, note ->
                onAddManualRow(bundleId, street, house, note)
                addingToBundleId = null
            }
        )
    }
}

@Composable
private fun AddressDeliveryCard(
    item: IndexedDeliveryRow,
    columns: List<DeliveryColumn>,
    onToggleColumn: (String) -> Unit,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val row = item.row
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "#${item.globalStopNumber}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = row.fullAddress.ifBlank { "(Manglende adresse)" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = buildString {
                            append(listOf(row.postalCode, row.city).filter { it.isNotBlank() }.joinToString(" "))
                            if (!row.accessCode.isNullOrBlank()) {
                                if (isNotEmpty()) append(" • ")
                                append("Adgang: ${row.accessCode}")
                            }
                            if (row.namedAds) {
                                if (isNotEmpty()) append(" • ")
                                append("+ Navn")
                            }
                        }.ifBlank { "Intet postnummer/by" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onMoveUp,
                        enabled = item.indexInBundle > 0,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Flyt op", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = item.indexInBundle < item.bundleRowCount - 1,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Flyt ned", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Edit, contentDescription = "Rediger stop", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Slet stop",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Interaktive Ja/Nej-knapper for hver leveringskolonne
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                columns.forEach { col ->
                    val isYes = row.deliveries[col.id] == true
                    FilterChip(
                        selected = isYes,
                        onClick = { onToggleColumn(col.id) },
                        label = { Text("${col.name}: ${if (isYes) "Ja" else "Nej"}") },
                        leadingIcon = if (isYes) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null
                    )
                }
            }

            if (row.note.isNotBlank()) {
                Text(
                    text = "Henvendelse/Bemærkning: ${row.note}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun ManageColumnsDialog(
    columns: List<DeliveryColumn>,
    onDismiss: () -> Unit,
    onAddColumn: (String, DeliveryColumnKind) -> Unit,
    onRenameColumn: (String, String) -> Unit,
    onRemoveColumn: (String) -> Unit,
    onMoveColumn: (String, Boolean) -> Unit,
    onSetAllForColumn: (String, Boolean) -> Unit
) {
    var newColName by remember { mutableStateOf("") }
    var renamingColumn by remember { mutableStateOf<DeliveryColumn?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Administrer leveringskolonner") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Kolonnerne A–C (Adresse, Postnummer, By) og sidste kolonne (Henvendelse/Bemærkning) er faste. Tilpas kolonnerne fra D og frem efter ugens leveringer:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                columns.forEachIndexed { idx, col ->
                    val colLetter = ('D'.code + idx).toChar()
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$colLetter: ${col.name}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Row {
                                    IconButton(
                                        onClick = { onMoveColumn(col.id, true) },
                                        enabled = idx > 0,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Flyt til venstre")
                                    }
                                    IconButton(
                                        onClick = { onMoveColumn(col.id, false) },
                                        enabled = idx < columns.lastIndex,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Flyt til højre")
                                    }
                                    IconButton(
                                        onClick = { renamingColumn = col },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "Omdøb", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { onRemoveColumn(col.id) },
                                        enabled = columns.size > 1,
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Fjern kolonne",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { onSetAllForColumn(col.id, true) }) {
                                    Text("Sæt alle til Ja")
                                }
                                TextButton(onClick = { onSetAllForColumn(col.id, false) }) {
                                    Text("Sæt alle til Nej")
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newColName,
                        onValueChange = { newColName = it },
                        label = { Text("Tilføj ekstra kolonne") },
                        placeholder = { Text("f.eks. Specialavis") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newColName.isNotBlank()) {
                                onAddColumn(newColName, DeliveryColumnKind.CUSTOM)
                                newColName = ""
                            }
                        },
                        enabled = newColName.isNotBlank()
                    ) {
                        Text("Tilføj")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Færdig")
            }
        }
    )

    renamingColumn?.let { col ->
        var text by remember(col.id) { mutableStateOf(col.name) }
        AlertDialog(
            onDismissRequest = { renamingColumn = null },
            title = { Text("Omdøb kolonne") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Kolonneoverskrift") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameColumn(col.id, text)
                        renamingColumn = null
                    },
                    enabled = text.isNotBlank()
                ) {
                    Text("Gem")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { renamingColumn = null }) {
                    Text("Annuller")
                }
            }
        )
    }
}

@Composable
private fun EditAddressRowDialog(
    row: DeliveryRow,
    columns: List<DeliveryColumn>,
    onDismiss: () -> Unit,
    onSave: (DeliveryRow) -> Unit
) {
    var street by remember { mutableStateOf(row.streetName) }
    var house by remember { mutableStateOf(row.houseNumber) }
    var postalCode by remember { mutableStateOf(row.postalCode) }
    var city by remember { mutableStateOf(row.city) }
    var note by remember { mutableStateOf(row.note) }
    var deliveries by remember { mutableStateOf(row.deliveries) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rediger stop") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = street,
                    onValueChange = { street = it },
                    label = { Text("Vejnavn") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = house,
                    onValueChange = { house = it },
                    label = { Text("Husnummer") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = postalCode,
                        onValueChange = { newVal ->
                            postalCode = newVal.filter(Char::isDigit).take(4)
                            if (postalCode.length == 4) {
                                DanishPostalCodes.cityForPostalCode(postalCode)?.let { city = it }
                            }
                        },
                        label = { Text("Postnr.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text("By") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Henvendelse/Bemærkning") },
                    placeholder = { Text("f.eks. Henvendelse") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                columns.forEach { col ->
                    val checked = deliveries[col.id] == true
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(col.name, style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = checked,
                            onCheckedChange = { newValue ->
                                deliveries = deliveries + (col.id to newValue)
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        row.copy(
                            streetName = street.trim(),
                            houseNumber = house.trim(),
                            postalCode = postalCode.trim(),
                            city = city.trim(),
                            note = note.trim(),
                            deliveries = deliveries
                        )
                    )
                }
            ) {
                Text("Gem")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Annuller")
            }
        }
    )
}

@Composable
private fun AddManualRowDialog(
    onDismiss: () -> Unit,
    onAdd: (street: String, houseNumber: String, note: String) -> Unit
) {
    var street by remember { mutableStateOf("") }
    var house by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tilføj stop") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = street,
                    onValueChange = { street = it },
                    label = { Text("Vejnavn (f.eks. Stendalsvej)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = house,
                    onValueChange = { house = it },
                    label = { Text("Husnummer (f.eks. 46)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Henvendelse/Bemærkning (valgfri)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(street, house, note) },
                enabled = street.isNotBlank() || house.isNotBlank()
            ) {
                Text("Tilføj")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Annuller")
            }
        }
    )
}
