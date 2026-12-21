package com.balaji.provision.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class SavingFormatTest {

    @Test
    fun `whole rupees drop the paise`() {
        assertEquals("₹20 OFF", formatSaving(2000))
        assertEquals("₹1,23,456 OFF", formatSaving(12_345_600))
    }

    @Test
    fun `a saving with paise is shown exactly`() {
        assertEquals("₹0.33 OFF", formatSaving(33))
        assertEquals("₹12.05 OFF", formatSaving(1205))
    }
}
