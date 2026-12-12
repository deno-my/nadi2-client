package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.data.prefs.LocalPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The wide layout's second sidebar, beside the icon bar: the chat list or the Settings sections.
 * Expanded it shows; collapsed it is gone, and the icon bar stays.
 */
@Immutable
data class SidebarUiState(val expanded: Boolean = true)

/**
 * Holds whether the wide layout's second sidebar is expanded, and keeps the choice in
 * [preferences] so the app opens the same way next time. The phone layout does not use it.
 */
class SidebarViewModel(private val preferences: LocalPreferences) : ViewModel() {
    private val mutableState = MutableStateFlow(SidebarUiState(expanded = preferences.boolean(KEY_EXPANDED) ?: true))

    val state: StateFlow<SidebarUiState> = mutableState.asStateFlow()

    fun toggle() = setExpanded(!mutableState.value.expanded)

    fun setExpanded(expanded: Boolean) {
        if (mutableState.value.expanded == expanded) return
        mutableState.update { it.copy(expanded = expanded) }
        preferences.setBoolean(KEY_EXPANDED, expanded)
    }

    companion object {
        /** Unchanged from the first sidebar, so a choice saved then still applies. */
        const val KEY_EXPANDED: String = "sidebar.listOpen"
    }
}
