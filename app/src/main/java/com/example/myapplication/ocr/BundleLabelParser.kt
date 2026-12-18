package com.example.myapplication.ocr

import com.example.myapplication.data.DanishPostalCodes
import com.example.myapplication.model.DeliveryColumn
import com.example.myapplication.model.DeliveryColumnKind
import com.example.myapplication.model.DeliveryRow
import com.example.myapplication.model.ScannedBundle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure JVM bounding box representation so the spatial parser can be unit-tested
 * without requiring Android framework classes.
 */
data class OcrBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = max(0f, right - left)
    val height: Float get() = max(0f, bottom - top)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class OcrWord(
    val text: String,
    val box: OcrBox
)

data class OcrLine(
    val text: String,
    val box: OcrBox,
    val words: List<OcrWord> = emptyList()
)

data class OcrDocument(
    val width: Float,
    val height: Float,
    val lines: List<OcrLine>
)

/**
 * Optional metadata supplied by the user's active scanning session.
 * When [isCroppedAddressBlock] is true, the image is already tightly cropped to the
 * address frame so header parsing is bypassed and [postalCode]/[city]/[carryOverStreet]
 * are applied directly to every extracted address row.
 */
data class ScanMetadataOverride(
    val routeNumber: String = "",
    val postalCode: String = "",
    val city: String = "",
    val bundleNumber: Int = 0,
    val totalBundles: Int = 0,
    val carryOverStreet: String = "",
    val isCroppedAddressBlock: Boolean = false,
    val useStrictExistingColumns: Boolean = false
)

/**
 * Spatial parser tailored for Danish FK Distribution "Bundtoverligger" bundle labels.
 *
 * Detects how many delivery columns exist to the right of the addresses by clustering
 * the horizontal positions of marker letters/symbols (A = newspaper, R = ads, plus any
 * other delivery symbol in the grid, excluding far-right Adgange codes U/B/C/F/K/D).
 * Users can then freely name, add, reorder, or delete columns in the app.
 */
object BundleLabelParser {

    private val BUNDLE_REGEX = Regex("""(?i)BUNDT?\s*:?\s*(\d{1,2})\s*(?:AF|/|OF)\s*(\d{1,2})""")
    private val BUNDLE_STANDALONE_REGEX = Regex("""(?i)\b(\d{1,2})\s+AF\s+(\d{1,2})\b""")
    private val WEIGHT_REGEX = Regex("""(?i)V[ÆAE]+GT\s*:?\s*([\d.,]+\s*KG)""")
    private val POSTAL_CITY_REGEX = Regex("""\b(\d{4})\s+([A-ZÆØÅ][A-ZÆØÅa-zæøå\s-]{1,30})$""")
    private val FOUR_DIGITS_REGEX = Regex("""\b(\d{4})\b""")
    private val ROUTE_INLINE_REGEX = Regex("""(?i)\b(?:FK)?RUTE\s*:?\s*(\d{1,4})\b""")
    private val INT_REGEX = Regex("""\b(\d{1,4})\b""")
    private val BARCODE_TEXT_REGEX = Regex("""^[A-Z]?\d{8,}$""")
    private val HOUSE_NUMBER_PREFIX_REGEX = Regex("""^\d+[A-Za-z]?(?:\s|$|\()""")
    private val ACCESS_CODES = setOf("U", "B", "C", "F", "K", "D")

    private val LEGEND_PHRASES = listOf(
        "POSTKASSER",
        "BEKEY",
        "REKLAMESÆT",
        "REKLAMESAET",
        "REKLAMEBUNDT",
        "MED NAVN",
        "ADRESSEN SKAL",
        "MODTAGE AVIS",
        "AVIS(ER)",
        "ADGANGE",
        "LEVERINGSINSTRUKS",
        "ANTAL AF HVER",
        "ANTAL FORSKELLIGE",
        "ANTAL REKLAMES",
        "KØRELISTE",
        "KORELISTE",
        "POSTNR",
        "FKRUTE",
        "BUNDT",
        "VÆGT",
        "BUR:"
    )

    private val EXACT_HEADER_NOISE_WORDS = setOf(
        "RUTE", "FKRUTE", "POSTNR", "ONS-TOR", "MAN-TIR",
        "NAVN", "KUN", "MODTAGE", "AVISER", "AVIS(ER)", "UDE", "BEKEY"
    )

    fun parse(
        document: OcrDocument,
        existingColumns: List<DeliveryColumn> = DeliveryColumn.defaults(),
        metadataOverride: ScanMetadataOverride? = null
    ): ScannedBundle {
        val docLeft = document.lines.minOfOrNull { it.box.left } ?: 0f
        val docRight = document.lines.maxOfOrNull { it.box.right } ?: max(1f, document.width)
        val docTopAll = document.lines.minOfOrNull { it.box.top } ?: 0f
        val docBottomAll = document.lines.maxOfOrNull { it.box.bottom } ?: max(1f, document.height)
        val spanW = max(1f, docRight - docLeft)
        val spanH = max(1f, docBottomAll - docTopAll)

        val rawText = document.lines
            .sortedWith(compareBy<OcrLine> { it.box.top }.thenBy { it.box.left })
            .joinToString("\n") { line ->
                val xPct = (((line.box.left - docLeft) / spanW) * 100f).toInt().coerceIn(0, 100)
                val yPct = (((line.box.top - docTopAll) / spanH) * 100f).toInt().coerceIn(0, 100)
                "[$xPct%,$yPct%] ${line.text}"
            }

        val isCropped = metadataOverride?.isCroppedAddressBlock == true

        if (document.lines.isEmpty()) {
            val overridePost = metadataOverride?.postalCode?.trim().orEmpty()
            val overrideCity = metadataOverride?.city?.trim()?.ifBlank {
                DanishPostalCodes.cityForPostalCode(overridePost).orEmpty()
            }.orEmpty()
            return ScannedBundle(
                routeNumber = metadataOverride?.routeNumber?.trim().orEmpty(),
                bundleNumber = metadataOverride?.bundleNumber ?: 0,
                totalBundles = metadataOverride?.totalBundles ?: 0,
                postalCode = overridePost,
                city = overrideCity,
                rawOcrText = rawText
            )
        }

        val docTop = document.lines.minOf { it.box.top }
        val docBottom = document.lines.maxOf { it.box.bottom }
        val labelHeight = max(1f, docBottom - docTop)

        // 1. Parse header metadata unless the image is already cropped strictly to the address block
        val headerCutoffY = if (isCropped) {
            docTop - 1f
        } else {
            findHeaderCutoffY(document.lines, docTop, labelHeight)
        }
        val headerLines = if (isCropped) {
            emptyList()
        } else {
            document.lines.filter { it.box.centerY <= headerCutoffY + labelHeight * 0.03f }
        }

        val bundlePair = if (isCropped) 0 to 0 else parseBundleNumber(headerLines, docTop, labelHeight)
        val bundleNumber = metadataOverride?.bundleNumber?.takeIf { it > 0 } ?: bundlePair.first
        val totalBundles = metadataOverride?.totalBundles?.takeIf { it > 0 } ?: bundlePair.second
        val weightKg = if (isCropped) "" else parseWeight(headerLines)
        val postalCityPair = if (isCropped) "" to "" else parsePostalCodeAndCity(headerLines, labelHeight)
        val postalCode = metadataOverride?.postalCode?.trim()?.takeIf { it.isNotBlank() }
            ?: postalCityPair.first
        val labelCity = postalCityPair.second
        val resolvedCity = metadataOverride?.city?.trim()?.takeIf { it.isNotBlank() }
            ?: DanishPostalCodes.cityForPostalCode(postalCode)
            ?: labelCity.takeIf { it.isNotBlank() }?.let { DanishPostalCodes.toDanishTitleCase(it) }
            ?: ""
        val routeNumber = metadataOverride?.routeNumber?.trim()?.takeIf { it.isNotBlank() }
            ?: if (isCropped) "" else parseRouteNumber(headerLines, labelHeight)
        val expectedNewspapers = if (isCropped) null else parseSummaryCount(headerLines, listOf("AVIS TIL BUNDT", "HVER AVIS TIL BUNDT"))
        val expectedAds = if (isCropped) null else parseSummaryCount(headerLines, listOf("REKLAMESÆT I BUNDT", "REKLAMESAET I BUNDT", "REKLAMES"))
        val expectedDistinct = if (isCropped) null else parseSummaryCount(headerLines, listOf("FORSKELLIGE AVISER"))

        // 2. Collect table words below the header
        val tableWords = extractTableWords(
            lines = document.lines,
            headerCutoffY = headerCutoffY
        )

        // 3. Determine accurate table horizontal bounds
        val tableBounds = if (isCropped) {
            val minX = tableWords.minOfOrNull { it.box.left } ?: docLeft
            val maxX = tableWords.maxOfOrNull { it.box.right } ?: docRight
            minX to maxX
        } else {
            computeTableHorizontalBounds(document.lines, headerLines, tableWords)
        }
        val tableLeft = tableBounds.first
        val tableRight = tableBounds.second
        val tableWidth = max(1f, tableRight - tableLeft)

        val bandCount = if (isCropped) {
            detectBandCountForCrop(tableWords, tableLeft, tableWidth)
        } else {
            detectBandCount(headerLines, tableWords, tableLeft, tableWidth)
        }
        val bandWidth = tableWidth / bandCount

        // 4. First pass across bands (0 -> 1 -> 2): extract address stops + raw marker hits
        val rawStops = mutableListOf<RawStop>()
        var currentStreet = metadataOverride?.carryOverStreet?.trim().orEmpty()

        for (bandIndex in 0 until bandCount) {
            val bandLeft = tableLeft + bandIndex * bandWidth
            val bandRight = bandLeft + bandWidth

            val wordsInBand = tableWords.filter { word ->
                val cx = word.box.centerX
                when (bandIndex) {
                    0 -> cx < bandRight
                    bandCount - 1 -> cx >= bandLeft
                    else -> cx >= bandLeft && cx < bandRight
                }
            }

            if (wordsInBand.isEmpty()) continue

            val bandResult = extractRawStopsInBand(
                wordsInBand = wordsInBand,
                bandLeft = bandLeft,
                bandWidth = bandWidth,
                initialStreet = currentStreet,
                isCroppedAddressBlock = isCropped
            )
            currentStreet = bandResult.endingStreet
            rawStops += bandResult.stops
        }

        // 5. Resolve delivery columns: either strictly use the user's configured week columns
        // or auto-detect columns from marker X-positions.
        val useStrictCols = metadataOverride?.useStrictExistingColumns == true && existingColumns.isNotEmpty()
        val resolvedSlots = if (useStrictCols) {
            resolveStrictUserColumns(rawStops, existingColumns)
        } else {
            detectAndResolveColumns(
                rawStops = rawStops,
                expectedDistinctNewspapers = expectedDistinct,
                existingColumns = existingColumns
            )
        }
        val detectedColumns = resolvedSlots.map { it.column }

        // 6. Map each stop's marker hits to the resolved columns
        val parsedRows = rawStops.map { stop ->
            val deliveries = mapStopHitsToDeliveries(
                stop = stop,
                resolvedSlots = resolvedSlots,
                existingColumns = existingColumns,
                strictUserColumns = useStrictCols
            )
            DeliveryRow(
                streetName = stop.streetName,
                houseNumber = stop.houseNumber,
                postalCode = postalCode,
                city = resolvedCity,
                deliveries = deliveries,
                note = "",
                accessCode = stop.accessCode,
                namedAds = stop.namedAds
            )
        }

        return ScannedBundle(
            routeNumber = routeNumber,
            bundleNumber = bundleNumber,
            totalBundles = totalBundles,
            postalCode = postalCode,
            city = resolvedCity,
            weightKg = weightKg,
            expectedNewspapersInBundle = expectedNewspapers,
            expectedAdsInBundle = expectedAds,
            expectedDistinctNewspapers = expectedDistinct,
            detectedColumns = detectedColumns,
            rows = parsedRows,
            rawOcrText = rawText
        )
    }

    private data class MarkerHit(
        val symbol: Char,
        val localX: Float
    )

    private data class RawStop(
        val streetName: String,
        val houseNumber: String,
        val hits: List<MarkerHit>,
        val hasStar: Boolean,
        val namedAds: Boolean,
        val accessCode: String?
    )

    private data class BandExtractResult(
        val stops: List<RawStop>,
        val endingStreet: String
    )

    private data class AddressRowCluster(
        val anchorY: Float,
        val top: Float,
        val bottom: Float,
        val words: List<OcrWord>,
        val text: String
    )

    private data class ResolvedColumnSlot(
        val column: DeliveryColumn,
        val meanLocalX: Float,
        val symbol: Char
    )

    private fun extractRawStopsInBand(
        wordsInBand: List<OcrWord>,
        bandLeft: Float,
        bandWidth: Float,
        initialStreet: String,
        isCroppedAddressBlock: Boolean = false
    ): BandExtractResult {
        val safeBandW = max(1f, bandWidth)
        // In cropped address-block mode, adapt the address/marker split dynamically to the framed region
        val markerSplitX = if (isCroppedAddressBlock) {
            val rightPureMarkers = wordsInBand.filter { word ->
                val lx = (word.box.centerX - bandLeft) / safeBandW
                lx >= 0.42f && isPureMarkerText(word.text) && word.text.trim().uppercase() !in ACCESS_CODES
            }
            if (rightPureMarkers.isNotEmpty()) {
                val minMarkerLeft = rightPureMarkers.minOf { (it.box.left - bandLeft) / safeBandW }
                (minMarkerLeft - 0.03f).coerceIn(0.42f, 0.72f)
            } else {
                0.54f
            }
        } else {
            0.54f
        }

        val leftCandidates = wordsInBand.filter {
            val lx = (it.box.centerX - bandLeft) / safeBandW
            lx < markerSplitX + 0.02f && !isPureMarkerText(it.text)
        }
        val heights = (leftCandidates.ifEmpty { wordsInBand })
            .map { it.box.height }
            .filter { it > 0f }
            .sorted()
        val medianAddrHeight = heights.getOrElse(heights.size / 2) { 14f }

        val addressWords = mutableListOf<OcrWord>()
        val singleRowMarkers = mutableListOf<OcrWord>()
        val verticalMarkerSpans = mutableListOf<OcrWord>()

        for (word in wordsInBand) {
            val localX = (word.box.centerX - bandLeft) / safeBandW
            val cleaned = word.text.trim()
            val isMarkerZone = localX >= markerSplitX
            val isPureMarker = isPureMarkerText(cleaned)

            if (isMarkerZone) {
                if (word.box.height > medianAddrHeight * 1.9f &&
                    word.box.height > word.box.width * 1.5f &&
                    isStackedMarkerText(cleaned)
                ) {
                    verticalMarkerSpans += word
                } else if (isPureMarker || cleaned.length <= 10) {
                    singleRowMarkers += word
                }
            } else {
                if (isPureMarker && localX >= 0.45f) {
                    if (word.box.height > medianAddrHeight * 1.9f &&
                        word.box.height > word.box.width * 1.5f &&
                        isStackedMarkerText(cleaned)
                    ) {
                        verticalMarkerSpans += word
                    } else {
                        singleRowMarkers += word
                    }
                } else if (word.box.height <= medianAddrHeight * 2.4f) {
                    addressWords += word
                }
            }
        }

        if (addressWords.isEmpty()) {
            return BandExtractResult(emptyList(), initialStreet)
        }

        val addressRows = clusterAddressWords(addressWords, medianAddrHeight)
            .filterNot { isLegendOrNoiseLine(it.text) }

        if (addressRows.isEmpty()) {
            return BandExtractResult(emptyList(), initialStreet)
        }

        val rowSpacings = addressRows.zipWithNext { a, b -> b.anchorY - a.anchorY }
            .filter { it > 2f }
            .sorted()
        val medianRowSpacing = rowSpacings.getOrElse(rowSpacings.size / 2) { medianAddrHeight * 1.35f }
        val maxMarkerMatchDist = max(medianRowSpacing * 0.68f, medianAddrHeight * 1.15f)

        val markersByRowIndex = Array(addressRows.size) { mutableListOf<OcrWord>() }
        for (marker in singleRowMarkers) {
            var bestIdx = -1
            var bestDist = Float.MAX_VALUE
            for (i in addressRows.indices) {
                val dist = abs(marker.box.centerY - addressRows[i].anchorY)
                if (dist < bestDist) {
                    bestDist = dist
                    bestIdx = i
                }
            }
            if (bestIdx >= 0 && bestDist <= maxMarkerMatchDist) {
                markersByRowIndex[bestIdx] += marker
            }
        }

        val spanPadding = medianAddrHeight * 0.45f
        for (span in verticalMarkerSpans) {
            for (i in addressRows.indices) {
                val rowY = addressRows[i].anchorY
                if (rowY >= span.box.top - spanPadding && rowY <= span.box.bottom + spanPadding) {
                    markersByRowIndex[i] += span
                }
            }
        }

        var currentStreet = initialStreet
        val stops = mutableListOf<RawStop>()

        for (i in addressRows.indices) {
            val rowCluster = addressRows[i]
            val addressText = stripTrailingInlineMarkerIfNeeded(rowCluster.text, markersByRowIndex[i], rowCluster)
            if (addressText.isBlank()) continue

            val extracted = extractRowMarkerHits(
                markerTokens = markersByRowIndex[i],
                bandLeft = bandLeft,
                bandWidth = bandWidth
            )
            val hasAnyDelivery = extracted.hits.isNotEmpty() || extracted.hasStar || extracted.namedAds

            if (isStreetNameCandidate(addressText) && !hasAnyDelivery) {
                currentStreet = DanishPostalCodes.toDanishTitleCase(addressText)
                continue
            }

            val isHouseCandidate = HOUSE_NUMBER_PREFIX_REGEX.containsMatchIn(addressText) ||
                Regex("""^[A-ZÆØÅa-zæøå.\-\s]{3,}?\s+\d+.*$""").matches(addressText)

            if (!isHouseCandidate) {
                if (isStreetNameCandidate(addressText)) {
                    currentStreet = DanishPostalCodes.toDanishTitleCase(addressText)
                }
                continue
            }

            if (currentStreet.isBlank() && HOUSE_NUMBER_PREFIX_REGEX.containsMatchIn(addressText) && !hasAnyDelivery) {
                continue
            }

            if (!hasAnyDelivery) {
                val nextText = addressRows.getOrNull(i + 1)?.text.orEmpty()
                if (nextText.startsWith("$addressText (", ignoreCase = true)) {
                    continue
                }
            }

            val split = splitStreetAndHouseIfCombined(addressText, currentStreet)
            val resolvedStreet = split.first
            val resolvedHouse = split.second
            if (resolvedStreet.isBlank() && resolvedHouse.isBlank()) continue

            stops += RawStop(
                streetName = resolvedStreet,
                houseNumber = resolvedHouse,
                hits = extracted.hits,
                hasStar = extracted.hasStar,
                namedAds = extracted.namedAds,
                accessCode = extracted.accessCode
            )
        }

        return BandExtractResult(stops = stops, endingStreet = currentStreet)
    }

    private data class RowMarkerExtraction(
        val hits: List<MarkerHit>,
        val hasStar: Boolean,
        val namedAds: Boolean,
        val accessCode: String?
    )

    private fun extractRowMarkerHits(
        markerTokens: List<OcrWord>,
        bandLeft: Float,
        bandWidth: Float
    ): RowMarkerExtraction {
        if (markerTokens.isEmpty()) {
            return RowMarkerExtraction(emptyList(), hasStar = false, namedAds = false, accessCode = null)
        }

        var hasStar = false
        var namedAds = false
        var accessCode: String? = null
        val hits = mutableListOf<MarkerHit>()
        val safeBandW = max(1f, bandWidth)

        for (token in markerTokens) {
            val localCenterX = (token.box.centerX - bandLeft) / safeBandW
            val localLeftX = (token.box.left - bandLeft) / safeBandW
            val localRightX = (token.box.right - bandLeft) / safeBandW
            val raw = normalizeMarkerSymbols(token.text).replace(" ", "")
            if (raw.isEmpty()) continue

            // Rightmost column in each FK band is "Adgange" (U, B, C, F, K, D)
            if (localCenterX >= 0.84f && raw.all { it.toString() in ACCESS_CODES }) {
                accessCode = raw.first().toString()
                continue
            }

            if ('*' in raw) hasStar = true
            if ('+' in raw) namedAds = true

            // Delivery symbols: letters (A, R, or other delivery column letters) or standalone symbols
            val symbols = raw.filter { it.isLetter() }
            if (symbols.isEmpty()) continue

            // Vertically stacked span (taller than wide, e.g. "RRRRRR" spanning multiple rows)
            // -> collapse unique symbols at this column X
            val isVerticallyStacked = token.box.height > token.box.width * 1.5f && symbols.length >= 2
            if (isVerticallyStacked) {
                if (symbols.all { it == 'A' || it == 'R' }) {
                    if ('A' in symbols) hits += MarkerHit('A', localCenterX)
                    if ('R' in symbols) hits += MarkerHit('R', localCenterX)
                }
                continue
            }

            // Single-row horizontal token (e.g. "A", "R", "*A", "AR", "AAAR", "*AAA", "AAAAR", "+R", "S")
            if (symbols.length > 10) continue
            if (raw in ACCESS_CODES && localCenterX >= 0.78f) {
                accessCode = raw
                continue
            }

            // Spread characters evenly across the token's horizontal span so "AR" or "AAR"
            // yields distinct localX positions for each column!
            val charCount = raw.length
            val tokenSpan = max(0.02f, localRightX - localLeftX)
            for (idx in raw.indices) {
                val ch = raw[idx]
                if (!ch.isLetter()) continue
                val posRatio = (idx + 0.5f) / charCount
                val charLocalX = localLeftX + tokenSpan * posRatio
                hits += MarkerHit(ch, charLocalX)
            }
        }

        // "*" explicitly means "only newspaper, no ads"
        val filteredHits = if (hasStar && !namedAds) {
            hits.filterNot { it.symbol == 'R' }
        } else {
            hits
        }

        return RowMarkerExtraction(
            hits = filteredHits,
            hasStar = hasStar,
            namedAds = namedAds,
            accessCode = accessCode
        )
    }

    /**
     * Clusters all detected marker hits to the right of the addresses by horizontal position
     * (localX) to determine exactly how many delivery columns exist on the label, then maps
     * them to existing user-named columns or creates neutral placeholders ("Avis 1", "Reklamesæt", ...).
     */
    private fun detectAndResolveColumns(
        rawStops: List<RawStop>,
        expectedDistinctNewspapers: Int?,
        existingColumns: List<DeliveryColumn>
    ): List<ResolvedColumnSlot> {
        val allHits = rawStops.flatMap { it.hits }
        val rHits = allHits.filter { it.symbol == 'R' }

        // Cluster non-R symbols by localX, ensuring two hits from the SAME stop never collapse into one slot
        data class XCluster(
            val symbolCounts: MutableMap<Char, Int>,
            val xs: MutableList<Float>
        ) {
            val meanX: Float get() = xs.average().toFloat()
            val dominantSymbol: Char get() = symbolCounts.maxByOrNull { it.value }?.key ?: 'A'
        }

        val clusters = mutableListOf<XCluster>()
        val xClusterTolerance = 0.032f

        for (stop in rawStops) {
            val stopNonR = stop.hits.filter { it.symbol != 'R' }.sortedBy { it.localX }
            val usedClusterIndices = mutableSetOf<Int>()
            for (hit in stopNonR) {
                var bestIdx = -1
                var bestDist = Float.MAX_VALUE
                for (cIdx in clusters.indices) {
                    if (cIdx in usedClusterIndices) continue
                    val sameSymbol = clusters[cIdx].dominantSymbol == hit.symbol
                    val dist = abs(hit.localX - clusters[cIdx].meanX)
                    val tol = if (sameSymbol) xClusterTolerance else xClusterTolerance * 0.6f
                    if (dist <= tol && dist < bestDist) {
                        bestDist = dist
                        bestIdx = cIdx
                    }
                }
                if (bestIdx >= 0) {
                    clusters[bestIdx].xs += hit.localX
                    clusters[bestIdx].symbolCounts[hit.symbol] =
                        (clusters[bestIdx].symbolCounts[hit.symbol] ?: 0) + 1
                    usedClusterIndices += bestIdx
                } else {
                    clusters += XCluster(
                        symbolCounts = mutableMapOf(hit.symbol to 1),
                        xs = mutableListOf(hit.localX)
                    )
                    usedClusterIndices += clusters.lastIndex
                }
            }
        }

        // Add the R (Reklamesæt) cluster if any R hits or namedAds were seen
        val hasAnyAds = rHits.isNotEmpty() || rawStops.any { it.namedAds }
        val rMeanX = if (rHits.isNotEmpty()) rHits.map { it.localX }.average().toFloat() else 0.70f

        // Build provisional raw slots sorted left-to-right by meanX
        data class RawSlot(val meanX: Float, val symbol: Char, val kind: DeliveryColumnKind)

        val rawSlots = mutableListOf<RawSlot>()
        for (c in clusters) {
            val sym = c.dominantSymbol
            val kind = if (sym == 'A') DeliveryColumnKind.NEWSPAPER else DeliveryColumnKind.CUSTOM
            rawSlots += RawSlot(c.meanX, sym, kind)
        }
        if (hasAnyAds) {
            rawSlots += RawSlot(rMeanX, 'R', DeliveryColumnKind.ADS)
        }

        // Cross-check with "Antal forskellige aviser" in header if present
        val detectedNewspaperCount = rawSlots.count { it.kind == DeliveryColumnKind.NEWSPAPER }
        val neededNewspapers = (expectedDistinctNewspapers ?: 0) - detectedNewspaperCount
        if (neededNewspapers > 0) {
            val baseX = (rawSlots.maxOfOrNull { it.meanX } ?: 0.64f) + 0.05f
            for (extra in 0 until neededNewspapers) {
                rawSlots += RawSlot(baseX + extra * 0.05f, 'A', DeliveryColumnKind.NEWSPAPER)
            }
        }

        // If no symbols were detected at all, fall back to existing columns cleanly
        if (rawSlots.isEmpty()) {
            return existingColumns.mapIndexed { idx, col ->
                val sym = when {
                    col.markerSymbol.isNotBlank() -> col.markerSymbol.first()
                    col.kind == DeliveryColumnKind.ADS -> 'R'
                    else -> 'A'
                }
                ResolvedColumnSlot(col, meanLocalX = 0.64f + idx * 0.05f, symbol = sym)
            }
        }

        val sortedRawSlots = rawSlots.sortedBy { it.meanX }

        // Match detected slots against existing columns by kind (preserving user's custom column names!)
        val existingNewspapers = existingColumns.filter { it.kind == DeliveryColumnKind.NEWSPAPER }
        val existingAds = existingColumns.filter { it.kind == DeliveryColumnKind.ADS }
        val existingCustom = existingColumns.filter { it.kind == DeliveryColumnKind.CUSTOM }

        var newspaperIdx = 0
        var adsIdx = 0
        var customIdx = 0

        return sortedRawSlots.map { slot ->
            val column = when (slot.kind) {
                DeliveryColumnKind.NEWSPAPER -> {
                    val existing = existingNewspapers.getOrNull(newspaperIdx)
                    newspaperIdx++
                    existing?.copy(markerSymbol = "A") ?: DeliveryColumn(
                        id = if (newspaperIdx == 1) DeliveryColumn.DEFAULT_NEWSPAPER_ID else "newspaper_$newspaperIdx",
                        name = "Avis $newspaperIdx",
                        kind = DeliveryColumnKind.NEWSPAPER,
                        markerSymbol = "A"
                    )
                }
                DeliveryColumnKind.ADS -> {
                    val existing = existingAds.getOrNull(adsIdx)
                    adsIdx++
                    existing?.copy(markerSymbol = "R") ?: DeliveryColumn(
                        id = if (adsIdx == 1) DeliveryColumn.DEFAULT_ADS_ID else "ads_$adsIdx",
                        name = DeliveryColumn.DEFAULT_ADS_NAME,
                        kind = DeliveryColumnKind.ADS,
                        markerSymbol = "R"
                    )
                }
                DeliveryColumnKind.CUSTOM -> {
                    val existing = existingCustom.getOrNull(customIdx)
                    customIdx++
                    existing?.copy(markerSymbol = slot.symbol.toString()) ?: DeliveryColumn(
                        id = "custom_${slot.symbol.lowercaseChar()}_$customIdx",
                        name = "Levering $customIdx (${slot.symbol})",
                        kind = DeliveryColumnKind.CUSTOM,
                        markerSymbol = slot.symbol.toString()
                    )
                }
            }
            ResolvedColumnSlot(column = column, meanLocalX = slot.meanX, symbol = slot.symbol)
        }
    }

    /**
     * Maps the user's manually configured weekly columns (e.g. ["Vores samfund", "Specialavis"] + "Reklamesæt")
     * onto evenly-spaced physical X-slots inferred from observed A/R marker coordinates in this scan,
     * eliminating phantom extra columns caused by OCR noise or partial crops.
     */
    private fun resolveStrictUserColumns(
        rawStops: List<RawStop>,
        userColumns: List<DeliveryColumn>
    ): List<ResolvedColumnSlot> {
        val allHits = rawStops.flatMap { it.hits }
        val aHitsX = allHits.filter { it.symbol == 'A' }.map { it.localX }.sorted()
        val rHitsX = allHits.filter { it.symbol == 'R' }.map { it.localX }.sorted()

        val newspaperCols = userColumns.filter { it.kind != DeliveryColumnKind.ADS }
        val adsCols = userColumns.filter { it.kind == DeliveryColumnKind.ADS }

        val rMeanX = if (rHitsX.isNotEmpty()) rHitsX.average().toFloat() else 0.80f

        // Compute expected evenly-spaced X centers for the N user-defined newspaper columns
        val newspaperSlotXs: List<Float> = when (newspaperCols.size) {
            0 -> emptyList()
            1 -> {
                val center = if (aHitsX.isNotEmpty()) aHitsX.average().toFloat() else (rMeanX - 0.06f)
                listOf(center)
            }
            else -> {
                val minA = if (aHitsX.size >= 2) {
                    aHitsX[(aHitsX.size * 0.05f).toInt().coerceIn(0, aHitsX.lastIndex)]
                } else {
                    (rMeanX - 0.055f * newspaperCols.size).coerceAtLeast(0.55f)
                }
                val maxA = if (aHitsX.size >= 2) {
                    aHitsX[(aHitsX.size * 0.95f).toInt().coerceIn(0, aHitsX.lastIndex)]
                } else {
                    (rMeanX - 0.055f).coerceAtLeast(minA + 0.05f)
                }
                val span = max(maxA - minA, 0.045f * (newspaperCols.size - 1))
                val step = span / (newspaperCols.size - 1)
                List(newspaperCols.size) { idx -> minA + idx * step }
            }
        }

        val newspaperSlotById = newspaperCols.mapIndexed { idx, col ->
            col.id to ResolvedColumnSlot(
                column = col,
                meanLocalX = newspaperSlotXs[idx],
                symbol = 'A'
            )
        }.toMap()

        val adsSlotById = adsCols.mapIndexed { idx, col ->
            col.id to ResolvedColumnSlot(
                column = col,
                meanLocalX = rMeanX + idx * 0.05f,
                symbol = 'R'
            )
        }.toMap()

        return userColumns.mapNotNull { col ->
            newspaperSlotById[col.id] ?: adsSlotById[col.id]
        }
    }

    private fun mapStopHitsToDeliveries(
        stop: RawStop,
        resolvedSlots: List<ResolvedColumnSlot>,
        existingColumns: List<DeliveryColumn>,
        strictUserColumns: Boolean = false
    ): Map<String, Boolean> {
        val allColIds = if (strictUserColumns) {
            existingColumns.map { it.id }
        } else {
            (existingColumns.map { it.id } + resolvedSlots.map { it.column.id }).distinct()
        }
        val deliveries = allColIds.associateWith { false }.toMutableMap()

        val adsSlot = resolvedSlots.firstOrNull { it.column.kind == DeliveryColumnKind.ADS }
        val nonAdsSlots = resolvedSlots.filter { it.column.kind != DeliveryColumnKind.ADS }

        if (strictUserColumns) {
            // In strict user-column mode, ignore stray non-A/non-R OCR artifacts from grid lines
            val aHits = stop.hits.filter { it.symbol == 'A' }.sortedBy { it.localX }
            val hasR = stop.hits.any { it.symbol == 'R' } || stop.namedAds

            if (hasR && adsSlot != null) {
                deliveries[adsSlot.column.id] = true
            }

            if (nonAdsSlots.isNotEmpty()) {
                when {
                    nonAdsSlots.size == 1 && (aHits.isNotEmpty() || stop.hasStar) -> {
                        deliveries[nonAdsSlots.first().column.id] = true
                    }
                    aHits.size >= nonAdsSlots.size -> {
                        // Row has an 'A' for every configured newspaper column (e.g. "AAAR" / "*AAA" for 3 newspapers)
                        nonAdsSlots.forEach { slot -> deliveries[slot.column.id] = true }
                    }
                    aHits.isNotEmpty() -> {
                        // Partial newspaper hits (e.g. 1 of 3 newspapers): assign each hit to its nearest X-slot
                        val usedIds = mutableSetOf<String>()
                        for (hit in aHits) {
                            val best = nonAdsSlots
                                .filter { it.column.id !in usedIds }
                                .minByOrNull { abs(hit.localX - it.meanLocalX) }
                            if (best != null) {
                                deliveries[best.column.id] = true
                                usedIds += best.column.id
                            }
                        }
                    }
                    stop.hasStar -> {
                        // '*' without OCR-recognized 'A' still means newspaper(s) only
                        nonAdsSlots.forEach { slot -> deliveries[slot.column.id] = true }
                    }
                }
            }

            if (stop.hasStar && !stop.namedAds && adsSlot != null) {
                deliveries[adsSlot.column.id] = false
            }
            return deliveries
        }

        val usedSlotIds = mutableSetOf<String>()
        for (hit in stop.hits) {
            if (hit.symbol == 'R') {
                adsSlot?.let { deliveries[it.column.id] = true }
                continue
            }

            // Prefer matching same symbol & closest X among unused slots
            val candidates = nonAdsSlots.filter { it.column.id !in usedSlotIds }
                .ifEmpty { nonAdsSlots }

            val bestSlot = candidates.minByOrNull { slot ->
                val symbolPenalty = if (slot.symbol == hit.symbol) 0f else 0.20f
                abs(hit.localX - slot.meanLocalX) + symbolPenalty
            }
            if (bestSlot != null) {
                deliveries[bestSlot.column.id] = true
                usedSlotIds += bestSlot.column.id
            }
        }

        // "*" without a recognized 'A' still indicates the primary newspaper slot
        if (stop.hasStar && stop.hits.none { it.symbol == 'A' }) {
            nonAdsSlots.firstOrNull { it.column.kind == DeliveryColumnKind.NEWSPAPER }
                ?.let { deliveries[it.column.id] = true }
        }
        // "+" without a recognized 'R' still indicates the ads slot
        if (stop.namedAds && adsSlot != null) {
            deliveries[adsSlot.column.id] = true
        }
        // "*" without "+" ensures ads = false
        if (stop.hasStar && !stop.namedAds && adsSlot != null) {
            deliveries[adsSlot.column.id] = false
        }

        return deliveries
    }

    private fun clusterAddressWords(
        words: List<OcrWord>,
        medianHeight: Float
    ): List<AddressRowCluster> {
        val yTolerance = max(medianHeight * 0.52f, 5f)
        val sortedByY = words.sortedBy { it.box.centerY }
        val clusters = mutableListOf<MutableList<OcrWord>>()
        val anchorYs = mutableListOf<Float>()

        for (word in sortedByY) {
            val lastIdx = clusters.lastIndex
            if (lastIdx >= 0 && abs(word.box.centerY - anchorYs[lastIdx]) <= yTolerance) {
                clusters[lastIdx].add(word)
            } else {
                clusters.add(mutableListOf(word))
                anchorYs.add(word.box.centerY)
            }
        }

        return clusters.mapIndexed { idx, rowWords ->
            val sortedLeft = rowWords.sortedBy { it.box.left }
            AddressRowCluster(
                anchorY = anchorYs[idx],
                top = sortedLeft.minOf { it.box.top },
                bottom = sortedLeft.maxOf { it.box.bottom },
                words = sortedLeft,
                text = sortedLeft.joinToString(" ") { it.text.trim() }.trim()
            )
        }
    }

    private fun stripTrailingInlineMarkerIfNeeded(
        text: String,
        rowMarkers: MutableList<OcrWord>,
        cluster: AddressRowCluster
    ): String {
        val tokens = cluster.words
        if (tokens.size >= 2 && isPureMarkerText(tokens.last().text)) {
            rowMarkers += tokens.last()
            return tokens.dropLast(1).joinToString(" ") { it.text.trim() }.trim()
        }
        return text
    }

    private fun computeTableHorizontalBounds(
        allLines: List<OcrLine>,
        headerLines: List<OcrLine>,
        tableWords: List<OcrWord>
    ): Pair<Float, Float> {
        val leftAnchors = headerLines.filter { line ->
            val u = line.text.uppercase()
            u.startsWith("ID:") || u.contains("ANTAL AF HVER") || u.contains("ANTAL REKLAMES") || u.contains("LEVERINGSINSTRUKS")
        }.map { it.box.left }

        val rightAnchors = headerLines.filter { line ->
            val u = line.text.uppercase()
            u.contains("BUNDT") || u.contains("FKRUTE")
        }.map { it.box.right }

        val tableMinX = tableWords.minOfOrNull { it.box.left } ?: allLines.minOf { it.box.left }
        val tableMaxX = tableWords.maxOfOrNull { it.box.right } ?: allLines.maxOf { it.box.right }

        val left = if (leftAnchors.isNotEmpty()) {
            min(leftAnchors.min(), tableMinX)
        } else {
            tableMinX
        }
        val right = if (rightAnchors.isNotEmpty()) {
            max(rightAnchors.max(), tableMaxX)
        } else {
            tableMaxX
        }
        return left to right
    }

    private fun findHeaderCutoffY(
        lines: List<OcrLine>,
        labelTop: Float,
        labelHeight: Float
    ): Float {
        val summaryBottom = lines
            .filter { line ->
                val upper = line.text.uppercase()
                upper.contains("ANTAL REKLAMES") ||
                    upper.contains("ANTAL AF HVER AVIS TIL BUNDT") ||
                    upper.contains("ANTAL FORSKELLIGE")
            }
            .maxOfOrNull { it.box.bottom }

        if (summaryBottom != null) {
            return summaryBottom
        }

        val korelisteBottom = lines
            .filter { line ->
                val upper = line.text.uppercase()
                upper.contains("KØRELISTE") || upper.contains("KORELISTE") || upper.contains("KL-")
            }
            .maxOfOrNull { it.box.bottom }

        if (korelisteBottom != null) {
            return korelisteBottom + labelHeight * 0.08f
        }

        val hasAnyHeader = lines.any { line ->
            val u = line.text.uppercase()
            u.contains("BUNDT") || u.contains("POSTNR") || u.contains("VÆGT") || u.contains("RUTE")
        }
        return if (hasAnyHeader) labelTop + labelHeight * 0.36f else labelTop - 1f
    }

    private fun parseBundleNumber(
        headerLines: List<OcrLine>,
        labelTop: Float,
        labelHeight: Float
    ): Pair<Int, Int> {
        for (line in headerLines) {
            BUNDLE_REGEX.find(line.text)?.let { m ->
                val num = m.groupValues[1].toIntOrNull() ?: 0
                val total = m.groupValues[2].toIntOrNull() ?: 0
                if (num > 0 && total >= num) return num to total
            }
        }
        val topCutoff = labelTop + labelHeight * 0.16f
        for (line in headerLines.filter { it.box.centerY <= topCutoff }) {
            BUNDLE_STANDALONE_REGEX.find(line.text)?.let { m ->
                val num = m.groupValues[1].toIntOrNull() ?: 0
                val total = m.groupValues[2].toIntOrNull() ?: 0
                if (num > 0 && total >= num) return num to total
            }
        }
        return 0 to 0
    }

    private fun parseWeight(headerLines: List<OcrLine>): String {
        for (line in headerLines) {
            WEIGHT_REGEX.find(line.text)?.let { m ->
                return m.groupValues[1].trim().uppercase()
            }
        }
        return ""
    }

    private fun parsePostalCodeAndCity(
        headerLines: List<OcrLine>,
        labelHeight: Float
    ): Pair<String, String> {
        var postNr = ""
        var cityFromLabel = ""

        val postNrLabel = headerLines.firstOrNull { it.text.uppercase().contains("POSTNR") }
        if (postNrLabel != null) {
            FOUR_DIGITS_REGEX.find(postNrLabel.text)?.let { m ->
                postNr = m.groupValues[1]
            }
            if (postNr.isEmpty()) {
                val below = findNearestValueBelow(
                    anchor = postNrLabel.box,
                    candidates = headerLines,
                    maxVerticalGap = labelHeight * 0.10f
                ) { line -> FOUR_DIGITS_REGEX.find(line.text)?.groupValues?.get(1) }
                if (below != null) postNr = below
            }
        }

        for (line in headerLines) {
            val match = POSTAL_CITY_REGEX.find(line.text.trim())
            if (match != null) {
                val candidatePost = match.groupValues[1]
                val candidateCity = match.groupValues[2].trim()
                if (candidateCity.none { it.isDigit() } && !candidateCity.uppercase().contains("ONS-TOR")) {
                    if (postNr.isEmpty()) postNr = candidatePost
                    if (postNr == candidatePost || cityFromLabel.isEmpty()) {
                        cityFromLabel = candidateCity
                    }
                }
            }
        }

        return postNr to cityFromLabel
    }

    private fun parseRouteNumber(headerLines: List<OcrLine>, labelHeight: Float): String {
        for (line in headerLines) {
            ROUTE_INLINE_REGEX.find(line.text)?.let { m ->
                return m.groupValues[1]
            }
        }

        val routeLabels = headerLines.filter { line ->
            val u = line.text.trim().uppercase()
            u == "RUTE" || u == "FKRUTE" || u.endsWith(" RUTE") || u.endsWith(" FKRUTE")
        }

        for (label in routeLabels) {
            val below = findNearestValueBelow(
                anchor = label.box,
                candidates = headerLines,
                maxVerticalGap = labelHeight * 0.10f
            ) { candidate ->
                val trimmed = candidate.text.trim()
                if (trimmed.matches(Regex("""^\d{1,4}$"""))) trimmed else null
            }
            if (below != null) return below
        }

        val allWords = headerLines.flatMap { line ->
            line.words.ifEmpty { listOf(OcrWord(line.text, line.box)) }
        }
        val routeWord = allWords.firstOrNull {
            val u = it.text.trim().uppercase()
            u == "RUTE" || u == "FKRUTE"
        }
        if (routeWord != null) {
            val belowWord = allWords
                .filter { word ->
                    word.box.top >= routeWord.box.top &&
                        word.box.top <= routeWord.box.bottom + labelHeight * 0.10f &&
                        abs(word.box.centerX - routeWord.box.centerX) <= max(routeWord.box.width * 2.5f, 80f) &&
                        word.text.trim().matches(Regex("""^\d{1,4}$"""))
                }
                .minByOrNull { abs(it.box.centerX - routeWord.box.centerX) + (it.box.top - routeWord.box.bottom) }
            if (belowWord != null) return belowWord.text.trim()
        }

        return ""
    }

    private fun parseSummaryCount(headerLines: List<OcrLine>, phrases: List<String>): Int? {
        val anchor = headerLines.firstOrNull { line ->
            val upper = line.text.uppercase()
            phrases.any { phrase -> upper.contains(phrase) }
        } ?: return null

        val afterColon = anchor.text.substringAfter(':', "")
        INT_REGEX.find(afterColon)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }

        val rowTolerance = max(anchor.box.height * 0.9f, 12f)
        return headerLines
            .filter { candidate ->
                candidate !== anchor &&
                    candidate.box.left >= anchor.box.right - 10f &&
                    abs(candidate.box.centerY - anchor.box.centerY) <= rowTolerance
            }
            .sortedBy { it.box.left }
            .firstNotNullOfOrNull { INT_REGEX.find(it.text.trim())?.groupValues?.get(1)?.toIntOrNull() }
    }

    private fun <T> findNearestValueBelow(
        anchor: OcrBox,
        candidates: List<OcrLine>,
        maxVerticalGap: Float,
        extractor: (OcrLine) -> T?
    ): T? {
        val horizontalTolerance = max(anchor.width * 1.8f, 60f)
        return candidates
            .asSequence()
            .filter { candidate ->
                candidate.box.top >= anchor.centerY &&
                    candidate.box.top <= anchor.bottom + maxVerticalGap &&
                    abs(candidate.box.centerX - anchor.centerX) <= horizontalTolerance
            }
            .sortedBy {
                abs(it.box.centerX - anchor.centerX) + max(0f, it.box.top - anchor.bottom)
            }
            .mapNotNull(extractor)
            .firstOrNull()
    }

    private fun extractTableWords(
        lines: List<OcrLine>,
        headerCutoffY: Float
    ): List<OcrWord> {
        val result = mutableListOf<OcrWord>()
        for (line in lines) {
            if (line.box.centerY <= headerCutoffY) continue
            val trimmed = line.text.trim()
            if (trimmed.isEmpty()) continue
            if (isRotatedVerticalTextHeader(trimmed, line.box)) continue
            if (BARCODE_TEXT_REGEX.matches(trimmed.replace(" ", ""))) continue
            if (isLegendOrNoiseLine(trimmed)) continue

            val words = line.words.ifEmpty { listOf(OcrWord(trimmed, line.box)) }
            for (word in words) {
                val wText = word.text.trim()
                if (wText.isEmpty()) continue
                if (isRotatedVerticalTextHeader(wText, word.box)) continue
                if (BARCODE_TEXT_REGEX.matches(wText)) continue
                result += word
            }
        }
        return result
    }

    private fun isRotatedVerticalTextHeader(text: String, box: OcrBox): Boolean {
        if (text.length < 3) return false
        if (box.height <= box.width * 1.65f) return false
        return !isStackedMarkerText(text)
    }

    private fun isStackedMarkerText(text: String): Boolean {
        val cleaned = normalizeMarkerSymbols(text).replace(" ", "")
        if (cleaned.isEmpty()) return false
        return cleaned.all { it in setOf('A', 'R', '*', '+', 'U', 'B', 'C', 'F', 'K', 'D') }
    }

    private fun isLegendOrNoiseLine(text: String): Boolean {
        val upper = text.trim().uppercase()
        if (upper in EXACT_HEADER_NOISE_WORDS) return true
        if (LEGEND_PHRASES.any { upper.contains(it) }) return true
        if (upper.startsWith("+) ") || upper.startsWith("*) ")) return true
        return false
    }

    private fun detectBandCountForCrop(
        tableWords: List<OcrWord>,
        tableLeft: Float,
        tableWidth: Float
    ): Int {
        val safeW = max(1f, tableWidth)
        // Find distinct horizontal clusters of delivery markers (excluding single-letter access codes)
        val markerXs = tableWords
            .filter { isPureMarkerText(it.text) && it.text.trim().uppercase() !in ACCESS_CODES }
            .map { ((it.box.centerX - tableLeft) / safeW).coerceIn(0f, 1f) }
            .sorted()

        if (markerXs.isEmpty()) return 1

        val clusterCenters = mutableListOf<Float>()
        for (x in markerXs) {
            val last = clusterCenters.lastOrNull()
            if (last == null || x - last > 0.24f) {
                clusterCenters += x
            }
        }
        return clusterCenters.size.coerceIn(1, 3)
    }

    private fun detectBandCount(
        headerLines: List<OcrLine>,
        tableWords: List<OcrWord>,
        tableLeft: Float,
        tableWidth: Float
    ): Int {
        val hasFullHeader = headerLines.any { line ->
            val u = line.text.uppercase()
            u.contains("BUNDT") || u.contains("POSTNR") || u.contains("KØRELISTE") || u.contains("FKRUTE")
        }
        if (hasFullHeader) return 3

        val markerBands = tableWords
            .filter { isPureMarkerText(it.text) }
            .map { word ->
                val normX = ((word.box.centerX - tableLeft) / tableWidth).coerceIn(0f, 0.999f)
                (normX * 3f).toInt()
            }
            .toSet()

        return if (markerBands.size >= 2 || markerBands.contains(0)) 3 else 1
    }

    private fun normalizeMarkerSymbols(raw: String): String =
        raw.trim().uppercase()
            .replace("×", "*")
            .replace("✱", "*")
            .replace("∗", "*")
            .replace("•", "*")
            .replace("·", "*")
            .replace("XA", "*A")
            .replace("4A", "*A")
            .replace("4R", "AR")

    private fun isPureMarkerText(text: String): Boolean {
        val cleaned = normalizeMarkerSymbols(text).replace(" ", "")
        if (cleaned.isEmpty() || cleaned.length > 10) return false
        if (cleaned == "*" || cleaned == "+") return true
        if (cleaned in ACCESS_CODES) return true
        return cleaned.all { it == 'A' || it == 'R' || it == '*' || it == '+' } &&
            cleaned.any { it == 'A' || it == 'R' }
    }

    private fun isStreetNameCandidate(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.length < 3) return false
        if (HOUSE_NUMBER_PREFIX_REGEX.containsMatchIn(trimmed)) return false
        val letters = trimmed.filter { it.isLetter() }
        if (letters.length < 3) return false
        // FK Bundtoverligger prints street names in UPPERCASE (e.g. "TOLDBODVEJ", "JESSENS MOLE"),
        // whereas legend fragments like "navn" or "modtage avis(er)" are lowercase/mixed-case.
        val upperCount = letters.count { it.isUpperCase() }
        if (upperCount.toFloat() / letters.length < 0.6f) return false
        return !trimmed.all { it.isDigit() || it.isWhitespace() }
    }

    private fun splitStreetAndHouseIfCombined(
        addressText: String,
        currentStreet: String
    ): Pair<String, String> {
        val trimmed = addressText.trim()
        if (HOUSE_NUMBER_PREFIX_REGEX.containsMatchIn(trimmed)) {
            return currentStreet to normalizeHouseNumber(trimmed)
        }
        val combinedMatch = Regex("""^([A-ZÆØÅa-zæøå.\-\s]{3,}?)\s+(\d+.*)$""").find(trimmed)
        if (combinedMatch != null) {
            val street = DanishPostalCodes.toDanishTitleCase(combinedMatch.groupValues[1])
            val house = normalizeHouseNumber(combinedMatch.groupValues[2])
            return street to house
        }
        return currentStreet to trimmed
    }

    private fun normalizeHouseNumber(raw: String): String {
        return raw.trim().replace(Regex("\\s+"), " ")
    }
}
