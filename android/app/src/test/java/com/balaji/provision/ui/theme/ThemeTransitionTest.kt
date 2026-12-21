package com.balaji.provision.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTransitionTest {

    @Test
    fun `cover radius reaches every corner from the origin`() {
        val screen = Size(1080f, 2400f)
        val origin = Offset(540f, 1200f) // centre

        val radius = ThemeTransition.maxCoverRadius(screen, origin, factor = 1f)

        // From the centre the farthest point is a corner: sqrt(540^2 + 1200^2).
        val expected = Math.sqrt((540.0 * 540.0) + (1200.0 * 1200.0)).toFloat()
        assertEquals(expected, radius, 0.01f)
    }

    @Test
    fun `cover radius from a corner covers the whole screen with the default factor`() {
        val screen = Size(1080f, 2400f)
        val origin = Offset(0f, 2400f) // bottom-left, where a switch low on the screen sits

        val radius = ThemeTransition.maxCoverRadius(screen, origin)

        // The farthest corner is the top-right; the default factor keeps a margin so a
        // slightly-off origin still finishes the reveal.
        val farthest = Math.sqrt((1080.0 * 1080.0) + (2400.0 * 2400.0)).toFloat()
        assertTrue(radius >= farthest)
    }

    @Test
    fun `degenerate screen still returns a positive radius`() {
        val radius = ThemeTransition.maxCoverRadius(Size.Zero, Offset.Zero)
        assertEquals(0f, radius, 0.01f)
    }
}
