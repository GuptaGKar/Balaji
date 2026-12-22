package com.balaji.provision.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ShoppingListTextTest {

    private fun read(text: String) = parseShoppingText(text).map { it.item to it.quantity }

    @Test
    fun `a line with commas becomes one entry per item`() {
        assertEquals(
            listOf("chini" to "2kg", "atta" to "5 kg", "doodh" to "2"),
            read("chini 2kg, atta 5 kg,doodh 2")
        )
    }

    @Test
    fun `a pasted chat list loses its bullets, numbers and sender`() {
        assertEquals(
            listOf("Chini" to "2 kg", "atta" to "", "maggi" to "4", "Tel" to "1 ltr"),
            read("[22/12/26, 10:30 am] Lulu: 1. Chini 2 kg\n2) atta\n- maggi - 4\n\n• Tel: 1 ltr\n")
        )
    }

    @Test
    fun `the quantity can come first`() {
        assertEquals(listOf("chini" to "2 kg"), read("2 kg chini"))
        assertEquals(listOf("chini" to "2 kg", "atta" to "5 kg"), read("2 kg chini 5 kg atta"))
    }

    @Test
    fun `speech has no commas so it is cut at the quantities`() {
        assertEquals(listOf("chini" to "2 kilo", "atta" to "5 kilo"), read("chini do kilo atta paanch kilo"))
        assertEquals(listOf("चीनी" to "2 किलो", "आटा" to "5 किलो"), read("चीनी दो किलो और आटा ५ किलो"))
        assertEquals(listOf("pyaz" to "0.5 kilo", "aloo" to "1.5 kilo"), read("pyaz aadha kilo aur aloo dedh kilo"))
    }

    @Test
    fun `a pack size stays in the name and the count is the quantity`() {
        assertEquals(listOf("Maggi 70 g" to "4"), read("Maggi 70 g 4"))
        assertEquals(listOf("oil 500 g" to "2"), read("oil 2 x 500 g"))
        assertEquals(listOf("Maggi" to "4"), read("Maggi x 4"))
    }

    @Test
    fun `names with numbers or joining words are kept whole`() {
        assertEquals(listOf("5 star" to "2"), read("5 star 2"))
        assertEquals(listOf("7up" to "2"), read("7up 2"))
        assertEquals(listOf("Head and Shoulders" to "1"), read("Head and Shoulders 1"))
        assertEquals(listOf("pav" to "2"), read("pav 2"))
        assertEquals(listOf("chini" to "1.5 kg"), read("chini 1.5 kg"))
    }

    @Test
    fun `nothing useful gives no entries`() {
        assertEquals(emptyList<Pair<String, String>>(), read("  , \n 12 , -- "))
        assertEquals(60, parseShoppingText((1..200).joinToString("\n") { "item number$it" }).size)
    }
}
