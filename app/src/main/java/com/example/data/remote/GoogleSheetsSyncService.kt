package com.example.data.remote

import com.example.data.model.CustomerOrder
import com.example.data.model.FruitCategory
import com.example.data.model.FruitProduct
import com.example.data.model.StockStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class GoogleSheetsSyncService {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    companion object {
        const val PRODUCTS_CSV_HEADER =
            "product_id,fruit_name,category,unit,daily_price,stock_qty,stock_status,notes,last_updated"

        private val SHEET_ID_REGEX = Regex("/spreadsheets/d/([a-zA-Z0-9-_]+)")

        fun extractSheetId(input: String): String? {
            val trimmed = input.trim()
            if (trimmed.isEmpty()) return null
            val match = SHEET_ID_REGEX.find(trimmed)
            if (match != null) return match.groupValues[1]
            // Allow pasting raw Sheet ID directly (usually 20+ chars alphanumeric/-/_)
            if (trimmed.matches(Regex("[a-zA-Z0-9-_]{15,}"))) return trimmed
            return null
        }

        fun buildCsvUrl(sheetInput: String, tabName: String): String? {
            val trimmed = sheetInput.trim()
            if (trimmed.contains("output=csv") || trimmed.contains("format=csv") || trimmed.contains("tqx=out:csv")) {
                return trimmed
            }
            val id = extractSheetId(trimmed) ?: return null
            val encodedTab = URLEncoder.encode(tabName.ifBlank { "Products" }, "UTF-8")
            return "https://docs.google.com/spreadsheets/d/$id/gviz/tq?tqx=out:csv&sheet=$encodedTab"
        }

        fun exportProductsToCsv(products: List<FruitProduct>): String {
            val sb = StringBuilder()
            sb.appendLine(PRODUCTS_CSV_HEADER)
            products.forEach { p ->
                val row = listOf(
                    p.productId,
                    p.fruitName,
                    p.category,
                    p.unit,
                    String.format(Locale.US, "%.2f", p.dailyPrice),
                    p.stockQty.toString(),
                    p.stockStatus,
                    p.notes,
                    p.lastUpdated,
                ).joinToString(",") { escapeCsvCell(it) }
                sb.appendLine(row)
            }
            return sb.toString().trimEnd()
        }

        private fun escapeCsvCell(value: String): String {
            return if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
                "\"${value.replace("\"", "\"\"")}\""
            } else {
                value
            }
        }

        fun buildWebConnectorSnippet(sheetInput: String, tabName: String): String {
            val id = extractSheetId(sheetInput) ?: "YOUR_SHEET_ID_HERE"
            val tab = tabName.ifBlank { "Products" }
            return """
<!-- Save as index.html and host free on GitHub Pages or Netlify -->
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Orchard Fresh — Daily Fruit Prices</title>
</head>
<body style="font-family:system-ui;max-width:720px;margin:2rem auto;padding:0 1rem;background:#FAF8F4">
  <h1>Today's Fresh Fruits</h1>
  <div id="grid">Loading daily sheet…</div>
  <script>
    const CSV_URL = "https://docs.google.com/spreadsheets/d/$id/gviz/tq?tqx=out:csv&sheet=${URLEncoder.encode(tab, "UTF-8")}";
    fetch(CSV_URL).then(r => r.text()).then(csv => {
      const [header, ...rows] = csv.trim().split(/\r?\n/).map(r => r.split(",").map(c => c.replace(/^"|"$/g, "")));
      const idx = Object.fromEntries(header.map((h, i) => [h.trim().toLowerCase(), i]));
      document.getElementById("grid").innerHTML = rows.map(r => `
        <div style="background:#fff;padding:12px;margin:8px 0;border-radius:12px;border:1px solid #E6E1D6">
          <strong>${'$'}{r[idx.fruit_name]}</strong> — $${'$'}{r[idx.daily_price]} (${'$'}{r[idx.unit]})
          <span style="float:right">${'$'}{r[idx.stock_status]} (${'$'}{r[idx.stock_qty]})</span>
        </div>`).join("");
    });
  </script>
</body>
</html>
            """.trimIndent()
        }
    }

    suspend fun fetchProductsFromSheet(
        sheetInput: String,
        tabName: String,
    ): Result<List<FruitProduct>> = withContext(Dispatchers.IO) {
        val url = buildCsvUrl(sheetInput, tabName)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Enter a valid Google Sheet link or Sheet ID first.")
            )

        try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "text/csv,text/plain,*/*")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "Google Sheet returned HTTP ${response.code}. Make sure the sheet is shared as 'Anyone with the link can view'."
                        )
                    )
                }

                val body = response.body?.string().orEmpty()
                if (body.isBlank() || body.trimStart().startsWith("<!DOCTYPE html", ignoreCase = true)) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "Sheet is private or requires sign-in. In Google Sheets, click Share -> General access -> Anyone with the link (Viewer)."
                        )
                    )
                }

                val parsed = parseProductsCsv(body)
                if (parsed.isEmpty()) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            "No valid fruit rows found. Ensure row 1 uses headers like: fruit_name, daily_price, stock_qty, stock_status"
                        )
                    )
                }

                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Could not reach Google Sheets: ${e.message ?: "Network error"}"))
        }
    }

    suspend fun postOrderToAppsScriptWebhook(
        webhookUrl: String,
        order: CustomerOrder,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val trimmed = webhookUrl.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(Unit)
        if (!trimmed.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("Apps Script webhook URL must start with https://"))
        }

        try {
            val payload = JSONObject().apply {
                put("order_id", order.orderId)
                put("customer_name", order.customerName)
                put("customer_phone", order.customerPhone)
                put("fulfillment", order.fulfillmentType)
                put("address_or_time", order.addressOrTime)
                put("items", order.itemsSummary)
                put("total_amount", order.totalAmount)
                put("notes", order.notes)
                put("channel", order.channel)
            }

            val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url(trimmed).post(body).build()
            client.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) Result.success(Unit)
                else Result.failure(IllegalStateException("Webhook HTTP ${resp.code}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    internal fun parseProductsCsv(csvText: String): List<FruitProduct> {
        val rows = parseCsvRows(csvText)
        if (rows.size < 2) return emptyList()

        val headers = rows.first().map { normalizeHeader(it) }
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

        fun indexOfAny(vararg candidates: String): Int {
            for (candidate in candidates) {
                val idx = headers.indexOf(candidate)
                if (idx >= 0) return idx
            }
            return -1
        }

        val idIdx = indexOfAny("product_id", "id", "sku")
        val nameIdx = indexOfAny("fruit_name", "name", "fruit", "product", "item")
        val catIdx = indexOfAny("category", "group", "type")
        val unitIdx = indexOfAny("unit", "unit_label", "weight", "pack")
        val priceIdx = indexOfAny("daily_price", "price", "rate", "price_per_unit")
        val qtyIdx = indexOfAny("stock_qty", "qty", "quantity", "stock", "available_qty")
        val statusIdx = indexOfAny("stock_status", "status", "availability")
        val notesIdx = indexOfAny("notes", "description", "note")
        val updatedIdx = indexOfAny("last_updated", "updated", "date")

        if (nameIdx < 0) return emptyList()

        val result = mutableListOf<FruitProduct>()
        rows.drop(1).forEachIndexed { rowOffset, cells ->
            val rawName = cells.getOrNull(nameIdx)?.trim().orEmpty()
            if (rawName.isBlank()) return@forEachIndexed

            val rawId = cells.getOrNull(idIdx)?.trim().orEmpty()
                .ifBlank { "FRT-${(rowOffset + 1).toString().padStart(3, '0')}" }
            val rawPrice = cells.getOrNull(priceIdx)?.trim().orEmpty()
                .replace(Regex("[^0-9.]"), "")
                .toDoubleOrNull() ?: 0.0
            val rawQty = cells.getOrNull(qtyIdx)?.trim().orEmpty()
                .replace(Regex("[^0-9-]"), "")
                .toIntOrNull() ?: 10
            val rawStatus = cells.getOrNull(statusIdx)?.trim().orEmpty()
            val resolvedStatus = StockStatus.fromRaw(rawStatus, rawQty)
            val resolvedCategory = FruitCategory.fromRaw(cells.getOrNull(catIdx).orEmpty()).label
            val resolvedUnit = cells.getOrNull(unitIdx)?.trim().orEmpty().ifBlank { "per kg" }
            val resolvedNotes = cells.getOrNull(notesIdx)?.trim().orEmpty()
            val resolvedUpdated = cells.getOrNull(updatedIdx)?.trim().orEmpty().ifBlank { today }

            result += FruitProduct(
                productId = rawId,
                fruitName = rawName,
                category = resolvedCategory,
                unit = resolvedUnit,
                dailyPrice = rawPrice.coerceAtLeast(0.0),
                stockQty = rawQty.coerceAtLeast(0),
                stockStatus = resolvedStatus.sheetValue,
                notes = resolvedNotes,
                lastUpdated = resolvedUpdated,
            )
        }
        return result
    }

    private fun normalizeHeader(raw: String): String {
        return raw.trim()
            .removePrefix("\uFEFF")
            .lowercase(Locale.US)
            .replace(" ", "_")
            .replace("-", "_")
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            cell.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        cell.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == ',' -> {
                    currentRow.add(cell.toString())
                    cell.clear()
                }
                ch == '\r' -> Unit
                ch == '\n' -> {
                    currentRow.add(cell.toString())
                    cell.clear()
                    if (currentRow.any { it.isNotBlank() }) {
                        rows.add(currentRow.toList())
                    }
                    currentRow.clear()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            if (currentRow.any { it.isNotBlank() }) {
                rows.add(currentRow.toList())
            }
        }
        return rows
    }
}
