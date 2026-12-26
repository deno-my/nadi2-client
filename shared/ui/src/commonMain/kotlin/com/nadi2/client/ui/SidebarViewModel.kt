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
 *
 * While a bot's computer is open ([besideComputer]) the list makes room for it. What the person
 * then chooses counts until that computer closes, and is not kept.
 */
class SidebarViewModel(private val preferences: LocalPreferences) : ViewModel() {
    private var kept = preferences.boolean(KEY_EXPANDED) ?: true
    private var computer: String? = null
    private var fitsBesideComputer = true

    /** What the person chose since the open computer opened. */
    private var chosenBesideComputer: Boolean? = null

    private val mutableState = MutableStateFlow(SidebarUiState(expanded = kept))

    val state: StateFlow<SidebarUiState> = mutableState.asStateFlow()

    fun toggle() = setExpanded(!mutableState.value.expanded)

    fun setExpanded(expanded: Boolean) {
        if (computer != null) {
            chosenBesideComputer = expanded
        } else {
            if (kept == expanded) return
            kept = expanded
            preferences.setBoolean(KEY_EXPANDED, expanded)
        }
        settle()
    }

    /** The computer of [botId] is open, and the list [fits] beside it and the chat. Null once none is, which brings back the kept choice. */
    fun besideComputer(botId: String?, fits: Boolean) {
        if (botId != computer) chosenBesideComputer = null
        computer = botId
        fitsBesideComputer = fits
        settle()
    }

    private fun settle() {
        val expanded = if (computer == null) kept else chosenBesideComputer ?: (kept && fitsBesideComputer)
        mutableState.update { it.copy(expanded = expanded) }
    }

    companion object {
        /** Unchanged from the first sidebar, so a choice saved then still applies. */
        const val KEY_EXPANDED: String = "sidebar.listOpen"
    }
}
