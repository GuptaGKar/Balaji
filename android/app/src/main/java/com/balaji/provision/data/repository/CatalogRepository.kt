package com.balaji.provision.data.repository

import com.balaji.provision.domain.model.Category
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.SearchWords
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CatalogRepository @Inject constructor() {

    private val _catalogueVersion = MutableStateFlow(0)

    /**
     * Increments whenever the live catalogue is replaced. Screens that match against
     * the catalogue (the shopping list) collect this instead of polling, so a list
     * opened while the first load is still running resolves as soon as it arrives.
     */
    val catalogueVersion: StateFlow<Int> = _catalogueVersion.asStateFlow()

    var liveProducts: List<Product> = emptyList()
        set(value) {
            field = value
            _catalogueVersion.value += 1
        }

    var liveCategories: List<Category> = emptyList()
        set(value) {
            field = value
            _catalogueVersion.value += 1
        }

    /** Other names for products. Kept from the last good load, so a failed refresh loses nothing. */
    var searchWords: SearchWords = SearchWords.None
        set(value) {
            field = value
            _catalogueVersion.value += 1
        }

    fun findProductById(id: String): Product? = liveProducts.find { it.id == id }
}
