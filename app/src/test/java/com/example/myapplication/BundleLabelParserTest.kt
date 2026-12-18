package com.example.myapplication

import com.example.myapplication.model.DeliveryColumn
import com.example.myapplication.model.DeliveryColumnKind
import com.example.myapplication.model.DeliverySession
import com.example.myapplication.ocr.BundleLabelParser
import com.example.myapplication.ocr.OcrBox
import com.example.myapplication.ocr.OcrDocument
import com.example.myapplication.ocr.OcrLine
import com.example.myapplication.ocr.OcrWord
import com.example.myapplication.ocr.ScanMetadataOverride
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BundleLabelParserTest {

    private fun line(text: String, left: Float, top: Float, right: Float, bottom: Float): OcrLine {
        val parts = text.split(" ").filter { it.isNotEmpty() }
        val step = (right - left) / parts.size.coerceAtLeast(1)
        val words = parts.mapIndexed { idx, part ->
            OcrWord(part, OcrBox(left + idx * step, top, left + (idx + 1) * step, bottom))
        }
        return OcrLine(text, OcrBox(left, top, right, bottom), words)
    }

    @Test
    fun parsesExactFkBundtoverliggerLayoutAndDetectsTwoSymbolColumns() {
        val lines = listOf(
            // Header row
            line("ID: 7-26096-5001-1-8", 60f, 15f, 300f, 40f),
            line("VÆGT: 5,1 KG", 370f, 15f, 520f, 40f),
            line("BUR: 15", 580f, 15f, 680f, 40f),
            line("BUNDT: 2 AF 6", 740f, 15f, 940f, 40f),

            // Left address & right POSTNR / RUTE
            line("(1497-586)", 75f, 65f, 200f, 90f),
            line("RYTTERMARKEN (S) 4B ALM", 75f, 95f, 420f, 120f),
            line("5700 SVENDBORG", 75f, 128f, 270f, 152f),
            line("POSTNR", 550f, 55f, 610f, 70f),
            line("RUTE", 670f, 55f, 710f, 70f),
            line("5700", 550f, 72f, 635f, 105f),
            line("86", 670f, 72f, 715f, 105f),
            line("KØRELISTE", 550f, 118f, 620f, 132f),
            line("FKRUTE", 830f, 118f, 890f, 132f),
            line("KL-29854", 550f, 136f, 740f, 175f),
            line("86", 830f, 136f, 875f, 170f),

            // Summary counts (Section 6)
            line("Antal af hver avis til rute:", 75f, 325f, 330f, 345f),
            line("82", 415f, 325f, 445f, 345f),
            line("Antal forskellige aviser:", 75f, 350f, 310f, 370f),
            line("1", 425f, 350f, 445f, 370f),
            line("Antal af hver avis til bundt:", 75f, 375f, 335f, 395f),
            line("18", 415f, 375f, 445f, 395f),
            line("Antal reklamesæt i bundt:", 75f, 400f, 325f, 420f),
            line("20", 415f, 400f, 445f, 420f),

            // Barcode caption & rotated column headers & legend (all ignored)
            line("B42782684600", 100f, 510f, 200f, 525f),
            line("UGEAV SVENDBORG 9", 242f, 435f, 255f, 580f),
            line("REKLAMESÆT", 258f, 435f, 270f, 540f),
            line("Postkasser ude - U", 375f, 435f, 500f, 452f),
            line("*) Adressen skal kun", 375f, 560f, 515f, 575f),

            // Band 0 (x in ~60..353): TOLDBODVEJ
            line("TOLDBODVEJ", 65f, 600f, 165f, 616f),
            line("15A 02 0005", 125f, 618f, 200f, 632f),
            line("AR", 248f, 618f, 275f, 632f),
            line("B", 338f, 618f, 350f, 632f),
            line("13A", 148f, 635f, 175f, 649f),
            line("*A", 235f, 635f, 258f, 649f),
            line("13D", 148f, 652f, 175f, 666f),
            line("AR", 248f, 652f, 275f, 666f),

            // Band 0: JESSENS MOLE
            line("JESSENS MOLE", 65f, 670f, 175f, 684f),
            line("12", 150f, 687f, 170f, 701f),
            line("R", 262f, 687f, 275f, 701f),
            line("2", 154f, 704f, 166f, 718f), // parent row without markers -> ignored
            line("2 (1af3)", 132f, 721f, 185f, 735f),
            line("+", 232f, 721f, 244f, 735f),
            line("R", 262f, 721f, 275f, 735f),

            // Band 1 (x in ~353..646): continuation of JESSENS MOLE
            line("7B 02 0003", 420f, 600f, 495f, 614f),
            line("*A", 530f, 600f, 555f, 614f),
            line("U", 635f, 600f, 645f, 614f),
            line("7C ST 0001", 420f, 618f, 495f, 632f),
            line("*A", 530f, 618f, 555f, 632f),
            line("U", 635f, 618f, 645f, 632f)
        )

        val bundle = BundleLabelParser.parse(OcrDocument(1000f, 1100f, lines), DeliveryColumn.defaults())

        assertEquals("86", bundle.routeNumber)
        assertEquals(2, bundle.bundleNumber)
        assertEquals(6, bundle.totalBundles)
        assertEquals("5700", bundle.postalCode)
        assertEquals("Svendborg", bundle.city)
        assertEquals("5,1 KG", bundle.weightKg)
        assertEquals(18, bundle.expectedNewspapersInBundle)
        assertEquals(20, bundle.expectedAdsInBundle)
        assertEquals(1, bundle.expectedDistinctNewspapers)

        // Exactly 2 columns detected to the right of addresses: Avis 1 (A) and Reklamesæt (R)
        assertEquals(2, bundle.detectedColumns.size)
        assertEquals("Avis 1", bundle.detectedColumns[0].name)
        assertEquals("A", bundle.detectedColumns[0].markerSymbol)
        assertEquals("Reklamesæt", bundle.detectedColumns[1].name)
        assertEquals("R", bundle.detectedColumns[1].markerSymbol)

        assertEquals(7, bundle.rows.size)
        assertEquals("Toldbodvej 15A 02 0005", bundle.rows[0].fullAddress)
        assertTrue(bundle.rows[0].deliveries[DeliveryColumn.DEFAULT_NEWSPAPER_ID] == true)
        assertTrue(bundle.rows[0].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)
        assertEquals("B", bundle.rows[0].accessCode)

        assertEquals("Toldbodvej 13A", bundle.rows[1].fullAddress)
        assertTrue(bundle.rows[1].deliveries[DeliveryColumn.DEFAULT_NEWSPAPER_ID] == true)
        assertFalse(bundle.rows[1].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)

        assertEquals("Jessens Mole 12", bundle.rows[3].fullAddress)
        assertFalse(bundle.rows[3].deliveries[DeliveryColumn.DEFAULT_NEWSPAPER_ID] == true)
        assertTrue(bundle.rows[3].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)

        assertEquals("Jessens Mole 7B 02 0003", bundle.rows[5].fullAddress)
        assertTrue(bundle.rows[5].deliveries[DeliveryColumn.DEFAULT_NEWSPAPER_ID] == true)
        assertFalse(bundle.rows[5].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)
        assertEquals("U", bundle.rows[5].accessCode)
    }

    @Test
    fun detectsMultipleColumnsToRightOfAddressesByHorizontalSlot() {
        // 3 columns to the right of addresses in Band 0 (x=60..353, width=293):
        // Col 1: A at x=242..254 (localX ≈ 0.64)
        // Col 2: R at x=258..270 (localX ≈ 0.70)
        // Col 3: A at x=276..288 (localX ≈ 0.76)
        val lines = listOf(
            line("ID: 7-26096-5001-1-8", 60f, 15f, 300f, 40f),
            line("BUNDT: 1 AF 2", 740f, 15f, 940f, 40f),
            line("POSTNR", 550f, 55f, 610f, 70f),
            line("9520", 550f, 72f, 635f, 105f),
            line("Antal forskellige aviser:", 75f, 350f, 310f, 370f),
            line("2", 425f, 350f, 445f, 370f),
            line("Antal reklamesæt i bundt:", 75f, 400f, 325f, 420f),
            line("2", 415f, 400f, 445f, 420f),

            line("MØLDRUPVEJ", 65f, 520f, 180f, 536f),
            // Row 1: Col 1 (A) + Col 2 (R)
            line("21", 145f, 542f, 170f, 558f),
            line("A", 242f, 542f, 254f, 558f),
            line("R", 258f, 542f, 270f, 558f),
            // Row 2: ONLY Col 3 (A) -> Col 1 must be Nej, Col 2 Nej, Col 3 Ja!
            line("23", 145f, 562f, 170f, 578f),
            line("A", 276f, 562f, 288f, 578f),
            // Row 3: All 3 columns (A, R, A)
            line("25", 145f, 582f, 170f, 598f),
            line("A", 242f, 582f, 254f, 598f),
            line("R", 258f, 582f, 270f, 598f),
            line("A", 276f, 582f, 288f, 598f)
        )

        val bundle = BundleLabelParser.parse(OcrDocument(1000f, 1000f, lines), DeliveryColumn.defaults())

        // Must detect 3 distinct columns in exact left-to-right order: Avis 1 (A), Reklamesæt (R), Avis 2 (A)
        assertEquals(3, bundle.detectedColumns.size)
        val col1 = bundle.detectedColumns[0]
        val col2 = bundle.detectedColumns[1]
        val col3 = bundle.detectedColumns[2]

        assertEquals("Avis 1", col1.name)
        assertEquals("Reklamesæt", col2.name)
        assertEquals("Avis 2", col3.name)

        assertEquals(3, bundle.rows.size)
        // Møldrupvej 21: Ja, Ja, Nej
        assertTrue(bundle.rows[0].deliveries[col1.id] == true)
        assertTrue(bundle.rows[0].deliveries[col2.id] == true)
        assertFalse(bundle.rows[0].deliveries[col3.id] == true)

        // Møldrupvej 23: Nej, Nej, Ja
        assertFalse(bundle.rows[1].deliveries[col1.id] == true)
        assertFalse(bundle.rows[1].deliveries[col2.id] == true)
        assertTrue(bundle.rows[1].deliveries[col3.id] == true)

        // Møldrupvej 25: Ja, Ja, Ja
        assertTrue(bundle.rows[2].deliveries[col1.id] == true)
        assertTrue(bundle.rows[2].deliveries[col2.id] == true)
        assertTrue(bundle.rows[2].deliveries[col3.id] == true)
    }

    @Test
    fun ordersMultipleBundlesByBundleNumberAndPreservesUserNamedColumns() {
        val userColumns = listOf(
            DeliveryColumn(DeliveryColumn.DEFAULT_NEWSPAPER_ID, "Vores samfund", DeliveryColumnKind.NEWSPAPER, "A"),
            DeliveryColumn(DeliveryColumn.DEFAULT_ADS_ID, "Reklamesæt", DeliveryColumnKind.ADS, "R"),
            DeliveryColumn("special_1", "Specialudgivelse", DeliveryColumnKind.NEWSPAPER, "A")
        )

        fun makeSimpleBundleDoc(bundleNum: Int, street: String, house: String, markers: String): OcrDocument {
            val lines = listOf(
                line("ID: 7-26096-5001-1-8", 60f, 15f, 300f, 40f),
                line("BUNDT: $bundleNum AF 3", 740f, 20f, 940f, 45f),
                line("POSTNR", 550f, 60f, 610f, 75f),
                line("RUTE", 670f, 60f, 710f, 75f),
                line("9520", 550f, 80f, 635f, 110f),
                line("42", 670f, 80f, 715f, 110f),
                line("Antal reklamesæt i bundt:", 75f, 380f, 325f, 400f),
                line("10", 415f, 380f, 445f, 400f),
                line(street, 65f, 520f, 220f, 538f),
                line(house, 140f, 545f, 180f, 562f),
                line(markers, 245f, 545f, 290f, 562f)
            )
            return OcrDocument(1000f, 1000f, lines)
        }

        // Scan bundles out of order: 3, 1, 2
        val b3 = BundleLabelParser.parse(makeSimpleBundleDoc(3, "BRODSØVEJ", "2", "*A"), userColumns)
        val b1 = BundleLabelParser.parse(makeSimpleBundleDoc(1, "MØLDRUPVEJ", "21", "*A"), userColumns)
        val b2 = BundleLabelParser.parse(makeSimpleBundleDoc(2, "STENDALSVEJ", "46", "AAR"), userColumns)

        val session = DeliverySession(columns = userColumns, bundles = listOf(b3, b1, b2))

        assertEquals("Rute 42 - Uge 51", session.suggestedTabName(weekNumber = 51))
        assertEquals(emptyList<Int>(), session.missingBundleNumbers)

        val table = session.toSpreadsheetRows()
        assertEquals(
            listOf("Adresse", "Postnummer", "By", "Vores samfund", "Reklamesæt", "Specialudgivelse", "Henvendelse/Bemærkning"),
            table[0]
        )
        assertEquals(listOf("Møldrupvej 21", "9520", "Skørping", "Ja", "Nej", "Nej", ""), table[1])
        assertEquals(listOf("Stendalsvej 46", "9520", "Skørping", "Ja", "Ja", "Ja", ""), table[2])
        assertEquals(listOf("Brodsøvej 2", "9520", "Skørping", "Ja", "Nej", "Nej", ""), table[3])
    }

    @Test
    fun preservesTightlySpacedRowsWithStackedMarkerColumnAndMissedMarkers() {
        val lines = listOf(
            line("ID: 7-26096-5001-1-8", 60f, 15f, 300f, 40f),
            line("BUNDT: 2 AF 6", 740f, 15f, 940f, 40f),
            line("POSTNR", 550f, 55f, 610f, 70f),
            line("5700", 550f, 72f, 635f, 105f),
            line("Antal reklamesæt i bundt:", 75f, 400f, 325f, 420f),
            line("20", 415f, 400f, 445f, 420f),

            line("JESSENS MOLE", 65f, 600f, 175f, 614f),
            line("15 ST", 142f, 618f, 182f, 631f),
            line("13", 150f, 634f, 170f, 647f),
            line("11", 150f, 650f, 170f, 663f),
            line("9", 153f, 666f, 167f, 679f),
            line("RRRR", 262f, 618f, 275f, 680f),
            line("7A ST 0001", 125f, 684f, 200f, 697f)
        )

        val bundle = BundleLabelParser.parse(OcrDocument(1000f, 1100f, lines), DeliveryColumn.defaults())

        assertEquals(5, bundle.rows.size)
        assertEquals("Jessens Mole 15 ST", bundle.rows[0].fullAddress)
        assertTrue(bundle.rows[0].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)
        assertEquals("Jessens Mole 13", bundle.rows[1].fullAddress)
        assertTrue(bundle.rows[1].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)
        assertEquals("Jessens Mole 11", bundle.rows[2].fullAddress)
        assertTrue(bundle.rows[2].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)
        assertEquals("Jessens Mole 9", bundle.rows[3].fullAddress)
        assertTrue(bundle.rows[3].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)
        assertEquals("Jessens Mole 7A ST 0001", bundle.rows[4].fullAddress)
    }

    @Test
    fun parsesKirkeSaabyFourColumnAaarAndStarAaaLabel() {
        // Modeled on Rute 500, Bundt 1 af 5, 4060 Kirke Såby (3 newspapers + Reklamesæt = AAAR / *AAA)
        val lines = listOf(
            line("ID: 7-23296-4001", 20f, 15f, 220f, 40f),
            line("VÆGT: 6,6 KG", 310f, 20f, 560f, 55f),
            line("BUNDT: 1 AF 5", 740f, 45f, 930f, 70f),
            line("(1200-1098)", 25f, 55f, 160f, 75f),
            line("SKOVBRINKEN", 25f, 80f, 220f, 102f),
            line("4060 KIRKE SÅBY", 25f, 106f, 240f, 128f),
            line("RUTE", 670f, 75f, 710f, 88f),
            line("500", 670f, 92f, 740f, 118f),
            line("FKRUTE", 830f, 130f, 880f, 142f),
            line("500", 830f, 146f, 895f, 170f),

            line("Antal af hver avis til rute:", 30f, 230f, 300f, 248f),
            line("109", 370f, 230f, 410f, 248f),
            line("Antal forskellige aviser:", 30f, 254f, 280f, 272f),
            line("3", 395f, 254f, 410f, 272f),
            line("Antal af hver avis til bundt:", 30f, 278f, 310f, 296f),
            line("18", 385f, 278f, 410f, 296f),
            line("Antal reklamesæt i bundt:", 30f, 302f, 300f, 320f),
            line("17", 385f, 302f, 410f, 320f),

            // Band 0 (x=20..325): VELLERUPVEJ, SKOVGÅRDSVEJ, BROHUSVEJ, FREDERIKSDALVEJ
            line("VELLERUPVEJ", 20f, 460f, 120f, 474f),
            line("5", 118f, 476f, 128f, 488f),
            line("AAAR", 222f, 476f, 288f, 488f),
            line("3", 118f, 490f, 128f, 502f),
            line("AAAR", 222f, 490f, 288f, 502f),
            line("6", 118f, 504f, 128f, 516f),
            line("*AAA", 206f, 504f, 272f, 516f),
            line("SKOVGÅRDSVEJ", 20f, 520f, 130f, 534f),
            line("2B", 116f, 536f, 134f, 548f),
            line("AAAR", 222f, 536f, 288f, 548f),
            line("BROHUSVEJ", 20f, 552f, 105f, 566f),
            line("1", 118f, 568f, 128f, 580f),
            line("AAAR", 222f, 568f, 288f, 580f),
            line("FREDERIKSDALVEJ", 20f, 584f, 150f, 598f),
            line("6A", 116f, 600f, 134f, 612f),
            line("AAAR", 222f, 600f, 288f, 612f)
        )

        val bundle = BundleLabelParser.parse(OcrDocument(1000f, 1300f, lines), DeliveryColumn.defaults())

        assertEquals("500", bundle.routeNumber)
        assertEquals(1, bundle.bundleNumber)
        assertEquals(5, bundle.totalBundles)
        assertEquals("4060", bundle.postalCode)
        assertEquals("Kirke Såby", bundle.city)
        assertEquals(3, bundle.expectedDistinctNewspapers)

        // Must detect all 4 columns: Avis 1 (A), Avis 2 (A), Avis 3 (A), Reklamesæt (R)
        assertEquals(4, bundle.detectedColumns.size)
        assertEquals(listOf("Avis 1", "Avis 2", "Avis 3", "Reklamesæt"), bundle.detectedColumns.map { it.name })
        assertEquals(listOf("A", "A", "A", "R"), bundle.detectedColumns.map { it.markerSymbol })

        assertEquals(6, bundle.rows.size)
        val c1 = bundle.detectedColumns[0].id
        val c2 = bundle.detectedColumns[1].id
        val c3 = bundle.detectedColumns[2].id
        val cAds = bundle.detectedColumns[3].id

        // Vellerupvej 5 -> AAAR (Ja, Ja, Ja, Ja)
        assertEquals("Vellerupvej 5", bundle.rows[0].fullAddress)
        assertTrue(bundle.rows[0].deliveries[c1] == true)
        assertTrue(bundle.rows[0].deliveries[c2] == true)
        assertTrue(bundle.rows[0].deliveries[c3] == true)
        assertTrue(bundle.rows[0].deliveries[cAds] == true)

        // Vellerupvej 6 -> *AAA (Ja, Ja, Ja, Nej)
        assertEquals("Vellerupvej 6", bundle.rows[2].fullAddress)
        assertTrue(bundle.rows[2].deliveries[c1] == true)
        assertTrue(bundle.rows[2].deliveries[c2] == true)
        assertTrue(bundle.rows[2].deliveries[c3] == true)
        assertFalse(bundle.rows[2].deliveries[cAds] == true)

        assertEquals("Skovgårdsvej 2B", bundle.rows[3].fullAddress)
        assertEquals("Brohusvej 1", bundle.rows[4].fullAddress)
        assertEquals("Frederiksdalvej 6A", bundle.rows[5].fullAddress)
    }

    @Test
    fun continuesStreetAcrossAllThreeBandsEvenWithSplitLegendLineNavn() {
        val lines = listOf(
            line("ID: 7-26096-5001-1-8", 60f, 15f, 300f, 40f),
            line("BUNDT: 1 AF 2", 740f, 15f, 940f, 40f),
            line("POSTNR", 550f, 55f, 610f, 70f),
            line("9520", 550f, 72f, 635f, 105f),
            line("Antal reklamesæt i bundt:", 75f, 400f, 325f, 420f),
            line("6", 415f, 400f, 445f, 420f),

            // Split legend lines in Band 1 (middle column), just like on real FK labels!
            line("+) Reklamesæt med", 375f, 490f, 500f, 505f),
            line("navn", 375f, 508f, 415f, 522f),
            line("*) Adressen skal kun", 375f, 535f, 510f, 550f),
            line("modtage avis(er)", 375f, 553f, 480f, 567f),

            // Band 0 (left): ends on JESSENS MOLE
            line("JESSENS MOLE", 65f, 600f, 175f, 614f),
            line("12", 150f, 618f, 170f, 632f),
            line("AR", 248f, 618f, 275f, 632f),

            // Band 1 (middle): starts with house number (no street name -> continues JESSENS MOLE!),
            // then switches to SKOVVEJ near the bottom
            line("14", 445f, 600f, 465f, 614f),
            line("AR", 535f, 600f, 562f, 614f),
            line("SKOVVEJ", 365f, 620f, 440f, 634f),
            line("1", 450f, 638f, 462f, 652f),
            line("AR", 535f, 638f, 562f, 652f),

            // Band 2 (right): starts with house numbers (no street name -> continues SKOVVEJ!)
            line("3", 740f, 600f, 752f, 614f),
            line("AR", 830f, 600f, 858f, 614f),
            line("5", 740f, 618f, 752f, 632f),
            line("*A", 820f, 618f, 845f, 632f)
        )

        val bundle = BundleLabelParser.parse(OcrDocument(1000f, 1100f, lines), DeliveryColumn.defaults())

        assertEquals(5, bundle.rows.size)
        assertEquals("Jessens Mole 12", bundle.rows[0].fullAddress)
        assertEquals("Jessens Mole 14", bundle.rows[1].fullAddress)
        assertEquals("Skovvej 1", bundle.rows[2].fullAddress)
        assertEquals("Skovvej 3", bundle.rows[3].fullAddress)
        assertEquals("Skovvej 5", bundle.rows[4].fullAddress)
    }

    @Test
    fun parsesCroppedAddressBlockWithSessionMetadataAndCarryOverStreetAcrossPhotos() {
        // Photo 1: tightly cropped address block (no header, no postal code in image)
        val photo1Lines = listOf(
            line("STENDALSVEJ", 30f, 40f, 260f, 70f),
            line("25", 130f, 80f, 165f, 108f),
            line("AR", 360f, 80f, 415f, 108f),
            line("27", 130f, 118f, 165f, 146f),
            line("*A", 350f, 118f, 400f, 146f)
        )
        val photo1 = BundleLabelParser.parse(
            document = OcrDocument(500f, 400f, photo1Lines),
            existingColumns = DeliveryColumn.defaults(),
            metadataOverride = ScanMetadataOverride(
                routeNumber = "86",
                postalCode = "9520",
                bundleNumber = 1,
                totalBundles = 3,
                isCroppedAddressBlock = true
            )
        )

        assertEquals("86", photo1.routeNumber)
        assertEquals("9520", photo1.postalCode)
        assertEquals("Skørping", photo1.city)
        assertEquals(1, photo1.bundleNumber)
        assertEquals(3, photo1.totalBundles)
        assertEquals(2, photo1.rows.size)
        assertEquals("Stendalsvej 25", photo1.rows[0].fullAddress)
        assertEquals("9520", photo1.rows[0].postalCode)
        assertEquals("Skørping", photo1.rows[0].city)

        // Photo 2 for the same bundle: starts directly with house numbers continuing Stendalsvej
        val photo2Lines = listOf(
            line("29", 130f, 40f, 165f, 68f),
            line("AR", 360f, 40f, 415f, 68f),
            line("30", 130f, 78f, 165f, 106f),
            line("R", 385f, 78f, 415f, 106f)
        )
        val photo2 = BundleLabelParser.parse(
            document = OcrDocument(500f, 300f, photo2Lines),
            existingColumns = DeliveryColumn.defaults(),
            metadataOverride = ScanMetadataOverride(
                routeNumber = "86",
                postalCode = "9520",
                bundleNumber = 1,
                totalBundles = 3,
                carryOverStreet = photo1.rows.last().streetName,
                isCroppedAddressBlock = true
            )
        )

        assertEquals(2, photo2.rows.size)
        assertEquals("Stendalsvej 29", photo2.rows[0].fullAddress)
        assertEquals("Stendalsvej 30", photo2.rows[1].fullAddress)
        assertEquals("9520", photo2.rows[1].postalCode)
        assertEquals("Skørping", photo2.rows[1].city)
    }

    @Test
    fun mapsMarkersStrictlyToUserConfiguredWeeklyNewspapersWithoutPhantomColumns() {
        val weeklyColumns = listOf(
            DeliveryColumn(DeliveryColumn.DEFAULT_NEWSPAPER_ID, "Roskilde Avis", DeliveryColumnKind.NEWSPAPER, "A"),
            DeliveryColumn("newspaper_2", "Hornsherred Lokalavis", DeliveryColumnKind.NEWSPAPER, "A"),
            DeliveryColumn("newspaper_3", "Lejre Lokalavis", DeliveryColumnKind.NEWSPAPER, "A"),
            DeliveryColumn(DeliveryColumn.DEFAULT_ADS_ID, "Reklamesæt", DeliveryColumnKind.ADS, "R")
        )

        val croppedLines = listOf(
            line("VELLERUPVEJ", 20f, 20f, 180f, 44f),
            // Full delivery: AAAR + stray grid noise "I"
            line("5", 130f, 52f, 155f, 76f),
            line("AAAR", 300f, 52f, 420f, 76f),
            line("I", 455f, 52f, 465f, 76f),
            // Newspaper only: *AAA -> all 3 newspapers Ja, Reklamesæt Nej
            line("6", 130f, 84f, 155f, 108f),
            line("*AAA", 275f, 84f, 395f, 108f),
            // Partial: only middle newspaper (x ≈ 345) + R (x ≈ 405)
            line("10", 130f, 116f, 160f, 140f),
            line("A", 338f, 116f, 358f, 140f),
            line("R", 395f, 116f, 418f, 140f)
        )

        val bundle = BundleLabelParser.parse(
            document = OcrDocument(500f, 250f, croppedLines),
            existingColumns = weeklyColumns,
            metadataOverride = ScanMetadataOverride(
                routeNumber = "500",
                postalCode = "4060",
                bundleNumber = 1,
                totalBundles = 5,
                isCroppedAddressBlock = true,
                useStrictExistingColumns = true
            )
        )

        // Exact 4 user-configured columns, no phantom "Levering (I)" column created
        assertEquals(
            listOf("Roskilde Avis", "Hornsherred Lokalavis", "Lejre Lokalavis", "Reklamesæt"),
            bundle.detectedColumns.map { it.name }
        )
        assertEquals(3, bundle.rows.size)

        // Vellerupvej 5 -> Ja, Ja, Ja, Ja
        assertTrue(bundle.rows[0].deliveries[DeliveryColumn.DEFAULT_NEWSPAPER_ID] == true)
        assertTrue(bundle.rows[0].deliveries["newspaper_2"] == true)
        assertTrue(bundle.rows[0].deliveries["newspaper_3"] == true)
        assertTrue(bundle.rows[0].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)

        // Vellerupvej 6 -> Ja, Ja, Ja, Nej
        assertTrue(bundle.rows[1].deliveries[DeliveryColumn.DEFAULT_NEWSPAPER_ID] == true)
        assertTrue(bundle.rows[1].deliveries["newspaper_2"] == true)
        assertTrue(bundle.rows[1].deliveries["newspaper_3"] == true)
        assertFalse(bundle.rows[1].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)

        // Vellerupvej 10 -> Nej, Ja, Nej, Ja
        assertFalse(bundle.rows[2].deliveries[DeliveryColumn.DEFAULT_NEWSPAPER_ID] == true)
        assertTrue(bundle.rows[2].deliveries["newspaper_2"] == true)
        assertFalse(bundle.rows[2].deliveries["newspaper_3"] == true)
        assertTrue(bundle.rows[2].deliveries[DeliveryColumn.DEFAULT_ADS_ID] == true)
    }
}
