package com.balaji.provision.ui.components

import com.balaji.provision.ui.theme.BalajiDesign
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.balaji.provision.BuildConfig
import kotlinx.coroutines.delay
import com.balaji.provision.ui.theme.appColors

/**
 * Shared building blocks for the storefront UI. Every screen uses these so the
 * app keeps one visual language: same header, same pills, same empty states.
 */

/** Screen header used by every tab: title, optional supporting line, optional actions. */
@Composable
fun StoreTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
    /** Optional second row inside the same band, for controls that belong to the title. */
    below: (@Composable () -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = 10.dp,
                    bottom = if (below == null) 12.dp else 4.dp
                )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = tr("Back"),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else if (leadingIcon != null) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(BalajiDesign.RadiusControl))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            leadingIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                trailing()
            }
            below?.invoke()
        }
    }
}

/** Section title used between content blocks. */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
                // The board's section action reads "See All >" - the chevron is part of the
                // affordance, and it is the only hint that the row is tappable.
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** Compact label chip (delivery promise, stock state, payment method, ...). */
@Composable
fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(BalajiDesign.RadiusPill),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Friendly placeholder for lists with nothing to show yet. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    // Compact keeps the whole block inside the short content area left by an open keyboard;
    // the full-size version needs about 250 dp and was clipped down to its icon at 216 dp.
    compact: Boolean = false
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = 32.dp,
                vertical = if (compact) 12.dp else 24.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 48.dp else 72.dp)
                .clip(RoundedCornerShape(if (compact) 16.dp else 24.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(if (compact) 24.dp else 34.dp)
            )
        }
        Text(
            text = title,
            style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
            fontWeight = if (compact) FontWeight.SemiBold else null,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = message,
            style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(if (compact) 0.dp else 2.dp))
            Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

/** Quantity stepper with 48dp touch targets for plus and minus. */
@Composable
fun QuantityStepper(
    value: Long,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
    decreaseContentDescription: String,
    increaseContentDescription: String,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    canDecrease: Boolean = true,
    canIncrease: Boolean = true
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(BalajiDesign.RadiusControl),
        color = containerColor
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(onClick = onDecrease, enabled = canDecrease) {
                Icon(
                    Icons.Default.Remove,
                    contentDescription = decreaseContentDescription,
                    tint = if (canDecrease) contentColor else contentColor.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.titleSmall,
                color = contentColor,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onIncrease, enabled = canIncrease) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = increaseContentDescription,
                    tint = if (canIncrease) contentColor else contentColor.copy(alpha = 0.4f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Bottom action bar that stays visible while content scrolls (basket total,
 * checkout CTA). Kept free of business logic: it only renders what it is given.
 */
@Composable
fun StickyBottomBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        // The reference board lets the action sit on the page rather than on a slab. A solid
        // surface plus an 8 dp shadow drew a grey band under the slide control on device.
        color = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** Money text with tabular figures so amounts and counters stay aligned. */
@Composable
fun MoneyText(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium,
    color: Color = MaterialTheme.colorScheme.onSurface
) {
    Text(
        text = text,
        modifier = modifier,
        style = style.copy(fontFeatureSettings = "tnum"),
        color = color
    )
}

/**
 * Resolves full public URL for product images from Supabase Storage or external URLs.
 */
fun resolveProductImageUrl(imageUrl: String?): String? {
    val clean = imageUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (clean.startsWith("http://") || clean.startsWith("https://")) return clean
    val trimmed = clean.removePrefix("/")
    val storagePath = if (trimmed.startsWith("storage/v1/object/public/")) {
        trimmed
    } else if (trimmed.startsWith("product-images/")) {
        "storage/v1/object/public/$trimmed"
    } else {
        "storage/v1/object/public/product-images/$trimmed"
    }
    val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    return "$baseUrl/$storagePath"
}

/**
 * Product visual: the real image when the catalogue provides one, otherwise a
 * branded initials tile so the grid never shows an empty hole.
 *
 * Every photo is the same square on the same plate (see [SquarePhoto]), and is multiplied by the
 * plate's colour. White times the plate is the plate, so a white background vanishes into the
 * tile instead of showing as a rectangle of its own shape, glaring in the dark theme.
 *
 * @param wholePhoto shows all of a photo that would otherwise be cropped to its square.
 */
@Composable
fun ProductThumb(
    name: String,
    modifier: Modifier = Modifier,
    size: Int? = null,
    imageUrl: String? = null,
    shape: Shape = RoundedCornerShape(BalajiDesign.RadiusControl),
    wholePhoto: Boolean = false
) {
    val plate = MaterialTheme.appColors.photoPlate
    val boxModifier = if (size != null) {
        modifier.size(size.dp)
    } else {
        modifier
    }
    Box(
        modifier = boxModifier
            .clip(shape)
            .background(plate),
        contentAlignment = Alignment.Center
    ) {
        val initials = name.trim().take(1).uppercase()
        val usableImage = resolveProductImageUrl(imageUrl)

        if (usableImage != null) {
            val context = LocalContext.current
            // A photo that failed is tried again, soon after coming back to the app and ever less
            // often while it stays on screen. It used to stay missing until the app restarted.
            val lifecycleOwner = LocalLifecycleOwner.current
            var failures by remember(usableImage) { mutableIntStateOf(0) }
            var attempt by remember(usableImage) { mutableIntStateOf(0) }
            LaunchedEffect(usableImage, failures) {
                if (failures == 0) return@LaunchedEffect
                var wait = photoRetryDelayMs(failures)
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    try {
                        delay(wait)
                    } finally {
                        wait = photoRetryDelayMs(1)
                    }
                    attempt = failures
                }
            }
            val request = remember(context, usableImage, wholePhoto, attempt) {
                ImageRequest.Builder(context)
                    // Only makes this request differ from the failed one, so it is sent again.
                    .setParameter("attempt", attempt, memoryCacheKey = null)
                    .data(usableImage)
                    // Load enough of a tall or wide photo that its square is still sharp.
                    .scale(Scale.FILL)
                    .transformations(SquarePhoto(whole = wholePhoto))
                    .build()
            }
            var loaded by remember(usableImage) { mutableStateOf(false) }
            ThumbInitials(initials, visible = { !loaded })
            AsyncImage(
                model = request,
                contentDescription = name,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(plate, BlendMode.Modulate),
                onSuccess = { loaded = true },
                onError = {
                    loaded = false
                    failures += 1
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            ThumbInitials(initials, visible = { true })
        }
    }
}

/** 3 s after the first failure, then 12 s, 48 s and so on, up to five minutes. */
internal fun photoRetryDelayMs(failures: Int): Long =
    (3_000L shl (2 * (failures - 1)).coerceIn(0, 8)).coerceAtMost(300_000L)

/**
 * The letter shown where a product has no photo, or not yet.
 *
 * It is drawn, not composed: it sits under every photo in a scrolling grid, and [visible] is read
 * only while drawing, so a photo that arrives does not compose anything again.
 */
@Composable
private fun ThumbInitials(initials: String, visible: () -> Boolean) {
    // A single small letter floating in an empty tile read as a missing image, especially
    // in the large product-details hero. A soft brand medallion scales with the available
    // box (40 dp search row → 100 dp rail card → full-width hero) so every no-image product
    // still looks deliberate.
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val style = MaterialTheme.typography.titleLarge
    val medallionColor = MaterialTheme.colorScheme.primaryContainer
    val letterColor = MaterialTheme.colorScheme.onPrimaryContainer
    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                if (!visible()) return@drawWithCache onDrawBehind { }
                val medallion = (size.minDimension.toDp() * 0.50f).coerceIn(24.dp, 112.dp)
                val letterSize = (medallion.value * 0.42f).coerceIn(12f, 42f).sp
                val letter = measurer.measure(
                    text = initials,
                    style = style.copy(
                        color = letterColor,
                        fontSize = letterSize,
                        lineHeight = letterSize * 1.05f,
                        fontWeight = FontWeight.Bold
                    )
                )
                onDrawBehind {
                    drawCircle(color = medallionColor, radius = medallion.toPx() / 2f)
                    drawText(
                        letter,
                        topLeft = Offset(
                            (size.width - letter.size.width) / 2f,
                            (size.height - letter.size.height) / 2f
                        )
                    )
                }
            }
    )
}

/** Centered loading state with a short explanation. */
@Composable
fun LoadingState(
    message: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 160.dp)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary,
            strokeWidth = 3.dp,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Error state with a retry affordance. */
@Composable
fun ErrorState(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String = "Retry",
    onAction: () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(28.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Button(onClick = onAction) {
            Text(actionLabel)
        }
    }
}

/** Thin label + value row used inside summary cards. */
@Composable
fun SummaryRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    emphasise: Boolean = false,
    valueColor: Color = if (emphasise) MaterialTheme.appColors.accentText else MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (emphasise) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
            color = if (emphasise) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        MoneyText(
            text = value,
            style = if (emphasise) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = valueColor
        )
    }
}

/** Fixed-width gap helper for rows. */
@Composable
fun HSpace(width: Int = 8) {
    Spacer(modifier = Modifier.width(width.dp))
}
