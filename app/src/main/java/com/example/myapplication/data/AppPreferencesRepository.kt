package com.example.myapplication.data

import android.content.Context
import androidx.core.content.edit
import com.example.myapplication.model.DeliveryColumn
import com.example.myapplication.model.DeliveryColumnKind
import com.example.myapplication.model.DeliveryRow
import com.example.myapplication.model.DeliverySession
import com.example.myapplication.model.ScannedBundle
import org.json.JSONArray
import org.json.JSONObject

class AppPreferencesRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSpreadsheetUrlOrId(): String =
        prefs.getString(KEY_SPREADSHEET_URL, "").orEmpty()

    fun saveSpreadsheetUrlOrId(value: String) {
        prefs.edit { putString(KEY_SPREADSHEET_URL, value.trim()) }
    }

    fun loadDefaultNewspaperName(): String =
        prefs.getString(KEY_DEFAULT_NEWSPAPER_NAME, "").orEmpty()

    fun saveDefaultNewspaperName(name: String) {
        prefs.edit { putString(KEY_DEFAULT_NEWSPAPER_NAME, name.trim()) }
    }

    fun loadSession(): DeliverySession {
        val raw = prefs.getString(KEY_SESSION_JSON, null)
        if (raw.isNullOrBlank()) {
            return DeliverySession(columns = DeliveryColumn.defaults(loadDefaultNewspaperName()))
        }
        return runCatching { deserializeSession(JSONObject(raw)) }
            .getOrElse { DeliverySession(columns = DeliveryColumn.defaults(loadDefaultNewspaperName())) }
    }

    fun saveSession(session: DeliverySession) {
        val json = serializeSession(session).toString()
        prefs.edit { putString(KEY_SESSION_JSON, json) }
    }

    private fun serializeColumns(columns: List<DeliveryColumn>): JSONArray =
        JSONArray().apply {
            columns.forEach { col ->
                put(
                    JSONObject()
                        .put("id", col.id)
                        .put("name", col.name)
                        .put("kind", col.kind.name)
                        .put("markerSymbol", col.markerSymbol)
                )
            }
        }

    private fun deserializeColumns(array: JSONArray?): List<DeliveryColumn> {
        if (array == null) return emptyList()
        val result = mutableListOf<DeliveryColumn>()
        for (i in 0 until array.length()) {
            val c = array.optJSONObject(i) ?: continue
            val kind = runCatching {
                DeliveryColumnKind.valueOf(c.optString("kind", DeliveryColumnKind.CUSTOM.name))
            }.getOrDefault(DeliveryColumnKind.CUSTOM)
            result += DeliveryColumn(
                id = c.optString("id"),
                name = c.optString("name"),
                kind = kind,
                markerSymbol = c.optString("markerSymbol")
            )
        }
        return result
    }

    private fun serializeSession(session: DeliverySession): JSONObject {
        val bundlesArray = JSONArray().apply {
            session.bundles.forEach { bundle ->
                val rowsArray = JSONArray().apply {
                    bundle.rows.forEach { row ->
                        val deliveriesObj = JSONObject().apply {
                            row.deliveries.forEach { (k, v) -> put(k, v) }
                        }
                        put(
                            JSONObject()
                                .put("id", row.id)
                                .put("streetName", row.streetName)
                                .put("houseNumber", row.houseNumber)
                                .put("postalCode", row.postalCode)
                                .put("city", row.city)
                                .put("deliveries", deliveriesObj)
                                .put("note", row.note)
                                .put("accessCode", row.accessCode ?: JSONObject.NULL)
                                .put("namedAds", row.namedAds)
                        )
                    }
                }
                put(
                    JSONObject()
                        .put("id", bundle.id)
                        .put("routeNumber", bundle.routeNumber)
                        .put("bundleNumber", bundle.bundleNumber)
                        .put("totalBundles", bundle.totalBundles)
                        .put("postalCode", bundle.postalCode)
                        .put("city", bundle.city)
                        .put("weightKg", bundle.weightKg)
                        .put("expectedNewspapersInBundle", bundle.expectedNewspapersInBundle ?: JSONObject.NULL)
                        .put("expectedAdsInBundle", bundle.expectedAdsInBundle ?: JSONObject.NULL)
                        .put("expectedDistinctNewspapers", bundle.expectedDistinctNewspapers ?: JSONObject.NULL)
                        .put("detectedColumns", serializeColumns(bundle.detectedColumns))
                        .put("rows", rowsArray)
                        .put("rawOcrText", bundle.rawOcrText)
                        .put("scannedAtEpochMs", bundle.scannedAtEpochMs)
                )
            }
        }
        return JSONObject()
            .put("columns", serializeColumns(session.columns))
            .put("bundles", bundlesArray)
            .put("customTabName", session.customTabName)
    }

    private fun deserializeSession(obj: JSONObject): DeliverySession {
        val finalColumns = deserializeColumns(obj.optJSONArray("columns"))
            .ifEmpty { DeliveryColumn.defaults(loadDefaultNewspaperName()) }

        val bundles = mutableListOf<ScannedBundle>()
        val bundlesArray = obj.optJSONArray("bundles")
        if (bundlesArray != null) {
            for (i in 0 until bundlesArray.length()) {
                val b = bundlesArray.optJSONObject(i) ?: continue
                val rows = mutableListOf<DeliveryRow>()
                val rowsArray = b.optJSONArray("rows")
                if (rowsArray != null) {
                    for (rIdx in 0 until rowsArray.length()) {
                        val r = rowsArray.optJSONObject(rIdx) ?: continue
                        val deliveriesMap = mutableMapOf<String, Boolean>()
                        val dObj = r.optJSONObject("deliveries")
                        if (dObj != null) {
                            val keys = dObj.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                deliveriesMap[k] = dObj.optBoolean(k, false)
                            }
                        }
                        rows += DeliveryRow(
                            id = r.optString("id"),
                            streetName = r.optString("streetName"),
                            houseNumber = r.optString("houseNumber"),
                            postalCode = r.optString("postalCode"),
                            city = r.optString("city"),
                            deliveries = deliveriesMap,
                            note = r.optString("note"),
                            accessCode = if (r.isNull("accessCode")) null else r.optString("accessCode"),
                            namedAds = r.optBoolean("namedAds", false)
                        )
                    }
                }
                bundles += ScannedBundle(
                    id = b.optString("id"),
                    routeNumber = b.optString("routeNumber"),
                    bundleNumber = b.optInt("bundleNumber", 0),
                    totalBundles = b.optInt("totalBundles", 0),
                    postalCode = b.optString("postalCode"),
                    city = b.optString("city"),
                    weightKg = b.optString("weightKg"),
                    expectedNewspapersInBundle = if (b.isNull("expectedNewspapersInBundle")) null else b.optInt("expectedNewspapersInBundle"),
                    expectedAdsInBundle = if (b.isNull("expectedAdsInBundle")) null else b.optInt("expectedAdsInBundle"),
                    expectedDistinctNewspapers = if (b.isNull("expectedDistinctNewspapers")) null else b.optInt("expectedDistinctNewspapers"),
                    detectedColumns = deserializeColumns(b.optJSONArray("detectedColumns")),
                    rows = rows,
                    rawOcrText = b.optString("rawOcrText"),
                    scannedAtEpochMs = b.optLong("scannedAtEpochMs", System.currentTimeMillis())
                )
            }
        }
        return DeliverySession(
            columns = finalColumns,
            bundles = bundles,
            customTabName = obj.optString("customTabName")
        )
    }

    companion object {
        private const val PREFS_NAME = "bundt_scanner_prefs"
        private const val KEY_SPREADSHEET_URL = "spreadsheet_url_or_id"
        private const val KEY_DEFAULT_NEWSPAPER_NAME = "default_newspaper_name"
        private const val KEY_SESSION_JSON = "current_session_json"
    }
}
