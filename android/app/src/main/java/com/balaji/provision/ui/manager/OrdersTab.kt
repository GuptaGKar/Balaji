package com.balaji.provision.ui.manager

import com.balaji.provision.ui.theme.BalajiDesign
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.ManagerOrder
import com.balaji.provision.domain.model.formatPaise

@Composable
internal fun OrdersTab(
    state: ManagerUiState,
    onOpenOrder: (String) -> Unit,
    onSeeItems: (String) -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("all") }
    val filters = listOf(
        "all" to "All",
        "pending_review" to "Pending",
        "accepted" to "Accepted",
        "preparing" to "Preparing",
        "ready_for_dispatch" to "Ready",
        "out_for_delivery" to "On the way",
        "delivered" to "Delivered",
        "cancelled" to "Cancelled",
        "rejected" to "Rejected"
    )
    val visible = state.orders.filter { order ->
        val matchesFilter = filter == "all" || order.status == filter
        val term = search.trim()
        val matchesSearch = term.isEmpty() ||
            order.orderNumber.contains(term, ignoreCase = true) ||
            order.recipientName.contains(term, ignoreCase = true) ||
            order.phone.contains(term, ignoreCase = true)
        matchesFilter && matchesSearch
    }

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Search order, name or phone") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.forEach { (value, label) ->
                FilterChip(
                    selected = filter == value,
                    onClick = { filter = value },
                    label = { Text(label) }
                )
            }
        }
        if (state.error != null) {
            ErrorBanner(message = state.error)
        }
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize()) {
                Text(
                    if (state.orders.isEmpty()) "No orders yet." else "No orders match this filter.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visible, key = { it.id }) { order ->
                    ManagerOrderCard(
                        order = order,
                        onClick = { onOpenOrder(order.id) },
                        onSeeItems = { onSeeItems(order.id) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun ManagerOrderCard(
    order: ManagerOrder,
    onClick: () -> Unit,
    onSeeItems: () -> Unit
) {
    Card(onClick = onClick, shape = RoundedCornerShape(BalajiDesign.RadiusCard)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "#${order.orderNumber}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                OrderStatusChip(order.status)
            }
            Text(
                order.recipientName.ifBlank { "Customer" },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                order.phone.ifBlank { "No phone number" },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                order.addressLines.ifBlank { "Address not recorded" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatPaise(order.grandTotalPaise),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${formatWhen(order.createdAt)} · ${paymentLabel(order)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OrderContactButtons(order)
            OutlinedButton(
                onClick = onSeeItems,
                modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.MinTouchTarget)
            ) {
                Text("See items")
            }
        }
    }
}
