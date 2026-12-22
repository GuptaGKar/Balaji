package com.balaji.provision.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The customer's last few searches. They are kept on this phone only, never sent to the store,
 * and cleared on sign-out so the next person to use the phone does not see them.
 */
@Singleton
class RecentSearchStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    val searches: Flow<List<String>> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it.recent() }

    suspend fun add(query: String) {
        edit { prefs -> prefs[KEY] = withSearch(prefs.recent(), query).joinToString("\n") }
    }

    suspend fun clear() {
        edit { prefs -> prefs.remove(KEY) }
    }

    /** A full or broken disk loses a search history, never the search itself. */
    private suspend fun edit(change: suspend (MutablePreferences) -> Unit) {
        try {
            dataStore.edit(change)
        } catch (_: IOException) {
            // Nothing to do: the list is a convenience.
        }
    }

    private fun Preferences.recent(): List<String> =
        this[KEY].orEmpty().lines().filter { it.isNotBlank() }

    private companion object {
        val KEY = stringPreferencesKey("recent_searches")
    }
}

internal const val MAX_RECENT_SEARCHES = 6

/** [query] on top of [recent], once, however it was capitalised. A single letter is not a search. */
internal fun withSearch(recent: List<String>, query: String): List<String> {
    val clean = query.trim().replace(Regex("\\s+"), " ").take(60)
    if (clean.length < 2) return recent
    return (listOf(clean) + recent.filterNot { it.equals(clean, ignoreCase = true) })
        .take(MAX_RECENT_SEARCHES)
}
