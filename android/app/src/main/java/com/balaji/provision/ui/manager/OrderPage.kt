package com.balaji.provision.ui.manager

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.ManagerOrder
import com.balaji.provision.domain.model.ManagerOrderAction
import com.balaji.provision.domain.model.ManagerOrderLine
import com.balaji.provision.domain.model.RiderOption
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.components.TextButton
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.appColors

/** What the order page can do. */
internal class OrderPageActions(
    val step: (ManagerOrderAction) -> Unit,
    val stop: (ManagerOrderAction) -> Unit,
    val changeItem: (ManagerOrderLine) -> Unit,
    val setPacked: (ManagerOrderLine, Boolean) -> Unit,
    val retryItems: () -> Unit,
    val assignRider: () -> Unit,
    val addProof: (String) -> Unit,
    val viewProof: (String) -> Unit
)

/**
 * One order: who, what, how much. The next step is always at the bottom of the screen; rejecting
 * or cancelling is at the end of the page, where it is not pressed by accident.
 */
@Composable
internal fun OrderPage(
    order: ManagerOrder,
    state: ManagerUiState,
    proofs: Map<String, String>,
    uploadingStage: String?,
    openingStage: String?,
    actions: OrderPageActions
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${formatWhen(order.createdAt)} · ${tr(paymentLabel(order))}",
                    localize = false,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                OrderStatusChip(order.status)
            }
            StaffCard {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        order.recipientName.ifBlank { tr("Customer") },
                        localize = false,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(order.phone.ifBlank { tr("No phone number") }, localize = false)
                    Text(
                        order.addressLines.ifBlank { tr("Address not recorded") },
                        localize = false,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    order.customerNote?.takeIf { it.isNotBlank() }?.let { note ->
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            Text(
                                "${tr("Note")}: $note",
                                localize = false,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    OrderContactButtons(order, showCopy = true)
                }
            }
            OrderItems(order, state, actions)
            Totals(order)
            if (order.canAssignRider) {
                OutlinedButton(
                    onClick = actions.assignRider,
                    enabled = !state.isActionInProgress,
                    modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.MinTouchTarget)
                ) {
                    Icon(Icons.Default.TwoWheeler, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("Choose rider", modifier = Modifier.padding(start = 8.dp))
                }
            }
            ProofSection(
                proofs = proofs,
                neededStage = order.nextStep?.proofStage,
                uploadingStage = uploadingStage,
                openingStage = openingStage,
                onView = actions.viewProof,
                onUpload = actions.addProof
            )
            order.stopAction?.let { stop ->
                TextButton(
                    onClick = { actions.stop(stop) },
                    enabled = !state.isActionInProgress,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Text(stop.label, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        order.nextStep?.let { step ->
            NextStepBar(step, order, state, proofs, uploadingStage, actions)
        }
    }
}

/** The one button that moves the order on. While a photo is missing, it takes the photo. */
@Composable
private fun NextStepBar(
    step: ManagerOrderAction,
    order: ManagerOrder,
    state: ManagerUiState,
    proofs: Map<String, String>,
    uploadingStage: String?,
    actions: OrderPageActions
) {
    val photo = step.proofStage?.takeIf { it !in proofs }
    val busy = state.isActionInProgress || uploadingStage != null
    val unticked = if (step.toStatus == "ready_for_dispatch") state.itemsToPack.size - state.packedCount else 0
    var askUnticked by remember(order.id) { mutableStateOf(false) }
    if (askUnticked) {
        AlertDialog(
            onDismissRequest = { askUnticked = false },
            title = { Text("Is everything in the bag?") },
            text = { Text(if (unticked == 1) "1 item is not ticked yet." else "$unticked items are not ticked yet.") },
            confirmButton = {
                TextButton(onClick = {
                    askUnticked = false
                    actions.step(step)
                }) { Text("Yes, all packed") }
            },
            dismissButton = { TextButton(onClick = { askUnticked = false }) { Text("Go back") } }
        )
    }
    Surface(shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surface) {
        Button(
            onClick = {
                when {
                    photo != null -> actions.addProof(photo)
                    unticked > 0 -> askUnticked = true
                    else -> actions.step(step)
                }
            },
            enabled = !busy,
            shape = RoundedCornerShape(BalajiDesign.RadiusCard),
            modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = BalajiDesign.PrimaryCtaHeight)
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                if (photo != null) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                }
                Text(
                    when (photo) {
                        "dispatch" -> "Take a photo of the packed order"
                        "delivery" -> "Take a photo at delivery"
                        else -> stepLabel(step)
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@Composable
private fun OrderItems(order: ManagerOrder, state: ManagerUiState, actions: OrderPageActions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Items",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        if (order.isPacking && state.itemsToPack.isNotEmpty()) {
            val done = state.packedCount == state.itemsToPack.size
            Text(
                "${state.packedCount} of ${state.itemsToPack.size} packed",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (done) MaterialTheme.appColors.success else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    when {
        state.isDetailLoading && state.selectedItems.isEmpty() -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        state.detailError != null -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(state.detailError, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
            TextButton(onClick = actions.retryItems) { Text("Retry") }
        }
        state.selectedItems.isEmpty() -> Text("No items recorded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else -> StaffCard {
            Column {
                state.selectedItems.forEachIndexed { index, item ->
                    if (index > 0) Divider(color = MaterialTheme.colorScheme.outlineVariant)
                    ItemRow(
                        item = item,
                        packed = (item.id in state.packedItemIds).takeIf { order.isPacking && !item.removed },
                        onPacked = { actions.setPacked(item, it) },
                        onChange = { actions.changeItem(item) }
                            .takeIf { order.canChangeItems && !item.removed },
                        enabled = !state.isActionInProgress
                    )
                }
            }
        }
    }
}

/** One item. While packing ([packed] is not null) the whole row ticks it off, so no aiming is needed. */
@Composable
private fun ItemRow(
    item: ManagerOrderLine,
    packed: Boolean?,
    onPacked: (Boolean) -> Unit,
    onChange: (() -> Unit)?,
    enabled: Boolean
) {
    val tick = if (packed == null) Modifier else {
        Modifier
            .background(if (packed) MaterialTheme.appColors.success.copy(alpha = 0.10f) else Color.Transparent)
            .toggleable(value = packed, role = Role.Checkbox, onValueChange = onPacked)
    }
    Row(
        modifier = Modifier.fillMaxWidth().then(tick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (packed != null) {
            Checkbox(
                checked = packed,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.appColors.success),
                modifier = Modifier.size(28.dp)
            )
        }
        ProductThumb(name = item.name, imageUrl = item.imagePath, size = if (packed == null) 56 else 48)
        Column(Modifier.weight(1f)) {
            Text(item.name, localize = false, style = MaterialTheme.typography.titleSmall)
            Text(
                item.quantityLabel,
                localize = false,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textDecoration = if (item.removed) TextDecoration.LineThrough else null
            )
            if (item.removed) {
                Text(
                    listOfNotNull(tr("Removed"), item.removedReason?.let { tr(it) }).joinToString(": "),
                    localize = false,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                // Staff need the reason a line costs nothing.
                text = when {
                    item.removed -> "—"
                    item.isFreeItem -> tr("Free with coupon")
                    else -> formatPaise(item.lineTotalPaise)
                },
                localize = false,
                fontWeight = FontWeight.SemiBold,
                color = if (item.isFreeItem) MaterialTheme.appColors.success else MaterialTheme.colorScheme.onSurface
            )
            if (onChange != null) {
                val label = tr("Change quantity of ${item.name}")
                TextButton(
                    onClick = onChange,
                    enabled = enabled,
                    contentPadding = PaddingValues(start = 12.dp),
                    modifier = Modifier.semantics { contentDescription = label }
                ) { Text("Change") }
            }
        }
    }
}

@Composable
private fun Totals(order: ManagerOrder) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TotalRow("Items", order.itemSubtotalPaise)
        TotalRow("Delivery", order.deliveryFeePaise)
        if (order.taxPaise > 0) TotalRow("Tax", order.taxPaise)
        order.couponCode?.let {
            Row(Modifier.fillMaxWidth()) {
                Text("Coupon", modifier = Modifier.weight(1f))
                Text(it, localize = false)
            }
        }
        TotalRow("Total", order.grandTotalPaise, strong = true)
        if (order.isCod) {
            Text(
                if (order.paymentStatus == "paid") "Cash collected" else "Collect cash on delivery",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.appColors.accentText
            )
        }
    }
}

@Composable
private fun TotalRow(label: String, paise: Long, strong: Boolean = false) {
    val style = if (strong) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge
    val weight = if (strong) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = style, fontWeight = weight, modifier = Modifier.weight(1f))
        Text(formatPaise(paise), localize = false, style = style, fontWeight = weight)
    }
}

internal data class ReasonAction(val orderId: String, val toStatus: String, val label: String)

@Composable
internal fun ReasonDialog(title: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it },
                label = { Text("Reason (required)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(reason.trim()) }, enabled = reason.isNotBlank()) { Text("Confirm") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
internal fun RiderPickerDialog(
    riders: List<RiderOption>,
    loading: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose rider") },
        text = {
            when {
                loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                riders.isEmpty() -> Text("No active delivery riders. Add or activate a rider from the web dashboard.")
                else -> Column(
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    riders.forEach { rider ->
                        OutlinedButton(
                            onClick = { onSelect(rider.id) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(rider.name, localize = false, fontWeight = FontWeight.Bold)
                                rider.phone?.let { Text(it, localize = false, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
