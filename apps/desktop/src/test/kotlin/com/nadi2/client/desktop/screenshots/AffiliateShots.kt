package com.nadi2.client.desktop.screenshots

import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.desktop.fake.FakeAccount
import com.nadi2.client.desktop.fake.FakeAffiliate
import com.nadi2.client.desktop.fake.FakeCredit
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeProviders

/** Settings, Affiliate, each page as its mockup, and the states the mockups leave out. */
internal fun affiliateShots(server: FakeNadi2Server, phone: Boolean, shot: (screen: String, malay: Boolean, setup: () -> Unit, interact: (ImageComposeScene) -> Unit) -> Unit) {
    fun picture(name: String, program: FakeAffiliate = FakeAffiliate(), malay: Boolean = false, interact: (ImageComposeScene, (String, String) -> String) -> Unit = { _, _ -> }) = shot(
        "affiliate-$name", malay,
        {
            server.organization.shown = true
            server.computers.shown = true
            server.providers = FakeProviders()
            server.account = FakeAccount(planWithCredit = FakeCredit.plan(), affiliate = program)
        },
    ) { scene ->
        scene.settle(millis = 1_200)
        scene.reveal("Affiliate")
        if (name == "menu") return@shot
        scene.press("Affiliate")
        scene.settle(millis = 1_200)
        interact(scene) { english, inMalay -> if (malay) inMalay else english }
        scene.settle(millis = 900)
    }

    if (phone) picture("menu") else picture("page-end") { scene, _ -> scene.toTheEnd() }
    for (malay in listOf(false, true)) {
        val end = if (malay) "-malay" else ""
        picture("page$end", malay = malay)
        picture("earnings$end", malay = malay) { scene, say -> if (phone) scene.pressLast(say("Earnings", "Pendapatan")) else scene.pressNamed(say("Show all: Earnings", "Tunjukkan semua: Pendapatan")) }
        picture("convert$end", malay = malay) { scene, say -> scene.press(say("Convert to credit", "Tukar ke kredit")) }
        picture("cash-out$end", malay = malay) { scene, say ->
            scene.press(say("Cash out", "Tunaikan"))
            scene.settle(millis = 600)
            scene.press(say("Choose your bank", "Pilih bank anda"))
            scene.settle(millis = 600)
            scene.press("Maybank")
        }
        picture("customize$end", malay = malay) { scene, say -> scene.press(say("Customize", "Ubah suai")) }
    }
    picture("referrals") { scene, _ -> if (phone) scene.press("Your referrals") else scene.pressNamed("Show all: Your referrals") }
    if (phone) picture("cashouts") { scene, _ -> scene.press("Cashouts") }
    picture("empty", FakeAffiliate(availableCents = 0, empty = true, canAddCode = true))
    picture("below-zero-closed", FakeAffiliate(availableCents = -500, open = false))
    picture("unconfirmed") { scene, _ ->
        scene.press("Convert to credit")
        scene.settle(millis = 600)
        scene.pressLast("Convert")
    }
}
