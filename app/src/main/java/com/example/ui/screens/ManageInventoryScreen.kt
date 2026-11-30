package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Schema
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CustomerOrder
import com.example.data.model.FruitProduct
import com.example.data.model.MarketSettings
import com.example.data.model.StockStatus
import com.example.ui.MarketUiState
import com.example.ui.components.FruitEditorDialog
import com.example.ui.components.SheetsSchemaDialog
import com.example.ui.components.StockStatusBadge
import com.example.ui.components.formatCurrency

@Composable
fun ManageInventoryScreen(
    uiState: MarketUiState,
    userEmail: String?,
    onSaveProduct: (FruitProduct, Boolean) -> Unit,
    onDeleteProduct: (FruitProduct) -> Unit,
    onAdjustStock: (FruitProduct, Int) -> Unit,
    onCycleStockStatus: (FruitProduct) -> Unit,
    onAdvanceOrderStatus: (CustomerOrder) -> Unit,
    onSaveSettings: (MarketSettings) -> Unit,
    onSyncGoogleSheet: (String, String) -> Unit,
    onCopyInventoryCsv: () -> Unit,
    onCopySchemaHeader: () -> Unit,
    onCopyWebHtml: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedSection by remember { mutableIntStateOf(0) }
    var editingProduct by remember { mutableStateOf<FruitProduct?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showSchemaDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
        ) {
            // Header + Account Sign Out
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.manage_title),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    if (!userEmail.isNullOrBlank()) {
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("manage_sign_out_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Logout,
                        contentDescription = "Sign out",
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sign Out")
                }
            }

            // 3-Section Selector Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val tabs = listOf(
                    stringResource(R.string.manage_tab_inventory) to "manage_tab_inventory",
                    stringResource(R.string.manage_tab_sheets) to "manage_tab_sheets",
                    "${stringResource(R.string.manage_tab_orders)} (${uiState.orders.size})" to "manage_tab_orders",
                )
                tabs.forEachIndexed { idx, (label, tag) ->
                    FilterChip(
                        selected = selectedSection == idx,
                        onClick = { selectedSection = idx },
                        label = { Text(label) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag(tag),
                    )
                }
            }

            when (selectedSection) {
                0 -> InventoryBoardSection(
                    uiState = uiState,
                    onAddFruitClick = { showAddDialog = true },
                    onEditFruitClick = { editingProduct = it },
                    onAdjustStock = onAdjustStock,
                    onCycleStockStatus = onCycleStockStatus,
                )

                1 -> SheetsAndSettingsSection(
                    settings = uiState.settings,
                    isSyncing = uiState.isSyncingSheet,
                    onSyncGoogleSheet = onSyncGoogleSheet,
                    onCopyInventoryCsv = onCopyInventoryCsv,
                    onOpenSchemaGuide = { showSchemaDialog = true },
                    onSaveSettings = onSaveSettings,
                )

                2 -> OrdersListSection(
                    orders = uiState.orders,
                    currencySymbol = uiState.settings.currencySymbol,
                    onAdvanceStatus = onAdvanceOrderStatus,
                )
            }
        }
    }

    if (showAddDialog) {
        FruitEditorDialog(
            initialProduct = null,
            existingCount = uiState.allProducts.size,
            onSave = { product, isNew ->
                onSaveProduct(product, isNew)
                showAddDialog = false
            },
            onDelete = null,
            onDismiss = { showAddDialog = false },
        )
    }

    if (editingProduct != null) {
        FruitEditorDialog(
            initialProduct = editingProduct,
            existingCount = uiState.allProducts.size,
            onSave = { product, isNew ->
                onSaveProduct(product, isNew)
                editingProduct = null
            },
            onDelete = { product ->
                onDeleteProduct(product)
                editingProduct = null
            },
            onDismiss = { editingProduct = null },
        )
    }

    if (showSchemaDialog) {
        SheetsSchemaDialog(
            onCopyHeader = onCopySchemaHeader,
            onCopyWebHtml = onCopyWebHtml,
            onDismiss = { showSchemaDialog = false },
        )
    }
}

@Composable
private fun InventoryBoardSection(
    uiState: MarketUiState,
    onAddFruitClick: () -> Unit,
    onEditFruitClick: (FruitProduct) -> Unit,
    onAdjustStock: (FruitProduct, Int) -> Unit,
    onCycleStockStatus: (FruitProduct) -> Unit,
) {
    val inStock = uiState.allProducts.count { it.parsedStatus == StockStatus.IN_STOCK }
    val lowStock = uiState.allProducts.count { it.parsedStatus == StockStatus.LOW_STOCK }
    val soldOut = uiState.allProducts.count { it.parsedStatus == StockStatus.SOLD_OUT }
    val currency = uiState.settings.currencySymbol

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Daily Stock Metrics Summary Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SummaryStatCard("In Stock", inStock.toString(), MaterialTheme.colorScheme.primaryContainer, Modifier.weight(1f))
                SummaryStatCard("Low", lowStock.toString(), MaterialTheme.colorScheme.tertiaryContainer, Modifier.weight(1f))
                SummaryStatCard("Sold Out", soldOut.toString(), MaterialTheme.colorScheme.errorContainer, Modifier.weight(1f))
            }
        }

        // Quick Add Button
        item {
            Button(
                onClick = onAddFruitClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("manage_add_fruit_button"),
                shape = RoundedCornerShape(50),
            ) {
                Icon(imageVector = Icons.Rounded.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.manage_add_fruit))
            }
        }

        items(
            items = uiState.allProducts,
            key = { it.productId },
        ) { product ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = product.fruitName,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "${formatCurrency(product.dailyPrice, currency)} ${product.unit}  •  ${product.category}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { onEditFruitClick(product) },
                            modifier = Modifier.testTag("edit_fruit_${product.productId}"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit ${product.fruitName}",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 1-Tap Status Toggle
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onCycleStockStatus(product) }
                                .testTag("cycle_status_${product.productId}"),
                        ) {
                            StockStatusBadge(status = product.parsedStatus)
                        }

                        // Quick Daily Stock Adjust
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalIconButton(
                                onClick = { onAdjustStock(product, -1) },
                                enabled = product.stockQty > 0,
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("stock_dec_${product.productId}"),
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Decrease stock", modifier = Modifier.size(18.dp))
                            }
                            Text(
                                text = "${product.stockQty} left",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            )
                            FilledTonalIconButton(
                                onClick = { onAdjustStock(product, 1) },
                                modifier = Modifier
                                    .size(40.dp)
                                    .testTag("stock_inc_${product.productId}"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Increase stock", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatCard(
    label: String,
    value: String,
    containerColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
            Text(text = label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun SheetsAndSettingsSection(
    settings: MarketSettings,
    isSyncing: Boolean,
    onSyncGoogleSheet: (String, String) -> Unit,
    onCopyInventoryCsv: () -> Unit,
    onOpenSchemaGuide: () -> Unit,
    onSaveSettings: (MarketSettings) -> Unit,
) {
    var storeName by remember { mutableStateOf(settings.storeName) }
    var currencySymbol by remember { mutableStateOf(settings.currencySymbol) }
    var sheetUrl by remember { mutableStateOf(settings.googleSheetUrl) }
    var sheetTab by remember { mutableStateOf(settings.sheetTabName) }
    var ownerEmail by remember { mutableStateOf(settings.ownerEmail) }
    var telegramUser by remember { mutableStateOf(settings.telegramUsername) }
    var telegramToken by remember { mutableStateOf(settings.telegramBotToken) }
    var telegramChatId by remember { mutableStateOf(settings.telegramChatId) }
    var webhookUrl by remember { mutableStateOf(settings.appsScriptWebhookUrl) }

    LaunchedEffect(settings) {
        storeName = settings.storeName
        currencySymbol = settings.currencySymbol
        sheetUrl = settings.googleSheetUrl
        sheetTab = settings.sheetTabName
        ownerEmail = settings.ownerEmail
        telegramUser = settings.telegramUsername
        telegramToken = settings.telegramBotToken
        telegramChatId = settings.telegramChatId
        webhookUrl = settings.appsScriptWebhookUrl
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Google Sheets Database Connector Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.manage_sheets_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Edit daily fruit prices in Google Sheets for $0 and pull live updates straight into this app. Status: ${settings.lastSyncedAt}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedTextField(
                        value = sheetUrl,
                        onValueChange = { sheetUrl = it },
                        label = { Text(stringResource(R.string.manage_sheets_url_label)) },
                        placeholder = { Text("https://docs.google.com/spreadsheets/d/…") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_sheet_url_input"),
                    )

                    OutlinedTextField(
                        value = sheetTab,
                        onValueChange = { sheetTab = it },
                        label = { Text(stringResource(R.string.manage_sheets_tab_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_sheet_tab_input"),
                    )

                    Button(
                        onClick = { onSyncGoogleSheet(sheetUrl, sheetTab) },
                        enabled = !isSyncing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("sync_google_sheets_button"),
                        shape = RoundedCornerShape(50),
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.manage_sheets_sync_btn))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onCopyInventoryCsv,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("copy_inventory_csv_button"),
                            shape = RoundedCornerShape(50),
                        ) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Copy CSV", maxLines = 1)
                        }

                        OutlinedButton(
                            onClick = onOpenSchemaGuide,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_schema_guide_button"),
                            shape = RoundedCornerShape(50),
                        ) {
                            Icon(Icons.Outlined.Schema, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Schema & Web", maxLines = 1)
                        }
                    }
                }
            }
        }

        // Free Email & Telegram Order Notifications Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.manage_notify_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Configure your Email and Telegram handle so customer orders reach you instantly for free.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = storeName,
                            onValueChange = { storeName = it.take(80) },
                            label = { Text("Market Name") },
                            singleLine = true,
                            modifier = Modifier.weight(2f),
                        )
                        OutlinedTextField(
                            value = currencySymbol,
                            onValueChange = { currencySymbol = it.take(4) },
                            label = { Text("Currency") },
                            placeholder = { Text("$ or ₹") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    OutlinedTextField(
                        value = ownerEmail,
                        onValueChange = { ownerEmail = it },
                        label = { Text(stringResource(R.string.manage_owner_email_label)) },
                        placeholder = { Text("you@example.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_owner_email_input"),
                    )

                    OutlinedTextField(
                        value = telegramUser,
                        onValueChange = { telegramUser = it },
                        label = { Text(stringResource(R.string.manage_telegram_user_label)) },
                        placeholder = { Text("your_telegram_handle") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_telegram_user_input"),
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        text = "Optional Direct Automation (Telegram Bot / Apps Script)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    OutlinedTextField(
                        value = telegramToken,
                        onValueChange = { telegramToken = it },
                        label = { Text(stringResource(R.string.manage_telegram_token_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = telegramChatId,
                        onValueChange = { telegramChatId = it },
                        label = { Text(stringResource(R.string.manage_telegram_chat_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    OutlinedTextField(
                        value = webhookUrl,
                        onValueChange = { webhookUrl = it },
                        label = { Text(stringResource(R.string.manage_webhook_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        onClick = {
                            onSaveSettings(
                                settings.copy(
                                    storeName = storeName,
                                    currencySymbol = currencySymbol,
                                    googleSheetUrl = sheetUrl,
                                    sheetTabName = sheetTab,
                                    ownerEmail = ownerEmail,
                                    telegramUsername = telegramUser,
                                    telegramBotToken = telegramToken,
                                    telegramChatId = telegramChatId,
                                    appsScriptWebhookUrl = webhookUrl,
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("save_market_settings_button"),
                        shape = RoundedCornerShape(50),
                    ) {
                        Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.manage_save_settings))
                    }
                }
            }
        }
    }
}

@Composable
private fun OrdersListSection(
    orders: List<CustomerOrder>,
    currencySymbol: String,
    onAdvanceStatus: (CustomerOrder) -> Unit,
) {
    if (orders.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ReceiptLong,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = stringResource(R.string.manage_orders_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items = orders, key = { it.orderId }) { order ->
            val nextActionLabel = when (order.status) {
                "NEW" -> "Mark Ready"
                "READY" -> "Complete"
                else -> "Completed"
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${order.customerName}  •  ${order.orderId}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "${order.customerPhone}  •  ${order.fulfillmentType}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = formatCurrency(order.totalAmount, currencySymbol),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Text(
                        text = order.itemsSummary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (order.addressOrTime.isNotBlank()) {
                        Text(
                            text = "Details: ${order.addressOrTime}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = when (order.status) {
                                "NEW" -> MaterialTheme.colorScheme.secondaryContainer
                                "READY" -> MaterialTheme.colorScheme.tertiaryContainer
                                else -> MaterialTheme.colorScheme.primaryContainer
                            },
                        ) {
                            Text(
                                text = "${order.status} • via ${order.channel}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }

                        if (order.status != "COMPLETED") {
                            FilledTonalButton(
                                onClick = { onAdvanceStatus(order) },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("advance_order_${order.orderId}"),
                            ) {
                                Text(nextActionLabel)
                            }
                        }
                    }
                }
            }
        }
    }
}
