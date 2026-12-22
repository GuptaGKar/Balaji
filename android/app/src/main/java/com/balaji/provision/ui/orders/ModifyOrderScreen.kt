package com.balaji.provision.ui.orders

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.TextButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.ui.components.AnimatedAddQuantityControl
import com.balaji.provision.ui.components.EmptyState
import com.balaji.provision.ui.components.ErrorState
import com.balaji.provision.ui.components.LoadingState
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.components.StoreTopBar
import com.balaji.provision.ui.components.WeightedQuantityDialog
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.i18n.LocalAppStrings
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.balaji.provision.ui.i18n.LocalizedText as Text

/**
 * Change the items of an order the store has not accepted yet.
 *
 * Only the items: progress lives on [OrderTrackingScreen]. Quantities are checked here just to keep
 * the buttons sensible; `modify_order_items` re-checks the order's status and re-prices everything.
 */
@Composable
fun ModifyOrderScreen(
    orderId: String,
    onBack: () -> Unit,
    onTrackOrder: () -> Unit,
    viewModel: OrdersViewModel = hiltViewModel()
) {
    val orders by viewModel.orders.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()
    val isCancelling by viewModel.isCancelling.collectAsState()
    val editState by viewModel.editState.collectAsState()
    val editFeedback by viewModel.editFeedback.collectAsState()
    val order = remember(orders, orderId) { orders.firstOrNull { it.id == orderId } }
    val editing = editState?.takeIf { it.orderId == orderId }
    val editable = order != null && orderActionFor(order.status) == OrderAction.MODIFY

    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var showAddItems by remember { mutableStateOf(false) }
    // Loose item whose weight is being picked; set straight after adding one too.
    var weighingProductId by remember { mutableStateOf<String?>(null) }
    var confirmCancel by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    // Set once the change or the cancellation has gone through, so the closing screen neither
    // reopens the editor nor flashes the "already accepted" panel.
    var finished by remember { mutableStateOf(false) }

    fun finish(message: String) {
        finished = true
        // A toast, because it has to outlive this screen.
        Toast.makeText(context, strings.text(message), Toast.LENGTH_LONG).show()
        onBack()
    }

    // The store can accept the order while it is being edited, so keep asking.
    LaunchedEffect(Unit) {
        while (true) {
            viewModel.fetchOrders()
            delay(30_000)
        }
    }

    LaunchedEffect(orderId, editable, finished) {
        if (finished) return@LaunchedEffect
        if (editable) {
            if (viewModel.editState.value?.orderId != orderId) order?.let(viewModel::startEditing)
        } else if (order != null) {
            viewModel.cancelEditing()
            showAddItems = false
            confirmCancel = false
        }
    }

    LaunchedEffect(editFeedback) {
        editFeedback?.takeIf { it.isNotBlank() }?.let { message ->
            viewModel.consumeEditFeedback()
            finish(message)
        }
    }

    val leave = {
        if (editable && editing?.hasChanges == true && !finished) confirmDiscard = true else onBack()
    }
    BackHandler(onBack = leave)

    Column(modifier = Modifier.fillMaxSize()) {
        StoreTopBar(
            title = OrderAction.MODIFY.label,
            subtitle = order?.let { "Order #${it.publicOrderNumber}" },
            onBack = leave
        )
        when {
            finished -> Unit
            order == null && error != null -> ErrorState(
                message = error.orEmpty(),
                onAction = { viewModel.fetchOrders() }
            )
            order == null && isLoading -> LoadingState(message = "Loading your order…")
            order == null -> EmptyState(
                icon = Icons.Default.ReceiptLong,
                title = "Order not found",
                message = "We could not find this order. Pull the latest list and try again.",
                actionLabel = "Refresh",
                onAction = { viewModel.fetchOrders() }
            )
            !editable -> EmptyState(
                icon = Icons.Default.LocalShipping,
                title = "This order can no longer be changed",
                message = "The store has already started on it. You can still follow its progress.",
                actionLabel = OrderAction.TRACK.label,
                onAction = onTrackOrder
            )
            editing != null -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(BalajiDesign.ScreenPadding)
                ) {
                    EditItemsCard(
                        order = order,
                        state = editing,
                        onDecrement = viewModel::decrementEditItem,
                        onIncrement = viewModel::incrementEditItem,
                        onRemove = viewModel::removeEditItem,
                        onChangeWeight = { weighingProductId = it },
                        onAddItems = {
                            showAddItems = true
                            viewModel.loadEditCatalogue()
                        },
                        onRetry = { viewModel.startEditing(order) }
                    )
                }
                ModifyOrderActions(
                    state = editing,
                    onSave = viewModel::saveOrderEdit,
                    onCancelOrder = { confirmCancel = true }
                )
            }
            else -> LoadingState(message = "Loading item details…")
        }
    }

    if (showAddItems && editing != null) {
        AddItemsDialog(
            state = editing,
            onDismiss = { showAddItems = false },
            onRetry = { viewModel.loadEditCatalogue() },
            searchProductIds = viewModel::searchProductIds,
            onAdd = { productId ->
                viewModel.addEditItem(productId)
                showAddItems = false
                // A loose item starts at its minimum weight; ask for the weight they want.
                if (viewModel.editState.value?.products?.get(productId)?.isWeighted == true) {
                    weighingProductId = productId
                }
            }
        )
    }

    val weighing = weighingProductId?.let { id -> editing?.products?.get(id)?.let { id to it } }
    if (weighing != null && editing != null) {
        val (productId, product) = weighing
        WeightedQuantityDialog(
            product = product.asWeightPickerProduct(editing.originalQuantities[productId] ?: 0L),
            currentQtyBaseGrams = editing.quantities[productId] ?: product.minValidQty,
            onDismiss = { weighingProductId = null },
            onConfirmQtyGrams = { grams ->
                if (!viewModel.setEditItemQuantity(productId, grams)) {
                    Toast.makeText(
                        context,
                        strings.text("That weight is not available for this item."),
                        Toast.LENGTH_LONG
                    ).show()
                }
                weighingProductId = null
            }
        )
    }

    if (confirmCancel && order != null) {
        CancelOrderDialog(
            orderNumber = order.publicOrderNumber,
            isCancelling = isCancelling,
            onDismiss = { confirmCancel = false },
            onConfirm = { reason ->
                scope.launch {
                    when (val result = viewModel.cancelOrder(order.id, reason)) {
                        is CancelOrderResult.Success -> finish("Order cancelled")
                        is CancelOrderResult.Failure -> {
                            confirmCancel = false
                            Toast.makeText(
                                context,
                                strings.text(result.message),
                                Toast.LENGTH_LONG
                            ).show()
                            viewModel.fetchOrders()
                        }
                    }
                }
            }
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your order stays as it was.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDiscard = false
                        onBack()
                    }
                ) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") }
            }
        )
    }
}

/** Save first and full width; cancelling the whole order is a quiet line under it. */
@Composable
private fun ModifyOrderActions(
    state: OrderEditState,
    onSave: () -> Unit,
    onCancelOrder: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BalajiDesign.ScreenPadding, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (state.error != null) {
            Text(
                state.error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Button(
            onClick = onSave,
            enabled = state.canSave && state.hasChanges,
            modifier = Modifier
                .fillMaxWidth()
                .height(BalajiDesign.MinTouchTarget),
            shape = RoundedCornerShape(BalajiDesign.RadiusPill)
        ) {
            if (state.isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text("Save changes")
            }
        }
        TextButton(
            onClick = onCancelOrder,
            enabled = !state.isSaving,
            modifier = Modifier.height(BalajiDesign.MinTouchTarget)
        ) {
            Text(
                "Cancel order",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun EditItemsCard(
    order: OrderView,
    state: OrderEditState,
    onDecrement: (String) -> Unit,
    onIncrement: (String) -> Unit,
    onRemove: (String) -> Unit,
    onChangeWeight: (String) -> Unit,
    onAddItems: () -> Unit,
    onRetry: () -> Unit
) {
    val images = remember(order.items) { order.items.associate { it.productId to it.imagePath } }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                fill = MaterialTheme.colorScheme.surface
            ),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Edit items",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = onAddItems,
                    enabled = !state.isSaving && !state.isLoadingProducts &&
                        state.productsError == null,
                    contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Add items", style = MaterialTheme.typography.titleSmall)
                }
            }
            Note("You can change items until the store accepts this order. Prices and totals are recalculated by the store when you save.")

            when {
                state.isLoadingProducts -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Note("Loading item details…")
                }
                state.productsError != null -> {
                    Note(state.productsError, isError = true)
                    TextButton(onClick = onRetry) { Text("Retry") }
                }
                else -> {
                    state.quantities.forEach { (productId, qty) ->
                        val product = state.products[productId] ?: return@forEach
                        key(productId) {
                            Divider(color = MaterialTheme.colorScheme.outlineVariant)
                            EditItemRow(
                                product = product,
                                imagePath = images[productId],
                                qty = qty,
                                cap = maxEditableQty(
                                    product,
                                    state.originalQuantities[productId] ?: 0L
                                ),
                                canDecrease = state.canDecrement(productId) && !state.isSaving,
                                canIncrease = state.canIncrement(productId) && !state.isSaving,
                                canRemove = !state.isSaving,
                                onDecrement = { onDecrement(productId) },
                                onIncrement = { onIncrement(productId) },
                                onRemove = { onRemove(productId) },
                                onChangeWeight = { onChangeWeight(productId) }
                            )
                        }
                    }
                    if (state.quantities.isEmpty()) {
                        Note(
                            "Your order needs at least one item. Add an item to continue.",
                            isError = true
                        )
                    }
                    if (state.freeItems.isNotEmpty()) {
                        Divider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            "Free item on this order",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        state.freeItems.forEach { item -> Note("${item.name} · ${item.qtyLabel()}") }
                        Note("Kept while your coupon still applies.")
                    }
                    if (state.unavailableItems.isNotEmpty()) {
                        Divider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            "Unavailable items (will be removed)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        state.unavailableItems.forEach { item ->
                            Note("${item.name} · ${item.qtyLabel()}")
                        }
                    }
                    if (!order.couponCode.isNullOrBlank()) {
                        Note("Coupon ${order.couponCode} is kept if your updated items still qualify.")
                    }
                }
            }
        }
    }
}

/** Name and price on top, quantity underneath: one line does not fit both on a 360 dp phone. */
@Composable
private fun EditItemRow(
    product: EditableProduct,
    imagePath: String?,
    qty: Long,
    cap: Long,
    canDecrease: Boolean,
    canIncrease: Boolean,
    canRemove: Boolean,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    onRemove: () -> Unit,
    onChangeWeight: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProductThumb(name = product.name, imageUrl = imagePath, size = 44)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    product.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Note(product.priceLabel)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onRemove, enabled = canRemove) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = tr("Remove ${product.name}"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            if (product.isWeighted) {
                // Loose items are bought by weight, so pick a weight instead of stepping
                // through small gram increments.
                OutlinedButton(
                    onClick = onChangeWeight,
                    enabled = canRemove,
                    modifier = Modifier.height(BalajiDesign.MinTouchTarget),
                    shape = RoundedCornerShape(BalajiDesign.RadiusPill)
                ) {
                    Icon(Icons.Default.Scale, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${tr("Change weight")} · ${product.displayQty(qty)}",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            } else {
                AnimatedAddQuantityControl(
                    quantityBase = qty,
                    stepQty = product.step,
                    valueLabel = null,
                    onAdd = onIncrement,
                    onIncrement = onIncrement,
                    onDecrement = onDecrement,
                    canDecrease = canDecrease,
                    canIncrease = canIncrease,
                    productName = product.name
                )
            }
        }
        when {
            !product.active || !product.available ->
                Note("This item is no longer available. Remove it to continue.", isError = true)
            product.stockQty <= 0 ->
                Note("No extra stock available — you can keep or lower this quantity.")
            qty >= cap -> Note("Maximum available quantity reached.")
        }
    }
}

@Composable
private fun Note(text: String, isError: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    )
}

/**
 * The weight picker works on catalogue products. Its upper limit is what this order may hold:
 * free shelf stock plus what the order already reserved, capped by the product's own maximum.
 */
internal fun EditableProduct.asWeightPickerProduct(originalQty: Long): Product {
    val limit = maxEditableQty(this, originalQty)
    return Product(
        id = id,
        sku = "",
        name = name,
        description = null,
        categoryId = "",
        imagePath = null,
        quantityType = QuantityType.WEIGHTED,
        pricePaise = pricePaise,
        priceBasisQty = priceBasisQty,
        unitLabel = unitLabel,
        packSizeLabel = packSizeLabel,
        stepQty = step,
        minQty = minValidQty,
        maxQty = limit,
        stockQty = limit,
        lowStockThreshold = 0,
        active = active,
        available = available
    )
}
