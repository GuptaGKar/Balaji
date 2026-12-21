package com.balaji.provision.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.ProductVariantGroup
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.domain.model.formatPaise
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.BalajiText
import com.balaji.provision.ui.theme.appColors

@Composable
fun ProductGridCard(
    product: Product,
    cartItem: CartItem?,
    onOpenDetails: () -> Unit,
    onAdd: () -> Unit,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    modifier: Modifier = Modifier,
    onWeight: (() -> Unit)? = null
) {
    ProductCard(
        product, cartItem, onOpenDetails, onAdd, onIncrease, onDecrease, onWeight,
        imageHeight = BalajiDesign.GridImageHeight,
        priceLabel = formatPaise(product.pricePaise),
        mrpLabel = product.mrpPaise?.takeIf { product.hasDiscount }?.let { formatPaise(it) },
        packSummary = null,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun HorizontalProductCard(
    group: ProductVariantGroup,
    product: Product,
    cartItem: CartItem?,
    onOpenDetails: () -> Unit,
    onAdd: () -> Unit,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    modifier: Modifier = Modifier,
    onWeight: (() -> Unit)? = null,
    wholeRupees: Boolean = false
) {
    // Display only. `wholeRupees` is set by the manager-composed rails; cart, checkout and bill
    // always show the exact paise amount.
    val format: (Long) -> String = { if (wholeRupees) formatRupeesWhole(it) else formatPaise(it) }
    ProductCard(
        product, cartItem, onOpenDetails, onAdd, onIncrease, onDecrease, onWeight,
        imageHeight = BalajiDesign.RailImageHeight,
        priceLabel = format(product.pricePaise),
        mrpLabel = product.mrpPaise?.takeIf { product.hasDiscount }?.let(format),
        packSummary = if (group.hasMultipleVariants) group.packSummary else " ",
        modifier = modifier.width(BalajiDesign.RailCardWidth)
    )
}

/**
 * The one product card. Every line is reserved whether or not it has something to say, so cards in
 * a row or a grid are always the same height: an offer, a second pack size, a low-stock note or a
 * basket stepper changes what a card shows, never how tall it is.
 */
@Composable
private fun ProductCard(
    product: Product,
    cartItem: CartItem?,
    onOpenDetails: () -> Unit,
    onAdd: () -> Unit,
    onIncrease: () -> Unit,
    onDecrease: () -> Unit,
    onWeight: (() -> Unit)?,
    imageHeight: Dp,
    priceLabel: String,
    mrpLabel: String?,
    packSummary: String?,
    modifier: Modifier = Modifier
) {
    val weighted = product.quantityType == QuantityType.WEIGHTED
    Card(
        modifier = modifier.liquidGlass(
            shape = RoundedCornerShape(BalajiDesign.RadiusCard),
            fill = MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(BalajiDesign.CardPaddingCompact)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(imageHeight)
                    .clickable(onClick = onOpenDetails),
                contentAlignment = Alignment.Center
            ) {
                ProductThumb(
                    name = product.name,
                    imageUrl = product.imagePath,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                if (product.hasDiscount) {
                    SavingBadge(
                        product.savingPaise,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(2.dp)
                    )
                }
                Icon(
                    Icons.Default.FavoriteBorder,
                    contentDescription = tr("Favorite ${product.name}"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.60f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(18.dp)
                )
            }
            Spacer(modifier = Modifier.height(BalajiDesign.InnerGap))
            Text(
                text = product.name,
                style = BalajiText.ProductName,
                color = MaterialTheme.colorScheme.onSurface,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable(onClick = onOpenDetails)
            )
            Text(
                text = product.packLabel,
                style = BalajiText.Metadata,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Grid cards list every pack size as its own card, so they need no line for it.
            if (packSummary != null) {
                Text(
                    text = packSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            // Price and control each have a row of their own: a stepper does not fit beside a
            // price on a narrow card, and moving it only when it appeared changed the height.
            Text(
                text = priceLabel,
                style = priceStyleFor(priceLabel),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = mrpLabel ?: " ",
                // No decoration on the blank line: a struck-through space draws a stray dash.
                style = BalajiText.Mrp.copy(
                    textDecoration = TextDecoration.LineThrough.takeIf { mrpLabel != null }
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(BalajiDesign.MinTouchTarget),
                contentAlignment = Alignment.CenterEnd
            ) {
                ProductPurchaseControl(
                    product = product,
                    cartItem = cartItem,
                    weighted = weighted,
                    onAdd = onAdd,
                    onIncrease = onIncrease,
                    onDecrease = onDecrease,
                    onWeight = onWeight,
                    narrow = true
                )
            }
            Text(
                text = when {
                    !product.isInStock -> "Out of stock"
                    product.isLowStock -> "Only a few left"
                    else -> " "
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (!product.isInStock) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.appColors.warning
                },
                maxLines = 1
            )
        }
    }
}

/** "₹20 OFF" on a product photo. */
@Composable
fun SavingBadge(savedPaise: Long, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(BalajiDesign.RadiusSmall),
        color = MaterialTheme.appColors.successContainer
    ) {
        Text(
            text = formatSaving(savedPaise),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.appColors.onSuccessContainer,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}
