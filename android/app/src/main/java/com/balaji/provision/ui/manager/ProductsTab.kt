package com.balaji.provision.ui.manager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.LowStockProduct
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.domain.model.formatPrice
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.components.navPillReserve
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign

/** Every product once, with its stock and its price each one tap away. */
@Composable
internal fun ProductsTab(
    state: ManagerUiState,
    lowOnly: Boolean,
    onLowOnly: (Boolean) -> Unit,
    onSearch: (String) -> Unit,
    onRetry: () -> Unit,
    onStock: (LowStockProduct) -> Unit,
    onPrice: (Product) -> Unit
) {
    val shown = state.products(lowOnly)
    val low = state.lowStock.map { it.id }.toSet()
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.productSearch,
            onValueChange = onSearch,
            placeholder = { Text("Product name or SKU") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(BalajiDesign.RadiusCard),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)
        )
        ChoiceRow(
            options = listOf(
                false to "${tr("All")} (${state.products.size})",
                true to "${tr("Low stock")} (${state.lowStock.size})"
            ),
            selected = lowOnly,
            onSelect = onLowOnly
        )
        if (state.products.isNotEmpty()) state.productsError?.let { ErrorBanner(it) }
        when {
            state.products.isEmpty() && state.isProductsLoading ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            state.products.isEmpty() && state.productsError != null ->
                ManagerErrorState(message = state.productsError, onRetry = onRetry)
            shown.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No products found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = navPillReserve() + 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(shown, key = { it.id }) { product ->
                    ProductRow(
                        product = product,
                        low = product.id in low,
                        busy = state.adjustingProductId != null || state.updatingPriceProductId != null,
                        onStock = { onStock(product.toStockAdjustmentProduct()) },
                        onPrice = { onPrice(product) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductRow(product: Product, low: Boolean, busy: Boolean, onStock: () -> Unit, onPrice: () -> Unit) {
    val stock = product.toStockAdjustmentProduct().quantityLabel.replace(" x ", " ")
    // Staff set the price for the full basis, so that is what they are shown, whatever small
    // weight customers see.
    val price = formatPrice(product.pricePaise, product.priceBasisQty, product.quantityType)
    val stockLabel = "${tr("Change stock of")} ${product.name}"
    val priceLabel = "${tr("Change price of")} ${product.name}"
    StaffCard {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ProductThumb(name = product.name, imageUrl = product.imagePath, size = 56)
                Column(Modifier.weight(1f)) {
                    Text(product.name, localize = false, style = MaterialTheme.typography.titleSmall)
                    Text(
                        when {
                            product.stockQty <= 0 -> tr("Out of stock")
                            low -> "${tr("Only")} $stock ${tr("left")}"
                            else -> "${tr("In stock")}: $stock"
                        },
                        localize = false,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (low) FontWeight.Bold else FontWeight.Normal,
                        color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(price, localize = false, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    product.mrpPaise?.takeIf { it > product.pricePaise }?.let {
                        Text(
                            "MRP ${formatPaise(it)}",
                            localize = false,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onStock,
                    enabled = !busy,
                    modifier = Modifier.weight(1f).heightIn(min = BalajiDesign.MinTouchTarget)
                        .semantics { contentDescription = stockLabel }
                ) { Text("Change stock") }
                OutlinedButton(
                    onClick = onPrice,
                    enabled = !busy,
                    modifier = Modifier.weight(1f).heightIn(min = BalajiDesign.MinTouchTarget)
                        .semantics { contentDescription = priceLabel }
                ) { Text("Change price") }
            }
        }
    }
}
