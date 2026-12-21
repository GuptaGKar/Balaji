package com.balaji.provision.domain.label

import kotlin.math.roundToInt

/** A 1-bit image: true = black dot. Used by both protocol encoders and tests. */
class MonoBitmap(val width: Int, val height: Int) {
    private val bits = BooleanArray(width * height)

    init {
        require(width > 0 && height > 0) { "Bitmap must be larger than zero" }
    }

    operator fun get(x: Int, y: Int): Boolean = bits[y * width + x]

    fun set(x: Int, y: Int, black: Boolean = true) {
        if (x in 0 until width && y in 0 until height) {
            bits[y * width + x] = black
        }
    }

    fun fillBlack() = bits.fill(true)
}

data class LabelBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = (left + right) / 2
}

data class LabelContent(
    val productName: String,
    val variantLabel: String?,
    val barcode: String,
    val priceText: String?,
    val mrpText: String?,
    val storeName: String = "Balaji Provision Store"
) {
    init {
        require(BarcodeRules.isPrintable(barcode)) { "Barcode '$barcode' cannot be printed" }
    }
}

/**
 * Physical label description. Width/height are the label stock; the printable width is
 * capped at 48 mm because a 58 mm-class 203 dpi head only has 384 dots.
 */
data class LabelSpec(
    val widthMm: Float = 50f,
    val heightMm: Float = 25f,
    val offsetXMm: Float = 0f,
    val offsetYMm: Float = 0f,
    val showStoreName: Boolean = true,
    val showPrice: Boolean = true,
    val showMrp: Boolean = true
) {
    init {
        require(widthMm in 30f..80f) { "Label width must be 30–80 mm" }
        require(heightMm in 20f..60f) { "Label height must be 20–60 mm" }
        require(offsetXMm in -3f..3f) { "Horizontal offset must be within ±3 mm" }
        require(offsetYMm in -3f..3f) { "Vertical offset must be within ±3 mm" }
    }
}

/**
 * Pure geometry for a label at a fixed DPI. Rendering text and bars is the platform
 * renderer's job; every number here can be unit-tested on the JVM.
 */
object LabelLayout {

    const val DPI = 203
    const val DOTS_PER_MM = DPI / 25.4f
    const val MAX_PRINTABLE_WIDTH_MM = 48f

    private const val PADDING_PX = 6
    private const val STORE_HEIGHT_PX = 16
    private const val NAME_HEIGHT_PX = 24
    private const val VARIANT_HEIGHT_PX = 16
    private const val PRICE_HEIGHT_PX = 22
    private const val HUMAN_READABLE_HEIGHT_PX = 16

    fun printableWidthPx(widthMm: Float): Int =
        (minOf(widthMm, MAX_PRINTABLE_WIDTH_MM) * DOTS_PER_MM).roundToInt()

    fun heightPx(heightMm: Float): Int = (heightMm * DOTS_PER_MM).roundToInt()

    fun plan(content: LabelContent, spec: LabelSpec): LabelPlan {
        val width = printableWidthPx(spec.widthMm)
        val height = heightPx(spec.heightMm)
        var y = 2

        val storeBox = if (spec.showStoreName) {
            LabelBox(PADDING_PX, y, width - PADDING_PX, y + STORE_HEIGHT_PX).also {
                y += STORE_HEIGHT_PX + 1
            }
        } else {
            null
        }
        val nameBox = LabelBox(PADDING_PX, y, width - PADDING_PX, y + NAME_HEIGHT_PX).also {
            y += NAME_HEIGHT_PX + 1
        }
        val variantBox = if (!content.variantLabel.isNullOrBlank()) {
            LabelBox(PADDING_PX, y, width - PADDING_PX, y + VARIANT_HEIGHT_PX).also {
                y += VARIANT_HEIGHT_PX + 1
            }
        } else {
            null
        }

        val showPriceRow = spec.showPrice && !content.priceText.isNullOrBlank() ||
            spec.showMrp && !content.mrpText.isNullOrBlank()
        val priceBox = if (showPriceRow) {
            LabelBox(PADDING_PX, y, width - PADDING_PX, y + PRICE_HEIGHT_PX).also {
                y += PRICE_HEIGHT_PX + 2
            }
        } else {
            null
        }

        val humanReadableBox = LabelBox(
            PADDING_PX,
            height - 2 - HUMAN_READABLE_HEIGHT_PX,
            width - PADDING_PX,
            height - 2
        )
        val barcodeTop = (priceBox?.bottom ?: variantBox?.bottom ?: nameBox.bottom) + 2
        val barcodeBottom = humanReadableBox.top - 2
        require(barcodeBottom > barcodeTop) {
            "Label is too short for its content (${height}px)"
        }
        val barcodeBox = LabelBox(PADDING_PX, barcodeTop, width - PADDING_PX, barcodeBottom)

        val modules = Code128.encodeWithQuietZone(content.barcode)
        var moduleWidth = (barcodeBox.width / modules.size)
        if (moduleWidth < 1) moduleWidth = 1
        val barcodeWidth = moduleWidth * modules.size
        val barcodeLeft = barcodeBox.centerX - barcodeWidth / 2

        val plan = LabelPlan(
            widthPx = width,
            heightPx = height,
            storeBox = storeBox,
            nameBox = nameBox,
            variantBox = variantBox,
            priceBox = priceBox,
            barcodeBox = barcodeBox,
            humanReadableBox = humanReadableBox,
            barcodeModules = modules,
            moduleWidthDots = moduleWidth,
            barcodeLeftPx = barcodeLeft
        )
        return plan.shifted(spec)
    }

    /** Shifts every box by the configured alignment offset, clamped inside the label. */
    private fun LabelPlan.shifted(spec: LabelSpec): LabelPlan {
        var dx = (spec.offsetXMm * DOTS_PER_MM).roundToInt()
        var dy = (spec.offsetYMm * DOTS_PER_MM).roundToInt()

        val contentLeft = minOf(
            storeBox?.left ?: Int.MAX_VALUE,
            nameBox.left,
            barcodeLeftPx,
            humanReadableBox.left
        )
        val contentRight = maxOf(
            storeBox?.right ?: 0,
            nameBox.right,
            barcodeLeftPx + barcodeWidthPx,
            humanReadableBox.right
        )
        val contentTop = storeBox?.top ?: nameBox.top
        val contentBottom = humanReadableBox.bottom

        if (contentLeft + dx < 0) dx = -contentLeft
        if (contentRight + dx > widthPx) dx = widthPx - contentRight
        if (contentTop + dy < 0) dy = -contentTop
        if (contentBottom + dy > heightPx) dy = heightPx - contentBottom

        fun LabelBox.moved() = LabelBox(left + dx, top + dy, right + dx, bottom + dy)
        return copy(
            storeBox = storeBox?.moved(),
            nameBox = nameBox.moved(),
            variantBox = variantBox?.moved(),
            priceBox = priceBox?.moved(),
            barcodeBox = barcodeBox.moved(),
            humanReadableBox = humanReadableBox.moved(),
            barcodeLeftPx = barcodeLeftPx + dx
        )
    }
}

data class LabelPlan(
    val widthPx: Int,
    val heightPx: Int,
    val storeBox: LabelBox?,
    val nameBox: LabelBox,
    val variantBox: LabelBox?,
    val priceBox: LabelBox?,
    val barcodeBox: LabelBox,
    val humanReadableBox: LabelBox,
    val barcodeModules: BooleanArray,
    val moduleWidthDots: Int,
    val barcodeLeftPx: Int
) {
    val barcodeWidthPx: Int get() = barcodeModules.size * moduleWidthDots
}
