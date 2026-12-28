package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.nadi2.client.data.computer.BotComputerState
import com.nadi2.client.data.update.AppUpdates
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeProviders
import com.nadi2.client.ui.Features
import com.nadi2.client.ui.LocalFeatures
import com.nadi2.client.ui.SettingsArea
import com.nadi2.client.ui.SettingsAreaPage
import com.nadi2.client.ui.SettingsPage
import com.nadi2.client.ui.updates.LocalAppUpdates

/** Import has no page of its own in the app yet; this one is only there so its row shows. */
private object ImportStandIn : SettingsArea {
    override fun open() = Unit
    override fun back() = false

    @Composable
    override fun pages() = listOf(SettingsAreaPage("import", "Import bots") {})
}

/** A Mac's Settings with every section there is, in English and in Malay. */
internal fun settingsMenuShots(server: FakeNadi2Server, settings: @Composable () -> Unit, shot: (screen: String, malay: Boolean, setup: () -> Unit, content: @Composable () -> Unit) -> Unit) {
    val setup = {
        server.organization.shown = true
        server.computers.shown = true
        server.providers = FakeProviders()
    }
    val updates: AppUpdates = updates(ShownUpdate(null), checked = false).updates
    val everySection = Features(settings = mapOf(SettingsPage.IMPORT to ImportStandIn))
    val content: @Composable () -> Unit = {
        CompositionLocalProvider(LocalAppUpdates provides updates, LocalFeatures provides everySection) {
            WithComputer(shownComputer(BotComputerState(on = false, allowed = emptySet())), settings)
        }
    }
    shot("settings-menu", false, setup, content)
    shot("settings-menu-malay", true, setup, content)
}
