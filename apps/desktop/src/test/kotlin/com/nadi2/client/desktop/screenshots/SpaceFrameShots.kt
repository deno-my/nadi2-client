package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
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
 * The home's frame, each page with three Spaces and with one: a computer's tabs, and a phone's top bar and row of
 * places. The names are those of the mockups of this design, `a1-chat-list` to `a19-empty-work-bots`.
 */
internal fun spaceFrameShots(server: FakeNadi2Server, phone: Boolean, dark: Boolean, home: @Composable (HomeStart, Destination) -> Unit, shot: (SpaceFrameShot) -> Unit) {
    fun picture(name: String, spaces: List<FakeSpace>, destination: Destination = Destination.CHATS, start: HomeStart = HomeStart(), malay: Boolean = false, text: Float = 1f, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) = shot(
        SpaceFrameShot(
            name, malay,
            setup = {
                server.spaces = spaces
                server.providers = FakeProviders()
                server.account = FakeAccount()
                server.hasFiles = true
                server.plugins.reset()
                server.apps.shown = destination == Destination.CONNECT
                setup()
            },
            interact = { scene ->
                scene.settle(millis = 900)
                interact(scene)
                scene.settle(millis = 900)
            },
        ) { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, text)) { home(start, destination) } },
    )

    fun ImageComposeScene.choose(space: String) {
        if (phone) openSpaces()
        pressNamed(space)
        settle(millis = 900)
    }
    val work: (ImageComposeScene) -> Unit = { it.choose("Work, 4 unread") }
    val chat = HomeStart(chatWithBot = FakeBots.TRAVEL.takeUnless { phone })
    val three = FakeSpace.THREE
    val one = FakeSpace.ONE

    picture("a1-chat-list", three, start = chat)
    picture("a3-artifacts", three, Destination.ARTIFACTS)
    picture("a4-space-settings", three, Destination.SPACE_SETTINGS, interact = work)
    picture("a5-account-settings", three, Destination.SETTINGS)
    picture("a6-switched-to-work", three, start = chat, interact = work)
    picture("a7-plugins", three, Destination.CONNECT, interact = work)
    pluginPictures(phone, dark, server, { scene, space -> scene.choose(space) }) { name, spaces, malay, text, setup, interact ->
        picture(name, spaces, Destination.CONNECT, malay = malay, text = text, setup = setup, interact = interact)
    }
    picture("a8-search-results", three, start = chat, interact = {
        if (phone) it.pressNamed("Search all Spaces")
        it.typeInto("Search all Spaces", "Penang")
    })
    picture("a10-one-space-chat-list", one, start = chat)
    picture("a11-one-space-settings", one, Destination.SPACE_SETTINGS)
    picture("one-space-artifacts", one, Destination.ARTIFACTS)
    picture("one-space-plugins", one, Destination.CONNECT)
    picture("one-space-account-settings", one, Destination.SETTINGS)
    picture("a18-empty-work-artifacts", three, Destination.ARTIFACTS, interact = work)
    picture("a19-empty-work-bots", three, start = chat, interact = { it.choose("School") })
    picture("frame-boards", three, Destination.BOARDS)
    picture("frame-usage", three, Destination.USAGE, setup = { server.account = FakeAccount(planWithCredit = FakeCredit.plan("")) })
    for ((name, spaces) in listOf("frame-reply-to-picture" to three, "one-space-reply-to-picture" to one)) picture(name, spaces, start = HomeStart(chatWithBot = FakeBots.TRAVEL), setup = {
        server.chatFiles.shown = true
        server.thread = ANSWERED_PICTURE
    })
    val long = listOf(FakeSpace("personal", "Personal"), FakeSpace("work", "The shop in the old town, wholesale and catering", 4), FakeSpace("school", "School of baking, evening classes for beginners"))
    picture("frame-long-names", long, start = chat)
    if (phone) {
        picture("frame-spaces-menu", three, interact = { it.openSpaces() })
        picture("frame-spaces-menu-long", long + FakeSpace.SIX.drop(3), interact = { it.openSpaces() })
        picture("frame-spaces-menu-needs-you", three, setup = { server.phone.asPictured() }, interact = {
            it.choose("Work")
            it.openSpaces()
        })
        picture("frame-needs-you-elsewhere", three, setup = { server.phone.asPictured() }, interact = { it.choose("Work") })
        for ((place, destination, words) in listOf(Triple("artifacts", Destination.ARTIFACTS, "Search files in Personal"), Triple("boards", Destination.BOARDS, "Search boards in Personal"), Triple("plugins", Destination.CONNECT, "Search plugins in Personal"))) {
            picture("frame-search-$place", three, destination, interact = {
                it.pressNamed(words)
                keyboardOpen = true
                it.settle(millis = 400)
                it.typeInto(words, "a")
            })
        }
        picture("frame-search-chats", three, interact = {
            it.pressNamed("Search all Spaces")
            keyboardOpen = true
            it.typeInto("Search all Spaces", "Penang")
        })
        // The app's own largest text, and what is past it.
        for ((name, text) in listOf("frame-long-name" to 1f, "frame-long-name-large-text" to 23f / 17f, "frame-long-name-2x" to 2f, "frame-long-name-3x" to 3f)) picture(name, long, text = text, interact = { it.choose("The shop in the old town") })
        picture("frame-search-empty", three, interact = {
            it.pressNamed("Search all Spaces")
            keyboardOpen = true
        })
    }
    if (!dark) {
        picture("frame-malay", three, start = chat, malay = true)
        picture("frame-malay-space-settings", three, Destination.SPACE_SETTINGS, malay = true)
        val two = { server.account = FakeAccount(unifiedInbox = true) }
        picture("a12-two-organizations", three, start = chat, setup = two)
        picture("a16-two-organizations-all-space-settings", three, Destination.SPACE_SETTINGS, setup = two)
    }
}

/** Opens the menu of the Spaces from the name on top of a phone. */
internal fun ImageComposeScene.openSpaces() = pressNamed("opens the Spaces menu")
