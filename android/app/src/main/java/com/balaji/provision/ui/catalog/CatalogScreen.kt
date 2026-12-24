package com.balaji.provision.ui.catalog

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.balaji.provision.ui.coachmarks.coachMarkTarget
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.ProductVariantGroup
import com.balaji.provision.domain.model.formatRupees
import com.balaji.provision.ui.components.MiniCartBar
import com.balaji.provision.ui.components.basketPreview
import com.balaji.provision.ui.components.NAV_PILL_RESERVE_DP
import com.balaji.provision.ui.components.navPillReserve
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.hilt.navigation.compose.hiltViewModel
import com.balaji.provision.ui.cart.CartViewModel
import com.balaji.provision.ui.components.EmptyState
import com.balaji.provision.ui.components.ErrorState
import com.balaji.provision.ui.components.InlineLoader
import com.balaji.provision.ui.components.ProductGridCard
import com.balaji.provision.ui.components.ProductGridCardSkeleton
import com.balaji.provision.ui.components.StoreSearchBar
import com.balaji.provision.ui.components.TextButton
import com.balaji.provision.ui.components.WeightedQuantityDialog
import com.balaji.provision.ui.components.liquidGlass
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.appColors

enum class SortOption(val label: String, val shortLabel: String) {
    DEFAULT("Default", "Sort"),
    NAME("Name: A to Z", "A–Z"),
    PRICE_LOW("Price: Low to High", "Price ↑"),
    PRICE_HIGH("Price: High to Low", "Price ↓")
}

/**
 * Grid state for the catalogue list.
 *
 * Sorting reorders the grid underneath the scroll offset the customer has
 * already scrolled to, so the item that is now first can be left off-screen and
 * the sort looks like it did nothing. The list therefore returns to the top
 * whenever the sort changes. Re-keyed on the sort alone: scrolling, cart
 * changes and the in-stock filter must not yank the list back up.
 *
 * Coming back from a product starts the effect again with the same sort. The sort already
 * applied is therefore saved beside the scroll position, and only a different one scrolls.
 */
@Composable
fun rememberCatalogueGridState(sortOption: SortOption): LazyGridState {
    val state = rememberLazyGridState()
    var appliedSort by rememberSaveable { mutableStateOf(sortOption) }
    LaunchedEffect(sortOption) {
        if (sortOption != appliedSort) {
            appliedSort = sortOption
            state.scrollToItem(0)
        }
    }
    return state
}

/**
 * The catalogue grid's rows: **one entry per pack**, then sorted.
 *
 * A grouped product is several SKUs with its own price, stock and ADD control, so the listing
 * flattens the groups instead of showing one card per product and hiding the other pack sizes
 * behind a summary line. The in-stock filter therefore applies per pack too: a group with one
 * pack in stock and one out contributes a single row, not a row that claims both.
 *
 * The home rails still collapse a group behind one card and its `packSummary`
 * (see `HorizontalProductCard`); only this listing is flat.
 */
fun List<ProductVariantGroup>.listingProducts(
    sortOption: SortOption,
    inStockOnly: Boolean
): List<Product> {
    val allPacks = flatMap { it.variants }
    val visible = if (inStockOnly) allPacks.filter { it.isInStock } else allPacks
    return when (sortOption) {
        SortOption.DEFAULT -> visible
        SortOption.NAME -> visible.sortedBy { it.name.lowercase() }
        SortOption.PRICE_LOW -> visible.sortedBy { it.pricePaise }
        SortOption.PRICE_HIGH -> visible.sortedByDescending { it.pricePaise }
    }
}

/**
 * Product listing: back navigation, category title, search, sort/filter
 * controls and a two-column grid. Data comes from the live catalogue; the only
 * local operations are sorting and hiding out-of-stock packs.
 */
@Composable
fun CatalogScreen(
    viewModel: ProductViewModel,
    cartViewModel: CartViewModel,
    categoryId: String,
    focusSearch: Boolean,
    initialQuery: String = "",
    onBack: () -> Unit,
    onNavigateToCart: () -> Unit = {},
    onNavigateToProduct: (productId: String) -> Unit = {},
    /** Opens the "Request an item" screen; when null the empty state offers Clear search. */
    onRequestItem: (() -> Unit)? = null,
    recentSearchesViewModel: RecentSearchesViewModel = hiltViewModel()
) {
    val categories by viewModel.categories.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val groups by viewModel.variantGroups.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val error by viewModel.error.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val recentSearches by recentSearchesViewModel.searches.collectAsState()
    val focusManager = LocalFocusManager.current
    val cart by cartViewModel.cart.collectAsState()
    val cartQuote by cartViewModel.quote.collectAsState()

    val targetCategory = categoryId.takeIf { it.isNotBlank() && it != "all" }
    // The category can now also be switched from the chip row below. Keep that choice
    // across a trip to a product and back, like the typed query.
    var entryCategory by rememberSaveable(targetCategory) { mutableStateOf(targetCategory) }

    // The query typed on this screen survives a trip to a product and back; the
    // shared view model is re-seeded from it instead of being reset to the
    // navigation argument every time the screen re-enters.
    var entryQuery by rememberSaveable(targetCategory, initialQuery) { mutableStateOf(initialQuery) }
    fun updateQuery(query: String) {
        entryQuery = query
        viewModel.setSearchQuery(query)
    }

    /** A search is worth keeping once the customer acts on it, not while they are typing it. */
    fun keepSearch() {
        if (entryQuery.isNotBlank()) recentSearchesViewModel.remember(entryQuery)
    }

    var searchOpen by rememberSaveable { mutableStateOf(focusSearch) }
    var sortOption by rememberSaveable { mutableStateOf(SortOption.DEFAULT) }
    var inStockOnly by rememberSaveable { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var filterMenuOpen by remember { mutableStateOf(false) }
    var weightDialogProduct by remember { mutableStateOf<Product?>(null) }

    // A new listing destination owns its category and search state. Passing the
    // query through navigation keeps the pinned catalogue search real: results
    // are filtered from the live catalogue instead of being a decorative field.
    LaunchedEffect(targetCategory, initialQuery, focusSearch) {
        if (viewModel.selectedCategory.value != entryCategory) {
            viewModel.selectCategory(entryCategory)
        }
        viewModel.setSearchQuery(entryQuery)
        searchOpen = focusSearch || entryQuery.isNotBlank()
    }

    weightDialogProduct?.let { product ->
        val current = cart.items.find { it.productId == product.id }?.qtyBase
        WeightedQuantityDialog(
            product = product,
            currentQtyBaseGrams = current ?: product.minQty,
            onDismiss = { weightDialogProduct = null },
            onConfirmQtyGrams = { grams ->
                cartViewModel.updateQuantity(product.id, grams)
                weightDialogProduct = null
            }
        )
    }

    val categoryName = remember(categories, entryCategory) {
        categories.firstOrNull { it.id == entryCategory }?.name
    }
    val title = when {
        entryCategory == null -> "All products"
        else -> categoryName ?: "Products"
    }

    // One card per pack. See [listingProducts] for why the groups are flattened here and not
    // on the home rails.
    val visibleProducts = remember(groups, sortOption, inStockOnly) {
        groups.listingProducts(sortOption = sortOption, inStockOnly = inStockOnly)
    }

    val gridState = rememberCatalogueGridState(sortOption)

    // Read once, above the content switch: the empty state shrinks itself when the keyboard
    // steals half the screen, and it cannot see this value from inside the `when` arms.
    // Derived, so the screen is composed twice while the keyboard slides and not on every frame.
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val imeVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }

    val cartItems = remember(cart.items) { cart.items.associateBy { it.productId } }
    // One instance each, so adding one item draws one card again and not the whole grid.
    val latestKeepSearch by rememberUpdatedState { keepSearch() }
    val latestOpenProduct by rememberUpdatedState(onNavigateToProduct)
    val openProduct = remember {
        { product: Product ->
            latestKeepSearch()
            latestOpenProduct(product.id)
        }
    }
    val addProduct = remember(cartViewModel) {
        { product: Product ->
            latestKeepSearch()
            cartViewModel.addItem(product.id, product.minQty)
        }
    }
    val increaseProduct = remember(cartViewModel) {
        { product: Product, qty: Long ->
            cartViewModel.updateQuantity(
                product.id,
                (qty + product.stepQty).coerceAtMost(product.maxOrderQty)
            )
        }
    }
    val decreaseProduct = remember(cartViewModel) {
        { product: Product, qty: Long ->
            cartViewModel.updateQuantity(product.id, qty - product.stepQty)
        }
    }
    val weighProduct = remember {
        { product: Product ->
            latestKeepSearch()
            weightDialogProduct = product
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header: back, title, search.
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
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { searchOpen = !searchOpen },
                modifier = Modifier.coachMarkTarget("catalog-search")
            ) {
                Icon(
                    Icons.Default.Search,
                    contentDescription = if (searchOpen) "Hide search" else "Search products",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (searchOpen || searchQuery.isNotBlank()) {
            StoreSearchBar(
                // This screen's own copy: reading the text back through the view model is a frame
                // late, and that drops letters typed fast.
                query = entryQuery,
                onQueryChange = { updateQuery(it) },
                onSearch = {
                    keepSearch()
                    focusManager.clearFocus()
                },
                autoFocus = focusSearch && entryQuery.isBlank(),
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
            // Only while the keyboard is up: after that the products need the room.
            if (imeVisible && entryQuery.isBlank() && recentSearches.isNotEmpty()) {
                RecentSearches(
                    searches = recentSearches,
                    onSelect = { search ->
                        updateQuery(search)
                        keepSearch()
                        focusManager.clearFocus()
                    },
                    onClear = recentSearchesViewModel::clear
                )
            }
        }

        // Category chips: switch aisle without going back to the Categories tab.
        if (categories.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                item(key = "chip_all") {
                    CategoryChip(
                        label = "All",
                        selected = entryCategory == null,
                        onClick = {
                            entryCategory = null
                            viewModel.selectCategory(null)
                        }
                    )
                }
                categories.forEach { category ->
                    item(key = "chip_${category.id}") {
                        CategoryChip(
                            label = category.name,
                            selected = entryCategory == category.id,
                            onClick = {
                                entryCategory = category.id
                                viewModel.selectCategory(category.id)
                            }
                        )
                    }
                }
            }
        }

        // Sort / filter / availability row.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                ControlPill(
                    icon = Icons.Default.SwapVert,
                    // Keep the chosen order visible ("Price ↑") instead of hiding it behind
                    // the generic "Sort" label after every selection.
                    label = sortOption.shortLabel,
                    onClick = { sortMenuOpen = true },
                    active = sortOption != SortOption.DEFAULT
                )
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false }
                ) {
                    SortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    option.label,
                                    fontWeight = if (option == sortOption) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    }
                                )
                            },
                            onClick = {
                                sortOption = option
                                sortMenuOpen = false
                            }
                        )
                    }
                }
            }

            Box {
                ControlPill(
                    icon = Icons.Default.Tune,
                    label = "Filter",
                    onClick = { filterMenuOpen = true },
                    active = inStockOnly
                )
                DropdownMenu(
                    expanded = filterMenuOpen,
                    onDismissRequest = { filterMenuOpen = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("In stock only") },
                        trailingIcon = {
                            if (inStockOnly) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.appColors.success
                                )
                            }
                        },
                        onClick = {
                            inStockOnly = !inStockOnly
                            filterMenuOpen = false
                        }
                    )
                }
            }

            val inStockCount = remember(groups) {
                // Counted per pack, not per group: the grid now lists every pack.
                groups.flatMap { it.variants }.count { it.isInStock }
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable { inStockOnly = !inStockOnly },
                horizontalArrangement = Arrangement.End
            ) {
                Surface(
                    shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                    color = if (inStockOnly) {
                        MaterialTheme.appColors.successContainer
                    } else {
                        MaterialTheme.appColors.successContainer.copy(alpha = 0.6f)
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .padding(0.dp)
                        ) {
                            Surface(
                                color = MaterialTheme.appColors.success,
                                shape = CircleShape,
                                modifier = Modifier.fillMaxSize()
                            ) {}
                        }
                        Text(
                            text = "In stock ($inStockCount)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.appColors.onSuccessContainer,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            // The handoff is a crossfade inside one container: the skeleton grid and the real
            // grid use the same columns, spacing and content padding, so rows land in the same
            // cells and neither the scroll position nor the geometry jumps when data arrives.
            // A failed request never reaches the skeleton arm - the error state replaces it
            // outright, so a placeholder cannot sit there looking like it is still loading.
            val showingSkeleton = isLoading && groups.isEmpty()
            when {
                error != null && groups.isEmpty() && !showingSkeleton -> ErrorState(
                    message = error.orEmpty(),
                    onAction = { viewModel.loadData() }
                )

                visibleProducts.isEmpty() && !showingSkeleton -> BoxWithConstraints(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            // Scrollable and centred: with the keyboard open the content area is
                            // shorter than this block. A centred Box clipped it to its middle and
                            // the customer saw an icon with no explanation. heightIn(min = the
                            // viewport) lets Arrangement.Center work on a short screen while the
                            // scroll keeps a tall block reachable.
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = maxHeight)
                            // The navigation pill floats over the window; without this reserve it
                            // covered the "Clear search" button. The pill is hidden while the
                            // keyboard is up, and reserving 84 dp in a 200 dp content area only
                            // pushed the button back under the keyboard.
                            .padding(bottom = if (imeVisible) 0.dp else navPillReserve())
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        EmptyState(
                            icon = Icons.Default.SearchOff,
                            title = "No items found",
                            message = when {
                                searchQuery.isNotBlank() && entryCategory == null && onRequestItem != null ->
                                    "We could not find \"$searchQuery\". Check the spelling, or ask us to stock it."
                                searchQuery.isNotBlank() && entryCategory == null ->
                                    "We could not find \"$searchQuery\" in the store."
                                searchQuery.isNotBlank() ->
                                    "We could not find \"$searchQuery\" in this category."
                                inStockOnly ->
                                    "Everything in this category is out of stock right now."
                                else -> "There are no items in this category right now."
                            },
                            actionLabel = when {
                                searchQuery.isNotBlank() && entryCategory == null && onRequestItem != null ->
                                    "Request this item"
                                searchQuery.isNotBlank() -> "Clear search"
                                else -> null
                            },
                            onAction = when {
                                searchQuery.isNotBlank() && entryCategory == null && onRequestItem != null ->
                                    onRequestItem
                                searchQuery.isNotBlank() -> {
                                    { updateQuery("") }
                                }
                                else -> null
                            },
                            compact = imeVisible
                        )
                    }
                }

                else -> Crossfade(
                    targetState = showingSkeleton,
                    animationSpec = tween(
                        durationMillis = BalajiDesign.Motion.NumberSlide,
                        easing = FastOutSlowInEasing
                    ),
                    label = "catalogueHandoff"
                ) { skeleton ->
                    if (skeleton) {
                        LazyVerticalGrid(
                            state = rememberLazyGridState(),
                            columns = GridCells.Fixed(
                                (LocalConfiguration.current.screenWidthDp / 170).coerceIn(2, 5)
                            ),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = if (!imeVisible) navPillReserve() else 24.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(8, key = { "skeleton_$it" }) {
                                ProductGridCardSkeleton()
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(
                        // 2 on phones, more on tablets, instead of two giant cards.
                        (LocalConfiguration.current.screenWidthDp / 170).coerceIn(2, 5)
                    ),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        // The basket bar is laid out in the column below this grid, so only the
                        // floating pill can cover the last row - and only while the basket is
                        // empty, the bar is not being drawn, and the pill itself is visible.
                        bottom = if (cart.items.isEmpty() && !imeVisible) navPillReserve() else 24.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        visibleProducts,
                        key = { it.id },
                        contentType = { "product" }
                    ) { product ->
                        val cartItem = cartItems[product.id]
                        ProductGridCard(
                            product = product,
                            cartItem = cartItem,
                            onOpenDetails = { openProduct(product) },
                            onAdd = { addProduct(product) },
                            onIncrease = { cartItem?.let { increaseProduct(product, it.qtyBase) } },
                            onDecrease = { cartItem?.let { decreaseProduct(product, it.qtyBase) } },
                            onWeight = { weighProduct(product) }
                        )
                    }
                    } // end real grid branch
                } // end else branch
                } // end skeleton / data crossfade
            } // end when
        } // end content box

        val basketHint = cartQuote
            ?.takeIf { q -> q.lines.count { !it.isFreeItem } == cart.items.size }
            ?.let { q ->
                when {
                    q.deliveryFeePaise <= 0L -> "Free delivery unlocked"
                    q.amountToFreeDelivery > 0L ->
                        "Add ${formatRupees(q.amountToFreeDelivery)} more for free delivery"
                    else -> null
                }
            }
        // The bar takes layout height, not overlay space. With the keyboard open the catalogue
        // area collapsed to about 80 dp - less than the empty state - so the customer saw an
        // icon and nothing else. Typing is not the moment for a basket shortcut.
        if (!imeVisible) {
            MiniCartBar(
                itemCount = cart.items.size,
                // Not from this screen's list, which only holds the category being viewed.
                preview = remember(cart.items, groups) {
                    basketPreview(cart.items, cartViewModel::findProduct)
                },
                detail = basketHint,
                onClick = onNavigateToCart,
                // Lifted clear of the floating pill, which is drawn over the whole window and would
                // otherwise cover the running total.
                modifier = Modifier.padding(bottom = NAV_PILL_RESERVE_DP.dp)
            )
        }
    }
}

/** What this customer looked for before, one tap away while the search box is empty. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSearches(
    searches: List<String>,
    onSelect: (String) -> Unit,
    onClear: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Recent searches",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            val clearLabel = tr("Clear recent searches")
            TextButton(
                onClick = onClear,
                modifier = Modifier.semantics { contentDescription = clearLabel }
            ) {
                Text("Clear")
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            searches.forEach { search ->
                AssistChip(
                    onClick = { onSelect(search) },
                    label = {
                        // The customer's own words, shown as typed.
                        Text(
                            search,
                            localize = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Default.History,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize)
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(BalajiDesign.RadiusPill),
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun ControlPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    active: Boolean = false
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(BalajiDesign.RadiusPill),
        color = Color.Transparent,
        // Active keeps its orange outline because that border is state, not decoration; the
        // inactive pill drops its grey hairline for the liquid rim, which carries the same
        // definition with a highlight along the top edge.
        border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.liquidGlass(
            shape = RoundedCornerShape(BalajiDesign.RadiusPill),
            fill = if (active) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) {
                    MaterialTheme.appColors.accentText
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}
