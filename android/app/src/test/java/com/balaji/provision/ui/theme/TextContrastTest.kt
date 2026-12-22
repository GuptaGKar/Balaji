package com.balaji.provision.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** Small text needs 4.5:1 against whatever is behind it. Orange words used to be 2.9:1. */
class TextContrastTest {

    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    private fun assertReadable(name: String, text: Color, background: Color) {
        val ratio = contrast(text, background)
        assertTrue("$name is $ratio:1", ratio >= 4.5f)
    }

    @Test
    fun `orange words are readable in the light theme`() {
        val orange = LightAppColors.accentText
        assertReadable("on a card", orange, Color.White)
        assertReadable("on the page", orange, LightBackground)
        assertReadable("on a peach panel", orange, BrandOrangeContainer)
        assertReadable("on a grey panel", orange, LightSurface)
    }

    @Test
    fun `orange words are readable in the dark theme`() {
        val orange = DarkAppColors.accentText
        assertReadable("on a card", orange, DarkSurface)
        assertReadable("on the page", orange, DarkBackground)
        assertReadable("on a panel", orange, DarkSurfaceVariant)
    }

    @Test
    fun `the heart shows on a photo in both themes`() {
        listOf(LightAppColors, DarkAppColors).forEach {
            assertTrue(contrast(it.onPhotoPlate, it.photoPlate) >= 3f)
        }
    }
}
