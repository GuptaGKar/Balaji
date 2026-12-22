package com.balaji.provision.ui.manager

import com.balaji.provision.ui.theme.BalajiDesign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import com.balaji.provision.domain.model.filterRupeesInput
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.domain.model.formatRupeesInput
import com.balaji.provision.domain.model.parseRupeesToPaise
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.components.formatSaving
import com.balaji.provision.ui.theme.appColors

@Composable
internal fun PricesTab(
    state: ManagerUiState,
    onSearchChange: (String) -> Unit,
    onRetryProducts: () -> Unit,
    onEditPrice: (com.balaji.provision.domain.model.Product) -> Unit
) {
    val filteredProducts = state.filteredPriceProducts

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.priceSearchQuery,
            onValueChange = onSearchChange,
            label = { Text("Search product by name or SKU") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (state.priceSearchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear price search")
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
            item {
                Text(
                    "Product pricing",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Update selling prices and MRPs. Prices are in Rupees for one pack or unit.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.isProductsLoading) {
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Loading products...")
                    }
                }
            }
            if (filteredProducts.isEmpty() && !state.isProductsLoading && state.productsError == null) {
                item {
                    Text(
                        if (state.products.isEmpty()) "No products loaded." else "No products match this search.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(filteredProducts, key = { "price_${it.id}" }) { product ->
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
                            OutlinedButton(
                                onClick = { onEditPrice(product) },
                                enabled = state.updatingPriceProductId == null,
                                modifier = Modifier.heightIn(min = 48.dp).semantics {
                                    contentDescription = "Edit price for ${product.name}"
                                }
                            ) {
                                Text("Edit Price")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditPriceDialog(
    product: com.balaji.provision.domain.model.Product,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Long, Long?) -> Unit
) {
    var sellingPriceText by remember { mutableStateOf(if (product.pricePaise > 0L) formatRupeesInput(product.pricePaise) else "") }
    var mrpText by remember { mutableStateOf(product.mrpPaise?.takeIf { it > 0L }?.let(::formatRupeesInput).orEmpty()) }

    val sellingPaise = parseRupeesToPaise(sellingPriceText)
    val mrpPaise = if (mrpText.isBlank()) null else parseRupeesToPaise(mrpText)
    val validSelling = sellingPaise != null && sellingPaise > 0L
    val validMrp = mrpText.isBlank() || mrpPaise != null
    val priceUnit = product.priceUnitLabel

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Price: ${product.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "${product.sku} · ${product.packLabel}\n" +
                        "Enter the new selling price and optional printed MRP in Rupees (₹) for one $priceUnit."
                )
                OutlinedTextField(
                    value = sellingPriceText,
                    onValueChange = { sellingPriceText = filterRupeesInput(it) },
                    label = { Text("Selling Price (₹ per $priceUnit) *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = mrpText,
                    onValueChange = { mrpText = filterRupeesInput(it) },
                    label = { Text("MRP (₹ per $priceUnit) (Optional)") },
                    singleLine = true,
                    placeholder = { Text("e.g. 100") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                when {
                    sellingPaise == 0L -> Text(
                        "A selling price of ₹0 would make this product free. Enter an amount greater than zero.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    mrpPaise != null && sellingPaise != null && mrpPaise > sellingPaise -> {
                        val saving = formatSaving(mrpPaise - sellingPaise)
                        Text(
                            "MRP is higher than selling price. Customer app will show $saving with the MRP struck through.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.appColors.accentText
                        )
                    }
                    mrpPaise != null && sellingPaise != null && mrpPaise <= sellingPaise -> Text(
                        "MRP is not above the selling price, so the customer app will not show a discount.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { sellingPaise?.let { onConfirm(it, mrpPaise) } },
                enabled = !busy && validSelling && validMrp
            ) { Text(if (busy) "Saving..." else "Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
