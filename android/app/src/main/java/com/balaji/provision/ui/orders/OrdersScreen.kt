package com.balaji.provision.ui.orders

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.PendingActions
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.components.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.LocalAppStrings
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.components.TextButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.domain.model.formatRupees
import com.balaji.provision.domain.model.formatWeightGrams
import com.balaji.provision.ui.components.EmptyState
import com.balaji.provision.ui.components.ErrorState
import com.balaji.provision.ui.components.LoadingState
import com.balaji.provision.ui.components.MoneyText
import com.balaji.provision.ui.components.navPillReserve
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.components.StatusPill
import com.balaji.provision.ui.components.StoreTopBar
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.profile.ReferralInvite
import com.balaji.provision.ui.rewards.RewardsViewModel
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.appColors
import kotlinx.coroutines.launch

@Composable
fun OrdersScreen(
    onNavigateToSignIn: () -> Unit = {},
    onOpenOrder: (orderId: String) -> Unit = {},
    onModifyOrder: (orderId: String) -> Unit = {},
    viewModel: OrdersViewModel = hiltViewModel(),
    rewardsViewModel: RewardsViewModel = hiltViewModel()
) {
    val orders by viewModel.orders.collectAsState()
    val rewards by rewardsViewModel.state.collectAsState()
    // The newest order has arrived: the moment to mention Refer & earn, right under it.
    val justDeliveredId = orders.firstOrNull()?.takeIf { it.status == "delivered" }?.id
    LaunchedEffect(justDeliveredId) {
        if (justDeliveredId != null) rewardsViewModel.loadReferral()
    }
    val isLoading by viewModel.isLoading.collectAsState()
    val isCancelling by viewModel.isCancelling.collectAsState()
    val error by viewModel.error.collectAsState()
    val refreshError by viewModel.refreshError.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var cancelTarget by remember { mutableStateOf<OrderView?>(null) }
    val strings = LocalAppStrings.current
    var selectedTab by rememberSaveable { mutableStateOf(OrdersTab.ALL) }
    val ordersByTab = remember(orders) {
        OrdersTab.entries.associateWith { tab -> ordersFor(tab, orders) }
    }

    // Reviews are submitted from the previous-orders list; one review per delivered order.
    val requestsViewModel: com.balaji.provision.ui.requests.ProductRequestsViewModel = hiltViewModel()
    var reviewTarget by remember { mutableStateOf<OrderView?>(null) }
    var reviewRating by remember { mutableStateOf(5) }
    var reviewComment by remember { mutableStateOf("") }
    var reviewSaving by remember { mutableStateOf(false) }

    LaunchedEffect(refreshError) {
        refreshError?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.consumeRefreshError()
        }
    }

    // Coming back to this screen (from the tracking screen, or via the Orders tab) re-fetches
    // the list, so the buttons and status chips reflect the store's current status instead of
    // the copy fetched when the screen was first opened. The first composition is skipped
    // because the ViewModel's own init already fetched; the flag rides the back-stack entry's
    // saved state, so returning from tracking (which does not recreate the entry) still
    // triggers the refresh. Errors go through the existing refresh banner/snackbar.
    var ordersRefreshedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (ordersRefreshedOnce) viewModel.fetchOrders() else ordersRefreshedOnce = true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            StoreTopBar(
                title = "Orders",
                // The counts live on the filter below, so the subtitle only fills in while there
                // is nothing to filter.
                subtitle = if (orders.isEmpty()) "Your order history" else null,
                leadingIcon = Icons.Default.ReceiptLong,
                trailing = {
                    IconButton(onClick = { viewModel.fetchOrders() }) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = tr("Refresh orders"),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                below = {
                    if (orders.isNotEmpty()) {
                        OrdersFilterTabs(
                            selected = selectedTab,
                            countOf = { tab -> ordersByTab.getValue(tab).size },
                            onSelect = { selectedTab = it }
                        )
                    }
                }
            )

            when {
                isLoading && orders.isEmpty() -> LoadingState(message = "Loading your orders...")

                error != null && orders.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (error?.contains("Sign in", ignoreCase = true) == true ||
                        error?.contains("session expired", ignoreCase = true) == true
                    ) {
                        ErrorState(
                            message = error.orEmpty(),
                            actionLabel = "Sign in",
                            onAction = onNavigateToSignIn
                        )
                    } else {
                        ErrorState(
                            message = error.orEmpty(),
                            onAction = { viewModel.fetchOrders() }
                        )
                    }
                }

                orders.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = Icons.Default.ReceiptLong,
                        title = "No orders yet",
                        message = "Your placed orders will appear here with live status updates."
                    )
                }

                else -> {
                    val visibleOrders = ordersByTab.getValue(selectedTab)
                    if (visibleOrders.isEmpty()) {
                        if (selectedTab == OrdersTab.CURRENT) {
                            EmptyOrdersSubState(
                                icon = Icons.Default.LocalShipping,
                                title = "No active orders",
                                message = "You don't have any in-progress orders right now."
                            )
                        } else {
                            EmptyOrdersSubState(
                                icon = Icons.Default.ReceiptLong,
                                title = "No previous orders",
                                message = "Your completed and cancelled orders will be saved here."
                            )
                        }
                    } else {
                        // Keyed by tab: each filter opens at its newest order instead of
                        // inheriting the scroll position of the one before.
                        key(selectedTab) {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                // The floating navigation pill is drawn over this list, so the
                                // list has to be scrollable past it or the last order would be
                                // unreachable.
                                contentPadding = PaddingValues(
                                    start = BalajiDesign.ScreenPadding,
                                    end = BalajiDesign.ScreenPadding,
                                    top = 12.dp,
                                    bottom = navPillReserve()
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(visibleOrders, key = { it.id }) { order ->
                                    val live = isLiveOrder(order.status)
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        OrderCard(
                                            order = order,
                                            isCurrent = live,
                                            onOpen = { onOpenOrder(order.id) },
                                            onModify = { onModifyOrder(order.id) },
                                            onReview = if (live) null else ({ reviewTarget = order }),
                                            onCancel = { cancelTarget = order }
                                        )
                                        rewards.referral
                                            ?.takeIf { order.id == justDeliveredId && it.isWorthSharing }
                                            ?.let { ReferralInvite(it) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        )
    }

    cancelTarget?.let { order ->
        CancelOrderDialog(
            orderNumber = order.publicOrderNumber,
            isCancelling = isCancelling,
            onDismiss = { cancelTarget = null },
            onConfirm = { reason ->
                scope.launch {
                    when (val result = viewModel.cancelOrder(order.id, reason)) {
                        is CancelOrderResult.Success -> {
                            cancelTarget = null
                            snackbarHostState.showSnackbar(strings.text("Order cancelled"))
                        }
                        is CancelOrderResult.Failure ->
                            snackbarHostState.showSnackbar(strings.text(result.message))
                    }
                }
            }
        )
    }

    reviewTarget?.let { order ->
        AlertDialog(
            onDismissRequest = { if (!reviewSaving) reviewTarget = null },
            title = { Text("Rate order #${order.publicOrderNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("How was this order?")
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        (1..5).forEach { star ->
                            TextButton(onClick = { reviewRating = star }) {
                                Text(
                                    text = if (star <= reviewRating) "★" else "☆",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = reviewComment,
                        onValueChange = { if (it.length <= 1000) reviewComment = it },
                        label = { Text("Comment (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                        shape = RoundedCornerShape(BalajiDesign.RadiusCard)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !reviewSaving,
                    onClick = {
                        reviewSaving = true
                        requestsViewModel.reviewOrder(
                            orderId = order.id,
                            rating = reviewRating,
                            comment = reviewComment.trim().ifBlank { null }
                        ) { success, message ->
                            reviewSaving = false
                            if (success) {
                                reviewTarget = null
                                reviewComment = ""
                                reviewRating = 5
                            }
                            scope.launch { snackbarHostState.showSnackbar(message) }
                        }
                    }
                ) {
                    Text(if (reviewSaving) "Sending..." else "Send review")
                }
            },
            dismissButton = {
                TextButton(enabled = !reviewSaving, onClick = { reviewTarget = null }) {
                    Text("Not now")
                }
            }
        )
    }
}

@Composable
fun OrderCard(
    order: OrderView,
    isCurrent: Boolean = false,
    onCancel: () -> Unit,
    onModify: () -> Unit,
    onOpen: () -> Unit = {},
    onReview: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                fill = MaterialTheme.colorScheme.surface
            ),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        // The border marks the order currently in flight; it is state, not decoration, so it
        // stays on top of the rim.
        border = if (isCurrent) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        // A shadow under a transparent glass fill renders as a grey band on device; the
        // stronger border and the live dot already say which order is in flight.
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isCurrent) {
                            LiveOrderDot()
                        }
                        Text(
                            "#${order.publicOrderNumber}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        order.createdAt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        itemCountLabel(order.items),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OrderStatusChip(status = order.status)
            }

            if (order.hasRemovedItems) {
                Surface(
                    color = Color.Transparent,
                    shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .liquidGlass(
                            shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                            fill = MaterialTheme.colorScheme.errorContainer
                        )
                ) {
                    Text(
                        "Some items were unavailable and removed by the store. Your bill has been updated.",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Divider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                order.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        ProductThumb(
                            name = item.name,
                            imageUrl = item.imagePath,
                            size = 44
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                textDecoration = if (item.removed) TextDecoration.LineThrough else null,
                                color = if (item.removed) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                itemQuantity(item),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (item.removed) {
                                Text(
                                    "Not available",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        MoneyText(
                            text = if (item.removed) "Removed" else formatRupees(item.lineTotalPaise),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (item.removed) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }
            }

            Divider(
                modifier = Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "Total",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    MoneyText(
                        text = formatRupees(order.grandTotalPaise),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                StatusPill(
                    text = "Cash on Delivery",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            // One main button per state (see orderActionFor), plus at most one quieter companion.
            // The card itself always opens the order, so progress is never locked away.
            val action = orderActionFor(order.status)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (action == OrderAction.MODIFY) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .height(BalajiDesign.MinTouchTarget)
                    ) {
                        Text(
                            "Cancel order",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1
                        )
                    }
                }
                if (order.status.equals("delivered", ignoreCase = true) && onReview != null) {
                    OutlinedButton(
                        onClick = onReview,
                        modifier = Modifier
                            .weight(1f)
                            .height(BalajiDesign.MinTouchTarget),
                        shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Text("Rate order", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    }
                }
                Button(
                    onClick = if (action == OrderAction.MODIFY) onModify else onOpen,
                    modifier = Modifier
                        .weight(1f)
                        .height(BalajiDesign.MinTouchTarget),
                    shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = if (action == OrderAction.DETAILS) {
                        ButtonDefaults.filledTonalButtonColors()
                    } else {
                        ButtonDefaults.buttonColors()
                    }
                ) {
                    Icon(
                        imageVector = when (action) {
                            OrderAction.MODIFY -> Icons.Default.Edit
                            OrderAction.TRACK -> Icons.Default.LocalShipping
                            OrderAction.DETAILS -> Icons.Default.ReceiptLong
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyOrdersSubState(
    icon: ImageVector,
    title: String,
    message: String
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(48.dp)
            )
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun itemQuantity(item: OrderItemView): String {
    return if (item.quantityType.equals("weighted", ignoreCase = true)) {
        formatWeightGrams(item.qty)
    } else {
        "${item.qty} × ${item.unitLabel ?: "pack"}"
    }
}

@Composable
fun OrderStatusChip(status: String) {
    val containerColor: Color
    val contentColor: Color
    val label: String
    val icon: ImageVector

    when (status.lowercase()) {
        "pending_review" -> {
            containerColor = MaterialTheme.appColors.warningContainer
            contentColor = MaterialTheme.appColors.onWarningContainer
            label = "Pending review"
            icon = Icons.Default.PendingActions
        }
        "accepted" -> {
            containerColor = MaterialTheme.appColors.infoContainer
            contentColor = MaterialTheme.appColors.onInfoContainer
            label = "Accepted"
            icon = Icons.Default.CheckCircle
        }
        "preparing" -> {
            containerColor = MaterialTheme.appColors.infoContainer
            contentColor = MaterialTheme.appColors.onInfoContainer
            label = "Preparing"
            icon = Icons.Default.LocalShipping
        }
        "ready_for_dispatch" -> {
            containerColor = MaterialTheme.appColors.infoContainer
            contentColor = MaterialTheme.appColors.onInfoContainer
            label = "Ready for dispatch"
            icon = Icons.Default.LocalShipping
        }
        "out_for_delivery" -> {
            containerColor = MaterialTheme.appColors.successContainer
            contentColor = MaterialTheme.appColors.onSuccessContainer
            label = "Out for delivery"
            icon = Icons.Default.LocalShipping
        }
        "delivered" -> {
            containerColor = MaterialTheme.appColors.successContainer
            contentColor = MaterialTheme.appColors.onSuccessContainer
            label = "Delivered"
            icon = Icons.Default.CheckCircle
        }
        "cancelled", "rejected", "delivery_failed" -> {
            containerColor = MaterialTheme.colorScheme.errorContainer
            contentColor = MaterialTheme.colorScheme.onErrorContainer
            label = status.replace('_', ' ').replaceFirstChar { it.uppercase() }
            icon = Icons.Default.Close
        }
        else -> {
            containerColor = MaterialTheme.colorScheme.surfaceVariant
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            label = status.replace('_', ' ').replaceFirstChar { it.uppercase() }
            icon = Icons.Default.PendingActions
        }
    }

    StatusPill(
        text = label,
        icon = icon,
        containerColor = containerColor,
        contentColor = contentColor
    )
}

/** What is being delivered. An order with everything taken off still says what it was for. */
internal fun itemCountLabel(items: List<OrderItemView>): String {
    val count = items.count { !it.removed }.takeIf { it > 0 } ?: items.size
    return if (count == 1) "1 item" else "$count items"
}
