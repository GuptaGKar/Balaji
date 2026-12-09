package com.balaji.provision.data.network

import com.balaji.provision.domain.model.Category
import com.balaji.provision.domain.model.Product
import com.balaji.provision.domain.model.QuantityType
import com.balaji.provision.domain.model.RiderAddress
import com.balaji.provision.domain.model.RiderOrder
import com.balaji.provision.domain.model.RiderOrderItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface SupabaseApi {
    
    // Catalogue (Optimized Column Selection)
    @GET("rest/v1/products")
    suspend fun getProducts(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String = "id,sku,name,description,category_id,image_path,quantity_type,price_paise,mrp_paise,price_basis_qty,unit_label,pack_size_label,step_qty,min_qty,max_qty,stock_qty,low_stock_threshold,active,available,variant_group_id,variant_label",
        @Query("order") order: String = "name.asc",
        @Query("limit") limit: Int = 100
    ): Response<List<ProductResponse>>
    
    @GET("rest/v1/categories")
    suspend fun getCategories(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String = "id,name,slug,sort_order,active,image_path",
        @Query("order") order: String = "sort_order.asc"
    ): Response<List<CategoryResponse>>
    
    // Cart & Checkout RPCs
    @POST("rest/v1/rpc/quote_cart")
    suspend fun quoteCart(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Header("Prefer") prefer: String = "return=representation",
        @Body body: QuoteCartRequest
    ): Response<QuoteCartResponse>
    
    @POST("rest/v1/rpc/place_order")
    suspend fun placeOrder(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Header("Prefer") prefer: String = "return=representation",
        @Body body: PlaceOrderRequest
    ): Response<PlaceOrderResponse>

    @POST("rest/v1/rpc/cancel_my_order")
    suspend fun cancelMyOrder(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: CancelOrderRequest
    ): Response<CancelOrderResponse>

    @POST("rest/v1/rpc/delete_my_account")
    suspend fun deleteMyAccount(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: DeleteAccountRequest
    ): Response<DeleteAccountResponse>

    // Orders
    @GET("rest/v1/orders")
    suspend fun getOrders(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("customer_id") customerId: String? = null,
        @Query("select") select: String = "id,public_order_number,status,payment_method,payment_status,item_subtotal_paise,delivery_fee_paise,tax_paise,grand_total_paise,created_at,accepted_at,delivered_at,order_items(id,product_id,sku_snapshot,name_snapshot,quantity_type_snapshot,unit_label_snapshot,price_basis_qty_snapshot,qty_base,unit_price_paise,line_total_paise,removed_at,removed_reason,products(image_path))",
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 100
    ): Response<List<OrderResponse>>

    // Rider delivery workflow
    @POST("rest/v1/rpc/get_rider_orders")
    suspend fun getRiderOrders(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: Map<String, String> = emptyMap()
    ): Response<List<RiderOrderResponse>>

    @POST("rest/v1/rpc/rider_update_status")
    suspend fun riderUpdateStatus(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: RiderUpdateStatusRequest
    ): Response<RiderUpdateStatusResponse>

    // Manager operations (staff + manager roles)
    @GET("rest/v1/orders")
    suspend fun getManagerOrders(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("status") status: String? = null,
        @Query("select") select: String =
            "id,public_order_number,status,grand_total_paise,created_at,customer_id,payment_method,payment_status,cod_collected_paise,address_snapshot,customer_note,item_subtotal_paise,delivery_fee_paise,tax_paise",
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 200
    ): Response<List<ManagerOrderResponse>>

    @GET("rest/v1/order_items")
    suspend fun getManagerOrderItems(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("order_id") orderId: String,
        @Query("select") select: String =
            "id,sku_snapshot,name_snapshot,quantity_type_snapshot,unit_label_snapshot,qty_base,unit_price_paise,line_total_paise,removed_at,removed_reason,is_free_item,products(image_path)",
        @Query("order") order: String? = null
    ): Response<List<ManagerOrderItemResponse>>

    @GET("rest/v1/profiles")
    suspend fun getActiveRiders(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("role") role: String = "eq.delivery",
        @Query("is_active") active: String = "eq.true",
        @Query("select") select: String = "id,display_name,login_id,phone,is_active",
        @Query("order") order: String = "display_name.asc"
    ): Response<List<RiderProfileResponse>>

    @POST("rest/v1/rpc/get_low_stock_products")
    suspend fun getLowStockProducts(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: Map<String, String> = emptyMap()
    ): Response<List<LowStockProductResponse>>

    @POST("rest/v1/rpc/remove_order_item")
    suspend fun removeOrderItem(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: RemoveOrderItemRequest
    ): Response<RemoveOrderItemResponse>

    @POST("rest/v1/rpc/transition_order")
    suspend fun transitionOrder(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: TransitionOrderRequest
    ): Response<ManagerActionResponse>

    @POST("rest/v1/rpc/assign_order")
    suspend fun assignOrder(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: AssignOrderRequest
    ): Response<ManagerActionResponse>

    @POST("rest/v1/rpc/adjust_stock")
    suspend fun adjustStock(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: AdjustStockRequest
    ): Response<AdjustStockResponse>

    @POST("rest/v1/rpc/update_product_price")
    suspend fun updateProductPrice(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: UpdateProductPriceRpcRequest
    ): Response<JsonObject>

    // Store settings (public read)
    @GET("rest/v1/store_settings")
    suspend fun getStoreSettings(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String = "store_open,contact_phone,estimated_window_text,timezone,weekly_hours,delivery_fee_paise,delivery_charge_threshold_paise,free_delivery_threshold_paise,mid_tier_fee_paise,max_order_paise,cancellation_policy_text,tax_mode,tax_rate_bps,online_payment_enabled",
        @Query("limit") limit: Int = 1
    ): Response<List<StoreSettingsResponse>>

    /**
     * Server-side delivery pricing for one PIN code. Used so descriptive surfaces
     * (the home strip) quote the same per-PIN rule the cart and checkout use,
     * instead of the store-wide fallback.
     */
    @POST("rest/v1/rpc/compute_delivery_fee_for_pin")
    suspend fun computeDeliveryFeeForPin(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: DeliveryFeeRequest
    ): Response<List<DeliveryFeeResponse>>

    /**
     * Draw-only delivery-area polygons. The `delivery_zone_map` view publishes no fee,
     * threshold or discount column, so a client can never read a price from it - it only
     * tells the map what shape to fill.
     */
    @GET("rest/v1/delivery_zone_map")
    suspend fun getDeliveryZoneMap(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String = "id,label,priority,active,geojson",
        @Query("order") order: String = "priority.asc",
        @Query("limit") limit: Int = 200
    ): Response<List<DeliveryZoneResponse>>

    /**
     * Pre-order answer for the pin picker: is this PIN serviceable at all, and what
     * delivery fee would the server apply at this exact spot. Advisory only -
     * `place_order` recomputes everything from its own inputs, and the PIN gate stays on
     * the server.
     */
    @POST("rest/v1/rpc/check_delivery_availability")
    suspend fun checkDeliveryAvailability(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: DeliveryAvailabilityRequest
    ): Response<DeliveryAvailabilityResponse>

    /**
     * M4 autocomplete, served entirely from this project's own rows: active service areas plus,
     * for a signed-in customer, their own saved addresses. The server ranks and caps the page;
     * no keystroke goes to a third party and there is nothing to bill.
     */
    @POST("rest/v1/rpc/search_area_suggestions")
    suspend fun searchAreaSuggestions(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: AreaSuggestionRequest
    ): Response<List<AreaSuggestionResponse>>

    /**
     * Manager-composed sections for one page. The server returns **ids only** - no price, stock
     * or fee - because every commercial fact must come from the catalogue this app already
     * loads, so a cached banner can never imply an old price. On a database that has not run
     * migration 20261105000001 this call 400s and the caller falls back to the built-in layout.
     */
    @POST("rest/v1/rpc/get_storefront")
    suspend fun getStorefront(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: StorefrontRequest
    ): Response<List<StorefrontSectionResponse>>

    @POST("rest/v1/device_tokens")
    suspend fun upsertDeviceToken(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Prefer") prefer: String = "resolution=merge-duplicates",
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: DeviceTokenBody
    ): Response<Unit>

    @POST("rest/v1/rpc/staff_store_status")
    suspend fun staffStoreStatus(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: Map<String, String> = emptyMap()
    ): Response<StoreOpenResponse>

    @POST("rest/v1/rpc/staff_set_store_open")
    suspend fun staffSetStoreOpen(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: Map<String, Boolean>
    ): Response<StoreOpenResponse>

    // In-app release updates (public read)
    @POST("rest/v1/rpc/get_latest_app_release")
    suspend fun getLatestAppRelease(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: Map<String, String> = mapOf("p_audience" to "customer")
    ): Response<AppReleaseResponse?>
    
    @GET("rest/v1/orders")
    suspend fun getOrderById(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("id") id: String,
        @Query("select") select: String = "*,order_items(*)"
    ): Response<List<OrderResponse>>
    
    // Profile
    @GET("rest/v1/profiles")
    suspend fun getProfile(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("id") id: String,
        @Query("select") select: String
    ): Response<List<ProfileResponse>>

    @POST("rest/v1/rpc/update_my_profile")
    suspend fun updateMyProfile(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: UpdateMyProfileRequest
    ): Response<ProfileResponse>

    // Addresses
    @GET("rest/v1/addresses")
    suspend fun getAddresses(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("customer_id") customerId: String,
        @Query("select") select: String,
        @Query("order") order: String
    ): Response<List<AddressResponse>>

    @POST("rest/v1/rpc/save_my_address")
    suspend fun saveMyAddress(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: SaveMyAddressRequest
    ): Response<SaveMyAddressResponse>

    @POST("rest/v1/rpc/set_default_my_address")
    suspend fun setDefaultAddress(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: SetDefaultAddressRequest
    ): Response<SetDefaultAddressResponse>

    @POST("rest/v1/rpc/delete_my_address")
    suspend fun deleteAddress(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: DeleteAddressRequest
    ): Response<DeleteAddressResponse>
    
    @POST("rest/v1/addresses")
    suspend fun createAddress(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Header("Prefer") prefer: String = "return=representation",
        @Body body: AddressRequest
    ): Response<AddressResponse>

    // Product requests: a customer asks the store to stock a new item for sale.
    @GET("rest/v1/product_requests")
    suspend fun getProductRequests(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String =
            "id,item_name,quantity_text,note,photo_path,status,staff_reply,created_at,customer_id",
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 100
    ): Response<List<ProductRequestResponse>>

    @GET("rest/v1/product_requests")
    suspend fun getStaffProductRequests(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String =
            "id,item_name,quantity_text,note,photo_path,status,staff_reply,created_at,customer_id,profiles(display_name,phone)",
        @Query("order") order: String = "created_at.desc",
        @Query("limit") limit: Int = 100
    ): Response<List<ProductRequestResponse>>

    @POST("rest/v1/rpc/create_product_request")
    suspend fun createProductRequest(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: CreateProductRequestRequest
    ): Response<CreateProductRequestResponse>

    @POST("rest/v1/rpc/staff_update_product_request")
    suspend fun updateProductRequest(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: UpdateProductRequestRequest
    ): Response<UpdateProductRequestResponse>

    // Reviews and order photos
    @POST("rest/v1/rpc/submit_order_review")
    suspend fun submitOrderReview(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: SubmitOrderReviewRequest
    ): Response<SubmitOrderReviewResponse>

    // Dispatch / delivery proof (photo or video)
    @GET("rest/v1/order_proofs")
    suspend fun getOrderProofs(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("order_id") orderId: String,
        @Query("select") select: String = "id,order_id,stage,kind,path,created_at"
    ): Response<List<OrderProofResponse>>

    @POST("storage/v1/object/sign/order-proofs/{path}")
    suspend fun signOrderProof(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Path(value = "path", encoded = true) path: String,
        @Body body: SignedProofUrlRequest
    ): Response<SignedProofUrlResponse>

    @POST("storage/v1/object/order-proofs/{path}")
    suspend fun uploadOrderProof(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String,
        @Header("x-upsert") upsert: String = "false",
        @Path(value = "path", encoded = true) path: String,
        @Body body: okhttp3.RequestBody
    ): Response<Unit>

    @POST("rest/v1/rpc/attach_order_proof")
    suspend fun attachOrderProof(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Body body: AttachOrderProofRequest
    ): Response<AttachOrderProofResponse>

    // Favourites (F3)
    @GET("rest/v1/favourites")
    suspend fun getFavourites(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("select") select: String =
            "product_id,created_at,products(name,price_paise,mrp_paise,image_path,unit_label,quantity_type)",
        @Query("order") order: String = "created_at.desc"
    ): Response<List<FavouriteResponse>>

    @POST("rest/v1/favourites")
    suspend fun addFavourite(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Header("Prefer") prefer: String = "resolution=ignore-duplicates,return=minimal",
        @Body body: FavouriteRequest
    ): Response<Unit>

    @DELETE("rest/v1/favourites")
    suspend fun removeFavourite(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("product_id") productId: String,
        @Header("Prefer") prefer: String = "return=minimal"
    ): Response<Unit>

    // Restock alerts (owner decision 2026-12-08)
    @GET("rest/v1/stock_alerts")
    suspend fun getStockAlerts(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("product_id") productId: String,
        @Query("select") select: String = "product_id"
    ): Response<List<StockAlertResponse>>

    @POST("rest/v1/stock_alerts")
    suspend fun addStockAlert(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Header("Content-Type") contentType: String = "application/json",
        @Header("Prefer") prefer: String = "resolution=ignore-duplicates,return=minimal",
        @Body body: StockAlertRequest
    ): Response<Unit>

    @DELETE("rest/v1/stock_alerts")
    suspend fun removeStockAlert(
        @Header("apikey") apiKey: String,
        @Header("Authorization") auth: String,
        @Query("product_id") productId: String,
        @Header("Prefer") prefer: String = "return=minimal"
    ): Response<Unit>
}

@Serializable
data class FavouriteProductResponse(
    val name: String? = null,
    val price_paise: Long? = null,
    val mrp_paise: Long? = null,
    val image_path: String? = null,
    val unit_label: String? = null,
    val quantity_type: String? = null
)

@Serializable
data class FavouriteResponse(
    val product_id: String,
    val created_at: String? = null,
    val products: FavouriteProductResponse? = null
)

@Serializable
data class FavouriteRequest(
    val customer_id: String,
    val product_id: String
)

@Serializable
data class StockAlertRequest(
    val user_id: String,
    val product_id: String
)

@Serializable
data class StockAlertResponse(
    val product_id: String
)

@Serializable
data class OrderProofResponse(
    val id: String,
    val order_id: String,
    val stage: String,
    val kind: String,
    val path: String? = null,
    val created_at: String? = null
)

@Serializable
data class SignedProofUrlRequest(val expiresIn: Int)

@Serializable
data class SignedProofUrlResponse(val signedURL: String? = null)

@Serializable
data class AttachOrderProofRequest(
    val p_order_id: String,
    val p_stage: String,
    val p_kind: String,
    val p_path: String
)

@Serializable
data class AttachOrderProofResponse(
    val order_id: String? = null,
    val stage: String? = null,
    val kind: String? = null,
    val path: String? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class ProductRequestResponse(
    val id: String,
    val item_name: String,
    val quantity_text: String? = null,
    val note: String? = null,
    val photo_path: String? = null,
    val status: String,
    val staff_reply: String? = null,
    val created_at: String,
    val customer_id: String? = null,
    val profiles: RequestCustomerResponse? = null
)

@Serializable
data class RequestCustomerResponse(
    val display_name: String? = null,
    val phone: String? = null
)

@Serializable
data class CreateProductRequestRequest(
    val p_item_name: String,
    val p_quantity_text: String? = null,
    val p_note: String? = null,
    val p_photo_path: String? = null
)

@Serializable
data class CreateProductRequestResponse(
    val request_id: String? = null,
    val status: String? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class UpdateProductRequestRequest(
    val p_request_id: String,
    val p_status: String,
    val p_staff_reply: String? = null,
    val p_linked_product_id: String? = null
)

@Serializable
data class UpdateProductRequestResponse(
    val request_id: String? = null,
    val status: String? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class SubmitOrderReviewRequest(
    val p_order_id: String,
    val p_rating: Int,
    val p_comment: String? = null
)

@Serializable
data class SubmitOrderReviewResponse(
    val review_id: String? = null,
    val error: String? = null,
    val message: String? = null
)

// Data classes matching Supabase responses
@Serializable
data class ProductResponse(
    val id: String,
    val sku: String,
    val name: String,
    val description: String? = null,
    val category_id: String? = null,
    val image_path: String? = null,
    /** Ordered gallery rows, embedded from `product_images` (migration 20261203000001). */
    val product_images: List<ProductImageResponse>? = null,
    val quantity_type: String,
    val price_paise: Long,
    val mrp_paise: Long? = null,
    val price_basis_qty: Long,
    val unit_label: String,
    val pack_size_label: String? = null,
    val step_qty: Long,
    val min_qty: Long,
    val max_qty: Long? = null,
    val stock_qty: Long,
    val low_stock_threshold: Long,
    val active: Boolean,
    val available: Boolean,
    val variant_group_id: String? = null,
    val variant_label: String? = null,
    /**
     * Additional category membership, embedded from `product_categories`. Null on a database
     * that has not run migration 20261105000001, and also null when the retry dropped the
     * embed - the caller then treats the primary as the only membership.
     */
    val product_categories: List<CategoryRefResponse>? = null
)

@Serializable
data class CategoryResponse(
    val id: String,
    val name: String,
    val slug: String,
    val sort_order: Int,
    val active: Boolean,
    val image_path: String? = null
)

@Serializable
data class DeviceTokenBody(
    val user_id: String,
    val token: String,
    val app_flavour: String
)

@Serializable
data class StoreOpenResponse(
    // The RPC returns snake_case; the property matches so no SerialName is needed here.
    val store_open: Boolean = true,
    val previous: Boolean? = null
)

@Serializable
data class DeliveryFeeRequest(
    val p_eligible_subtotal: Long,
    val p_pin_code: String
)

@Serializable
data class DeliveryFeeResponse(
    val fee_paise: Long = 0L,
    val rule_note: String = "",
    val below_charge_threshold: Boolean = false,
    val amount_to_free_delivery: Long = 0L
)

@Serializable
data class DeliveryZoneResponse(
    val id: String,
    val label: String = "",
    val priority: Int = 100,
    val active: Boolean = true,
    /** GeoJSON Polygon of the area outline; null when the row is unusable. */
    val geojson: JsonObject? = null
)

@Serializable
data class DeliveryAvailabilityRequest(
    val p_pin_code: String,
    /** Spot the customer is pointing at. Advisory: it can only choose a published price. */
    val p_lat: Double? = null,
    val p_lng: Double? = null,
    /** Cart subtotal in paise, so the reply can mention the free-delivery gap. */
    val p_eligible_subtotal: Long = 0L
)

@Serializable
data class DeliveryAvailabilityResponse(
    val deliverable: Boolean = false,
    val pin_code: String? = null,
    val pin_configured: Boolean = false,
    val zone_id: String? = null,
    val zone_label: String? = null,
    val fee_paise: Long = 0L,
    val rule_note: String? = null,
    val below_charge_threshold: Boolean = false,
    val amount_to_free_delivery: Long = 0L,
    val gate_is_pin_based: Boolean = true,
    val message: String? = null,
    /** Present only when the RPC itself refused, e.g. VALIDATION_FAILED for a blank PIN. */
    val error: String? = null
)

@Serializable
data class AreaSuggestionRequest(
    val p_query: String,
    /** The server clamps this to 10 whatever is asked for; 8 is what fits above the keyboard. */
    val p_limit: Int = 8
)

/**
 * One row from `search_area_suggestions`. Property names are the server's snake_case keys
 * verbatim - a renamed field silently decodes to null, which in this form would mean a chip
 * that fills nothing.
 *
 * There is deliberately no amount on this list: fee and thresholds stay on
 * `check_delivery_availability`, so a completion can never imply a price the server disagrees
 * with.
 */
@Serializable
data class AreaSuggestionResponse(
    /** `area` or `address`. */
    val type: String? = null,
    val id: String? = null,
    val label: String? = null,
    // ---- area rows ----
    val kind: String? = null,
    val value: String? = null,
    val has_boundary: Boolean? = null,
    // ---- address rows only; absent for an area ----
    val recipient_name: String? = null,
    val phone: String? = null,
    val address_lines: String? = null,
    val landmark: String? = null,
    val area: String? = null,
    val city: String? = null,
    val state: String? = null,
    val postal_code: String? = null,
    // ---- shared: zone centroid for an area, the saved pin for an address ----
    val lat: Double? = null,
    val lng: Double? = null
)

@Serializable
data class StorefrontRequest(
    /** `home` or `categories`. Anything else returns an empty list rather than an error. */
    val p_page: String
)

/**
 * One composed section. Property names are the server's snake_case keys verbatim: a renamed
 * field decodes to null without complaint, which here would mean a section that renders empty.
 *
 * There is deliberately no price, stock or fee on this row. `item_ids` is resolved against the
 * catalogue the app already fetched, so a cached section can never show a stale amount.
 */
@Serializable
data class StorefrontSectionResponse(
    val id: String? = null,
    val title: String? = null,
    val subtitle: String? = null,
    /** `products` or `categories`. Anything else is skipped by the caller, not guessed at. */
    val section_type: String? = null,
    val updated_at: String? = null,
    val item_ids: List<String>? = null
)

/** Embedded membership row from `product_categories(category_id)`. */
@Serializable
data class CategoryRefResponse(
    val category_id: String? = null
)

@Serializable
data class ProductImageResponse(
    val image_path: String? = null,
    val sort_order: Int = 0
)

@Serializable
data class QuoteCartRequest(
    val p_items: List<CartItemRequest>,
    val p_coupon_code: String? = null,
    /** Delivery PIN code; selects the per-PIN fee/free-delivery thresholds. */
    val p_pin_code: String? = null,
    /** Gift chosen from a free_item coupon's pool; the server validates it. */
    val p_free_item_id: String? = null,
    /**
     * Drop-point coordinates. They let the quote resolve the same delivery area the
     * order will, so the cart never shows one fee and the order another.
     */
    val p_lat: Double? = null,
    val p_lng: Double? = null
)

@Serializable
data class CartItemRequest(
    val product_id: String,
    val qty_base: Long
)

@Serializable
data class QuoteCartResponse(
    val lines: List<QuoteLine>,
    val item_subtotal_paise: Long,
    val discount_paise: Long,
    val delivery_fee_paise: Long,
    val fee_rule_note: String,
    val tax_paise: Long,
    val grand_total_paise: Long,
    val below_charge_threshold: Boolean,
    val amount_to_free_delivery: Long,
    val coupon_code: String? = null,
    val coupon_applied: Boolean = false,
    val coupon_error: String? = null,
    val free_item_options: List<FreeItemOptionResponse> = emptyList(),
    val free_item_selected_id: String? = null,
    val free_item_selection_required: Boolean = false,
    val free_item_error: String? = null
)

/** One claimable gift in a free-item coupon's pool. */
@Serializable
data class FreeItemOptionResponse(
    val product_id: String,
    val name: String,
    val image_path: String? = null,
    val display_qty: String = "",
    val regular_price_paise: Long = 0,
    val claimable: Boolean = true
)

@Serializable
data class QuoteLine(
    val product_id: String,
    val name: String,
    val qty_base: Long,
    val display_qty: String,
    val unit_price_paise: Long,
    val line_total_paise: Long,
    val available: Boolean,
    val error: String? = null,
    val is_free_item: Boolean = false
)

@Serializable
data class PlaceOrderRequest(
    val p_payload: PlaceOrderPayload,
    val p_idempotency_key: String
)

@Serializable
data class PlaceOrderPayload(
    val items: List<CartItemRequest>,
    val address: AddressRequest,
    val payment_method: String = "cod",
    val customer_note: String? = null,
    val coupon_code: String? = null,
    /** Gift picked from a free_item coupon; validated and priced at 0 by the server. */
    val free_item_product_id: String? = null
)


@Serializable
data class AddressRequest(
    val recipient_name: String,
    val phone: String,
    val address_lines: String,
    val landmark: String? = null,
    val area: String? = null,
    val city: String? = null,
    val state: String? = null,
    val postal_code: String,
    val lat: Double? = null,
    val lng: Double? = null
)

@Serializable
data class PlaceOrderResponse(
    val order_id: String? = null,
    val public_order_number: String? = null,
    val breakdown: QuoteCartResponse? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class CancelOrderRequest(
    val p_order_id: String,
    val p_reason: String? = null
)

@Serializable
data class CancelOrderResponse(
    val success: Boolean? = null,
    val order_id: String? = null,
    val status: String? = null,
    val stock_restored: Boolean? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class DeleteAccountRequest(
    val p_confirmation: String
)

@Serializable
data class DeleteAccountResponse(
    val success: Boolean? = null,
    val orders_retained: Int? = null,
    val addresses_deleted: Int? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class OrderResponse(
    val id: String,
    val public_order_number: String,
    val status: String,
    val item_subtotal_paise: Long? = null,
    val delivery_fee_paise: Long? = null,
    val tax_paise: Long? = null,
    val grand_total_paise: Long,
    val created_at: String,
    val accepted_at: String? = null,
    val delivered_at: String? = null,
    val order_items: List<OrderItemResponse>? = null
)

@Serializable
data class OrderItemResponse(
    val name_snapshot: String,
    val qty_base: Long,
    val line_total_paise: Long,
    /** FK to the catalogue; null on lines whose product was deleted after the order. */
    val product_id: String? = null,
    val quantity_type_snapshot: String? = null,
    val unit_label_snapshot: String? = null,
    val removed_at: String? = null,
    val removed_reason: String? = null,
    val products: OrderItemProductResponse? = null
)

/** Embedded product columns on an order item (FK order_items.product_id). */
@Serializable
data class OrderItemProductResponse(
    val image_path: String? = null
)

@Serializable
data class StoreSettingsResponse(
    val store_open: Boolean = true,
    val contact_phone: String? = null,
    val estimated_window_text: String? = null,
    val timezone: String? = null,
    val weekly_hours: JsonObject? = null,
    val delivery_fee_paise: Long? = null,
    val delivery_charge_threshold_paise: Long? = null,
    val free_delivery_threshold_paise: Long? = null,
    val mid_tier_fee_paise: Long? = null,
    val max_order_paise: Long? = null,
    val cancellation_policy_text: String? = null,
    val tax_mode: String? = null,
    val tax_rate_bps: Int? = null,
    val online_payment_enabled: Boolean = false
)

@Serializable
data class AppReleaseResponse(
    val id: String,
    val audience: String,
    val version_code: Int,
    val version_name: String,
    val min_version_code: Int = 1,
    val apk_url: String,
    val release_notes: String = "",
    val force_update: Boolean = false,
    val created_at: String? = null
)

@Serializable
data class ProfileResponse(
    val display_name: String? = null,
    val phone: String? = null,
    val role: String? = null,
    val is_active: Boolean? = null,
    val must_change_password: Boolean? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class UpdateMyProfileRequest(
    val p_display_name: String
)

@Serializable
data class AddressResponse(
    val id: String,
    val customer_id: String,
    val label: String,
    val recipient_name: String,
    val phone: String,
    val address_lines: String,
    val landmark: String? = null,
    val area: String? = null,
    val city: String? = null,
    val state: String? = null,
    val postal_code: String,
    val is_default: Boolean,
    val lat: Double? = null,
    val lng: Double? = null
)

@Serializable
data class RiderOrderResponse(
    val id: String,
    val public_order_number: String,
    val address_snapshot: RiderAddressSnapshot? = null,
    val payment_method: String? = null,
    val cod_collected_paise: Long? = null,
    val grand_total_paise: Long = 0L,
    val status: String,
    val customer_note: String? = null,
    val created_at: String = "",
    val items: List<RiderOrderItemResponse> = emptyList()
)

@Serializable
data class RiderAddressSnapshot(
    val recipient_name: String? = null,
    val phone: String? = null,
    val address_lines: String? = null,
    val landmark: String? = null,
    val area: String? = null,
    val city: String? = null,
    val state: String? = null,
    val postal_code: String? = null,
    val lat: Double? = null,
    val lng: Double? = null
)

@Serializable
data class RiderOrderItemResponse(
    val id: String? = null,
    val name: String,
    val qty: Long = 0L,
    val display_qty: String? = null,
    val unit: String? = null,
    val quantity_type: String? = null,
    val unitPrice: Long? = null,
    val total: Long? = null
)

@Serializable
data class RiderUpdateStatusRequest(
    val p_order_id: String,
    val p_to_status: String,
    val p_note: String? = null
)

@Serializable
data class RiderUpdateStatusResponse(
    val ok: Boolean? = null,
    val order_id: String? = null,
    val from_status: String? = null,
    val to_status: String? = null,
    val cod_collected_paise: Long? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class SaveMyAddressRequest(
    val p_id: String?,
    val p_label: String,
    val p_recipient_name: String,
    val p_phone: String,
    val p_address_lines: String,
    val p_landmark: String?,
    val p_area: String?,
    val p_city: String,
    val p_state: String,
    val p_postal_code: String,
    val p_is_default: Boolean,
    val p_lat: Double? = null,
    val p_lng: Double? = null
)

@Serializable
data class SaveMyAddressResponse(
    val address: AddressResponse? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class SetDefaultAddressRequest(
    val p_id: String
)

@Serializable
data class SetDefaultAddressResponse(
    val success: Boolean? = null,
    val address: AddressResponse? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class DeleteAddressRequest(
    val p_id: String
)

@Serializable
data class DeleteAddressResponse(
    val success: Boolean? = null,
    val error: String? = null,
    val message: String? = null
)

fun RiderOrderResponse.toDomain(): RiderOrder = RiderOrder(
    id = id,
    orderNumber = public_order_number,
    address = address_snapshot?.let { snapshot ->
        RiderAddress(
            recipientName = snapshot.recipient_name.orEmpty(),
            phone = snapshot.phone.orEmpty(),
            addressLines = snapshot.address_lines.orEmpty(),
            landmark = snapshot.landmark,
            area = snapshot.area,
            city = snapshot.city,
            state = snapshot.state,
            postalCode = snapshot.postal_code,
            lat = snapshot.lat,
            lng = snapshot.lng
        )
    },
    paymentMethod = payment_method.orEmpty(),
    codCollectedPaise = cod_collected_paise,
    grandTotalPaise = grand_total_paise,
    status = status,
    customerNote = customer_note,
    createdAt = created_at,
    items = items.map { item ->
        RiderOrderItem(
            name = item.name,
            displayQty = item.display_qty ?: "${item.qty} ${item.unit.orEmpty()}".trim(),
            lineTotalPaise = item.total ?: 0L
        )
    }
)

fun CategoryResponse.toDomain(): Category = Category(
    id = id,
    name = name,
    slug = slug,
    sortOrder = sort_order,
    active = active,
    imagePath = image_path?.takeIf { it.isNotBlank() }
)

fun ProductResponse.toDomain(): Product = Product(
    id = id,
    sku = sku,
    name = name,
    description = description,
    categoryId = category_id.orEmpty(),
    // The primary is always a member, so a caller can filter on categoryIds alone and still
    // place the product in its primary category. When the embed is absent - unmigrated database,
    // or the retry that dropped it - the primary is the only membership we can honestly claim.
    categoryIds = buildSet {
        category_id?.let { add(it) }
        product_categories?.forEach { ref -> ref.category_id?.let { add(it) } }
    },
    imagePath = image_path,
    imagePaths = product_images
        ?.sortedWith(compareBy({ it.sort_order }, { it.image_path.orEmpty() }))
        ?.mapNotNull { it.image_path?.trim()?.takeIf(String::isNotEmpty) }
        .orEmpty(),
    quantityType = try { QuantityType.valueOf(quantity_type.uppercase()) } catch (e: Exception) { QuantityType.PACKED },
    pricePaise = price_paise,
    mrpPaise = mrp_paise,
    priceBasisQty = price_basis_qty,
    unitLabel = unit_label,
    packSizeLabel = pack_size_label,
    stepQty = step_qty,
    minQty = min_qty,
    maxQty = max_qty,
    stockQty = stock_qty,
    lowStockThreshold = low_stock_threshold,
    active = active,
    available = available,
    variantGroupId = variant_group_id,
    variantLabel = variant_label
)
@Serializable
data class ManagerOrderResponse(
    val id: String,
    val public_order_number: String,
    val status: String,
    val grand_total_paise: Long = 0L,
    val created_at: String = "",
    val customer_id: String? = null,
    val payment_method: String? = null,
    val payment_status: String? = null,
    val cod_collected_paise: Long? = null,
    val address_snapshot: RiderAddressSnapshot? = null,
    val customer_note: String? = null,
    val item_subtotal_paise: Long = 0L,
    val delivery_fee_paise: Long = 0L,
    val tax_paise: Long = 0L,
    val coupon_code: String? = null
)

@Serializable
data class ManagerOrderItemResponse(
    val id: String,
    val sku_snapshot: String? = null,
    val name_snapshot: String,
    val quantity_type_snapshot: String? = null,
    val unit_label_snapshot: String? = null,
    val qty_base: Long = 0L,
    val unit_price_paise: Long = 0L,
    val line_total_paise: Long = 0L,
    val removed_at: String? = null,
    val removed_reason: String? = null,
    val is_free_item: Boolean = false,
    val products: OrderItemProductResponse? = null
)

@Serializable
data class RiderProfileResponse(
    val id: String,
    val display_name: String? = null,
    val login_id: String? = null,
    val phone: String? = null,
    val is_active: Boolean = false
)

@Serializable
data class LowStockProductResponse(
    val id: String,
    val sku: String,
    val name: String,
    val stock_qty: Long,
    val low_stock_threshold: Long,
    val quantity_type: String,
    val unit_label: String,
    val price_basis_qty: Long = 0L,
    val price_paise: Long = 0L,
    val mrp_paise: Long? = null
)

@Serializable
data class RemoveOrderItemRequest(
    val p_order_id: String,
    val p_item_id: String,
    val p_reason: String
)

@Serializable
data class RemoveOrderItemResponse(
    val success: Boolean? = null,
    val order_cancelled: Boolean? = null,
    val item_subtotal_paise: Long? = null,
    val delivery_fee_paise: Long? = null,
    val tax_paise: Long? = null,
    val grand_total_paise: Long? = null,
    val payment_status: String? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class TransitionOrderRequest(
    val p_order_id: String,
    val p_to_status: String,
    val p_reason: String? = null
)

@Serializable
data class AssignOrderRequest(
    val p_order_id: String,
    val p_delivery_user_id: String
)

@Serializable
data class AdjustStockRequest(
    val p_product_id: String,
    val p_delta_qty: Long,
    val p_reason: String,
    val p_note: String? = null
)

@Serializable
data class UpdateProductPriceRpcRequest(
    val p_product_id: String,
    val p_price_paise: Long,
    val p_mrp_paise: Long? = null
)

@Serializable
data class AdjustStockResponse(
    val success: Boolean? = null,
    val product_id: String? = null,
    val old_stock: Long? = null,
    val new_stock: Long? = null,
    val delta_qty: Long? = null,
    val error: String? = null,
    val message: String? = null
)

@Serializable
data class ManagerActionResponse(
    val ok: Boolean? = null,
    val success: Boolean? = null,
    val order_id: String? = null,
    val rider_id: String? = null,
    val from_status: String? = null,
    val to_status: String? = null,
    val error: String? = null,
    val message: String? = null
)
