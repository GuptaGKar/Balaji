package com.balaji.provision.ui.theme

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ThemeViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val key = booleanPreferencesKey("theme_test")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `with no stored choice the app follows the system setting`() = runTest(dispatcher) {
        val viewModel = ThemeViewModel(FakePreferencesDataStore(), key)

        assertEquals(null, viewModel.storedDarkTheme.value)
        // And the rule that turns "no choice" into a colour:
        assertTrue(effectiveDarkTheme(null, systemDark = true))
        assertFalse(effectiveDarkTheme(null, systemDark = false))
    }

    @Test
    fun `a stored choice wins over the system setting`() = runTest(dispatcher) {
        assertFalse(effectiveDarkTheme(stored = false, systemDark = true))
        assertTrue(effectiveDarkTheme(stored = true, systemDark = false))
    }

    @Test
    fun `a stored preference seeds the view model`() = runTest(dispatcher) {
        val dataStore = FakePreferencesDataStore()
        dataStore.edit { preferences -> preferences[key] = true }
        val viewModel = ThemeViewModel(dataStore, key)
        advanceUntilIdle()

        assertEquals(true, viewModel.storedDarkTheme.value)
    }

    @Test
    fun `enabling dark mode updates and persists the preference`() = runTest(dispatcher) {
        val dataStore = FakePreferencesDataStore()
        val viewModel = ThemeViewModel(dataStore, key)

        viewModel.setDarkTheme(true)
        advanceUntilIdle()

        assertTrue(viewModel.storedDarkTheme.value == true)
        assertTrue(dataStore.current[key] == true)
    }

    @Test
    fun `a toggle made before the stored read lands is not overwritten`() = runTest(dispatcher) {
        // A store whose read has not produced anything yet - a slow first disk read on a cold
        // start must not clobber a choice the user has already made this session.
        val viewModel = ThemeViewModel(NeverEmittingPreferencesDataStore(), key)

        viewModel.setDarkTheme(true)
        advanceUntilIdle()

        assertTrue(viewModel.storedDarkTheme.value == true)
    }

    private class NeverEmittingPreferencesDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = kotlinx.coroutines.flow.flow {
            kotlinx.coroutines.awaitCancellation()
        }

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences
        ): Preferences = transform(emptyPreferences())
    }

    private class FakePreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        val current: Preferences get() = state.value
        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences
        ): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }
}
