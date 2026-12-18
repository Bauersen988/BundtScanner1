package com.example.myapplication.sheets

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.myapplication.model.DeliverySession
import java.io.File

object CsvExporter {

    /**
     * Generates plain semicolon-separated CSV text for pasting directly into
     * Multistop Navigation (combined street + postal code field, dynamic weekly
     * delivery columns, exact bundle/stop order, and NO internal route number).
     */
    fun buildMultistopCsvText(session: DeliverySession): String {
        val rows = session.toMultistopCsvRows()
        if (rows.size <= 1) return ""
        return rows.joinToString("\n") { row ->
            row.joinToString(";") { cell -> escapeCsvCell(cell, ';') }
        }
    }

    fun buildCsvContent(rows: List<List<String>>, delimiter: Char = ','): String {
        val sb = StringBuilder()
        // UTF-8 BOM ensures Danish characters (Æ, Ø, Å) open cleanly in Excel & Google Sheets
        sb.append('\uFEFF')
        for (row in rows) {
            sb.append(
                row.joinToString(delimiter.toString()) { cell ->
                    escapeCsvCell(cell, delimiter)
                }
            )
            sb.append("\r\n")
        }
        return sb.toString()
    }

    fun createShareIntent(
        context: Context,
        tabName: String,
        rows: List<List<String>>,
        delimiter: Char = ';'
    ): Intent {
        val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = tabName.replace(Regex("""[^A-Za-z0-9ÆØÅæøå_-]+"""), "_").ifBlank { "levering" }
        val file = File(exportsDir, "$safeName.csv")
        file.writeText(buildCsvContent(rows, delimiter), Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, tabName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun escapeCsvCell(value: String, delimiter: Char): String {
        val needsQuoting = value.contains(delimiter) ||
            value.contains('"') ||
            value.contains('\n') ||
            value.contains('\r')
        return if (needsQuoting) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }
}
