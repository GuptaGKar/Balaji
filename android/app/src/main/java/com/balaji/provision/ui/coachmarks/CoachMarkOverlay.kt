package com.balaji.provision.ui.coachmarks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.balaji.provision.ui.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.balaji.provision.ui.i18n.LocalizedText as Text
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Per-page on-screen tours: a dimmed screen, a spotlight cut-out around one real
 * feature, and a message bubble with an arrow pointing at it. Replaces the old
 * full-screen how-to-use pages.
 */

/** Collects the on-screen bounds of every registered feature so the overlay can point at it. */
@OptIn(ExperimentalFoundationApi::class)
class CoachMarkRegistry {
    private val bounds = mutableStateMapOf<String, Rect>()

    /** The scroll parent hook for each target, so a tip can reveal a feature below the fold. */
    private val requesters = mutableMapOf<String, BringIntoViewRequester>()

    fun register(id: String, rect: Rect) {
        bounds[id] = rect
    }
    fun unregister(id: String) {
        bounds.remove(id)
    }
    fun boundsOf(id: String): Rect? = bounds[id]

    fun attachRequester(id: String, requester: BringIntoViewRequester) {
        requesters[id] = requester
    }

    fun detachRequester(id: String, requester: BringIntoViewRequester) {
        // A newer instance may already have replaced this one; only remove our own.
        if (requesters[id] === requester) requesters.remove(id)
    }

    /**
     * Asks the nearest scrollable parent to bring the feature into view. Profile's
     * "How to use" is tapped at the bottom of the page while its banner is at the
     * top, and the cart's checkout slide can sit below the fold; pointing at an
     * off-screen element would be worse than a brief scroll.
     */
    suspend fun reveal(id: String) {
        requesters[id]?.bringIntoView()
    }
}

/** Threads the single per-app registry into the screens that expose features. */
val LocalCoachMarkRegistry = staticCompositionLocalOf { CoachMarkRegistry() }

/**
 * Marks a UI element as a coach-mark target. Registers its on-screen bounds on
 * every layout pass and unregisters when the element leaves the composition, so
 * the overlay never points at something that has scrolled away or disappeared.
 */
/**
 * Marks a UI element as a coach-mark target. Registers its on-screen bounds on
 * every layout pass and unregisters when the element leaves the composition, so
 * the overlay never points at something that has scrolled away or disappeared.
 *
 * `composed` rather than a `@Composable` modifier factory: the latter is flagged
 * by Android lint (ComposableModifierFactory) because a modifier is not a
 * composable scope of its own.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.coachMarkTarget(id: String): Modifier = composed {
    val registry = LocalCoachMarkRegistry.current
    val requester = remember { BringIntoViewRequester() }
    DisposableEffect(id, registry, requester) {
        registry.attachRequester(id, requester)
        onDispose {
            registry.detachRequester(id, requester)
            registry.unregister(id)
        }
    }
    bringIntoViewRequester(requester)
        .onGloballyPositioned { coords ->
            registry.register(id, coords.boundsInRoot())
        }
}

/** One arrow-and-message stop in a page tour. */
data class CoachTip(
    val targetId: String,
    val title: String,
    val body: String
)

/** The tip copy. Same raw-English pass-through pattern the walkthrough used. */
object CoachTipCatalog {
    private val tipsByPage: Map<String, List<CoachTip>> = mapOf(
        "home" to listOf(
            CoachTip(
                targetId = "home-search",
                title = "Search the whole store",
                body = "Type what you need. Every word you type must match, so \"amul milk\" " +
                    "finds the right pack and \"amul atta\" does not show every Amul product."
            ),
            CoachTip(
                targetId = "home-request",
                title = "Ask us to stock it",
                body = "Can't find an item? Tap \"Request an item\" to send it to the store."
            )
        ),
        "listing" to listOf(
            CoachTip(
                targetId = "catalog-search",
                title = "Search finds one pack",
                body = "Type what you need and every word must match, so the results point at " +
                    "the exact pack instead of the whole category."
            )
        ),
        "product" to listOf(
            CoachTip(
                targetId = "product-buy",
                // Targets the purchase bar, which every product has. The old copy told the
                // customer to pick a pack size even on single-pack products where no pack
                // selector is rendered (device screenshot 2026-12-18).
                title = "Add it to your basket",
                body = "Check the price and stock, choose your quantity, then add it here. " +
                    "You pay cash on delivery."
            )
        ),
        "shopping-list" to listOf(
            CoachTip(
                targetId = "shopping-list-add",
                title = "Write an item and a quantity",
                body = "The two-column list takes an item and a quantity: grams or kg for loose " +
                    "items, a number of packs for packets."
            ),
            CoachTip(
                targetId = "shopping-list-save",
                title = "Save your list",
                body = "Save keeps your list on this phone. \"Add to basket\" matches every row " +
                    "to the catalogue and adds them at once."
            )
        ),
        "cart" to listOf(
            CoachTip(
                targetId = "cart-checkout",
                title = "Checkout lives here",
                body = "Confirm your delivery address, then slide to place the order. " +
                    "You pay cash on delivery."
            )
        ),
        "account" to listOf(
            CoachTip(
                targetId = "profile-account",
                title = "Your account and addresses",
                body = "Edit your details, keep your saved addresses here, and replay these " +
                    "feature tips anytime from \"How to use\" below."
            )
        )
    )

    fun tipsFor(page: String): List<CoachTip>? = tipsByPage[page]

    /** Every page that has a tour. Used by tests to prove each one is reachable. */
    val pages: Set<String> get() = tipsByPage.keys
}

enum class CoachMarkSide { BELOW, ABOVE, RIGHT, LEFT }

/** Where the bubble sits and where the arrow points. */
data class CoachMarkLayout(
    val bubbleTopLeft: IntOffset,
    val side: CoachMarkSide,
    val arrowTip: Offset,
    val arrowBase: Offset
)

private const val CoachMarkArrowPadPx = 12f

/**
 * `coerceIn` throws when the range is inverted. Degenerate cases - a bubble
 * wider than the screen, or a very short screen - must still render, so clamp
 * to the lower bound instead.
 */
internal fun clampToRange(value: Float, min: Float, max: Float): Float =
    if (max < min) min else value.coerceIn(min, max)

/**
 * Pure geometry: place the bubble near [target] within the overlay, preferring
 * below, then above, then beside, always keeping it inside the screen. The
 * arrow tip touches the target edge and its base sits on the bubble edge.
 *
 * Side placement is deliberate: for RIGHT the bubble's left edge sits one
 * [gap] past the target's right edge, and for LEFT its right edge sits one
 * [gap] before the target's left edge. The bubble is then clamped into the
 * margin, so on a narrow screen it may sit partly over the target; the arrow
 * still points from the bubble edge nearest the target.
 */
fun computeCoachMarkLayout(
    target: Rect,
    screenWidth: Float,
    screenHeight: Float,
    bubbleWidth: Float,
    bubbleHeight: Float,
    gap: Float,
    margin: Float
): CoachMarkLayout {
    val maxLeft = (screenWidth - bubbleWidth - margin).coerceAtLeast(margin)
    val maxTop = (screenHeight - bubbleHeight - margin).coerceAtLeast(margin)
    val centeredLeft = clampToRange(target.center.x - bubbleWidth / 2f, margin, maxLeft)
    val centeredTop = clampToRange(target.center.y - bubbleHeight / 2f, margin, maxTop)

    val fitsBelow = target.bottom + gap + bubbleHeight <= screenHeight - margin
    val fitsAbove = target.top - gap - bubbleHeight >= margin
    val fitsRight = target.right + gap + bubbleWidth <= screenWidth - margin
    val fitsLeft = target.left - gap - bubbleWidth >= margin

    val bubbleLeft: Float
    val bubbleTop: Float
    val side: CoachMarkSide
    when {
        fitsBelow -> {
            bubbleLeft = centeredLeft
            bubbleTop = target.bottom + gap
            side = CoachMarkSide.BELOW
        }
        fitsAbove -> {
            bubbleLeft = centeredLeft
            bubbleTop = target.top - gap - bubbleHeight
            side = CoachMarkSide.ABOVE
        }
        fitsRight -> {
            bubbleLeft = target.right + gap
            bubbleTop = centeredTop
            side = CoachMarkSide.RIGHT
        }
        fitsLeft -> {
            bubbleLeft = target.left - gap - bubbleWidth
            bubbleTop = centeredTop
            side = CoachMarkSide.LEFT
        }
        // Nothing fits cleanly (very short or very narrow screen). Put the
        // bubble on the side with more room and clamp it; the arrow may be
        // short but it still points at the target.
        target.center.y > screenHeight / 2f -> {
            bubbleLeft = centeredLeft
            bubbleTop = clampToRange(target.top - gap - bubbleHeight, margin, maxTop)
            side = CoachMarkSide.ABOVE
        }
        else -> {
            bubbleLeft = centeredLeft
            bubbleTop = clampToRange(target.bottom + gap, margin, maxTop)
            side = CoachMarkSide.BELOW
        }
    }

    val arrowX = clampToRange(
        target.center.x,
        bubbleLeft + CoachMarkArrowPadPx,
        bubbleLeft + bubbleWidth - CoachMarkArrowPadPx
    )
    val arrowY = clampToRange(
        target.center.y,
        bubbleTop + CoachMarkArrowPadPx,
        bubbleTop + bubbleHeight - CoachMarkArrowPadPx
    )

    val arrowTip: Offset
    val arrowBase: Offset
    when (side) {
        CoachMarkSide.BELOW -> {
            val x = clampToRange(arrowX, target.left, target.right)
            arrowTip = Offset(x, target.bottom)
            arrowBase = Offset(x, bubbleTop)
        }
        CoachMarkSide.ABOVE -> {
            val x = clampToRange(arrowX, target.left, target.right)
            arrowTip = Offset(x, target.top)
            arrowBase = Offset(x, bubbleTop + bubbleHeight)
        }
        CoachMarkSide.RIGHT -> {
            // Bubble to the right: arrow leaves its left edge and points back
            // at the target's right edge.
            val y = clampToRange(arrowY, target.top, target.bottom)
            arrowTip = Offset(target.right, y)
            arrowBase = Offset(bubbleLeft, y)
        }
        CoachMarkSide.LEFT -> {
            val y = clampToRange(arrowY, target.top, target.bottom)
            arrowTip = Offset(target.left, y)
            arrowBase = Offset(bubbleLeft + bubbleWidth, y)
        }
    }

    return CoachMarkLayout(
        bubbleTopLeft = IntOffset(bubbleLeft.roundToInt(), bubbleTop.roundToInt()),
        side = side,
        arrowTip = arrowTip,
        arrowBase = arrowBase
    )
}

/**
 * Maps a navigation route pattern to the page whose coach marks should run.
 * Product and category routes are patterns ("product/{productId}",
 * "listing/{category}?…"), so they cannot match the page keys directly.
 */
fun coachMarkPageFor(route: String): String? = when {
    route == "home" -> "home"
    route.startsWith("listing/") -> "listing"
    route.startsWith("product/") -> "product"
    route == "shopping-list" -> "shopping-list"
    route == "cart" -> "cart"
    route == "account" -> "account"
    else -> null
}

/**
 * Full-screen coach-mark layer. Renders for the given [pageKey] while the tour
 * is armed and unseen; draws a dim scrim, a spotlight cut-out and highlight
 * ring around the target, and a message bubble with an arrow. Tapping the
 * scrim or the action button advances; "Skip" or back dismisses the page tour.
 *
 * If a target never appears on screen (e.g. the Save button on an empty
 * shopping list), the tour waits briefly and advances past it rather than
 * pointing at nothing.
 */
@Composable
fun CoachMarksOverlay(
    pageKey: String?,
    registry: CoachMarkRegistry,
    viewModel: CoachMarksViewModel,
    modifier: Modifier = Modifier
) {
    val page = pageKey ?: return
    val tips = CoachTipCatalog.tipsFor(page) ?: return
    val ui by viewModel.state.collectAsState()
    if (!ui.armed || page in ui.seenPages) return

    var tipIndex by remember(page) { mutableIntStateOf(0) }
    val tip = tips.getOrNull(tipIndex) ?: return

    var overlayPos by remember { mutableStateOf(Offset.Zero) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    // Start hidden and reveal only after the scroll parent has finished bringing
    // the feature into view, so the first frame never points at an off-screen
    // element (Profile replay, cart checkout below the fold).
    var revealed by remember(page, tipIndex) { mutableStateOf(false) }

    val targetRoot = registry.boundsOf(tip.targetId)
    val targetLocal = targetRoot?.let { root ->
        Rect(
            left = root.left - overlayPos.x,
            top = root.top - overlayPos.y,
            right = root.right - overlayPos.x,
            bottom = root.bottom - overlayPos.y
        )
    }

    fun advance() {
        val next = tipIndex + 1
        if (next < tips.size) tipIndex = next else viewModel.markSeen(page)
    }
    fun skip() = viewModel.markSeen(page)

    // When the target is missing (not composed, or moved off-screen), ask its
    // scroll parent to reveal it, wait a beat, then advance so the tour never
    // dead-ends on an element it can't find.
    LaunchedEffect(page, tipIndex) {
        revealed = false
        registry.reveal(tip.targetId)
        revealed = true
        delay(600)
        if (registry.boundsOf(tip.targetId) == null) {
            advance()
        }
    }

    if (targetLocal == null) return

    BackHandler(enabled = revealed) { advance() }

    var bubbleSize by remember { mutableStateOf(IntSize.Zero) }
    val layout = remember(targetLocal, bubbleSize, overlaySize) {
        if (bubbleSize == IntSize.Zero || overlaySize == IntSize.Zero) {
            null
        } else {
            computeCoachMarkLayout(
                target = targetLocal,
                screenWidth = overlaySize.width.toFloat(),
                screenHeight = overlaySize.height.toFloat(),
                bubbleWidth = bubbleSize.width.toFloat(),
                bubbleHeight = bubbleSize.height.toFloat(),
                gap = 16f,
                margin = 24f
            )
        }
    }
    val ready = layout != null

    Box(
        modifier = modifier
            .fillMaxSize()
            // Hidden while the scroll parent reveals the feature; still measured so
            // the overlay knows its own origin before it starts drawing.
            .alpha(if (revealed) 1f else 0f)
            .onGloballyPositioned { coords ->
                overlayPos = coords.positionInRoot()
                overlaySize = coords.size
            }
            .clickable(
                enabled = revealed,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Next tip"
            ) { advance() }
    ) {
        val scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f)
        val ringColor = MaterialTheme.colorScheme.primary
        val bubbleColor = MaterialTheme.colorScheme.surface
        // Dp -> px is only meaningful with the current density; doing this in
        // composition needs an explicit receiver (a DrawScope would not).
        val density = LocalDensity.current
        val holePadding = with(density) { 10.dp.toPx() }
        val cornerRadius = with(density) { 18.dp.toPx() }

        Canvas(Modifier.fillMaxSize()) {
            // Built by hand rather than Rect.inflate/Size.plus: this Compose UI
            // version has no Size plus operator, and the arithmetic is clearer.
            val hole = Rect(
                left = targetLocal.left - holePadding,
                top = targetLocal.top - holePadding,
                right = targetLocal.right + holePadding,
                bottom = targetLocal.bottom + holePadding
            )
            val scrimPath = Path().apply {
                // Even-odd: the outer screen rect is filled, the target hole is not.
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                addRoundRect(
                    RoundRect(
                        rect = hole,
                        cornerRadius = CornerRadius(cornerRadius)
                    )
                )
            }
            drawPath(
                path = scrimPath,
                color = scrimColor
            )

            drawRoundRect(
                color = ringColor,
                topLeft = hole.topLeft,
                size = Size(hole.width, hole.height),
                cornerRadius = CornerRadius(cornerRadius),
                style = Stroke(width = 2.dp.toPx())
            )

            if (layout != null) {
                val arrowHalf = 10.dp.toPx()
                val base = layout.arrowBase
                val horizontal = layout.side == CoachMarkSide.BELOW || layout.side == CoachMarkSide.ABOVE
                val p1 = if (horizontal) Offset(base.x - arrowHalf, base.y) else Offset(base.x, base.y - arrowHalf)
                val p2 = if (horizontal) Offset(base.x + arrowHalf, base.y) else Offset(base.x, base.y + arrowHalf)
                val arrowTip = layout.arrowTip
                val arrowPath = Path().apply {
                    moveTo(arrowTip.x, arrowTip.y)
                    lineTo(p1.x, p1.y)
                    lineTo(p2.x, p2.y)
                    close()
                }
                drawPath(arrowPath, bubbleColor)
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = bubbleColor,
            shadowElevation = 8.dp,
            modifier = Modifier
                .offset { layout?.bubbleTopLeft ?: IntOffset.Zero }
                .onSizeChanged { bubbleSize = it }
                .widthIn(max = 320.dp)
                .alpha(if (ready) 1f else 0f)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = tip.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = tip.body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { skip() }) {
                        Text("Skip")
                    }
                    Button(onClick = { advance() }) {
                        Text(if (tipIndex + 1 < tips.size) "Next" else "Got it")
                    }
                }
            }
        }
    }
}