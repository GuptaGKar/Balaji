package com.balaji.provision.domain.label

/**
 * Code 128 encoder (ISO/IEC 15417), written here instead of pulled from a library so
 * the module prints the same bits on every device and the encoding can be unit-tested
 * without Android.
 *
 * The internal Balaji barcode is 12 digits, so it uses subset C (two digits per symbol).
 * Imported barcodes with letters or an odd digit count fall back to subset B.
 */
object Code128 {

    /** Bar/space widths per symbol, six elements each, stop has seven. */
    private val PATTERNS = arrayOf(
        "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312",
        "132212", "221213", "221312", "231212", "112232", "122132", "122231", "113222",
        "123122", "123221", "223211", "221132", "221231", "213212", "223112", "312131",
        "311222", "321122", "321221", "312212", "322112", "322211", "212123", "212321",
        "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
        "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121",
        "313121", "211331", "231131", "213113", "213311", "213131", "311123", "311321",
        "331121", "312113", "312311", "332111", "314111", "221411", "431111", "111224",
        "111422", "121124", "121421", "141122", "141221", "112214", "112412", "122114",
        "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
        "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112",
        "421211", "212141", "214121", "412121", "111143", "111341", "131141", "114113",
        "114311", "411113", "411311", "113141", "114131", "311141", "411131", "211412",
        "211214", "211232", "2331112"
    )

    const val START_A = 103
    const val START_B = 104
    const val START_C = 105
    const val STOP = 106

    /** Quiet zone recommended on each side, in modules, so cheap scan engines lock on. */
    const val QUIET_ZONE_MODULES = 10

    /**
     * Encodes [value] and returns one boolean per module (true = bar), without the
     * quiet zones. Throws [IllegalArgumentException] for characters Code 128 cannot
     * represent or an empty value.
     */
    fun encode(value: String): BooleanArray {
        require(value.isNotEmpty()) { "Barcode value is empty" }
        val symbols = mutableListOf<Int>()
        val values: List<Int>

        if (value.length >= 2 && value.all { it.isDigit() } && value.length % 2 == 0) {
            symbols += START_C
            values = value.chunked(2).map { it.toInt() }
        } else {
            symbols += START_B
            values = value.map { char ->
                require(char.code in 32..126) {
                    "Code 128 subset B cannot encode '${char}'"
                }
                char.code - 32
            }
        }
        symbols += values

        val checksum = (symbols.first() + values.withIndex().sumOf { (index, value) ->
            (index + 1) * value
        }) % 103
        symbols += checksum
        symbols += STOP

        return symbols.flatMap { symbol -> patternModules(PATTERNS[symbol]) }.toBooleanArray()
    }

    /** Barcode width in dots for a given module (X-dimension) width. */
    fun widthDots(value: String, moduleWidthDots: Int): Int =
        encode(value).size * moduleWidthDots

    /** Adds [modules] quiet modules on both sides. */
    fun encodeWithQuietZone(value: String, modules: Int = QUIET_ZONE_MODULES): BooleanArray {
        val encoded = encode(value)
        val quiet = BooleanArray(modules)
        return quiet + encoded + quiet
    }

    private fun patternModules(pattern: String): List<Boolean> {
        val modules = ArrayList<Boolean>(11)
        pattern.forEachIndexed { index, widthChar ->
            // Index 0 is a bar, then the elements alternate space/bar.
            val bar = index % 2 == 0
            repeat(widthChar.digitToInt()) { modules += bar }
        }
        return modules
    }
}

/** Rules for the persistent barcode values Balaji stores and prints. */
object BarcodeRules {

    const val INTERNAL_LENGTH = 12
    const val INTERNAL_PREFIX = '2'

    private val INTERNAL_REGEX = Regex("^${INTERNAL_PREFIX}[0-9]{${INTERNAL_LENGTH - 1}}$")

    fun isInternalBarcode(value: String?): Boolean = value != null && INTERNAL_REGEX.matches(value)

    /**
     * A barcode is printable when Code 128 can represent it. Internal numbers are
     * validated strictly; imported values only need printable ASCII.
     */
    fun isPrintable(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        if (isInternalBarcode(value)) return true
        return value.length in 1..20 && value.all { it.code in 32..126 }
    }

    /** 2000 0000 0001 — display only; scanners always return the raw digits. */
    fun formatForDisplay(value: String): String = value.chunked(4).joinToString(" ")

    /**
     * Compares what a handheld scanner typed with the barcode that was printed.
     *
     * Numeric barcodes ignore spaces and other separators a scanner keyboard may add;
     * alphanumeric values must match exactly because case is part of the symbol.
     */
    fun isScanMatch(scanned: String, expected: String): Boolean {
        val cleanExpected = expected.trim()
        val cleanScanned = scanned.trim()
        if (cleanExpected.isEmpty() || cleanScanned.isEmpty()) return false
        return if (cleanExpected.all { it.isDigit() }) {
            cleanScanned.filter { it.isDigit() } == cleanExpected
        } else {
            cleanScanned == cleanExpected
        }
    }
}
