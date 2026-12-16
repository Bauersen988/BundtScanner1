package com.example.myapplication.sheets

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed class SheetsAuthResult {
    data class Authorized(val accessToken: String) : SheetsAuthResult()
    data class NeedsConsent(val pendingIntent: PendingIntent) : SheetsAuthResult()
    data class Error(val message: String) : SheetsAuthResult()
}

data class SheetsExportResult(
    val spreadsheetId: String,
    val spreadsheetTitle: String,
    val tabName: String,
    val rowCount: Int,
    val sheetUrl: String
)

class GoogleSheetsClient(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun requestAuthorization(): SheetsAuthResult = withContext(Dispatchers.IO) {
        try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(SHEETS_SCOPE)))
                .build()
            val result = Identity.getAuthorizationClient(context)
                .authorize(request)
                .await()

            val pendingIntent = result.pendingIntent
            val accessToken = result.accessToken
            when {
                result.hasResolution() && pendingIntent != null -> {
                    SheetsAuthResult.NeedsConsent(pendingIntent)
                }
                !accessToken.isNullOrBlank() -> {
                    SheetsAuthResult.Authorized(accessToken)
                }
                else -> {
                    SheetsAuthResult.Error(
                        "Google-godkendelsen returnerede ikke et adgangstoken. " +
                            "Tjek dit Android OAuth Client ID og SHA-1-fingeraftryk i Google Cloud Console."
                    )
                }
            }
        } catch (e: Exception) {
            SheetsAuthResult.Error(friendlyAuthError(e))
        }
    }

    fun parseAuthorizationIntent(data: Intent?): SheetsAuthResult {
        return try {
            val result = Identity.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            if (!token.isNullOrBlank()) {
                SheetsAuthResult.Authorized(token)
            } else {
                SheetsAuthResult.Error("Google-login blev gennemført uden et adgangstoken.")
            }
        } catch (e: Exception) {
            SheetsAuthResult.Error(friendlyAuthError(e))
        }
    }

    /**
     * Creates a new worksheet tab inside the target Google Spreadsheet, writes all delivery
     * rows in exact order, and applies styling (frozen teal header row, filter, auto-resize).
     */
    suspend fun exportToNewTab(
        accessToken: String,
        spreadsheetIdOrUrl: String,
        requestedTabName: String,
        rows: List<List<String>>
    ): SheetsExportResult = withContext(Dispatchers.IO) {
        val spreadsheetId = extractSpreadsheetId(spreadsheetIdOrUrl)
            ?: throw IllegalArgumentException(
                "Ugyldigt Google Sheets-link eller regneark-ID. Indsæt hele linket til dit Google Sheet eller ID'et mellem /d/ og /edit."
            )

        if (rows.isEmpty()) {
            throw IllegalArgumentException("Der er ingen rækker at eksportere.")
        }

        // 1. Fetch spreadsheet metadata & existing tab titles
        val metadataUrl = "$SHEETS_BASE_URL/$spreadsheetId?fields=properties.title,sheets.properties(sheetId,title)"
        val metadataJson = executeJsonRequest(
            method = "GET",
            url = metadataUrl,
            accessToken = accessToken
        )
        val spreadsheetTitle = metadataJson.optJSONObject("properties")?.optString("title").orEmpty()
            .ifBlank { "Google Sheet" }

        val existingTitles = mutableSetOf<String>()
        val sheetsArray = metadataJson.optJSONArray("sheets")
        if (sheetsArray != null) {
            for (i in 0 until sheetsArray.length()) {
                val title = sheetsArray.optJSONObject(i)
                    ?.optJSONObject("properties")
                    ?.optString("title")
                if (!title.isNullOrBlank()) existingTitles += title
            }
        }

        // 2. Choose a clean, unique worksheet tab name
        val finalTabName = makeUniqueTabName(sanitizeTabName(requestedTabName), existingTitles)

        // 3. Create the new tab via batchUpdate -> addSheet
        val addSheetBody = JSONObject().put(
            "requests",
            JSONArray().put(
                JSONObject().put(
                    "addSheet",
                    JSONObject().put(
                        "properties",
                        JSONObject()
                            .put("title", finalTabName)
                            .put(
                                "gridProperties",
                                JSONObject().put("frozenRowCount", 1)
                            )
                    )
                )
            )
        )
        val addSheetResponse = executeJsonRequest(
            method = "POST",
            url = "$SHEETS_BASE_URL/$spreadsheetId:batchUpdate",
            accessToken = accessToken,
            body = addSheetBody
        )
        val newSheetId = addSheetResponse
            .optJSONArray("replies")
            ?.optJSONObject(0)
            ?.optJSONObject("addSheet")
            ?.optJSONObject("properties")
            ?.optInt("sheetId", -1)
            ?: -1

        // 4. Write all rows starting at A1 of the new tab
        val escapedTab = finalTabName.replace("'", "''")
        val encodedRange = URLEncoder.encode("'$escapedTab'!A1", "UTF-8")
        val valuesJson = JSONArray().apply {
            for (row in rows) {
                put(JSONArray().apply { row.forEach { put(it) } })
            }
        }
        val updateValuesBody = JSONObject()
            .put("majorDimension", "ROWS")
            .put("values", valuesJson)

        executeJsonRequest(
            method = "PUT",
            url = "$SHEETS_BASE_URL/$spreadsheetId/values/$encodedRange?valueInputOption=USER_ENTERED",
            accessToken = accessToken,
            body = updateValuesBody
        )

        // 5. Apply styling (teal header row, white bold text, auto-filter, column auto-resize)
        if (newSheetId >= 0) {
            val columnCount = rows.maxOfOrNull { it.size } ?: 6
            val rowCount = rows.size
            val formatBody = buildFormattingRequest(newSheetId, rowCount, columnCount)
            runCatching {
                executeJsonRequest(
                    method = "POST",
                    url = "$SHEETS_BASE_URL/$spreadsheetId:batchUpdate",
                    accessToken = accessToken,
                    body = formatBody
                )
            }
        }

        val gidParam = if (newSheetId >= 0) "#gid=$newSheetId" else ""
        SheetsExportResult(
            spreadsheetId = spreadsheetId,
            spreadsheetTitle = spreadsheetTitle,
            tabName = finalTabName,
            rowCount = (rows.size - 1).coerceAtLeast(0),
            sheetUrl = "https://docs.google.com/spreadsheets/d/$spreadsheetId/edit$gidParam"
        )
    }

    private fun buildFormattingRequest(sheetId: Int, rowCount: Int, columnCount: Int): JSONObject {
        val headerRange = JSONObject()
            .put("sheetId", sheetId)
            .put("startRowIndex", 0)
            .put("endRowIndex", 1)
            .put("startColumnIndex", 0)
            .put("endColumnIndex", columnCount)

        val fullTableRange = JSONObject()
            .put("sheetId", sheetId)
            .put("startRowIndex", 0)
            .put("endRowIndex", rowCount)
            .put("startColumnIndex", 0)
            .put("endColumnIndex", columnCount)

        val headerCellFormat = JSONObject()
            .put(
                "backgroundColor",
                JSONObject()
                    .put("red", 0.043)
                    .put("green", 0.431)
                    .put("blue", 0.361)
            )
            .put(
                "textFormat",
                JSONObject()
                    .put("bold", true)
                    .put("fontSize", 11)
                    .put(
                        "foregroundColor",
                        JSONObject().put("red", 1.0).put("green", 1.0).put("blue", 1.0)
                    )
            )
            .put("verticalAlignment", "MIDDLE")

        val requests = JSONArray()
            .put(
                JSONObject().put(
                    "repeatCell",
                    JSONObject()
                        .put("range", headerRange)
                        .put("cell", JSONObject().put("userEnteredFormat", headerCellFormat))
                        .put("fields", "userEnteredFormat(backgroundColor,textFormat,verticalAlignment)")
                )
            )
            .put(
                JSONObject().put(
                    "setBasicFilter",
                    JSONObject().put(
                        "filter",
                        JSONObject().put("range", fullTableRange)
                    )
                )
            )
            .put(
                JSONObject().put(
                    "autoResizeDimensions",
                    JSONObject().put(
                        "dimensions",
                        JSONObject()
                            .put("sheetId", sheetId)
                            .put("dimension", "COLUMNS")
                            .put("startIndex", 0)
                            .put("endIndex", columnCount)
                    )
                )
            )

        return JSONObject().put("requests", requests)
    }

    private fun executeJsonRequest(
        method: String,
        url: String,
        accessToken: String,
        body: JSONObject? = null
    ): JSONObject {
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")

        when (method) {
            "GET" -> requestBuilder.get()
            "POST" -> requestBuilder.post((body?.toString() ?: "{}").toRequestBody(jsonMediaType))
            "PUT" -> requestBuilder.put((body?.toString() ?: "{}").toRequestBody(jsonMediaType))
            else -> throw IllegalArgumentException("Unsupported HTTP method: $method")
        }

        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            val responseText = response.body.string()
            if (!response.isSuccessful) {
                val apiMsg = runCatching {
                    JSONObject(responseText).optJSONObject("error")?.optString("message")
                }.getOrNull()
                val detail = apiMsg?.takeIf { it.isNotBlank() } ?: responseText.take(200)
                throw IOException("Google Sheets API-fejl (${response.code}): $detail")
            }
            return if (responseText.isBlank()) JSONObject() else JSONObject(responseText)
        }
    }

    private fun friendlyAuthError(e: Exception): String {
        val raw = e.message.orEmpty()
        return if (raw.contains("10:") || raw.contains("DEVELOPER_ERROR") || raw.contains("28444")) {
            "Google-login er endnu ikke sat op for denne app-signatur (DEVELOPER_ERROR). " +
                "Se GOOGLE_SHEETS_SETUP.md for at tilføje appens pakkenavn og SHA-1-fingeraftryk i Google Cloud Console."
        } else {
            "Google-godkendelse mislykkedes: ${raw.ifBlank { e::class.java.simpleName }}"
        }
    }

    companion object {
        const val SHEETS_SCOPE = "https://www.googleapis.com/auth/spreadsheets"
        private const val SHEETS_BASE_URL = "https://sheets.googleapis.com/v4/spreadsheets"
        private val SPREADSHEET_URL_REGEX = Regex("""/spreadsheets/d/([a-zA-Z0-9_-]{10,})""")
        private val RAW_ID_REGEX = Regex("""^[a-zA-Z0-9_-]{20,}$""")
        private val FORBIDDEN_TAB_CHARS = Regex("""[\[\]*?/\\:]""")

        fun extractSpreadsheetId(input: String): String? {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return null
            SPREADSHEET_URL_REGEX.find(trimmed)?.let { return it.groupValues[1] }
            if (RAW_ID_REGEX.matches(trimmed)) return trimmed
            return null
        }

        fun sanitizeTabName(name: String): String {
            val cleaned = name.replace(FORBIDDEN_TAB_CHARS, "-").trim()
            return cleaned.ifBlank { "Levering" }.take(90)
        }

        fun makeUniqueTabName(desired: String, existingTitles: Set<String>): String {
            if (desired !in existingTitles) return desired
            var suffix = 2
            while (true) {
                val candidate = "$desired ($suffix)".take(100)
                if (candidate !in existingTitles) return candidate
                suffix++
            }
        }
    }
}
