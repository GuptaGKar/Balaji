package com.balaji.provision.ui.theme

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named

@HiltViewModel
class ThemeViewModel @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @Named("darkThemeKey") private val darkThemeKey: Preferences.Key<Boolean>
) : ViewModel() {

    // null = the customer has never chosen: the app follows the Android system setting (the
    // required default). A stored value means the customer chose on Profile and only the switch
    // changes it from then on. The UI reads this flow and it starts at null until the stored
    // value lands; setDarkTheme() updates it in the same frame the switch is tapped, because
    // the two-stage ink reveal needs the content behind the overlay to already be the new
    // theme. DataStore stays the source of truth across restarts; the init read only seeds,
    // and never overwrites a choice the user made this session.
    private val _storedDarkTheme = MutableStateFlow<Boolean?>(null)
    val storedDarkTheme: StateFlow<Boolean?> = _storedDarkTheme.asStateFlow()

    private var userChangedThisSession = false

    init {
        viewModelScope.launch {
            val stored = dataStore.data
                .catch { error ->
                    if (error is IOException) emit(emptyPreferences()) else throw error
                }
                .map { preferences -> preferences[darkThemeKey] }
                .first()
            if (!userChangedThisSession) _storedDarkTheme.value = stored
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        userChangedThisSession = true
        _storedDarkTheme.value = enabled
        viewModelScope.launch {
            dataStore.edit { preferences -> preferences[darkThemeKey] = enabled }
        }
    }
}

/**
 * The theme actually painted: the stored choice when the customer has made one, otherwise the
 * system setting. Pure, so the rule is pinned by a unit test rather than living only inside
 * MainActivity's composition.
 */
fun effectiveDarkTheme(stored: Boolean?, systemDark: Boolean): Boolean = stored ?: systemDark
