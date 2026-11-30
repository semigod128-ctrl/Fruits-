package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.ShoppingBasket
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.CartLineItem
import com.example.data.model.CustomerOrder
import com.example.data.model.FulfillmentType
import com.example.data.model.OrderNotificationChannel
import com.example.ui.MarketUiState
import com.example.ui.components.QuantityStepper
import com.example.ui.components.formatCurrency
import com.example.ui.components.fruitDrawableFor

@Composable
fun CartCheckoutScreen(
    uiState: MarketUiState,
    onIncrement: (CartLineItem) -> Unit,
    onDecrement: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearCart: () -> Unit,
    onBrowseMarket: () -> Unit,
    onNameChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onFulfillmentChange: (FulfillmentType) -> Unit,
    onAddressOrTimeChange: (String) -> Unit,
    onNotesChange: (String) -> Unit,
    onSubmitOrder: (OrderNotificationChannel) -> Unit,
    onDismissConfirmation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currency = uiState.settings.currencySymbol
    val form = uiState.orderForm

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.cart_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        if (uiState.cartItemCount > 0) {
                            Text(
                                text = "${uiState.cartItemCount} fresh item${if (uiState.cartItemCount == 1) "" else "s"} selected",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (uiState.cartLines.isNotEmpty()) {
                        TextButton(
                            onClick = onClearCart,
                            modifier = Modifier.testTag("clear_cart_button"),
                        ) {
                            Text(stringResource(R.string.cart_clear))
                        }
                    }
                }
            }

            // Order Confirmation Banner
            if (form.lastConfirmedOrder != null) {
                item {
                    OrderConfirmationCard(
                        order = form.lastConfirmedOrder,
                        currency = currency,
                        onDismiss = onDismissConfirmation,
                    )
                }
            }

            // Empty Cart State
            if (uiState.cartLines.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ShoppingBasket,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = stringResource(R.string.cart_empty_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = stringResource(R.string.cart_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Button(
                                onClick = onBrowseMarket,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("cart_browse_fruits_button"),
                            ) {
                                Text(stringResource(R.string.cart_browse_cta))
                            }
                        }
                    }
                }
            } else {
                // Cart Items
                items(
                    items = uiState.cartLines,
                    key = { it.product.productId },
                ) { line ->
                    CartLineCard(
                        line = line,
                        currency = currency,
                        onDecrement = { onDecrement(line.product.productId) },
                        onIncrement = { onIncrement(line) },
                        onRemove = { onRemove(line.product.productId) },
                    )
                }

                // Total Estimate Card
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.cart_subtotal),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = "Pay at pickup or upon delivery",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                                )
                            }
                            Text(
                                text = formatCurrency(uiState.cartTotal, currency),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                // Order Submission Form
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
                                text = stringResource(R.string.order_form_title),
                                style = MaterialTheme.typography.titleLarge,
                            )

                            OutlinedTextField(
                                value = form.customerName,
                                onValueChange = onNameChange,
                                label = { Text(stringResource(R.string.order_name_label)) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("order_customer_name_input"),
                                shape = MaterialTheme.shapes.small,
                            )

                            OutlinedTextField(
                                value = form.customerPhone,
                                onValueChange = onPhoneChange,
                                label = { Text(stringResource(R.string.order_phone_label)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("order_customer_phone_input"),
                                shape = MaterialTheme.shapes.small,
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                FilterChip(
                                    selected = form.fulfillmentType == FulfillmentType.PICKUP,
                                    onClick = { onFulfillmentChange(FulfillmentType.PICKUP) },
                                    label = { Text(stringResource(R.string.order_fulfillment_pickup)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.Storefront,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("fulfillment_pickup_chip"),
                                )
                                FilterChip(
                                    selected = form.fulfillmentType == FulfillmentType.DELIVERY,
                                    onClick = { onFulfillmentChange(FulfillmentType.DELIVERY) },
                                    label = { Text(stringResource(R.string.order_fulfillment_delivery)) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Outlined.LocalShipping,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("fulfillment_delivery_chip"),
                                )
                            }

                            OutlinedTextField(
                                value = form.addressOrTime,
                                onValueChange = onAddressOrTimeChange,
                                label = {
                                    Text(
                                        if (form.fulfillmentType == FulfillmentType.PICKUP) {
                                            stringResource(R.string.order_pickup_time_label)
                                        } else {
                                            stringResource(R.string.order_address_label)
                                        }
                                    )
                                },
                                placeholder = {
                                    Text(
                                        if (form.fulfillmentType == FulfillmentType.PICKUP) {
                                            "e.g. Today 5:30 PM"
                                        } else {
                                            "House / Street / Landmark"
                                        }
                                    )
                                },
                                singleLine = form.fulfillmentType == FulfillmentType.PICKUP,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("order_address_time_input"),
                                shape = MaterialTheme.shapes.small,
                            )

                            OutlinedTextField(
                                value = form.notes,
                                onValueChange = onNotesChange,
                                label = { Text(stringResource(R.string.order_notes_label)) },
                                placeholder = { Text("e.g. Semi-ripe bananas, crisp apples") },
                                maxLines = 2,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("order_notes_input"),
                                shape = MaterialTheme.shapes.small,
                            )

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )

                            val botConfigured = uiState.settings.telegramBotToken.isNotBlank() &&
                                uiState.settings.telegramChatId.isNotBlank()

                            Button(
                                onClick = { onSubmitOrder(OrderNotificationChannel.TELEGRAM) },
                                enabled = !form.isSubmitting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .testTag("submit_order_telegram_button"),
                                shape = RoundedCornerShape(50),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                if (form.isSubmitting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (botConfigured) {
                                        "Send Instant Telegram Alert"
                                    } else {
                                        stringResource(R.string.order_send_telegram)
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }

                            OutlinedButton(
                                onClick = { onSubmitOrder(OrderNotificationChannel.EMAIL) },
                                enabled = !form.isSubmitting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 50.dp)
                                    .testTag("submit_order_email_button"),
                                shape = RoundedCornerShape(50),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Email,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.order_send_email),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CartLineCard(
    line: CartLineItem,
    currency: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(id = fruitDrawableFor(line.product)),
                contentDescription = line.product.fruitName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(64.dp)
                    .clip(MaterialTheme.shapes.small),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = line.product.fruitName,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "${formatCurrency(line.product.dailyPrice, currency)} ${line.product.unit}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = formatCurrency(line.lineTotal, currency),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("remove_cart_${line.product.productId}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_remove_item),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                QuantityStepper(
                    quantity = line.quantity,
                    maxQuantity = line.product.stockQty,
                    onDecrement = onDecrement,
                    onIncrement = onIncrement,
                    tagPrefix = "cart_qty_${line.product.productId}",
                )
            }
        }
    }
}

@Composable
private fun OrderConfirmationCard(
    order: CustomerOrder,
    currency: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("order_confirmation_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "${stringResource(R.string.order_confirmed_title)} • ${order.orderId}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Text(
                text = "${order.itemsSummary} (${formatCurrency(order.totalAmount, currency)})",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = "Notified via ${order.channel} • ${order.fulfillmentType}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End),
            ) {
                Text("Dismiss")
            }
        }
    }
}
