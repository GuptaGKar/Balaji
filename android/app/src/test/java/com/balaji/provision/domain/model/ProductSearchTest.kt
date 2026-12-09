package com.balaji.provision.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductSearchTest {

    private val dairy = Category(
        id = "cat-dairy",
        name = "Dairy",
        slug = "dairy",
        sortOrder = 1,
        active = true
    )

    private fun product(
        id: String,
        name: String,
        categoryId: String = "cat-dairy",
        categoryIds: Set<String> = emptySet(),
        description: String? = null,
        packSizeLabel: String? = null,
        sku: String = "SKU-$id",
        pricePaise: Long = 1000
    ) = Product(
        id = id,
        sku = sku,
        name = name,
        description = description,
        categoryId = categoryId,
        categoryIds = categoryIds,
        imagePath = null,
        quantityType = QuantityType.PACKED,
        pricePaise = pricePaise,
        priceBasisQty = 1,
        unitLabel = "pack",
        packSizeLabel = packSizeLabel,
        stepQty = 1,
        minQty = 1,
        maxQty = null,
        stockQty = 10,
        lowStockThreshold = 3,
        active = true,
        available = true
    )

    @Test
    fun `blank query returns catalogue order unchanged`() {
        val products = listOf(product("p1", "Rice"), product("p2", "Milk"))

        assertEquals(products, ProductSearch.search(products, listOf(dairy), ""))
        assertEquals(products, ProductSearch.search(products, listOf(dairy), "   "))
    }

    @Test
    fun `every word must match so order does not matter`() {
        val products = listOf(
            product("milk", "Amul Toned Milk", packSizeLabel = "500 ml"),
            product("atta", "Aashirvaad Atta", packSizeLabel = "5 kg"),
            product("other", "Amul Butter")
        )

        val forward = ProductSearch.search(products, listOf(dairy), "amul milk")
        val reverse = ProductSearch.search(products, listOf(dairy), "milk amul")

        assertEquals(listOf("milk"), forward.map { it.id })
        assertEquals(listOf("milk"), reverse.map { it.id })
    }

    @Test
    fun `a word that matches nothing rejects the product`() {
        val products = listOf(
            product("milk", "Amul Toned Milk"),
            product("atta", "Aashirvaad Atta")
        )

        assertTrue(ProductSearch.search(products, listOf(dairy), "amul atta").isEmpty())
    }

    @Test
    fun `aliases find products the customer word never appears on`() {
        val products = listOf(product("milk", "Amul Toned Milk"))

        assertEquals(listOf("milk"), ProductSearch.search(products, listOf(dairy), "doodh").map { it.id })
    }

    @Test
    fun `category name and legacy slug both match`() {
        val products = listOf(
            product("milk", "Amul Toned Milk", categoryId = "cat-dairy"),
            product("atta", "Aashirvaad Atta", categoryId = "cat-staples")
        )
        val categories = listOf(
            dairy,
            Category(id = "cat-staples", name = "Staples", slug = "dvxbxd", sortOrder = 2, active = true)
        )

        assertEquals(listOf("milk"), ProductSearch.search(products, categories, "dairy").map { it.id })
        assertEquals(listOf("atta"), ProductSearch.search(products, categories, "dvxbxd").map { it.id })
    }

    @Test
    fun `description-only hits do not lead a real name match`() {
        val products = listOf(
            product("milk", "Amul Toned Milk"),
            product("chocolate", "Choco Bar", description = "milky caramel")
        )

        assertEquals(listOf("milk"), ProductSearch.search(products, listOf(dairy), "milk").map { it.id })
    }

    @Test
    fun `compact matches still find a spaced product name`() {
        val products = listOf(product("oil", "Fortune Sunflower Oil"))

        assertEquals(listOf("oil"), ProductSearch.search(products, listOf(dairy), "sunfloweroil").map { it.id })
    }

    @Test
    fun `compact pack sizes still find a spaced pack label`() {
        val products = listOf(
            product("milk", "Amul Toned Milk", packSizeLabel = "1 L"),
            product("butter", "Amul Butter", packSizeLabel = "500 g")
        )

        assertEquals(
            listOf("milk"),
            ProductSearch.search(products, listOf(dairy), "amul 1l").map { it.id }
        )
    }

    @Test
    fun `bestMatch returns the top result or null`() {
        val products = listOf(
            product("milk", "Amul Toned Milk"),
            product("atta", "Aashirvaad Atta")
        )

        assertEquals("milk", ProductSearch.bestMatch(products, listOf(dairy), "amul milk")?.id)
        assertNull(ProductSearch.bestMatch(products, listOf(dairy), "cement"))
    }

    @Test
    fun `secondary category membership drives listing and search`() {
        val product = product(
            id = "p1",
            name = "Ghee",
            categoryId = "cat-dairy",
            categoryIds = setOf("cat-dairy", "cat-staples")
        )

        assertTrue(isInCategory(product, "cat-staples"))
        assertFalse(isInCategory(product, "cat-missing"))
    }

    @Test
    fun `isInCategory falls back to the primary on an unmigrated product`() {
        val product = product(id = "p1", name = "Ghee", categoryId = "cat-dairy")

        assertTrue(isInCategory(product, "cat-dairy"))
        assertFalse(isInCategory(product, "cat-staples"))
    }

    @Test
    fun `tokens split punctuation and collapse duplicates`() {
        assertEquals(listOf("500", "ml", "milk"), ProductSearch.tokens("500 ml,  milk milk!"))
        assertEquals(listOf("500ml", "milk"), ProductSearch.tokens("500ml,  milk milk!"))
    }
}
