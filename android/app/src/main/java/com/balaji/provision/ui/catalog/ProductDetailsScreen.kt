package com.balaji.provision.ui.catalog

import com.balaji.provision.ui.components.formatSaving
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.balaji.provision.ui.coachmarks.coachMarkTarget
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.balaji.provision.domain.model.Cart
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.ProductVariantGroup
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.domain.model.formatRupees
import com.balaji.provision.domain.model.formatWeightGrams
import com.balaji.provision.domain.model.lineTotalPaise
import com.balaji.provision.ui.components.MoneyText
import com.balaji.provision.ui.components.OutlinedQuantityStepper
import com.balaji.provision.ui.components.ProductThumb
import com.balaji.provision.ui.components.ClosedPanelPlace
import com.balaji.provision.ui.components.ClosedStorePanel
import com.balaji.provision.ui.components.StatusPill
import com.balaji.provision.ui.components.StickyBottomBar
import com.balaji.provision.ui.components.WeightedQuantityDialog
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.components.rememberReduceMotion
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.BalajiText
import com.balaji.provision.ui.theme.appColors

/**
 * Product details with a pack-size selector.
 *
 * The screen is driven entirely by the real catalogue: [group] carries every
 * pack variant of one base product, each with its own price, stock and
 * availability. Selecting a pack swaps [selectedVariant], which re-renders the
 * price, pack label, stock pill and purchase controls. Each variant is its own
 * product row, so the cart already tracks packs independently.
 *
 * No wishlist, brand or rating data exists in this schema, so those rows are
 * omitted rather than faked. Invoices/bills are generated by the web admin app
 * only; this screen never creates or downloads one.
 */
@Composable
fun ProductDetailsScreen(
    group: ProductVariantGroup,
    cart: Cart,
    onBack: () -> Unit,
    onAddToCart: (productId: String, qtyBase: Long) -> Unit,
    onUpdateQuantity: (productId: String, qtyBase: Long) -> Unit,
    onRemoveFromCart: (productId: String) -> Unit,
    onOpenCart: () -> Unit = {},
    onShare: (() -> Unit)? = null,
    favouriteIds: Set<String> = emptySet(),
    onToggleFavourite: (productId: String) -> Unit = {},
    homeViewModel: com.balaji.provision.ui.home.HomeViewModel =
        androidx.hilt.navigation.compose.hiltViewModel(),
    stockAlertViewModel: StockAlertsViewModel =
        androidx.hilt.navigation.compose.hiltViewModel()
) {
    // Only read so the page can say honestly why checkout is paused. Browsing and adding to the
    // basket both keep working while the store is closed, which is what the panel below states.
    val homeState by homeViewModel.state.collectAsState()
    var selectedVariantId by remember(group.groupId) {
        mutableStateOf(group.defaultVariant.id)
    }
    val selected = group.variants.firstOrNull { it.id == selectedVariantId }
        ?: group.defaultVariant

    // Restock alert state follows the selected pack: each variant is its own product row.
    val stockAlertState by stockAlertViewModel.state.collectAsState()
    LaunchedEffect(selected.id) { stockAlertViewModel.load(selected.id) }

    val cartItemForSelected = cart.items.find { it.productId == selected.id }
    val isWeighted = selected.quantityType == QuantityType.WEIGHTED
    var showWeightDialog by remember { mutableStateOf(false) }
    var pendingQty by remember(selected.id) { mutableStateOf(selected.minQty) }

    // Entrance: the page reads as the tapped card expanding into place rather than as a new
    // screen cutting in. The image grows from the card's scale at the top edge, the content
    // column rises and fades in behind it, and the purchase bar lifts last - one staged
    // sequence, played once per navigation entry (not per variant switch), and reduced to
    // nothing when the platform asks for less motion. Navigation architecture, routes and
    // scroll restoration are untouched; this is presentation only.
    val reduceMotion = rememberReduceMotion()
    var entranceStarted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entranceStarted = true }
    fun entranceSpec(delayMillis: Int) = tween<Float>(
        durationMillis = if (reduceMotion) 0 else 350,
        delayMillis = if (reduceMotion) 0 else delayMillis,
        easing = FastOutSlowInEasing
    )
    val imageProgress by animateFloatAsState(
        targetValue = if (entranceStarted) 1f else 0f,
        animationSpec = entranceSpec(0),
        label = "productImageEntrance"
    )
    val contentProgress by animateFloatAsState(
        targetValue = if (entranceStarted) 1f else 0f,
        animationSpec = entranceSpec(90),
        label = "productContentEntrance"
    )
    val barProgress by animateFloatAsState(
        targetValue = if (entranceStarted) 1f else 0f,
        animationSpec = entranceSpec(170),
        label = "productBarEntrance"
    )

    if (showWeightDialog && isWeighted) {
        WeightedQuantityDialog(
            product = selected,
            currentQtyBaseGrams = cartItemForSelected?.qtyBase ?: selected.minQty,
            onDismiss = { showWeightDialog = false },
            onConfirmQtyGrams = { grams ->
                if (cartItemForSelected == null) {
                    onAddToCart(selected.id, grams)
                } else {
                    onUpdateQuantity(selected.id, grams)
                }
                showWeightDialog = false
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header: back, share/cart actions.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = tr("Back"))
            }
            Text(
                text = "Product details",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { onToggleFavourite(selected.id) }) {
                Icon(
                    imageVector = if (favouriteIds.contains(selected.id)) {
                        Icons.Filled.Favorite
                    } else {
                        Icons.Filled.FavoriteBorder
                    },
                    contentDescription = if (favouriteIds.contains(selected.id)) {
                        "Remove from favourites"
                    } else {
                        "Add to favourites"
                    },
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            if (onShare != null) {
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = tr("Share product"))
                }
            }
            CartAction(count = cart.items.size, onClick = onOpenCart)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            // The image grows down from the top edge - the card's own scale, expanding.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = imageProgress
                        val scale = 0.94f + 0.06f * imageProgress
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                    }
            ) {
                ProductImage(product = selected)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .graphicsLayer {
                        alpha = contentProgress
                        translationY = (1f - contentProgress) * 24.dp.toPx()
                    },
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Spacer(modifier = Modifier.height(6.dp))

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = selected.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = selected.packLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                PriceBlock(product = selected)

                ClosedStorePanel(
                    storeOpen = homeState.storeOpen,
                    place = ClosedPanelPlace.ProductDetails
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StockBlock(product = selected)
                    StatusPill(
                        text = "Cash on Delivery",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (group.hasMultipleVariants) {
                    PackSelector(
                        group = group,
                        selectedVariantId = selected.id,
                        onSelected = { variantId ->
                            selectedVariantId = variantId
                        }
                    )
                }

                if (!isWeighted && cartItemForSelected == null) {
                    QuantityBlock(
                        value = pendingQty,
                        canDecrease = pendingQty > selected.minQty,
                        canIncrease = pendingQty < selected.maxOrderQty,
                        onDecrease = {
                            pendingQty = (pendingQty - selected.stepQty)
                                .coerceAtLeast(selected.minQty)
                        },
                        onIncrease = {
                            pendingQty = (pendingQty + selected.stepQty)
                                .coerceAtMost(selected.maxOrderQty)
                        }
                    )
                }

                selected.description?.takeIf { it.isNotBlank() }?.let { description ->
                    DescriptionBlock(description = description)
                }

                AttributeBlock(product = selected)

                Surface(
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(
                            shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                            fill = MaterialTheme.colorScheme.primaryContainer
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Good to know",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Pay cash on delivery. The store confirms every order before packing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }

        PurchaseBar(
            product = selected,
            inCartQty = cartItemForSelected?.qtyBase,
            pendingQty = pendingQty,
            onAdd = { qty -> onAddToCart(selected.id, qty) },
            onUpdate = { newQty ->
                if (newQty <= 0) onRemoveFromCart(selected.id)
                else onUpdateQuantity(selected.id, newQty)
            },
            onChooseWeight = { showWeightDialog = true },
            stockAlertSubscribed = stockAlertState.productId == selected.id &&
                stockAlertState.subscribed,
            stockAlertBusy = stockAlertState.productId == selected.id &&
                (stockAlertState.loading || stockAlertState.saving),
            stockAlertError = stockAlertState.error?.takeIf {
                stockAlertState.productId == selected.id
            },
            onToggleStockAlert = { stockAlertViewModel.toggle(selected.id) },
            modifier = Modifier
                .graphicsLayer {
                    alpha = barProgress
                    translationY = (1f - barProgress) * 48.dp.toPx()
                }
                .coachMarkTarget("product-buy")
        )
    }
}

@Composable
private fun CartAction(count: Int, onClick: () -> Unit) {
    Box {
        IconButton(onClick = onClick) {
            Icon(
                Icons.Default.ShoppingCart,
                contentDescription = if (count > 0) "Open cart, $count items" else "Open cart"
            )
        }
        if (count > 0) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
            ) {
                Text(
                    text = if (count > 9) "9+" else count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
    }
}

/**
 * Shown while the pack group is being resolved from the live catalogue (for
 * example after a cold start deep-linked straight into a product).
 */
@Composable
fun ProductDetailsLoading(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = tr("Back"))
            }
            Text("Product", style = MaterialTheme.typography.titleMedium)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProductImage(product: Product) {
    // The label is resolved outside the semantics lambda because tr() is a composable call and
    // the lambda is not.
    val images = product.galleryImages
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                // Soft wash instead of a flat grey slab: the hero fades into the page and
                // frames the branded medallion shown when a product has no photo.
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.10f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .aspectRatio(1.25f),
        contentAlignment = Alignment.Center
    ) {
        if (images.size <= 1) {
            GalleryImage(
                product = product,
                imageUrl = images.firstOrNull(),
                description = tr("Image of ${product.name}")
            )
        } else {
            key(product.id, images.size) {
                val pagerState = rememberPagerState(pageCount = { images.size })
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    GalleryImage(
                        product = product,
                        imageUrl = images[page],
                        description = tr("Image ${page + 1} of ${images.size} of ${product.name}")
                    )
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                        .clearAndSetSemantics {
                            contentDescription =
                                "Image ${pagerState.currentPage + 1} of ${images.size}"
                        },
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    images.indices.forEach { index ->
                        val selected = pagerState.currentPage == index
                        Box(
                            modifier = Modifier
                                .size(if (selected) 8.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
                                    }
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryImage(
    product: Product,
    imageUrl: String?,
    description: String
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ProductThumb(
            name = product.name,
            imageUrl = imageUrl,
            shape = RoundedCornerShape(BalajiDesign.RadiusHero),
            wholePhoto = true,
            modifier = Modifier
                .padding(16.dp)
                .fillMaxHeight()
                .aspectRatio(1f)
                .clearAndSetSemantics {
                    contentDescription = description
                }
        )
    }
}


/**
 * The saving, stated in money. A percentage is a sum the customer has to do; the rupee figure
 * comes straight from the two server prices. Null when there is no saving.
 */
internal fun savingsChipLabel(mrpPaise: Long?, pricePaise: Long): String? {
    val list = mrpPaise ?: return null
    val saved = list - pricePaise
    if (saved <= 0L) return null
    return formatSaving(saved)
}

@Composable
private fun PriceBlock(product: Product) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MoneyText(
            text = formatRupees(product.shownPricePaise),
            style = BalajiText.Price.copy(fontSize = 22.sp, lineHeight = 27.sp),
            color = MaterialTheme.colorScheme.onSurface
        )
        if (product.hasDiscount) {
            Text(
                text = formatRupees(product.shownMrpPaise!!),
                style = BalajiText.Mrp.copy(textDecoration = TextDecoration.LineThrough),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 2.dp)
            )
            val savings = savingsChipLabel(product.shownMrpPaise, product.shownPricePaise)
            if (savings != null) {
                // Green, not orange: orange means "press this to buy" in this app, and a saving is
                // a fact about the price, not an action.
                Surface(
                    shape = RoundedCornerShape(BalajiDesign.RadiusSmall),
                    color = MaterialTheme.appColors.successContainer,
                    modifier = Modifier.padding(bottom = 3.dp)
                ) {
                    Text(
                        text = savings,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.appColors.onSuccessContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Text(
            text = perUnitLabel(product),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 3.dp)
        )
    }
}

@Composable
private fun StockBlock(product: Product) {
    when {
        !product.isInStock -> StatusPill(
            text = "Out of stock",
            icon = Icons.Default.Warning,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        )
        product.isLowStock -> StatusPill(
            text = "Only a few left",
            icon = Icons.Default.Warning,
            containerColor = MaterialTheme.appColors.warningContainer,
            contentColor = MaterialTheme.appColors.onWarningContainer
        )
        else -> StatusPill(
            text = "In stock",
            icon = Icons.Default.CheckCircle,
            containerColor = MaterialTheme.appColors.successContainer,
            contentColor = MaterialTheme.appColors.onSuccessContainer
        )
    }
}

/**
 * Pack-size selector. Selected pack is orange. Unavailable packs stay
 * selectable so customers can inspect them, but purchase controls disable.
 */
@Composable
private fun PackSelector(
    group: ProductVariantGroup,
    selectedVariantId: String,
    onSelected: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Pack size",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            group.variants.forEach { variant ->
                val selected = variant.id == selectedVariantId
                Surface(
                    onClick = { onSelected(variant.id) },
                    shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                    color = Color.Transparent,
                    // The selected pack keeps its orange outline because that border says which
                    // pack is chosen; the others trade the grey hairline for the liquid rim.
                    border = if (selected) {
                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        null
                    },
                    modifier = Modifier.liquidGlass(
                        shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                        fill = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = variant.packLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) {
                                MaterialTheme.appColors.accentText
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        if (variant.hasDiscount) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${formatRupees(variant.shownPricePaise)}${perUnitLabel(variant)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = formatRupees(variant.shownMrpPaise!!),
                                    style = MaterialTheme.typography.labelSmall.copy(textDecoration = TextDecoration.LineThrough),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            Text(
                                text = "${formatRupees(variant.shownPricePaise)}${perUnitLabel(variant)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!variant.isInStock) {
                            Text(
                                text = "Out of stock",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = "${group.variants.size} pack sizes available",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun QuantityBlock(
    value: Long,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "Quantity",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        OutlinedQuantityStepper(
            value = value,
            onDecrease = onDecrease,
            onIncrease = onIncrease,
            decreaseContentDescription = "Decrease quantity",
            increaseContentDescription = "Increase quantity",
            canDecrease = canDecrease,
            canIncrease = canIncrease
        )
    }
}

@Composable
private fun DescriptionBlock(description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Description",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Existing catalogue attributes, shown only when present. */
@Composable
private fun AttributeBlock(product: Product) {
    val rows = buildList {
        add(
            "Unit" to when (product.quantityType) {
                QuantityType.WEIGHTED -> "Sold by weight"
                QuantityType.PACKED -> product.unitLabel
            }
        )
        if (product.quantityType == QuantityType.WEIGHTED) {
            add("Minimum" to formatWeightGrams(product.minQty))
            if (product.maxQty != null) {
                add("Maximum" to formatWeightGrams(product.maxQty))
            }
        }
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                fill = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            ),
        colors = CardDefaults.cardColors(
            containerColor = Color.Transparent
        ),
        shape = RoundedCornerShape(BalajiDesign.RadiusControl)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            rows.forEach { (label, value) ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

/**
 * Sticky purchase bar: orange ADD for packed goods, weight chooser for weighted
 * goods, and a stepper once the pack is in the basket. Out-of-stock packs
 * disable the whole bar.
 */
@Composable
private fun PurchaseBar(
    product: Product,
    inCartQty: Long?,
    pendingQty: Long,
    onAdd: (Long) -> Unit,
    onUpdate: (Long) -> Unit,
    onChooseWeight: () -> Unit,
    stockAlertSubscribed: Boolean,
    stockAlertBusy: Boolean,
    stockAlertError: String?,
    onToggleStockAlert: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inCart = inCartQty != null
    val haptics = LocalHapticFeedback.current
    val quantity = inCartQty ?: pendingQty
    val addToCartLabel = tr("Add ${product.name}, ${product.packLabel}, to cart")

    StickyBottomBar(modifier = modifier) {
        if (inCart) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "In cart · ${formatRupees(lineTotalPaise(product.pricePaise, product.priceBasisQty, quantity))}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (product.quantityType == QuantityType.WEIGHTED) {
                        formatWeightGrams(quantity)
                    } else {
                        "$quantity ${product.unitLabel}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.appColors.accentText
                )
            }
            OutlinedQuantityStepper(
                value = inCartQty ?: product.minQty,
                onDecrease = {
                    onUpdate((inCartQty ?: product.minQty) - product.stepQty)
                },
                onIncrease = {
                    onUpdate(
                        ((inCartQty ?: product.minQty) + product.stepQty)
                            .coerceAtMost(product.maxOrderQty)
                    )
                },
                decreaseContentDescription = "Decrease quantity of ${product.name}",
                increaseContentDescription = "Increase quantity of ${product.name}",
                canIncrease = (inCartQty ?: 0L) < product.maxOrderQty
            )
        } else {
            when {
                !product.isInStock -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = onToggleStockAlert,
                            enabled = !stockAlertBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (stockAlertSubscribed) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                contentColor = if (stockAlertSubscribed) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimary
                                }
                            )
                        ) {
                            if (stockAlertBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = if (stockAlertSubscribed) {
                                        Icons.Default.NotificationsActive
                                    } else {
                                        Icons.Default.NotificationsNone
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (stockAlertSubscribed) {
                                        "You'll be notified · tap to cancel"
                                    } else {
                                        "Notify me when back in stock"
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                        if (stockAlertError != null) {
                            Text(
                                text = stockAlertError,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                product.quantityType == QuantityType.WEIGHTED -> Button(
                    onClick = onChooseWeight,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        Icons.Default.Scale,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Choose weight", style = MaterialTheme.typography.labelLarge)
                }

                else -> Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAdd(pendingQty)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(BalajiDesign.PrimaryCtaHeight)
                        .clearAndSetSemantics {
                            contentDescription = addToCartLabel
                        },
                    shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    // The amount on the button is the line the customer is about to create, from
                    // the same server price the bill will use - never a rounded guess.
                    Text(
                        text = "Add to Cart · " + formatRupees(
                            lineTotalPaise(product.pricePaise, product.priceBasisQty, quantity)
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun perUnitLabel(product: Product): String = when (product.quantityType) {
    QuantityType.WEIGHTED -> when (product.shownQty) {
        1000L -> "/ kg"
        else -> "/ ${formatWeightGrams(product.shownQty)}"
    }
    QuantityType.PACKED -> "/ ${product.unitLabel}"
}
