package com.balaji.provision.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.balaji.provision.domain.model.ShoppingListLine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ShoppingListModule {

    @Provides
    @Singleton
    fun provideShoppingListRepository(
        dataStore: DataStore<Preferences>,
        @Named("shoppingListKey") key: Preferences.Key<String>
    ): ShoppingListRepository = ShoppingListRepositoryImpl(dataStore, key)
}

/**
 * The customer's own shopping-list notepad.
 *
 * It is device-local, like the cart cache: the list is a note the customer wrote
 * for themselves, not an order and not something the store needs to see. Only
 * the ids and quantities of the lines they choose are sent to the server, through
 * the same cart quote every other add uses.
 */
interface ShoppingListRepository {
    val lines: StateFlow<List<ShoppingListLine>>
    suspend fun save(lines: List<ShoppingListLine>)
}

@Singleton
class ShoppingListRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @Named("shoppingListKey") private val key: Preferences.Key<String>
) : ShoppingListRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(ShoppingListLine.serializer())
    private val persistMutex = Mutex()

    private val _lines = MutableStateFlow<List<ShoppingListLine>>(emptyList())
    override val lines: StateFlow<List<ShoppingListLine>> = _lines.asStateFlow()

    @Volatile private var hasLocalEdits = false

    init {
        scope.launch { restore() }
    }

    private suspend fun restore() {
        val restored = try {
            dataStore.data.first()[key]?.let { raw ->
                json.decodeFromString(serializer, raw)
            }.orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        if (!hasLocalEdits) {
            _lines.value = restored.filterNot { it.id.isBlank() }
        }
    }

    override suspend fun save(lines: List<ShoppingListLine>) {
        hasLocalEdits = true
        val cleaned = lines.filterNot { it.id.isBlank() }
        _lines.value = cleaned
        try {
            persistMutex.withLock {
                dataStore.edit { prefs ->
                    if (cleaned.isEmpty()) {
                        prefs.remove(key)
                    } else {
                        prefs[key] = json.encodeToString(serializer, cleaned)
                    }
                }
            }
        } catch (_: Exception) {
            // A cache write failure must never lose the list the customer is looking at.
        }
    }
}
