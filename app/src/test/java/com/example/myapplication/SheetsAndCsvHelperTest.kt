package com.example.myapplication

import com.example.myapplication.sheets.CsvExporter
import com.example.myapplication.sheets.GoogleSheetsClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetsAndCsvHelperTest {

    @Test
    fun extractsSpreadsheetIdFromUrlOrRawId() {
        assertEquals(
            "1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms",
            GoogleSheetsClient.extractSpreadsheetId(
                "https://docs.google.com/spreadsheets/d/1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms/edit#gid=0"
            )
        )
        assertEquals(
            "1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms",
            GoogleSheetsClient.extractSpreadsheetId("1BxiMVs0XRA5nFMdKvBdBZjgmUUqptlbs74OgvE2upms")
        )
        assertNull(GoogleSheetsClient.extractSpreadsheetId("not a url"))
        assertNull(GoogleSheetsClient.extractSpreadsheetId(""))
    }

    @Test
    fun sanitizesAndDeduplicatesTabNames() {
        assertEquals("Rute 86 - Uge 51", GoogleSheetsClient.sanitizeTabName("Rute 86 / Uge 51"))
        val existing = setOf("Rute 86 - Uge 51", "Rute 86 - Uge 51 (2)")
        assertEquals(
            "Rute 86 - Uge 51 (3)",
            GoogleSheetsClient.makeUniqueTabName("Rute 86 - Uge 51", existing)
        )
    }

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
}
