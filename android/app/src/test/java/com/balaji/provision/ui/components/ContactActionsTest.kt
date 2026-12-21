package com.balaji.provision.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Synthetic numbers and coordinates only.
class ContactActionsTest {

    @Test
    fun `tel uri keeps digits and a leading plus`() {
        assertEquals("tel:9000000001", telUri("9000000001"))
        assertEquals("tel:+919000000001", telUri(" +91 90000-00001 "))
    }

    @Test
    fun `tel uri drops anything that is not part of a number`() {
        assertEquals("tel:9000000001", telUri("9000000001;ext=#*"))
    }

    @Test
    fun `missing phone gives no uri`() {
        assertNull(telUri(null))
        assertNull(telUri(""))
        assertNull(telUri("   "))
        assertNull(telUri("not recorded"))
    }

    @Test
    fun `map pin needs both coordinates on the globe`() {
        assertTrue(isMapPin(12.5, 77.5))
        assertFalse(isMapPin(null, 77.5))
        assertFalse(isMapPin(12.5, null))
        assertFalse(isMapPin(91.0, 77.5))
        assertFalse(isMapPin(12.5, 181.0))
        assertFalse(isMapPin(Double.NaN, 77.5))
    }

    @Test
    fun `geo uri encodes the label`() {
        assertEquals(
            "geo:12.5,77.5?q=12.5,77.5(Order%20BPS-1%26x)",
            geoUri(12.5, 77.5, "Order BPS-1&x")
        )
    }

    @Test
    fun `web fallback points at the destination`() {
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=12.5,77.5",
            mapsWebUrl(12.5, 77.5)
        )
    }
}
