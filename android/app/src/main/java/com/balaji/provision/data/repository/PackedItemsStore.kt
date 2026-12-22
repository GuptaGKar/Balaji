package com.balaji.provision.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which items of an order are already in the bag. Kept on this phone: it works without internet and
 * outlives the app being closed, but another phone does not see these ticks.
 */
interface PackedItemsStore {
    /** The ids of the ticked order items. */
    val packed: Flow<Set<String>>
    suspend fun setPacked(orderId: String, itemId: String, packed: Boolean)
    /** Forgets the ticks of every order that is no longer being packed. */
    suspend fun keepOnly(orderIds: Set<String>)
}

@Singleton
class DataStorePackedItemsStore @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : PackedItemsStore {
    private val key = stringSetPreferencesKey("staff_packed_items")

    override val packed: Flow<Set<String>> = dataStore.data
        .map { prefs -> prefs[key].orEmpty().map { it.substringAfter('/') }.toSet() }
        .catch { if (it is IOException) emit(emptySet()) else throw it }

    override suspend fun setPacked(orderId: String, itemId: String, packed: Boolean) {
        val entry = "$orderId/$itemId"
        dataStore.edit { it[key] = if (packed) it[key].orEmpty() + entry else it[key].orEmpty() - entry }
    }

    override suspend fun keepOnly(orderIds: Set<String>) {
        dataStore.edit { prefs ->
            val now = prefs[key].orEmpty()
            val kept = now.filterTo(mutableSetOf()) { it.substringBefore('/') in orderIds }
            if (kept.size != now.size) prefs[key] = kept
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class PackedItemsModule {
    @Binds
    abstract fun packedItemsStore(store: DataStorePackedItemsStore): PackedItemsStore
}
