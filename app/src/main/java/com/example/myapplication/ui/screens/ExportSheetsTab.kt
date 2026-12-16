package com.example.myapplication.ui.screens

import android.content.Intent
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.example.myapplication.model.DeliverySession
import com.example.myapplication.sheets.GoogleSheetsClient
import com.example.myapplication.sheets.SheetsExportResult
import com.example.myapplication.ui.theme.SheetTeal

@Composable
fun ExportSheetsTab(
    session: DeliverySession,
    spreadsheetUrlOrId: String,
    defaultNewspaperName: String,
    isExporting: Boolean,
    lastExportResult: SheetsExportResult?,
    onSpreadsheetUrlChange: (String) -> Unit,
    onCustomTabNameChange: (String) -> Unit,
    onDefaultNewspaperNameChange: (String) -> Unit,
    onExportToGoogleSheets: () -> Unit,
    onShareCsv: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tableRows = remember(session) { session.toSpreadsheetRows() }
    val extractedId = remember(spreadsheetUrlOrId) {
        GoogleSheetsClient.extractSpreadsheetId(spreadsheetUrlOrId)
    }
    var showSetupHelp by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Google Sheets-destination
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Google Sheets-destination",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Indsæt linket til dit samlede Google Sheet én gang. Hver ugentlig eksport tilføjer en ny fane med alle bundter samlet i den præcise leveringsrækkefølge.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = spreadsheetUrlOrId,
                        onValueChange = onSpreadsheetUrlChange,
                        label = { Text("Google Sheet-link eller regneark-ID") },
                        placeholder = { Text("https://docs.google.com/spreadsheets/d/...") },
                        supportingText = {
                            if (spreadsheetUrlOrId.isBlank()) {
                                Text("Åbn dit Google Sheet i en browser og kopiér linket")
                            } else if (extractedId != null) {
                                Text("Gyldigt regneark-ID fundet: ${extractedId.take(14)}…")
                            } else {
                                Text(
                                    "Kunne ikke finde et gyldigt regneark-ID i teksten",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = session.customTabName,
                        onValueChange = onCustomTabNameChange,
                        label = { Text("Navn på ny fane (valgfri)") },
                        placeholder = { Text(session.suggestedTabName()) },
                        supportingText = {
                            Text("Opretter fanen: \"${session.suggestedTabName()}\"")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = defaultNewspaperName,
                        onValueChange = onDefaultNewspaperNameChange,
                        label = { Text("Valgfrit standardnavn for kolonne D (Avis 1)") },
                        placeholder = { Text("Lad stå tom for \"Avis 1\"") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Eksportknapper
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onExportToGoogleSheets,
                    enabled = !isExporting && session.combinedRows.isNotEmpty() && extractedId != null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Opretter fane i Google Sheets...")
                    } else {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Eksporter ${session.combinedRows.size} stop til Google Sheets")
                    }
                }

                OutlinedButton(
                    onClick = onShareCsv,
                    enabled = session.combinedRows.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Del som CSV (offline backup)")
                }
            }
        }

        // Bekræftelse på seneste eksport
        lastExportResult?.let { result ->
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Eksporteret til \"${result.tabName}\"",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "${result.rowCount} rækker skrevet til ${result.spreadsheetTitle}.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, result.sheetUrl.toUri())
                                context.startActivity(intent)
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Åbn i Google Sheets")
                        }
                    }
                }
            }
        }

        // Forhåndsvisning af regneark
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Forhåndsvisning (første ${minOf(8, session.combinedRows.size)} af ${session.combinedRows.size} stop)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (tableRows.size <= 1) {
                        Text(
                            text = "Scan bundtoverliggere for at se rækkerne, der skrives til Google Sheets.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        SpreadsheetPreviewTable(rows = tableRows.take(9))
                    }
                }
            }
        }

        // Hjælp til Google Cloud OAuth-opsætning
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Opsætning af Google Cloud",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        OutlinedButton(onClick = { showSetupHelp = !showSetupHelp }) {
                            Text(if (showSetupHelp) "Skjul" else "Vis trin")
                        }
                    }
                    if (showSetupHelp) {
                        Text(
                            text = "1. Åbn Google Cloud Console og opret/vælg et projekt.\n" +
                                "2. Aktivér \"Google Sheets API\".\n" +
                                "3. Opsæt OAuth Consent Screen (External -> tilføj din Google-konto som testbruger).\n" +
                                "4. Opret et Android OAuth 2.0 Client ID med:\n" +
                                "   • Pakkenavn: ${context.packageName}\n" +
                                "   • SHA-1-fingeraftryk fra `./gradlew signingReport`\n" +
                                "Se GOOGLE_SHEETS_SETUP.md i projektmappen for fuld guide.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpreadsheetPreviewTable(rows: List<List<String>>) {
    val header = rows.firstOrNull().orEmpty()
    val dataRows = rows.drop(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        // Grøn/teal overskriftsrække ligesom brugerens Google Sheet
        Row(
            modifier = Modifier
                .background(SheetTeal)
                .padding(vertical = 8.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            header.forEachIndexed { idx, colName ->
                Text(
                    text = colName,
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(columnPreviewWidth(idx, header.lastIndex))
                )
            }
        }
        dataRows.forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier
                    .background(
                        if (rIdx % 2 == 0) MaterialTheme.colorScheme.surface
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
                    .padding(vertical = 6.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                row.forEachIndexed { cIdx, cell ->
                    Text(
                        text = cell,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.width(columnPreviewWidth(cIdx, header.lastIndex))
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp)
        }
    }
}

private fun columnPreviewWidth(colIndex: Int, lastIndex: Int) = when {
    colIndex == 0 -> 170.dp // Adresse
    colIndex == 1 -> 88.dp  // Postnummer
    colIndex == 2 -> 95.dp  // By
    colIndex == lastIndex -> 150.dp // Henvendelse/Bemærkning
    else -> 110.dp // Variable leveringskolonner
}
