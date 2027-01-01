package com.nadi2.client.desktop.screenshots

import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakePlugins
import com.nadi2.client.desktop.fake.FakeSpace

/** Draws one picture of Plugins: its name, the Spaces, Malay, the size of its text, what the server has, and what is pressed. */
internal fun interface PluginPicture {
    fun draw(name: String, spaces: List<FakeSpace>, malay: Boolean, text: Float, setup: () -> Unit, interact: (ImageComposeScene) -> Unit)
}

/** The Added tab, named as the mockups of this design: `plugins-1-list` to `plugins-8-empty`. */
internal fun pluginPictures(phone: Boolean, dark: Boolean, server: FakeNadi2Server, choose: (ImageComposeScene, String) -> Unit, picture: PluginPicture) {
    fun shot(name: String, space: String = "Work", one: Boolean = false, empty: Boolean = false, malay: Boolean = false, text: Float = 1f, then: ImageComposeScene.() -> Unit = {}) =
        picture.draw("plugins-$name", if (one) FakeSpace.ONE else FakePlugins.spaces(space), malay, text, {
            server.plugins.shown = true
            server.account = FakeAccount(organizationName = "Rahman Studio")
            server.plugins.empty = empty
        }) { scene ->
            if (!one) {
                if (malay && phone) scene.pressNamed("membuka menu Ruang")
                if (malay) scene.pressNamed("$space, 4") else choose(scene, "$space, 4 unread")
            }
            scene.pressStarting(if (malay) "Ditambah" else "Added")
            scene.settle(millis = 500)
            scene.then()
        }

    shot("1-list")
    if (dark) return
    shot("1-list-long-name", "Marketing and communications")
    shot("2-works-in") { pressNamed("quote-writer, Works in") }
    shot("3-choose-spaces") {
        pressNamed("quote-writer, Works in")
        press("Choose Spaces")
        press("School")
    }
    shot("4-opened") { press("Linear") }
    shot("4-opened-skill") { press("quote-writer") }
    shot("5-add") { addGitHub() }
    shot("6-added") {
        addGitHub()
        press("Add")
    }
    shot("7-one-space", one = true)
    shot("8-empty", empty = true)
    shot("malay", malay = true)
    shot("malay-choose", malay = true) {
        pressNamed("quote-writer, Berfungsi dalam")
        press("Pilih Ruang")
    }
    if (!phone) return
    shot("1-list-end") { toTheEnd() }
    shot("1-list-large-text", text = 2f)
    shot("1-list-large-text-end", text = 2f) { toTheEnd() }
}

private fun ImageComposeScene.addGitHub() {
    toTheEnd()
    pressNamed("Add GitHub to")
}
