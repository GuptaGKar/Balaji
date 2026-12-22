package com.balaji.provision.domain.model

import java.text.Normalizer

/** One item read out of a pasted, typed or spoken list, before it is matched to a product. */
data class ShoppingEntry(val item: String, val quantity: String)

/**
 * Reads a whole list at once: a WhatsApp message, a line typed with commas, or a sentence spoken
 * into the phone.
 *
 * Items end at a new line, a comma or "aur". Speech has neither, so "chini 2 kilo atta 5 kilo" is
 * cut at its quantities. The quantity can come before or after the name.
 */
fun parseShoppingText(text: String): List<ShoppingEntry> =
    text.take(MAX_TEXT)
        .lines()
        .map { it.replace(CHAT_PREFIX, "") }
        .flatMap { it.split(SEPARATOR) }
        .flatMap(::readEntries)
        .filter { entry -> entry.item.any(Char::isLetter) }
        .map { ShoppingEntry(it.item.take(90).trim(), it.quantity.take(24).trim()) }
        .take(MAX_ENTRIES)

private const val MAX_TEXT = 6_000
private const val MAX_ENTRIES = 60

/** "[22/12/26, 10:30 am] Lulu: " in front of a copied chat message. */
private val CHAT_PREFIX = Regex("^\\s*\\[[^\\]]*\\]\\s*[^:]{1,40}:\\s*")

/** A comma between two digits is a decimal comma, not the end of an item. */
internal val SEPARATOR = Regex("[;•●|]|,(?!\\d)|(?<!\\d),|\\s(?:aur|और)\\s", RegexOption.IGNORE_CASE)

/** "1. ", "2) " and "- " in front of an item. */
private val BULLET = Regex("^\\s*(?:[-–*·]+|\\d{1,2}[.)])\\s+")

private val UNIT_WORDS = SHOPPING_UNITS.keys.sortedByDescending { it.length }.joinToString("|")
private val QUANTITY = Regex(
    "(?<![\\p{L}\\p{N}.])(\\d+(?:[.,]\\d+)?)\\s*($UNIT_WORDS)?\\.?(?![\\p{L}\\p{M}\\p{N}])",
    RegexOption.IGNORE_CASE
)

/** "2 x 500 g" is two packs of 500 g: written as "500 g 2", it reads like "Maggi 70 g 4". */
private val PACKS_OF = Regex(
    "(?<![\\p{L}\\p{N}.])(\\d+)\\s*[x×*]\\s*(\\d+(?:\\.\\d+)?\\s*(?:$UNIT_WORDS))(?![\\p{L}\\p{M}\\p{N}])",
    RegexOption.IGNORE_CASE
)
private val TIMES = Regex("(?<=\\d)\\s*[x×*](?=\\s)|(?<=\\s)[x×*]\\s*(?=\\d)", RegexOption.IGNORE_CASE)

internal val NUMBER_WORDS: Map<String, String> = mapOf(
    "1" to "ek one एक", "2" to "do two दो", "3" to "teen three तीन", "4" to "char chaar four चार",
    "5" to "paanch panch five पांच पाँच", "6" to "chhe che six छह छः छे", "7" to "saat seven सात",
    "8" to "aath eight आठ", "9" to "nau nine नौ", "10" to "das ten दस",
    "0.5" to "aadha adha half आधा", "1.5" to "dedh डेढ़", "2.5" to "dhai ढाई", "0.25" to "paav pav पाव"
).flatMap { (number, words) -> words.split(' ').map { composed(it) to number } }.toMap()

/** A number in words counts only in front of a unit: "do kilo" is 2 kg, but "pav" alone is bread. */
private val WORD_BEFORE_UNIT = Regex(
    "(?<![\\p{L}\\p{M}])(${NUMBER_WORDS.keys.sortedByDescending { it.length }.joinToString("|")})\\s+(?=(?:$UNIT_WORDS)(?![\\p{L}\\p{M}]))"
)

internal fun composed(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFC)

/** One item's words with digits, "do kilo" and "2 x 500 g" written the one way that is read. */
internal fun plainQuantities(raw: String): String =
    raw.replace(BULLET, "")
        .map { char -> if (char.isDigit()) Character.digit(char, 10).toString() else char.toString() }
        .joinToString("")
        .let { line ->
            // Lower case only for finding the words; the customer's own spelling is kept.
            val lower = composed(line)
            if (WORD_BEFORE_UNIT.containsMatchIn(lower)) {
                WORD_BEFORE_UNIT.replace(lower) { NUMBER_WORDS.getValue(it.groupValues[1]) + " " }
            } else {
                line
            }
        }
        .replace(PACKS_OF, "$2 $1")
        .replace(TIMES, " ")

/** A quantity such as "2 kilo" or "500 g" where it stands in the text. */
internal fun quantitiesIn(text: String): List<MatchResult> = QUANTITY.findAll(text).toList()

private fun readEntries(raw: String): List<ShoppingEntry> {
    val text = plainQuantities(raw)
    val found = quantitiesIn(text)
    if (found.isEmpty()) return listOf(ShoppingEntry(tidyName(text), ""))

    val quantities = found.map { it.value.trim().trimEnd('.') }
    // The words before the first quantity, between each two, and after the last.
    val words = buildList {
        var from = 0
        found.forEach { match ->
            add(tidyName(text.substring(from, match.range.first)))
            from = match.range.last + 1
        }
        add(tidyName(text.substring(from)))
    }
    if (found.size == 1) {
        return listOf(ShoppingEntry("${words[0]} ${words[1]}".trim(), quantities[0]))
    }
    return if (words.first().isBlank()) quantityFirst(quantities, words.drop(1)) else nameFirst(quantities, words)
}

/** "chini 2 kilo atta 5 kilo". A quantity with no name before it is the count: "maggi 70 g 4". */
private fun nameFirst(quantities: List<String>, words: List<String>): List<ShoppingEntry> {
    val entries = mutableListOf<ShoppingEntry>()
    quantities.forEachIndexed { index, quantity ->
        val previous = entries.lastOrNull()
        if (words[index].isBlank() && previous != null) {
            entries[entries.lastIndex] = ShoppingEntry("${previous.item} ${previous.quantity}", quantity)
        } else {
            entries += ShoppingEntry(words[index], quantity)
        }
    }
    if (words.last().isNotBlank()) entries += ShoppingEntry(words.last(), "")
    return entries
}

/** "2 kg chini 5 kg atta", and names that start with a number: "5 star 2". */
private fun quantityFirst(quantities: List<String>, words: List<String>): List<ShoppingEntry> {
    val entries = mutableListOf<ShoppingEntry>()
    quantities.forEachIndexed { index, quantity ->
        val previous = entries.lastOrNull()
        when {
            previous == null -> entries += ShoppingEntry(words[index], quantity)
            words[index].isBlank() ->
                entries[entries.lastIndex] = ShoppingEntry("${previous.quantity} ${previous.item}", quantity)
            previous.item.isBlank() ->
                entries[entries.lastIndex] = ShoppingEntry("${words[index]} $quantity", previous.quantity)
            else -> entries += ShoppingEntry(words[index], quantity)
        }
    }
    return entries
}

/** Drops the punctuation and joining words left at either end of a name. */
internal fun tidyName(raw: String): String {
    var name = raw.trim()
    while (true) {
        val next = name.trim(' ', '-', '–', ':', '=', '.', ',', '+', '&', '(', ')', '/', '*')
            .replace(Regex("^(?:and|aur|और|of)\\s+|\\s+(?:and|aur|और)$", RegexOption.IGNORE_CASE), "")
        if (next == name) return name
        name = next
    }
}
