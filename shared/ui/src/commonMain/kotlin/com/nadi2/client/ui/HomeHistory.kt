package com.nadi2.client.ui

import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.spaces.SpaceSettingsPage

/** One place shown on a computer: the page, with its chat or its section of the settings. */
internal data class HomePlace(val destination: Destination, val chat: Pair<ChatRow.Kind, String>? = null, val settings: SettingsPage? = null, val spaceSettings: SpaceSettingsPage? = null)

/** The places shown, for Back and Forward. Going somewhere new from the middle drops what was ahead, as in a browser. */
internal class HomeHistory {
    private val places = mutableListOf<HomePlace>()
    private var at = -1

    fun show(place: HomePlace) {
        if (places.getOrNull(at) == place) return
        while (places.size > at + 1) places.removeLast()
        places += place
        if (places.size > KEPT) places.removeFirst()
        at = places.lastIndex
    }

    /** The nearest place [step] leads to that [exists], such as a chat that was not deleted since. Null stays here. */
    fun go(step: Int, exists: (HomePlace) -> Boolean): HomePlace? {
        val here = places.getOrNull(at)
        var next = at + step
        while (next in places.indices) {
            val place = places[next]
            if (place != here && exists(place)) {
                at = next
                return place
            }
            next += step
        }
        return null
    }

    private companion object {
        const val KEPT = 50
    }
}
