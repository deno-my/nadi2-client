package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeCredit
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeProviders
import com.nadi2.client.desktop.fake.FakeSpace
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart

/** One picture of [spaceFrameShots]. */
internal class SpaceFrameShot(val name: String, val malay: Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/**
 * The Spaces' tabs and the places under them, each page with three Spaces and with one. The names
 * are those of the mockups of this design, `a1-chat-list` to `a19-empty-work-bots`.
 */
internal fun spaceFrameShots(server: FakeNadi2Server, phone: Boolean, dark: Boolean, home: @Composable (HomeStart, Destination) -> Unit, shot: (SpaceFrameShot) -> Unit) {
    fun picture(name: String, spaces: List<FakeSpace>, destination: Destination = Destination.CHATS, start: HomeStart = HomeStart(), malay: Boolean = false, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) = shot(
        SpaceFrameShot(
            name, malay,
            setup = {
                server.spaces = spaces
                server.providers = FakeProviders()
                server.account = FakeAccount()
                server.hasFiles = true
                server.apps.shown = destination == Destination.CONNECT
                setup()
            },
            interact = { scene ->
                scene.settle(millis = 900)
                interact(scene)
                scene.settle(millis = 900)
            },
        ) { home(start, destination) },
    )

    val work: (ImageComposeScene) -> Unit = {
        it.pressNamed("Work, 4 unread")
        it.settle(millis = 900)
    }
    val chat = HomeStart(chatWithBot = FakeBots.TRAVEL.takeUnless { phone })
    val three = FakeSpace.THREE
    val one = FakeSpace.ONE

    picture("a1-chat-list", three, start = chat)
    picture("a3-artifacts", three, Destination.ARTIFACTS)
    picture("a4-space-settings", three, Destination.SPACE_SETTINGS, interact = work)
    picture("a5-account-settings", three, Destination.SETTINGS)
    picture("a6-switched-to-work", three, start = chat, interact = work)
    picture("a7-plugins", three, Destination.CONNECT, interact = work)
    picture("a8-search-results", three, start = chat, interact = { it.typeInto("Search all Spaces", "Penang") })
    picture("a10-one-space-chat-list", one, start = chat)
    picture("a11-one-space-settings", one, Destination.SPACE_SETTINGS)
    picture("one-space-artifacts", one, Destination.ARTIFACTS)
    picture("one-space-plugins", one, Destination.CONNECT)
    picture("one-space-account-settings", one, Destination.SETTINGS)
    picture("a18-empty-work-artifacts", three, Destination.ARTIFACTS, interact = work)
    picture("a19-empty-work-bots", three, start = chat, interact = { it.pressNamed("School") })
    picture("frame-boards", three, Destination.BOARDS)
    picture("frame-usage", three, Destination.USAGE, setup = { server.account = FakeAccount(planWithCredit = FakeCredit.plan("")) })
    for ((name, spaces) in listOf("frame-reply-to-picture" to three, "one-space-reply-to-picture" to one)) picture(name, spaces, start = HomeStart(chatWithBot = FakeBots.TRAVEL), setup = {
        server.chatFiles.shown = true
        server.thread = ANSWERED_PICTURE
    })
    val long = listOf(FakeSpace("personal", "Personal"), FakeSpace("work", "The shop in the old town, wholesale and catering", 4), FakeSpace("school", "School of baking, evening classes for beginners"))
    picture("frame-long-names", long, start = chat)
    if (!dark) {
        picture("frame-malay", three, start = chat, malay = true)
        picture("frame-malay-space-settings", three, Destination.SPACE_SETTINGS, malay = true)
        val two = { server.account = FakeAccount(unifiedInbox = true) }
        picture("a12-two-organizations", three, start = chat, setup = two)
        picture("a16-two-organizations-all-space-settings", three, Destination.SPACE_SETTINGS, setup = two)
    }
}
