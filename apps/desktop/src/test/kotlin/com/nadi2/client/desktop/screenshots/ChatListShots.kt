package com.nadi2.client.desktop.screenshots

import com.nadi2.client.desktop.fake.FakeBotProfile
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeChat
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeSpace
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** A laptop's window, in points. */
internal val LAPTOP_WINDOW = 1470 to 920

/** The widths the chat list is drawn at to compare them, in points; the first is its default. */
internal val CHAT_LIST_WIDTHS = listOf(300, 320, 340)

private class ListedBot(val id: String, val name: String, val color: String, val ago: Duration, val preview: String, val chat: FakeChat)

private val LISTED = listOf(
    ListedBot("bot-money-7", "Household budget", "#00C972", 25.minutes, "You have RM 420 left for groceries this month.", FakeChat(pinned = true)),
    ListedBot("bot-garden-3", "Garden", "#1CC3B0", 3.hours, "Water the chillies tonight, it stays dry until Friday.", FakeChat(section = "home")),
    ListedBot("bot-recipes-21", "Recipes for weeknight dinners", "#FFAF38", 5.hours, "Tonight: ginger chicken, 30 minutes.", FakeChat(section = "home")),
    ListedBot("bot-school-9", "School runs", "#FF5EB1", 1.days + 3.hours, "Pick-up is at 1:15 on Thursday.", FakeChat(section = "home")),
    ListedBot("bot-editor-40", "Newsletter editor", "#FF3E51", 2.days, "The March issue is 200 words too long.", FakeChat(section = "writing")),
    ListedBot("bot-translate-5", "Translator", "#94A3B8", 6.days, "The Malay version is in the doc.", FakeChat(section = "writing")),
)

/** A full chat list: three pinned chats, two sections, one bot at work and one chat not read. */
internal fun FakeNadi2Server.fullList() {
    spaces = FakeSpace.ONE
    sections.clear()
    sections.putAll(mapOf("home" to "Home and travel", "writing" to "Writing and research"))
    chats[FakeBots.NADI] = FakeChat(pinned = true)
    chats[FakeBots.TRAVEL] = FakeChat(section = "home")
    working = setOf(FakeBots.RESEARCHER)
    for (bot in LISTED) {
        bots[bot.id] = FakeBotProfile(bot.id, bot.name, "", "", bot.color, createdAt = Clock.System.now() - bot.ago, preview = bot.preview)
        chats[bot.id] = bot.chat
    }
}

/** An ordinary exchange. */
internal val LIST_CHAT = CardScreen(
    FakeBots.TRAVEL, "Plan a calm Saturday in Penang for my parents.",
    listOf(
        said("Here is a slow day with plenty of shade.\n\n- **9:00** Khoo Kongsi, before it gets hot\n- **11:30** Lunch on Armenian Street\n- **15:00** Tea at the hotel, then a rest\n\nIt is about 1.2 km of walking in all. The [ferry times](https://example.com/ferry) are for Sunday."),
        said("Shall I book a table for lunch? They hold one until 11:45."),
    ),
    status = null, after = """"blocks":[{"kind":"text","text":"Yes please, for four. My mother cannot eat prawns."}]""",
)

/** What stands in a bubble and on the page: a table, code, a file and a quoted reply. */
internal val LIST_RICH_CHAT = CardScreen(
    FakeBots.TRAVEL, "Compare the hotels, and add up our fares.",
    listOf(
        said("Two are close to the jetty:\n\n| Hotel | Nights | Price |\n|:--|:-:|--:|\n| **Areca** | 2 | RM 560 |\n| **Seven Terraces** | 2 | RM 640 |\n\nPrices are for two people."),
        said("Save this as `fares.py`:\n\n```python\n# Fares for one day, in RM\ndef total(fares):\n    return sum(fares.values())\n```\n\n> Children under 5 ride free."),
        """{"kind":"file","artifactId":"art_1","name":"hotel-notes.md","mimeType":"text/markdown","size":4096}""",
    ),
    status = null,
    after = """"replyToMessageId":"c2","replyQuotes":[{"messageId":"c2","quote":"Prices are for two people.","comment":"What is it for four?"}],"blocks":[{"kind":"text","text":"What is it for four?"}]""",
)

/** Your own messages to [bot], in its colour: a long one with an address, and one that quotes it. */
internal fun ownBubbles(bot: String) = CardScreen(
    bot, "Plan two calm days in Penang for my parents. They walk slowly, like old houses and need to sit down often, so please keep each stop under an hour and leave the afternoons free. The hotel is https://example.com/areca and they arrive on Friday evening.",
    listOf(said("Here is a slow plan with plenty of shade. Saturday starts at the Khoo Kongsi at 9:00, and lunch is five minutes away.")),
    status = null,
    after = """"replyToMessageId":"c2","replyQuotes":[{"messageId":"c2","quote":"Saturday starts at the Khoo Kongsi at 9:00, and lunch is five minutes away.","comment":"Can we start at 10:00?"}],"blocks":[{"kind":"text","text":"Can we start at 10:00?"}]""",
)

/** An orange, a cyan and a violet bot, by the names of their pictures. */
internal val OWN_BUBBLE_BOTS = mapOf("orange" to FakeBots.NADI, "cyan" to "bot-garden-3", "violet" to FakeBots.TRAVEL)

/** A chat that asked another bot, and what the two said, with a file. */
internal val TWO_BOTS_CHAT = CardScreen(
    FakeBots.TRAVEL, "Which ferry should we take on Sunday?",
    listOf("""{"kind":"bot_message_sent","toBotId":"${FakeBots.RESEARCHER}","toBotName":"Researcher","text":"Which ferries run on Sunday?"}""", said("The 9:20 is the calmest one.")),
    status = null,
)

internal val TWO_BOTS_HISTORY = listOf(
    "bot" to listOf("""{"kind":"bot_message_sent","toBotId":"${FakeBots.RESEARCHER}","toBotName":"Researcher","text":"Which ferries run on Sunday, and which is the least busy?"}"""),
    "user" to listOf(
        """{"kind":"bot_message_received","fromBotId":"${FakeBots.RESEARCHER}","fromBotName":"Researcher","text":"Every 20 minutes from 5:20. The **9:20** is the quietest. The whole timetable is in the file.","intent":"result"}""",
        """{"kind":"file","artifactId":"art_2","name":"ferry-times.csv","mimeType":"text/csv","size":4096}""",
    ),
    "bot" to listOf("""{"kind":"bot_message_sent","toBotId":"${FakeBots.RESEARCHER}","toBotName":"Researcher","text":"Thank you. I will suggest that one."}"""),
).mapIndexed { i, (role, blocks) -> """{"id":"q${i + 1}","threadId":"t","seq":${i + 1},"role":"$role","runId":"q${i + 1}","createdAt":"${Clock.System.now()}","blocks":[${blocks.joinToString(",")}]}""" }
    .joinToString(",", """{"threadId":"t","olderCursor":null,"messages":[""", "]}")
