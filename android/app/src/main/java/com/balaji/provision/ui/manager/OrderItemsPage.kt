package com.balaji.provision.ui.manager

import com.balaji.provision.ui.theme.BalajiDesign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.ui.components.LoadingState
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.theme.appColors

/**
 * Full-screen item list for one order, opened from "See items" on an order card.
 * Shows each product with its catalogue image, quantity and line total.
 */
@Composable
internal fun OrderItemsPage(
    state: ManagerUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val order = state.itemsPageOrder
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "Back to orders",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (order != null) "#${order.orderNumber} · Items" else "Items",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    order?.recipientName?.takeIf { it.isNotBlank() } ?: "Order items",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (order != null) {
                Text(
                    formatPaise(order.grandTotalPaise),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.width(16.dp))
            }
        }
        Divider()
        when {
            state.isItemsPageLoading -> LoadingState(message = "Loading items...")
            state.itemsPageError != null -> Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    state.itemsPageError!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
                TextButton(onClick = onRetry) { Text("Retry") }
            }
            state.itemsPageItems.isEmpty() -> Text(
                "No items recorded.",
                modifier = Modifier.padding(24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(state.itemsPageItems, key = { it.id }) { item ->
                    Card(shape = RoundedCornerShape(BalajiDesign.RadiusCard)) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ProductThumb(
                                name = item.name,
                                imageUrl = item.imagePath,
                                size = 64
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    if (item.removed) {
                                        "${item.quantityLabel} · removed" +
                                            (item.removedReason?.let { " ($it)" } ?: "")
                                    } else {
                                        item.quantityLabel
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                // Staff need the reason a line costs nothing.
                                if (item.isFreeItem) {
                                    Text(
                                        text = "Free (via coupon: ${order?.couponCode ?: "coupon"})",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.appColors.success
                                    )
                                }
                            }
                            Text(
                                when {
                                    item.removed -> "Removed"
                                    item.isFreeItem -> "FREE"
                                    else -> formatPaise(item.lineTotalPaise)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (item.removed) FontWeight.Normal else FontWeight.Bold,
                                color = if (item.isFreeItem) MaterialTheme.appColors.success
                                else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
