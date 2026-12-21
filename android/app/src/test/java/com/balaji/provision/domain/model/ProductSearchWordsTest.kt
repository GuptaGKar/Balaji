package com.balaji.provision.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Searching by the names people use at home: "chini", "chawal ka atta", "आटा". */
class ProductSearchWordsTest {

    private val names = listOf(
        "Aashirvaad Atta 5kg", "Bajre ka Atta", "Rice Flour", "Wheat Flour (Atta)", "Sugar Loose",
        "Dalchini", "Shakkar", "New PR Chawal", "Kala Chana", "Chana Dal", "Aluminium Foil 9mtr",
        "Fortune Mustard Oil 1 L", "Til White", "Vanilla Wafers", "Keya Tangy Tomato Soup",
        "Dove Soap", "Mother dairy atta cookies 150 g", "Madhusudhan full cream milk 500 ml"
    )
    private val products = names.map(::product)
    private val words = SearchWords(
        groups = listOf(
            listOf("sugar", "chini", "cheeni", "चीनी"),
            listOf("jaggery powder", "shakkar"),
            listOf("flour", "atta", "aata", "आटा"),
            listOf("rice", "chawal", "चावल"),
            listOf("rice flour", "chawal ka atta", "चावल का आटा"),
            listOf("wheat", "gehu", "gehun"),
            listOf("wheat flour", "gehu ka atta"),
            listOf("millet flour", "bajre ka atta"),
            listOf("oil", "tel"), listOf("mustard oil", "sarson ka tel"),
            listOf("sesame", "til"), listOf("soap", "sabun"), listOf("milk", "doodh"),
            listOf("black chickpeas", "kala chana")
        ),
        byProduct = mapOf("Aashirvaad Atta 5kg" to listOf("gehu ka atta", "wheat flour"))
    )

    private fun product(name: String) = Product(
        id = name, sku = "X", name = name, description = null, categoryId = "c",
        imagePath = null, quantityType = QuantityType.PACKED, pricePaise = 1000,
        priceBasisQty = 1, unitLabel = "pack", packSizeLabel = null, stepQty = 1, minQty = 1,
        maxQty = null, stockQty = 10, lowStockThreshold = 1, active = true, available = true
    )

    private fun find(query: String, using: SearchWords = words) =
        ProductSearch.search(products, emptyList(), query, using).map { it.id }

    @Test
    fun `chini finds sugar first in every spelling and script`() {
        listOf("chini", "cheeni", "Chini ", "चीनी", "chinni").forEach {
            assertEquals(it, "Sugar Loose", find(it).firstOrNull())
        }
        assertFalse("a different product here", "Shakkar" in find("chini"))
    }

    @Test
    fun `the listing keeps the best match on top`() {
        val found = ProductSearch.search(products, emptyList(), "chini", words)
        assertEquals(
            listOf("Sugar Loose", "Dalchini"),
            found.toVariantGroups(keepOrder = true).map { it.baseName }
        )
    }

    @Test
    fun `a phrase is understood as a whole`() {
        assertEquals("Rice Flour", find("chawal ka atta").first())
        assertEquals("Rice Flour", find("चावल का आटा").first())
        assertFalse("New PR Chawal" in find("chawal ka atta"))
        assertEquals("Bajre ka Atta", find("millet flour").single())
        assertEquals("Fortune Mustard Oil 1 L", find("sarson ka tel").single())
        assertEquals("Kala Chana", find("black chickpeas").single())
    }

    @Test
    fun `a product's own other names find it beside the shared list`() {
        val found = find("gehu ka atta")
        assertTrue("Aashirvaad Atta 5kg" in found)
        assertTrue("Wheat Flour (Atta)" in found)
        assertFalse("Rice Flour" in found)
        assertFalse("Bajre ka Atta" in found)
    }

    @Test
    fun `other names combine with a brand or a size`() {
        assertEquals(listOf("Aashirvaad Atta 5kg"), find("aashirvaad flour"))
        assertEquals(listOf("Madhusudhan full cream milk 500 ml"), find("doodh 500ml"))
    }

    @Test
    fun `an other name matches whole words, not letters inside another word`() {
        assertEquals(listOf("Til White"), find("sesame"))
        assertEquals(listOf("Fortune Mustard Oil 1 L"), find("tel"))
    }

    @Test
    fun `a word that names a real product keeps its own meaning`() {
        assertEquals(listOf("Keya Tangy Tomato Soup"), find("soup"))
        assertEquals(listOf("Dove Soap"), find("sabun"))
    }

    @Test
    fun `a whole word leads over the start of a longer word`() {
        val shelf = listOf("Haldiram Bhujia", "Everest Turmeric Powder", "Dalda Oil", "Moong Dal")
            .map(::product)
        val list = SearchWords(listOf(listOf("turmeric", "haldi")))
        val top = { query: String ->
            ProductSearch.search(shelf, emptyList(), query, list).first().id
        }
        assertEquals("Everest Turmeric Powder", top("haldi"))
        assertEquals("Moong Dal", top("dal"))
    }

    @Test
    fun `a product really called that leads over one also called that`() {
        val shelf = listOf("Kurkure Masala", "Uncle Chips Salted").map(::product)
        val also = SearchWords(byProduct = mapOf("Kurkure Masala" to listOf("chips", "namkeen")))
        assertEquals(
            listOf("Uncle Chips Salted", "Kurkure Masala"),
            ProductSearch.search(shelf, emptyList(), "chips", also).map { it.id }
        )
        assertEquals(
            listOf("Kurkure Masala"),
            ProductSearch.search(shelf, emptyList(), "namkeen", also).map { it.id }
        )
    }

    @Test
    fun `without a list search still works on names`() {
        assertEquals(listOf("Sugar Loose"), find("sugar", SearchWords.None))
        assertEquals(names, find("", SearchWords.None))
        assertTrue(find("zzzz").isEmpty())
    }

    @Test
    fun `hindi words keep their vowel signs`() {
        assertEquals(listOf("चीनी", "1kg"), ProductSearch.tokens("चीनी, 1kg"))
        assertEquals(ProductSearch.tokens("\u0921\u093C"), ProductSearch.tokens("\u095C"))
    }
}
