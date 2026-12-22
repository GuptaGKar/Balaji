package com.balaji.provision.ui.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.BuildConfig
import com.balaji.provision.data.network.CategoryResponse
import com.balaji.provision.data.network.SupabaseApi
import com.balaji.provision.data.network.toDomain
import com.balaji.provision.data.repository.CatalogRepository
import com.balaji.provision.domain.model.Category
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.ProductSearch
import com.balaji.provision.domain.model.ProductVariantGroup
import com.balaji.provision.domain.model.SearchWords
import com.balaji.provision.domain.model.isInCategory
import com.balaji.provision.domain.model.toVariantGroups
import com.balaji.provision.domain.model.variantsMatch
import com.balaji.provision.data.network.ProductResponse
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.Response
import javax.inject.Inject

@HiltViewModel
class ProductViewModel @Inject constructor(
    private val api: SupabaseApi,
    private val catalogRepository: CatalogRepository
) : ViewModel() {

    private val _categories = MutableStateFlow<List<Category>>(emptyList())
    val categories = _categories.asStateFlow()
    
    private val _allProducts = MutableStateFlow<List<Product>>(emptyList())

    private val _allGroups = MutableStateFlow<List<ProductVariantGroup>>(emptyList())

    /**
     * Everything the store sells. Home, Categories and the basket bar read this one:
     * [variantGroups] keeps the last category and search after the customer has left the listing.
     */
    val allGroups = _allGroups.asStateFlow()

    private val _variantGroups = MutableStateFlow<List<ProductVariantGroup>>(emptyList())

    /** The listing: [allGroups] narrowed to the selected category and search. */
    val variantGroups = _variantGroups.asStateFlow()

    private val _products = MutableStateFlow<List<Product>>(emptyList())
    val products = _products.asStateFlow()
    
    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory = _selectedCategory.asStateFlow()
    
    private val _searchQuery = MutableStateFlow("")
    val searchQuery = _searchQuery.asStateFlow()
    
    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private var loadJob: Job? = null

    /** Cancels the pending debounced filter when a new query arrives. */
    private var searchJob: Job? = null

    init {
        // Show the last live catalogue immediately when returning to the tab,
        // then refresh in the background.
        if (catalogRepository.liveCategories.isNotEmpty()) {
            _categories.value = catalogRepository.liveCategories
            showCatalogue(catalogRepository.liveProducts)
            filterProducts()
        }
        loadData()
    }

    private fun showCatalogue(products: List<Product>) {
        _allProducts.value = products
        _allGroups.value = products.toVariantGroups()
    }

    /** Coming back to the app: try again if the last load failed, for example without a signal. */
    fun reloadIfNeeded() {
        if (_error.value != null || _allProducts.value.isEmpty()) loadData()
    }

    fun loadData() {
        // A tab switch and an explicit retry can arrive together. Keep a single
        // in-flight fetch instead of duplicating the two catalogue requests.
        if (loadJob?.isActive == true) return
        loadSearchWords()
        loadJob = viewModelScope.launch {
            // A refresh always reports progress, cached content or not: the screens decide what
            // to show for it (skeleton only while there is nothing on screen yet - each caller
            // gates on its own `...isEmpty()`), and a caller watching the flow cannot tell an
            // in-flight refresh apart from an idle one if the flag stays false just because a
            // previous catalogue is still visible.
            _isLoading.value = true
            _error.value = null
            try {
                val anonKey = BuildConfig.SUPABASE_ANON_KEY
                val (catResponse, prodResponse) = coroutineScope {
                    val categories = async {
                        fetchCategories(anonKey)
                    }
                    val products = async {
                        fetchProducts(anonKey)
                    }
                    categories.await() to products.await()
                }

                if (catResponse.isSuccessful && prodResponse.isSuccessful) {
                    val catList = catResponse.body()?.filter { it.active }?.map { it.toDomain() } ?: emptyList()
                    val prodList = prodResponse.body()?.filter { it.active && it.available }?.map { it.toDomain() } ?: emptyList()

                    catalogRepository.liveCategories = catList
                    catalogRepository.liveProducts = prodList
                    _categories.value = catList
                    showCatalogue(prodList)
                    if (_selectedCategory.value !in catList.map { it.id }) {
                        _selectedCategory.value = null
                    }
                } else {
                    _error.value = "Could not refresh the catalogue. Pull to retry or check your connection."
                }
            } catch (e: Exception) {
                _error.value = "Could not refresh the catalogue. Check your connection and try again."
            } finally {
                filterProducts()
                _isLoading.value = false
            }
        }
    }

    /**
     * Other names for products, fetched beside the catalogue and never in its way: a slow or
     * missing list (a database without migration 20261222000001) only means plain-name search.
     */
    private fun loadSearchWords() {
        viewModelScope.launch {
            val anonKey = BuildConfig.SUPABASE_ANON_KEY
            val body = try {
                api.getSearchWords(apiKey = anonKey, auth = "Bearer $anonKey")
                    .takeIf { it.isSuccessful }?.body()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: return@launch
            catalogRepository.searchWords =
                SearchWords(groups = body.groups, byProduct = body.products)
            if (_searchQuery.value.isNotBlank()) filterProducts()
        }
    }

    /**
     * Fetches categories, falling back to the pre-image column list when the
     * live database has not had `image_path` added yet, so a pending migration
     * never blocks the customer catalogue.
     */
    private suspend fun fetchCategories(anonKey: String): Response<List<CategoryResponse>> {
        val withImage = api.getCategories(
            apiKey = anonKey,
            auth = "Bearer $anonKey"
        )
        if (withImage.isSuccessful || withImage.code() != 400) return withImage
        return api.getCategories(
            apiKey = anonKey,
            auth = "Bearer $anonKey",
            select = LEGACY_CATEGORY_SELECT
        )
    }

    private suspend fun fetchProducts(anonKey: String): Response<List<ProductResponse>> {
        // Five tiers, newest first. A database without 20261224000001 rejects the display weight.
        // One that has not run 20261203000001 rejects the
        // gallery embed with 400; one that has not run 20261105000001 also rejects the category
        // membership embed, and an older one rejects the variant columns. Each retry drops only
        // what the server actually refused, so an un-migrated store still loads its catalogue
        // instead of showing an empty shelf.
        val withDisplayWeight = api.getProducts(
            apiKey = anonKey,
            auth = "Bearer $anonKey",
            select = "$PRODUCT_SELECT_WITH_GALLERY,price_display_qty",
            limit = CATALOGUE_LIMIT
        )
        if (withDisplayWeight.isSuccessful || withDisplayWeight.code() != 400) return withDisplayWeight

        val withGallery = api.getProducts(
            apiKey = anonKey,
            auth = "Bearer $anonKey",
            select = PRODUCT_SELECT_WITH_GALLERY,
            limit = CATALOGUE_LIMIT
        )
        if (withGallery.isSuccessful || withGallery.code() != 400) return withGallery

        val withMembership = api.getProducts(
            apiKey = anonKey,
            auth = "Bearer $anonKey",
            select = PRODUCT_SELECT_WITH_MEMBERSHIP,
            limit = CATALOGUE_LIMIT
        )
        if (withMembership.isSuccessful || withMembership.code() != 400) return withMembership

        val withVariants = api.getProducts(
            apiKey = anonKey,
            auth = "Bearer $anonKey",
            limit = CATALOGUE_LIMIT
        )
        if (withVariants.isSuccessful || withVariants.code() != 400) return withVariants

        return api.getProducts(
            apiKey = anonKey,
            auth = "Bearer $anonKey",
            select = LEGACY_PRODUCT_SELECT,
            limit = CATALOGUE_LIMIT
        )
    }

    fun selectCategory(categoryId: String?) {
        _selectedCategory.value = categoryId
        filterProducts()
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
        // Debounce: filtering runs ~200 ms after the last keystroke instead of once per
        // character. The list still updates within one typing beat, but a fast query over a
        // full catalogue no longer recomputes on every key. The previous job is cancelled so
        // only the latest query ever lands; tests advance virtual time past the delay.
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            filterProducts()
        }
    }

    private fun filterProducts() {
        val catId = _selectedCategory.value
        val query = _searchQuery.value

        var filtered = _allProducts.value

        if (!catId.isNullOrBlank()) {
            // ANY membership, not just the primary. A product listed under two categories must
            // appear in both listings, and still appears exactly once here because this filters
            // the product list rather than joining to the membership table.
            filtered = filtered.filter { isInCategory(it, catId) }
        }

        // Multi-word search: every word must match, so "amul milk" and "milk amul" both find
        // the same packs and "amul atta" finds nothing instead of every Amul product.
        filtered = ProductSearch.search(
            filtered, _categories.value, query, catalogRepository.searchWords
        )

        _products.value = filtered
        _variantGroups.value = filtered.toVariantGroups(keepOrder = query.isNotBlank())
    }

    /** Finds a variant group by the id of any product in the group. */
    fun findVariantGroup(productId: String): ProductVariantGroup? =
        _variantGroups.value.firstOrNull { group ->
            group.groupId == productId || group.variants.any { it.id == productId }
        } ?: catalogRepository.liveProducts.toVariantGroups().firstOrNull { group ->
            group.groupId == productId || group.variants.any { it.id == productId }
        }

    fun clearError() {
        _error.value = null
    }

    private companion object {
        /** Keystroke-to-filter delay; long enough to skip intermediate queries, short enough to feel live. */
        const val SEARCH_DEBOUNCE_MS = 200L

        /** Column list used before the category-images migration is applied. */
        const val LEGACY_CATEGORY_SELECT = "id,name,slug,sort_order,active"

        /**
         * How many products one read returns. The Retrofit default was 100 and nothing in the app
         * paginates, so a store that grows past 100 sellable products silently loses the rest -
         * including any that a manager had just placed on the Home page, which would make a
         * published section vanish with no error anywhere. 89 products are visible today, so this
         * is a ceiling being raised before it bites, not a live outage.
         *
         * The real fix is paging; this one is honest about the limit instead of inheriting a
         * default that reads like a page size.
         */
        const val CATALOGUE_LIMIT = 1000

        /** Column list used before the variant-grouping migration is applied. */
        const val LEGACY_PRODUCT_SELECT =
            "id,sku,name,description,category_id,image_path,quantity_type,price_paise,mrp_paise," +
                "price_basis_qty,unit_label,pack_size_label,step_qty,min_qty,max_qty," +
                "stock_qty,low_stock_threshold,active,available"

        /**
         * The normal select plus the `product_categories` embed. Kept as an explicit string
         * rather than derived, because PostgREST rejects the whole query if the relation is
         * missing - which is exactly the 400 the tiered fallback above catches.
         */
        const val PRODUCT_SELECT_WITH_MEMBERSHIP =
            "id,sku,name,description,category_id,image_path,quantity_type,price_paise,mrp_paise," +
                "price_basis_qty,unit_label,pack_size_label,step_qty,min_qty,max_qty,stock_qty," +
                "low_stock_threshold,active,available,variant_group_id,variant_label," +
                "product_categories(category_id)"

        /** Membership plus the ordered product gallery added by 20261203000001. */
        const val PRODUCT_SELECT_WITH_GALLERY =
            "id,sku,name,description,category_id,image_path,quantity_type,price_paise,mrp_paise," +
                "price_basis_qty,unit_label,pack_size_label,step_qty,min_qty,max_qty,stock_qty," +
                "low_stock_threshold,active,available,variant_group_id,variant_label," +
                "product_categories(category_id),product_images(image_path,sort_order)"
    }
}