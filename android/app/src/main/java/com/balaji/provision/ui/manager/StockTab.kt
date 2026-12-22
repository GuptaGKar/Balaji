package com.balaji.provision.ui.manager

import com.balaji.provision.ui.theme.BalajiDesign
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.OutlinedTextField
import androidx.compose.material3.Text
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.LowStockProduct
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.theme.appColors

@Composable
internal fun StockTab(
    state: ManagerUiState,
    onSearchChange: (String) -> Unit,
    onRetryProducts: () -> Unit,
    onAdjust: (LowStockProduct) -> Unit,
    onOpenLabels: () -> Unit
) {
    val filteredProducts = state.filteredStockProducts
    val filteredLowStock = state.filteredLowStock
    val imageByProductId = state.products.associate { it.id to it.imagePath }

    Column(Modifier.fillMaxSize()) {
        Card(
            shape = RoundedCornerShape(BalajiDesign.RadiusCard),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clickable(onClick = onOpenLabels)
                .semantics { contentDescription = "Open barcode labels" }
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Default.Inventory2, contentDescription = null)
                Column(Modifier.weight(1f)) {
                    Text("Barcode labels", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Print 50 × 25 mm Code 128 labels to a Bluetooth printer",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "Open",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.appColors.accentText
                )
            }
        }
        OutlinedTextField(
            value = state.stockSearchQuery,
            onValueChange = onSearchChange,
            label = { Text("Search product by name or SKU") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (state.stockSearchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear stock search")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        state.productsError?.let { message ->
            ErrorBanner(message)
            TextButton(onClick = onRetryProducts, enabled = !state.isProductsLoading) {
                Text("Retry loading products")
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.isProductsLoading) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Loading products…")
                    }
                }
            }
            if (filteredLowStock.isNotEmpty()) {
                item {
                    Text(
                        "Low stock alert",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Update stock after a physical count. Every change is recorded in the audit trail.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(filteredLowStock, key = { "low_${it.id}" }) { product ->
                    Card(shape = RoundedCornerShape(BalajiDesign.RadiusCard)) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ProductThumb(
                                name = product.name,
                                imageUrl = imageByProductId[product.id],
                                size = 56
                            )
                            Column(Modifier.weight(1f)) {
                                Text(product.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${product.sku} · ${product.quantityLabel} left (threshold ${product.threshold})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    // The low-stock RPC returns MRP on a migrated database. Until the
                                    // follow-up migration is applied, enrich the row from the already
                                    // loaded catalogue so the dialog cannot open with a blank MRP and
                                    // clear it when the manager saves a price.
                                    val catalogueProduct =
                                        state.products.firstOrNull { it.id == product.id }
                                    onAdjust(
                                        if (catalogueProduct == null) {
                                            product
                                        } else {
                                            product.copy(
                                                priceBasisQty = catalogueProduct.priceBasisQty,
                                                pricePaise = catalogueProduct.pricePaise,
                                                mrpPaise = catalogueProduct.mrpPaise
                                            )
                                        }
                                    )
                                },
                                enabled = state.adjustingProductId == null
                            ) {
                                Text("Adjust")
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "All products",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Add or remove stock for any product. Quantities are in whole packs or grams.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (filteredProducts.isEmpty() && !state.isProductsLoading && state.productsError == null) {
                item {
                    Text(
                        if (state.products.isEmpty()) "No products loaded." else "No products match this search.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(filteredProducts, key = { "prod_${it.id}" }) { product ->
                    Card(shape = RoundedCornerShape(BalajiDesign.RadiusCard)) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ProductThumb(
                                name = product.name,
                                imageUrl = product.imagePath,
                                size = 56
                            )
                            Column(Modifier.weight(1f)) {
                                Text(product.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${product.sku} · ${product.packLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Stock: ${product.toStockAdjustmentProduct().quantityLabel}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Selling: ${formatPaise(product.pricePaise)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.accentText
                                    )
                                    if (product.hasDiscount) {
                                        Text(
                                            "MRP: ${formatPaise(product.mrpPaise!!)}",
                                            style = MaterialTheme.typography.bodySmall.copy(textDecoration = TextDecoration.LineThrough),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = { onAdjust(product.toStockAdjustmentProduct()) },
                                enabled = state.adjustingProductId == null,
                                modifier = Modifier.heightIn(min = 48.dp).semantics {
                                    contentDescription = "Edit stock for ${product.name}"
                                }
                            ) {
                                Text("Edit stock")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdjustStockDialog(
    product: LowStockProduct,
    stockBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirmStock: (Long, String?) -> Unit
) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(true) }
    val delta = stockAdjustmentDelta(amount, adding, product.stockQty)
    val unit = if (product.quantityType == "weighted") "grams" else "packs"
    val newStock = delta?.let { product.stockQty + it }

    val busy = stockBusy

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Adjust ${product.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("${product.sku} · Current stock: ${product.quantityLabel}")
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }

                Text("Choose whether to add or remove stock, then enter the quantity in $unit.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = adding,
                        onClick = { adding = true },
                        enabled = !busy,
                        label = { Text("Add stock") }
                    )
                    FilterChip(
                        selected = !adding,
                        onClick = { adding = false },
                        enabled = !busy,
                        label = { Text("Remove stock") }
                    )
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Quantity in $unit") },
                    enabled = !busy,
                    isError = amount.isNotBlank() && delta == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    enabled = !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (amount.isNotBlank() && delta == null) {
                    Text(
                        "Enter a positive whole number in $unit. Removed stock cannot exceed current stock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (delta != null) {
                    Text(
                        if (newStock != null && newStock < 0) {
                            "Cannot remove more than the current stock."
                        } else {
                            "New stock: $newStock $unit"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (newStock != null && newStock < 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirmStock(delta ?: 0L, note.trim().ifBlank { null }) },
                enabled = !busy && delta != null && delta != 0L && (newStock ?: 0L) >= 0L
            ) { Text(if (stockBusy) "Saving..." else "Save Stock") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        }
    )
}
