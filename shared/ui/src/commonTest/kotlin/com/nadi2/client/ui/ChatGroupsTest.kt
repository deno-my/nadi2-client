package com.nadi2.client.ui

import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.chats.ChatSection
import com.nadi2.client.data.chats.ChatSpace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class ChatGroupsTest {
    private fun row(id: String, name: String, pinned: Boolean = false, preview: String = "", section: String? = null) =
        ChatRow(id, ChatRow.Kind.BOT, name, preview, null, "#2A92FE", emptyList(), pinned = pinned, unread = false, sectionId = section)

    private val sections = listOf(ChatSection("trips", "Trips"), ChatSection("new", "New one"))
    private val rows = listOf(row("a", "Nadi", pinned = true), row("b", "Writer", preview = "thank you note"), row("c", "Planner", section = "trips"), row("d", "Lost", section = "gone"))
    private val space = ChatSpace("s1", "Personal", isCurrent = true, rows = rows, sections = sections)

    private fun layout(space: ChatSpace?, now: Instant = Instant.DISTANT_FUTURE) = chatListLayout(space, "Unassigned", now)

    @Test
    fun sectionsComeInOrderWithTheChatsInNoneLast() {
        val layout = layout(space)
        assertEquals(listOf("a"), layout.pinned.map { it.id })
        assertEquals(listOf("Trips", "New one", "Unassigned"), layout.groups.map { it.title })
        // A chat of a section the list does not have is in none.
        assertEquals(listOf(listOf("c"), emptyList(), listOf("b", "d")), layout.groups.map { g -> g.rows.map { it.id } })
        assertEquals(listOf("trips", "new", null), layout.groups.map { it.section?.id })
    }

    @Test
    fun aSpaceWithoutSectionsHasNoHeading() {
        assertEquals(listOf<String?>(null), layout(space.copy(sections = emptyList())).groups.map { it.title })
        assertTrue(layout(null).isEmpty)
    }

    @Test
    fun snoozedChatsAreApartUntilTheyComeBack() {
        val nine = Instant.parse("2026-12-13T01:00:00Z")
        val snoozed = ChatSpace(
            "s1", "Personal", isCurrent = true,
            rows = listOf(
                row("a", "Nadi", pinned = true).copy(snoozedUntil = nine + 1.hours, unread = true),
                row("b", "Writer").copy(snoozedUntil = nine, unread = true),
                row("c", "Coach").copy(unread = true),
            ),
        )
        val before = layout(snoozed, now = nine - 1.minutes)
        assertEquals(emptyList(), before.pinned)
        assertEquals(listOf("c"), before.groups.single().rows.map { it.id })
        assertEquals(listOf("b", "a"), before.snoozed.map { it.id })
        assertEquals(1, snoozed.unread(nine - 1.minutes))

        val after = layout(snoozed, now = nine)
        assertEquals(listOf("b", "c"), after.groups.single().rows.map { it.id })
        assertEquals(listOf("a"), after.snoozed.map { it.id })
        assertEquals(2, snoozed.unread(nine))
    }
}

/** Six tabs of 100 in a row 260 wide with edge buttons of 40 and badges of 20, so 340 can be scrolled. */
class HiddenTabsTest {
    private val places = listOf(3, 0, 5, 2, 0, 1).mapIndexed { i, unread -> TabPlace(i * 100, i * 100 + 100, unread) }

    private fun hidden(scroll: Int) = hiddenTabs(places, scroll, maxScroll = 340, viewport = 260, edge = 40, badge = 20)

    @Test
    fun theEndSaysWhatIsUnreadPastIt() = assertEquals(HiddenTabs(before = null, after = 8), hidden(0))

    @Test
    fun theStartDoesOnceScrolled() = assertEquals(HiddenTabs(before = 8, after = null), hidden(340))

    /** The third tab needs the person: its dot is at 260 to 270, before its badge. */
    @Test
    fun theDotOfATabIsInViewOrSaidAtAnEdge() {
        val waiting = places.mapIndexed { i, place -> place.copy(needsYou = i == 2) }
        for (scroll in 0..340) {
            val hidden = hiddenTabs(waiting, scroll, maxScroll = 340, viewport = 260, edge = 40, badge = 20, dot = 20)
            val from = if (scroll > 0) scroll + 40 else 0
            val to = if (scroll < 340) scroll + 220 else 600
            assertEquals(260 < from, hidden.needsYouBefore, "scrolled by $scroll")
            assertTrue(hidden.needsYouAfter || 280 <= to, "scrolled by $scroll")
            assertEquals(hiddenTabs(places, scroll, 340, 260, 40, 20), hidden.copy(needsYouBefore = false, needsYouAfter = false), "the counts do not change")
        }
        assertEquals(HiddenTabs(null, 8), hidden(0), "nothing needs the person")
    }

    @Test
    fun noTabIsCountedTwiceOrMissed() {
        for (scroll in 0..340) {
            val hidden = hidden(scroll)
            val from = if (scroll > 0) scroll + 40 else scroll
            val to = if (scroll < 340) scroll + 220 else scroll + 260
            val seen = places.filter { it.end - 20 >= from && it.end <= to }.sumOf { it.unread }
            assertEquals(11, (hidden.before ?: 0) + seen + (hidden.after ?: 0), "scrolled by $scroll")
        }
    }
}
