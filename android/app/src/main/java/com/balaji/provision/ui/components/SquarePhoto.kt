package com.balaji.provision.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.unit.IntRect
import coil.size.Size
import coil.size.pxOrElse
import coil.transform.Transformation
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Turns every product photo into the same square, whatever shape it was taken in.
 *
 * A photo that can lose its edges is cut to its middle (see [canCrop]). Any other is shown whole
 * on white, and so is every photo when [whole] asks for all of it, as the product page does. The
 * white itself disappears into the tile (see [ProductThumb]).
 */
internal class SquarePhoto(private val whole: Boolean) : Transformation {

    override val cacheKey = "square-photo-1-$whole"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val onWhite = isOnWhite(edgePixels(input))
        val source = if (!whole && canCrop(input.width, input.height, onWhite)) {
            centredSquare(input.width, input.height)
        } else {
            IntRect(0, 0, input.width, input.height)
        }
        val wanted = max(size.width.pxOrElse { 0 }, size.height.pxOrElse { 0 })
        val longest = max(source.width, source.height)
        val side = if (wanted > 0) min(longest, wanted) else longest
        val target = centredFit(source.width, source.height, side, if (onWhite) MARGIN else 0f)

        val square = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(square).apply {
            drawColor(Color.WHITE)
            drawBitmap(input, source.toAndroid(), target.toAndroid(), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return square
    }

    private companion object {
        /** Room around a packet, so it does not touch the edge of its tile. */
        const val MARGIN = 0.05f
    }
}

/** The colours along all four edges of the photo: the background, if it has one. */
private fun edgePixels(photo: Bitmap): IntArray {
    val width = photo.width
    val height = photo.height
    val pixels = IntArray(2 * (width + height))
    photo.getPixels(pixels, 0, width, 0, 0, width, 1)
    photo.getPixels(pixels, width, width, 0, height - 1, width, 1)
    photo.getPixels(pixels, 2 * width, 1, 0, 0, 1, height)
    photo.getPixels(pixels, 2 * width + height, 1, width - 1, 0, 1, height)
    return pixels
}

/**
 * Whether a photo has a white or see-through background. A packet often touches the edge of its
 * photo, so two fifths of the edge being white is enough. Measured on 166 of the store's photos.
 */
internal fun isOnWhite(edge: IntArray): Boolean {
    val white = edge.count { pixel ->
        val alpha = pixel ushr 24
        val darkest = min(min(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF), pixel and 0xFF)
        alpha < 16 || darkest >= 235
    }
    return white * 5 >= edge.size * 2
}

/**
 * Whether a photo can be cut to a square without losing what it shows.
 *
 * A packet on white cannot: its ends are the photo's ends. Names run across a packet, so cutting
 * the sides of a wide photo loses letters, while a tall one gives up only its top and bottom.
 */
internal fun canCrop(width: Int, height: Int, onWhite: Boolean): Boolean =
    !onWhite && width.toFloat() / height in 0.65f..1.25f

/** The largest square in the middle of a photo. */
internal fun centredSquare(width: Int, height: Int): IntRect {
    val side = min(width, height)
    val left = (width - side) / 2
    val top = (height - side) / 2
    return IntRect(left, top, left + side, top + side)
}

/** Where a whole photo sits on a square [side] wide, centred, with [margin] of the side free. */
internal fun centredFit(width: Int, height: Int, side: Int, margin: Float): IntRect {
    val scale = side * (1f - 2f * margin) / max(width, height)
    val shownWidth = (width * scale).roundToInt().coerceIn(1, side)
    val shownHeight = (height * scale).roundToInt().coerceIn(1, side)
    val left = (side - shownWidth) / 2
    val top = (side - shownHeight) / 2
    return IntRect(left, top, left + shownWidth, top + shownHeight)
}

private fun IntRect.toAndroid() = Rect(left, top, right, bottom)
