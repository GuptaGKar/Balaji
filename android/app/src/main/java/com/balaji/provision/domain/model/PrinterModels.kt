package com.balaji.provision.domain.model

import com.balaji.provision.domain.label.LabelSpec

enum class PrinterProtocol(
    val wireName: String,
    val label: String
) {
    ESC_POS("escpos", "ESC/POS raster"),
    TSPL("tspl", "TSPL bitmap")
}

/**
 * Everything the label renderer and protocol builders need. Persisted in DataStore so
 * a store sets its printer up once. Defaults match the requested 50 × 25 mm stock.
 */
data class PrinterSettings(
    val protocol: PrinterProtocol = PrinterProtocol.ESC_POS,
    val density: Int = 8,
    val labelWidthMm: Float = 50f,
    val labelHeightMm: Float = 25f,
    val gapMm: Float = 2f,
    val offsetXMm: Float = 0f,
    val offsetYMm: Float = 0f,
    val showStoreName: Boolean = true,
    val showPrice: Boolean = true,
    val showMrp: Boolean = true,
    val printerName: String? = null,
    val printerAddress: String? = null
) {
    fun toLabelSpec(): LabelSpec = LabelSpec(
        widthMm = labelWidthMm,
        heightMm = labelHeightMm,
        offsetXMm = offsetXMm,
        offsetYMm = offsetYMm,
        showStoreName = showStoreName,
        showPrice = showPrice,
        showMrp = showMrp
    )

    companion object {
        const val MIN_DENSITY = 0
        const val MAX_DENSITY = 15
        const val MIN_WIDTH_MM = 30f
        const val MAX_WIDTH_MM = 80f
        const val MIN_HEIGHT_MM = 20f
        const val MAX_HEIGHT_MM = 60f
        const val MAX_OFFSET_MM = 3f
        const val MAX_GAP_MM = 6f

        fun clampDensity(value: Int): Int = value.coerceIn(MIN_DENSITY, MAX_DENSITY)

        fun clampOffsetMm(value: Float): Float = value.coerceIn(-MAX_OFFSET_MM, MAX_OFFSET_MM)

        fun clampWidthMm(value: Float): Float = value.coerceIn(MIN_WIDTH_MM, MAX_WIDTH_MM)

        fun clampHeightMm(value: Float): Float = value.coerceIn(MIN_HEIGHT_MM, MAX_HEIGHT_MM)

        fun clampGapMm(value: Float): Float = value.coerceIn(0f, MAX_GAP_MM)
    }
}

data class PrinterDevice(
    val name: String,
    val address: String,
    val bonded: Boolean = false
)

sealed interface PrinterConnectionState {
    data object Disconnected : PrinterConnectionState
    data object Connecting : PrinterConnectionState
    data class Connected(val deviceName: String, val address: String) : PrinterConnectionState
    data class Failed(val message: String) : PrinterConnectionState
}
