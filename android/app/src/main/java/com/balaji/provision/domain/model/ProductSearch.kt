package com.balaji.provision.domain.model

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
object ProductSearch {

    /** The minimum token score that counts as a real name match. */
    const val NAME_MATCH_SCORE = 60

    /** Category and pack-label matches, kept below a name match. */
    const val CATEGORY_MATCH_SCORE = 40

    /**
     * Finds products for [query], ordered best-first. A blank query returns [products]
     * unchanged, in catalogue order.
     */
    fun search(
        products: List<Product>,
        categories: List<Category>,
        query: String
    ): List<Product> {
        val tokens = tokens(query)
        if (tokens.isEmpty()) return products

        val phrase = normalize(query)
        val scored = products.mapNotNull { product ->
            val scores = tokens.map { token -> tokenScore(product, categories, token) }
            if (scores.any { it <= 0 }) return@mapNotNull null
            var total = scores.sum()
            if (phrase.isNotEmpty() && normalize(product.name).contains(phrase)) total += 25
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
        itemText: String
    ): Product? = search(products, categories, itemText).firstOrNull()

    /** Splits a query the way a customer thinks of words: spaces and punctuation. */
    fun tokens(query: String): List<String> =
        query.trim()
            .lowercase()
            .split(Regex("[^\\p{L}\\p{N}.]+"))
            .map { it.trim('.') }
            .filter { it.isNotEmpty() }
            .distinct()

    private fun tokenScore(product: Product, categories: List<Category>, token: String): Int {
        val terms = termsFor(token)
        val name = product.name.lowercase()
        val compactName = compact(name)
        val words = name.split(' ', '-', '|', '(', ')', ',', '/', '.')

        var best = 0
        for (term in terms) {
            val compactTerm = compact(term)
            val score = when {
                name == term -> 120
                name.startsWith(term) -> 100
                words.any { it.startsWith(term) } -> 80
                term.length >= 2 && name.contains(term) -> NAME_MATCH_SCORE
                compactTerm.length >= 3 && compactName.contains(compactTerm) -> 55
                // Typo tolerance: "Colget" -> Colgate, "exel" -> Excel, "Aashirvad" ->
                // Aashirvaad. One edit for short words, two from six characters up - "colget"
                // is two edits from "colgate" (a dropped letter plus the shifted pair), and
                // two edits on a word that long still cannot reach an unrelated word. Scored
                // just under a real substring match, so a correct spelling always outranks a
                // fuzzy one.
                term.length >= 4 && words.any { word ->
                    word.length >= 3 && boundedEditDistance(word, term, fuzzyBudget(term)) <=
                        fuzzyBudget(term)
                } -> 50
                term.length >= 2 &&
                    (product.packLabel.lowercase().contains(term) ||
                        (compactTerm.length >= 2 &&
                            compact(product.packLabel.lowercase()).contains(compactTerm)) ||
                        product.sku.lowercase().contains(term) ||
                        product.variantsMatch(term)) -> 20
                term.length >= 3 && product.description?.lowercase()?.contains(term) == true -> 10
                else -> 0
            }
            best = maxOf(best, score)
        }

        // Category matching uses the word the customer typed, not its alias expansion.
        // "dairy" should list the dairy aisle, but "milk" must not match every dairy
        // product through the alias and turn "amul milk" into "every Amul item".
        if (best == 0 && categories.any { category ->
                isInCategory(product, category.id) && categoryMatches(category, setOf(token))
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

    private fun termsFor(token: String): Set<String> = buildSet {
        add(token)
        SEARCH_ALIASES[token]?.let { addAll(it) }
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
        value.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun compact(value: String): String =
        value.filter { it.isLetterOrDigit() }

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
