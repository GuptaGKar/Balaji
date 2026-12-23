package com.balaji.provision.domain.model

import java.text.Normalizer

/**
 * Catalogue search shared by the search field, the shopping list and the "request an item"
 * copy.
 *
 * The query is split into words and **every word must match something** on the product
 * (name, pack label, SKU, description or one of its categories). That makes "amul milk"
 * find "Amul Milk 500 ml" regardless of the order the customer typed, while "amul atta"
 * finds nothing instead of returning every Amul product and every atta.
 *
 * Matching is done on the catalogue already loaded in the app, so it is instant and works
 * while the network is offline. It never changes a price or a stock decision; those stay
 * server-side.
 */
/**
 * Other names for products, managed in the admin site.
 *
 * [groups] are words that mean the same thing for every product ("sugar", "chini", "चीनी");
 * [byProduct] holds extra names for one product. Search only: never a price or stock decision.
 */
data class SearchWords(
    val groups: List<List<String>> = emptyList(),
    val byProduct: Map<String, List<String>> = emptyMap()
) {
    /** Each listed name, split into words without fillers, with the names it can stand for. */
    internal val phrases: Map<List<String>, List<List<String>>> by lazy {
        val found = HashMap<List<String>, MutableList<List<String>>>()
        groups.forEach { group ->
            val names = group.map(ProductSearch::meaningfulTokens).filter { it.isNotEmpty() }.distinct()
            names.forEach { name -> found.getOrPut(name) { mutableListOf() } += names - setOf(name) }
        }
        found
    }

    internal val longestPhrase: Int by lazy { phrases.keys.maxOfOrNull { it.size } ?: 0 }

    companion object {
        val None = SearchWords()
    }
}

object ProductSearch {

    private const val NEAR_SPELLING_SCORE = 50

    /** The minimum token score that counts as a real name match. */
    const val NAME_MATCH_SCORE = 60

    /** A name that starts a word of the product name. Other names must reach this to count. */
    private const val WORD_START_SCORE = 80

    /**
     * The most one of a product's other names can score: under a whole word of a real name, so
     * "chips" leads with Uncle Chips and not with Kurkure, which is only also called that.
     */
    private const val OTHER_NAME_LIMIT = 88

    /** Category and pack-label matches, kept below a name match. */
    const val CATEGORY_MATCH_SCORE = 40

    /**
     * Finds products for [query], ordered best-first. A blank query returns [products]
     * unchanged, in catalogue order.
     */
    fun search(
        products: List<Product>,
        categories: List<Category>,
        query: String,
        words: SearchWords = SearchWords.None
    ): List<Product> {
        val tokens = meaningfulTokens(query)
        if (tokens.isEmpty()) return products

        val phrase = normalize(query)
        val entries = entriesOf(products, words)
        val segments = segments(tokens, words, entries)
        val scored = entries.mapNotNull { entry ->
            val product = entry.product
            val scores = segments.map { segment -> segmentScore(entry, categories, segment) }
            if (scores.any { it <= 0 }) return@mapNotNull null
            var total = scores.sum()
            // The query as typed, on word boundaries: "haldi" is not a phrase inside "Haldiram".
            if (phrase.isNotEmpty() && " ${entry.plainName} ".contains(" $phrase ")) total += 25
            product to total
        }
        if (scored.isEmpty()) return emptyList()

        val best = scored.maxOf { it.second }
        // When real name matches exist, drop description-only hits the way the single-word
        // search already did: "milk" must not lead with a chocolate bar whose blurb says
        // "milky caramel".
        return scored
            .filter { best < NAME_MATCH_SCORE || it.second >= CATEGORY_MATCH_SCORE }
            .sortedByDescending { it.second } // stable: catalogue order within a tie
            .map { it.first }
    }

    /**
     * Finds the single best product for one shopping-list line, or null when nothing
     * matches. Ties keep catalogue order, so the result is predictable.
     */
    fun bestMatch(
        products: List<Product>,
        categories: List<Category>,
        itemText: String,
        words: SearchWords = SearchWords.None
    ): Product? = search(products, categories, itemText, words).firstOrNull()

    /**
     * A test for "do these words name something the store sells?". Speech has no commas, so this
     * is what shows where one item ends and the next begins. Only names count, the store's other
     * names and near spellings included; a description, pack size or category does not.
     */
    fun nameTest(products: List<Product>, words: SearchWords = SearchWords.None): (String) -> Boolean {
        val entries = entriesOf(products, words)
        return test@{ query ->
            val tokens = meaningfulTokens(query)
            // One or two letters start or sit inside far too many names to say anything.
            if (tokens.isEmpty() || tokens.any { it.length < 3 && it.none(Char::isDigit) }) return@test false
            // "5" names 5 Star, but must not stand for the 500 in a pack size.
            val numbers = tokens.filter { it.all(Char::isDigit) }
            val segments = segments(tokens, words, entries)
            entries.any { entry ->
                entry.words.containsAll(numbers) && segments.all { segmentScore(entry, emptyList(), it) >= NEAR_SPELLING_SCORE * it.tokens.size }
            }
        }
    }

    /** Splits a query the way a customer thinks of words: spaces and punctuation. */
    fun tokens(query: String): List<String> =
        // NFC: the same Hindi letter can be typed as one character or as two. Combining marks
        // are part of a word; without \p{M} "चीनी" was cut into single consonants.
        Normalizer.normalize(query.trim().lowercase(), Normalizer.Form.NFC)
            .split(NOT_A_WORD_OR_DOT)
            .map { it.trim('.') }
            .filter { it.isNotEmpty() }
            .distinct()

    /** [tokens] without "ka", "ki", "ke": they join words and say nothing about the product. */
    internal fun meaningfulTokens(query: String): List<String> {
        val all = tokens(query)
        return all.filterNot { it in FILLERS }.ifEmpty { all }
    }

    private val NOT_A_WORD_OR_DOT = Regex("[^\\p{L}\\p{M}\\p{N}.]+")
    private val NOT_A_WORD = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    private val FILLERS = setOf("ka", "ki", "ke", "का", "की", "के")

    private class Prepared(val products: List<Product>, val words: SearchWords, val entries: List<Entry>)

    @Volatile
    private var prepared: Prepared? = null

    /** The last catalogue's entries, kept for as long as the same list is searched. */
    private fun entriesOf(products: List<Product>, words: SearchWords): List<Entry> {
        prepared?.let { if (it.products === products && it.words === words) return it.entries }
        return products.map { Entry(it, words.byProduct[it.id].orEmpty()) }
            .also { prepared = Prepared(products, words, it) }
    }

    /** A product with its name already cut up, so one search does that work once per product. */
    private class Entry(val product: Product, otherNames: List<String>) {
        val name: String = composed(product.name)
        val words: List<String> = nameWords(name)
        val compactName: String = compact(name)
        val plainName: String by lazy { normalize(product.name) }
        private val ownName = Name(name)
        private val otherNames: List<Name> = otherNames.map { Name(composed(it)) }

        fun isNamed(start: String): Boolean =
            words.any { it.startsWith(start) } ||
                otherNames.any { n -> n.words.any { it.startsWith(start) } }

        /** How well [word] fits this product's name, or any of its other names. */
        fun nameScore(word: String): Int = maxOf(
            nameScore(ownName, word),
            minOf(otherNames.maxOfOrNull { nameScore(it, word) } ?: 0, OTHER_NAME_LIMIT)
        )
        // As shown and as the store typed it, so "100 g" and "100gm" both find the pack.
        val packLabel: String =
            listOfNotNull(product.packLabel, product.variantLabel, product.packSizeLabel)
                .distinct()
                .joinToString(" | ")
                .lowercase()
        val compactPack: String = compact(packLabel)
        val sku: String = product.sku.lowercase()
        val description: String = product.description?.lowercase().orEmpty()
    }

    private class Name(val text: String) {
        val words: List<String> = nameWords(text)
    }

    /** One typed word: what else it can match, and whether a near spelling may count. */
    private class Token(
        val text: String,
        val terms: Set<String>,
        val allowsTypos: Boolean,
        val others: List<List<String>>
    )

    /** A run of typed words, and the other names the whole run can stand for. */
    private class Segment(val tokens: List<Token>, val others: List<List<String>>)

    /**
     * Cuts the query at the longest names the store knows, so "chawal ka atta 1kg" becomes
     * "rice flour" + "1kg" and not "rice" + "flour" + "1kg".
     *
     * A near spelling is tried only for a word nobody recognises: not in the store's list and
     * not in any product's name. So "colget" still finds Colgate, while "soup" no longer
     * brings up every soap.
     */
    private fun segments(
        tokens: List<String>,
        words: SearchWords,
        entries: List<Entry>
    ): List<Segment> {
        val prepared = tokens.map { token ->
            val listed = words.phrases[listOf(token)]
            val recognised = listed != null ||
                entries.any { it.isNamed(token) }
            Token(
                text = token,
                // "रस्क" has no other name in the store's list; written "rask" it is near "rusk".
                terms = termsFor(token, words) +
                    if (recognised) emptySet() else setOfNotNull(hindiInLatin(token)),
                allowsTypos = !recognised,
                others = listed ?: if (recognised) emptyList() else misspelt(token, words)
            )
        }
        val result = mutableListOf<Segment>()
        var start = 0
        while (start < tokens.size) {
            val longest = minOf(words.longestPhrase, tokens.size - start)
            val length = (longest downTo 2).firstOrNull { size ->
                tokens.subList(start, start + size) in words.phrases
            } ?: 1
            val run = tokens.subList(start, start + length)
            result += Segment(
                tokens = prepared.subList(start, start + length),
                others = if (length > 1) words.phrases[run].orEmpty() else emptyList()
            )
            start += length
        }
        return result
    }

    /** The listed names a misspelt word was probably meant to be. */
    private fun misspelt(token: String, words: SearchWords): List<List<String>> {
        if (token.length < 4 || token.any(Char::isDigit)) return emptyList()
        val budget = fuzzyBudget(token)
        return words.phrases.entries
            .filter { (name, _) ->
                name.size == 1 && name[0].length >= 4 &&
                    boundedEditDistance(name[0], token, budget) <= budget
            }
            .flatMap { (name, others) -> listOf(name) + others }
            .distinct()
    }

    /**
     * The typed words as they are, or any other name for them, whichever fits better. Another
     * name counts only where it starts a word of the product's name, so "til" (sesame) does not
     * bring up "Vanilla", and it scores just under the typed word so exact names lead.
     */
    private fun segmentScore(entry: Entry, categories: List<Category>, segment: Segment): Int {
        val typed = segment.tokens.map { token ->
            maxOf(tokenScore(entry, categories, token), otherNameScore(entry, token.others))
        }
        val typedTotal = if (typed.any { it <= 0 }) 0 else typed.sum()
        return maxOf(typedTotal, otherNameScore(entry, segment.others) * segment.tokens.size)
    }

    private fun otherNameScore(entry: Entry, others: List<List<String>>): Int =
        others.maxOfOrNull { other ->
            val weakest = other.minOf { word -> entry.nameScore(word) }
            if (weakest >= WORD_START_SCORE) weakest - 5 else 0
        } ?: 0

    /**
     * How well a word fits a name. A whole word beats the start of a longer one, so "haldi"
     * leads with turmeric rather than Haldiram and "dal" with lentils rather than Dalda.
     */
    private fun nameScore(name: Name, word: String): Int = when {
        name.text == word -> 120
        name.words.firstOrNull() == word -> 100
        word in name.words -> 90
        name.text.startsWith(word) -> 84
        name.words.any { it.startsWith(word) } -> WORD_START_SCORE
        else -> 0
    }

    /** One spelling for letters that can be typed in two ways. */
    private fun composed(value: String): String =
        Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFC)

    private fun nameWords(name: String): List<String> =
        name.split(' ', '-', '|', '(', ')', ',', '/', '.').filter { it.isNotEmpty() }

    private fun tokenScore(entry: Entry, categories: List<Category>, token: Token): Int {
        var best = 0
        for (term in token.terms) {
            val compactTerm = compact(term)
            val named = entry.nameScore(term)
            val score = when {
                named > 0 -> named
                term.length >= 2 && entry.name.contains(term) -> NAME_MATCH_SCORE
                compactTerm.length >= 3 && entry.compactName.contains(compactTerm) -> 55
                // Typo tolerance: "Colget" -> Colgate, "exel" -> Excel, "Aashirvad" ->
                // Aashirvaad. One edit for short words, two from six characters up. Scored just
                // under a real substring match, so a correct spelling always outranks it.
                token.allowsTypos && term.length >= 4 && entry.words.any { word ->
                    word.length >= 3 && boundedEditDistance(word, term, fuzzyBudget(term)) <=
                        fuzzyBudget(term)
                } -> NEAR_SPELLING_SCORE
                term.length >= 2 &&
                    (entry.packLabel.contains(term) ||
                        (compactTerm.length >= 2 && entry.compactPack.contains(compactTerm)) ||
                        entry.sku.contains(term)) -> 20
                term.length >= 3 && entry.description.contains(term) -> 10
                else -> 0
            }
            best = maxOf(best, score)
        }

        // Category matching uses the word the customer typed, not its alias expansion.
        // "dairy" should list the dairy aisle, but "milk" must not match every dairy
        // product through the alias and turn "amul milk" into "every Amul item".
        if (best == 0 && categories.any { category ->
                isInCategory(entry.product, category.id) &&
                    categoryMatches(category, setOf(token.text))
            }
        ) {
            best = CATEGORY_MATCH_SCORE
        }
        return best
    }

    /**
     * How many edits a typed word may be away from a catalogue word and still count as the
     * same word: one for 4-5 characters, two from six up. See the fuzzy branch in
     * [tokenScore] for why six is the step.
     */
    private fun fuzzyBudget(term: String): Int = if (term.length >= 6) 2 else 1

    /**
     * Levenshtein distance with an early exit: returns as soon as the running row minimum
     * exceeds [maxDistance], so a word that is nothing alike costs O(1) rather than the full
     * matrix. Used only for typo tolerance on short customer queries over an in-memory
     * catalogue - no network, no index, and never on a money or stock decision.
     */
    private fun boundedEditDistance(a: String, b: String, maxDistance: Int): Int {
        if (a == b) return 0
        if (kotlin.math.abs(a.length - b.length) > maxDistance) return maxDistance + 1
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            var rowMin = curr[0]
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                // delete a[i] (prev[j+1] + 1), insert b[j] (curr[j] + 1), or match/substitute
                // (prev[j] + cost) - the standard three-way recurrence.
                curr[j + 1] = minOf(prev[j + 1] + 1, curr[j] + 1, prev[j] + cost)
                if (curr[j + 1] < rowMin) rowMin = curr[j + 1]
            }
            if (rowMin > maxDistance) return maxDistance + 1
            val swap = prev
            prev = curr
            curr = swap
        }
        return prev[b.length]
    }

    private fun termsFor(token: String, words: SearchWords): Set<String> = buildSet {
        add(token)
        // The built-in list is a fallback for a store without its own. It widens "milk" to
        // "dairy", which also means Mother Dairy biscuits; the store's list is exact.
        if (words.groups.isEmpty()) SEARCH_ALIASES[token]?.let { addAll(it) }
        addAll(unitEquivalents(token))
    }

    /**
     * Unit spellings of the same amount, so "1 kg", "1kg" and "1000 g" all find the same
     * pack. Only exact number+unit tokens are converted ("1kg" -> "1000g", "500ml" ->
     * "0.5l"); a bare number or word is returned unchanged, and the equivalents are matched
     * by the same scoring path as any other term, so a real name match still outranks a
     * unit-only match. Search-only: this never converts a price, a quantity or any server
     * value.
     */
    private fun unitEquivalents(token: String): Set<String> {
        val match = UNIT_TOKEN.matchEntire(token) ?: return emptySet()
        val amount = match.groupValues[1].toDoubleOrNull() ?: return emptySet()
        val unit = match.groupValues[2]
        val (baseUnit, perBase) = when (unit) {
            "kg" -> "g" to 1000.0
            "g" -> "kg" to 0.001
            "ml" -> "l" to 0.001
            "l" -> "ml" to 1000.0
            else -> return emptySet()
        }
        val converted = amount * perBase
        // Trim floating noise and drop the trailing ".0": 1000 g must read as "1 kg", never
        // as "1.0 kg" - a decimal point the catalogue's pack labels do not contain.
        val rounded = Math.round(converted * 1000.0) / 1000.0
        val rendered = if (rounded % 1.0 == 0.0) {
            rounded.toLong().toString()
        } else {
            rounded.toString()
        }
        return setOf(rendered + baseUnit, rendered + " " + baseUnit)
    }

    private val UNIT_TOKEN = Regex("^(\\d+(?:\\.\\d+)?)(kg|g|ml|l)$")

    private fun categoryMatches(category: Category, terms: Set<String>): Boolean {
        val name = category.name.lowercase()
        val slug = category.slug.lowercase()
        return terms.any { term ->
            term.length >= 2 && (name.contains(term) || slug.contains(term))
        }
    }

    private fun normalize(value: String): String =
        composed(value).replace(NOT_A_WORD, " ").trim()

    private fun compact(value: String): String =
        // Vowel signs are marks, not letters; dropping them would make चना and चीनी look alike.
        value.filter { it.isLetterOrDigit() || Character.getType(it).toByte() in VOWEL_SIGNS }

    private val VOWEL_SIGNS =
        setOf(Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK)

    /**
     * Everyday words customers type that are not in product names. Values are matched
     * against product names and category names, so keep them to words that appear there.
     * Extend it from real "no items found" searches and product requests.
     */
    val SEARCH_ALIASES: Map<String, Set<String>> = mapOf(
        "milk" to setOf("dairy"), "doodh" to setOf("milk", "dairy"),
        "dahi" to setOf("curd", "dairy"), "curd" to setOf("dahi", "dairy"),
        "paneer" to setOf("dairy"), "butter" to setOf("dairy"), "cheese" to setOf("dairy"),
        "lassi" to setOf("dairy"),
        "atta" to setOf("flour"), "aata" to setOf("atta", "flour"),
        "maida" to setOf("flour"), "suji" to setOf("flour"), "besan" to setOf("flour"),
        "dal" to setOf("pulses"), "daal" to setOf("dal", "pulses"),
        "chana" to setOf("pulses"), "rajma" to setOf("pulses"),
        "tel" to setOf("oil"), "oil" to setOf("ghee"),
        "masala" to setOf("spices"), "mirch" to setOf("spices", "chilli"),
        "haldi" to setOf("spices", "turmeric"),
        "chai" to setOf("tea", "drinks"), "juice" to setOf("drinks"),
        "cola" to setOf("drinks"), "coffee" to setOf("drinks"),
        "chips" to setOf("snacks"), "namkeen" to setOf("snacks"),
        "bhujia" to setOf("namkeen", "snacks"),
        "achar" to setOf("pickle"), "pickle" to setOf("achar"),
        "sabun" to setOf("soap", "personal care"), "soap" to setOf("personal care"),
        "shampoo" to setOf("personal care"), "toothpaste" to setOf("personal care"),
        "surf" to setOf("detergent", "household"), "detergent" to setOf("household"),
        "ketchup" to setOf("sauce", "sauces")
    )
}

/** True when [categoryId] is any of the product's categories, with the legacy fallback. */
fun isInCategory(product: Product, categoryId: String): Boolean =
    if (product.categoryIds.isEmpty()) {
        product.categoryId == categoryId
    } else {
        product.categoryIds.contains(categoryId)
    }
