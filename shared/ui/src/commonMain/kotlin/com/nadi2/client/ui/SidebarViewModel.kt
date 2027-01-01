package com.nadi2.client.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.nadi2.client.data.prefs.LocalPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * A list that can collapse in the wide layout, beside the icon bar: the chat list, or the boards.
 * Expanded it shows; collapsed it is gone, and the icon bar stays.
 */
@Immutable
data class SidebarUiState(val expanded: Boolean = true)

/**
 * Holds whether one such list is expanded, and keeps the choice in [preferences] under [key], so
 * the app opens the same way next time. Each list has its own. The phone layout does not use it.
 *
 * While a bot's computer or a page stands beside the chat, or an item beside its board ([besideChat]), the
 * list makes room for it. What the person then chooses counts until nothing stands there or another chat
 * or board opens, and is not kept.
 */
class SidebarViewModel(private val preferences: LocalPreferences, private val key: String = KEY_EXPANDED) : ViewModel() {
    private var kept = preferences.boolean(key) ?: true
    private var chat: Any? = null
    private var fits = true

    /** What the person chose while something stands beside [chat]. */
    private var chosenBesideChat: Boolean? = null

    private val mutableState = MutableStateFlow(SidebarUiState(expanded = kept))

    val state: StateFlow<SidebarUiState> = mutableState.asStateFlow()

    fun toggle() = setExpanded(!mutableState.value.expanded)

    fun setExpanded(expanded: Boolean) {
        if (chat != null) {
            chosenBesideChat = expanded
        } else {
            if (kept == expanded) return
            kept = expanded
            preferences.setBoolean(key, expanded)
        }
        settle()
    }

    /**
     * A computer or a page stands beside the chat with the key [chat], and the list [fits] beside the two.
     * One may take the other's place there. Null once nothing does, which brings back the kept choice.
     * For the boards it is the open board's key, while one of its items is open.
     */
    fun besideChat(chat: Any?, fits: Boolean) {
        if (chat != this.chat) chosenBesideChat = null
        this.chat = chat
        this.fits = fits
        settle()
    }

    private fun settle() {
        val expanded = if (chat == null) kept else chosenBesideChat ?: (kept && fits)
        mutableState.update { it.copy(expanded = expanded) }
    }

    companion object {
        /** Unchanged from the first sidebar, so a choice saved then still applies. */
        const val KEY_EXPANDED: String = "sidebar.listOpen"

        /** The same for the boards. */
        const val KEY_BOARDS_EXPANDED: String = "sidebar.boardsOpen"

        /** The same for the list of pages, the Space's own and those shared with the person. */
        const val KEY_PAGES_EXPANDED: String = "sidebar.pagesOpen"

        /** The same for the sections of a Space's settings and of the account's. */
        const val KEY_SETTINGS_EXPANDED: String = "sidebar.settingsOpen"
    }
}
