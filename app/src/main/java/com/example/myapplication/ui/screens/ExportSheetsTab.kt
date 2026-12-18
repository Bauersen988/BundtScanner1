package com.example.myapplication.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.myapplication.BuildConfig
import com.example.myapplication.model.DeliverySession
import com.example.myapplication.sheets.CsvExporter
import com.example.myapplication.ui.theme.SheetTeal

@Composable
fun ExportSheetsTab(
    session: DeliverySession,
    defaultNewspaperName: String,
    onCustomTabNameChange: (String) -> Unit,
    onDefaultNewspaperNameChange: (String) -> Unit,
    onShareCsv: () -> Unit,
    onCsvCopied: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val tableRows = remember(session) { session.toSpreadsheetRows() }
    val multistopCsvText = remember(session) { CsvExporter.buildMultistopCsvText(session) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Kopiér CSV-tekst til Multistop Navigation
        item {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "CSV-tekst til Multistop Navigation",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (session.combinedRows.isEmpty()) {
                            "Scan bundter for at generere semikolon-separeret CSV-tekst klar til indklistring."
                        } else {
                            "${session.combinedRows.size} stop • ${session.columns.size} leveringskolonne(r) • semikolon-separeret (uden rutenummer)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (multistopCsvText.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 110.dp, max = 230.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(10.dp)
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = multistopCsvText,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Multistop CSV", multistopCsvText))
                                onCsvCopied("CSV kopieret til udklipsholder")
                            },
                            enabled = multistopCsvText.isNotBlank(),
                            modifier = Modifier.weight(1.2f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Kopiér CSV", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onShareCsv,
                            enabled = session.combinedRows.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Del CSV-fil")
                        }
                    }
                }
            }
        }

        // Forhåndsvisning af tabel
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
                            text = "Scan bundtoverliggere for at se adresser og leveringskolonner her.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        SpreadsheetPreviewTable(rows = tableRows.take(9))
                    }
                }
            }
        }

        // Indstillinger for filnavn og standardavis
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Eksportindstillinger",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )

                    OutlinedTextField(
                        value = session.customTabName,
                        onValueChange = onCustomTabNameChange,
                        label = { Text("Filnavn ved CSV-deling (valgfri)") },
                        placeholder = { Text(session.suggestedTabName()) },
                        supportingText = {
                            Text("Standard filnavn: \"${session.suggestedTabName()}.csv\"")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = defaultNewspaperName,
                        onValueChange = onDefaultNewspaperNameChange,
                        label = { Text("Valgfrit standardnavn for Avis 1") },
                        placeholder = { Text("f.eks. Vores samfund") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Privatliv & Om appen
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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(
                                text = "100% offline • Privatliv",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        TextButton(onClick = { showPrivacyDialog = true }) {
                            Text("Privatlivspolitik")
                        }
                    }
                    Text(
                        text = "Alle billeder og adresser behandles udelukkende lokalt på din telefon uden internetforbindelse. Ingen data indsamles eller deles med tredjeparter.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "BundtScanner v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("Privatlivspolitik — BundtScanner") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "BundtScanner indsamler, gemmer eksternt eller videresender INGEN persondata.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "• Kamera & billeder: Kameraet bruges udelukkende til at tage fotos af bundtoverliggere og aflæse tekst lokalt på enheden med ML Kit. Fotos sendes aldrig til en server og gemmes ikke permanent.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Lokal lagring: Dine scannede leveringslister og indstillinger gemmes kun lokalt på din telefon, indtil du nulstiller dem med \"Start ny uge\" eller afinstallerer appen.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Eksport: Når du trykker \"Kopiér CSV\" eller \"Del CSV-fil\", vælger du selv, hvilken app du vil indsætte eller dele teksten i.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Ingen sporing eller reklamer: Appen indeholder ingen analyseværktøjer, reklamer eller internetadgang.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) {
                    Text("Luk")
                }
            }
        )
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
