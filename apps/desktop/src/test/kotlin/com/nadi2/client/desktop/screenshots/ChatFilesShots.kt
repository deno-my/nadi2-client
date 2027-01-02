package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeChatFiles
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.chat.MarkHost
import com.nadi2.client.ui.chat.MarkPictureLayer
import com.nadi2.client.ui.chat.MarkRequest
import com.nadi2.client.ui.files.Held
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.jetbrains.skia.Image

/** One picture of [chatFilesShots]: in Malay its words from people are too. */
internal class ChatFilesShot(val name: String, val malay: Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/**
 * The chat and file screens: pinned pages (4a, 4b), marking a picture (5a, 5b), leaving one out of
 * later turns, selecting messages and files, dragging a bot into a section, team chats, and what a
 * bot suggests to remember. The first of each group is drawn dark and in Malay too.
 */
internal fun chatFilesShots(
    server: FakeNadi2Server,
    phone: Boolean,
    dark: Boolean,
    home: @Composable (HomeStart, Destination) -> Unit,
    shot: (ChatFilesShot) -> Unit,
) {
    fun picture(
        name: String,
        first: Boolean = false,
        thread: ((ms: Boolean) -> String)? = null,
        setup: () -> Unit = {},
        start: HomeStart = HomeStart(chatWithBot = if (phone && thread == null) null else FakeBots.TRAVEL),
        destination: Destination = Destination.CHATS,
        over: @Composable () -> Unit = {},
        interact: (ImageComposeScene, say: (String, String) -> String) -> Unit = { _, _ -> },
    ) {
        fun one(ms: Boolean) = shot(
            ChatFilesShot(
                if (ms) "n1-$name-malay" else "n1-$name", ms,
                setup = {
                    server.chatFiles.shown = true
                    server.chatFiles.malay = ms
                    thread?.let { server.thread = it(ms) }
                    setup()
                },
                interact = { scene ->
                    scene.settle(millis = 900)
                    interact(scene) { en, malay -> if (ms) malay else en }
                },
            ) {
                Box {
                    home(start, destination)
                    over()
                }
            },
        )
        if (!dark || first) one(ms = false)
        if (!dark && first) one(ms = true)
    }

    // 4. Pinned pages
    picture("4a-pinned-pages", first = true, setup = { server.working = setOf(FakeBots.RESEARCHER) })
    picture("4b-pinned-page-menu") { scene, _ -> scene.openMenuAt(scene.saying("Weekly plan").let { Offset(it.left + 120f, it.center.y) }, phone) }
    picture("4c-pin-open-page", thread = { MESSAGE_SCREENS.getValue("page-card").json() }) { scene, _ ->
        scene.press("Penang weekend")
        scene.settle(millis = 1_000)
        if (phone) scene.pressNamed("More")
    }

    // 5. Marking a picture
    val poster = { ms: Boolean ->
        CardScreen(
            FakeBots.TRAVEL, if (ms) "Buat poster untuk hujung minggu itu." else "Make a poster for the weekend.",
            listOf(said(if (ms) "Ini drafnya. Tandakan apa yang perlu diubah." else "Here is a draft. Mark what should change."), """{"kind":"image","artifactId":"${FakeChatFiles.POSTER}","name":"Penang poster.png","mimeType":"image/png"}"""), status = null,
        ).json()
    }
    picture("5a-mark-picture-in-chat", first = true, thread = poster) { scene, say ->
        scene.settle(millis = 900)
        scene.openMenuAt(scene.named("Penang poster.png").center, phone)
        scene.press(say("Mark picture", "Tandakan gambar"))
        scene.settle(millis = 900)
        scene.circle(0.31f, 0.145f, 0.295f, 0.125f)
        scene.note(1, say, say("Put the title on one line", "Letakkan tajuk pada satu baris"))
        scene.press(say("Box", "Kotak"))
        scene.stroke(listOf(Offset(0.05f, 0.825f), Offset(0.67f, 0.89f)))
        scene.note(2, say, say("Change to 20 and 21 December", "Tukar kepada 20 dan 21 Disember"))
        scene.press("Pin")
        scene.stroke(listOf(Offset(0.89f, 0.5f), Offset(0.89f, 0.5f)))
        scene.settle(millis = 500)
    }
    picture(
        "5b-mark-picture-before-sending", thread = poster,
        over = {
            val host = remember { MarkHost() }
            LaunchedEffect(Unit) { host.open(MarkRequest("Jetty.png", gets = null, load = { Held(Image.makeFromEncoded(server.chatFiles.picture(FakeChatFiles.PHOTO)!!).toComposeImageBitmap()) }) { _, _, _ -> null }) }
            MarkPictureLayer(host)
        },
    ) { scene, say ->
        scene.settle(millis = 900)
        scene.circle(0.235f, 0.6f, 0.085f, 0.135f)
        scene.note(1, say, "Is this where the ferry stops?")
        scene.press("Box")
        scene.stroke(listOf(Offset(0.6f, 0.735f), Offset(0.76f, 0.86f)))
        scene.settle(millis = 500)
    }
    val threeNotes = { scene: ImageComposeScene, say: (String, String) -> String ->
        scene.settle(millis = 900)
        scene.openMenuAt(scene.named("Penang poster.png").center, phone)
        scene.press("Mark picture")
        scene.settle(millis = 900)
        scene.circle(0.31f, 0.145f, 0.295f, 0.125f)
        scene.note(1, say, "Put the title on one line")
        scene.press("Box")
        scene.stroke(listOf(Offset(0.05f, 0.825f), Offset(0.67f, 0.89f)))
        scene.note(2, say, "Change to 20 and 21 December")
        scene.press("Pin")
        scene.stroke(listOf(Offset(0.89f, 0.5f), Offset(0.89f, 0.5f)))
        scene.note(3, say, "Add a small ferry here")
        scene.settle(millis = 500)
    }
    picture("5f-mark-picture-three-notes", thread = poster, interact = threeNotes)
    picture("5g-mark-picture-deleted", thread = poster) { scene, say ->
        threeNotes(scene, say)
        scene.press("Delete mark 2")
    }
    picture("5c-picture-menu", first = true, thread = poster) { scene, _ ->
        scene.settle(millis = 900)
        scene.openMenuAt(scene.named("Penang poster.png").center, phone)
    }

    // One of the person's own, which the bot can also leave out of later turns
    picture("5d-skip-picture-menu", thread = { mine("") }) { scene, _ ->
        scene.settle(millis = 900)
        scene.openMenuAt(scene.named("Jetty.png").center, phone)
    }
    picture("5e-picture-skipped", thread = { mine(""","skipModel":true""") }) { scene, _ -> scene.settle(millis = 900) }

    // A picture over the whole window; on a phone also halfway through the swipe that closes it
    picture("5f-picture-open", thread = { mine("") }) { scene, _ -> scene.openPicture() }
    if (phone) picture("5g-picture-swiped-down", thread = { mine("") }) { scene, _ ->
        scene.openPicture()
        val from = scene.named("Jetty.png").center
        scene.sendPointerEvent(PointerEventType.Press, from, type = PointerType.Touch)
        for (step in 1..20) {
            scene.sendPointerEvent(PointerEventType.Move, from + Offset(0f, 7f * DENSITY * step), type = PointerType.Touch)
            scene.settle(millis = 17)
        }
    }

    // Selecting messages on a phone, and files on a computer
    if (phone) picture("2-select-messages", first = true, thread = { ms ->
        CardScreen(
            FakeBots.TRAVEL, if (ms) "Apa rancangan untuk hari Sabtu?" else "What is the plan for Saturday?",
            listOf(said(if (ms) "Feri pada pukul lapan, kemudian sarapan di jeti." else "The ferry at eight, then breakfast by the jetty."), said(if (ms) "Penang Hill selepas makan tengah hari." else "Penang Hill after lunch, while it is cooler up there.")), status = null,
        ).json()
    }) { scene, say ->
        // While messages are selected each is one thing to tick, which has no words of its own to find.
        val other = scene.saying(say("Penang Hill after", "Penang Hill selepas")).center
        scene.openMenuAt(scene.saying(say("The ferry at eight", "Feri pada pukul")).center, touch = true)
        scene.press(say("Select messages", "Pilih mesej"))
        scene.settle(millis = 600)
        scene.click(other)
        scene.settle(millis = 500)
    }
    if (!phone) {
        val select = { scene: ImageComposeScene, say: (String, String) -> String ->
            scene.press(say("Select", "Pilih"))
            scene.settle(millis = 500)
            for (name in listOf("Meeting notes.txt", "Trip budget.pdf")) scene.click(scene.saying(name).center)
            scene.settle(millis = 500)
        }
        picture("3-select-files", first = true, destination = Destination.ARTIFACTS, interact = select)
        picture("3b-delete-files", destination = Destination.ARTIFACTS) { scene, say ->
            select(scene, say)
            scene.press("Delete")
        }

        // 4. What waits in a team chat
        picture("6-team-chat-questions", first = true, setup = { server.chatFiles.teamChats = true }) { scene, _ ->
            scene.press("#launch")
            scene.settle(millis = 900)
        }

        // 7. A bot on its way to another section
        picture("7-drag-to-section", first = true) { scene, _ ->
            val from = scene.row("Travel planner").center
            val to = scene.saying("Writing and research").center
            val held = PointerButtons(isPrimaryPressed = true)
            scene.sendPointerEvent(PointerEventType.Move, from)
            scene.settle(millis = 60)
            scene.sendPointerEvent(PointerEventType.Press, from, buttons = held)
            for (step in 1..12) {
                scene.sendPointerEvent(PointerEventType.Move, from + (to - from) * (step / 12f), buttons = held)
                scene.settle(millis = 30)
            }
            scene.settle(millis = 500)
        }

        // 8. What a bot suggests to remember
        val profile = HomeStart(chatWithBot = FakeBots.WRITER, profileOfBot = FakeBots.WRITER)
        picture("8-memory-suggestions", first = true, start = profile) { scene, say -> scene.reveal(say("Suggestions", "Cadangan")) }
        picture("8b-memory-suggestion-edit", start = profile) { scene, _ ->
            scene.reveal("Suggestions")
            scene.click(scene.nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Edit" } && n.boundsInRoot.top > scene.saying("Suggestions").top }.boundsInRoot.center)
            scene.settle(millis = 500)
        }
    }

    // 17. The conversations of a chat app
    picture("17-team-chat-settings", first = true, destination = Destination.CONNECT, setup = { server.chatFiles.teamChats = true }) { scene, say ->
        scene.click(scene.saying("Slack").center)
        scene.settle(millis = 900)
        scene.press("#launch")
        scene.settle(millis = 700)
        scene.reveal(say("Conversations", "Perbualan"))
    }
}

/** Opens the picture of [mine] in the viewer. */
private fun ImageComposeScene.openPicture() {
    settle(millis = 900)
    click(named("Jetty.png").center)
    settle(millis = 900)
}

private fun mine(more: String) = CardScreen(
    FakeBots.TRAVEL, null, listOf(said("That is Tanjung Tokong. The ferry stops at the other side.")), status = null,
    after = """"blocks":[{"kind":"image","artifactId":"${FakeChatFiles.PHOTO}","name":"Jetty.png","mimeType":"image/png"$more},{"kind":"text","text":"Is this where the ferry stops?"}]""",
).json()

/** Where the first words that start with [text] are. */
private fun ImageComposeScene.saying(text: String): Rect = nodes().first { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(text) } }.boundsInRoot

private fun ImageComposeScene.named(name: String): Rect = nodes().last { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { name in it } }.boundsInRoot

/** Moves the mouse, pressed, through [points] of the picture being marked, each a part of its width and height. */
private fun ImageComposeScene.stroke(points: List<Offset>) {
    val canvas = nodes().first { it.config.getOrNull(SemanticsProperties.TestTag) == "mark-canvas" }.boundsInRoot
    val at = points.map { Offset(canvas.left + it.x * canvas.width, canvas.top + it.y * canvas.height) }
    val held = PointerButtons(isPrimaryPressed = true)
    sendPointerEvent(PointerEventType.Move, at.first())
    sendPointerEvent(PointerEventType.Press, at.first(), buttons = held)
    for (next in at.drop(1)) {
        sendPointerEvent(PointerEventType.Move, next, buttons = held)
        settle(millis = 17)
    }
    sendPointerEvent(PointerEventType.Release, at.last())
    settle(millis = 300)
}

/** Draws once around a middle, from its top. */
private fun ImageComposeScene.circle(x: Float, y: Float, across: Float, down: Float) =
    stroke((0..40).map { step -> (step / 40f * 2.05f * PI.toFloat() - PI.toFloat() / 2 - 0.2f).let { Offset(x + across * cos(it), y + down * sin(it)) } })

private fun ImageComposeScene.note(n: Int, say: (String, String) -> String, text: String) =
    typeInto(nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }.first { it.startsWith(say("Note $n", "Nota $n")) }, text)
