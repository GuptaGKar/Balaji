package com.balaji.provision.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.net.toUri
import java.net.URLEncoder

/*
 * Call, map and copy actions for staff and riders. Phone numbers and addresses are
 * personal data: nothing here logs them.
 *
 * The URI builders are plain Kotlin so they can be tested on the JVM.
 */

/** `tel:` URI for the dialler, or null when there is no usable number. */
fun telUri(phone: String?): String? {
    val trimmed = phone?.trim().orEmpty()
    val digits = trimmed.filter { it.isDigit() }
    if (digits.isEmpty()) return null
    return if (trimmed.startsWith("+")) "tel:+$digits" else "tel:$digits"
}

/** True only for a pin that is on the globe. */
fun isMapPin(lat: Double?, lng: Double?): Boolean =
    lat != null && lng != null && lat in -90.0..90.0 && lng in -180.0..180.0

fun geoUri(lat: Double, lng: Double, label: String): String {
    val encoded = URLEncoder.encode(label, "UTF-8").replace("+", "%20")
    return "geo:$lat,$lng?q=$lat,$lng($encoded)"
}

fun mapsWebUrl(lat: Double, lng: Double): String =
    "https://www.google.com/maps/dir/?api=1&destination=$lat,$lng"

/** Opens the dialler with the number filled in. Needs no CALL_PHONE permission. */
fun dial(context: Context, phone: String?) {
    val uri = telUri(phone) ?: return
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, uri.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No phone app found", Toast.LENGTH_SHORT).show()
    }
}

/** A map app if there is one, otherwise the Google Maps web link. */
fun openDirections(context: Context, lat: Double?, lng: Double?, orderNumber: String) {
    if (lat == null || lng == null || !isMapPin(lat, lng)) return
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, geoUri(lat, lng, "Order $orderNumber").toUri())
        )
        return
    } catch (_: ActivityNotFoundException) {
        // Fall through to the no-key Google Maps web link.
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, mapsWebUrl(lat, lng).toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No map or browser app found", Toast.LENGTH_SHORT).show()
    }
}

fun copyAddress(context: Context, address: String) {
    if (address.isBlank()) return
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    val clip = ClipData.newPlainText("Delivery address", address)
    // Keeps the address out of the system's clipboard preview.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    clipboard.setPrimaryClip(clip)
    // Android 13+ confirms a copy itself.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Address copied", Toast.LENGTH_SHORT).show()
    }
}
