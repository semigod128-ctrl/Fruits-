package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.model.CartLineItem
import com.example.data.model.CustomerOrder
import com.example.data.model.MarketSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed interface NotificationDispatchResult {
    data class BotSent(val summary: String) : NotificationDispatchResult
    data class LaunchIntent(val intent: Intent, val fallbackMessage: String) : NotificationDispatchResult
    data class Failed(val reason: String) : NotificationDispatchResult
}

class OrderNotificationService {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun formatOrderMessage(
        order: CustomerOrder,
        lines: List<CartLineItem>,
        settings: MarketSettings,
    ): String {
        val currency = settings.currencySymbol
        val sb = StringBuilder()
        sb.appendLine("NEW FRUIT ORDER — ${settings.storeName}")
        sb.appendLine("Order ID: ${order.orderId}")
        sb.appendLine("Customer: ${order.customerName}")
        sb.appendLine("Phone: ${order.customerPhone}")
        sb.appendLine("Method: ${order.fulfillmentType}")
        if (order.addressOrTime.isNotBlank()) {
            sb.appendLine("Details: ${order.addressOrTime}")
        }
        sb.appendLine("")
        sb.appendLine("Items:")
        lines.forEach { line ->
            val unitPrice = String.format(Locale.US, "%s%.2f", currency, line.product.dailyPrice)
            val subtotal = String.format(Locale.US, "%s%.2f", currency, line.lineTotal)
            sb.appendLine("• ${line.product.fruitName} x${line.quantity} (${line.product.unit} @ $unitPrice) = $subtotal")
        }
        sb.appendLine("")
        sb.appendLine("Estimated Total: ${String.format(Locale.US, "%s%.2f", currency, order.totalAmount)}")
        if (order.notes.isNotBlank()) {
            sb.appendLine("Notes: ${order.notes}")
        }
        return sb.toString().trim()
    }

    /**
     * Zero-cost Telegram notification:
     * 1. If Telegram Bot Token + Chat ID are configured in Manage -> Settings, sends directly via Telegram Bot API (free forever).
     * 2. Otherwise opens Telegram directly to the owner's username (t.me/<user>?text=...) or Android share sheet.
     */
    suspend fun sendTelegramNotification(
        order: CustomerOrder,
        lines: List<CartLineItem>,
        settings: MarketSettings,
    ): NotificationDispatchResult {
        val message = formatOrderMessage(order, lines, settings)
        val token = settings.telegramBotToken.trim()
        val chatId = settings.telegramChatId.trim()

        if (token.isNotBlank() && chatId.isNotBlank()) {
            val botResult = postToTelegramBot(token, chatId, message)
            if (botResult.isSuccess) {
                return NotificationDispatchResult.BotSent("Order sent directly to owner's Telegram bot!")
            }
            // Fall through to share/link intent if bot credentials fail, while informing user
            val fallbackIntent = buildTelegramIntent(settings.telegramUsername, message)
            return NotificationDispatchResult.LaunchIntent(
                intent = fallbackIntent,
                fallbackMessage = "Bot API unreachable (${botResult.exceptionOrNull()?.message}). Opening Telegram to send manually.",
            )
        }

        val intent = buildTelegramIntent(settings.telegramUsername, message)
        return NotificationDispatchResult.LaunchIntent(
            intent = intent,
            fallbackMessage = if (settings.telegramUsername.isNotBlank()) {
                "Opening Telegram chat with @${settings.telegramUsername}…"
            } else {
                "Choose Telegram to send your order message."
            },
        )
    }

    fun buildEmailNotificationIntent(
        order: CustomerOrder,
        lines: List<CartLineItem>,
        settings: MarketSettings,
    ): Intent {
        val message = formatOrderMessage(order, lines, settings)
        val subject = "Fruit Order ${order.orderId} — ${order.customerName}"
        val recipient = settings.ownerEmail.trim()
        val encodedSubject = URLEncoder.encode(subject, "UTF-8").replace("+", "%20")
        val encodedBody = URLEncoder.encode(message, "UTF-8").replace("+", "%20")
        val mailtoUri = Uri.parse("mailto:$recipient?subject=$encodedSubject&body=$encodedBody")
        return Intent(Intent.ACTION_SENDTO, mailtoUri)
    }

    private fun buildTelegramIntent(telegramUsername: String, message: String): Intent {
        val cleanUser = telegramUsername.trim().removePrefix("@")
        return if (cleanUser.isNotBlank()) {
            val encodedText = URLEncoder.encode(message, "UTF-8").replace("+", "%20")
            Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$cleanUser?text=$encodedText"))
        } else {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, message)
            }
            Intent.createChooser(sendIntent, "Send Order via Telegram")
        }
    }

    private suspend fun postToTelegramBot(
        botToken: String,
        chatId: String,
        message: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val url = "https://api.telegram.org/bot$botToken/sendMessage"
            val payload = JSONObject().apply {
                put("chat_id", chatId)
                put("text", message)
            }
            val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder().url(url).post(body).build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    Result.failure(IllegalStateException("HTTP ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun launchSafely(context: Context, intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
