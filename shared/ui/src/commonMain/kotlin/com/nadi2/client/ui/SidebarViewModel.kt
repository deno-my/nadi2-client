package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.prefs.LocalPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The wide layout's one sidebar. Expanded, it is the whole chat list with Settings and the
 * account at the bottom; collapsed, the same sidebar narrows to icons only.
 */
@Immutable
data class SidebarUiState(val expanded: Boolean = true)

/**
 * Holds whether the wide layout's sidebar is expanded, and keeps the choice in [preferences] so the
 * app opens the same way next time. The phone layout does not use it.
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

/** What the collapsed sidebar shows: the pinned chats, then (after a divider) every other chat. */
@Immutable
data class SidebarIcons(val pinned: List<ChatRow>, val others: List<ChatRow>)

/**
 * The collapsed sidebar's chats in the expanded list's order: the pinned chats of every space,
 * then each space's other chats, bots and groups mixed as the list mixes them.
 */
fun sidebarIcons(list: ChatList): SidebarIcons {
    val groups = chatGroups(list)
    return SidebarIcons(
        pinned = groups.filter { it.pinned }.flatMap { it.rows },
        others = groups.filterNot { it.pinned }.flatMap { it.rows },
    )
}
