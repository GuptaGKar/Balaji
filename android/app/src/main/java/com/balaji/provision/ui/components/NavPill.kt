package com.balaji.provision.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.balaji.provision.ui.i18n.LocalizedText as Text
import com.balaji.provision.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.balaji.provision.ui.theme.BalajiDesign
import com.balaji.provision.ui.theme.BalajiText
import kotlin.math.roundToInt

/**
 * The customer floating navigation pill.
 *
 * It is an overlay rather than a reserved strip, which is what makes it feel like part of the
 * page instead of a chrome bar - and what makes it dangerous. Two things follow from that and
 * are enforced here: the surface has to be opaque enough to read over a photograph, and every
 * screen underneath it has to add [navPillReserve] to its scroll padding or its last row becomes
 * unreachable.
 *
 * The first version shipped at 0.30 alpha because that was the instruction. On a Galaxy A34 in
 * light theme the product names behind it read straight through the tab labels - measured,
 * screenshotted, and logged as BUG-012. The brief now asks for 0.90-0.96, so this uses
 * [BalajiDesign.GlassAlpha] and the pill is legible over a busy rail.
 */

/** Height of the pill's own row. */
const val NAV_PILL_HEIGHT_DP = 64

/** Gap the pill keeps from the bottom of the window (above the system navigation inset). */
const val NAV_PILL_BOTTOM_MARGIN_DP = 8

/** Vertical padding inside the pill: 64 - 2x8 = 48 dp, the accessibility floor. */
const val NAV_PILL_INNER_VERTICAL_PADDING_DP = 8

/**
 * Extra room for the shadow the pill casts and for its outline, so content does not visually
 * collide with the pill's elevation.
 */
const val NAV_PILL_ELEVATION_ALLOWANCE_DP = 12

/** How much bottom padding a scrollable screen needs to clear the pill. */
const val NAV_PILL_RESERVE_DP =
    NAV_PILL_HEIGHT_DP + NAV_PILL_BOTTOM_MARGIN_DP + NAV_PILL_ELEVATION_ALLOWANCE_DP

/**
 * Height of [MiniCartBar] including its own vertical padding. A screen showing the basket bar
 * reserves this again on top of the pill, because the bar stacks above it.
 */
const val MINI_CART_BAR_RESERVE_DP = 88

/** Bottom padding that clears the pill, plus the basket bar when one is visible. */
fun navPillReserve(basketBarVisible: Boolean = false): Dp =
    (NAV_PILL_RESERVE_DP + if (basketBarVisible) MINI_CART_BAR_RESERVE_DP else 0).dp

data class NavItem(
    val route: String,
    val label: String,
    /** Outlined glyph, shown while the tab is not selected. */
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    /** Filled version of the same glyph, shown on the capsule. */
    val selectedIcon: androidx.compose.ui.graphics.vector.ImageVector = icon
)

/**
 * Tabs the customer shell exposes, in draw order. The pill and the shell navigate from this one
 * list, so a tab cannot appear in the bar without a route that works.
 *
 * The reference board shows five tabs including Offers and Account; Offers and Account are still
 * not routes, and a pill item that goes nowhere is worse than a missing item. The bar draws
 * exactly the four real customer destinations, each an equal-width slot.
 *
 * Swipe to Shop is temporarily hidden for the current debugging phase (owner instruction
 * 2026-12-19). Its screen, ViewModel and `swipe-shop` route are kept intact in the nav graph -
 * re-enabling it means adding the [NavItem] back here and nothing else.
 */
fun customerNavItems(): List<NavItem> = listOf(
    NavItem("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    NavItem("categories", "Categories", Icons.Outlined.GridView, Icons.Filled.GridView),
    NavItem("orders", "Orders", Icons.Outlined.ReceiptLong, Icons.Filled.ReceiptLong),
    NavItem("cart", "Basket", Icons.Outlined.ShoppingBag, Icons.Filled.ShoppingBag)
)

/**
 * Whether the device is asking for less animation.
 *
 * Read from the system animator scale rather than a setting of our own: the user has already
 * said this in platform settings, and honouring it is the accessibility requirement. Motion here
 * is decorative - the control works identically at zero.
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }
}

/**
 * Which destination is selected, as an index into [customerNavItems].
 *
 * Pulled out as a pure function because this is the rule that decides whether the sliding
 * capsule lands on the right tab, and the listing route is not the Categories route - a
 * `listing/{categoryId}` destination still belongs to Categories.
 */
fun selectedNavIndex(currentRoute: String, destinations: List<NavItem>): Int =
    destinations.indexOfFirst { item ->
        currentRoute == item.route ||
            (item.route == "categories" && currentRoute.startsWith("listing/"))
    }

/**
 * The tab's icon, with the basket count on the one destination that needs it.
 *
 * Extracted because the selected and unselected forms lay the icon out differently - beside the
 * label in one, above it in the other - and a badge that only appeared in one of the two would
 * mean the count disappeared the moment you tapped Basket.
 *
 * The icon itself is decorative: the label names the tab, and describing both makes TalkBack say
 * it twice.
 *
 * [modifier] carries the selected-state position from the caller. It is applied through
 * `graphicsLayer` at the call site, so the move animates in the draw phase without
 * recomposing this composable on every frame.
 */
@Composable
private fun TabIcon(
    item: NavItem,
    selected: Boolean,
    tint: Color,
    count: Int,
    modifier: Modifier = Modifier
) {
    val glyph = if (selected) item.selectedIcon else item.icon
    if (count > 0) {
        BadgedBox(
            badge = {
                // The basket's own red, not amber: an amber count disappeared against the amber
                // capsule, and its near-white digit failed contrast in the dark theme.
                Badge(containerColor = MaterialTheme.colorScheme.error) {
                    Text(
                        text = if (count > 99) "99+" else count.toString(),
                        color = MaterialTheme.colorScheme.onError,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            modifier = modifier
        ) {
            Icon(
                glyph,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(NAV_ICON_SIZE_DP.dp)
            )
        }
    } else {
        Icon(
            glyph,
            contentDescription = null,
            tint = tint,
            modifier = modifier.size(NAV_ICON_SIZE_DP.dp)
        )
    }
}

/**
 * Horizontal offset and width of the active capsule, in pixels.
 *
 * Pure, because this is the arithmetic that decides whether the indicator lands on the right tab.
 * The capsule is sized to the *slot* - row width divided by the number of destinations, inset by
 * 4 dp on each side - and that is deliberate: an earlier attempt sized it to the selected item's
 * content so it could hold the icon and label side by side, and with the bar's full five
 * destinations a slot was 70 dp on a 384dp-wide phone (65dp on a 360dp one) while "Categories"
 * at the tab label size needs about 65 dp. The label truncated. The Swipe tab is now hidden, so
 * the four current slots are roomier, but the sizing rule stays slot-based: it must hold for any
 * count the list has.
 *
 * A negative or unmeasured row returns a zero-width capsule rather than a negative one, because
 * `Modifier.width` rejects negative dp and the first frame has not measured yet.
 */
fun capsuleGeometryPx(
    index: Int,
    rowWidthPx: Float,
    itemCount: Int,
    insetPx: Float
): Pair<Float, Float> {
    if (index < 0 || itemCount <= 0 || rowWidthPx <= 0f) return 0f to 0f
    val slot = rowWidthPx / itemCount
    val width = slot - insetPx * 2f
    if (width <= 0f) return 0f to 0f
    return (slot * index + insetPx) to width
}

/** One glyph size for every tab, selected or not (owner instruction 2026-12-20). */
private const val NAV_ICON_SIZE_DP = 24

/** Gap between the icon and the label under it. */
private const val NAV_ICON_LABEL_GAP_DP = 2

/**
 * The pill's own opacity, a step above [BalajiDesign.GlassAlpha]: at 0.94, product names could
 * still be read through the bar while scrolling.
 */
private const val NAV_PILL_ALPHA = 0.985f

/** How far the label rises while fading in, in dp. Subtle - the label is not travelling. */
private const val NAV_LABEL_RISE_DP = 3

/**
 * A fully rounded, centred pill floating over the page content, with an orange capsule that
 * slides between destinations.
 *
 * Layout contract (device-verified): every destination is an equal `weight(1f)` slot, the
 * capsule is sized to the slot, and the label's space under the icon is always reserved, so
 * nothing re-lays-out when selection moves. Only the selected label is visible; it fades and
 * rises a few dp into place while the icon glides up from the centre of the bar.
 *
 * @param onSelect navigation callback, so the component does not own a NavController's policy.
 */
@Composable
fun NavPill(
    navController: NavHostController,
    cartCount: Int,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val destinations = customerNavItems()

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route.orEmpty()
    FloatingNavBar(
        destinations = destinations,
        selectedIndex = selectedNavIndex(currentRoute, destinations),
        count = { if (it.route == "cart") cartCount else 0 },
        onSelect = onSelect,
        modifier = modifier
    )
}

/**
 * The bar itself, shared with the staff app. [count] is the number on a tab's icon. With
 * [allLabels] every tab keeps its name, for people who should not have to learn the icons.
 */
@Composable
fun FloatingNavBar(
    destinations: List<NavItem>,
    selectedIndex: Int,
    count: (NavItem) -> Int,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    allLabels: Boolean = false
) {
    val reduceMotion = rememberReduceMotion()
    val activeColor = MaterialTheme.colorScheme.primary
    val onActiveColor = MaterialTheme.colorScheme.onPrimary
    // Unselected tabs show an icon only (their label is faded out), so this tint is a graphic
    // element rather than text: measured on the A34 at 11sp over the 0.94 surface,
    // onSurfaceVariant #757575 comes out at 4.35:1, past WCAG's 3:1 floor for UI components,
    // while reading as the muted neutral the pill wants. The selected tab keeps onPrimary.
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant

    var rowWidthPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val insetPx = with(density) { 4.dp.toPx() }
    val labelRisePx = with(density) { NAV_LABEL_RISE_DP.dp.toPx() }
    // Half the space held for the label: what an icon-only tab moves down to sit centred.
    val iconDropPx = with(density) {
        (BalajiText.Nav.lineHeight.toPx() + NAV_ICON_LABEL_GAP_DP.dp.toPx()) / 2f
    }
    val (targetLeft, targetWidth) = capsuleGeometryPx(selectedIndex, rowWidthPx, destinations.size, insetPx)
    // A spring rather than a tween: the capsule should settle with a little weight, and when the
    // user taps two tabs quickly it has to interpolate from where it is, not restart. With the
    // system animator scale at zero the capsule jumps instead - the indicator still shows the
    // right destination, which is the only thing it is for.
    val animatedLeft by animateFloatAsState(
        targetValue = targetLeft,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "navCapsuleLeft"
    )
    val capsuleLeft = if (reduceMotion) targetLeft else animatedLeft

    val pillShape = RoundedCornerShape(BalajiDesign.RadiusPill)
    Surface(
        shape = pillShape,
        // The single line that decides whether this control is usable in light mode. The colour
        // is painted by liquidGlass rather than by the Surface, so the rim and the top specular
        // band land on the fill and under the labels in the right order.
        color = Color.Transparent,
        modifier = modifier
            // 10dp rather than 16: with five destinations the pill has to give the slots back to
            // the labels. The total distance from the screen edge to a tab (10 + 6) is still what
            // the old 16 + 8 was, so the pill only reads as a little wider, not as crowded.
            .padding(horizontal = 10.dp)
            .widthIn(max = 480.dp)
            // Cast from under the fill. As the Surface's own elevation it was drawn after
            // liquidGlass, so the shadow's grey interior landed on top of the white bar.
            .shadow(elevation = 8.dp, shape = pillShape, clip = false)
            .liquidGlass(
                shape = pillShape,
                fill = MaterialTheme.colorScheme.surface.copy(alpha = NAV_PILL_ALPHA)
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(NAV_PILL_HEIGHT_DP.dp)
                .padding(horizontal = 6.dp)
                .onSizeChanged { rowWidthPx = it.width.toFloat() }
        ) {
            // The indicator is drawn in a layer that cannot influence the pill's size and cannot
            // escape it: `matchParentSize`, then the vertical inset applied before the background.
            // The previous version offset the capsule *down* by the inner padding from inside an
            // already-padded box, which pushed the orange past the pill's bottom edge - visible in
            // a screenshot, and not visible to any unit test.
            if (selectedIndex >= 0 && targetWidth > 0f) {
                Box(modifier = Modifier.matchParentSize()) {
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(capsuleLeft.roundToInt(), 0) }
                            .width(with(density) { targetWidth.toDp() })
                            .fillMaxHeight()
                            .padding(vertical = NAV_PILL_INNER_VERTICAL_PADDING_DP.dp)
                            // The capsule gets the same treatment as the pill around it: its
                            // orange is painted as a layered gradient with a light rim, so the
                            // active tab reads as a piece of the same glass rather than a flat
                            // sticker on it. It stays orange-on-white text - BUG-028's accepted
                            // contrast is unchanged by the rim.
                            .liquidGlass(
                                shape = RoundedCornerShape(BalajiDesign.RadiusPill),
                                fill = activeColor
                            )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    val tint = if (selected) onActiveColor else inactiveColor
                    val tabName = tr(item.label)
                    // Icon over label for every destination, selected or not.
                    //
                    // The label's *space* is always reserved so the icon never jumps when a
                    // tab is selected; only its visibility animates. The reference board draws
                    // the selected tab with the icon beside the label, and that form was tried
                    // here: it cannot work on this app's five destinations. Each slot is
                    // (screen - 32 dp margin - 16 dp inner padding) / 5, which is 65 dp on a
                    // 360 dp phone, and "Categories" next to its icon needs about 100 dp. The
                    // label ellipsised to "Categ…" - the pill clipped the one word that tells
                    // you where you are, and the brief's own acceptance list forbids clipped
                    // text. A wider capsule around a truncated word is not the reference; it is
                    // the same reference with a defect added.
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(BalajiDesign.RadiusPill))
                            .selectable(
                                selected = selected,
                                onClick = { onSelect(item.route) },
                                role = Role.Tab
                            )
                            // An alpha-0 label is dropped from the accessibility tree, so the
                            // unselected tabs had no name. The tab states it itself instead.
                            .semantics { contentDescription = tabName },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // An unselected icon is centred in the bar; on selection it rises to make
                        // room for its name. The state read happens inside the graphicsLayer
                        // lambda, so animation frames never recompose this item.
                        val iconDrop by animateFloatAsState(
                            targetValue = if (selected || allLabels) 0f else 1f,
                            animationSpec = if (reduceMotion) tween(0) else spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "navIconDrop"
                        )
                        TabIcon(
                            item = item,
                            selected = selected,
                            tint = tint,
                            count = count(item),
                            modifier = Modifier.graphicsLayer {
                                translationY = iconDrop * iconDropPx
                            }
                        )
                        Spacer(modifier = Modifier.height(NAV_ICON_LABEL_GAP_DP.dp))
                        // Only the selected destination shows its name; the others fade theirs
                        // out (and the arriving one fades in) so the capsule reads as one
                        // continuous glide rather than as elements appearing and vanishing.
                        // The label also rises a few dp into place. Under reduce-motion the alpha
                        // jumps with the capsule instead.
                        val labelAlpha by animateFloatAsState(
                            targetValue = if (selected || allLabels) 1f else 0f,
                            animationSpec = if (reduceMotion) tween(0) else tween(
                                durationMillis = BalajiDesign.Motion.NavSlide
                            ),
                            label = "navLabelAlpha"
                        )
                        Text(
                            text = item.label,
                            color = tint,
                            style = BalajiText.Nav,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clearAndSetSemantics { }.graphicsLayer {
                                alpha = labelAlpha
                                translationY = (1f - labelAlpha) * labelRisePx
                            }
                        )
                    }
                }
            }
        }
    }
}
