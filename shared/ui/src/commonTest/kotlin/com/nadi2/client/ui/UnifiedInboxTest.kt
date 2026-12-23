package com.nadi2.client.ui

import com.nadi2.client.data.chats.ChatList
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSection
import com.nadi2.client.data.chats.ChatSpace
import com.nadi2.client.data.chats.SpaceOrganization
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class UnifiedInboxTest {
    private fun chat(id: String, space: String, hour: Int, pinned: Boolean = false, section: String? = null) = ChatRow(
        id, ChatRow.Kind.BOT, id, "", Instant.parse("2026-12-20T${hour.toString().padStart(2, '0')}:00:00Z"), color = null, memberColors = emptyList(),
        pinned = pinned, unread = false, spaceId = space, sectionId = section,
    )

    private fun space(id: String, title: String, organization: SpaceOrganization?, vararg rows: ChatRow, guests: Boolean = false) =
        ChatSpace(id, title, isCurrent = id == "a", rows.toList(), listOf(ChatSection("s", "Work")), organization = organization, hasGuests = guests)

    private val acme = SpaceOrganization("o1", "Acme")
    private val beta = SpaceOrganization("o2", "Beta")

    @Test
    fun chatsOfEveryOrganizationMixFromTheNewestAndGuestsStayApart() {
        val spaces = listOf(
            space("a", "Acme", acme, chat("old", "a", 1, section = "s"), chat("pin", "a", 2, pinned = true)),
            space("b", "Design", beta, chat("new", "b", 5)),
            space("c", "Client", beta, chat("guest", "c", 9, pinned = true), guests = true),
        )
        val list = ChatList(spaces)
        assertEquals(mapOf("a" to "Acme", "b" to "Beta / Design", "c" to "Beta / Client"), list.origins)

        val layout = unifiedChatLayout(spaces, list.origins)
        assertEquals(listOf("pin"), layout.pinned.map { it.id })
        assertEquals(listOf(null to listOf("new", "old"), "Beta / Client" to listOf("guest")), layout.groups.map { g -> g.title to g.rows.map { it.id } })
        assertEquals(listOf("old"), unifiedChatLayout(spaces, list.origins, "OLD").groups.flatMap { g -> g.rows.map { it.id } })
    }

    @Test
    fun oneOrganizationHasNoOriginsAndTwoOfOneNameAreNumbered() {
        assertEquals(emptyMap(), ChatList(listOf(space("a", "A", acme), space("b", "B", acme))).origins)
        val same = ChatList(listOf(space("a", "A", acme), space("b", "B", SpaceOrganization("o3", "Acme"))))
        assertEquals(mapOf("a" to "Acme (1) / A", "b" to "Acme (2) / B"), same.origins)
    }
}
