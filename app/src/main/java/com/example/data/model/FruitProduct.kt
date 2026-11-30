package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class StockStatus(val sheetValue: String, val displayLabel: String) {
    IN_STOCK("IN_STOCK", "In Stock"),
    LOW_STOCK("LOW_STOCK", "Low Stock"),
    SOLD_OUT("SOLD_OUT", "Sold Out");

    companion object {
        fun fromRaw(raw: String, qty: Int): StockStatus {
            val normalized = raw.trim().uppercase().replace(" ", "_").replace("-", "_")
            return when {
                normalized.contains("OUT") || normalized == "UNAVAILABLE" || normalized == "0" -> SOLD_OUT
                normalized.contains("LOW") || normalized.contains("LIMITED") -> LOW_STOCK
                normalized.contains("IN") || normalized == "AVAILABLE" -> if (qty <= 0) SOLD_OUT else IN_STOCK
                qty <= 0 -> SOLD_OUT
                qty <= 5 -> LOW_STOCK
                else -> IN_STOCK
            }
        }
    }
}

enum class FruitCategory(val label: String) {
    ORCHARD("Orchard"),
    TROPICAL("Tropical"),
    CITRUS("Citrus"),
    BERRIES("Berries & Melons");

    companion object {
        fun fromRaw(raw: String): FruitCategory {
            val v = raw.trim().lowercase()
            return when {
                v.contains("trop") || v.contains("mango") || v.contains("banana") -> TROPICAL
                v.contains("citr") || v.contains("orange") || v.contains("lemon") -> CITRUS
                v.contains("berr") || v.contains("melon") || v.contains("grape") -> BERRIES
                else -> ORCHARD
            }
        }
    }
}

/**
 * Firestore document under /users/{userId}/products/{productId}
 * Mirrors the Google Sheets 'Products' table schema 1:1:
 * product_id | fruit_name | category | unit | daily_price | stock_qty | stock_status | notes | last_updated
 */
@Keep
@IgnoreExtraProperties
data class FruitProduct(
    @DocumentId val productId: String = "",
    val userId: String = "",
    val fruitName: String = "",
    val category: String = FruitCategory.ORCHARD.label,
    val unit: String = "per kg",
    val dailyPrice: Double = 0.0,
    val stockQty: Int = 0,
    val stockStatus: String = StockStatus.IN_STOCK.sheetValue,
    val notes: String = "",
    val lastUpdated: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    @get:Exclude
    val parsedStatus: StockStatus
        get() = StockStatus.fromRaw(stockStatus, stockQty)

    @get:Exclude
    val parsedCategory: FruitCategory
        get() = FruitCategory.fromRaw(category)

    @get:Exclude
    val isOrderable: Boolean
        get() = parsedStatus != StockStatus.SOLD_OUT && stockQty > 0
}
