package com.balaji.provision.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class RecentSearchStoreTest {

    private class MemoryStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) =
            transform(state.value).also { state.value = it }
    }

    private class BrokenStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("disk") }
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("disk")
    }

    @Test
    fun `the newest search comes first and appears once`() = runBlocking {
        val store = RecentSearchStore(MemoryStore())
        listOf("chini", "atta 5 kg", "Chini").forEach { store.add(it) }
        assertEquals(listOf("Chini", "atta 5 kg"), store.searches.first())
    }

    @Test
    fun `only the last few searches are kept`() = runBlocking {
        val store = RecentSearchStore(MemoryStore())
        (1..10).forEach { store.add("item $it") }
        assertEquals((10 downTo 5).map { "item $it" }, store.searches.first())
    }

    @Test
    fun `spaces are tidied and a single letter is not kept`() = runBlocking {
        val store = RecentSearchStore(MemoryStore())
        store.add("  chawal   ka\natta ")
        store.add("c")
        store.add("   ")
        assertEquals(listOf("chawal ka atta"), store.searches.first())
    }

    @Test
    fun `clearing forgets everything`() = runBlocking {
        val store = RecentSearchStore(MemoryStore())
        store.add("चीनी")
        store.clear()
        assertEquals(emptyList<String>(), store.searches.first())
    }

    @Test
    fun `a broken disk never breaks search`() = runBlocking {
        val store = RecentSearchStore(BrokenStore())
        store.add("chini")
        store.clear()
        assertEquals(emptyList<String>(), store.searches.first())
    }
}
