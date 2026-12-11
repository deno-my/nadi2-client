package com.nadi2.client.desktop.screenshots

import com.nadi2.client.desktop.fake.FakeBots
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** A chat whose last reply waits on a card, as the server sends it. */
internal class CardScreen(val bot: String, val asked: String, val blocks: List<String>, val status: String? = "waiting_input") {
    fun json(): String {
        val now = Clock.System.now()
        fun message(seq: Int, role: String, block: String, run: String) =
            """{"id":"c$seq","threadId":"t","seq":$seq,"role":"$role","botId":"$bot","runId":"$run","createdAt":"$now",""" +
                """"blocks":[${block.replace("EXPIRES", (now + 10.minutes).toString())}]}"""
        val messages = listOf(message(1, "user", """{"kind":"text","text":${JsonPrimitive(asked)}}""", "r")) +
            blocks.mapIndexed { i, block -> message(i + 2, "bot", block, "r") }
        val run = status?.let {
            """{"id":"r","userId":"u1","botId":"$bot","threadId":"t","taskId":"k","status":"$it","trigger":"user","createdAt":"$now"}"""
        }.orEmpty()
        return """{"threadId":"t","botId":"$bot","cursor":9,"olderCursor":null,"messages":[${messages.joinToString(",")}],"activeRuns":[$run]}"""
    }
}

private const val HOTEL = """{"kind":"ask","text":"Which hotel should I book?","detail":"2 adults, 2 nights from Saturday.","actions":[""" +
    """{"id":"a","label":"Areca Hotel, RM 320 a night"},{"id":"b","label":"Seven Terraces, RM 540 a night"},{"id":"c","label":"Show me more options"}]"""
private const val ACTIONS = """"actions":[{"id":"allow","label":"Allow once"},{"id":"always","label":"Always allow this tool"},{"id":"deny","label":"Deny"}]"""
private const val EMAIL = """{"kind":"ask","text":"Allow Gmail send email → team@example.com?","approvalEffectId":"e",$ACTIONS,""" +
    """"detail":"To: team@example.com\nSubject: Penang trip plan\nBody: Hi all, here is the plan for Saturday...""""

/** The mockups' card screens, by mockup name. */
internal val CARD_SCREENS = linkedMapOf(
    "ask-approval" to CardScreen(FakeBots.NADI, "Email the Penang plan to the team.", listOf("$EMAIL}")),
    "ask-choice" to CardScreen(FakeBots.TRAVEL, "Find us a hotel in George Town.", listOf("$HOTEL}")),
    "ask-text" to CardScreen(FakeBots.TRAVEL, "Book the Areca Hotel for us.", listOf("""{"kind":"ask","text":"What name should the booking be under?"}""")),
    "ask-toolquestion" to CardScreen(
        FakeBots.NADI, "Put dinner with the family on my calendar for Saturday.",
        listOf(
            """{"kind":"tool_question","status":"pending","publicKey":"k","expiresAt":"EXPIRES","question":{"source":"Google Calendar",""" +
                """"message":"Fill in the details for the new event.","fields":[""" +
                """{"name":"title","label":"Title","required":true,"type":"text","maxLength":200,"default":"Dinner with the family"},""" +
                """{"name":"start","label":"Date","required":true,"type":"text","format":"date-time","maxLength":60,"default":"2026-12-12T19:30:00"},""" +
                """{"name":"remind","label":"Reminder","required":true,"type":"choice","options":[{"value":"30","label":"30 minutes before"},{"value":"60","label":"1 hour before"}]},""" +
                """{"name":"call","label":"Add a video call","description":"For family members who cannot come.","required":true,"type":"boolean","default":true}]}}""",
        ),
        status = "running",
    ),
    "ask-answered" to CardScreen(
        FakeBots.TRAVEL, "Find us a hotel in George Town.",
        listOf("""$HOTEL,"status":"answered","answer":"a"}""", """$EMAIL,"status":"answered","answer":"allow"}""", """{"kind":"ask","text":"Run on your computer?","approvalEffectId":"e",$ACTIONS,"detail":"hostname"}"""),
        status = null,
    ),
)
