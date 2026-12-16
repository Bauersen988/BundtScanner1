package com.example.myapplication.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.DanishPostalCodes
import com.example.myapplication.model.DeliveryColumnKind
import com.example.myapplication.model.DeliverySession
import com.example.myapplication.model.ScannedBundle

@Composable
fun BundlesTab(
    session: DeliverySession,
    isScanning: Boolean,
    scanProgressText: String,
    onTakePhotoClick: () -> Unit,
    onPickPhotosClick: () -> Unit,
    onUpdateBundleMetadata: (String, String, Int, Int, String, String) -> Unit,
    onDeleteBundle: (String) -> Unit,
    onGoToReview: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingBundle by remember { mutableStateOf<ScannedBundle?>(null) }
    var rawOcrBundle by remember { mutableStateOf<ScannedBundle?>(null) }

    val sortedBundles = session.sortedBundles
    val totalStops = session.combinedRows.size
    val missingBundles = session.missingBundleNumbers

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Scan-kort
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Scan bundtoverliggere",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "Scan hver bundtoverligger (f.eks. 1 af 3, 2 af 3, 3 af 3). " +
                            "Bundterne sorteres automatisk i bundtnummer-rækkefølge og bevarer den præcise leveringsrækkefølge på hvert bundt.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onTakePhotoClick,
                            enabled = !isScanning,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Tag foto")
                        }
                        FilledTonalButton(
                            onClick = onPickPhotosClick,
                            enabled = !isScanning,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Galleri")
                        }
                    }
                    if (isScanning) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                text = scanProgressText.ifBlank { "Aflæser bundtoverligger med OCR..." },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        }

        // Ugeoversigt
        if (sortedBundles.isNotEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = buildString {
                                        if (session.primaryRouteNumber.isNotBlank()) {
                                            append("Rute ${session.primaryRouteNumber}")
                                        } else {
                                            append("Aktuel omdeling")
                                        }
                                        if (session.primaryPostalCode.isNotBlank()) {
                                            append(" • ${session.primaryPostalCode}")
                                        }
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "${sortedBundles.size} bundt(er) • $totalStops stop i alt • Fane: ${session.suggestedTabName()}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = onGoToReview) {
                                Text("Gennemse")
                            }
                        }

                        if (missingBundles.isNotEmpty()) {
                            AssistChip(
                                onClick = onTakePhotoClick,
                                label = {
                                    Text(
                                        "Mangler bundt: ${missingBundles.joinToString(", ")} af ${session.expectedTotalBundles}"
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                                )
                            )
                        }

                        // Vis fundne kolonner til højre for adresserne
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Fundne kolonner til højre for adresserne (${session.columns.size}):",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                session.columns.forEachIndexed { idx, col ->
                                    val letter = ('D'.code + idx).toChar()
                                    val markerTag = col.markerSymbol.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                                    AssistChip(
                                        onClick = onGoToReview,
                                        label = { Text("$letter: ${col.name}$markerTag") }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (sortedBundles.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Ingen bundter scannet endnu",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Tag et skarpt foto lige ovenfra af din FK-bundtoverligger, eller vælg billeder fra galleriet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(sortedBundles, key = { it.id }) { bundle ->
                BundleSummaryCard(
                    bundle = bundle,
                    session = session,
                    onEdit = { editingBundle = bundle },
                    onViewRawOcr = { rawOcrBundle = bundle },
                    onDelete = { onDeleteBundle(bundle.id) }
                )
            }
        }
    }

    editingBundle?.let { bundle ->
        EditBundleMetadataDialog(
            bundle = bundle,
            onDismiss = { editingBundle = null },
            onSave = { route, num, total, post, city ->
                onUpdateBundleMetadata(bundle.id, route, num, total, post, city)
                editingBundle = null
            }
        )
    }

    rawOcrBundle?.let { bundle ->
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = { rawOcrBundle = null },
            title = { Text("Rå OCR-tekst — ${bundle.bundleLabel()}") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        text = bundle.rawOcrText.ifBlank { "(Ingen OCR-tekst fundet)" },
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { rawOcrBundle = null }) {
                    Text("Luk")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("OCR", bundle.rawOcrText))
                    }
                ) {
                    Text("Kopiér")
                }
            }
        )
    }
}

@Composable
private fun BundleSummaryCard(
    bundle: ScannedBundle,
    session: DeliverySession,
    onEdit: () -> Unit,
    onViewRawOcr: () -> Unit,
    onDelete: () -> Unit
) {
    val newspaperColId = session.columns.firstOrNull { it.kind == DeliveryColumnKind.NEWSPAPER }?.id
    val adsColId = session.columns.firstOrNull { it.kind == DeliveryColumnKind.ADS }?.id
    val parsedNewspapers = if (newspaperColId != null) {
        bundle.rows.count { it.deliveries[newspaperColId] == true }
    } else 0
    val parsedAds = if (adsColId != null) {
        bundle.rows.count { it.deliveries[adsColId] == true }
    } else 0

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = bundle.bundleLabel(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = listOfNotNull(
                            bundle.routeNumber.takeIf { it.isNotBlank() }?.let { "Rute $it" },
                            listOf(bundle.postalCode, bundle.city)
                                .filter { it.isNotBlank() }
                                .joinToString(" ")
                                .takeIf { it.isNotBlank() },
                            bundle.weightKg.takeIf { it.isNotBlank() }
                        ).joinToString(" • ").ifBlank { "Tryk Rediger for at angive rute og postnummer" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onViewRawOcr) {
                        Icon(Icons.Default.Description, contentDescription = "Vis rå OCR-tekst")
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Rediger bundtinfo")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Slet bundt",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Sammenligning af aflæste antal med antal på overliggeren
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CountVerificationChip(
                    label = "Stop: ${bundle.rows.size}",
                    isMatch = bundle.rows.isNotEmpty()
                )
                val expectedA = bundle.expectedNewspapersInBundle
                CountVerificationChip(
                    label = if (expectedA != null) "Avis: $parsedNewspapers/$expectedA" else "Avis: $parsedNewspapers",
                    isMatch = expectedA == null || parsedNewspapers == expectedA
                )
                val expectedR = bundle.expectedAdsInBundle
                CountVerificationChip(
                    label = if (expectedR != null) "Rekl.: $parsedAds/$expectedR" else "Rekl.: $parsedAds",
                    isMatch = expectedR == null || parsedAds == expectedR
                )
            }
        }
    }
}

@Composable
private fun CountVerificationChip(label: String, isMatch: Boolean) {
    AssistChip(
        onClick = {},
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        leadingIcon = {
            Icon(
                imageVector = if (isMatch) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = if (isMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
            )
        }
    )
}

@Composable
private fun EditBundleMetadataDialog(
    bundle: ScannedBundle,
    onDismiss: () -> Unit,
    onSave: (route: String, bundleNum: Int, totalBundles: Int, postalCode: String, city: String) -> Unit
) {
    var route by remember { mutableStateOf(bundle.routeNumber) }
    var bundleNum by remember { mutableStateOf(if (bundle.bundleNumber > 0) bundle.bundleNumber.toString() else "") }
    var totalBundles by remember { mutableStateOf(if (bundle.totalBundles > 0) bundle.totalBundles.toString() else "") }
    var postalCode by remember { mutableStateOf(bundle.postalCode) }
    var city by remember { mutableStateOf(bundle.city) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rediger bundtoplysninger") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = route,
                    onValueChange = { route = it },
                    label = { Text("Rutenummer (f.eks. 86)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bundleNum,
                        onValueChange = { bundleNum = it.filter(Char::isDigit) },
                        label = { Text("Bundt nr.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = totalBundles,
                        onValueChange = { totalBundles = it.filter(Char::isDigit) },
                        label = { Text("Af i alt") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = postalCode,
                        onValueChange = { newVal ->
                            postalCode = newVal.filter(Char::isDigit).take(4)
                            if (postalCode.length == 4) {
                                DanishPostalCodes.cityForPostalCode(postalCode)?.let { matched ->
                                    city = matched
                                }
                            }
                        },
                        label = { Text("Postnummer") },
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        route,
                        bundleNum.toIntOrNull() ?: 0,
                        totalBundles.toIntOrNull() ?: 0,
                        postalCode,
                        city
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
