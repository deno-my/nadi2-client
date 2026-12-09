package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.data.prefs.LocalPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The wide layout's sidebar. With the chat list open, the rail holds only Chats, Settings and
 * the account; with it collapsed, the chat takes the list's place and the rail shows the bots
 * and New bot instead.
 */
@Immutable
data class SidebarUiState(val listOpen: Boolean = true) {
    /** The rail lists the bots only while the chat list (which already lists them) is hidden. */
    val railShowsBots: Boolean get() = !listOpen
}

/**
 * Holds whether the wide layout's chat list is open, and keeps the choice in [preferences] so the
 * app opens the same way next time. The phone layout does not use it.
 */
class SidebarViewModel(private val preferences: LocalPreferences) : ViewModel() {
    private val mutableState = MutableStateFlow(SidebarUiState(listOpen = preferences.boolean(KEY_LIST_OPEN) ?: true))

    val state: StateFlow<SidebarUiState> = mutableState.asStateFlow()

    fun toggleList() = setListOpen(!mutableState.value.listOpen)

    fun setListOpen(open: Boolean) {
        if (mutableState.value.listOpen == open) return
        mutableState.update { it.copy(listOpen = open) }
        preferences.setBoolean(KEY_LIST_OPEN, open)
    }

    companion object {
        const val KEY_LIST_OPEN: String = "sidebar.listOpen"
    }
}
