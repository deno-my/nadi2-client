package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeProviders
import com.nadi2.client.desktop.fake.FakeSpace
import com.nadi2.client.desktop.fake.OffscreenWebs
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.pages.LocalPageWeb

/** Pages on an iPhone: the pages of the shown Space and those others shared, and what Artifacts has beside them. */
internal fun phonePagesShots(server: FakeNadi2Server, dark: Boolean, home: @Composable (HomeStart, Destination) -> Unit, shot: (SpaceFrameShot, Int) -> Unit) {
    val webs = OffscreenWebs.shared ?: return

    fun picture(name: String, destination: Destination = Destination.PAGES, malay: Boolean = false, width: Int = 393, text: Float = 1f, setup: () -> Unit = {}, interact: (ImageComposeScene) -> Unit = {}) {
        var web: OffscreenWebs.TalkingPage? = null
        shot(
            SpaceFrameShot(
                "phone-pages-$name", malay,
                setup = {
                    server.spaces = FakeSpace.THREE
                    server.providers = FakeProviders()
                    server.account = FakeAccount()
                    server.hasFiles = true
                    server.trip = true
                    server.pages.malay = malay
                    server.pages.pinned = listOf("page-weekend", "page-meals")
                    setup()
                },
                interact = { scene ->
                    scene.settle(millis = 900)
                    interact(scene)
                    scene.settle(millis = 900)
                    web?.turn(300)
                    scene.settle(millis = 400)
                    web?.turn()
                    scene.settle(millis = 500)
                },
            ) {
                CompositionLocalProvider(
                    LocalPageWeb provides { html, modifier, bridge, _ -> webs.Page(html, modifier, bridge) { web = it } },
                    LocalDensity provides Density(LocalDensity.current.density, text),
                ) { home(HomeStart(), destination) }
            },
            width,
        )
    }

    fun ImageComposeScene.holdRow(title: String) {
        nodes().first { n -> SemanticsActions.OnLongClick in n.config && n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == title } }.config[SemanticsActions.OnLongClick].action?.invoke()
        settle(millis = 700)
    }
    fun search(words: String): (ImageComposeScene) -> Unit = {
        it.pressNamed("Search pages in Personal")
        keyboardOpen = true
        it.settle(millis = 400)
        it.typeInto("Search pages in Personal", words)
        it.settle(millis = 900)
    }
    val largest = 23f / 17f

    picture("list")
    picture("list-malay", malay = true)
    picture("list-375", width = 375)
    picture("list-large-text", text = largest)
    picture("list-375-large-text", width = 375, text = largest)
    picture("list-375-large-text-malay", width = 375, text = largest, malay = true)
    picture("search", interact = search("li"))
    picture("search-none", interact = search("Kyoto"))
    picture("empty", interact = { it.openSpaces(); it.pressNamed("School") })
    picture("loading", setup = { server.pages.slow = true })
    picture("error", setup = { server.pages.fails = true })
    picture("row-menu", interact = { it.holdRow("House budget") })
    picture("delete", interact = { it.holdRow("House budget"); it.press("Delete") })
    picture("share", interact = { it.holdRow("House budget"); it.press("Share…") })
    picture("page", interact = { it.click(it.words("Penang weekend").center) })
    picture("shared", interact = { it.press("Shared with me") })
    picture("shared-malay", malay = true, interact = { it.press("Dikongsi") })
    picture("shared-page", interact = { it.press("Shared with me"); it.settle(millis = 700); it.click(it.words("Kitchen plan and costs").center) })
    picture("artifacts", Destination.ARTIFACTS)
}
