package com.balaji.provision.domain.label

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Code 128 is encoded in-app rather than delegated to a library, so these tests pin the
 * symbol table, the checksum arithmetic and the subset choice against the standard's
 * worked examples. A wrong checksum would print a label that looks fine and never scans.
 */
class Code128Test {

    /** Expands Code 128 element widths ("212222") into one character per module. */
    private fun expand(vararg patterns: String): String = patterns.joinToString("") { pattern ->
        pattern.mapIndexed { index, width ->
            (if (index % 2 == 0) "1" else "0").repeat(width.digitToInt())
        }.joinToString("")
    }

    private fun modules(value: String): String =
        Code128.encode(value).joinToString("") { if (it) "1" else "0" }

    @Test
    fun `two digits use subset C with the standard start, checksum and stop`() {
        // START C (105), value 12, checksum (105 + 12) % 103 = 14, STOP.
        val expected = expand("211232", "112232", "122231", "2331112")
        assertEquals(expected, modules("12"))
    }

    @Test
    fun `the twelve digit internal barcode encodes as six subset C pairs`() {
        val expected = expand(
            "211232", // START C
            "221231", "212222", "212222", "212222", "212222", "222122", // 20 00 00 00 00 01
            "322112", // checksum 28
            "2331112" // STOP
        )
        assertEquals(expected, modules("200000000001"))
        // 11 start + 6*11 values + 11 checksum + 13 stop.
        assertEquals(101, Code128.encode("200000000001").size)
    }

    @Test
    fun `odd digit counts and letters fall back to subset B`() {
        val encoded = modules("123")
        assertTrue(encoded.startsWith(expand("211214"))) // START B
        assertEquals(11 + 3 * 11 + 11 + 13, encoded.length)
    }

    @Test
    fun `quiet zones are ten modules on each side`() {
        val plain = Code128.encode("200000000001")
        val padded = Code128.encodeWithQuietZone("200000000001")
        assertEquals(plain.size + 2 * Code128.QUIET_ZONE_MODULES, padded.size)
        repeat(Code128.QUIET_ZONE_MODULES) { index ->
            assertFalse(padded[index])
            assertFalse(padded[padded.lastIndex - index])
        }
        assertEquals(plain.toList(), padded.drop(Code128.QUIET_ZONE_MODULES).dropLast(Code128.QUIET_ZONE_MODULES))
    }

    @Test
    fun `width in dots multiplies every module`() {
        val value = "200000000001"
        assertEquals(Code128.encode(value).size * 3, Code128.widthDots(value, 3))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `an empty value is rejected`() {
        Code128.encode("")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non ascii characters are rejected`() {
        Code128.encode("क")
    }

    @Test
    fun `an even digit count switches to subset C only when every character is a digit`() {
        // "1A" is even but not numeric.
        assertTrue(modules("1A").startsWith(expand("211214")))
        // "12" is even and numeric.
        assertTrue(modules("12").startsWith(expand("211232")))
    }

    @Test
    fun `internal barcode rules accept only the twelve digit 2 prefix format`() {
        assertTrue(BarcodeRules.isInternalBarcode("200000000001"))
        assertTrue(BarcodeRules.isInternalBarcode("299999999999"))
        assertFalse(BarcodeRules.isInternalBarcode("100000000001"))
        assertFalse(BarcodeRules.isInternalBarcode("20000000000"))
        assertFalse(BarcodeRules.isInternalBarcode("2000000000001"))
        assertFalse(BarcodeRules.isInternalBarcode("20000000000A"))
        assertFalse(BarcodeRules.isInternalBarcode(null))
    }

    @Test
    fun `printable barcodes need content Code 128 can represent`() {
        assertTrue(BarcodeRules.isPrintable("200000000001"))
        assertTrue(BarcodeRules.isPrintable("ABC-123"))
        assertFalse(BarcodeRules.isPrintable(null))
        assertFalse(BarcodeRules.isPrintable(""))
        assertFalse(BarcodeRules.isPrintable("   "))
        assertFalse(BarcodeRules.isPrintable("टेस्ट"))
        assertFalse(BarcodeRules.isPrintable("A".repeat(21)))
    }

    @Test
    fun `display grouping never changes the scanned digits`() {
        assertEquals("2000 0000 0001", BarcodeRules.formatForDisplay("200000000001"))
        assertEquals("200000000001".filter { it.isDigit() }, BarcodeRules.formatForDisplay("200000000001").filter { it.isDigit() })
    }

    @Test
    fun `scan verification ignores separators for numeric barcodes only`() {
        assertTrue(BarcodeRules.isScanMatch("200000000001", "200000000001"))
        assertTrue(BarcodeRules.isScanMatch("2000 0000 0001", "200000000001"))
        assertTrue(BarcodeRules.isScanMatch("  200000000001\n", "200000000001"))
        assertFalse(BarcodeRules.isScanMatch("200000000002", "200000000001"))
        assertFalse(BarcodeRules.isScanMatch("", "200000000001"))
        assertFalse(BarcodeRules.isScanMatch("200000000001", ""))
        // Alphanumeric symbols are case sensitive.
        assertTrue(BarcodeRules.isScanMatch("ABC-123", "ABC-123"))
        assertFalse(BarcodeRules.isScanMatch("abc-123", "ABC-123"))
    }
}
