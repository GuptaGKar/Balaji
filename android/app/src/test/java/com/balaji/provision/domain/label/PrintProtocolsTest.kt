package com.balaji.provision.domain.label

import com.balaji.provision.domain.model.PrinterProtocol
import com.balaji.provision.domain.model.PrinterSettings
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Byte-level tests for both supported command streams. The printer hardware is not
 * required to prove the framing: ESC/POS raster and TSPL bitmap are deterministic.
 */
class PrintProtocolsTest {

    private fun sampleBitmap(): MonoBitmap = MonoBitmap(8, 2).apply {
        set(0, 0)
        set(7, 0)
        set(3, 1)
    }

    @Test
    fun `ESC POS raster writes reset, raster header, msb first rows and a label feed`() {
        val bytes = EscPosRasterProtocol.encode(sampleBitmap(), PrinterSettings())

        val expected = byteArrayOf(
            0x1B, 0x40, // ESC @ reset
            0x1D, 0x76, 0x30, 0x00, // GS v 0, normal mode
            0x01, 0x00, // one byte per row
            0x02, 0x00, // two rows
            0x81.toByte(), // 1000 0001
            0x10, // 0001 0000
            0x1D, 0x0C // GS FF feed to next gap
        )
        assertArrayEquals(expected, bytes)
    }

    @Test
    fun `ESC POS header carries the real dot dimensions of a full label`() {
        val bitmap = MonoBitmap(384, 200)
        val bytes = EscPosRasterProtocol.encode(bitmap, PrinterSettings())
        // 384 / 8 = 48 bytes per row; 200 = 0x00C8.
        assertEquals(0x30, bytes[6].toInt())
        assertEquals(0x00, bytes[7].toInt())
        assertEquals(0xC8.toByte(), bytes[8])
        assertEquals(0x00, bytes[9].toInt())
        assertEquals(10 + 48 * 200 + 2, bytes.size)
    }

    @Test
    fun `TSPL emits size, gap, density, bitmap and one print command`() {
        val bytes = TsplBitmapProtocol.encode(sampleBitmap(), PrinterSettings())
        val text = bytes.toString(Charsets.ISO_8859_1)

        assertTrue(text.startsWith("SIZE 50 mm,25 mm\r\n"))
        assertTrue(text.contains("GAP 2 mm,0 mm\r\n"))
        assertTrue(text.contains("DIRECTION 1\r\n"))
        assertTrue(text.contains("DENSITY 8\r\n"))
        assertTrue(text.contains("SPEED 3\r\n"))
        assertTrue(text.contains("CLS\r\n"))
        assertTrue(text.contains("BITMAP 0,0,1,2,0,"))
        assertTrue(text.endsWith("\r\nPRINT 1,1\r\n"))
        // The two bitmap rows sit between the BITMAP line and PRINT.
        val marker = "BITMAP 0,0,1,2,0,".toByteArray(Charsets.ISO_8859_1)
        val start = text.indexOf("BITMAP 0,0,1,2,0,") + marker.size
        assertEquals(0x81.toByte(), bytes[start])
        assertEquals(0x10.toByte(), bytes[start + 1])
    }

    @Test
    fun `TSPL clamps density to the printer range`() {
        val bytes = TsplBitmapProtocol.encode(
            sampleBitmap(),
            PrinterSettings(density = 99)
        )
        assertTrue(bytes.toString(Charsets.ISO_8859_1).contains("DENSITY 15\r\n"))
    }

    @Test
    fun `TSPL uses the configured millimetres without float noise`() {
        val bytes = TsplBitmapProtocol.encode(
            sampleBitmap(),
            PrinterSettings(labelWidthMm = 50f, labelHeightMm = 25f, gapMm = 2.5f)
        )
        val text = bytes.toString(Charsets.ISO_8859_1)
        assertTrue(text.contains("SIZE 50 mm,25 mm\r\n"))
        assertTrue(text.contains("GAP 2.5 mm,0 mm\r\n"))
    }

    @Test
    fun `the encoder dispatches to the selected protocol`() {
        val encoder = LabelCommandEncoder()
        val esc = encoder.encode(sampleBitmap(), PrinterSettings(protocol = PrinterProtocol.ESC_POS))
        val tspl = encoder.encode(sampleBitmap(), PrinterSettings(protocol = PrinterProtocol.TSPL))
        assertEquals(0x1B.toByte(), esc[0])
        assertTrue(tspl.toString(Charsets.ISO_8859_1).startsWith("SIZE "))
    }

    @Test
    fun `calibration is only sent where the protocol defines it`() {
        val encoder = LabelCommandEncoder()
        assertEquals(
            0,
            encoder.calibration(PrinterSettings(protocol = PrinterProtocol.ESC_POS)).size
        )
        assertEquals(
            "GAPDETECT\r\n",
            encoder.calibration(PrinterSettings(protocol = PrinterProtocol.TSPL))
                .toString(Charsets.US_ASCII)
        )
    }
}
