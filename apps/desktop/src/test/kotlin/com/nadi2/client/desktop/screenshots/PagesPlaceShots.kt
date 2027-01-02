package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeProviders
import com.nadi2.client.desktop.fake.FakeSpace
import com.nadi2.client.desktop.fake.OffscreenWebs
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart
import com.nadi2.client.ui.pages.LocalPageWeb

/** A computer's place for the pages of the Space and the one for those others shared. `pages-open` is mockup `a2-pages`. */
internal fun pagesPlaceShots(server: FakeNadi2Server, dark: Boolean, home: @Composable (HomeStart, Destination) -> Unit, shot: (SpaceFrameShot) -> Unit) {
    val webs = OffscreenWebs.shared ?: return

    fun picture(name: String, destination: Destination = Destination.PAGES, spaces: List<FakeSpace> = FakeSpace.THREE, malay: Boolean = false, opens: String? = null, interact: (ImageComposeScene) -> Unit = {}) {
        var web: OffscreenWebs.TalkingPage? = null
        shot(
            SpaceFrameShot(
                if (malay) "pages-$name-malay" else "pages-$name", malay,
                setup = {
                    server.spaces = spaces
                    server.providers = FakeProviders()
                    server.account = FakeAccount()
                    server.hasFiles = true
                    server.trip = true
                    server.pages.malay = malay
                    server.pages.pinned = listOf("page-weekend", "page-meals")
                },
                interact = { scene ->
                    scene.settle(millis = 1_200)
                    opens?.let { scene.click(scene.words(it).center) }
                    interact(scene)
                    scene.settle(millis = 1_200)
                    // The app answers what the page asked as it opened.
                    web?.turn(300)
                    scene.settle(millis = 500)
                    web?.turn()
                    scene.settle(millis = 700)
                },
            ) {
                CompositionLocalProvider(LocalPageWeb provides { html, modifier, bridge, _ -> webs.Page(html, modifier, bridge) { web = it } }) { home(HomeStart(), destination) }
            },
        )
    }

    for (malay in if (dark) listOf(false) else listOf(false, true)) picture("open", malay = malay, opens = "Penang weekend")
    picture("nothing-open")
    picture("one-space", spaces = FakeSpace.ONE, opens = "Penang weekend")
    picture("empty", interact = { it.openSpaces(); it.pressNamed("School") })
    picture("search", interact = { it.typeInto("Search pages in Personal", "li") })
    picture("search-none", interact = { it.typeInto("Search pages in Personal", "Kyoto") })
    picture("shared", Destination.SHARED_PAGES)
    picture("artifacts", Destination.ARTIFACTS)
}
