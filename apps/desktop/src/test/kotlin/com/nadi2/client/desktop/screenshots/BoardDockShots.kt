package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.desktop.fake.FakeBoards
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeSpace
import com.nadi2.client.desktop.fake.OffscreenWebs
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.boards.LocalBoardsClock
import com.nadi2.client.ui.pages.LocalPageWeb
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

private const val PLANNER = FakeBots.TRAVEL
private val WINDOW = 1440 to 900

/** A board beside the chat of the bot that changes it, and over it on a phone, on the first of January 2027. Named as the approved drawings. */
internal fun boardDockShots(server: FakeNadi2Server, phone: Boolean, dark: Boolean, home: @Composable (HomeStart, Map<String, String>) -> Unit, shot: (BoardsShot) -> Unit) {
    val webs = OffscreenWebs.shared
    val now = LocalDateTime(2027, 1, 1, 10, 12).toInstant(TimeZone.currentSystemDefault())

    fun picture(name: String, docked: Boolean = true, malay: Boolean = false, window: Pair<Int, Int> = WINDOW, page: Boolean = false, works: Boolean = true, interact: (ImageComposeScene) -> Unit = {}) {
        fun say(en: String, ms: String) = if (malay) ms else en
        var web: OffscreenWebs.TalkingPage? = null
        val planner = say("Social planner", "Perancang sosial")
        shot(
            BoardsShot(
                "board-dock-$name", malay,
                setup = {
                    server.boards = FakeBoards(malay, empty = true).withPosts()
                    server.fullList()
                    server.spaces = listOf(FakeSpace("personal", "Personal", 2), FakeSpace("work", "Work", 4))
                    server.bots.computeIfPresent(PLANNER) { _, bot -> bot.copy(name = planner, modelProvider = "anthropic", modelId = "claude-sonnet-5-5") }
                    server.thread = talk(page, works, ::say)
                },
                interact = { scene ->
                    for (wait in 1..40) if (!server.hears(PLANNER)) scene.settle(millis = 100)
                    scene.settle(millis = 900)
                    if (works) runBlocking {
                        server.changesBoard(PLANNER, "r", say("Moving Launch day clip to Scheduled", "Mengalihkan Klip hari pelancaran ke Dijadualkan")) {
                            server.boards.changeByBot("posts", FakeBoards.LAUNCH_CLIP, "${Clock.System.now()}", "status" to "scheduled", "date" to "2027-01-08")
                        }
                    }
                    scene.settle(millis = 2_200)
                    interact(scene)
                    scene.settle(millis = 1_200)
                    // The page is laid out again once the chat list has made room, which takes a busy computer a while.
                    web?.turn(millis = 1_500)
                    scene.settle(millis = 500)
                },
                window = window,
            ) {
                CompositionLocalProvider(LocalBoardsClock provides { now }, LocalPageWeb provides { html, modifier, bridge, _ -> webs?.Page(html, modifier, bridge) { web = it } }) {
                    home(HomeStart(chatWithBot = PLANNER), if (docked) mapOf("dock.chat.bot.$PLANNER" to """{"board":"posts"}""") else emptyMap())
                }
            },
        )
    }
    if (phone) {
        picture("07-chat-row", docked = false)
        picture("08-board", docked = false) { it.pressNamed("Open the board") }
        picture("09-dropdown-sheet", docked = false) {
            it.pressNamed("Open the board")
            it.settle(millis = 1_200)
            it.tap("Nadi Bot posts")
        }
        return
    }
    picture("02-docked")
    picture("02-docked-1180x760", window = 1180 to 760)
    picture("02-docked-malay", malay = true)
    picture("03-dropdown") { it.tap("Nadi Bot posts") }
    if (webs != null) {
        picture("04-board-and-page", page = true) {
            it.openPage()
            it.settle(millis = 1_500)
            it.tap("Nadi Bot posts")
        }
        picture("04b-page-tab", page = true) { it.openPage() }
        picture("04c-page-alone", docked = false, page = true) { it.openPage() }
    }
    picture("05-card-open") { it.tap("Launch day clip") }
    picture("06-open-board-row", docked = false)
    picture("10-board-gone") {
        server.boards.answer("collections/posts/archive", { null }, post = true, "{}")
        runBlocking { server.boardsChanged() }
    }
}

private fun talk(page: Boolean, works: Boolean, say: (String, String) -> String): String {
    val at = Clock.System.now()
    var seq = 0
    fun message(role: String, run: String, blocks: String) = """{"id":"d${++seq}","threadId":"t","seq":$seq,"role":"$role","botId":"$PLANNER","runId":"$run","createdAt":"$at","blocks":[$blocks]}"""
    val messages = listOfNotNull(
        message("user", "r0", said(say("Which posts are ready for next week?", "Siaran mana yang sedia untuk minggu depan?"))),
        message(
            "bot", "r0", said(
                say(
                    "Four are scheduled: the office cat on Monday, the voice note tip on Tuesday, the customer question on Thursday and the reading list on Saturday.\n\nWednesday is still a draft and Friday is empty. Launch day clip has its video, so it could go there.",
                    "Empat sudah dijadualkan: kucing pejabat pada hari Isnin, petua nota suara pada hari Selasa, soalan pelanggan pada hari Khamis dan senarai bacaan pada hari Sabtu.\n\nHari Rabu masih draf dan hari Jumaat kosong. Klip hari pelancaran sudah ada video.",
                ),
            ),
        ),
        if (page) message("bot", "r1", """{"kind":"page","pageId":"page-weekend","title":"Penang weekend"}""") else null,
        message("user", "r", said(say("Put the launch clip on Friday", "Letakkan klip pelancaran pada hari Jumaat"))),
    )
    val run = """{"id":"r","userId":"u1","botId":"$PLANNER","threadId":"t","taskId":"k","status":"running","trigger":"user","createdAt":"$at"}"""
    return """{"threadId":"t","botId":"$PLANNER","cursor":9,"olderCursor":null,"messages":[${messages.joinToString(",")}],"activeRuns":[${if (works) run else ""}]}"""
}

/** Presses the page's card in the chat, at its line under the preview. */
private fun ImageComposeScene.openPage() = click(words("Page, updated").center)
