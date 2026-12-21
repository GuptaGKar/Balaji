package com.balaji.provision.ui.components

import com.balaji.provision.domain.model.CartItem
import org.junit.Assert.assertEquals
import org.junit.Test

class BasketPreviewTest {

    private fun preview(vararg ids: String) =
        basketPreview(ids.map { CartItem(it, 1) }) { null }

    @Test
    fun `up to three products are pictured with nothing left over`() {
        assertEquals(0, preview().pictures.size)
        assertEquals(listOf("a"), preview("a").pictures.map { it.productId })
        assertEquals(listOf("c", "b", "a"), preview("a", "b", "c").pictures.map { it.productId })
        assertEquals(0, preview("a", "b", "c").more)
    }

    @Test
    fun `beyond three the newest are pictured and the rest are counted`() {
        val preview = preview("a", "b", "c", "d", "e")
        assertEquals(listOf("e", "d", "c"), preview.pictures.map { it.productId })
        assertEquals(2, preview.more)
    }

    @Test
    fun `an item missing from the catalogue still has a tile`() {
        assertEquals(null, preview("gone").pictures.single().imagePath)
    }
}
