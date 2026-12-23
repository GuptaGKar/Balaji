package com.balaji.provision.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.concurrent.ConcurrentHashMap

/**
 * Languages the customer app can display its own interface in.
 *
 * Only the app's chrome is translated. Store-entered content - product names,
 * descriptions, category names, addresses and manager-composed section titles -
 * is shown exactly as the store wrote it, because translating a catalogue behind
 * the manager's back would make the shelf disagree with the shelf label.
 */
enum class AppLanguage(val tag: String, val nativeLabel: String) {
    ENGLISH("en", "English"),
    HINDI("hi", "हिंदी");

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag == tag } ?: ENGLISH
    }
}

/**
 * Resolves English UI copy to the selected language.
 *
 * The English text is the key, which keeps call sites readable and means a
 * missing translation degrades to English instead of a blank label. [HindiStrings]
 * is checked by [com.balaji.provision.ui.i18n.AppStringsTest] so an entry cannot
 * silently lose its translation.
 */
@Immutable
class AppStrings(
    val language: AppLanguage,
    private val hindi: Map<String, String> = AllHindiStrings,
    private val dynamicHindi: List<Pair<Regex, String>> = AllHindiDynamicStrings
) {
    /**
     * Labels already looked up. Without it every price and product name on a screen ran through
     * some hundred patterns each time it was drawn again. Emptied when it grows past any screen.
     */
    private val seen = ConcurrentHashMap<String, String>()

    fun text(english: String): String {
        if (language != AppLanguage.HINDI) return english
        hindi[english]?.let { return it }
        seen[english]?.let { return it }
        if (seen.size >= SEEN_MAX) seen.clear()
        return translated(english).also { seen[english] = it }
    }

    private fun translated(english: String): String {
        // Composed labels ("Your Cart (3)") keep the store's own words for names and
        // amounts; only the sentence around them is translated.
        return dynamicHindi.firstOrNull { (pattern, _) -> pattern.matches(english) }
            ?.let { (pattern, replacement) -> pattern.replace(english, replacement) }
            ?: english
    }

    /** Translates a template such as "Add %s more for free delivery". */
    fun format(template: String, vararg args: Any): String {
        val translated = text(template)
        return if (args.isEmpty()) translated else String.format(translated, *args)
    }

    private companion object {
        const val SEEN_MAX = 3_000
    }
}

val LocalAppStrings = staticCompositionLocalOf { AppStrings(AppLanguage.ENGLISH) }

/** Translates one string in a composable, for labels that are not rendered by [LocalizedText]. */
@Composable
fun tr(text: String): String = LocalAppStrings.current.text(text)

// The customer app's words win where both apps use the same English.
private val AllHindiStrings: Map<String, String> = StaffHindiStrings + HindiStrings
private val AllHindiDynamicStrings: List<Pair<Regex, String>> = HindiDynamicStrings + StaffHindiDynamicStrings
