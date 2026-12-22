package com.balaji.provision.ui.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.balaji.provision.data.repository.RecentSearchStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RecentSearchesViewModel @Inject constructor(
    private val store: RecentSearchStore
) : ViewModel() {

    val searches: StateFlow<List<String>> =
        store.searches.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Call when a search led somewhere, not on every letter: "ch" is not a search. */
    fun remember(query: String) {
        viewModelScope.launch { store.add(query) }
    }

    fun clear() {
        viewModelScope.launch { store.clear() }
    }
}
