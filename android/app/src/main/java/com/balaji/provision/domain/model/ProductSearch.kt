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

    private fun termsFor(token: String): Set<String> = buildSet {
        add(token)
        SEARCH_ALIASES[token]?.let { addAll(it) }
    }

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
