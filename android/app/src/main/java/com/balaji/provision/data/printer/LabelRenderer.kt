package com.balaji.provision.data.printer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.balaji.provision.domain.label.BarcodeRules
import com.balaji.provision.domain.label.LabelBox
import com.balaji.provision.domain.label.LabelContent
import com.balaji.provision.domain.label.LabelLayout
import com.balaji.provision.domain.label.LabelPlan
import com.balaji.provision.domain.label.LabelSpec
import com.balaji.provision.domain.label.MonoBitmap
import javax.inject.Inject

interface LabelRasterizer {
    /** Draws the complete 1-bit label. Text and bars never leave [LabelPlan]'s boxes. */
    fun render(content: LabelContent, spec: LabelSpec): MonoBitmap
}

/**
 * Android bitmap renderer. All geometry comes from the pure [LabelLayout], so the only
 * device-specific parts here are font metrics and pixels.
 */
class AndroidLabelRasterizer @Inject constructor() : LabelRasterizer {

    override fun render(content: LabelContent, spec: LabelSpec): MonoBitmap {
        val plan = LabelLayout.plan(content, spec)
        val bitmap = Bitmap.createBitmap(plan.widthPx, plan.heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }

        plan.storeBox?.let {
            drawText(canvas, content.storeName, it, paint, preferredPx = 14f, bold = false)
        }
        drawText(canvas, content.productName, plan.nameBox, paint, preferredPx = 21f, bold = true)
        plan.variantBox?.let {
            content.variantLabel?.let { label ->
                drawText(canvas, label, it, paint, preferredPx = 15f, bold = false)
            }
        }

        plan.priceBox?.let { box ->
            val price = content.priceText?.takeIf { spec.showPrice }
            val mrp = content.mrpText?.takeIf { spec.showMrp }
            if (price != null && mrp != null) {
                val half = LabelBox(box.left, box.top, box.left + box.width * 55 / 100, box.bottom)
                drawText(canvas, price, half, paint, preferredPx = 20f, bold = true)
                val mrpBox = LabelBox(box.left + box.width * 55 / 100, box.top, box.right, box.bottom)
                drawText(canvas, mrp, mrpBox, paint, preferredPx = 13f, bold = false, alignRight = true)
            } else {
                val text = price ?: mrp
                if (text != null) drawText(canvas, text, box, paint, preferredPx = 20f, bold = true)
            }
        }

        drawBarcode(canvas, plan, paint)
        drawText(
            canvas,
            BarcodeRules.formatForDisplay(content.barcode),
            plan.humanReadableBox,
            paint,
            preferredPx = 14f,
            bold = false,
            centered = true
        )

        return threshold(bitmap)
    }

    private fun drawBarcode(canvas: Canvas, plan: LabelPlan, paint: Paint) {
        paint.style = Paint.Style.FILL
        paint.typeface = Typeface.DEFAULT
        val top = plan.barcodeBox.top.toFloat()
        val bottom = plan.barcodeBox.bottom.toFloat()
        val module = plan.moduleWidthDots.toFloat()
        plan.barcodeModules.forEachIndexed { index, bar ->
            if (bar) {
                val left = plan.barcodeLeftPx + index * module
                canvas.drawRect(left, top, left + module, bottom, paint)
            }
        }
    }

    /**
     * One line of text, shrunk until it fits, then ellipsized. Drawing stops at the box
     * edge, so a long product name can never bleed into the barcode or off the label.
     */
    private fun drawText(
        canvas: Canvas,
        text: String,
        box: LabelBox,
        paint: Paint,
        preferredPx: Float,
        bold: Boolean,
        alignRight: Boolean = false,
        centered: Boolean = false
    ) {
        if (text.isBlank() || box.width <= 0 || box.height <= 0) return
        paint.style = Paint.Style.FILL
        paint.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)

        var size = minOf(preferredPx, box.height * 0.9f)
        paint.textSize = size
        while (size > 9f && paint.measureText(text) > box.width) {
            size -= 0.5f
            paint.textSize = size
        }
        val fitted = if (paint.measureText(text) > box.width) ellipsize(text, paint, box.width) else text

        paint.textAlign = when {
            centered -> Paint.Align.CENTER
            alignRight -> Paint.Align.RIGHT
            else -> Paint.Align.LEFT
        }
        val metrics = paint.fontMetrics
        val baseline = box.top + box.height / 2f - (metrics.ascent + metrics.descent) / 2f
        val x = when {
            centered -> box.centerX.toFloat()
            alignRight -> box.right.toFloat()
            else -> box.left.toFloat()
        }
        canvas.save()
        canvas.clipRect(RectF(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat()))
        canvas.drawText(fitted, x, baseline, paint)
        canvas.restore()
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Int): String {
        val suffix = "…"
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + suffix) > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + suffix
    }

    private fun threshold(bitmap: Bitmap): MonoBitmap {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val mono = MonoBitmap(width, height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val color = pixels[y * width + x]
                val luminance = (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000
                if (luminance < 160) mono.set(x, y)
            }
        }
        return mono
    }
}

/** Preview / debug rendering only; the printer receives [MonoBitmap] through a protocol. */
fun MonoBitmap.toAndroidBitmap(): Bitmap {
    val pixels = IntArray(width * height)
    for (y in 0 until height) {
        for (x in 0 until width) {
            pixels[y * width + x] = if (this[x, y]) Color.BLACK else Color.WHITE
        }
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}
