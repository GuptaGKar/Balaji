package com.balaji.provision.ui.manager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.ManagerOrderLine
import com.balaji.provision.domain.model.formatBaseQuantity
import com.balaji.provision.ui.components.OutlinedTextField
import com.balaji.provision.ui.components.TextButton
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign

/** What staff typed or tapped, as a quantity that can be saved; null when it cannot. */
internal fun quantityToSend(input: String, ordered: Long, step: Long): Long? =
    input.trim().toLongOrNull()?.takeIf { it in 0 until ordered && it % step == 0L }

/** Why an item is short, in words the customer can read on their order. Null is a typed reason. */
internal val SHORTAGE_REASONS = listOf("Not enough in stock", "Damaged", "Expired", null)

/**
 * "How many do we have?" for one item, then why, and whether the product is out of stock now. Only
 * fewer than ordered: selling more is the customer's choice. Packs are tapped, weights are typed. No
 * price is shown here, because the server works the bill out when it is saved.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChangeItemDialog(
    item: ManagerOrderLine,
    step: Long,
    isLastItem: Boolean,
    onDismiss: () -> Unit,
    onSave: (ItemChange) -> Unit
) {
    var input by rememberSaveable(item.id) { mutableStateOf(item.qtyBase.toString()) }
    // A free gift is given whole or not at all.
    val stride = if (item.isFreeItem) item.qtyBase else step
    val send = quantityToSend(input, item.qtyBase, stride)
    val unchanged = input.trim() == item.qtyBase.toString()
    // An index into SHORTAGE_REASONS; nothing is chosen for staff, so the reason is a real one.
    var chosen by rememberSaveable(item.id) { mutableStateOf<Int?>(null) }
    var ownReason by rememberSaveable(item.id) { mutableStateOf("") }
    var outOfStock by rememberSaveable(item.id) { mutableStateOf(false) }
    val reason = chosen?.let { SHORTAGE_REASONS[it] ?: ownReason.trim() }?.takeIf { it.isNotEmpty() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name, localize = false) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("${tr("Ordered")}: ${item.quantityLabel.replace(" x ", " ")}", localize = false)
                val typed = item.isWeighted && !item.isFreeItem
                Text(
                    if (typed) "How much can you send?" else "How many can you send?",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (typed) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { text -> input = text.filter(Char::isDigit).take(6) },
                        label = { Text("Weight in grams") },
                        isError = send == null && !unchanged,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    val now = input.toLongOrNull() ?: item.qtyBase
                    val colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            onClick = { input = (now - stride).coerceAtLeast(0).toString() },
                            enabled = now > 0,
                            colors = colors,
                            modifier = Modifier.size(BalajiDesign.MinTouchTarget)
                        ) { Icon(Icons.Default.Remove, contentDescription = tr("One less")) }
                        Text(
                            formatBaseQuantity(item.quantityType, now, item.unitLabel).replace(" x ", " "),
                            localize = false,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
                        )
                        FilledTonalIconButton(
                            onClick = { input = (now + stride).coerceAtMost(item.qtyBase).toString() },
                            enabled = now < item.qtyBase,
                            colors = colors,
                            modifier = Modifier.size(BalajiDesign.MinTouchTarget)
                        ) { Icon(Icons.Default.Add, contentDescription = tr("One more")) }
                    }
                }
                if (send != null) {
                    Text(
                        "Why?",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SHORTAGE_REASONS.forEachIndexed { index, text ->
                            FilterChip(
                                selected = chosen == index,
                                onClick = { chosen = index },
                                label = { Text(text ?: "Other reason") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier.heightIn(min = BalajiDesign.MinTouchTarget)
                            )
                        }
                    }
                    if (chosen != null && SHORTAGE_REASONS[chosen!!] == null) {
                        OutlinedTextField(
                            value = ownReason,
                            onValueChange = { ownReason = it.take(80) },
                            label = { Text("Reason, the customer sees it") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (item.productId != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(value = outOfStock, role = Role.Checkbox) { outOfStock = it }
                                .padding(vertical = 6.dp)
                        ) {
                            Checkbox(checked = outOfStock, onCheckedChange = null)
                            Column {
                                Text(
                                    "Set as out of stock",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "Customers cannot order it until you add stock.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
                val warning = send == 0L || (send == null && !unchanged)
                Text(
                    when {
                        send == 0L && isLastItem -> "This is the only item, so the whole order will be cancelled."
                        send == 0L -> "The item will be taken off the order."
                        send == null && !unchanged -> "Enter less than the ordered weight, in steps of $stride g."
                        else -> "The bill is updated when you save. Tell the customer the new total."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (send != null && reason != null) onSave(ItemChange(send, reason, outOfStock)) },
                enabled = send != null && reason != null
            ) {
                Text(
                    when {
                        send == 0L && isLastItem -> "Cancel the order"
                        send == 0L -> "Remove item"
                        else -> "Save"
                    }
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Go back") } }
    )
}
