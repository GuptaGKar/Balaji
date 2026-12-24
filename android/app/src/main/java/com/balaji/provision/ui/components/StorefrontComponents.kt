package com.balaji.provision.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BakeryDining
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingBasket
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.Category
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.BalajiText
import com.balaji.provision.ui.theme.appColors
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

/**
 * Storefront building blocks modelled on the Balaji reference design:
 * pill-shaped search, orange action pills, compact product cards, category
 * tiles and the free-delivery progress block. All data comes from the live
 * catalogue; nothing here invents discounts or availability.
 */

/** Search pill used on Home (read-only) and on listing screens (editable). */
@Composable
fun StoreSearchBar(
    modifier: Modifier = Modifier,
    query: String? = null,
    onQueryChange: ((String) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    /** The keyboard's Search key. The results are already on screen, so it only confirms them. */
    onSearch: () -> Unit = {},
    placeholder: String = "Search for milk, atta, snacks…",
    autoFocus: Boolean = false,
    trailing: @Composable (() -> Unit)? = null
) {
    val editable = query != null && onQueryChange != null
    val focusRequester = remember { FocusRequester() }

    // Once per visit: coming back from a product must not open the keyboard over the list again.
    var focusTaken by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(autoFocus) {
        if (autoFocus && editable && !focusTaken) {
            focusTaken = true
            runCatching { focusRequester.requestFocus() }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (!editable && onClick != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusControl),
                fill = MaterialTheme.colorScheme.surface
            ),
        shape = RoundedCornerShape(BalajiDesign.RadiusControl),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            if (editable) {
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isNullOrEmpty()) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query.orEmpty(),
                        onValueChange = { value -> onQueryChange?.invoke(value) },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                            fontFamily = MaterialTheme.typography.bodyMedium.fontFamily
                        ),
                        // The default cursor is black, which is invisible in the dark theme.
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                    if (!query.isNullOrEmpty()) {
                        IconButton(
                            onClick = { onQueryChange?.invoke("") },
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(20.dp)
                        ) {
                            Icon(
                                Icons.Default.Clear,
                                contentDescription = tr("Clear search"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            } else {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (trailing != null) {
                trailing()
            } else {
                Icon(
                    Icons.Default.Mic,
                    contentDescription = tr("Voice search"),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Compact orange action pill.
 *
 * Only the weighted "Choose weight" entry still uses it. Packed products use
 * [AnimatedAddQuantityControl], which owns the ADD-to-stepper language; keeping two ADD buttons
 * that animate differently is how a list ends up feeling broken in one rail and fine in another.
 * The hit box is 40 dp tall inside a 48 dp row - the reference mockup's 32 dp pill was measured
 * and is below the accessibility floor this app holds to.
 */
@Composable
fun AddPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String = "ADD",
    /** Horizontal inset behind the label; narrow cards pass less so price and pill share a line. */
    inset: Dp = 16.dp
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(BalajiDesign.ControlHeight),
        shape = RoundedCornerShape(BalajiDesign.RadiusPill),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = inset,
            vertical = 0.dp
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp
        )
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * The one purchasing control on a product card.
 *
 * Where it sits is decided by the card, not here: the reference board shows ADD to the right of
 * the price, and both cards follow that while the line is not in the basket. Once the line
 * exists the control becomes the stepper, and a stepper cannot share that line - it needs about
 * 124 dp where a 148 dp rail card has 128 dp of content, so the price column measured zero and
 * the amount vanished the moment the customer tapped ADD. Cards therefore give the stepper a
 * row of its own under the price and keep a pill (ADD, or the weighted item's "Edit") beside it,
 * where there is room for it. This function only renders; the placement is the card's decision.
 *
 * @param narrow true on a rail or grid card, where the weighted item's label has to stay "ADD" -
 *   "Choose weight" is the honest wording and the details screen uses it, but at 148 dp it
 *   ellipsises. The picker opens either way, which is the part the customer is relying on.
 */
@Composable
internal fun ProductPurchaseControl(
    product: Product,
    cartItem: CartItem?,
    weighted: Boolean,
    onAdd: () -> Unit,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    onWeight: (() -> Unit)?,
    modifier: Modifier = Modifier,
    narrow: Boolean = false
) {
    // A narrow card's line is 128 dp wide; at the default 18 dp inset the ADD pill measured
    // 63 dp and left a seven-glyph price nowhere to stand. The inset shrinks only here, so the
    // pill still reads as a pill (20 dp of padding around the label) without stealing the price's
    // half of the row. Touch size is unaffected: the outer box keeps [BalajiDesign.MinTouchTarget].
    val pillInset = if (narrow) 10.dp else 18.dp
    Box(
        modifier = modifier.height(BalajiDesign.MinTouchTarget),
        contentAlignment = Alignment.CenterEnd
    ) {
        if (weighted) {
            AddPill(
                onClick = { onWeight?.invoke() ?: onAdd() },
                enabled = product.isInStock,
                label = when {
                    cartItem != null -> "Edit"
                    narrow -> "ADD"
                    else -> "Choose weight"
                },
                inset = pillInset
            )
        } else {
            AnimatedAddQuantityControl(
                quantityBase = cartItem?.qtyBase ?: 0L,
                stepQty = product.stepQty,
                onAdd = onAdd,
                onIncrement = onIncrease,
                onDecrement = onDecrease,
                productName = product.name,
                enabled = product.isInStock,
                canIncrease = (cartItem?.qtyBase ?: 0L) + product.stepQty <= product.maxOrderQty,
                inset = pillInset
            )
        }
    }
}

/**
 * The stepper for a line that already exists in the basket.
 *
 * This is what the cart uses instead of [AnimatedAddQuantityControl], and the difference is
 * meaning, not style: on a browse card the control moves between "not in the basket" and "in the
 * basket", while a cart row only ever changes a quantity - collapsing to ADD at the bottom of a
 * cart would offer to re-add the line the customer just removed.
 */
@Composable
fun OutlinedQuantityStepper(
    value: Long,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    decreaseContentDescription: String,
    increaseContentDescription: String,
    modifier: Modifier = Modifier,
    canDecrease: Boolean = true,
    canIncrease: Boolean = true
) {
    Surface(
        modifier = modifier
            .height(BalajiDesign.ControlHeight)
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                fill = MaterialTheme.colorScheme.surface
            ),
        shape = RoundedCornerShape(BalajiDesign.RadiusPill),
        color = Color.Transparent,
        // The orange hairline says "this is the quantity control"; it stays over the rim.
        border = BorderStroke(
            BalajiDesign.CardBorder,
            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            IconButton(
                onClick = onDecrease,
                enabled = canDecrease,
                modifier = Modifier.size(BalajiDesign.MinTouchTarget)
            ) {
                Icon(
                    Icons.Default.Remove,
                    contentDescription = decreaseContentDescription,
                    tint = if (canDecrease) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = value.toString(),
                style = BalajiText.Quantity,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 24.dp)
            )
            IconButton(
                onClick = onIncrease,
                enabled = canIncrease,
                modifier = Modifier.size(BalajiDesign.MinTouchTarget)
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = increaseContentDescription,
                    tint = if (canIncrease) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    },
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * The price size on a narrow browse card.
 *
 * The card puts the price and the ADD pill on one 128 dp line, and a seven-glyph price
 * ("₹249.99") already takes about 74 dp of it at 17 sp. Past that the two collide, so the price
 * steps down a size rather than being ellipsised - hiding a digit of the amount the customer is
 * asked to pay is not an option. Amounts at or below seven glyphs keep the standard [BalajiText.Price].
 */
internal fun priceStyleFor(priceLabel: String): TextStyle = when {
    // Device pass: "₹120.00" (7 glyphs) at 17sp still lost its final digit beside the ADD
    // pill on a 148 dp rail card. The price column has ~66-70 dp there, so step the size down
    // one notch earlier and keep the whole amount visible rather than ellipsising a digit.
    priceLabel.length >= 9 -> BalajiText.Price.copy(fontSize = 12.sp, lineHeight = 16.sp)
    priceLabel.length == 8 -> BalajiText.Price.copy(fontSize = 13.sp, lineHeight = 17.sp)
    priceLabel.length == 7 -> BalajiText.Price.copy(fontSize = 14.sp, lineHeight = 18.sp)
    priceLabel.length == 6 -> BalajiText.Price.copy(fontSize = 15.sp, lineHeight = 19.sp)
    else -> BalajiText.Price
}

/**
 * Placeholder that mirrors [ProductGridCard] block for block: same card shape and fill, same
 * square photo, same two-line name block, pack line, price column and a pill-sized
 * control slot. The catalogue grid renders these in the identical grid container (same columns,
 * spacing and content padding) while nothing has loaded, so when the real cards arrive the
 * rows land in the same cells and the list does not jump.
 *
 * The blocks are deliberately static - no shimmer loop. A shimmer that keeps running through a
 * failed request reads as "still loading" forever; these simply hand over to the error state
 * or the real cards, whichever comes next.
 */
@Composable
fun ProductGridCardSkeleton(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                fill = MaterialTheme.colorScheme.surface
            ),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(BalajiDesign.RadiusControl))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(BalajiDesign.RadiusSmall))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(BalajiDesign.RadiusSmall))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.40f)
                    .height(17.dp)
                    .clip(RoundedCornerShape(BalajiDesign.RadiusSmall))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(BalajiDesign.RadiusSmall))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .width(64.dp)
                    .height(BalajiDesign.ControlHeight)
                    .clip(RoundedCornerShape(BalajiDesign.RadiusPill))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
        }
    }
}

/**
 * A rail of 148 dp placeholder cards (the horizontal product card's width) so Home's shelves
 * keep their place while the catalogue is first loading.
 */
@Composable
fun ProductRailSkeleton(modifier: Modifier = Modifier) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(3) {
            Card(
                modifier = Modifier.width(148.dp),
                shape = RoundedCornerShape(BalajiDesign.RadiusCard),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(BalajiDesign.RadiusControl))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(BalajiDesign.RadiusSmall))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.5f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(BalajiDesign.RadiusSmall))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .width(56.dp)
                                .height(17.dp)
                                .clip(RoundedCornerShape(BalajiDesign.RadiusSmall))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                        Box(
                            modifier = Modifier
                                .width(64.dp)
                                .height(BalajiDesign.ControlHeight)
                                .clip(RoundedCornerShape(BalajiDesign.RadiusPill))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Category shortcut for the Home screen.
 *
 * The reference board draws these as near-opaque white cards - artwork on top, the category name
 * under it inside the card - rather than as bare circles on the page, which is what this was
 * before. The pastel [containerColor] still tints the artwork itself, so categories stay
 * distinguishable; the card is the frame, matching section 3.2's 0.90-0.96 white band.
 */
@Composable
fun CategoryShortcut(
    category: Category,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        // Theme surface: paper white in light, the dark card colour in dark. The white card with
        // the dark theme's near-white label was unreadable on device; the hairline is only
        // visible in dark because outlineVariant is near-white in the light scheme.
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CategoryArtwork(
                category = category,
                size = 52.dp,
                iconSize = 24.dp,
                containerColor = containerColor,
                contentColor = contentColor
            )
            // Reserve the two-line label height for every tile. Without it one-line names
            // ("Oils & Ghee", "More") made short cards beside tall two-line cards, so the
            // Home category grid had ragged bottom edges on device.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = category.name,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Category grid tile used on the Categories tab. */
@Composable
fun CategoryTile(
    category: Category,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
            CategoryArtwork(
                category = category,
                size = 48.dp,
                iconSize = 24.dp,
                containerColor = containerColor,
                contentColor = contentColor
            )
            Text(
            text = category.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CategoryArtwork(
    category: Category,
    size: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        modifier = Modifier
            .size(size)
            .background(containerColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (category.imagePath != null) {
            var loaded by remember(category.imagePath) { mutableStateOf(false) }
            if (!loaded) CategoryFallbackIcon(category.name, iconSize, contentColor)
            AsyncImage(
                model = category.imagePath,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { loaded = false },
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
            )
        } else {
            CategoryFallbackIcon(category.name, iconSize, contentColor)
        }
    }
}

@Composable
private fun CategoryFallbackIcon(name: String, iconSize: androidx.compose.ui.unit.Dp, tint: Color) {
    Icon(
        imageVector = categoryIcon(name),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(iconSize)
    )
}

/**
 * Free-delivery progress block shown in the cart and at checkout. [amountToFree],
 * [deliveryFeePaise] and the threshold all come from the server quote; nothing is
 * hardcoded.
 *
 * "Unlocked" is decided by the fee actually charged, not by the distance remaining:
 * a store with no free-delivery tier reports 0 remaining while still charging a fee,
 * which would otherwise read as "free delivery unlocked" above a paid delivery line.
 */
@Composable
fun FreeDeliveryProgress(
    subtotalPaise: Long,
    amountToFreePaise: Long,
    deliveryFeePaise: Long,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val unlocked = deliveryFeePaise <= 0L
    val hasTarget = !unlocked && amountToFreePaise > 0L
    val threshold = subtotalPaise + amountToFreePaise
    val progress = when {
        unlocked -> 1f
        hasTarget && threshold > 0L ->
            (subtotalPaise.toFloat() / threshold.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val accent = if (unlocked) MaterialTheme.appColors.success else MaterialTheme.colorScheme.primary
    val container = if (unlocked) {
        MaterialTheme.appColors.successContainer
    } else {
        MaterialTheme.colorScheme.surface
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (unlocked) Icons.Default.Check else Icons.Default.LocalShipping,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = when {
                    unlocked -> "Free delivery unlocked"
                    hasTarget -> "Free delivery above ${formatPaise(threshold)}"
                    else -> "${formatPaise(deliveryFeePaise)} delivery charge applies"
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (unlocked) {
                    MaterialTheme.appColors.onSuccessContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
        // A progress bar needs a destination; with no free tier configured there is none.
        if (unlocked || hasTarget) {
            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = if (unlocked) MaterialTheme.appColors.success else MaterialTheme.colorScheme.primary,
                trackColor = if (unlocked) {
                    MaterialTheme.appColors.success.copy(alpha = 0.25f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            )
        }
        if (hasTarget) {
            Text(
                text = "Add ${formatPaise(amountToFreePaise)} more for free delivery",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Orange basket mark used on the splash screen and store cards. */
@Composable
fun BalajiBasketMark(
    modifier: Modifier = Modifier,
    basketColor: Color,
    leafColor: Color
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = (w * 0.055f).coerceAtLeast(2f)

        // Handle
        drawArc(
            color = basketColor,
            startAngle = 190f,
            sweepAngle = 160f,
            useCenter = false,
            topLeft = Offset(w * 0.28f, h * 0.02f),
            size = Size(w * 0.44f, h * 0.42f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )

        // Basket body
        val body = Path().apply {
            moveTo(w * 0.12f, h * 0.34f)
            lineTo(w * 0.88f, h * 0.34f)
            lineTo(w * 0.78f, h * 0.9f)
            lineTo(w * 0.22f, h * 0.9f)
            close()
        }
        drawPath(body, color = basketColor)
        drawLine(
            color = Color.White.copy(alpha = 0.9f),
            start = Offset(w * 0.24f, h * 0.46f),
            end = Offset(w * 0.27f, h * 0.78f),
            strokeWidth = stroke * 0.7f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = 0.9f),
            start = Offset(w * 0.5f, h * 0.46f),
            end = Offset(w * 0.5f, h * 0.78f),
            strokeWidth = stroke * 0.7f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = 0.9f),
            start = Offset(w * 0.76f, h * 0.46f),
            end = Offset(w * 0.73f, h * 0.78f),
            strokeWidth = stroke * 0.7f,
            cap = StrokeCap.Round
        )

        // Leaf
        val leaf = Path().apply {
            moveTo(w * 0.56f, h * 0.2f)
            quadraticBezierTo(w * 0.82f, h * 0.02f, w * 0.9f, h * 0.18f)
            quadraticBezierTo(w * 0.72f, h * 0.34f, w * 0.56f, h * 0.2f)
            close()
        }
        drawPath(leaf, color = leafColor)
    }
}

/** Soft container/content colour pair for category shortcuts and tiles. */
fun categoryColors(index: Int): Pair<Color, Color> {
    val palette = listOf(
        Color(0xFFFFE9D9) to Color(0xFFC2410C),
        Color(0xFFDCFCE7) to Color(0xFF166534),
        Color(0xFFFFF7DB) to Color(0xFF92400E),
        Color(0xFFDBEAFE) to Color(0xFF1D4ED8),
        Color(0xFFFCE7F3) to Color(0xFF9D174D),
        Color(0xFFEDE9FE) to Color(0xFF5B21B6),
        Color(0xFFE0F2FE) to Color(0xFF0369A1),
        Color(0xFFFEE2E2) to Color(0xFFB91C1C)
    )
    return palette[index.mod(palette.size)]
}

/** Best-effort icon by category name; falls back to a generic basket. */
fun categoryIcon(name: String): androidx.compose.ui.graphics.vector.ImageVector {
    val normalized = name.lowercase()
    return when {
        normalized.contains("fruit") || normalized.contains("vegetable") ->
            androidx.compose.material.icons.Icons.Default.Eco
        normalized.contains("dairy") || normalized.contains("bread") || normalized.contains("egg") ->
            androidx.compose.material.icons.Icons.Default.BakeryDining
        normalized.contains("snack") || normalized.contains("biscuit") ->
            androidx.compose.material.icons.Icons.Default.Fastfood
        normalized.contains("beverage") || normalized.contains("drink") ->
            androidx.compose.material.icons.Icons.Default.LocalDrink
        normalized.contains("tea") || normalized.contains("coffee") || normalized.contains("breakfast") ->
            androidx.compose.material.icons.Icons.Default.LocalCafe
        normalized.contains("cook") -> androidx.compose.material.icons.Icons.Default.Restaurant
        normalized.contains("staple") || normalized.contains("rice") || normalized.contains("atta") ->
            androidx.compose.material.icons.Icons.Default.Grain
        normalized.contains("personal") || normalized.contains("care") ->
            androidx.compose.material.icons.Icons.Default.Spa
        normalized.contains("clean") -> androidx.compose.material.icons.Icons.Default.CleaningServices
        normalized.contains("house") || normalized.contains("home") ->
            androidx.compose.material.icons.Icons.Default.Home
        normalized.contains("pooja") || normalized.contains("seasonal") ->
            androidx.compose.material.icons.Icons.Default.AutoAwesome
        else -> androidx.compose.material.icons.Icons.Default.ShoppingBasket
    }
}

/** Small centred progress indicator for inline loading sections. */
@Composable
fun InlineLoader(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(28.dp),
            strokeWidth = 2.5.dp
        )
    }
}

/**
 * Animated expanding search bar for the Home screen.
 *
 * Starts as a compact icon-only pill (48 dp wide) and expands into a full search field when
 * tapped: the pill grows, the text field and close control fade in, and the keyboard opens with
 * the cursor active. Collapsing (close control or the caller's back handling) reverses the
 * animation and clears the query.
 *
 * Expansion can be driven internally (default) or controlled by the caller through [expanded] /
 * [onExpandedChange], which lets the hosting screen collapse the bar on the Android back button
 * before anything else.
 *
 * The width animation runs between a measured maximum (from the parent constraints) and the
 * collapsed 48 dp, so the pill grows from its left edge and never jumps.
 */
@Composable
fun AnimatedSearchBar(
    modifier: Modifier = Modifier,
    placeholder: String = "Search for milk, atta, snacks…",
    onSearchNavigate: () -> Unit,
    onQueryChange: ((String) -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null
) {
    var internalExpanded by remember { mutableStateOf(false) }
    val isExpanded = expanded ?: internalExpanded
    fun setExpanded(value: Boolean) {
        if (expanded == null) internalExpanded = value
        onExpandedChange?.invoke(value)
    }
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // 48 dp is the collapsed icon pill; the expanded pill takes the measured maximum.
        val collapsedWidth = BalajiDesign.MinTouchTarget
        val maxWidth = maxWidth
        val targetWidth = if (isExpanded) maxWidth else collapsedWidth

        val animatedWidth by animateDpAsState(
            targetValue = targetWidth,
            animationSpec = tween(
                durationMillis = BalajiDesign.Motion.Expand,
                easing = { t -> 1f - (1f - t) * (1f - t) }
            ),
            label = "searchWidth"
        )
        // Content (field + close) fades in slightly after the pill starts growing.
        val contentAlpha by animateFloatAsState(
            targetValue = if (isExpanded) 1f else 0f,
            animationSpec = tween(
                durationMillis = BalajiDesign.Motion.NumberSlide,
                delayMillis = if (isExpanded) BalajiDesign.Motion.NumberSlide else 0
            ),
            label = "searchContentAlpha"
        )

        // Request focus once the field exists, so the keyboard and cursor open with it.
        LaunchedEffect(isExpanded) {
            if (isExpanded) {
                delay(BalajiDesign.Motion.NumberSlide.toLong())
                runCatching { focusRequester.requestFocus() }
            }
        }

        Surface(
            modifier = Modifier
                .width(animatedWidth)
                .height(BalajiDesign.MinTouchTarget)
                .then(
                    if (!isExpanded) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = rememberRipple(bounded = true),
                            onClick = { setExpanded(true) }
                        )
                    } else {
                        Modifier
                    }
                )
                .liquidGlass(
                    shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                    fill = MaterialTheme.colorScheme.surface
                ),
            shape = RoundedCornerShape(BalajiDesign.RadiusPill),
            color = Color.Transparent
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BalajiDesign.MinTouchTarget)
                    .padding(horizontal = if (isExpanded) 0.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                if (isExpanded) {
                    // The leading glyph becomes the collapse control. Previously the bar
                    // also had a trailing X, so typing showed two identical X icons side by
                    // side (clear + close). One back arrow collapses; one X clears the text.
                    IconButton(
                        onClick = {
                            setExpanded(false)
                            query = ""
                            onQueryChange?.invoke("")
                            onClose?.invoke()
                        },
                        modifier = Modifier
                            .size(BalajiDesign.MinTouchTarget)
                            .alpha(contentAlpha)
                    ) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = tr("Close search"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = tr("Search"),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // The field only exists while expanded; the placeholder shows until text arrives.
                if (isExpanded) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(BalajiDesign.MinTouchTarget)
                            .alpha(contentAlpha),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = query,
                            onValueChange = { value ->
                                query = value
                                onQueryChange?.invoke(value)
                            },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                                fontFamily = MaterialTheme.typography.bodyMedium.fontFamily
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearchNavigate() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = if (query.isNotEmpty()) 48.dp else 12.dp)
                                .focusRequester(focusRequester)
                        )
                        if (query.isEmpty()) {
                            Text(
                                placeholder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    query = ""
                                    onQueryChange?.invoke("")
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .size(BalajiDesign.MinTouchTarget)
                            ) {
                                Icon(
                                    Icons.Default.Clear,
                                    contentDescription = tr("Clear search"),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
