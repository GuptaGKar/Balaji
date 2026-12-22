package com.balaji.provision.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several items said in one breath, with the store's own product names. */
class SpokenListTest {

    private val names = listOf(
        "Britannia rusk 250 g", "Butterman elaichi rusk 500 g", "Mario rusk 60 g", "Muskan rusk 400 g",
        "Britannia brown bread 400g", "Daddy burger buns 200g", "Madhusudhan full cream milk 500 ml",
        "Madhusudhan dahi pack 140g", "Madhusudhan panneer 180g", "Amul Fresh Cream 250 ml",
        "Sugar Loose", "Wheat Flour (Atta)", "Aashirvaad Atta 5kg", "Rice Flour", "New PR Chawal",
        "Toor Dal", "Moong Dal", "Tata salt 1 kg", "Tata Tea Premium 30g", "Maggi 70 g", "5 star 35 g",
        "Cadbury 5 Star Softer Bar", "Onion", "Aaloo", "Haldi Powder", "Dove Soap", "Colgate Active Salt Toothpaste 100 g",
        "Everest Pav Bhaji Masala", "Fortune Mustard Oil 1 L", "Parle mango bite 195 g", "Regal Coconut Biscuits",
        "Head and Shoulder Shampoo", "Elaichi", "Pasta", "Frooti 150 ml"
    )
    private val products = names.map { name ->
        Product(
            id = name, sku = "X", name = name, description = null, categoryId = "c", imagePath = null,
            quantityType = QuantityType.PACKED, pricePaise = 1000, priceBasisQty = 1, unitLabel = "pack",
            packSizeLabel = null, stepQty = 1, minQty = 1, maxQty = null, stockQty = 10,
            lowStockThreshold = 1, active = true, available = true
        )
    }
    private val words = SearchWords(
        groups = listOf(
            listOf("sugar", "chini", "cheeni", "चीनी"), listOf("flour", "atta", "aata", "आटा"),
            listOf("rice", "chawal", "चावल"), listOf("rice flour", "chawal ka atta"),
            listOf("milk", "doodh", "दूध"), listOf("tea", "chai", "chai patti"), listOf("salt", "namak", "नमक"),
            listOf("onion", "pyaz", "प्याज"), listOf("potato", "aaloo", "aloo"), listOf("soap", "sabun"),
            listOf("mustard oil", "sarson ka tel"), listOf("curd", "dahi"), listOf("oil", "tel")
        )
    )
    private val reader = SpokenListReader(ProductSearch.nameTest(products, words))

    private fun read(vararg heard: String) = reader.read(heard.toList()).map { it.item to it.quantity }
    private fun found(item: String) = ProductSearch.search(products, emptyList(), item, words).firstOrNull()?.id

    @Test
    fun `items without quantities are told apart`() {
        assertEquals(listOf("rusk" to "", "bread" to "", "milk" to ""), read("rusk bread milk"))
        assertEquals(
            listOf("toor dal" to "", "chawal" to "", "haldi" to "", "sabun" to ""),
            read("toor dal chawal haldi sabun")
        )
    }

    @Test
    fun `rusk between two weighed items is not lost`() {
        assertEquals(
            listOf("chini" to "2 kilo", "rusk" to "", "atta" to "5 kilo"),
            read("chini 2 kilo rusk atta 5 kilo")
        )
        assertEquals(
            listOf("chini" to "2 kg", "rusk" to "", "bread" to "1 packet"),
            read("2 kg chini rusk 1 packet bread")
        )
    }

    @Test
    fun `a number in words is a count when it stands between items`() {
        assertEquals(listOf("rusk" to "2", "bread" to "1"), read("rusk do bread ek"))
        assertEquals(listOf("rusk" to "2", "bread" to "1"), read("two rusk one bread"))
        assertEquals(listOf("pyaz" to "0.5 kilo", "rusk" to "3 packet"), read("pyaz aadha kilo rusk teen packet"))
    }

    @Test
    fun `polite words are not items`() {
        assertEquals(
            listOf("rusk" to "", "doodh" to "2 packet"),
            read("bhaiya mujhe rusk chahiye aur doodh 2 packet de do please")
        )
        assertEquals(listOf("milk" to "", "bread" to ""), read("I want some milk and also bread"))
    }

    @Test
    fun `long names stay whole`() {
        assertEquals(listOf("chawal ka atta" to "1 kilo", "rusk" to ""), read("chawal ka atta 1 kilo rusk"))
        assertEquals(listOf("pav bhaji masala" to "", "sarson ka tel" to ""), read("pav bhaji masala sarson ka tel"))
        assertEquals(listOf("5 star" to "", "rusk" to ""), read("5 star rusk"))
        assertEquals(listOf("maggi 70 g" to "4", "rusk" to ""), read("maggi 70 g 4 rusk"))
        assertEquals(listOf("mango bite" to "", "frooti" to ""), read("mango bite frooti"))
    }

    @Test
    fun `the guess the store can sell wins`() {
        assertEquals(listOf("rusk" to "", "bread" to ""), read("xyz bread", "rusk bread"))
        // Heard slightly wrong every time, it still finds rusk.
        listOf("risk", "rask", "rust", "rusks").forEach {
            assertEquals(it, 1, read("$it milk").count { (item) -> item == it })
            assertTrue(it, "rusk" in found(it).orEmpty())
        }
    }

    @Test
    fun `Hindi letters find names the store has only in English`() {
        assertEquals("rask", hindiInLatin("रस्क"))
        assertEquals("bred", hindiInLatin("ब्रेड"))
        assertEquals("maigi", hindiInLatin("मैगी"))
        assertEquals(null, hindiInLatin("rusk"))
        assertEquals(
            listOf("रस्क" to "", "ब्रेड" to "", "चीनी" to "2 किलो"), read("रस्क ब्रेड चीनी दो किलो")
        )
        assertTrue("rusk" in found("रस्क").orEmpty())
        assertTrue("bread" in found("ब्रेड").orEmpty())
        assertEquals("Maggi 70 g", found("मैगी"))
        assertEquals("Pasta", found("पास्ता"))
    }

    @Test
    fun `what the store does not sell is kept so the customer can see it`() {
        assertEquals(listOf("rusk" to "", "laptop charger" to "", "milk" to ""), read("rusk laptop charger milk"))
    }

    @Test
    fun `a quantity said after a pause has no name`() {
        assertEquals(listOf("" to "2 packet"), read("2 packet"))
        assertEquals(emptyList<Pair<String, String>>(), read("", "  "))
        assertEquals(emptyList<Pair<String, String>>(), read("please"))
    }

    @Test
    fun `only names count, not two letters or a description`() {
        val sells = ProductSearch.nameTest(products, words)
        assertTrue(sells("rusk"))
        assertFalse(sells("ru"))
        assertFalse(sells("rusk bread"))
        assertFalse(sells("2 rusk"))
    }
}
