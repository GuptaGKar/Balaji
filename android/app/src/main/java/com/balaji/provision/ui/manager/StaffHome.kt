package com.balaji.provision.ui.manager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.ShoppingBasket
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.ManagerOrder
import com.balaji.provision.domain.model.ManagerOrderAction
import com.balaji.provision.domain.model.OrderGroup
import com.balaji.provision.ui.components.navPillReserve
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.appColors

/** What needs doing now: is the shop open, which orders wait, and what is running out. */
@Composable
internal fun StaffHome(
    state: ManagerUiState,
    onStoreOpen: (Boolean) -> Unit,
    onShowOrders: (OrderGroup) -> Unit,
    onShowLowStock: () -> Unit,
    onOpenOrder: (String) -> Unit,
    onAnnounce: () -> Unit,
    onStep: (ManagerOrder, ManagerOrderAction) -> Unit
) {
    val waiting = state.count("pending_review")
    val packing = state.count("accepted", "preparing")
    val ready = state.count("ready_for_dispatch")
    val onTheWay = state.count("out_for_delivery")
    val newOrders = state.orders.filter { it.group == OrderGroup.New }.take(5)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = navPillReserve() + 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "store") { StoreSwitch(state, onStoreOpen) }
        state.error?.let { item(key = "error") { ErrorBanner(it) } }
        item(key = "announce") { AnnounceRow(onAnnounce) }
        item(key = "todo") {
            Text(
                "To do now",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp).semantics { heading() }
            )
        }
        if (waiting + packing + ready + onTheWay + state.lowStock.size == 0) {
            item(key = "none") {
                StaffCard {
                    Text(
                        "All done for now. New orders will show here.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (waiting > 0) item(key = "waiting") {
            TodoRow(Icons.Default.NotificationsActive, waiting, if (waiting == 1) "new order" else "new orders", "Accept or reject", urgent = true) {
                onShowOrders(OrderGroup.New)
            }
        }
        if (packing > 0) item(key = "packing") {
            TodoRow(Icons.Default.ShoppingBasket, packing, "to pack", "Accepted or being prepared") {
                onShowOrders(OrderGroup.InProgress)
            }
        }
        if (ready > 0) item(key = "ready") {
            TodoRow(Icons.Default.LocalShipping, ready, "ready to send", "Take a photo and choose a rider") {
                onShowOrders(OrderGroup.InProgress)
            }
        }
        if (onTheWay > 0) item(key = "way") {
            TodoRow(Icons.Default.LocalShipping, onTheWay, "on the way", "With a rider now") {
                onShowOrders(OrderGroup.InProgress)
            }
        }
        if (state.lowStock.isNotEmpty()) item(key = "low") {
            TodoRow(Icons.Default.Inventory2, state.lowStock.size, "running low", "Check and update stock") { onShowLowStock() }
        }
        if (newOrders.isNotEmpty()) {
            item(key = "new_title") {
                Text(
                    "New orders",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 8.dp).semantics { heading() }
                )
            }
            items(newOrders, key = { it.id }) { order ->
                StaffOrderCard(order, state, onOpen = { onOpenOrder(order.id) }, onStep = { onStep(order, it) })
            }
        }
    }
}

@Composable
private fun StoreSwitch(state: ManagerUiState, onStoreOpen: (Boolean) -> Unit) {
    val title = tr(if (state.storeOpen) "Store is open" else "Store is closed")
    StaffCard {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    localize = false,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (state.storeOpen) MaterialTheme.appColors.success else MaterialTheme.colorScheme.error
                )
                Text(
                    if (state.storeOpen) "Customers can order" else "Customers cannot order now",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.storeHoursLabel?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Switch(
                checked = state.storeOpen,
                enabled = !state.isStoreToggleInProgress,
                onCheckedChange = onStoreOpen,
                modifier = Modifier.semantics { contentDescription = title }
            )
        }
    }
}

@Composable
private fun TodoRow(
    icon: ImageVector,
    count: Int,
    what: String,
    detail: String,
    urgent: Boolean = false,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    StaffCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (urgent) scheme.primary else scheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = if (urgent) scheme.onPrimary else scheme.onPrimaryContainer)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("$count ${tr(what)}", localize = false, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = scheme.onSurfaceVariant)
        }
    }
}
