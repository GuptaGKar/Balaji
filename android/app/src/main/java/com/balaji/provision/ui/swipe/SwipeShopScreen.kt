package com.balaji.provision.ui.swipe

import com.balaji.provision.ui.components.formatSaving
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.balaji.provision.ui.components.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.SubcomposeAsyncImage
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.domain.model.formatRupees
import com.balaji.provision.ui.components.ErrorState
import com.balaji.provision.ui.components.LoadingState
import com.balaji.provision.ui.components.StoreTopBar
import com.balaji.provision.ui.components.WeightedQuantityDialog
import com.balaji.provision.ui.components.rememberReduceMotion
import com.balaji.provision.ui.components.resolveProductImageUrl
import com.balaji.provision.ui.components.navPillReserve
import com.balaji.provision.ui.i18n.tr
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.BalajiText
import com.balaji.provision.ui.theme.BrandGreenDeep
import com.balaji.provision.ui.theme.BrandOrangeContainer
import com.balaji.provision.ui.theme.BrandOrangeDeep
import com.balaji.provision.ui.theme.BrandOrangeOnContainer
import com.balaji.provision.ui.theme.appColors
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Swipe to Shop: one product at a time, right to add, left to skip.
 *
 * The screen owns presentation and the gesture only. What a swipe *does* lives in
 * [SwipeShopViewModel] and the pure rules in `SwipeDeck.kt`, and the basket it writes to is the
 * same [com.balaji.provision.data.repository.CartRepository] every other screen uses - there is no
 * second cart and no pricing decided here. Orders are never placed from this screen.
 */
@Composable
fun SwipeShopScreen(
    onBack: () -> Unit,
    onOpenProduct: (String) -> Unit = {},
    onOpenBasket: () -> Unit = {},
    viewModel: SwipeShopViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // Swipe to Shop is a pill destination now, so the Skip / Add / Undo row at the bottom
            // has to clear the pill the same way every other pill-bearing screen does - otherwise
            // the floating pill would sit on top of the only visible way to add.
            .padding(bottom = navPillReserve())
    ) {
        StoreTopBar(
            title = tr("Swipe to Shop"),
            subtitle = if (state.total > 0) "${state.position} of ${state.total}" else null,
            onBack = onBack,
            trailing = { BasketChip(count = state.basketLines, onClick = onOpenBasket) }
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.phase) {
                SwipePhase.LOADING -> LoadingState(tr("Finding something good…"))

                SwipePhase.ERROR -> ErrorState(
                    message = tr(state.errorMessage ?: "Could not load products."),
                    onAction = { viewModel.load() }
                )

                SwipePhase.EMPTY -> SwipeEmptyPanel(
                    onBack = onBack,
                    onRetry = { viewModel.load() }
                )

                SwipePhase.FINISHED -> SwipeFinishedPanel(
                    onStartOver = { viewModel.load(startOver = true) },
                    onOpenBasket = onOpenBasket
                )

                SwipePhase.READY -> SwipeCardDeck(
                    state = state,
                    onAdd = viewModel::onAdd,
                    onSkip = viewModel::onSkip,
                    onOpenProduct = onOpenProduct,
                    onSelectPack = viewModel::selectPack,
                    onIncrease = viewModel::increaseQuantity,
                    onDecrease = viewModel::decreaseQuantity,
                    onOpenWeighted = viewModel::openWeightedPicker
                )
            }
        }

        if (state.phase == SwipePhase.READY) {
            val success = state.successMessage
            val notice = state.notice
            when {
                success != null -> SwipeStatusBanner(
                    message = success,
                    positive = true,
                    onUndo = viewModel::undo,
                    onDismiss = viewModel::consumeSuccess
                )

                notice != null -> SwipeStatusBanner(
                    message = notice,
                    positive = false,
                    onUndo = null,
                    onDismiss = viewModel::consumeNotice
                )
            }

            SwipeActionBar(
                canAdd = state.canAdd,
                canSkip = state.canSkip,
                canUndo = state.canUndo,
                onAdd = viewModel::onAdd,
                onSkip = viewModel::onSkip,
                onUndo = viewModel::undo
            )
        }
    }

    val variant = state.variant
    if (state.weightedPickerOpen && variant != null && variant.quantityType == QuantityType.WEIGHTED) {
        WeightedQuantityDialog(
            product = variant,
            currentQtyBaseGrams = state.quantityBase,
            onDismiss = viewModel::closeWeightedPicker,
            onConfirmQtyGrams = viewModel::confirmWeightedGrams
        )
    }
}

/**
 * The card and its gesture.
 *
 * The drag is horizontal only. While a finger is down the card follows it exactly; the moment the
 * finger lifts, a spring takes over - home if the card never passed the threshold, out and
 * committing if it did. A new card then settles in slightly small, so the deck reads as having
 * advanced rather than as content swapping in place.
 *
 * Buttons, pack chips and the quantity control keep their own taps: the drag only claims the
 * gesture after the touch slop is exceeded, so a press on a control is a press on the control.
 */
@Composable
private fun SwipeCardDeck(
    state: SwipeShopUiState,
    onAdd: () -> Unit,
    onSkip: () -> Unit,
    onOpenProduct: (String) -> Unit,
    onSelectPack: (String) -> Unit,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    onOpenWeighted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val variant = state.variant ?: return
    val reduceMotion = rememberReduceMotion()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    // The resting value only animates (spring home, flight out). While a finger is down the drawn
    // value is the raw drag, so there is no animation fighting the touch.
    val resting = remember { Animatable(0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    var crossedThreshold by remember { mutableStateOf(false) }
    var widthPx by remember { mutableFloatStateOf(0f) }

    val drawnX = if (dragging) dragX else resting.value
    val threshold = widthPx * SWIPE_COMMIT_FRACTION
    val progress = if (threshold > 0f) (drawnX / threshold).coerceIn(-1f, 1f) else 0f

    // A new card arrives 6% small and settles.
    val reveal by animateFloatAsState(
        targetValue = 1f,
        animationSpec = if (reduceMotion) tween(0) else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "cardReveal"
    )
    LaunchedEffect(variant.id) {
        resting.snapTo(0f)
        dragX = 0f
        dragging = false
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        widthPx = with(density) { maxWidth.toPx() }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = BalajiDesign.ScreenPadding, vertical = 12.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                // Two resting cards behind the live one, each smaller and further down than
                // the one in front of it: the deck reads as a stack with depth instead of a
                // single sheet floating under the top card. Presentation only - the deck's
                // order, undo and idempotency logic are untouched.
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 0.90f
                            scaleY = 0.90f
                            translationY = with(density) { 20.dp.toPx() }
                        },
                    shape = RoundedCornerShape(BalajiDesign.RadiusHero),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)
                ) {}
                // Next-card reveal: a resting card behind the live one.
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 0.95f
                            scaleY = 0.95f
                            translationY = with(density) { 10.dp.toPx() }
                        },
                    shape = RoundedCornerShape(BalajiDesign.RadiusHero),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {}

                SwipeProductCard(
                    product = variant,
                    packs = state.packs,
                    showPackSelector = state.hasMultiplePacks,
                    categoryName = state.categoryName,
                    quantityBase = state.quantityBase,
                    basketQtyBase = state.basketQtyBase,
                    onOpenProduct = { onOpenProduct(variant.id) },
                    onSelectPack = onSelectPack,
                    onIncrease = onIncrease,
                    onDecrease = onDecrease,
                    onOpenWeighted = onOpenWeighted,
                    onAdd = onAdd,
                    onSkip = onSkip,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = drawnX
                            rotationZ = if (reduceMotion) 0f else progress * SWIPE_MAX_ROTATION
                            scaleX = 0.96f + 0.04f * reveal
                            scaleY = scaleX
                        }
                        .pointerInput(variant.id, state.committing) {
                            if (state.committing) return@pointerInput
                            detectDragGestures(
                                onDragStart = {
                                    dragging = true
                                    crossedThreshold = false
                                    dragX = resting.value
                                },
                                onDragCancel = {
                                    dragging = false
                                    crossedThreshold = false
                                    scope.launch {
                                        resting.snapTo(dragX)
                                        resting.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
                                    }
                                },
                                onDragEnd = {
                                    dragging = false
                                    crossedThreshold = false
                                    val settle = dragX
                                    val direction = when {
                                        settle > threshold -> 1
                                        settle < -threshold -> -1
                                        else -> 0
                                    }
                                    scope.launch {
                                        resting.snapTo(settle)
                                        if (direction == 0) {
                                            resting.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
                                        } else {
                                            if (!reduceMotion) {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                            resting.animateTo(
                                                targetValue = direction * widthPx * 1.4f,
                                                animationSpec = if (reduceMotion) tween(0)
                                                else spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                                            )
                                            if (direction > 0) onAdd() else onSkip()
                                            resting.snapTo(0f)
                                        }
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragX = (dragX + dragAmount.x).coerceIn(-widthPx, widthPx)
                                    val nowCrossed = abs(dragX) > threshold
                                    if (nowCrossed && !crossedThreshold && !reduceMotion) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    crossedThreshold = nowCrossed
                                }
                            )
                        }
                )

                SwipeIntentBadge(
                    label = tr("ADD"),
                    icon = Icons.Default.Check,
                    tint = BrandOrangeDeep,
                    container = BrandOrangeContainer,
                    progress = if (progress > 0f) progress else 0f,
                    alignment = Alignment.TopStart,
                    modifier = Modifier.padding(20.dp)
                )
                SwipeIntentBadge(
                    label = tr("SKIP"),
                    icon = Icons.Default.Close,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    progress = if (progress < 0f) -progress else 0f,
                    alignment = Alignment.TopEnd,
                    modifier = Modifier.padding(20.dp)
                )
            }

            Text(
                text = tr("Swipe right to add · left to skip"),
                style = BalajiText.Metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
            )
        }
    }
}

/** The ADD / SKIP indicator, revealed in proportion to how far the card has travelled. */
@Composable
private fun SwipeIntentBadge(
    label: String,
    icon: ImageVector,
    tint: Color,
    container: Color,
    progress: Float,
    alignment: Alignment,
    modifier: Modifier = Modifier
) {
    val shown = progress.coerceIn(0f, 1f)
    Surface(
        modifier = modifier
            .alpha(shown)
            .graphicsLayer { scaleX = 0.85f + 0.15f * shown; scaleY = scaleX },
        shape = RoundedCornerShape(50),
        color = container,
        border = BorderStroke(2.dp, tint)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(text = label, style = BalajiText.Cta, color = tint)
        }
    }
}

/**
 * The product card.
 *
 * Every number on it comes from the product row the server returned: price, MRP, discount, stock,
 * pack sizes, step and minimum. Nothing here computes a different value - the order path
 * recomputes the money server-side regardless.
 */
@Composable
private fun SwipeProductCard(
    product: Product,
    packs: List<Product>,
    showPackSelector: Boolean,
    categoryName: String?,
    quantityBase: Long,
    basketQtyBase: Long,
    onOpenProduct: () -> Unit,
    onSelectPack: (String) -> Unit,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    onOpenWeighted: () -> Unit,
    onAdd: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val canAdd = swipeCanAdd(product)
    val imageUrl = resolveProductImageUrl(product.imagePath)
    // tr() reads a CompositionLocal, so it cannot be called from the semantics lambda below.
    val addActionLabel = tr("Add to basket")
    val skipActionLabel = tr("Skip this product")

    Surface(
        modifier = modifier.semantics {
            contentDescription = product.name
            // The accessible equivalent of the two gestures, so the feature is usable without
            // dragging a card.
            customActions = listOf(
                CustomAccessibilityAction(addActionLabel) { onAdd(); true },
                CustomAccessibilityAction(skipActionLabel) { onSkip(); true }
            )
        },
        shape = RoundedCornerShape(BalajiDesign.RadiusHero),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = BalajiDesign.CardElevation,
        border = BorderStroke(BalajiDesign.CardBorder, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clickable(onClick = onOpenProduct)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                SubcomposeAsyncImage(
                    model = imageUrl,
                    contentDescription = product.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    loading = { ProductImageFallback(product.name) },
                    error = { ProductImageFallback(product.name) }
                )
                if (product.hasDiscount) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp),
                        shape = RoundedCornerShape(50),
                        color = BrandGreenDeep
                    ) {
                        Text(
                            text = formatSaving(product.savingPaise),
                            style = BalajiText.Metadata,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (!categoryName.isNullOrBlank()) {
                    Text(
                        text = categoryName,
                        style = BalajiText.Metadata,
                        color = MaterialTheme.appColors.accentText
                    )
                }

                Text(
                    text = product.name,
                    style = BalajiText.ProductName,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!product.description.isNullOrBlank()) {
                    Text(
                        text = product.description,
                        style = BalajiText.Body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showPackSelector) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        packs.forEach { pack ->
                            PackChip(
                                label = pack.packLabel,
                                selected = pack.id == product.id,
                                inStock = swipeCanAdd(pack),
                                onClick = { onSelectPack(pack.id) }
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = formatRupees(product.shownPricePaise),
                        style = BalajiText.Price,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = " / " + product.priceUnitLabel,
                        style = BalajiText.Metadata,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (product.hasDiscount) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = formatRupees(product.shownMrpPaise ?: 0L),
                            style = BalajiText.Mrp.copy(textDecoration = TextDecoration.LineThrough),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = when {
                        !product.available -> tr("Not available right now")
                        !product.isInStock -> tr("Out of stock")
                        product.isLowStock -> tr("Only a few left")
                        else -> tr("In stock")
                    },
                    style = BalajiText.Metadata,
                    color = when {
                        !canAdd -> MaterialTheme.colorScheme.error
                        product.isLowStock -> MaterialTheme.appColors.warning
                        else -> BrandGreenDeep
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Measured last, so the pill and its buttons always get their full touch
                    // targets and the label ellipsizes instead of squeezing them.
                    Text(
                        text = if (basketQtyBase > 0L) "${swipeQuantityLabel(product, basketQtyBase)} in basket"
                        else tr("Add to basket"),
                        style = BalajiText.Metadata,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    QuantityControl(
                        product = product,
                        quantityBase = quantityBase,
                        enabled = canAdd,
                        onIncrease = onIncrease,
                        onDecrease = onDecrease
                    )
                }

                // Its own line: sharing the row above crushed the label to one letter per line.
                if (product.quantityType == QuantityType.WEIGHTED) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onOpenWeighted, enabled = canAdd) {
                            Text(text = tr("Exact weight"), style = BalajiText.Metadata)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Quantity control for a card. A weighted product moves in its configured gram step and can be
 * entered exactly; a packed one moves in whole packs. Floor and ceiling come from the product row,
 * never from an assumption that everything is sold in ones.
 */
@Composable
private fun QuantityControl(
    product: Product,
    quantityBase: Long,
    enabled: Boolean,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit
) {
    val floor = swipeDefaultQuantity(product)
    val ceiling = swipeQuantityCeiling(product)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDecrease, enabled = enabled && quantityBase > floor) {
                    Text(text = "−", style = BalajiText.Quantity, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    text = swipeQuantityLabel(product, quantityBase),
                    style = BalajiText.Quantity,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(72.dp)
                )
                IconButton(onClick = onIncrease, enabled = enabled && quantityBase < ceiling) {
                    Text(text = "+", style = BalajiText.Quantity, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PackChip(
    label: String,
    selected: Boolean,
    inStock: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            BalajiDesign.CardBorder,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Text(
            text = label,
            style = BalajiText.Metadata,
            color = when {
                selected -> MaterialTheme.colorScheme.onPrimary
                !inStock -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ProductImageFallback(name: String) {
    Text(
        text = name.firstOrNull()?.uppercase() ?: "•",
        style = BalajiText.PageTitle,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    )
}

/** Visible Skip / Add / Undo controls, so the gesture is never the only way to act. */
@Composable
private fun SwipeActionBar(
    canAdd: Boolean,
    canSkip: Boolean,
    canUndo: Boolean,
    onAdd: () -> Unit,
    onSkip: () -> Unit,
    onUndo: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BalajiDesign.ScreenPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onSkip,
            enabled = canSkip,
            modifier = Modifier.height(BalajiDesign.PrimaryCtaHeight)
        ) {
            Icon(imageVector = Icons.Default.Close, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = tr("Skip"))
        }

        Button(
            onClick = onAdd,
            enabled = canAdd,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            // Horizontal padding down from the default 24dp: "Add to basket" plus the tick at the
            // default padding needs about 181dp and the slot is 169dp on a 384dp-wide phone, so the
            // label wrapped to two lines and the fixed-height button clipped the second one.
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .weight(1f)
                .height(BalajiDesign.PrimaryCtaHeight)
        ) {
            Icon(imageVector = Icons.Default.Check, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = tr("Add to basket"),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onUndo, enabled = canUndo) {
            Icon(
                imageVector = Icons.Default.Undo,
                contentDescription = tr("Undo last swipe"),
                tint = if (canUndo) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
        }
    }
}

@Composable
private fun BasketChip(count: Int, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ShoppingCart,
                contentDescription = tr("Basket"),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = count.toString(),
                style = BalajiText.Metadata,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun SwipeEmptyPanel(onBack: () -> Unit, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = tr("Nothing to show yet"),
            style = BalajiText.SectionTitle,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = tr("The store has no products available right now."),
            style = BalajiText.Body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onBack) { Text(tr("Back")) }
            Button(onClick = onRetry) {
                Icon(imageVector = Icons.Default.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("Try again"))
            }
        }
    }
}

@Composable
private fun SwipeFinishedPanel(onStartOver: () -> Unit, onOpenBasket: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = tr("That's everything"),
            style = BalajiText.PageTitle,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = tr("You have seen every product available for delivery."),
            style = BalajiText.Body,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onOpenBasket) { Text(tr("Go to basket")) }
            Button(onClick = onStartOver) {
                Icon(imageVector = Icons.Default.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text(tr("Start over"))
            }
        }
    }
}

/**
 * A one-shot status line: brand orange after a successful add (with Undo), neutral for anything
 * the customer needs to know but which did not change the basket (out of stock, a failed write).
 *
 * The text sits on [BrandOrangeContainer] in [BrandOrangeOnContainer] rather than in
 * [BrandOrangeDeep]: the banner copy is 12sp regular, which needs 4.5:1, and deep-on-container
 * measures 3.4:1. The pairing is the theme's own container/on-container couple.
 */
@Composable
private fun SwipeStatusBanner(
    message: String,
    positive: Boolean,
    onDismiss: () -> Unit,
    onUndo: (() -> Unit)?
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = BalajiDesign.ScreenPadding, vertical = 2.dp),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        color = if (positive) BrandOrangeContainer else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                style = BalajiText.Metadata,
                color = if (positive) BrandOrangeOnContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onUndo != null) {
                TextButton(onClick = onUndo) {
                    Text(text = tr("Undo"), style = BalajiText.Metadata, color = BrandOrangeOnContainer)
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = tr("Dismiss"),
                    tint = if (positive) BrandOrangeOnContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/** How far the card must travel before a release commits the swipe. */
private const val SWIPE_COMMIT_FRACTION = 0.28f
/** Maximum tilt at full drag distance; small enough to read the card, large enough to feel it. */
private const val SWIPE_MAX_ROTATION = 11f
