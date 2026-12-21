package com.balaji.provision.domain.label

import com.balaji.provision.domain.model.PrinterProtocol
import com.balaji.provision.domain.model.PrinterSettings
import java.util.Locale

/**
 * Turns a rendered label into printer bytes. Kept separate from the Bluetooth
 * transport so the command stream can be asserted byte-for-byte in tests.
 *
 * Two profiles ship because the Atpos E58 command set could not be verified without
 * the physical unit: ESC/POS raster (works on the majority of 58 mm-class printers)
 * and TSPL (label printers that understand SIZE/GAP/BITMAP). The store selects the
 * profile once in printer settings; nothing is hard-coded to a single device.
 */
class LabelCommandEncoder {

    fun encode(bitmap: MonoBitmap, settings: PrinterSettings): ByteArray =
        when (settings.protocol) {
            PrinterProtocol.ESC_POS -> EscPosRasterProtocol.encode(bitmap, settings)
            PrinterProtocol.TSPL -> TsplBitmapProtocol.encode(bitmap, settings)
        }

    /**
     * Commands for the printer's own gap/label calibration, where the protocol has one.
     * ESC/POS has no calibration command; the printer's feed button is the documented
     * fallback, so this returns an empty array rather than inventing bytes.
     */
    fun calibration(settings: PrinterSettings): ByteArray =
        when (settings.protocol) {
            PrinterProtocol.TSPL -> "GAPDETECT\r\n".toByteArray(Charsets.US_ASCII)
            PrinterProtocol.ESC_POS -> ByteArray(0)
        }
}

/** ESC/POS `GS v 0` raster image followed by a label feed (`GS FF`). */
object EscPosRasterProtocol {

    fun encode(bitmap: MonoBitmap, settings: PrinterSettings): ByteArray {
        val widthBytes = (bitmap.width + 7) / 8
        val out = ArrayList<Byte>(7 + widthBytes * bitmap.height + 2)

        // ESC @ — reset printer.
        out += 0x1B.toByte()
        out += 0x40.toByte()

        // GS v 0 m xL xH yL yH — raster bit image, MSB first.
        out += 0x1D.toByte()
        out += 0x76.toByte()
        out += 0x30.toByte()
        out += 0x00.toByte()
        out += (widthBytes and 0xFF).toByte()
        out += ((widthBytes shr 8) and 0xFF).toByte()
        out += (bitmap.height and 0xFF).toByte()
        out += ((bitmap.height shr 8) and 0xFF).toByte()

        for (y in 0 until bitmap.height) {
            for (byteIndex in 0 until widthBytes) {
                var value = 0
                for (bit in 0 until 8) {
                    val x = byteIndex * 8 + bit
                    if (x < bitmap.width && bitmap[x, y]) {
                        value = value or (0x80 shr bit)
                    }
                }
                out += value.toByte()
            }
        }

        // GS FF — feed to the next gap on label printers. Harmless on receipt stock.
        out += 0x1D.toByte()
        out += 0x0C.toByte()

        return out.toByteArray()
    }
}

/** TSPL program: one bitmap label, printed with a single copy per command. */
object TsplBitmapProtocol {

    fun encode(bitmap: MonoBitmap, settings: PrinterSettings): ByteArray {
        val widthBytes = (bitmap.width + 7) / 8
        val header = buildString {
            append("SIZE ").append(mm(settings.labelWidthMm)).append(" mm,")
                .append(mm(settings.labelHeightMm)).append(" mm\r\n")
            append("GAP ").append(mm(settings.gapMm)).append(" mm,0 mm\r\n")
            append("DIRECTION 1\r\n")
            append("DENSITY ").append(settings.density.coerceIn(0, 15)).append("\r\n")
            append("SPEED 3\r\n")
            append("CLS\r\n")
            append("BITMAP 0,0,").append(widthBytes).append(',').append(bitmap.height)
                .append(",0,")
        }.toByteArray(Charsets.US_ASCII)

        val rows = ByteArray(widthBytes * bitmap.height)
        for (y in 0 until bitmap.height) {
            for (byteIndex in 0 until widthBytes) {
                var value = 0
                for (bit in 0 until 8) {
                    val x = byteIndex * 8 + bit
                    if (x < bitmap.width && bitmap[x, y]) {
                        value = value or (0x80 shr bit)
                    }
                }
                rows[y * widthBytes + byteIndex] = value.toByte()
            }
        }

        val footer = "\r\nPRINT 1,1\r\n".toByteArray(Charsets.US_ASCII)
        return header + rows + footer
    }

    private fun mm(value: Float): String {
        val rounded = (value * 10f).toInt() / 10f
        return if (rounded % 1f == 0f) {
            rounded.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", rounded)
        }
    }
}
