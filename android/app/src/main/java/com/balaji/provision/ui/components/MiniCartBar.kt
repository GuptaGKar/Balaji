package com.balaji.provision.ui.components

import com.balaji.provision.domain.model.CartItem
import com.balaji.provision.domain.model.Product
import com.balaji.provision.ui.theme.BalajiDesign
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** How many product pictures the basket bar shows before it counts the rest. */
const val BASKET_PREVIEW_LIMIT = 3

/** One product picture in the basket bar. [imagePath] is null when the photo is unknown. */
data class BasketPicture(val productId: String, val name: String, val imagePath: String?)

/** What the basket bar draws: the newest [pictures], then "+[more]" for the other lines. */
data class BasketPreview(val pictures: List<BasketPicture>, val more: Int)

/**
 * The most recently added products first, so an item appears in the bar the moment it is added.
 * A product that is no longer in the catalogue still counts and still gets a tile.
 */
fun basketPreview(items: List<CartItem>, findProduct: (String) -> Product?): BasketPreview {
    val pictures = items.takeLast(BASKET_PREVIEW_LIMIT).reversed().map { item ->
        val product = findProduct(item.productId)
        BasketPicture(
            productId = item.productId,
            name = product?.name.orEmpty(),
            imagePath = product?.galleryImages?.firstOrNull()
        )
    }
    return BasketPreview(pictures = pictures, more = items.size - pictures.size)
}

/**
 * Compact basket shortcut shown while browsing, so adding an item never forces
 * a trip to the Basket tab to see progress.
 *
 * It shows only what the client knows for certain (the number of lines). The
 * optional [detail] line is supplied by the caller from the server quote and is
 * omitted when the quote is missing or out of step with the basket, so this bar
 * never states a price or a delivery promise the server has not confirmed.
 */
@Composable
fun MiniCartBar(
    itemCount: Int,
    onClick: () -> Unit,
    preview: BasketPreview,
    modifier: Modifier = Modifier,
    detail: String? = null
) {
    if (itemCount <= 0) return
    val countLabel = tr(if (itemCount == 1) "1 item" else "$itemCount items")
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(BalajiDesign.RadiusCard),
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = tr("View basket"), role = Role.Button, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BasketPictures(preview)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!detail.isNullOrBlank()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        // Two lines: beside the pictures one line cut "for free delivery" off.
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // The pictures take the room the words "View basket" had. They remain the spoken action.
            Icon(
                imageVector = Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

/**
 * Overlapping product pictures and the "+N" count. Screen readers skip them: the item count
 * beside them already says the same thing in words.
 */
@Composable
private fun BasketPictures(preview: BasketPreview) {
    val ring = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy((-10).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        preview.pictures.forEach { picture ->
            // The ring is the bar's own colour, so each tile reads as sitting on top of the last.
            Box(modifier = Modifier.border(2.dp, ring, CircleShape).padding(2.dp)) {
                ProductThumb(
                    name = picture.name,
                    imageUrl = picture.imagePath,
                    size = 36,
                    // Catalogue photos have white backgrounds in both themes.
                    backgroundColor = Color.White,
                    shape = CircleShape
                )
            }
        }
        if (preview.more > 0) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.onPrimary,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.border(2.dp, ring, CircleShape).padding(2.dp)
            ) {
                Box(
                    modifier = Modifier.heightIn(min = 36.dp).widthIn(min = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "+${preview.more}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}
