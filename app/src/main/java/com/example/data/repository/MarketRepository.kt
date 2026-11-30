package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CartLineItem
import com.example.data.model.CustomerOrder
import com.example.data.model.FruitCategory
import com.example.data.model.FruitProduct
import com.example.data.model.FulfillmentType
import com.example.data.model.MarketSettings
import com.example.data.model.OrderNotificationChannel
import com.example.data.model.StockStatus
import com.example.data.remote.GoogleSheetsSyncService
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MarketRepository(
    private val db: FirebaseFirestore,
    private val sheetsSyncService: GoogleSheetsSyncService = GoogleSheetsSyncService(),
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing market data.")
        check(uid == expectedUserId) { "Signed-in account changed; refusing cross-user write." }
        return uid
    }

    private fun sanitizeDocId(raw: String, fallbackPrefix: String): String {
        val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(64)
        return cleaned.ifBlank { "${fallbackPrefix}-${System.currentTimeMillis()}" }
    }

    fun observeProducts(userId: String): Flow<List<FruitProduct>> {
        val path = "users/$userId/products"
        return db.collection("users").document(userId).collection("products")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    FruitProduct::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                ).sortedWith(
                    compareBy<FruitProduct>(
                        {
                            when (it.parsedStatus) {
                                StockStatus.IN_STOCK -> 0
                                StockStatus.LOW_STOCK -> 1
                                StockStatus.SOLD_OUT -> 2
                            }
                        },
                        { it.fruitName.lowercase(Locale.US) },
                    )
                )
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    fun observeOrders(userId: String): Flow<List<CustomerOrder>> {
        val path = "users/$userId/orders"
        return db.collection("users").document(userId).collection("orders")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CustomerOrder::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                throw error
            }
    }

    fun observeSettings(userId: String): Flow<MarketSettings> {
        val path = "users/$userId/config/market"
        return db.collection("users").document(userId)
            .collection("config").document("market")
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(
                        MarketSettings::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ) ?: MarketSettings(userId = userId)
                } else {
                    MarketSettings(userId = userId)
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.GET, path)
                }
                throw error
            }
    }

    suspend fun ensureSeeded(userId: String): Result<Unit> {
        val productsPath = "users/$userId/products"
        return try {
            val uid = requireUserId(userId)
            val existing = db.collection("users").document(uid).collection("products")
                .limit(1)
                .get()
                .await()
            if (existing.isEmpty) {
                val batch = db.batch()
                starterProducts(uid).forEach { product ->
                    val docId = sanitizeDocId(product.productId, "FRT")
                    val ref = db.collection("users").document(uid).collection("products").document(docId)
                    batch.set(ref, productCreateMap(uid, product))
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, productsPath)
            Result.failure(e)
        }
    }

    suspend fun upsertProduct(userId: String, product: FruitProduct, isNew: Boolean): Result<Unit> {
        val docId = sanitizeDocId(product.productId, "FRT")
        val docPath = "users/$userId/products/$docId"
        return try {
            val uid = requireUserId(userId)
            val normalized = sanitizeProduct(uid, product)
            val ref = db.collection("users").document(uid).collection("products").document(docId)
            if (isNew) {
                ref.set(productCreateMap(uid, normalized)).await()
            } else {
                val snap = ref.get().await()
                if (snap.exists()) {
                    ref.update(productUpdateMap(normalized)).await()
                } else {
                    ref.set(productCreateMap(uid, normalized)).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isNew) OperationType.CREATE else OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun adjustStock(userId: String, product: FruitProduct, delta: Int): Result<Unit> {
        val docId = sanitizeDocId(product.productId, "FRT")
        val docPath = "users/$userId/products/$docId"
        return try {
            val uid = requireUserId(userId)
            val newQty = (product.stockQty + delta).coerceIn(0, 100_000)
            val newStatus = when {
                newQty == 0 -> StockStatus.SOLD_OUT.sheetValue
                newQty <= 5 -> StockStatus.LOW_STOCK.sheetValue
                else -> StockStatus.IN_STOCK.sheetValue
            }
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            db.collection("users").document(uid).collection("products").document(docId)
                .update(
                    mapOf(
                        "stockQty" to newQty,
                        "stockStatus" to newStatus,
                        "lastUpdated" to today,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun cycleStockStatus(userId: String, product: FruitProduct): Result<Unit> {
        val docId = sanitizeDocId(product.productId, "FRT")
        val docPath = "users/$userId/products/$docId"
        return try {
            val uid = requireUserId(userId)
            val next = when (product.parsedStatus) {
                StockStatus.IN_STOCK -> StockStatus.LOW_STOCK
                StockStatus.LOW_STOCK -> StockStatus.SOLD_OUT
                StockStatus.SOLD_OUT -> StockStatus.IN_STOCK
            }
            val adjustedQty = when (next) {
                StockStatus.SOLD_OUT -> 0
                StockStatus.LOW_STOCK -> if (product.stockQty in 1..5) product.stockQty else 3
                StockStatus.IN_STOCK -> if (product.stockQty <= 0) 15 else product.stockQty
            }.coerceIn(0, 100_000)
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            db.collection("users").document(uid).collection("products").document(docId)
                .update(
                    mapOf(
                        "stockQty" to adjustedQty,
                        "stockStatus" to next.sheetValue,
                        "lastUpdated" to today,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(userId: String, productId: String): Result<Unit> {
        val docId = sanitizeDocId(productId, "FRT")
        val docPath = "users/$userId/products/$docId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).collection("products").document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncFromGoogleSheet(
        userId: String,
        sheetUrl: String,
        tabName: String,
        currentSettings: MarketSettings,
    ): Result<Int> {
        val fetched = sheetsSyncService.fetchProductsFromSheet(sheetUrl, tabName)
        val products = fetched.getOrElse { return Result.failure(it) }
        val productsPath = "users/$userId/products"
        return try {
            val uid = requireUserId(userId)
            val col = db.collection("users").document(uid).collection("products")
            val existingDocs = col.get().await().documents.associateBy { it.id }

            // Upsert imported rows from Google Sheets (preserving createdAt for existing docs)
            val importedIds = mutableSetOf<String>()
            products.forEachIndexed { idx, rawProduct ->
                val docId = sanitizeDocId(
                    rawProduct.productId.ifBlank { "FRT-${(idx + 1).toString().padStart(3, '0')}" },
                    "FRT",
                )
                importedIds.add(docId)
                val safeProduct = sanitizeProduct(uid, rawProduct.copy(productId = docId))
                val ref = col.document(docId)
                if (existingDocs.containsKey(docId)) {
                    ref.update(productUpdateMap(safeProduct)).await()
                } else {
                    ref.set(productCreateMap(uid, safeProduct)).await()
                }
            }

            // Remove stale products no longer present in the sheet
            existingDocs.keys
                .filter { it !in importedIds }
                .forEach { staleId -> col.document(staleId).delete().await() }

            val stamp = SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date())
            saveSettings(
                userId = uid,
                updated = currentSettings.copy(
                    googleSheetUrl = sheetUrl.trim(),
                    sheetTabName = tabName.trim().ifBlank { "Products" },
                    lastSyncedAt = "Sheet synced $stamp (${products.size} items)",
                ),
            )
            Result.success(products.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, productsPath)
            Result.failure(e)
        }
    }

    suspend fun exportInventoryCsv(userId: String): Result<String> {
        val path = "users/$userId/products"
        return try {
            val uid = requireUserId(userId)
            val products = db.collection("users").document(uid).collection("products")
                .get()
                .await()
                .toObjects(FruitProduct::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.productId }
            Result.success(GoogleSheetsSyncService.exportProductsToCsv(products))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun recordOrder(
        userId: String,
        order: CustomerOrder,
        lines: List<CartLineItem>,
        webhookUrl: String,
    ): Result<CustomerOrder> {
        val docId = sanitizeDocId(order.orderId, "ORD")
        val docPath = "users/$userId/orders/$docId"
        return try {
            val uid = requireUserId(userId)
            val safeFulfillment = FulfillmentType.entries
                .firstOrNull { it.label == order.fulfillmentType }?.label
                ?: FulfillmentType.PICKUP.label
            val safeChannel = OrderNotificationChannel.entries
                .firstOrNull { it.label == order.channel }?.label
                ?: OrderNotificationChannel.TELEGRAM.label

            val payload = mapOf(
                "userId" to uid,
                "customerName" to order.customerName.trim().take(100),
                "customerPhone" to order.customerPhone.trim().take(40),
                "fulfillmentType" to safeFulfillment,
                "addressOrTime" to order.addressOrTime.trim().take(240),
                "notes" to order.notes.trim().take(300),
                "itemsSummary" to order.itemsSummary.trim().take(1000),
                "totalAmount" to order.totalAmount.coerceIn(0.0, 1_000_000.0),
                "channel" to safeChannel,
                "status" to "NEW",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            db.collection("users").document(uid).collection("orders").document(docId)
                .set(payload)
                .await()

            lines.forEach { line ->
                adjustStock(uid, line.product, -line.quantity)
            }

            if (webhookUrl.isNotBlank()) {
                sheetsSyncService.postOrderToAppsScriptWebhook(webhookUrl, order.copy(orderId = docId))
            }
            Result.success(order.copy(orderId = docId, userId = uid))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun advanceOrderStatus(userId: String, order: CustomerOrder): Result<String> {
        val next = when (order.status) {
            "NEW" -> "READY"
            "READY" -> "COMPLETED"
            else -> return Result.success("COMPLETED")
        }
        val docId = sanitizeDocId(order.orderId, "ORD")
        val docPath = "users/$userId/orders/$docId"
        return try {
            val uid = requireUserId(userId)
            db.collection("users").document(uid).collection("orders").document(docId)
                .update(
                    mapOf(
                        "status" to next,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(next)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveSettings(userId: String, updated: MarketSettings): Result<Unit> {
        val docPath = "users/$userId/config/market"
        return try {
            val uid = requireUserId(userId)
            val ref = db.collection("users").document(uid).collection("config").document("market")
            val safeStore = updated.storeName.trim().ifBlank { "Orchard Fresh Market" }.take(80)
            val safeSheet = updated.googleSheetUrl.trim().take(500)
            val safeTab = updated.sheetTabName.trim().ifBlank { "Products" }.take(64)
            val safeEmail = updated.ownerEmail.trim().take(160)
            val safeTgUser = updated.telegramUsername.trim().removePrefix("@").take(64)
            val safeTgToken = updated.telegramBotToken.trim().take(160)
            val safeTgChat = updated.telegramChatId.trim().take(64)
            val safeWebhook = updated.appsScriptWebhookUrl.trim().take(500)
            val safeSync = updated.lastSyncedAt.trim().ifBlank { "Cloud-synced daily board" }.take(80)
            val safeCurrency = updated.currencySymbol.trim().ifBlank { "$" }.take(6)

            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "storeName" to safeStore,
                        "googleSheetUrl" to safeSheet,
                        "sheetTabName" to safeTab,
                        "ownerEmail" to safeEmail,
                        "telegramUsername" to safeTgUser,
                        "telegramBotToken" to safeTgToken,
                        "telegramChatId" to safeTgChat,
                        "appsScriptWebhookUrl" to safeWebhook,
                        "lastSyncedAt" to safeSync,
                        "currencySymbol" to safeCurrency,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "storeName" to safeStore,
                        "googleSheetUrl" to safeSheet,
                        "sheetTabName" to safeTab,
                        "ownerEmail" to safeEmail,
                        "telegramUsername" to safeTgUser,
                        "telegramBotToken" to safeTgToken,
                        "telegramChatId" to safeTgChat,
                        "appsScriptWebhookUrl" to safeWebhook,
                        "lastSyncedAt" to safeSync,
                        "currencySymbol" to safeCurrency,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun sanitizeProduct(uid: String, raw: FruitProduct): FruitProduct {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val qty = raw.stockQty.coerceIn(0, 100_000)
        val status = StockStatus.fromRaw(raw.stockStatus, qty).sheetValue
        return raw.copy(
            userId = uid,
            fruitName = raw.fruitName.trim().ifBlank { "Fresh Fruit" }.take(80),
            category = FruitCategory.fromRaw(raw.category).label,
            unit = raw.unit.trim().ifBlank { "per kg" }.take(40),
            dailyPrice = raw.dailyPrice.coerceIn(0.0, 100_000.0),
            stockQty = qty,
            stockStatus = status,
            notes = raw.notes.trim().take(240),
            lastUpdated = raw.lastUpdated.trim().ifBlank { today }.take(32),
        )
    }

    private fun productCreateMap(uid: String, product: FruitProduct): Map<String, Any> = mapOf(
        "userId" to uid,
        "fruitName" to product.fruitName,
        "category" to product.category,
        "unit" to product.unit,
        "dailyPrice" to product.dailyPrice,
        "stockQty" to product.stockQty,
        "stockStatus" to product.stockStatus,
        "notes" to product.notes,
        "lastUpdated" to product.lastUpdated,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun productUpdateMap(product: FruitProduct): Map<String, Any> = mapOf(
        "fruitName" to product.fruitName,
        "category" to product.category,
        "unit" to product.unit,
        "dailyPrice" to product.dailyPrice,
        "stockQty" to product.stockQty,
        "stockStatus" to product.stockStatus,
        "notes" to product.notes,
        "lastUpdated" to product.lastUpdated,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    companion object {
        fun starterProducts(userId: String): List<FruitProduct> {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            return listOf(
                FruitProduct("FRT-001", userId, "Honeycrisp Apples", FruitCategory.ORCHARD.label, "per kg", 3.80, 28, StockStatus.IN_STOCK.sheetValue, "Crisp, sweet morning orchard batch", today),
                FruitProduct("FRT-002", userId, "Alphonso Mangoes", FruitCategory.TROPICAL.label, "per kg", 5.50, 14, StockStatus.IN_STOCK.sheetValue, "Sun-ripened & fragrant", today),
                FruitProduct("FRT-003", userId, "Valencia Oranges", FruitCategory.CITRUS.label, "per kg", 2.90, 35, StockStatus.IN_STOCK.sheetValue, "Juicy thin-skinned juicing oranges", today),
                FruitProduct("FRT-004", userId, "Ruby Strawberries", FruitCategory.BERRIES.label, "per 500g box", 4.25, 4, StockStatus.LOW_STOCK.sheetValue, "Picked at dawn — limited trays", today),
                FruitProduct("FRT-005", userId, "Cavendish Bananas", FruitCategory.TROPICAL.label, "per dozen", 1.95, 42, StockStatus.IN_STOCK.sheetValue, "Golden yellow, ready to eat", today),
                FruitProduct("FRT-006", userId, "Seedless Green Grapes", FruitCategory.BERRIES.label, "per kg", 4.60, 19, StockStatus.IN_STOCK.sheetValue, "Crunchy sweet clusters", today),
                FruitProduct("FRT-007", userId, "Bartlett Pears", FruitCategory.ORCHARD.label, "per kg", 3.40, 5, StockStatus.LOW_STOCK.sheetValue, "Soft buttery finish", today),
                FruitProduct("FRT-008", userId, "Sugar Baby Watermelon", FruitCategory.BERRIES.label, "per piece", 6.00, 0, StockStatus.SOLD_OUT.sheetValue, "Next harvest arrives tomorrow 7 AM", today),
            )
        }
    }
}
