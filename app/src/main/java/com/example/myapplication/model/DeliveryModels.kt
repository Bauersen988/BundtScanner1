package com.example.myapplication.model

import java.util.Calendar
import java.util.UUID

enum class DeliveryColumnKind {
    NEWSPAPER,
    ADS,
    CUSTOM
}

data class DeliveryColumn(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: DeliveryColumnKind = DeliveryColumnKind.CUSTOM,
    val markerSymbol: String = ""
) {
    companion object {
        const val DEFAULT_NEWSPAPER_ID = "newspaper_1"
        const val DEFAULT_ADS_ID = "ads"
        const val DEFAULT_NEWSPAPER_NAME = "Avis 1"
        const val DEFAULT_ADS_NAME = "Reklamesæt"

        fun defaults(newspaperName: String = ""): List<DeliveryColumn> = listOf(
            DeliveryColumn(
                id = DEFAULT_NEWSPAPER_ID,
                name = newspaperName.trim().ifBlank { DEFAULT_NEWSPAPER_NAME },
                kind = DeliveryColumnKind.NEWSPAPER,
                markerSymbol = "A"
            ),
            DeliveryColumn(
                id = DEFAULT_ADS_ID,
                name = DEFAULT_ADS_NAME,
                kind = DeliveryColumnKind.ADS,
                markerSymbol = "R"
            )
        )
    }
}

data class DeliveryRow(
    val id: String = UUID.randomUUID().toString(),
    val streetName: String,
    val houseNumber: String,
    val postalCode: String,
    val city: String,
    val deliveries: Map<String, Boolean>,
    val note: String = "",
    val accessCode: String? = null,
    val namedAds: Boolean = false
) {
    val fullAddress: String
        get() = listOf(streetName.trim(), houseNumber.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    /**
     * Combined single-field address + postal code (+ city) for Multistop Navigation CSV export,
     * e.g. "Møldrupvej 21, 9520 Skørping" or "Møldrupvej 21, 9520".
     */
    val combinedAddressWithPostal: String
        get() {
            val postalAndCity = listOf(postalCode.trim(), city.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            return listOf(fullAddress, postalAndCity)
                .filter { it.isNotEmpty() }
                .joinToString(", ")
        }
}

data class ScannedBundle(
    val id: String = UUID.randomUUID().toString(),
    val routeNumber: String = "",
    val bundleNumber: Int = 0,
    val totalBundles: Int = 0,
    val postalCode: String = "",
    val city: String = "",
    val weightKg: String = "",
    val expectedNewspapersInBundle: Int? = null,
    val expectedAdsInBundle: Int? = null,
    val expectedDistinctNewspapers: Int? = null,
    val detectedColumns: List<DeliveryColumn> = emptyList(),
    val rows: List<DeliveryRow> = emptyList(),
    val rawOcrText: String = "",
    val scannedAtEpochMs: Long = System.currentTimeMillis()
) {
    fun bundleLabel(): String = when {
        bundleNumber > 0 && totalBundles > 0 -> "Bundt $bundleNumber af $totalBundles"
        bundleNumber > 0 -> "Bundt $bundleNumber"
        else -> "Bundt (ukendt nr.)"
    }
}

data class DeliverySession(
    val columns: List<DeliveryColumn> = DeliveryColumn.defaults(),
    val bundles: List<ScannedBundle> = emptyList(),
    val customTabName: String = ""
) {
    /**
     * Bundles sorted strictly by bundle number (1, 2, 3, ...),
     * placing bundles with unknown number (0) at the end in scan order.
     */
    val sortedBundles: List<ScannedBundle>
        get() = bundles.sortedWith(
            compareBy<ScannedBundle> { if (it.bundleNumber > 0) 0 else 1 }
                .thenBy { it.bundleNumber }
                .thenBy { it.scannedAtEpochMs }
        )

    /**
     * All delivery rows combined across all bundles in exact bundle order
     * and preserving each bundle's exact top-to-bottom street/house order.
     */
    val combinedRows: List<DeliveryRow>
        get() = sortedBundles.flatMap { it.rows }

    val primaryRouteNumber: String
        get() = sortedBundles.firstOrNull { it.routeNumber.isNotBlank() }?.routeNumber.orEmpty()

    val primaryPostalCode: String
        get() = sortedBundles.firstOrNull { it.postalCode.isNotBlank() }?.postalCode.orEmpty()

    val expectedTotalBundles: Int
        get() = sortedBundles.maxOfOrNull { it.totalBundles } ?: 0

    val missingBundleNumbers: List<Int>
        get() {
            val total = expectedTotalBundles
            if (total <= 1) return emptyList()
            val present = bundles.map { it.bundleNumber }.toSet()
            return (1..total).filter { it !in present }
        }

    fun suggestedTabName(weekNumber: Int = currentIsoWeekNumber()): String {
        if (customTabName.isNotBlank()) return customTabName.trim()
        val route = primaryRouteNumber
        return if (route.isNotBlank()) {
            "Rute $route - Uge $weekNumber"
        } else {
            "Uge $weekNumber"
        }
    }

    /**
     * Builds the exact 2D table for Google Sheets / CSV export:
     * Adresse | Postnummer | By | <variable delivery columns...> | Henvendelse/Bemærkning
     */
    fun toSpreadsheetRows(): List<List<String>> {
        val header = buildList {
            add("Adresse")
            add("Postnummer")
            add("By")
            columns.forEach { add(it.name) }
            add("Henvendelse/Bemærkning")
        }
        val body = combinedRows.map { row ->
            buildList {
                add(row.fullAddress)
                add(row.postalCode)
                add(row.city)
                columns.forEach { col ->
                    add(if (row.deliveries[col.id] == true) "Ja" else "Nej")
                }
                add(row.note)
            }
        }
        return listOf(header) + body
    }

    /**
     * Builds the dynamic semicolon-separated CSV rows for Multistop Navigation:
     * Adresse (combined street + postal code + city) ; <dynamic delivery columns...> ; Henvendelse/Bemærkning
     *
     * Preserves exact bundle & stop order and NEVER includes the internal route number.
     */
    fun toMultistopCsvRows(): List<List<String>> {
        val activeColumns = columns
        val includeNoteColumn = combinedRows.any { it.note.isNotBlank() }
        val header = buildList {
            add("Adresse")
            activeColumns.forEach { add(it.name) }
            if (includeNoteColumn) add("Henvendelse/Bemærkning")
        }
        val body = combinedRows.map { row ->
            buildList {
                add(row.combinedAddressWithPostal)
                activeColumns.forEach { col ->
                    add(if (row.deliveries[col.id] == true) "Ja" else "Nej")
                }
                if (includeNoteColumn) add(row.note)
            }
        }
        return listOf(header) + body
    }

    companion object {
        fun currentIsoWeekNumber(): Int {
            val cal = Calendar.getInstance().apply {
                firstDayOfWeek = Calendar.MONDAY
                minimalDaysInFirstWeek = 4
            }
            return cal.get(Calendar.WEEK_OF_YEAR)
        }
    }
}
