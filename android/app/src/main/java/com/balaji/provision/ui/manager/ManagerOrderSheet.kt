package com.balaji.provision.ui.manager

import com.balaji.provision.ui.theme.BalajiDesign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.ManagerOrderAction
import com.balaji.provision.domain.model.ManagerOrderLine
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.theme.appColors

@Composable
internal fun ManagerOrderSheet(
    state: ManagerUiState,
    onDismiss: () -> Unit,
    onRetryItems: () -> Unit,
    onRemoveItem: (ManagerOrderLine) -> Unit,
    onAction: (ManagerOrderAction) -> Unit,
    onAssignRider: () -> Unit,
    onViewProof: (String) -> Unit,
    proofs: Map<String, String> = emptyMap(),
    uploadingStage: String? = null,
    openingProofStage: String? = null,
    onUploadProof: (String) -> Unit = {}
) {
    val order = state.selectedOrder ?: return
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Order #${order.orderNumber}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "${formatWhen(order.createdAt)} · ${paymentLabel(order)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OrderStatusChip(order.status)
            }

            ProofSection(
                proofs = proofs,
                uploadingStage = uploadingStage,
                openingStage = openingProofStage,
                onView = onViewProof,
                onUpload = onUploadProof
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ),
                shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        order.recipientName.ifBlank { "Customer" },
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(order.phone.ifBlank { "No phone number" })
                    Text(
                        order.addressLines.ifBlank { "Address not recorded" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    order.customerNote?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            "Note: $it",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OrderContactButtons(order, showCopy = true)
                }
            }

            Text("Items", fontWeight = FontWeight.SemiBold)
            when {
                state.isDetailLoading -> CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(8.dp)
                )
                state.detailError != null -> {
                    Text(state.detailError, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetryItems) { Text("Retry") }
                }
                state.selectedItems.isEmpty() -> Text(
                    "No items recorded.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> state.selectedItems.forEach { item ->
                    OrderItemRow(
                        item = item,
                        couponCode = order.couponCode,
                        canRemove = !item.removed &&
                            order.status in setOf("pending_review", "accepted", "preparing") &&
                            !state.isActionInProgress,
                        onRemove = { onRemoveItem(item) }
                    )
                }
            }

            Divider()
            TotalRow("Item subtotal", order.itemSubtotalPaise)
            TotalRow("Delivery fee", order.deliveryFeePaise)
            if (order.taxPaise > 0) TotalRow("Tax", order.taxPaise)
            TotalRow("Total", order.grandTotalPaise, emphasized = true)
            if (order.isCod) {
                Text(
                    if (order.paymentStatus == "paid") {
                        "Cash collected: ${formatPaise(order.codCollectedPaise ?: 0)}"
                    } else {
                        "Cash on delivery · ${formatPaise(order.grandTotalPaise)} due"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (order.canAssignRider) {
                OutlinedButton(
                    onClick = onAssignRider,
                    modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.MinTouchTarget),
                    enabled = !state.isActionInProgress
                ) {
                    Icon(
                        Icons.Default.Assignment,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Assign delivery rider")
                }
            }

            if (order.actions.isNotEmpty()) {
                Text("Update order", fontWeight = FontWeight.SemiBold)
                order.actions.forEach { action ->
                    Button(
                        onClick = { onAction(action) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.MinTouchTarget),
                        enabled = !state.isActionInProgress,
                        colors = if (action.destructive) {
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        }
                    ) {
                        if (state.isActionInProgress) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(action.label)
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderItemRow(
    item: ManagerOrderLine,
    canRemove: Boolean,
    onRemove: () -> Unit,
    couponCode: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ProductThumb(
            name = item.name,
            imageUrl = item.imagePath,
            size = 44
        )
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (item.removed) FontWeight.Normal else FontWeight.Medium
            )
            Text(
                if (item.removed) {
                    "${item.quantityLabel} · removed${item.removedReason?.let { ": $it" }.orEmpty()}"
                } else {
                    item.quantityLabel
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Explain a zero-charge line so staff never guess where it came from.
            if (item.isFreeItem) {
                Text(
                    text = "Free (via coupon: ${couponCode ?: "coupon"})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.appColors.success
                )
            }
            if (canRemove) {
                TextButton(
                    onClick = onRemove,
                    modifier = Modifier.heightIn(min = BalajiDesign.MinTouchTarget),
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
                ) {
                    Text("Remove unavailable item", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text(
            text = if (item.isFreeItem) "FREE" else formatPaise(item.lineTotalPaise),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (item.isFreeItem) FontWeight.Bold else FontWeight.Normal,
            color = if (item.isFreeItem) MaterialTheme.appColors.success
            else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun TotalRow(label: String, paise: Long, emphasized: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            formatPaise(paise),
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
internal fun ReasonDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var reason by remember { mutableStateOf("") }
    val trimmed = reason.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("A reason is required and will be saved in the audit trail.")
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(trimmed) },
                enabled = trimmed.isNotEmpty()
            ) { Text("Confirm") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
internal fun RiderPickerDialog(
    riders: List<com.balaji.provision.domain.model.RiderOption>,
    loading: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Assign delivery rider") },
        text = {
            when {
                loading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
                riders.isEmpty() -> Text(
                    "No active delivery riders. Add or activate a rider from the web dashboard."
                )
                else -> Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    riders.forEach { rider ->
                        TextButton(
                            onClick = { onSelect(rider.id) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !busy
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(rider.name, fontWeight = FontWeight.SemiBold)
                                rider.phone?.let {
                                    Text(
                                        it,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

internal data class ReasonAction(val toStatus: String, val label: String)
