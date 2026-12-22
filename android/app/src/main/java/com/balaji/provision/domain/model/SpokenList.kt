package com.balaji.provision.domain.model

/**
 * Turns what the phone heard into shopping-list items.
 *
 * People say "rusk bread milk 2 packet" without commas. [names] knows what the store sells, so the
 * words are cut where one product ends and the next begins. Words the store does not know are kept
 * as an item of their own, so nothing the customer said disappears without being seen.
 */
class SpokenListReader(private val names: (String) -> Boolean) {

    /**
     * The reading of [alternatives] (the recogniser's guesses, best first) with the fewest unknown
     * words: if it heard "risc" or "rusk", the store sells rusk. An item without a name is a
     * quantity said after a pause, and belongs to the item before it.
     */
    fun read(alternatives: List<String>): List<ShoppingEntry> =
        alternatives.map { it.take(MAX_HEARD) }.filter { it.isNotBlank() }.distinct()
            .map(::readOne)
            .filter { it.entries.isNotEmpty() }
            .minByOrNull { it.unknown }
            ?.entries.orEmpty()

    private class Reading(val entries: List<ShoppingEntry>, val unknown: Int)

    private class Part(val text: String, val isQuantity: Boolean)

    private class Item(var name: String, var quantity: String = "")

    private fun readOne(heard: String): Reading {
        var unknown = 0
        val entries = heard.replace(GIVE, " ").split(SEPARATOR).flatMap { chunk ->
            val items = mutableListOf<Item>()
            val parts = parts(plainQuantities(chunk))
            // "2 kilo chini 5 kilo atta" or "chini 2 kilo atta 5 kilo": people keep to one way.
            val quantityFirst = parts.firstOrNull()?.isQuantity == true
            var waiting: String? = null
            parts.forEachIndexed { index, part ->
                if (!part.isQuantity) {
                    val said = cut(part.text)
                    unknown += said.count { !it.second }
                    said.forEach { (name, _) ->
                        items += Item(name, waiting.orEmpty())
                        waiting = null
                    }
                } else if (quantityFirst && index < parts.lastIndex) {
                    waiting = listOfNotNull(waiting, part.text).joinToString(" ")
                } else {
                    val last = items.lastOrNull()
                    when {
                        last == null -> items += Item("", part.text)
                        last.quantity.isEmpty() -> last.quantity = part.text
                        // "maggi 70 g 4" is four packs of 70 g.
                        else -> {
                            last.name = "${last.name} ${last.quantity}"
                            last.quantity = part.text
                        }
                    }
                }
            }
            waiting?.let { items += Item("", it) }
            items.map { ShoppingEntry(it.name.take(90).trim(), it.quantity.take(24).trim()) }
        }
        return Reading(entries.take(MAX_ITEMS), unknown)
    }

    /** Words and quantities in the order they were said. */
    private fun parts(text: String): List<Part> = buildList {
        var from = 0
        fun words(until: Int) {
            text.substring(from, until).trim().takeIf { it.isNotEmpty() }?.let { addWords(it) }
        }
        quantitiesIn(text).forEach { match ->
            // "5 star" is a name, "2 bread" is not.
            val next = text.substring(match.range.last + 1).trimStart().substringBefore(' ')
            val named = "${match.value.trim()} ${composed(next)}" in NUMBER_NAMES
            if (named) return@forEach
            words(match.range.first)
            add(Part(match.value.trim().trimEnd('.'), isQuantity = true))
            from = match.range.last + 1
        }
        words(text.length)
    }

    /** "rusk do bread ek": a number in words, alone between names, is a count of packs. */
    private fun MutableList<Part>.addWords(text: String) {
        val pending = mutableListOf<String>()
        fun flush() {
            if (pending.isNotEmpty()) add(Part(pending.joinToString(" "), isQuantity = false))
            pending.clear()
        }
        text.split(SPACES).forEach { word ->
            val count = NUMBER_WORDS[composed(word)]?.takeIf { '.' !in it }
            if (count == null) {
                pending += word
            } else {
                flush()
                add(Part(count, isQuantity = true))
            }
        }
        flush()
    }

    /** The names in a run of words, longest first, each with whether the store knows it. */
    private fun cut(text: String): List<Pair<String, Boolean>> {
        val words = text.split(SPACES).map(::tidyName).filter { it.isNotEmpty() }
        val found = mutableListOf<Pair<String, Boolean>>()
        val unknown = mutableListOf<String>()
        fun flush() {
            if (unknown.isNotEmpty()) found += unknown.joinToString(" ") to false
            unknown.clear()
        }
        var at = 0
        while (at < words.size) {
            val length = (minOf(LONGEST_NAME, words.size - at) downTo 1).firstOrNull { size ->
                val run = words.subList(at, at + size)
                // "chawal ka atta" may hold a small word, but a name never starts or ends with one.
                !isNoise(run.first()) && !isNoise(run.last()) && names(run.joinToString(" "))
            }
            if (length != null) {
                flush()
                found += words.subList(at, at + length).joinToString(" ") to true
                at += length
            } else {
                if (isNoise(words[at])) flush() else unknown += words[at]
                at += 1
            }
        }
        flush()
        return found
    }

    private fun isNoise(word: String): Boolean = composed(word).let { it in NOISE || it in SHOPPING_UNITS }

    private companion object {
        const val MAX_HEARD = 1_000
        const val MAX_ITEMS = 60
        const val LONGEST_NAME = 5
        val SPACES = Regex("\\s+")
        val NUMBER_NAMES = setOf("5 star")

        /** "de do" means "give", not "two". */
        val GIVE = Regex("(?<![\\p{L}\\p{M}])(?:de\\s+(?:do|dena|dijiye)|दे\\s+(?:दो|देना|दीजिए))(?![\\p{L}\\p{M}])", RegexOption.IGNORE_CASE)

        /** Said around the items, never part of a name at its start or end. */
        val NOISE: Set<String> = (
            "and also then please i we want need get give me add the a an of some to list my with " +
                "aur bhi phir fir mujhe hume humein chahiye chaiye chahie lena dena dedo likho likh lo " +
                "ka ki ke ko hai hain ho wala wali bhaiya ji um uh hmm ok okay next item items " +
                "और भी फिर मुझे हमें चाहिए लेना देना देदो लिखो लिख लो का की के को है हैं वाला वाली भैया जी"
            ).split(' ').map(::composed).toSet()
    }
}
