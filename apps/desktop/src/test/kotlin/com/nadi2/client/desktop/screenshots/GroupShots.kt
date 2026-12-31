package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.data.chats.SearchTarget
import com.nadi2.client.desktop.fake.FakeBotProfile
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeSpace
import com.nadi2.client.ui.HomeStart
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive

internal class GroupShot(val name: String, val malay: Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/** A group of three bots: made, in the list with its menu, its settings, the "@" list, its bots at work, and what a search finds of it. */
internal fun groupShots(server: FakeNadi2Server, phone: Boolean, home: @Composable (HomeStart) -> Unit, shot: (GroupShot) -> Unit) {
    val open = HomeStart(found = SearchTarget("personal", "", groupId = FakeNadi2Server.TRIP))
    fun picture(name: String, thread: (Boolean) -> String, start: HomeStart = open, setup: (Boolean) -> Unit = {}, interact: (ImageComposeScene, Boolean) -> Unit = { _, _ -> }) {
        for (malay in listOf(false, true)) shot(
            GroupShot("$name${if (malay) "-malay" else ""}", malay, { server.trip = true; server.thread = thread(malay); setup(malay) }, { scene ->
                scene.settle(millis = 900)
                interact(scene, malay)
                scene.settle(millis = 400)
            }) { home(start) },
        )
    }
    // Three more bots, one of them for some people only, and what each is for.
    fun manyBots(malay: Boolean) {
        val made = Clock.System.now() - 5.days
        fun say(id: String, english: String, ms: String) = server.bots.computeIfPresent(id) { _, bot -> bot.copy(description = if (malay) ms else english) }
        for ((id, name, color) in listOf(Triple("bot-kira-3", if (malay) "Kira-kira" else "Accountant", "#3EC5A8"), Triple("bot-dapur-9", if (malay) "Dapur" else "Kitchen", "#F2557A"), Triple("bot-hr-5", if (malay) "Gaji" else "Payroll", "#8A8F98"))) {
            server.bots[id] = FakeBotProfile(id, name, "", "", color, createdAt = made)
        }
        say(FakeBots.NADI, "Helps with anything", "Membantu apa sahaja")
        say(FakeBots.WRITER, "Letters, notes and invitations", "Surat, nota dan jemputan")
        say(FakeBots.TRAVEL, "Plans trips and days out", "Merancang perjalanan")
        say(FakeBots.RESEARCHER, "Finds and checks facts", "Mencari dan menyemak fakta")
        say("bot-kira-3", "Keeps track of what you spend", "Menjejak perbelanjaan anda")
        say("bot-dapur-9", "Recipes and shopping lists", "Resipi dan senarai beli-belah")
        server.tripGroup.restricted = setOf("bot-hr-5")
        server.spaces = listOf(FakeSpace("personal", "Personal", shared = false), FakeSpace("work", "Work", unread = 4))
    }
    fun noGroupYet(malay: Boolean) { manyBots(malay); server.trip = false }
    fun shared(set: (Boolean) -> Unit): (Boolean) -> Unit = { malay -> set(malay); server.spaces = listOf(FakeSpace("personal", if (malay) "Keluarga" else "Family", shared = true)) }

    // New group chat
    val newGroup = { malay: Boolean -> if (malay) "Chat kumpulan baharu" else "New group chat" }
    fun ImageComposeScene.fillGroup(malay: Boolean) {
        press(if (malay) "Baharu" else "New")
        press(newGroup(malay))
        typeInto(if (malay) "Nama" else "Name", if (malay) "Cuti Pulau Pinang" else "Penang trip")
        for (bot in listOf("Travel planner", "Researcher", "Writer")) press(bot)
    }
    val create = { malay: Boolean -> if (malay) "Cipta" else "Create" }
    picture("group-1-menu", { tripThread(it) }, HomeStart(), ::noGroupYet) { scene, malay -> scene.press(if (malay) "Baharu" else "New") }
    picture("group-2-new", { tripThread(it) }, HomeStart(), ::noGroupYet) { scene, malay -> scene.fillGroup(malay) }
    picture("group-2-new-empty", { tripThread(it) }, HomeStart(), ::noGroupYet) { scene, malay ->
        scene.press(if (malay) "Baharu" else "New")
        scene.press(newGroup(malay))
    }
    picture("group-2-new-shared", { tripThread(it) }, HomeStart(), shared(::noGroupYet)) { scene, malay -> scene.fillGroup(malay) }
    picture("group-2-new-refused", { tripThread(it) }, HomeStart(), { noGroupYet(it); server.tripGroup.refusal = 409 to "BOT_RESTRICTED" }) { scene, malay ->
        scene.fillGroup(malay)
        scene.press(create(malay))
        scene.settle(millis = 700)
    }
    picture("group-2-new-opened", { tripThread(it).replace(Regex(""""messages":\[.*],"activeRuns""""), """"messages":[],"activeRuns"""") }, HomeStart(), ::noGroupYet) { scene, malay ->
        scene.fillGroup(malay)
        scene.press(create(malay))
        scene.settle(millis = 1_200)
    }

    // The list
    picture("group-3-list-working", { tripThread(it) }, HomeStart(), { server.tripGroup.status = "running" })
    picture("group-3-list-idle", { tripThread(it) }, HomeStart())
    picture("group-3-list-snoozed", { tripThread(it) }, HomeStart(), { server.tripGroup.snoozed = true })
    picture("group-3-deleted-elsewhere", { tripThread(it) }) { scene, _ ->
        server.trip = false
        runBlocking { server.rosterChanged() }
        scene.settle(millis = 2_000)
    }

    // Its settings
    fun ImageComposeScene.openSettings(malay: Boolean) {
        if (phone) press(FakeNadi2Server.TRIP) else press(if (malay) "Tetapan kumpulan" else "Group settings")
        settle(millis = 600)
    }
    fun working(malay: Boolean) { manyBots(malay); server.tripGroup.status = "running"; server.working = setOf(FakeBots.WRITER) }
    fun idle(malay: Boolean) { manyBots(malay); server.working = emptySet() }
    val oneWorks = { malay: Boolean -> tripThread(malay, listOf(FakeBots.WRITER)) }
    picture("group-5-settings", oneWorks, setup = ::working) { scene, malay -> scene.openSettings(malay) }
    picture("group-5-settings-renamed", { tripThread(it) }, setup = ::idle) { scene, malay ->
        scene.openSettings(malay)
        scene.typeInto(if (malay) "Nama" else "Name", if (malay) "Cuti Langkawi" else "Langkawi trip")
    }
    picture("group-5-settings-two-bots", { tripThread(it) }, setup = { idle(it); server.tripGroup.bots = listOf(FakeBots.TRAVEL, FakeBots.WRITER) }) { scene, malay -> scene.openSettings(malay) }
    picture("group-5-settings-not-mine", { tripThread(it) }, setup = { idle(it); server.tripGroup.mine = false }) { scene, malay -> scene.openSettings(malay) }
    picture("group-5-settings-add", { tripThread(it) }, setup = ::idle) { scene, malay ->
        scene.openSettings(malay)
        scene.press(if (malay) "Tambah bot" else "Add bots")
        scene.press(if (malay) "Dapur" else "Kitchen")
    }
    picture("group-5-settings-delete", { tripThread(it) }, setup = shared(::idle)) { scene, malay ->
        scene.openSettings(malay)
        scene.press(if (malay) "Padam kumpulan" else "Delete group")
    }

    // Its menu in the list
    picture("group-9-menu", { tripThread(it) }, HomeStart(), ::idle) { scene, _ -> scene.openRowMenu(FakeNadi2Server.TRIP, touch = phone) }
    picture("group-9-menu-not-mine", { tripThread(it) }, HomeStart(), { idle(it); server.tripGroup.mine = false }) { scene, _ -> scene.openRowMenu(FakeNadi2Server.TRIP, touch = phone) }
    picture("group-9-clear", { tripThread(it) }, HomeStart(), shared(::idle)) { scene, malay ->
        scene.openRowMenu(FakeNadi2Server.TRIP, touch = phone)
        scene.press(if (malay) "Kosongkan perbualan" else "Clear conversation")
    }
    if (phone) picture("group-9-swipe", { tripThread(it) }, HomeStart(), ::idle) { scene, _ -> scene.drag(FakeNadi2Server.TRIP, -240f, release = true) }
    else picture("group-9-drag", { tripThread(it) }, HomeStart(), ::idle) { scene, _ -> scene.carry(FakeNadi2Server.TRIP, "Writing and research") }

    picture("group-6-everyone", { tripThread(it, listOf(FakeBots.WRITER)) }) { scene, _ -> scene.typeInto("", "@") }
    picture("group-6-everyone-picked", { tripThread(it) }) { scene, malay -> scene.typeInto("", if (malay) "@everyone bila kita bertolak?" else "@everyone when do we leave?") }
    picture("group-7-one-at-work", { tripThread(it, listOf(FakeBots.WRITER)) })
    picture("group-7-two-at-work", { tripThread(it, listOf(FakeBots.RESEARCHER, FakeBots.WRITER), searching = FakeBots.RESEARCHER) })
    picture("group-7-all-at-work", { tripThread(it, listOf(FakeBots.TRAVEL, FakeBots.RESEARCHER, FakeBots.WRITER)) })
    fun ImageComposeScene.findPenang(malay: Boolean) {
        if (phone) pressNamed(if (malay) "Cari" else "Search")
        typeInto("", "Penang")
    }
    picture("group-8-search", { tripThread(it) }, HomeStart()) { scene, malay -> scene.findPenang(malay) }
    if (phone) picture("group-8-search-groups", { tripThread(it) }, HomeStart()) { scene, malay ->
        scene.findPenang(malay)
        scene.settle(millis = 700)
        scene.press(if (malay) "Kumpulan" else "Groups")
    }
    picture("group-8-search-opened", { tripThread(it) }, HomeStart()) { scene, malay ->
        scene.findPenang(malay)
        scene.settle(millis = 700)
        scene.press("Penang budget.pdf")
        scene.settle(millis = 900)
    }
}

/** Takes a chat with the mouse to the section [to], and holds it there. */
private fun ImageComposeScene.carry(name: String, to: String) {
    val held = PointerButtons(isPrimaryPressed = true)
    val from = row(name).center
    val target = nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.equals(to, ignoreCase = true) } }.boundsInRoot.center
    sendPointerEvent(PointerEventType.Move, from)
    settle(millis = 32)
    sendPointerEvent(PointerEventType.Press, from, buttons = held, button = PointerButton.Primary)
    settle(millis = 32)
    for (i in 1..20) {
        sendPointerEvent(PointerEventType.Move, from + (target - from) * (i / 20f), buttons = held)
        settle(millis = 16)
    }
    settle(millis = 500)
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
