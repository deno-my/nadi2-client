package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.HomeStart
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.JsonPrimitive

internal class GroupShot(val name: String, val malay: Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/** A group of three bots: the "@" list, its bots at work, and what a search finds of it. */
internal fun groupShots(server: FakeNadi2Server, phone: Boolean, home: @Composable (HomeStart) -> Unit, shot: (GroupShot) -> Unit) {
    val open = HomeStart(found = SearchTarget("personal", "", groupId = FakeNadi2Server.TRIP))
    fun picture(name: String, thread: (Boolean) -> String, start: HomeStart = open, interact: (ImageComposeScene, Boolean) -> Unit = { _, _ -> }) {
        for (malay in listOf(false, true)) shot(
            GroupShot("$name${if (malay) "-malay" else ""}", malay, { server.trip = true; server.thread = thread(malay) }, { scene ->
                scene.settle(millis = 900)
                interact(scene, malay)
                scene.settle(millis = 400)
            }) { home(start) },
        )
    }
    picture("group-6-everyone", { tripThread(it, listOf(FakeBots.WRITER)) }) { scene, _ -> scene.typeInto("", "@") }
    picture("group-6-everyone-picked", { tripThread(it) }) { scene, malay -> scene.typeInto("", if (malay) "@everyone bila kita bertolak?" else "@everyone when do we leave?") }
    picture("group-7-one-at-work", { tripThread(it, listOf(FakeBots.WRITER)) })
    picture("group-7-two-at-work", { tripThread(it, listOf(FakeBots.RESEARCHER, FakeBots.WRITER), searching = FakeBots.RESEARCHER) })
    picture("group-7-all-at-work", { tripThread(it, listOf(FakeBots.TRAVEL, FakeBots.RESEARCHER, FakeBots.WRITER)) })
    picture("group-8-search", { tripThread(it) }, HomeStart()) { scene, _ -> scene.typeInto("", "Penang") }
    if (phone) picture("group-8-search-groups", { tripThread(it) }, HomeStart()) { scene, malay ->
        scene.typeInto("", "Penang")
        scene.settle(millis = 700)
        scene.press(if (malay) "Kumpulan" else "Groups")
    }
    picture("group-8-search-opened", { tripThread(it) }, HomeStart()) { scene, _ ->
        scene.typeInto("", "Penang")
        scene.settle(millis = 700)
        scene.press("Penang budget.pdf")
        scene.settle(millis = 900)
    }
}

private fun tripThread(malay: Boolean, working: List<String> = emptyList(), searching: String? = null): String {
    val now = Clock.System.now()
    fun say(english: String, ms: String) = JsonPrimitive(if (malay) ms else english)
    var seq = 0
    fun message(role: String, text: JsonPrimitive, bot: String? = null): String {
        seq++
        return """{"id":"m$seq","threadId":"t","seq":$seq,"role":"$role",${bot?.let { "\"botId\":\"$it\"," }.orEmpty()}"createdAt":"${now - (12 - seq).minutes}","blocks":[{"kind":"text","text":$text}]}"""
    }
    val said = listOf(
        message("user", say("Two days in Penang in January?", "Dua hari di Pulau Pinang bulan Januari?")),
        message("bot", say("Yes. Go on Friday the 15th, with the early ferry.", "Ya. Pergi pada Jumaat 15 hari bulan, naik feri awal."), FakeBots.TRAVEL),
        message("bot", say("January is mostly dry. Hotels fill up two weeks ahead.", "Januari kebanyakannya kering. Hotel penuh dua minggu lebih awal."), FakeBots.RESEARCHER),
        message("user", say("@Writer make it an invitation", "@Writer jadikan ini satu jemputan")),
    )
    val steps = searching?.let { """{"id":"progress:r-$it","threadId":"t","seq":9,"role":"bot","botId":"$it","runId":"r-$it","createdAt":"$now","blocks":[{"kind":"steps","steps":[{"label":"Web search","count":1}]}]}""" }
    val runs = working.joinToString(",") { """{"id":"r-$it","userId":"u1","botId":"$it","threadId":"t","taskId":"k-$it","status":"running","trigger":"user","createdAt":"$now","updatedAt":"$now"}""" }
    val members = listOf(Triple(FakeBots.TRAVEL, "Travel planner", FakeBots.TRAVEL_COLOR), Triple(FakeBots.RESEARCHER, "Researcher", FakeBots.RESEARCHER_COLOR), Triple(FakeBots.WRITER, "Writer", FakeBots.WRITER_COLOR))
        .joinToString(",") { (id, name, color) -> """{"botId":"$id","name":"$name","color":"$color","avatarSet":""}""" }
    return """{"threadId":"t","groupId":"${FakeNadi2Server.TRIP}","members":[$members],"cursor":9,"olderCursor":null,"messages":[${(said + listOfNotNull(steps)).joinToString(",")}],"activeRuns":[$runs]}"""
}
