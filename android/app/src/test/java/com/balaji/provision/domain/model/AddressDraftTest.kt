package com.balaji.provision.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AddressDraftTest {

    @Test
    fun `valid draft normalizes indian mobile number`() {
        val draft = validDraft().copy(phone = "+91 98765-43210")

        assertNull(draft.validate())
        assertEquals("9876543210", draft.normalizedPhone())
    }

    @Test
    fun `draft rejects missing required fields`() {
        val draft = validDraft().copy(
            recipientName = " ",
            addressLines = "",
            city = "",
            state = "",
            postalCode = "123"
        )

        assertEquals("Enter the recipient name.", draft.validate())
        assertNotNull(draft.validate())
    }

    @Test
    fun `draft rejects invalid phone`() {
        val draft = validDraft().copy(phone = "12345")

        assertEquals("Enter a valid 10-digit mobile number.", draft.validate())
    }

    @Test
    fun `draft rejects invalid pin code`() {
        val draft = validDraft().copy(postalCode = "12345A")

        assertEquals("Enter a valid 6-digit PIN code.", draft.validate())
    }

    @Test
    fun `draft rejects a partial location pair`() {
        val draft = validDraft().copy(lat = 12.9716, lng = null)

        assertEquals("Location needs both latitude and longitude.", draft.validate())
    }

    @Test
    fun `draft rejects an address with no map pin at all`() {
        // The drawn delivery zones are the server's gate, and a polygon can only be
        // tested against a point (2026-12-01): an address with no fix can never be
        // delivered to, so it must not be saveable either.
        assertEquals(
            "Set the exact location on the map to continue.",
            validDraft().copy(lat = null, lng = null).validate()
        )
    }

    @Test
    fun `draft rejects out-of-range coordinates`() {
        val draft = validDraft().copy(lat = 91.0, lng = 77.5946)

        assertEquals("Invalid location coordinates.", draft.validate())
    }

    @Test
    fun `draft accepts valid coordinates`() {
        val draft = validDraft().copy(lat = 12.9716, lng = 77.5946)

        assertNull(draft.validate())
    }

    @Test
    fun `draft rejects the null island a device reports with no fix`() {
        // (0,0) passes a range test, so it needs its own rule: it is never a doorstep.
        val draft = validDraft().copy(lat = 0.0, lng = 0.0)

        assertEquals(
            "That location is not usable. Pick a spot on the map.",
            draft.validate()
        )
    }

    @Test
    fun `draft rejects non-finite coordinates`() {
        // NaN and Infinity compare false against every range bound, so without an
        // explicit test they would be stored as a plausible address.
        assertEquals(
            "Invalid location coordinates.",
            validDraft().copy(lat = Double.NaN, lng = 77.5946).validate()
        )
        assertEquals(
            "Invalid location coordinates.",
            validDraft().copy(lat = 12.9716, lng = Double.POSITIVE_INFINITY).validate()
        )
    }

    @Test
    fun `draft still allows a real coordinate close to zero`() {
        // The (0,0) rule must not reject the equator or the Greenwich meridian itself.
        assertNull(validDraft().copy(lat = 0.0, lng = 77.5946).validate())
        assertNull(validDraft().copy(lat = 12.9716, lng = 0.0).validate())
    }

    @Test
    fun `saving without a live fix is refused whatever the form carries`() {
        // Owner decision 2026-12-08: a fresh device fix is compulsory. A point already in the
        // form (an old saved address, an area suggestion) must never be mistaken for one.
        val draft = validDraft().copy(lat = 1.0, lng = 2.0)

        assertNull(draft.withSavedLocation(null, 77.5946))
        assertNull(draft.withSavedLocation(12.9716, null))
    }

    @Test
    fun `a dragged point refines the live fix but cannot replace it`() {
        // Owner decision 2026-12-10: dragging is optional. With no fix there is nothing to
        // refine, so an adjustment on its own must not satisfy the compulsory step.
        val draft = validDraft()

        assertNull(draft.withSavedLocation(null, null, 12.9716, 77.5946))

        val adjusted = draft.withSavedLocation(18.5204, 73.8567, 12.9716, 77.5946)
        assertNotNull(adjusted)
        assertEquals(12.9716, adjusted!!.lat!!, 0.0)
        assertEquals(77.5946, adjusted.lng!!, 0.0)
    }

    @Test
    fun `with no drag the live fix itself is saved`() {
        val draft = validDraft()

        val saved = draft.withSavedLocation(12.9716, 77.5946)

        assertNotNull(saved)
        assertEquals(12.9716, saved!!.lat!!, 0.0)
        assertEquals(77.5946, saved.lng!!, 0.0)
    }

    @Test
    fun `saving keeps every other field untouched`() {
        val draft = validDraft()

        val saved = draft.withSavedLocation(12.9716, 77.5946)!!

        assertEquals(draft.copy(lat = 12.9716, lng = 77.5946), saved)
    }

    @Test
    fun `text rules are reported without needing a location`() {
        // The editor validates text before it asks for a location, so a half-filled form is
        // told what is missing instead of being sent off to fetch GPS first.
        assertEquals(
            "Enter the recipient name.",
            validDraft().copy(recipientName = "").validateText()
        )
        assertNull(validDraft().validateText())
    }

    @Test
    fun `saved address builds a complete display address`() {
        val address = SavedAddress(
            id = "address-1",
            label = "Home",
            recipientName = "Asha",
            phone = "9876543210",
            addressLines = "12, MG Road",
            landmark = "Near temple",
            area = "Shivaji Nagar",
            city = "Pune",
            state = "Maharashtra",
            postalCode = "411005",
            isDefault = true,
            lat = 18.5204,
            lng = 73.8567
        )

        assertEquals(
            "12, MG Road, Near temple, Shivaji Nagar, Pune, Maharashtra - 411005",
            address.fullAddress()
        )
    }

    private fun validDraft() = AddressDraft(
        label = "Home",
        recipientName = "Asha",
        phone = "9876543210",
        addressLines = "12, MG Road",
        landmark = "Near temple",
        area = "Shivaji Nagar",
        city = "Pune",
        state = "Maharashtra",
        postalCode = "411005",
        isDefault = true,
        // Every draft that is meant to pass carries a pin: a drawn delivery zone can only be
        // tested against a point, so "no location" is never a valid address (2026-12-01).
        lat = 18.5204,
        lng = 73.8567
    )
}
