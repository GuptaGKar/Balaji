package com.balaji.provision.ui.splash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashScreenTest {

    /** What the video measures on screen, as height over width. It must stay 16:9 upright. */
    private fun shownShape(width: Int, height: Int): Float {
        val (x, y) = cropScale(width, height)
        assertTrue("covers the screen", x >= 0.999f && y >= 0.999f)
        return height * y / (width * x)
    }

    @Test
    fun `the video fills any screen without being stretched`() {
        listOf(1080 to 2340, 1080 to 1920, 720 to 1280, 1600 to 2560, 2560 to 1600).forEach { (w, h) ->
            assertEquals("$w x $h", 1920f / 1080f, shownShape(w, h), 0.001f)
        }
    }

    @Test
    fun `a view that has no size yet is left alone`() {
        assertEquals(1f to 1f, cropScale(0, 0))
    }
}
