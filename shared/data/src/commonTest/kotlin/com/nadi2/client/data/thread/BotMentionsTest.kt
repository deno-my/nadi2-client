package com.nadi2.client.data.thread

import kotlin.test.Test
import kotlin.test.assertEquals

class BotMentionsTest {
    private val writer = ChatMember("w1", "Writer", "#A27952")
    private val otherWriter = ChatMember("w2", "Writer", "#2A92FE")
    private val planner = ChatMember("p", "Travel planner", "#A97EFE")
    private val travel = ChatMember("t", "Travel", "#00C972")

    private fun tag(text: String, bot: ChatMember, from: Int = 0) = text.indexOf("@${bot.mentionName}", from).let { BotTag(it, it + bot.mentionName.length + 1, bot) }

    private fun ids(tags: List<BotTag>) = tags.map { it.bot.botId }

    @Test
    fun aPickedNameWithSpacesIsTaggedWhereItStands() {
        val now = "Ask @Travel planner "
        assertEquals(listOf(tag(now, planner)), emptyList<BotTag>().picking(planner, 4, 8, "Ask @Tra", now))
    }

    @Test
    fun aTagMovesWithTheTextAroundIt() {
        val before = "Ask @Writer now"
        val tags = listOf(tag(before, writer))
        val now = "Please ask @Writer now, thanks"
        val first = tags.after(before, "Please Ask @Writer now")
        assertEquals(listOf(tag("Please Ask @Writer now", writer)), first)
        assertEquals(listOf(tag(now, writer)), first.after("Please Ask @Writer now", "Please Ask @Writer now, thanks"))
        // A Chinese word may run straight on from the name.
        assertEquals(listOf(BotTag(0, 7, writer)), listOf(BotTag(0, 7, writer)).after("@Writer", "@Writer你看下"))
    }

    @Test
    fun aTagIsGoneOnceItsNameIsChangedAndTypingTheNameDoesNotBringItBack() {
        val tags = listOf(BotTag(0, 7, writer))
        assertEquals(emptyList(), tags.after("@Writer ", "@Write "))
        assertEquals(emptyList(), tags.after("@Writer", "@Writers"))
        assertEquals(emptyList(), tags.after("@Writer", ""))
        assertEquals(emptyList(), tags.after("@Writer", "@Write").after("@Write", "@Writer"))
    }

    @Test
    fun ofTwoBotsWithOneNameTheOneDeletedIsUntagged() {
        val both = "@Writer @Writer "
        val tags = listOf(BotTag(0, 7, writer), BotTag(8, 15, otherWriter))
        assertEquals(listOf("w2"), ids(tags.after(both, "@Writer ", caret = 0)))
        assertEquals(listOf("w1"), ids(tags.after(both, "@Writer ", caret = 8)))
    }

    @Test
    fun aTagIsPickedBetweenOthers() {
        val before = "@Writer  @Writer"
        val now = "@Writer @Travel planner @Writer"
        val tags = listOf(BotTag(0, 7, writer), BotTag(9, 16, otherWriter)).picking(planner, 8, 8, before, "@Writer @Travel planner @Writer")
        assertEquals(listOf("w1", "p", "w2"), ids(tags))
        for (tag in tags) assertEquals("@${tag.bot.name}", now.substring(tag.start, tag.end))
    }

    @Test
    fun aSentTextNamesTheLongestNameThatFits() {
        val text = "Ask @travel planner, then @Travel. Not @Travelling or me@Travel."
        assertEquals(listOf("p" to "@travel planner", "t" to "@Travel"), namedBots(text, listOf(travel, planner)).map { it.bot.botId to text.substring(it.start, it.end) })
        assertEquals(emptyList(), namedBots("No sign here, Travel", listOf(travel)))
        assertEquals(listOf("t"), ids(namedBots("请@Travel看下", listOf(travel))))
    }

    @Test
    fun aNameTwoBotsShareStaysTextAndSoDoesAShorterOneInIt() {
        assertEquals(emptyList(), namedBots("@Writer", listOf(writer, otherWriter)))
        val twins = listOf(planner, planner.copy(botId = "p2"), travel)
        assertEquals(listOf("t"), ids(namedBots("@Travel planner and @Travel", twins)))
    }

    @Test
    fun everyoneInAGroupIsNotABot() {
        val everyone = ChatMember("e", "Everyone", "")
        assertEquals(emptyList(), namedBots("@everyone hello", listOf(everyone, writer), group = true))
        assertEquals(listOf("e"), ids(namedBots("@everyone hello", listOf(everyone, writer))))
    }

    @Test
    fun theNamesOfBotsStayInTheMessageAndThoseOfAppsLeaveIt() {
        val notion = MentionApp("n", "Notion", connected = true, connectionId = "c")
        val helper = ChatMember("h", "Notion helper", "")
        assertEquals(OutgoingText("Ask @Writer", botIds = listOf("w2")), outgoingText("Ask @Writer ", bots = listOf(otherWriter)))
        assertEquals(OutgoingText("Ask @Notion helper", listOf("c"), listOf("h")), outgoingText("Ask @Notion helper @Notion", apps = listOf(notion), bots = listOf(helper)))
        // The app's own name was deleted: only the bot's is left.
        assertEquals(OutgoingText("Ask @Notion helper", botIds = listOf("h")), outgoingText("Ask @Notion helper", apps = listOf(notion), bots = listOf(helper)))
        assertEquals(listOf("w1"), outgoingText("@Writer and @Writer", bots = listOf(writer, writer)).botIds)
    }
}
