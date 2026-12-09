package com.balaji.provision.ui.coachmarks

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bubble placement and route mapping the coach marks depend on.
 *
 * These are numbers, not pixels: whether the arrow actually lines up over real
 * content is a device check. What is pinned here is that the bubble never
 * leaves the screen, that the arrow always points from the bubble towards the
 * target, and that every page with tips is reachable from a real route.
 */
class CoachMarkLayoutTest {

    private val screenWidth = 1080f
    private val screenHeight = 2340f
    private val bubbleWidth = 700f
    private val bubbleHeight = 400f
    private val gap = 32f
    private val margin = 48f

    private fun layoutFor(
        target: Rect,
        width: Float = screenWidth,
        height: Float = screenHeight,
        bubbleW: Float = bubbleWidth,
        bubbleH: Float = bubbleHeight
    ) = computeCoachMarkLayout(
        target = target,
        screenWidth = width,
        screenHeight = height,
        bubbleWidth = bubbleW,
        bubbleHeight = bubbleH,
        gap = gap,
        margin = margin
    )

    @Test
    fun `room below places the bubble under the target and points up`() {
        val target = Rect(200f, 300f, 600f, 420f)

        val layout = layoutFor(target)

        assertEquals(CoachMarkSide.BELOW, layout.side)
        // Horizontally centred on the target (400), not on the screen.
        assertEquals(IntOffset(50, 452), layout.bubbleTopLeft)
        assertEquals(400f, layout.arrowTip.x, 0.01f)
        assertEquals(420f, layout.arrowTip.y, 0.01f)
        assertEquals(400f, layout.arrowBase.x, 0.01f)
        assertEquals(452f, layout.arrowBase.y, 0.01f)
        assertTrue("arrow must sit on the bubble edge", layout.arrowBase.y > layout.arrowTip.y)
    }

    @Test
    fun `no room below flips the bubble above the target`() {
        val target = Rect(200f, 1800f, 600f, 1950f)

        val layout = layoutFor(target)

        assertEquals(CoachMarkSide.ABOVE, layout.side)
        assertEquals(1368, layout.bubbleTopLeft.y)
        assertEquals(1800f, layout.arrowTip.y, 0.01f)
        assertEquals(1768f, layout.arrowBase.y, 0.01f)
        assertTrue("arrow must leave the bubble's bottom edge", layout.arrowBase.y < layout.arrowTip.y)
    }

    @Test
    fun `a target too tall for above or below puts the bubble on the right`() {
        val target = Rect(100f, 100f, 500f, 500f)

        val layout = layoutFor(target, height = 600f, bubbleW = 400f, bubbleH = 300f)

        assertEquals(CoachMarkSide.RIGHT, layout.side)
        // Bubble starts one gap past the target's right edge.
        assertEquals(532, layout.bubbleTopLeft.x)
        assertEquals(500f, layout.arrowTip.x, 0.01f)
        assertEquals(532f, layout.arrowBase.x, 0.01f)
        // Arrow leaves the bubble's left edge and points back at the target.
        assertTrue(layout.arrowBase.x > layout.arrowTip.x)
        assertEquals(layout.arrowTip.y, layout.arrowBase.y, 0.01f)
    }

    @Test
    fun `a target too tall and too far right puts the bubble on the left`() {
        val target = Rect(700f, 100f, 1000f, 500f)

        val layout = layoutFor(target, height = 600f, bubbleW = 400f, bubbleH = 300f)

        assertEquals(CoachMarkSide.LEFT, layout.side)
        assertEquals(268, layout.bubbleTopLeft.x)
        assertEquals(700f, layout.arrowTip.x, 0.01f)
        assertEquals(668f, layout.arrowBase.x, 0.01f)
        assertTrue(layout.arrowBase.x < layout.arrowTip.x)
    }

    @Test
    fun `a bubble never leaves the screen at the edges`() {
        // Near the left edge a centred bubble would start at -250.
        val left = layoutFor(Rect(0f, 300f, 200f, 420f))
        assertEquals(margin.toInt(), left.bubbleTopLeft.x)

        // Near the right edge it would end past the screen.
        val right = layoutFor(Rect(screenWidth - 200f, 300f, screenWidth, 420f))
        assertEquals((screenWidth - bubbleWidth - margin).toInt(), right.bubbleTopLeft.x)

        // Near the bottom it cannot be placed below, so it flips above.
        val bottom = layoutFor(Rect(400f, screenHeight - 200f, 700f, screenHeight - 80f))
        assertEquals(CoachMarkSide.ABOVE, bottom.side)
        assertTrue(bottom.bubbleTopLeft.y >= margin.toInt())
    }

    @Test
    fun `a bubble wider than the screen still clamps at the margin instead of crashing`() {
        val layout = computeCoachMarkLayout(
            target = Rect(100f, 100f, 200f, 200f),
            screenWidth = 300f,
            screenHeight = 600f,
            bubbleWidth = 400f,
            bubbleHeight = 100f,
            gap = 16f,
            margin = 24f
        )

        assertEquals(24, layout.bubbleTopLeft.x)
        // The arrow stays inside the bubble's padded span.
        assertTrue(layout.arrowBase.x >= 24f)
        assertTrue(layout.arrowBase.x <= 24f + 400f)
    }

    @Test
    fun `a bubble narrower than the arrow padding does not throw`() {
        val layout = computeCoachMarkLayout(
            target = Rect(100f, 100f, 300f, 200f),
            screenWidth = 1080f,
            screenHeight = 2340f,
            bubbleWidth = 10f,
            bubbleHeight = 10f,
            gap = 16f,
            margin = 24f
        )

        // Centred on the target, but the inverted arrow range collapses to its
        // lower bound rather than throwing from coerceIn.
        assertEquals(195, layout.bubbleTopLeft.x)
        assertTrue(layout.arrowTip.x.isFinite())
        assertTrue(layout.arrowBase.x.isFinite())
    }

    @Test
    fun `every route that owns a page maps to exactly that page`() {
        assertEquals("home", coachMarkPageFor("home"))
        assertEquals("listing", coachMarkPageFor("listing/{category}?focusSearch={focusSearch}"))
        assertEquals("product", coachMarkPageFor("product/{productId}"))
        assertEquals("shopping-list", coachMarkPageFor("shopping-list"))
        assertEquals("cart", coachMarkPageFor("cart"))
        assertEquals("account", coachMarkPageFor("account"))
    }

    @Test
    fun `routes without a tour map to nothing`() {
        assertNull(coachMarkPageFor(""))
        assertNull(coachMarkPageFor("orders"))
        assertNull(coachMarkPageFor("order/{orderId}"))
        assertNull(coachMarkPageFor("legal/privacy"))
        assertNull(coachMarkPageFor("requests"))
        assertNull(coachMarkPageFor("favourites"))
    }

    @Test
    fun `every page with tips is reachable from a real route`() {
        val routes = listOf(
            "home",
            "listing/{category}?focusSearch={focusSearch}",
            "product/{productId}",
            "shopping-list",
            "cart",
            "account"
        ).mapNotNull { route -> coachMarkPageFor(route) }.toSet()

        assertEquals(CoachTipCatalog.pages, routes)
    }

    @Test
    fun `tip target ids are unique inside a page`() {
        CoachTipCatalog.pages.forEach { page ->
            val tips = CoachTipCatalog.tipsFor(page).orEmpty()
            assertTrue("$page has no tips", tips.isNotEmpty())
            assertEquals(
                "$page has duplicate target ids",
                tips.size,
                tips.map { it.targetId }.toSet().size
            )
            assertEquals(
                "$page has an untargeted or blank tip",
                emptyList<String>(),
                tips.filter { it.targetId.isBlank() || it.title.isBlank() || it.body.isBlank() }
                    .map { it.targetId }
            )
        }
    }
}
