package com.example.ui

import android.content.Intent
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.CartLineItem
import com.example.data.model.CustomerOrder
import com.example.data.model.FruitProduct
import com.example.data.model.FulfillmentType
import com.example.data.model.MarketSettings
import com.example.data.model.OrderNotificationChannel
import com.example.data.remote.GoogleSheetsSyncService
import com.example.data.remote.NotificationDispatchResult
import com.example.data.remote.OrderNotificationService
import com.example.data.repository.MarketRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface MarketUiEvent {
    data class ShowMessage(val message: String) : MarketUiEvent
    data class OpenExternalIntent(val intent: Intent, val fallbackMessage: String) : MarketUiEvent
    data class CopyText(val label: String, val text: String, val toastMessage: String) : MarketUiEvent
}

data class OrderFormState(
    val customerName: String = "",
    val customerPhone: String = "",
    val fulfillmentType: FulfillmentType = FulfillmentType.PICKUP,
    val addressOrTime: String = "",
    val notes: String = "",
    val isSubmitting: Boolean = false,
    val lastConfirmedOrder: CustomerOrder? = null,
)

data class MarketUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val allProducts: List<FruitProduct> = emptyList(),
    val filteredProducts: List<FruitProduct> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: String = "All",
    val inStockOnly: Boolean = false,
    val cartQuantities: Map<String, Int> = emptyMap(),
    val cartLines: List<CartLineItem> = emptyList(),
    val cartItemCount: Int = 0,
    val cartTotal: Double = 0.0,
    val settings: MarketSettings = MarketSettings(),
    val orders: List<CustomerOrder> = emptyList(),
    val isSyncingSheet: Boolean = false,
    val orderForm: OrderFormState = OrderFormState(),
)

private sealed interface StreamSlice<out T> {
    data object Loading : StreamSlice<Nothing>
    data class Data<T>(val value: T) : StreamSlice<T>
    data class Error(val message: String) : StreamSlice<Nothing>
}

class MarketViewModel(
    private val repository: MarketRepository,
    private val currentUserId: String,
    private val notificationService: OrderNotificationService = OrderNotificationService(),
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val selectedCategory = MutableStateFlow("All")
    private val inStockOnly = MutableStateFlow(false)
    private val cartQuantities = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val isSyncingSheet = MutableStateFlow(false)
    private val orderForm = MutableStateFlow(OrderFormState())

    private val _events = MutableSharedFlow<MarketUiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<MarketUiEvent> = _events.asSharedFlow()

    private val productsStream: StateFlow<StreamSlice<List<FruitProduct>>> =
        repository.observeProducts(currentUserId)
            .map<List<FruitProduct>, StreamSlice<List<FruitProduct>>> { StreamSlice.Data(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing products", rootError)
                emit(StreamSlice.Error(rootError.localizedMessage ?: "Failed to load daily fruits"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = StreamSlice.Loading,
            )

    private val ordersStream: StateFlow<List<CustomerOrder>> =
        repository.observeOrders(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing orders", firestoreError ?: error)
                emit(emptyList())
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = emptyList(),
            )

    private val settingsStream: StateFlow<MarketSettings> =
        repository.observeSettings(currentUserId)
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                Log.w(TAG, "Error observing market settings", firestoreError ?: error)
                emit(MarketSettings(userId = currentUserId))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = MarketSettings(userId = currentUserId),
            )

    private val filterFlow = combine(
        searchQuery,
        selectedCategory,
        inStockOnly,
        cartQuantities,
    ) { query, category, stockOnly, cart ->
        FilterBundle(query, category, stockOnly, cart)
    }

    private val auxFlow = combine(
        settingsStream,
        ordersStream,
        isSyncingSheet,
        orderForm,
    ) { settings, orders, syncing, form ->
        AuxBundle(settings, orders, syncing, form)
    }

    val uiState: StateFlow<MarketUiState> = combine(
        productsStream,
        filterFlow,
        auxFlow,
    ) { slice, filters, aux ->
        val products = when (slice) {
            is StreamSlice.Data -> slice.value
            else -> emptyList()
        }
        val trimmedQuery = filters.searchQuery.trim().lowercase(Locale.US)
        val filtered = products.filter { item ->
            val matchesCategory = filters.selectedCategory == "All" ||
                item.category.equals(filters.selectedCategory, ignoreCase = true)
            val matchesStock = !filters.inStockOnly || item.isOrderable
            val matchesQuery = trimmedQuery.isEmpty() ||
                item.fruitName.lowercase(Locale.US).contains(trimmedQuery) ||
                item.category.lowercase(Locale.US).contains(trimmedQuery) ||
                item.notes.lowercase(Locale.US).contains(trimmedQuery)
            matchesCategory && matchesStock && matchesQuery
        }

        val productById = products.associateBy { it.productId }
        val lines = filters.cartQuantities.mapNotNull { (id, qty) ->
            val product = productById[id]
            if (product != null && qty > 0 && product.isOrderable) {
                CartLineItem(product = product, quantity = qty.coerceAtMost(product.stockQty))
            } else {
                null
            }
        }.sortedBy { it.product.fruitName }

        MarketUiState(
            isLoading = slice is StreamSlice.Loading,
            errorMessage = (slice as? StreamSlice.Error)?.message,
            allProducts = products,
            filteredProducts = filtered,
            searchQuery = filters.searchQuery,
            selectedCategory = filters.selectedCategory,
            inStockOnly = filters.inStockOnly,
            cartQuantities = lines.associate { it.product.productId to it.quantity },
            cartLines = lines,
            cartItemCount = lines.sumOf { it.quantity },
            cartTotal = lines.sumOf { it.lineTotal },
            settings = aux.settings,
            orders = aux.orders,
            isSyncingSheet = aux.isSyncingSheet,
            orderForm = aux.orderForm,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MarketUiState(),
    )

    init {
        viewModelScope.launch {
            repository.ensureSeeded(currentUserId)
                .onFailure { err ->
                    Log.w(TAG, "Initial seed check skipped or failed: ${err.message}")
                }
        }
    }

    // --- Storefront Filters ---

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun selectCategory(category: String) {
        selectedCategory.value = category
    }

    fun toggleInStockOnly() {
        inStockOnly.update { !it }
    }

    // --- Cart Operations ---

    fun addToCart(product: FruitProduct) {
        if (!product.isOrderable) {
            emitMessage("${product.fruitName} is currently sold out.")
            return
        }
        cartQuantities.update { current ->
            val existing = current[product.productId] ?: 0
            val next = (existing + 1).coerceAtMost(product.stockQty)
            if (next == existing) {
                emitMessage("Only ${product.stockQty} available today.")
            }
            current + (product.productId to next)
        }
        orderForm.update { it.copy(lastConfirmedOrder = null) }
    }

    fun decrementCart(productId: String) {
        cartQuantities.update { current ->
            val existing = current[productId] ?: 0
            if (existing <= 1) current - productId else current + (productId to (existing - 1))
        }
    }

    fun removeFromCart(productId: String) {
        cartQuantities.update { it - productId }
    }

    fun clearCart() {
        cartQuantities.value = emptyMap()
    }

    // --- Order Form & Free Email / Telegram Submission ---

    fun updateCustomerName(value: String) {
        orderForm.update { it.copy(customerName = value) }
    }

    fun updateCustomerPhone(value: String) {
        orderForm.update { it.copy(customerPhone = value) }
    }

    fun updateFulfillmentType(type: FulfillmentType) {
        orderForm.update { it.copy(fulfillmentType = type) }
    }

    fun updateAddressOrTime(value: String) {
        orderForm.update { it.copy(addressOrTime = value) }
    }

    fun updateOrderNotes(value: String) {
        orderForm.update { it.copy(notes = value) }
    }

    fun dismissOrderConfirmation() {
        orderForm.update { it.copy(lastConfirmedOrder = null) }
    }

    fun submitOrder(channel: OrderNotificationChannel) {
        val state = uiState.value
        val form = state.orderForm
        val lines = state.cartLines

        if (lines.isEmpty()) {
            emitMessage("Add at least one fruit to your basket first.")
            return
        }
        if (form.customerName.trim().isEmpty() || form.customerPhone.trim().length < 3) {
            emitMessage("Please enter your name and valid phone number.")
            return
        }
        if (form.fulfillmentType == FulfillmentType.DELIVERY && form.addressOrTime.isBlank()) {
            emitMessage("Please enter your delivery address.")
            return
        }

        viewModelScope.launch {
            orderForm.update { it.copy(isSubmitting = true) }

            val orderId = "ORD-" + SimpleDateFormat("MMdd-HHmmss", Locale.US).format(Date())
            val itemsSummary = lines.joinToString(", ") { "${it.product.fruitName} x${it.quantity}" }
            val draftOrder = CustomerOrder(
                orderId = orderId,
                userId = currentUserId,
                customerName = form.customerName.trim(),
                customerPhone = form.customerPhone.trim(),
                fulfillmentType = form.fulfillmentType.label,
                addressOrTime = form.addressOrTime.trim(),
                notes = form.notes.trim(),
                itemsSummary = itemsSummary,
                totalAmount = state.cartTotal,
                channel = channel.label,
                status = "NEW",
            )

            val savedResult = repository.recordOrder(
                userId = currentUserId,
                order = draftOrder,
                lines = lines,
                webhookUrl = state.settings.appsScriptWebhookUrl,
            )

            savedResult.onSuccess { savedOrder ->
                when (channel) {
                    OrderNotificationChannel.TELEGRAM -> {
                        when (val dispatch = notificationService.sendTelegramNotification(savedOrder, lines, state.settings)) {
                            is NotificationDispatchResult.BotSent -> emitMessage(dispatch.summary)
                            is NotificationDispatchResult.LaunchIntent -> {
                                _events.tryEmit(MarketUiEvent.OpenExternalIntent(dispatch.intent, dispatch.fallbackMessage))
                            }
                            is NotificationDispatchResult.Failed -> emitMessage(dispatch.reason)
                        }
                    }
                    OrderNotificationChannel.EMAIL -> {
                        val intent = notificationService.buildEmailNotificationIntent(savedOrder, lines, state.settings)
                        val fallback = if (state.settings.ownerEmail.isNotBlank()) {
                            "Opening Email app to ${state.settings.ownerEmail}…"
                        } else {
                            "Opening Email app — add Owner Email in Manage -> Sheets DB to prefill recipient."
                        }
                        _events.tryEmit(MarketUiEvent.OpenExternalIntent(intent, fallback))
                    }
                }

                cartQuantities.value = emptyMap()
                orderForm.update {
                    it.copy(
                        notes = "",
                        isSubmitting = false,
                        lastConfirmedOrder = savedOrder,
                    )
                }
            }.onFailure { err ->
                orderForm.update { it.copy(isSubmitting = false) }
                emitMessage(err.localizedMessage ?: "Could not submit order. Please try again.")
            }
        }
    }

    // --- Owner Daily Operations & Google Sheets Sync ---

    fun saveProduct(product: FruitProduct, isNew: Boolean) {
        viewModelScope.launch {
            repository.upsertProduct(currentUserId, product, isNew)
                .onSuccess { emitMessage("Saved ${product.fruitName}") }
                .onFailure { err -> emitMessage(err.localizedMessage ?: "Failed to save fruit.") }
        }
    }

    fun adjustStock(product: FruitProduct, delta: Int) {
        viewModelScope.launch {
            repository.adjustStock(currentUserId, product, delta)
                .onFailure { err -> emitMessage(err.localizedMessage ?: "Failed to update stock.") }
        }
    }

    fun cycleStockStatus(product: FruitProduct) {
        viewModelScope.launch {
            repository.cycleStockStatus(currentUserId, product)
                .onFailure { err -> emitMessage(err.localizedMessage ?: "Failed to update status.") }
        }
    }

    fun deleteProduct(product: FruitProduct) {
        viewModelScope.launch {
            repository.deleteProduct(currentUserId, product.productId)
                .onSuccess {
                    cartQuantities.update { it - product.productId }
                    emitMessage("Removed ${product.fruitName}")
                }
                .onFailure { err -> emitMessage(err.localizedMessage ?: "Failed to delete fruit.") }
        }
    }

    fun advanceOrderStatus(order: CustomerOrder) {
        if (order.status == "COMPLETED") return
        viewModelScope.launch {
            repository.advanceOrderStatus(currentUserId, order)
                .onSuccess { next -> emitMessage("Order ${order.orderId} marked $next") }
                .onFailure { err -> emitMessage(err.localizedMessage ?: "Failed to update order.") }
        }
    }

    fun saveSettings(updated: MarketSettings) {
        viewModelScope.launch {
            repository.saveSettings(currentUserId, updated)
                .onSuccess { emitMessage("Market settings synced to cloud") }
                .onFailure { err -> emitMessage(err.localizedMessage ?: "Failed to save settings.") }
        }
    }

    fun syncFromGoogleSheets(sheetUrlOverride: String? = null, tabOverride: String? = null) {
        val currentSettings = uiState.value.settings
        val sheetUrl = (sheetUrlOverride ?: currentSettings.googleSheetUrl).trim()
        val tabName = (tabOverride ?: currentSettings.sheetTabName).trim().ifBlank { "Products" }

        if (sheetUrl.isBlank()) {
            emitMessage("Paste your Google Sheet URL in Manage -> Sheets DB first.")
            return
        }

        viewModelScope.launch {
            isSyncingSheet.value = true
            val result = repository.syncFromGoogleSheet(
                userId = currentUserId,
                sheetUrl = sheetUrl,
                tabName = tabName,
                currentSettings = currentSettings,
            )
            isSyncingSheet.value = false

            result.onSuccess { count ->
                emitMessage("Synced $count fruits live from Google Sheets!")
            }.onFailure { err ->
                emitMessage(err.message ?: "Google Sheets sync failed.")
            }
        }
    }

    fun copyInventoryCsv() {
        viewModelScope.launch {
            repository.exportInventoryCsv(currentUserId)
                .onSuccess { csv ->
                    _events.tryEmit(
                        MarketUiEvent.CopyText(
                            label = "Orchard Fresh Products CSV",
                            text = csv,
                            toastMessage = "Inventory CSV copied — paste into Google Sheets row 1!",
                        )
                    )
                }
                .onFailure { err -> emitMessage(err.localizedMessage ?: "Failed to export CSV.") }
        }
    }

    fun copySchemaHeaderRow() {
        _events.tryEmit(
            MarketUiEvent.CopyText(
                label = "Google Sheets Header Row",
                text = GoogleSheetsSyncService.PRODUCTS_CSV_HEADER,
                toastMessage = "Header row copied for your 'Products' tab!",
            )
        )
    }

    fun copyWebConnectorHtml() {
        val settings = uiState.value.settings
        val html = GoogleSheetsSyncService.buildWebConnectorSnippet(
            sheetInput = settings.googleSheetUrl,
            tabName = settings.sheetTabName,
        )
        _events.tryEmit(
            MarketUiEvent.CopyText(
                label = "Google Sheets Web Storefront HTML",
                text = html,
                toastMessage = "Web interface HTML copied! Save as index.html to publish free.",
            )
        )
    }

    private fun emitMessage(message: String) {
        _events.tryEmit(MarketUiEvent.ShowMessage(message))
    }

    private data class FilterBundle(
        val searchQuery: String,
        val selectedCategory: String,
        val inStockOnly: Boolean,
        val cartQuantities: Map<String, Int>,
    )

    private data class AuxBundle(
        val settings: MarketSettings,
        val orders: List<CustomerOrder>,
        val isSyncingSheet: Boolean,
        val orderForm: OrderFormState,
    )

    private companion object {
        const val TAG = "MarketVM"
    }
}
