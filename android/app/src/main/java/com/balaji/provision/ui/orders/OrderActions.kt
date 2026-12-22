package com.balaji.provision.ui.orders

import com.balaji.provision.ui.theme.BalajiDesign
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedTextField
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.balaji.provision.ui.i18n.LocalizedText as Text

/** The one main button an order offers its customer. [label] is an English key for `tr()`. */
enum class OrderAction(val label: String) {
    MODIFY("Modify order"),
    TRACK("Track order"),
    DETAILS("View Details")
}

/**
 * Order status to main button, for every screen.
 *
 * It only decides what is offered. The server decides what is allowed: `modify_order_items` and
 * `cancel_my_order` re-check the status under a lock, so a button drawn from an old copy of the
 * order can be refused but can never change an accepted one. An unknown status is trackable, never
 * modifiable.
 */
fun orderActionFor(status: String): OrderAction = when {
    status.trim().equals("pending_review", ignoreCase = true) -> OrderAction.MODIFY
    isLiveOrder(status) -> OrderAction.TRACK
    else -> OrderAction.DETAILS
}

/** Confirmation shown before any cancellation, from the order card and the modify screen. */
@Composable
fun CancelOrderDialog(
    orderNumber: String,
    isCancelling: Boolean,
    onConfirm: (reason: String) -> Unit,
    onDismiss: () -> Unit
) {
    var reason by rememberSaveable(orderNumber) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!isCancelling) onDismiss() },
        title = { Text("Cancel order #$orderNumber?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("This cannot be undone. The store will see the cancellation immediately.")
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard)
                )
            }
        },
        confirmButton = {
            TextButton(enabled = !isCancelling, onClick = { onConfirm(reason) }) {
                Text(
                    if (isCancelling) "Cancelling..." else "Cancel order",
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !isCancelling, onClick = onDismiss) { Text("Keep order") }
        }
    )
}
