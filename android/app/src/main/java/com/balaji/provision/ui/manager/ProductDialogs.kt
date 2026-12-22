package com.balaji.provision.ui.manager

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.LowStockProduct
import com.balaji.provision.domain.model.filterRupeesInput
import com.balaji.provision.domain.model.formatRupeesInput
import com.balaji.provision.domain.model.parseRupeesToPaise
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.OutlinedTextField
import com.balaji.provision.ui.components.TextButton
import com.balaji.provision.ui.components.formatSaving
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.appColors

@Composable
internal fun AdjustStockDialog(
    product: LowStockProduct,
    stockBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirmStock: (Long, String?) -> Unit,
    onOutOfStock: () -> Unit
) {
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(true) }
    val delta = stockAdjustmentDelta(amount, adding, product.stockQty)
    val unit = if (product.isWeighted) "grams" else "packs"
    val newStock = delta?.let { product.stockQty + it }

    val busy = stockBusy

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(product.name, localize = false) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("${tr("In stock")}: ${product.quantityLabel.replace(" x ", " ")}", localize = false)
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }

                ChoiceRow(
                    options = listOf(true to tr("Add stock"), false to tr("Remove stock")),
                    selected = adding,
                    onSelect = { if (!busy) adding = it },
                    modifier = Modifier
                )
                if (adding) {
                    Text("Tap to add now", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        quickStockAmounts(product.isWeighted).forEach { (quantity, label) ->
                            FilledTonalButton(
                                onClick = { onConfirmStock(quantity, null) },
                                enabled = !busy,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                modifier = Modifier.weight(1f).heightIn(min = BalajiDesign.MinTouchTarget)
                            ) { Text(label, localize = false, maxLines = 1, fontWeight = FontWeight.Bold) }
                        }
                    }
                    Text("Or type how much", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                } else {
                    OutlinedButton(
                        onClick = onOutOfStock,
                        enabled = !busy && product.stockQty > 0,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().heightIn(min = BalajiDesign.MinTouchTarget)
                    ) { Text("Set as out of stock") }
                    Text(
                        "Customers cannot order it until you add stock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("Or type how much to remove", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Quantity in $unit") },
                    enabled = !busy,
                    isError = amount.isNotBlank() && delta == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    enabled = !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (amount.isNotBlank() && delta == null) {
                    Text(
                        "Enter a positive whole number in $unit. Removed stock cannot exceed current stock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (delta != null) {
                    Text(
                        if (newStock != null && newStock < 0) {
                            "Cannot remove more than the current stock."
                        } else {
                            "New stock: $newStock $unit"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (newStock != null && newStock < 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirmStock(delta ?: 0L, note.trim().ifBlank { null }) },
                enabled = !busy && delta != null && delta != 0L && (newStock ?: 0L) >= 0L
            ) { Text(if (stockBusy) "Saving..." else "Save Stock") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        }
    )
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
