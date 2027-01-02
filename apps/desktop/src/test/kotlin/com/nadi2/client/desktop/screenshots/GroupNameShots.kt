package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.desktop.fake.FakeBotProfile
import com.nadi2.client.desktop.fake.FakeChatFiles
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.HomeStart
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.JsonPrimitive

private const val RESEARCH = "bot-office-research"
private const val FINANCE = "bot-office-finance"
private const val BUILDER = "bot-office-builder"

/** The window of the mockup, in points. */
private val OFFICE_WINDOW = 1568 to 882
private val TALL_WINDOW = 1568 to 1240

/** Who wrote each message of a group: several people and bots, a reply being written, and a bot's own chat beside it, which has none of that. */
internal fun groupNameShots(server: FakeNadi2Server, phone: Boolean, home: @Composable (HomeStart) -> Unit, shot: (GroupShot, window: Pair<Int, Int>?) -> Unit) {
    fun picture(name: String, thread: () -> String, start: HomeStart = HomeStart(found = SearchTarget("personal", "", groupId = FakeNadi2Server.TRIP)), interact: (ImageComposeScene) -> Unit = {}) = shot(
        GroupShot("names-$name", malay = false, {
            val made = Clock.System.now() - 5.days
            for ((id, bot, color) in listOf(Triple(RESEARCH, "Research", "#2A92FE::shape_2"), Triple(FINANCE, "Finance", "#12B76A::shape_0"), Triple(BUILDER, "Builder", "#FF781C::shape_815"))) {
                server.bots[id] = FakeBotProfile(id, bot, "", "", color, createdAt = made)
            }
            server.trip = true
            server.tripGroup.name = "Office"
            server.tripGroup.bots = listOf(RESEARCH, FINANCE, BUILDER)
            server.tripGroup.preview = ""
            server.chatFiles.shown = true
            server.thread = thread()
        }, { scene ->
            scene.settle(millis = 1_500)
            interact(scene)
            scene.settle(millis = 400)
        }) { home(start) },
        if (phone) null else if (name == "long") TALL_WINDOW else OFFICE_WINDOW,
    )
    picture("office", { office(HELLO) })
    picture("long", { office(LONG) })
    picture("live", { office(HELLO.dropLast(1) + by(FINANCE, text("I looked at last month first.")), writing = "The travel budget has room for two more trips. I am adding the numbers up") })
    picture("one-to-one", { office(ONE_TO_ONE, groupId = null) }, HomeStart(chatWithBot = FINANCE))
    picture("viewer", { office(HELLO + by(AINA, POSTER)) }) { scene -> scene.press("Poster.png") }
    if (!phone) picture("hover", { office(HELLO) }) { scene -> scene.sendPointerEvent(PointerEventType.Move, scene.messageAt("Hello, welcome!")) }
}

/** The middle of the message that says [text]. */
private fun ImageComposeScene.messageAt(text: String) = nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } }.boundsInRoot.center

private class Said(val author: Pair<String, String>?, val bot: String?, val blocks: List<String>, val answers: String?)

private val ME = "u1" to "Sara"
private val AINA = "u2" to "Aina"
private val DANIEL = "u3" to "Daniel"
private val LONG_NAME = "u4" to "Nur Aisyah Humaira binti Mohd Khairul Anuar, Regional Operations and Partnerships"

private fun text(words: String) = """{"kind":"text","text":${JsonPrimitive(words)}}"""

private fun by(person: Pair<String, String>, vararg blocks: String, answers: String? = null) = Said(person, null, blocks.toList(), answers)

private fun by(bot: String, vararg blocks: String) = Said(null, bot, blocks.toList(), null)

private val POSTER = """{"kind":"image","artifactId":"${FakeChatFiles.POSTER}","name":"Poster.png","mimeType":"image/png"}"""

private val HELLO = listOf(
    by(AINA, text("Hi everyone!")),
    by(AINA, text("First day here, excited to start.")),
    by(DANIEL, text("Hello, welcome!")),
    by(FINANCE, text("Hi Aina! Ask me about budgets.")),
    by(FINANCE, text("I can also help with claims.")),
    by(AINA, text("Thanks, both!")),
    by(ME, text("Welcome to the team, Aina!")),
)

private val LONG = listOf(
    by(LONG_NAME, text("Good morning. The notes of yesterday's meeting are long, so here is the short of it: the new shelves come on Thursday, the old ones go to the store room, and whoever is in first opens the side gate for the driver.")),
    by(LONG_NAME, POSTER),
    by(DANIEL, """{"kind":"file","artifactId":"art_9","name":"Shelf plan.pdf","mimeType":"application/pdf","size":20480}""", text("This is the plan for the shelves.")),
    by(DANIEL, text("I can open the gate."), answers = "n1"),
    by(ME, text("👍"), answers = "n4"),
    by(AINA, text("👍"), answers = "n4"),
    by(FINANCE, text("The shelves cost RM 1,240 with delivery. That leaves RM 760 of this month's budget, enough for the lights but not for the lights and the signs together.")),
    by(ME, text("Thank you, Daniel.")),
)

private val ONE_TO_ONE = listOf(
    by(ME, text("How much is left this month?")),
    by(FINANCE, text("RM 760 of RM 2,000.")),
    by(FINANCE, text("The lights fit in that.")),
    by(ME, text("Order them, please.")),
    by(ME, text("The warm white ones.")),
)

private fun office(lines: List<Said>, groupId: String? = FakeNadi2Server.TRIP, writing: String? = null): String {
    val now = Clock.System.now()
    val said = lines.mapIndexed { i, line ->
        val from = line.author?.let { (id, name) -> """"role":"user","author":{"id":"$id","name":${JsonPrimitive(name)}},""" } ?: """"role":"bot","botId":"${line.bot}","""
        val answers = line.answers?.let { """"replyToMessageId":"$it",""" }.orEmpty() + if (line.answers == "n1") """"replyQuote":"whoever is in first opens the side gate",""" else ""
        """{"id":"n${i + 1}","threadId":"t","seq":${i + 1},$from$answers"createdAt":"${now - (20 - i).minutes}","blocks":[${line.blocks.joinToString(",")}]}"""
    }
    val live = writing?.let { """{"id":"progress:r-f","threadId":"t","seq":90,"role":"bot","botId":"$FINANCE","runId":"r-f","createdAt":"$now","blocks":[${text(it)}]}""" }
    val runs = if (writing == null) "" else """{"id":"r-f","userId":"u2","botId":"$FINANCE","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"$now","updatedAt":"$now"}"""
    val members = listOf(Triple(RESEARCH, "Research", "#2A92FE::shape_2"), Triple(FINANCE, "Finance", "#12B76A::shape_0"), Triple(BUILDER, "Builder", "#FF781C::shape_815"))
        .joinToString(",") { (id, name, color) -> """{"botId":"$id","name":"$name","color":"$color","avatarSet":""}""" }
    val place = if (groupId == null) """"botId":"$FINANCE"""" else """"groupId":"$groupId","members":[$members]"""
    return """{"threadId":"t",$place,"cursor":99,"olderCursor":null,"messages":[${(said + listOfNotNull(live)).joinToString(",")}],"activeRuns":[$runs]}"""
}
