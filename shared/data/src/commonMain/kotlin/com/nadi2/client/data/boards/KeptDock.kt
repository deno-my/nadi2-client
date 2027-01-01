package com.nadi2.client.data.boards

import com.nadi2.client.api.Nadi2Json
import com.nadi2.client.data.prefs.LocalPreferences
import kotlinx.serialization.Serializable

/** How many items of a board a bot changed in one run. */
@Serializable
data class ChangedBoard(val runId: String, val boardId: String, val count: Int)

/**
 * The board a person left open beside a chat, and the last ones its bots changed. It is kept under a key of its own
 * in the device's preferences, which a build without boards beside chats never reads.
 */
@Serializable
data class KeptDock(val board: String? = null, val changed: List<ChangedBoard> = emptyList()) {
    /** Writes it under [key]; preferences cannot be removed, so nothing to keep is an empty value. */
    fun keep(preferences: LocalPreferences, key: String) = preferences.setString(key, if (this == KeptDock()) "" else Nadi2Json.encodeToString(serializer(), this))

    companion object {
        /** What is kept under [key]; nothing where that cannot be read. */
        fun of(preferences: LocalPreferences, key: String): KeptDock =
            preferences.string(key)?.takeIf { it.isNotEmpty() }?.let { runCatching { Nadi2Json.decodeFromString(serializer(), it) }.getOrNull() } ?: KeptDock()
    }
}
