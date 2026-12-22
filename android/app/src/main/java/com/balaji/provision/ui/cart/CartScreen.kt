package com.balaji.provision.ui.cart

import kotlinx.coroutines.Dispatchers
import com.balaji.provision.ui.components.formatSaving
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.data.network.AddressRequest
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.domain.model.QuoteBreakdown
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.domain.model.formatRupees
import com.balaji.provision.domain.model.formatWeightGrams
import com.balaji.provision.domain.model.lineTotalPaise
import com.balaji.provision.domain.model.tidyMeasure
import com.balaji.provision.ui.account.AccountViewModel
import com.balaji.provision.ui.account.AddressEditorDialog
import com.balaji.provision.ui.components.ClosedPanelPlace
import com.balaji.provision.ui.components.ClosedStorePanel
import com.balaji.provision.ui.components.EmptyState
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.coachmarks.coachMarkTarget
import com.balaji.provision.ui.components.MoneyText
import com.balaji.provision.ui.components.NAV_PILL_RESERVE_DP
import com.balaji.provision.ui.components.OutlinedQuantityStepper
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.components.SlideConfirmState
import com.balaji.provision.ui.components.SlideToConfirm
import com.balaji.provision.ui.components.StickyBottomBar
import com.balaji.provision.ui.components.WeightedQuantityDialog
import com.balaji.provision.ui.home.HomeViewModel
import com.balaji.provision.ui.rewards.RewardsViewModel
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.BalajiText
import com.balaji.provision.ui.theme.appColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One cart line in the middle of being removed: what it was, so Undo can restore it exactly. */
private data class CartPendingRemoval(
    val productId: String,
    val qtyBase: Long,
    val name: String
)

/** Long enough for the row's collapse to finish before the line leaves the cart. */
private const val CART_REMOVE_COLLAPSE_MS = 300L

/** How long the Undo bar offers to bring the line back. */
private const val CART_UNDO_WINDOW_MS = 5_000L

/** Pause before asking which coupons fit a basket that is still changing. */
private const val COUPON_RELOAD_DELAY_MS = 400L

@Composable
fun CartScreen(
    viewModel: CartViewModel = hiltViewModel(),
    onNavigateToCatalog: () -> Unit = {},
    onOrderPlaced: () -> Unit = {},
    onBack: () -> Unit = {},
    onOpenProduct: (productId: String) -> Unit = {},
    homeViewModel: HomeViewModel = hiltViewModel(),
    // Scratch cards live in this panel's coupon area (the "Coupons section"), so the panel
    // drives the same rewards state Profile used to own.
    rewardsViewModel: RewardsViewModel = hiltViewModel(),
    // Shared with the shell: a per-destination copy made "delete the last address" leave the
    // onboarding gate's copy populated, so the app stayed in the shell with no address.
    accountViewModel: AccountViewModel
) {
    val cart by viewModel.cart.collectAsState()
    val quote by viewModel.quote.collectAsState()
    val error by viewModel.error.collectAsState()
    // Immediate: text fields read these back, and a frame of delay drops letters typed fast.
    val couponInput by viewModel.couponInput.collectAsState(Dispatchers.Main.immediate)
    val availableCoupons by viewModel.availableCoupons.collectAsState()
    val homeState by homeViewModel.state.collectAsState()
    val rewardsState by rewardsViewModel.state.collectAsState(Dispatchers.Main.immediate)
    val accountState by accountViewModel.state.collectAsState()
    val placement by viewModel.orderPlacement.collectAsState()
    val unavailableLines = quote?.lines?.filter { !it.available }.orEmpty()
    val freeItemOptions = quote?.freeItemOptions.orEmpty()
    val freeItemLine = quote?.lines?.firstOrNull { it.isFreeItem }

    // The address card's place in the list below: after the items, whatever a coupon or a missing
    // item adds under them, and the coupon row.
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val addressCardIndex = cart.items.size + 1 +
        listOf(freeItemOptions.isNotEmpty(), freeItemLine != null, unavailableLines.isNotEmpty())
            .count { it }

    // The basket is the checkout. Address, delivery instructions and payment sit under the
    // items on this page, so finishing an order never leaves the basket.
    var selectedAddressId by rememberSaveable { mutableStateOf<String?>(null) }
    var customerNote by rememberSaveable { mutableStateOf("") }
    var showAddressEditor by remember { mutableStateOf(false) }
    var addressDialogError by remember { mutableStateOf<String?>(null) }
    val selectedAddress = accountState.addresses.firstOrNull { it.id == selectedAddressId }
        ?: accountState.addresses.firstOrNull { it.isDefault }
        ?: accountState.addresses.firstOrNull()
    val isPlacingOrder = placement is OrderPlacementState.Placing
    val placedOrder = placement as? OrderPlacementState.Placed
    // A rejected order has to say why; the slide on its own just rewinds and looks broken.
    var placeError by remember { mutableStateOf<String?>(null) }
    // The drawn delivery zones are the server's gate, and a zone can only be tested against a
    // point (2026-12-01). An address saved before the pin rule existed can still be chosen here,
    // so the slide stays off and says why, rather than letting the server refuse the gesture.
    val selectedAddressMissingPin = selectedAddress?.let { addr ->
        val lat = addr.lat
        val lng = addr.lng
        lat == null || lng == null ||
            !lat.isFinite() || !lng.isFinite() ||
            (lat == 0.0 && lng == 0.0)
    } == true
    val canPlaceOrder = quote != null && unavailableLines.isEmpty() &&
        cart.items.isNotEmpty() && selectedAddress != null && !selectedAddressMissingPin &&
        !isPlacingOrder

    LaunchedEffect(Unit) { accountViewModel.refresh() }

    // A scratched card issues a personal coupon server-side; the moment the reveal lands the
    // "Available coupons" list below has to include it, because this panel is now the single
    // place a personal coupon can be seen and applied.
    LaunchedEffect(rewardsState.revealed) {
        if (rewardsState.revealed != null) viewModel.loadAvailableCoupons()
    }

    // Per-PIN pricing follows the chosen address. The coordinates are keyed too, because
    // re-pinning an address inside a different delivery area changes the fee without changing
    // its PIN. Only the old checkout screen used to pass them, so the basket quoted the
    // store-wide fee and disagreed with the value configured for the customer's PIN code.
    LaunchedEffect(selectedAddress?.postalCode, selectedAddress?.lat, selectedAddress?.lng) {
        viewModel.setDeliveryPin(selectedAddress?.postalCode)
        viewModel.setDeliveryLocation(selectedAddress?.lat, selectedAddress?.lng)
    }

    // Which coupons fit depends on the basket and the drop point, so the list is asked for again
    // whenever either changes. The pause lets the address above reach the repository first and
    // turns a run of quick taps on "+" into one request.
    LaunchedEffect(
        cart.items,
        selectedAddress?.postalCode,
        selectedAddress?.lat,
        selectedAddress?.lng
    ) {
        if (cart.items.isEmpty()) return@LaunchedEffect
        delay(COUPON_RELOAD_DELAY_MS)
        viewModel.loadAvailableCoupons()
    }
    LaunchedEffect(Unit) {
        if (rewardsState.scratch == null && !rewardsState.isLoadingScratch) {
            rewardsViewModel.loadScratch()
        }
    }

    // Deleting the chosen address has to fall back to another one, otherwise the quote keeps
    // pricing a PIN that no longer exists.
    LaunchedEffect(accountState.addresses) {
        if (accountState.addresses.none { it.id == selectedAddressId }) {
            selectedAddressId = accountState.addresses.firstOrNull { it.isDefault }?.id
                ?: accountState.addresses.firstOrNull()?.id
        }
    }

    // A rejected order says why above the slide; without it the gesture just rewinds and the
    // customer has no idea the store refused.
    LaunchedEffect(placement) {
        val failed = placement as? OrderPlacementState.Failed ?: return@LaunchedEffect
        viewModel.acknowledgeOrderPlacement()
        placeError = failed.message
    }

    var showClearDialog by remember { mutableStateOf(false) }
    var showCoupons by rememberSaveable { mutableStateOf(false) }
    val couponApplied = quote?.couponApplied == true
    // The server has confirmed the coupon, so the card has done its job.
    LaunchedEffect(couponApplied) {
        if (couponApplied) showCoupons = false
    }
    var weightedProductDialog by remember { mutableStateOf<Pair<Product, Long>?>(null) }

    // Removal is two-phase so the row can collapse before the line actually leaves the cart:
    // [pendingRemoval] is set the moment the customer asks to remove, the row animates out,
    // the cart line is removed only once that animation has finished, and an Undo bar then
    // offers a short window to put the exact product and quantity back. If the removal itself
    // fails (the line is still in [cart] when Undo is pressed) the undo only clears the state
    // instead of adding a duplicate line on top of the one that never left.
    var pendingRemoval by remember { mutableStateOf<CartPendingRemoval?>(null) }
    var removalCommitted by remember { mutableStateOf(false) }

    LaunchedEffect(pendingRemoval, removalCommitted) {
        val pending = pendingRemoval ?: return@LaunchedEffect
        if (!removalCommitted) {
            // Wait out the collapse, then commit. If the screen goes away mid-collapse the
            // cancellation handler finishes the removal so no line is left invisible-but-present.
            try {
                delay(CART_REMOVE_COLLAPSE_MS)
            } catch (e: CancellationException) {
                viewModel.removeItem(pending.productId)
                throw e
            }
            viewModel.removeItem(pending.productId)
            removalCommitted = true
        } else {
            delay(CART_UNDO_WINDOW_MS)
            pendingRemoval = null
            removalCommitted = false
        }
    }

    fun beginRemoval(pending: CartPendingRemoval) {
        // Collapsing already: one at a time, taps during the ~300 ms animation are dropped so
        // two removals cannot race each other. An undo window in progress is replaced instead:
        // that line is already gone, so its window simply ends now and the new removal gets
        // the full sequence - the tap is never silently ignored.
        if (pendingRemoval != null && !removalCommitted) return
        pendingRemoval = pending
        removalCommitted = false
    }

    fun undoRemoval() {
        val pending = pendingRemoval ?: return
        // Did the line actually leave the cart? If the removal failed the product is still
        // there and restoring the quantity would duplicate it.
        val alreadyGone = cart.items.none { it.productId == pending.productId }
        pendingRemoval = null
        removalCommitted = false
        if (alreadyGone) {
            viewModel.addItem(pending.productId, pending.qtyBase)
        }
    }

    weightedProductDialog?.let { (prod, currentGrams) ->
        WeightedQuantityDialog(
            product = prod,
            currentQtyBaseGrams = currentGrams,
            onDismiss = { weightedProductDialog = null },
            onConfirmQtyGrams = { newGrams ->
                viewModel.updateQuantity(prod.id, newGrams)
                weightedProductDialog = null
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear your cart?") },
            text = { Text("All items will be removed. This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearCart()
                        showClearDialog = false
                    }
                ) {
                    Text("Clear cart")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Keep items")
                }
            }
        )
    }

    // Asked again each time the card opens: the code may have been entered on Profile meanwhile.
    LaunchedEffect(showCoupons) {
        if (showCoupons) {
            rewardsViewModel.clearReferralFeedback()
            rewardsViewModel.loadReferral()
        }
    }
    if (showCoupons) {
        CouponSheet(
            couponInput = couponInput,
            couponError = quote?.couponError,
            availableCoupons = availableCoupons,
            scratchState = rewardsState,
            onInputChange = viewModel::onCouponInputChange,
            onApplyInput = viewModel::applyCoupon,
            onApplyCode = viewModel::applyCouponCode,
            onRetryCoupons = viewModel::loadAvailableCoupons,
            onScratch = rewardsViewModel::scratch,
            onScratchRetry = rewardsViewModel::loadScratch,
            onDismissRevealed = rewardsViewModel::dismissRevealed,
            onClearScratchFeedback = rewardsViewModel::clearScratchFeedback,
            onReferralInputChange = rewardsViewModel::onReferralInputChange,
            onSubmitReferral = rewardsViewModel::submitReferralCode,
            onDismiss = { showCoupons = false }
        )
    }

    if (showAddressEditor) {
        AddressEditorDialog(
            initial = null,
            defaultName = accountState.profile?.displayName?.takeIf { it.isNotBlank() },
            defaultPhone = accountState.profile?.phone,
            isSaving = accountState.isSaving,
            serverError = addressDialogError,
            onDismiss = {
                if (!accountState.isSaving) {
                    showAddressEditor = false
                    addressDialogError = null
                }
            },
            onSave = { draft ->
                accountViewModel.saveAddress(draft, null) { success, saved, message ->
                    if (success && saved != null) {
                        selectedAddressId = saved.id
                        showAddressEditor = false
                        addressDialogError = null
                    } else {
                        addressDialogError = message
                    }
                }
            }
        )
    }

    // The store clears the cart when it accepts the order, so an empty basket plus a Placed
    // state is the confirmation moment. "Track your order" leaves for the orders tab.
    if (placedOrder != null && cart.items.isEmpty()) {
        OrderPlacedDialog(
            orderNumber = placedOrder.orderNumber,
            onTrack = {
                viewModel.acknowledgeOrderPlacement()
                onOrderPlaced()
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header: back, title, clear action.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = tr("Back"))
            }
            // The reference cart names the count in the title and puts the destructive action in
            // words on the right ("Clear"); a lone red bin read as an icon to guess at, and the
            // separate "3 items" line was a second place to look for the same number.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(BalajiDesign.RadiusControl))
                    .clickable(
                        enabled = cart.items.isNotEmpty(),
                        onClickLabel = tr("Change delivery address")
                    ) {
                        if (selectedAddress == null) {
                            addressDialogError = null
                            showAddressEditor = true
                        } else {
                            scope.launch { listState.animateScrollToItem(addressCardIndex) }
                        }
                    }
                    .heightIn(min = BalajiDesign.MinTouchTarget)
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (cart.items.isEmpty()) {
                        "Your Cart"
                    } else {
                        "Your Cart (${cart.items.size})"
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                // The address card is under the items, so where the order is going stays here.
                if (cart.items.isNotEmpty() && (selectedAddress != null || !accountState.isLoading)) {
                    Text(
                        text = selectedAddress
                            ?.let { "Deliver to ${it.label.ifBlank { it.recipientName }}" }
                            ?: "Add a delivery address",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.appColors.accentText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            TextButton(
                onClick = { showClearDialog = true },
                enabled = cart.items.isNotEmpty()
            ) {
                Text(
                    text = "Clear",
                    fontWeight = FontWeight.SemiBold,
                    color = if (cart.items.isEmpty()) {
                        MaterialTheme.colorScheme.outline
                    } else {
                        MaterialTheme.appColors.accentText
                    }
                )
            }
        }

        error?.let { errorMsg ->
            Text(
                text = errorMsg,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        if (cart.items.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = Icons.Default.ShoppingCart,
                        title = "Your cart is empty",
                        message = "Browse the store and add the groceries you need. They will be waiting here for checkout.",
                        actionLabel = "Start shopping",
                        onAction = onNavigateToCatalog
                    )
                }
                // Removing the *last* line drops into this empty state, so the undo bar that
                // lives in the non-empty branch above disappears with it. On device that left
                // the customer with a vanished cart and no way back. Offer the same 5 s undo
                // window here, lifted clear of the floating nav pill. The top-level helper
                // avoids the ColumnScope.AnimatedVisibility overload captured by this Box.
                CartUndoSlot(
                    visible = pendingRemoval != null && removalCommitted,
                    name = pendingRemoval?.name.orEmpty(),
                    onUndo = { undoRemoval() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = NAV_PILL_RESERVE_DP.dp)
                )
            }
        } else {
            Column(modifier = Modifier.weight(1f)) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        // The action bar is a sibling below the list, not an overlay, so only a
                        // breathing gap is needed here; 112 dp left a dead white band under the
                        // bill on device.
                        bottom = 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // The items open the page (owner, 2026-12-22). What the customer still needs to
                    // see without scrolling is kept in view around the list: the address under the
                    // title, and the coupons and the total beside the slide.
                    items(cart.items, key = { it.productId }) { item ->
                        val lineInfo = quote?.lines?.find { it.productId == item.productId }
                        val product = viewModel.findProduct(item.productId)
                        // The row collapses out before the line is removed from the cart, so
                        // the rows below glide up instead of jumping. The key stays the
                        // product id, so nothing else in the list recomposes for this.
                        AnimatedVisibility(
                            visible = pendingRemoval?.productId != item.productId,
                            enter = expandVertically(
                                animationSpec = tween(BalajiDesign.Motion.Collapse)
                            ) + fadeIn(tween(BalajiDesign.Motion.NumberSlide)),
                            exit = shrinkVertically(
                                animationSpec = tween(BalajiDesign.Motion.Collapse)
                            ) + fadeOut(tween(BalajiDesign.Motion.NumberSlide))
                        ) {
                            CartItemRow(
                                item = item,
                                lineInfo = lineInfo,
                                product = product,
                                onEditWeight = { prod ->
                                    weightedProductDialog = Pair(prod, item.qtyBase)
                                },
                                onQuantityChange = { newQty ->
                                    viewModel.updateQuantity(item.productId, newQty)
                                },
                                onRemove = {
                                    beginRemoval(
                                        CartPendingRemoval(
                                            productId = item.productId,
                                            qtyBase = item.qtyBase,
                                            name = lineInfo?.name
                                                ?: product?.name
                                                ?: "Item"
                                        )
                                    )
                                },
                                onOpenProduct = onOpenProduct
                            )
                        }
                    }

                    // Free-item coupon: the customer names which gift they want.
                    if (freeItemOptions.isNotEmpty()) {
                        item(key = "free_item_picker") {
                            FreeItemPickerCard(
                                options = freeItemOptions,
                                selectedId = quote?.freeItemSelectedId,
                                couponCode = quote?.couponCode,
                                error = quote?.freeItemError,
                                onSelect = viewModel::selectFreeItem
                            )
                        }
                    }

                    // The coupon gift is server-added, so it is not a cart item.
                    freeItemLine?.let { freeLine ->
                        val gift = freeItemOptions.firstOrNull { it.productId == freeLine.productId }
                        item(key = "free_item_line") {
                            FreeItemRow(
                                line = freeLine,
                                couponCode = quote?.couponCode,
                                imagePath = gift?.imagePath,
                                regularPricePaise = gift?.regularPricePaise ?: 0L
                            )
                        }
                    }

                    if (unavailableLines.isNotEmpty()) {
                        item(key = "quote_attention") {
                            UnavailableItemsCard(unavailableLines)
                        }
                    }

                    item(key = "coupon") {
                        CouponRow(
                            appliedCode = quote?.couponCode,
                            couponApplied = couponApplied,
                            couponError = quote?.couponError,
                            availableCoupons = availableCoupons,
                            onOpen = { showCoupons = true },
                            onRemove = viewModel::removeCoupon
                        )
                    }

                    item(key = "delivery_address") {
                        DeliveryAddressCard(
                            isLoading = accountState.isLoading,
                            addresses = accountState.addresses,
                            selectedAddress = selectedAddress,
                            error = accountState.error,
                            isSaving = accountState.isSaving,
                            onSelectAddress = { selectedAddressId = it },
                            onAddAddress = {
                                addressDialogError = null
                                showAddressEditor = true
                            },
                            onRetry = { accountViewModel.refresh() }
                        )
                    }

                    item(key = "delivery_instructions") {
                        DeliveryInstructionsCard(
                            note = customerNote,
                            onNoteChange = { customerNote = it }
                        )
                    }

                    // Payment closes the page and the bill follows it, so the total sits next to
                    // the place-order slide.
                    item(key = "payment_method") {
                        PaymentMethodCard()
                    }

                    quote?.let { q ->
                        item(key = "order_summary") {
                            OrderSummaryCard(quote = q)
                        }
                    } ?: item(key = "quote_retry") {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = Color.Transparent
                            ),
                            shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                            modifier = Modifier.liquidGlass(
                                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                                fill = MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    "Could not update your total. Check your connection.",
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Button(
                                    onClick = { viewModel.refreshQuote() },
                                    modifier = Modifier.padding(top = 8.dp)
                                ) {
                                    Text("Retry total")
                                }
                            }
                        }
                    }
                }
            }

            // Undo window: appears only once the row has collapsed *and* the line has actually
            // left the cart, so the bar never offers to undo something that has not happened.
            CartUndoSlot(
                visible = pendingRemoval != null && removalCommitted,
                name = pendingRemoval?.name.orEmpty(),
                onUndo = { undoRemoval() }
            )

            StickyBottomBar(
                // The navigation pill is drawn over the bottom of the window, and this bar holds
                // the only route out of the basket, so it is lifted clear of the pill rather than
                // allowed to sit behind it.
                modifier = Modifier.padding(bottom = NAV_PILL_RESERVE_DP.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClosedStorePanel(
                        storeOpen = homeState.storeOpen,
                        place = ClosedPanelPlace.Cart
                    )
                    // No lines yet means the first total is still on its way: "₹0" would be wrong.
                    quote?.takeIf { it.lines.isNotEmpty() }?.let {
                        ToPayRow(
                            quote = it,
                            usableCoupons = if (couponApplied) {
                                0
                            } else {
                                availableCoupons.coupons.count { coupon -> coupon.eligible }
                            },
                            onOpenCoupons = { showCoupons = true }
                        )
                    }
                    // Why the total just went up: the store dropped the coupon after a change.
                    quote?.couponError?.takeIf { it.isNotBlank() }?.let { reason ->
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    // A disabled slide is silent about why, so the reasons a customer can act on
                    // are spelled out here instead of leaving a dead control.
                    if (selectedAddress == null && !accountState.isLoading) {
                        Text(
                            text = "Add a delivery address before placing the order.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (selectedAddressMissingPin) {
                        Text(
                            text = "Set this address's location on the map before placing the order.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    placeError?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    // Slide, not tap: this is the one place a thumb at the bottom of a scrolling
                    // page can hit an expensive action by accident. It places the order now that
                    // the address, instructions and payment are on this page.
                    SlideToConfirm(
                        label = "Slide to Place Order",
                        successLabel = "Order placed",
                        // The amount is just above; inside the slide it crowded the label.
                        sublabel = null,
                        state = when (placement) {
                            is OrderPlacementState.Placing -> SlideConfirmState.Submitting
                            is OrderPlacementState.Placed -> SlideConfirmState.Success
                            else -> SlideConfirmState.Idle
                        },
                        // The store decides whether an order can be taken. A closed store used to
                        // leave this enabled and let the server reject the gesture, which reads as
                        // a broken app; the panel above says why instead.
                        enabled = canPlaceOrder && homeState.storeOpen,
                        onConfirm = {
                            val address = selectedAddress
                            when {
                                address == null ->
                                    placeError = "Add a delivery address before placing the order."
                                selectedAddressMissingPin ->
                                    placeError = "Set the exact location on the map to continue."
                                else -> {
                                    placeError = null
                                    viewModel.placeOrder(
                                        AddressRequest(
                                            recipient_name = address.recipientName,
                                            phone = address.phone,
                                            address_lines = address.addressLines,
                                            landmark = address.landmark,
                                            area = address.area,
                                            city = address.city,
                                            state = address.state,
                                            postal_code = address.postalCode,
                                            lat = address.lat,
                                            lng = address.lng
                                        ),
                                        customerNote.ifBlank { null }
                                    )
                                }
                            }
                        },
                        modifier = Modifier.coachMarkTarget("cart-checkout")
                    )
                }
            }
        }
    }
}

@Composable
fun CartItemRow(
    item: CartItem,
    lineInfo: QuoteBreakdown.Line?,
    product: Product?,
    onEditWeight: (Product) -> Unit,
    onQuantityChange: (Long) -> Unit,
    onRemove: () -> Unit,
    onOpenProduct: (productId: String) -> Unit = {}
) {
    val isWeighted = product?.quantityType == QuantityType.WEIGHTED
    val name = lineInfo?.name ?: product?.name ?: "Item #${item.productId}"
    val step = product?.stepQty ?: 1L
    val unitPaise = lineInfo?.unitPricePaise ?: product?.pricePaise ?: 0L
    val totalPaise = lineInfo?.lineTotalPaise
        ?: product?.let { lineTotalPaise(it.pricePaise, it.priceBasisQty, item.qtyBase) }
        ?: 0L
    val multiplePacks = !isWeighted && item.qtyBase > step
    // The pack-size line describes the pack, not the quantity; a weighted line has to name the
    // weight the customer actually chose. It is the weight the server priced, in grams, so it
    // always belongs to the amount below it; the server's own wording is not relied on.
    val weight = formatWeightGrams(lineInfo?.qtyBase ?: item.qtyBase)
    val pack = if (isWeighted) {
        weight
    } else {
        product?.packLabel?.takeIf { it.isNotBlank() } ?: lineInfo?.displayQty
    }
    // A reference amount only. Orders and quotes never read it; the server price is the
    // line total below, and the struck value is the catalogue MRP scaled to this line.
    val lineSavedPaise = lineInfo?.mrpSavingsPaise ?: 0L
    // The struck amount is the server's line total plus the server's saving on that line.
    val lineMrpPaise = if (lineSavedPaise > 0L) totalPaise + lineSavedPaise else null
    // Resolved before the semantics lambda: tr() is composable, the lambda is not.
    val removeActionLabel = tr("Remove $name from cart")

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(label = removeActionLabel) {
                        onRemove()
                        true
                    }
                )
            }
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                fill = MaterialTheme.colorScheme.surface
            ),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        // Elevation 0: a shadow under this transparent glass card renders as a grey band
        // around every cart row on device, so the rim alone defines the edge.
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // The basket is a shortcut, not a dead end: tapping the pack's image or
            // name opens its live product page so the customer can change pack size,
            // read the description or check stock without emptying the basket first.
            Box(
                modifier = Modifier.clickable(
                    enabled = product != null,
                    onClickLabel = tr("Open $name")
                ) { onOpenProduct(item.productId) }
            ) {
                ProductThumb(name = name, size = 60, imageUrl = product?.imagePath)
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = name,
                    style = BalajiText.ProductName,
                    modifier = Modifier.clickable(
                        enabled = product != null,
                        onClickLabel = tr("Open $name")
                    ) { onOpenProduct(item.productId) },
                    color = if (lineInfo?.available == false) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textDecoration = if (lineInfo?.available == false) {
                        TextDecoration.LineThrough
                    } else {
                        null
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!pack.isNullOrBlank()) {
                    Text(
                        text = pack,
                        style = BalajiText.Metadata,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                MoneyText(
                    text = formatRupees(totalPaise),
                    style = BalajiText.Price,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (lineMrpPaise != null) {
                    // One under the other: side by side, "₹24 OFF" broke in two beside the
                    // stepper on a 360 dp screen.
                    Text(
                        text = formatRupees(lineMrpPaise),
                        style = BalajiText.Mrp.copy(textDecoration = TextDecoration.LineThrough),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        text = formatSaving(lineSavedPaise),
                        style = BalajiText.Metadata.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.appColors.success,
                        maxLines = 1
                    )
                }
                // When a line is more than one pack, the bold amount is the line total and the
                // unit rate has to stay visible, otherwise "₹60" next to a "1" stepper reads as
                // a price change. Weighted lines always need their rate for the same reason.
                val rateText = when {
                    isWeighted && unitPaise > 0L ->
                        "${formatRupees(unitPaise)} / ${product?.priceUnitLabel ?: "kg"}"
                    multiplePacks -> "${formatRupees(unitPaise)} each"
                    else -> null
                }
                if (rateText != null) {
                    Text(
                        text = rateText,
                        style = BalajiText.Metadata,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (lineInfo?.available == false) {
                    Text(
                        text = lineInfo.error ?: "Currently unavailable",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (isWeighted && product != null) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    OutlinedButton(
                        onClick = { onEditWeight(product) },
                        shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(BalajiDesign.ControlHeight)
                    ) {
                        Icon(
                            Icons.Default.Scale,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Edit", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = onRemove,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(
                            "Remove",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (product == null) {
                TextButton(onClick = onRemove) { Text("Remove") }
            } else if (isWeighted) {
                Text(
                    text = weight,
                    style = BalajiText.Metadata,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                OutlinedQuantityStepper(
                    value = item.qtyBase,
                    onDecrease = {
                        if (item.qtyBase - step <= 0L) onRemove()
                        else onQuantityChange(item.qtyBase - step)
                    },
                    onIncrease = {
                        val max = product?.maxOrderQty ?: Long.MAX_VALUE
                        onQuantityChange((item.qtyBase + step).coerceAtMost(max))
                    },
                    decreaseContentDescription = "Decrease quantity of $name",
                    increaseContentDescription = "Increase quantity of $name",
                    canIncrease = product == null ||
                        product.maxOrderQty <= 0L ||
                        item.qtyBase < product.maxOrderQty
                )
            }
        }
    }
}

/**
 * The short-lived bar offering to restore a just-removed line.
 *
 * Deliberately small and unobtrusive: one line of text and one action, stacked above the
 * place-order bar rather than floating over content, so it cannot cover the totals or the
 * checkout control while it is up.
 */
@Composable
private fun CartUndoSlot(
    visible: Boolean,
    name: String,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(BalajiDesign.Motion.NumberSlide)) +
            slideInVertically(
                animationSpec = tween(BalajiDesign.Motion.NumberSlide),
                initialOffsetY = { it }
            ),
        exit = fadeOut(tween(BalajiDesign.Motion.NumberSlide)),
        modifier = modifier
    ) {
        CartUndoBar(name = name, onUndo = onUndo)
    }
}

@Composable
private fun CartUndoBar(name: String, onUndo: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                fill = MaterialTheme.colorScheme.inverseSurface
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Removed $name",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.inverseOnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onUndo) {
            Text(
                text = "Undo",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.inversePrimary
            )
        }
    }
}

@Composable
private fun UnavailableItemsCard(unavailableLines: List<QuoteBreakdown.Line>) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                fill = MaterialTheme.colorScheme.errorContainer
            ),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        colors = CardDefaults.cardColors(
            containerColor = Color.Transparent
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "Some items need attention",
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            unavailableLines.forEach { line ->
                Text(
                    "${line.name}: ${line.error ?: "currently unavailable"}",
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Text(
                "Reduce the quantity or remove these items to continue to checkout.",
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
fun OrderSummaryCard(quote: QuoteBreakdown) {
    Card(
        shape = RoundedCornerShape(BalajiDesign.RadiusHero),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusHero),
                fill = MaterialTheme.colorScheme.surface
            )
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BillRow(label = "Item Total", value = formatPaise(quote.itemSubtotalPaise))

            // Inset and rounded, like the reference. A full-bleed strip touched the card
            // edges and read as a banner inside the bill rather than a saving on it.
            if (quote.discountPaise > 0L) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(BalajiDesign.RadiusControl))
                        .background(MaterialTheme.appColors.successContainer)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Coupon discount",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.appColors.onSuccessContainer
                    )
                    MoneyText(
                        text = "-${formatPaise(quote.discountPaise)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.appColors.onSuccessContainer
                    )
                }
            }

            BillRow(
                label = "Delivery Charges",
                value = formatPaise(quote.deliveryFeePaise),
                valueColor = if (quote.deliveryFeePaise == 0L) {
                    MaterialTheme.appColors.success
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )

            // The old basket dedicated a whole card to the free-delivery nudge. One sentence
            // under the fee it belongs to says the same thing without pushing the bill down.
            if (quote.deliveryFeePaise > 0L && quote.amountToFreeDelivery > 0L) {
                Text(
                    text = "Add ${formatRupees(quote.amountToFreeDelivery)} more for free delivery",
                    style = BalajiText.Metadata,
                    color = MaterialTheme.appColors.success
                )
            }

            // A coupon gift costs nothing, so it is listed rather than discounted.
            if (quote.lines.any { it.isFreeItem }) {
                BillRow(
                    label = "Free item" + (quote.couponCode?.let { " ($it)" } ?: ""),
                    value = "FREE",
                    valueColor = MaterialTheme.appColors.success
                )
            }

            if (quote.taxPaise > 0L) {
                BillRow(label = "Tax", value = formatPaise(quote.taxPaise))
            }

            if (quote.feeRuleNote.isNotBlank()) {
                Text(
                    quote.feeRuleNote,
                    style = BalajiText.Metadata,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Divider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Total Payable",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                MoneyText(
                    text = formatPaise(quote.grandTotalPaise),
                    style = BalajiText.Total,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** One line of the bill: label on the left, tabular amount on the right. */
@Composable
private fun BillRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        MoneyText(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor
        )
    }
}

/**
 * Coupon entry card. When no coupon is applied it shows an input + Apply button.
 * When a coupon is successfully applied it shows a success chip with a remove button.
 * Errors from the backend are displayed inline.
 */
/**
 * Gift chooser for a free-item coupon. The server owns the pool, the free quantity
 * and the price; the customer only names which product they want, and the re-quote
 * answers with the ₹0 line.
 */
@Composable
private fun FreeItemPickerCard(
    options: List<QuoteBreakdown.FreeItemOption>,
    selectedId: String?,
    couponCode: String?,
    error: String?,
    onSelect: (String?) -> Unit
) {
    Card(
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        // Elevation 0: a shadow under a transparent glass fill read as a grey halo on device.
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                fill = MaterialTheme.colorScheme.surface
            )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.LocalOffer,
                    contentDescription = null,
                    tint = MaterialTheme.appColors.success,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Choose your free item",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (selectedId == null) {
                            "Pick one gift" + (couponCode?.let { " for $it" } ?: "")
                        } else {
                            "Free item added to your order"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selectedId == null) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.appColors.success
                        }
                    )
                }
            }

            options.forEach { option ->
                val selected = option.productId == selectedId
                Card(
                    onClick = { onSelect(if (selected) null else option.productId) },
                    enabled = option.claimable,
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                    border = if (selected) {
                        androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.appColors.success)
                    } else {
                        androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant
                        )
                    },
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected) {
                            MaterialTheme.appColors.successContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ProductThumb(name = option.name, imageUrl = option.imagePath, size = 44)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (option.claimable) tidyMeasure(option.displayQty) else "Currently unavailable",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (option.claimable) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                }
                            )
                        }
                        if (option.regularPricePaise > 0L) {
                            Text(
                                text = formatRupees(option.regularPricePaise),
                                style = MaterialTheme.typography.labelSmall,
                                textDecoration = TextDecoration.LineThrough,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "FREE",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.appColors.success
                        )
                        if (selected) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = tr("Selected as your free item"),
                                tint = MaterialTheme.appColors.success,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            error?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/**
 * The gift line: regular price struck through, charged nothing, labelled FREE.
 * The amount comes from the server quote, never from a client-side guess.
 */
@Composable
private fun FreeItemRow(
    line: QuoteBreakdown.Line,
    couponCode: String?,
    imagePath: String?,
    regularPricePaise: Long
) {
    Card(
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.appColors.success.copy(alpha = 0.6f)
        ),
        colors = CardDefaults.cardColors(
            containerColor = Color.Transparent
        ),
        // The gift row is a glass surface like every other card in the basket; the green fill
        // and border carry the "free" state, the rim keeps it in the same material family.
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                fill = MaterialTheme.appColors.successContainer
            )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProductThumb(name = line.name, imageUrl = imagePath, size = 54)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = line.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tidyMeasure(line.displayQty) + (couponCode?.let { " · via $it" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                if (regularPricePaise > 0L) {
                    Text(
                        text = formatRupees(regularPricePaise),
                        style = MaterialTheme.typography.labelSmall,
                        textDecoration = TextDecoration.LineThrough,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "FREE",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.appColors.success
                )
            }
        }
    }
}
