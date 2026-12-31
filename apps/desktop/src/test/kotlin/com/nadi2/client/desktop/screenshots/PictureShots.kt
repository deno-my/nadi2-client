package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeChatFiles
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart
import kotlin.time.Clock

/**
 * What a message that is a picture offers: its buttons, its menu, its reactions and a reply to it, the menu of a picture two bots sent each other,
 * and small pictures at their own size in the chat and in the viewer.
 */
internal fun pictureShots(
    server: FakeNadi2Server,
    phone: Boolean,
    home: @Composable (HomeStart, Destination) -> Unit,
    shot: (ChatFilesShot) -> Unit,
) {
    fun picture(name: String, thread: String, peers: String? = null, interact: (ImageComposeScene) -> Unit = {}) = shot(
        ChatFilesShot(
            name, malay = false,
            setup = {
                server.chatFiles.shown = true
                server.thread = thread
                server.peerHistory = peers
            },
            interact = { scene ->
                scene.settle(millis = 1_800)
                interact(scene)
            },
        ) { home(HomeStart(chatWithBot = FakeBots.TRAVEL), Destination.CHATS) },
    )

    if (phone) {
        picture("r2-menu", TWO) { it.openMenuAt(it.picture(JETTY).center, touch = true) }
        picture("r2-menu-icon", SMALL) { it.openMenuAt(it.picture("Icon.png").center, touch = true) }
    } else {
        picture("r1-hover-own", TWO) { it.rest(it.picture(JETTY)) }
        picture("r1-hover-bot", TWO) { it.rest(it.picture(POSTER)) }
        picture("r1-hover-text", WITH_TEXT) { it.rest(it.picture(JETTY)) }
        picture("r1-hover-small", SMALL) { it.rest(it.picture("Icon.png")) }
        picture("r2-menu", TWO) { it.openMenuAt(it.picture(POSTER).center, touch = false) }
        picture("r2-menu-button", TWO) { it.openOptions(JETTY) }
        picture("r2-menu-text", WITH_TEXT) { it.openMenuAt(it.picture(JETTY).center, touch = false) }
        picture("r3-several-button", SEVERAL) { it.openOptions("Esplanade.png") }
        picture("r3-several-one", SEVERAL) { it.openMenuAt(it.picture(JETTY).center, touch = false) }
    }
    picture("r4-reacted", REACTED) {
        if (phone) {
            val at = it.picture(POSTER).center
            it.swipeRight(at)
        } else {
            it.rest(it.picture(POSTER))
            it.click(it.beside("Reply", it.picture(POSTER)).center)
        }
        it.settle(millis = 700)
    }
    picture("r5-small-chat", SMALL)
    picture("r6-two-bots", TWO_BOTS, peers = TWO_BOTS_PICTURE) {
        it.pressNamed("Messaged Researcher")
        it.settle(millis = 1_800)
        it.openMenuAt(it.picture(POSTER).center, touch = phone)
        it.settle(millis = 500)
    }
    for ((name, file) in listOf("icon" to "Icon.png", "banner" to "Banner.png", "large" to "Large.png")) picture("r9-viewer-$name", SMALL) {
        it.click(it.picture(file).center)
        it.settle(millis = 1_200)
    }
}

private const val JETTY = "Jetty.png"
private const val POSTER = "Penang poster.png"

private fun image(id: String, name: String) = """{"kind":"image","artifactId":"$id","name":"$name","mimeType":"image/png"}"""

/** A chat of these messages: who wrote it, its blocks and what it answers. */
private fun chat(vararg messages: Triple<String, List<String>, String?>): String {
    val now = Clock.System.now()
    val written = messages.mapIndexed { i, (role, blocks, answers) ->
        val author = if (role == "user") """"author":{"id":"u1","name":"Aina"},""" else ""
        val reply = answers?.let { """"replyToMessageId":"$it",""" }.orEmpty()
        """{"id":"p${i + 1}","threadId":"t","seq":${i + 1},"role":"$role","botId":"${FakeBots.TRAVEL}","runId":"r$i","createdAt":"$now",$author$reply"blocks":[${blocks.joinToString(",")}]}"""
    }
    return """{"threadId":"t","botId":"${FakeBots.TRAVEL}","cursor":99,"olderCursor":null,"messages":[${written.joinToString(",")}],"activeRuns":[]}"""
}

private fun by(role: String, vararg blocks: String, answers: String? = null) = Triple(role, blocks.toList(), answers)

private val TWO = chat(by("user", image(FakeChatFiles.PHOTO, JETTY)), by("bot", image(FakeChatFiles.POSTER, POSTER)))

private const val TOLD = """{"kind":"bot_message_sent","toBotId":"${FakeBots.RESEARCHER}","toBotName":"Researcher","text":"Is this poster right?"}"""

internal val TWO_BOTS = chat(by("user", said("Ask Researcher about the poster.")), by("bot", TOLD))

internal val TWO_BOTS_PICTURE = chat(
    by("bot", TOLD),
    by("user", """{"kind":"bot_message_received","fromBotId":"${FakeBots.RESEARCHER}","fromBotName":"Researcher","text":"The date was wrong. This one is right.","intent":"result"}""", image(FakeChatFiles.POSTER, POSTER)),
)

private val WITH_TEXT = chat(
    by("bot", said("Send me a photo of the place.")),
    by("user", image(FakeChatFiles.PHOTO, JETTY), said("Is this where the ferry stops?")),
)

private val SEVERAL = chat(
    by("bot", said("Which of these do you like?")),
    by("user", image(FakeChatFiles.LARGE, "Esplanade.png"), image(FakeChatFiles.PHOTO, JETTY), image(FakeChatFiles.POSTER, POSTER)),
)

private val REACTED = chat(
    by("user", said("Make a poster for the weekend.")),
    by("bot", image(FakeChatFiles.POSTER, POSTER)),
    by("user", said("👍"), answers = "p2"),
    by("user", said("❤️"), answers = "p2"),
)

/** An answer to a picture, whose line over it has the small picture. */
internal val ANSWERED_PICTURE = chat(
    by("user", said("Make a poster for the weekend.")),
    by("bot", image(FakeChatFiles.POSTER, POSTER)),
    by("user", said("Make the title larger, please."), answers = "p2"),
    by("bot", said("I will. The date stays as it is.")),
).replace(
    """"replyToMessageId":"p2",""",
    """"replyToMessageId":"p2","replyPreview":{"role":"bot","text":"","attachment":{"kind":"image","artifactId":"${FakeChatFiles.POSTER}","mimeType":"image/png","name":"$POSTER"}},""",
)

private val SMALL = chat(
    by("user", image(FakeChatFiles.ICON, "Icon.png")),
    by("bot", image(FakeChatFiles.BANNER, "Banner.png")),
    by("user", image(FakeChatFiles.LARGE, "Large.png")),
)

private fun ImageComposeScene.described(name: String): List<Rect> =
    nodes().filter { n -> n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == name } }.map { it.boundsInRoot }

private fun ImageComposeScene.picture(name: String): Rect = described(name).last()

private fun ImageComposeScene.rest(on: Rect) {
    sendPointerEvent(PointerEventType.Move, on.center)
    settle(millis = 500)
}

/** The button named [label] of the message whose picture is at [picture]. */
private fun ImageComposeScene.beside(label: String, picture: Rect): Rect =
    described(label).last { it.center.y in picture.top..picture.bottom + 400f }

private fun ImageComposeScene.openOptions(name: String) {
    rest(picture(name))
    click(beside("Message options", picture(name)).center)
    settle(millis = 600)
}

/** Pulls a message to the right with a finger, past where it answers, and lets go. */
private fun ImageComposeScene.swipeRight(from: Offset) {
    val touch = PointerType.Touch
    sendPointerEvent(PointerEventType.Press, from, type = touch)
    settle(millis = 30)
    for (step in 1..20) {
        sendPointerEvent(PointerEventType.Move, from + Offset(7f * DENSITY * step, 0f), type = touch)
        settle(millis = 17)
    }
    sendPointerEvent(PointerEventType.Release, from + Offset(140f * DENSITY, 0f), type = touch)
}
