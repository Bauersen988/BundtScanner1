package com.example.myapplication

import com.example.myapplication.model.DeliveryColumn
import com.example.myapplication.model.DeliveryColumnKind
import com.example.myapplication.model.DeliveryRow
import com.example.myapplication.model.DeliverySession
import com.example.myapplication.model.ScannedBundle
import com.example.myapplication.sheets.CsvExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetsAndCsvHelperTest {

    @Test
    fun buildsUtf8BomCsvPreservingDanishCharacters() {
        val rows = listOf(
            listOf("Adresse", "Postnummer", "By", "Vores samfund", "Reklamesæt", "Henvendelse/Bemærkning"),
            listOf("Møldrupvej 21", "9520", "Skørping", "Ja", "Nej", "Henvendelse, baghus")
        )
        val csv = CsvExporter.buildCsvContent(rows)
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("Møldrupvej 21,9520,Skørping,Ja,Nej,\"Henvendelse, baghus\""))
    }

    @Test
    fun excludesInternalRouteNumberFromCsvExport() {
        val columns = DeliveryColumn.defaults("Vores samfund")
        val bundle = ScannedBundle(
            routeNumber = "8642",
            bundleNumber = 1,
            totalBundles = 3,
            postalCode = "9520",
            city = "Skørping",
            rows = listOf(
                DeliveryRow(
                    streetName = "Møldrupvej",
                    houseNumber = "21",
                    postalCode = "9520",
                    city = "Skørping",
                    deliveries = mapOf(
                        DeliveryColumn.DEFAULT_NEWSPAPER_ID to true,
                        DeliveryColumn.DEFAULT_ADS_ID to false
                    )
                )
            )
        )
        val session = DeliverySession(columns = columns, bundles = listOf(bundle))
        val csv = CsvExporter.buildCsvContent(session.toSpreadsheetRows())

        assertFalse("CSV header must not contain Rute column", csv.contains("Rute"))
        assertFalse("CSV rows must not contain internal route number", csv.contains("8642"))
        assertTrue(csv.contains("Møldrupvej 21,9520,Skørping,Ja,Nej,"))
    }

    @Test
    fun buildsSemicolonMultistopCsvWithDynamicColumnsCombinedAddressAndExactBundleOrder() {
        // 1. Single-column week
        val singleCol = listOf(
            DeliveryColumn(DeliveryColumn.DEFAULT_NEWSPAPER_ID, "Vores samfund", DeliveryColumnKind.NEWSPAPER, "A")
        )
        val singleSession = DeliverySession(
            columns = singleCol,
            bundles = listOf(
                ScannedBundle(
                    routeNumber = "8642",
                    bundleNumber = 1,
                    totalBundles = 1,
                    postalCode = "9520",
                    city = "Skørping",
                    rows = listOf(
                        DeliveryRow(
                            streetName = "Møldrupvej",
                            houseNumber = "21",
                            postalCode = "9520",
                            city = "Skørping",
                            deliveries = mapOf(DeliveryColumn.DEFAULT_NEWSPAPER_ID to true)
                        )
                    )
                )
            )
        )
        val singleCsv = CsvExporter.buildMultistopCsvText(singleSession)
        assertEquals(
            "Adresse;Vores samfund\nMøldrupvej 21, 9520 Skørping;Ja",
            singleCsv
        )
        assertFalse(singleCsv.contains("8642"))
        assertFalse(singleCsv.contains("Rute"))

        // 2. Multi-column week across 2 bundles scanned out of order (2 then 1)
        val multiCols = listOf(
            DeliveryColumn(DeliveryColumn.DEFAULT_NEWSPAPER_ID, "Roskilde Avis", DeliveryColumnKind.NEWSPAPER, "A"),
            DeliveryColumn("newspaper_2", "Lejre Lokalavis", DeliveryColumnKind.NEWSPAPER, "A"),
            DeliveryColumn(DeliveryColumn.DEFAULT_ADS_ID, "Reklamesæt", DeliveryColumnKind.ADS, "R")
        )
        val bundle2 = ScannedBundle(
            routeNumber = "500",
            bundleNumber = 2,
            totalBundles = 2,
            postalCode = "4060",
            city = "Kirke Såby",
            rows = listOf(
                DeliveryRow(
                    streetName = "Brohusvej",
                    houseNumber = "1",
                    postalCode = "4060",
                    city = "Kirke Såby",
                    deliveries = mapOf(
                        DeliveryColumn.DEFAULT_NEWSPAPER_ID to true,
                        "newspaper_2" to true,
                        DeliveryColumn.DEFAULT_ADS_ID to false
                    ),
                    note = "Henvendelse"
                )
            )
        )
        val bundle1 = ScannedBundle(
            routeNumber = "500",
            bundleNumber = 1,
            totalBundles = 2,
            postalCode = "4060",
            city = "Kirke Såby",
            rows = listOf(
                DeliveryRow(
                    streetName = "Vellerupvej",
                    houseNumber = "5",
                    postalCode = "4060",
                    city = "Kirke Såby",
                    deliveries = mapOf(
                        DeliveryColumn.DEFAULT_NEWSPAPER_ID to true,
                        "newspaper_2" to false,
                        DeliveryColumn.DEFAULT_ADS_ID to true
                    )
                )
            )
        )
        val multiSession = DeliverySession(columns = multiCols, bundles = listOf(bundle2, bundle1))
        val multiCsv = CsvExporter.buildMultistopCsvText(multiSession)
        assertEquals(
            listOf(
                "Adresse;Roskilde Avis;Lejre Lokalavis;Reklamesæt;Henvendelse/Bemærkning",
                "Vellerupvej 5, 4060 Kirke Såby;Ja;Nej;Ja;",
                "Brohusvej 1, 4060 Kirke Såby;Ja;Ja;Nej;Henvendelse"
            ).joinToString("\n"),
            multiCsv
        )
        assertFalse(multiCsv.contains("500"))
    }
}
