package com.balaji.provision.domain.model

data class CustomerProfile(
    val displayName: String?,
    val phone: String?,
    val role: String,
    val isActive: Boolean = true,
    val mustChangePassword: Boolean = false
)

data class SavedAddress(
    val id: String,
    val label: String,
    val recipientName: String,
    val phone: String,
    val addressLines: String,
    val landmark: String?,
    val area: String?,
    val city: String,
    val state: String,
    val postalCode: String,
    val isDefault: Boolean,
    val lat: Double? = null,
    val lng: Double? = null
) {
    fun fullAddress(): String {
        val parts = listOfNotNull(
            addressLines,
            landmark,
            area,
            city,
            state
        ).map(String::trim).filter(String::isNotEmpty)
        return parts.joinToString(", ") + " - $postalCode"
    }

    fun toDraft(): AddressDraft = AddressDraft(
        label = label.ifBlank { "Home" },
        recipientName = recipientName,
        phone = phone,
        addressLines = addressLines,
        landmark = landmark.orEmpty(),
        area = area.orEmpty(),
        city = city,
        state = state,
        postalCode = postalCode,
        isDefault = isDefault,
        lat = lat,
        lng = lng
    )
}

data class AddressDraft(
    val label: String = "Home",
    val recipientName: String = "",
    val phone: String = "",
    val addressLines: String = "",
    val landmark: String = "",
    val area: String = "",
    val city: String = "",
    val state: String = "",
    val postalCode: String = "",
    val isDefault: Boolean = false,
    val lat: Double? = null,
    val lng: Double? = null
) {
    fun validate(): String? = when {
        recipientName.isBlank() -> "Enter the recipient name."
        normalizedPhone() == null -> "Enter a valid 10-digit mobile number."
        addressLines.isBlank() -> "Enter the flat, house number and street."
        city.isBlank() -> "Enter the city."
        state.isBlank() -> "Enter the state."
        !postalCode.trim().matches(Regex("^\\d{6}$")) -> "Enter a valid 6-digit PIN code."
        (lat == null) != (lng == null) -> "Location needs both latitude and longitude."
        // A drawn delivery zone can only be tested against a point, so an address with no
        // map pin can never be delivered to (server decision 2026-12-01). Rejecting it here
        // means the editor cannot save an address that checkout would refuse later.
        lat == null && lng == null -> "Set the exact location on the map to continue."
        // A NaN or Infinity coordinate passes a range test by accident, so it is
        // rejected on its own terms first.
        lat != null && lng != null && (!lat.isFinite() || !lng.isFinite()) ->
            "Invalid location coordinates."
        // The explicit lng check is what lets the compiler treat it as non-null below; the
        // two branches above already guarantee it, but not in a way Kotlin can infer here.
        lat != null && lng != null && (lat < -90 || lat > 90 || lng < -180 || lng > 180) ->
            "Invalid location coordinates."
        // (0,0) is the value a device reports when it has never had a fix, not a place.
        lat == 0.0 && lng == 0.0 -> "That location is not usable. Pick a spot on the map."
        else -> null
    }

    fun normalizedPhone(): String? {
        val digits = phone.filter(Char::isDigit)
        val local = when {
            digits.length == 10 -> digits
            digits.length == 11 && digits.startsWith("0") -> digits.drop(1)
            digits.length == 12 && digits.startsWith("91") -> digits.drop(2)
            else -> return null
        }
        return local.takeIf { it.firstOrNull()?.let { first -> first in '6'..'9' } == true }
    }
}

/**
 * Coordinates to save when a fresh device fix is compulsory (owner decision 2026-12-08).
 *
 * Returns null when the editor never obtained a live fix, so a dragged map pin, an area
 * suggestion or an address prefilled from an old save can never stand in for one. When a fix
 * exists it always wins over anything currently in the form.
 */
fun AddressDraft.withLiveLocation(liveLat: Double?, liveLng: Double?): AddressDraft? =
    if (liveLat == null || liveLng == null) {
        null
    } else {
        copy(lat = liveLat, lng = liveLng)
    }
