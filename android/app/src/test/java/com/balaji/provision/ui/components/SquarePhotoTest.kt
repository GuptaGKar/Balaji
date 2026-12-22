package com.balaji.provision.ui.components

import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SquarePhotoTest {

    private val white = 0xFFFFFFFF.toInt()
    private val offWhite = 0xFFF0EFEE.toInt()
    private val wood = 0xFF8A5A2B.toInt()
    private val clear = 0x00000000

    private fun edge(vararg parts: Pair<Int, Int>) =
        parts.flatMap { (color, count) -> List(count) { color } }.toIntArray()

    @Test
    fun `a packet on white is recognised even where it touches the edge`() {
        assertTrue(isOnWhite(edge(white to 100)))
        assertTrue(isOnWhite(edge(offWhite to 100)))
        assertTrue(isOnWhite(edge(white to 40, wood to 60)))
    }

    @Test
    fun `a see-through background counts as white`() {
        assertTrue(isOnWhite(edge(clear to 100)))
    }

    @Test
    fun `a photo that fills its frame is not on white`() {
        assertFalse(isOnWhite(edge(wood to 100)))
        assertFalse(isOnWhite(edge(white to 39, wood to 61)))
    }

    @Test
    fun `a tall photo may lose its ends but a wide one keeps its letters`() {
        assertTrue("a rice bag, 3 by 4", canCrop(1080, 1440, onWhite = false))
        assertTrue("already square", canCrop(800, 800, onWhite = false))
        assertFalse("a soap box, 8 by 5", canCrop(1000, 623, onWhite = false))
        assertFalse("a strip of sachets", canCrop(275, 500, onWhite = false))
        assertFalse("a bottle on white", canCrop(1080, 1440, onWhite = true))
    }

    @Test
    fun `a crop is the square in the middle`() {
        assertEquals(IntRect(200, 0, 800, 600), centredSquare(1000, 600))
        assertEquals(IntRect(0, 200, 600, 800), centredSquare(600, 1000))
        assertEquals(IntRect(0, 0, 500, 500), centredSquare(500, 500))
    }

    @Test
    fun `a packet is shown whole, centred, with room around it`() {
        assertEquals(IntRect(125, 50, 875, 950), centredFit(1500, 1800, side = 1000, margin = 0.05f))
        assertEquals(IntRect(50, 275, 950, 725), centredFit(1000, 500, side = 1000, margin = 0.05f))
        assertEquals(IntRect(0, 0, 400, 400), centredFit(800, 800, side = 400, margin = 0f))
    }

    @Test
    fun `a failed photo is retried soon, then less and less often`() {
        assertEquals(listOf(3_000L, 12_000L, 48_000L, 192_000L, 300_000L, 300_000L), (1..6).map(::photoRetryDelayMs))
    }

    @Test
    fun `a sliver of a photo still has a size`() {
        val target = centredFit(4000, 1, side = 100, margin = 0.05f)
        assertTrue(target.width > 0 && target.height > 0)
    }
}
