package com.balaji.provision.ui.manager

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.balaji.provision.domain.model.LowStockProduct
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StaffProductsScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun oneRowOffersStockAndPrice() {
        var stock: LowStockProduct? = null
        var price: Product? = null
        compose.setContent {
            MaterialTheme {
                ProductsTab(
                    state = ManagerUiState(products = listOf(product())), lowOnly = false, onLowOnly = {},
                    onSearch = {}, onRetry = {}, onStock = { stock = it }, onPrice = { price = it }
                )
            }
        }
        compose.onNodeWithContentDescription("Change stock of Rice").performClick()
        compose.onNodeWithContentDescription("Change price of Rice").performClick()
        assertEquals("rice", stock?.id)
        assertEquals(20L, stock?.stockQty)
        assertEquals(12000L, price?.pricePaise)
    }

    @Test
    fun searchNarrowsTheList() {
        val state = mutableStateOf(
            ManagerUiState(products = listOf(product(), product().copy(id = "oil", sku = "OIL-1", name = "Oil")))
        )
        compose.setContent {
            MaterialTheme {
                ProductsTab(
                    state = state.value, lowOnly = false, onLowOnly = {},
                    onSearch = { state.value = state.value.copy(productSearch = it) },
                    onRetry = {}, onStock = {}, onPrice = {}
                )
            }
        }
        compose.onNodeWithText("Product name or SKU").performTextInput("ZZZ-99")
        compose.onNodeWithText("No products found.").assertIsDisplayed()
    }

    @Test
    fun stockEditorHasNoPriceMode() {
        compose.setContent {
            MaterialTheme {
                AdjustStockDialog(
                    product = product().toStockAdjustmentProduct(),
                    stockBusy = false, error = null,
                    onDismiss = {}, onConfirmStock = { _, _ -> }, onOutOfStock = {}
                )
            }
        }
        compose.onNodeWithText("Adjust Price & MRP").assertDoesNotExist()
        compose.onNodeWithText("Save Price").assertDoesNotExist()
        compose.onNodeWithText("Save Stock").assertIsDisplayed()
    }

    @Test
    fun failedSaveShowsErrorInsideEditorAndRetainsEnteredQuantity() {
        val error = mutableStateOf<String?>(null)
        compose.setContent {
            MaterialTheme {
                AdjustStockDialog(
                    product = product().toStockAdjustmentProduct(),
                    stockBusy = false, error = error.value,
                    onDismiss = {}, onConfirmStock = { _, _ -> }, onOutOfStock = {}
                )
            }
        }
        compose.onNodeWithText("Quantity in packs").performTextInput("3")
        compose.runOnIdle { error.value = "Could not reach the store" }
        compose.onNodeWithText("Could not reach the store").assertIsDisplayed()
        compose.onNodeWithText("3").assertIsDisplayed()
    }

    @Test
    fun oneTapAddsStockAndEmptiesIt() {
        var added = 0L
        var emptied = false
        compose.setContent {
            MaterialTheme {
                AdjustStockDialog(
                    product = product().toStockAdjustmentProduct(), stockBusy = false, error = null,
                    onDismiss = {}, onConfirmStock = { delta, _ -> added = delta }, onOutOfStock = { emptied = true }
                )
            }
        }
        compose.onNodeWithText("+20").performClick()
        assertEquals(20L, added)
        compose.onNodeWithText("Remove stock").performClick()
        compose.onNodeWithText("Set as out of stock").performClick()
        assertEquals(true, emptied)
    }

    private fun product() = Product(
        id = "rice", sku = "RICE-1", name = "Rice", categoryId = "test",
        description = null, imagePath = null, packSizeLabel = "1 pack", maxQty = null,
        quantityType = QuantityType.PACKED, pricePaise = 12000, priceBasisQty = 1,
        unitLabel = "pack", stepQty = 1, minQty = 1, stockQty = 20,
        lowStockThreshold = 2, active = true, available = true
    )
}
