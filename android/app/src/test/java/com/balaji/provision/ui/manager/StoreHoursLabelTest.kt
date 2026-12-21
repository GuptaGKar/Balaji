package com.balaji.provision.ui.manager

import com.balaji.provision.data.repository.StoreStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StoreHoursLabelTest {
    @Test
    fun `automatic hours are spelled out`() {
        assertEquals(
            "Opens 08:00 AM · closes 08:00 PM automatically",
            storeHoursLabel(StoreStatus(true, autoHours = true, opensAt = "08:00 AM", closesAt = "08:00 PM"))
        )
    }

    @Test
    fun `manual hours or missing times show nothing`() {
        assertNull(storeHoursLabel(StoreStatus(true, autoHours = false, opensAt = "08:00 AM", closesAt = "08:00 PM")))
        assertNull(storeHoursLabel(StoreStatus(true, autoHours = true, opensAt = " ", closesAt = "08:00 PM")))
    }
}
