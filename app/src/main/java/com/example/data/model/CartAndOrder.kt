package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

data class CartLineItem(
    val product: FruitProduct,
    val quantity: Int,
) {
    val lineTotal: Double get() = product.dailyPrice * quantity
}

enum class FulfillmentType(val label: String) {
    PICKUP("Market Pickup"),
    DELIVERY("Local Delivery"),
}

enum class OrderNotificationChannel(val label: String) {
    TELEGRAM("Telegram"),
    EMAIL("Email"),
}

@Keep
@IgnoreExtraProperties
data class CustomerOrder(
    @DocumentId val orderId: String = "",
    val userId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val fulfillmentType: String = FulfillmentType.PICKUP.label,
    val addressOrTime: String = "",
    val notes: String = "",
    val itemsSummary: String = "",
    val totalAmount: Double = 0.0,
    val channel: String = OrderNotificationChannel.TELEGRAM.label,
    val status: String = "NEW",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MarketSettings(
    val userId: String = "",
    val storeName: String = "Orchard Fresh Market",
    val googleSheetUrl: String = "",
    val sheetTabName: String = "Products",
    val ownerEmail: String = "",
    val telegramUsername: String = "",
    val telegramBotToken: String = "",
    val telegramChatId: String = "",
    val appsScriptWebhookUrl: String = "",
    val lastSyncedAt: String = "Cloud-synced daily board",
    val currencySymbol: String = "$",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)
