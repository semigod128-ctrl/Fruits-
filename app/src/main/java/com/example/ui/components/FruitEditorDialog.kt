package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.FruitCategory
import com.example.data.model.FruitProduct
import com.example.data.model.StockStatus
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FruitEditorDialog(
    initialProduct: FruitProduct?,
    existingCount: Int,
    onSave: (FruitProduct, Boolean) -> Unit,
    onDelete: ((FruitProduct) -> Unit)?,
    onDismiss: () -> Unit,
) {
    val isNew = initialProduct == null
    var fruitName by remember(initialProduct) { mutableStateOf(initialProduct?.fruitName ?: "") }
    var category by remember(initialProduct) {
        mutableStateOf(initialProduct?.parsedCategory ?: FruitCategory.ORCHARD)
    }
    var unit by remember(initialProduct) { mutableStateOf(initialProduct?.unit ?: "per kg") }
    var priceText by remember(initialProduct) {
        mutableStateOf(
            if (initialProduct != null) String.format(Locale.US, "%.2f", initialProduct.dailyPrice) else ""
        )
    }
    var qtyText by remember(initialProduct) {
        mutableStateOf(initialProduct?.stockQty?.toString() ?: "20")
    }
    var status by remember(initialProduct) {
        mutableStateOf(initialProduct?.parsedStatus ?: StockStatus.IN_STOCK)
    }
    var notes by remember(initialProduct) { mutableStateOf(initialProduct?.notes ?: "") }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isNew) stringResource(R.string.manage_add_fruit) else stringResource(R.string.manage_edit_fruit),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = fruitName,
                    onValueChange = { fruitName = it.take(80); validationError = null },
                    label = { Text("Fruit Name") },
                    placeholder = { Text("e.g. Kesar Mangoes") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_fruit_name"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it; validationError = null },
                        label = { Text("Daily Price") },
                        placeholder = { Text("3.50") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("editor_fruit_price"),
                    )
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { qtyText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Stock Qty") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("editor_fruit_qty"),
                    )
                }

                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it.take(40) },
                    label = { Text("Unit Label") },
                    placeholder = { Text("per kg / per dozen / per box") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_fruit_unit"),
                )

                Text(
                    text = "Category",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FruitCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) },
                        )
                    }
                }

                Text(
                    text = "Stock Status",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StockStatus.entries.forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = { status = st },
                            label = { Text(st.displayLabel) },
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(240) },
                    label = { Text("Freshness Note (optional)") },
                    placeholder = { Text("e.g. Sweet morning batch") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = fruitName.trim()
                    val parsedPrice = priceText.trim().toDoubleOrNull()
                    if (cleanName.isEmpty()) {
                        validationError = "Enter a fruit name."
                        return@Button
                    }
                    if (parsedPrice == null || parsedPrice < 0.0) {
                        validationError = "Enter a valid daily price."
                        return@Button
                    }
                    val parsedQty = (qtyText.toIntOrNull() ?: 0).coerceIn(0, 100_000)
                    val resolvedStatus = if (parsedQty == 0) StockStatus.SOLD_OUT else status
                    val id = initialProduct?.productId
                        ?: "FRT-${(existingCount + 1).toString().padStart(3, '0')}-${System.currentTimeMillis() % 1000}"

                    val saved = (initialProduct ?: FruitProduct()).copy(
                        productId = id,
                        fruitName = cleanName,
                        category = category.label,
                        unit = unit.trim().ifBlank { "per kg" },
                        dailyPrice = parsedPrice,
                        stockQty = if (resolvedStatus == StockStatus.SOLD_OUT) 0 else parsedQty,
                        stockStatus = resolvedStatus.sheetValue,
                        notes = notes.trim(),
                    )
                    onSave(saved, isNew)
                },
                modifier = Modifier.testTag("editor_save_fruit_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null && initialProduct != null) {
                    TextButton(
                        onClick = { onDelete(initialProduct) },
                        modifier = Modifier.testTag("editor_delete_fruit_button"),
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}
