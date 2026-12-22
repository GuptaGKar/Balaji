package com.balaji.provision.domain.model

private val CONSONANTS = mapOf(
    'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n",
    'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
    'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
    'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
    'प' to "p", 'फ' to "f", 'ब' to "b", 'भ' to "bh", 'म' to "m",
    'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v",
    'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h", 'ळ' to "l"
)
private val VOWELS = mapOf(
    'अ' to "a", 'आ' to "a", 'इ' to "i", 'ई' to "i", 'उ' to "u", 'ऊ' to "u", 'ऋ' to "ri",
    'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "e"
)
private val VOWEL_SIGNS = mapOf(
    'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u", 'ृ' to "ri",
    'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "e"
)
private const val HALANT = '्'
private const val NUKTA = '़'

/**
 * A Hindi word in English letters, roughly as it is said: "ब्रेड" becomes "bred" and "मैगी" "maigi".
 * Speech in Hindi writes brand names this way, and the catalogue is in English. It only has to
 * come near the English spelling, because the search allows for a wrong letter or two. Null for a
 * word that is not in Hindi letters.
 */
internal fun hindiInLatin(word: String): String? {
    if (word.none { it in CONSONANTS || it in VOWELS }) return null
    val letters = word.filter { it != NUKTA }
    return buildString {
        letters.forEachIndexed { index, letter ->
            val next = letters.getOrNull(index + 1)
            when (letter) {
                in CONSONANTS -> {
                    append(CONSONANTS.getValue(letter))
                    // An unwritten "a" follows a consonant, except at the end of a word.
                    if (next != null && next != HALANT && next !in VOWEL_SIGNS) append('a')
                }
                in VOWELS -> append(VOWELS.getValue(letter))
                in VOWEL_SIGNS -> append(VOWEL_SIGNS.getValue(letter))
                'ं', 'ँ' -> append('n')
                HALANT -> Unit
                else -> append(letter)
            }
        }
    }.takeIf { it.isNotEmpty() }
}
