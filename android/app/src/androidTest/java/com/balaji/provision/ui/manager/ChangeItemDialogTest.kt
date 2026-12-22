package com.balaji.provision.ui.manager

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.balaji.provision.domain.model.ManagerOrderLine
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChangeItemDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun twoOrderedOneSent() {
        var saved: ItemChange? = null
        val rusk = ManagerOrderLine("rusk", "Rusk", "2 x pack", 100, 200, removed = false, removedReason = null, productId = "p", qtyBase = 2, unitLabel = "pack")
        compose.setContent {
            MaterialTheme { ChangeItemDialog(rusk, step = 1, isLastItem = false, onDismiss = {}, onSave = { saved = it }) }
        }
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithContentDescription("One less").performClick()
        // A reason is asked for before it can be saved.
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNodeWithText("Damaged").performClick()
        compose.onNodeWithText("Set as out of stock").performClick()
        compose.onNodeWithText("Save").performClick()
        assertEquals(ItemChange(1, "Damaged", outOfStock = true), saved)
    }
}
