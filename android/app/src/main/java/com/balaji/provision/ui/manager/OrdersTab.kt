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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.ManagerOrder
import com.balaji.provision.domain.model.ManagerOrderAction
import com.balaji.provision.domain.model.OrderGroup
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.ui.components.dial
import com.balaji.provision.ui.components.isMapPin
import com.balaji.provision.ui.components.navPillReserve
import com.balaji.provision.ui.components.openDirections
import com.balaji.provision.ui.components.telUri
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign

@Composable
internal fun OrdersTab(
    state: ManagerUiState,
    group: OrderGroup,
    onGroup: (OrderGroup) -> Unit,
    onOpenOrder: (String) -> Unit,
    onStep: (ManagerOrder, ManagerOrderAction) -> Unit
) {
    var search by rememberSaveable { mutableStateOf("") }
    val term = search.trim()
    // A search looks everywhere: whoever types a phone number does not know the order's group.
    val visible = state.orders.filter { order ->
        if (term.isEmpty()) {
            order.group == group
        } else {
            order.orderNumber.contains(term, ignoreCase = true) ||
                order.recipientName.contains(term, ignoreCase = true) ||
                order.phone.contains(term, ignoreCase = true)
        }
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Order number, name or phone") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(BalajiDesign.RadiusCard),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)
        )
        ChoiceRow(
            options = OrderGroup.entries.map { it to "${tr(it.label)} (${state.orders.count { order -> order.group == it }})" },
            selected = group.takeIf { term.isEmpty() },
            onSelect = {
                search = ""
                onGroup(it)
            }
        )
        state.error?.let { ErrorBanner(it) }
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (term.isEmpty()) "No orders here." else "No orders match this search.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = navPillReserve() + 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(visible, key = { it.id }) { order ->
                    StaffOrderCard(order, state, onOpen = { onOpenOrder(order.id) }, onStep = { onStep(order, it) })
                }
            }
        }
    }
}

private val OrderGroup.label: String
    get() = when (this) {
        OrderGroup.New -> "New"
        OrderGroup.InProgress -> "In progress"
        OrderGroup.Done -> "Done"
    }

/**
 * One order with its next step on it, so most orders are moved on without opening them. Packing and
 * a step that needs a photo open the order, where the items are ticked and the photo is taken.
 */
@Composable
internal fun StaffOrderCard(
    order: ManagerOrder,
    state: ManagerUiState,
    onOpen: () -> Unit,
    onStep: (ManagerOrderAction) -> Unit
) {
    val context = LocalContext.current
    val contactColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    )
    StaffCard(onClick = onOpen) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    order.recipientName.ifBlank { tr("Customer") },
                    localize = false,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                OrderStatusChip(order.status)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "#${order.orderNumber}",
                    localize = false,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${formatPaise(order.grandTotalPaise)} · ${tr(paymentLabel(order))}",
                    localize = false,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                "${formatWhen(order.createdAt)} · ${order.addressLines.ifBlank { tr("Address not recorded") }}",
                localize = false,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val step = order.nextStep
                if (step != null) {
                    val packing = step.toStatus == "ready_for_dispatch"
                    Button(
                        onClick = { if (step.proofStage == null && !packing) onStep(step) else onOpen() },
                        enabled = !state.isActionInProgress,
                        modifier = Modifier.weight(1f).heightIn(min = BalajiDesign.MinTouchTarget),
                        shape = RoundedCornerShape(BalajiDesign.RadiusControl)
                    ) {
                        if (state.busyOrderId == order.id) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text(if (packing) "Pack items" else stepLabel(step))
                        }
                    }
                } else {
                    Box(Modifier.weight(1f))
                }
                FilledTonalIconButton(
                    colors = contactColors,
                    onClick = { dial(context, order.phone) },
                    enabled = telUri(order.phone) != null,
                    modifier = Modifier.size(BalajiDesign.MinTouchTarget)
                ) { Icon(Icons.Default.Phone, contentDescription = tr("Call customer")) }
                FilledTonalIconButton(
                    colors = contactColors,
                    onClick = { openDirections(context, order.lat, order.lng, order.orderNumber) },
                    enabled = isMapPin(order.lat, order.lng),
                    modifier = Modifier.size(BalajiDesign.MinTouchTarget)
                ) { Icon(Icons.Default.Map, contentDescription = tr("Open map")) }
            }
        }
    }
}

/** The next step in plain words. */
internal fun stepLabel(step: ManagerOrderAction): String = when (step.toStatus) {
    "accepted" -> "Accept"
    "preparing" -> "Start preparing"
    "ready_for_dispatch" -> "Packed and ready"
    "out_for_delivery" -> "Send with rider"
    "delivered" -> "Delivered"
    else -> step.label
}
