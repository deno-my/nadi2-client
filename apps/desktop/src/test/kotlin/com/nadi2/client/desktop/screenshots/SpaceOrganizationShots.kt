package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.desktop.fake.FakeBots
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeProviders
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart

/** One picture of [spaceOrganizationShots]. */
internal class SpaceOrganizationShot(val name: String, val malay: Boolean, val setup: () -> Unit, val interact: (ImageComposeScene) -> Unit, val content: @Composable () -> Unit)

/**
 * Settings, Organization and Cloud storage, a space several people share, who can use a bot, and the
 * card that asks before an email goes to a new address.
 */
internal fun spaceOrganizationShots(server: FakeNadi2Server, phone: Boolean, dark: Boolean, home: @Composable (HomeStart, Destination) -> Unit, shot: (SpaceOrganizationShot) -> Unit) {
    fun picture(
        name: String,
        first: Boolean = false,
        setup: () -> Unit = {},
        start: HomeStart = HomeStart(),
        destination: Destination = Destination.SETTINGS,
        interact: (ImageComposeScene, say: (String, String) -> String) -> Unit,
    ) {
        fun one(ms: Boolean) = shot(
            SpaceOrganizationShot(
                if (ms) "n4-$name-malay" else "n4-$name", ms,
                setup = {
                    server.organization.shown = true
                    server.organization.space = if (ms) "Kedai" else "Shop"
                    server.providers = FakeProviders()
                    setup()
                },
                interact = { scene ->
                    scene.settle(millis = 1_000)
                    interact(scene) { en, malay -> if (ms) malay else en }
                    scene.settle(millis = 900)
                },
            ) { home(start, destination) },
        )
        if (!dark || first) one(ms = false)
        if (!dark && first) one(ms = true)
    }

    fun organization(name: String, first: Boolean = false, setup: () -> Unit = {}, then: (ImageComposeScene, (String, String) -> String) -> Unit = { _, _ -> }) = picture(name, first, setup) { scene, say ->
        scene.press(say("People and sharing", "Orang dan perkongsian"))
        scene.settle(millis = 700)
        then(scene, say)
    }
    organization("1a-organization", first = true)
    organization("1b-organization-members") { scene, _ -> scene.press("Members") }
    if (phone) organization("1b2-organization-invite") { scene, _ ->
        scene.press("Members")
        scene.press("Invite people")
    }
    organization("1b3-organization-invitation-menu", first = true) { scene, say ->
        scene.press(say("Members", "Ahli"))
        scene.pressNamed("jo@kopiutara.example")
    }
    organization("1c-organization-member") { scene, _ ->
        scene.press("Members")
        scene.press("Daniel Tan")
    }
    organization("1c2-organization-budget") { scene, _ ->
        scene.press("Members")
        scene.press("Daniel Tan")
        scene.press("Monthly budget")
    }
    organization("1d-organization-models") { scene, _ -> scene.press("Models") }
    organization("1e-organization-vault") { scene, _ -> scene.press("Vault") }
    organization("1f-organization-vault-login") { scene, _ ->
        scene.press("Vault")
        scene.press("Kopi Utara shop")
    }
    organization("1f2-organization-sign-in") { scene, _ ->
        scene.press("Vault")
        scene.press("Kopi Utara shop")
        scene.press("Sign in again")
    }
    organization("1g-organization-integrations") { scene, _ -> scene.press("Integrations") }
    organization("1h-organization-domains") { scene, _ ->
        scene.press("Members")
        scene.press(if (phone) "kopiutara.example" else "Edit")
    }
    organization("1i-organization-as-member", setup = { server.organization.role = "member" })
    organization("1i2-organization-members-as-member", setup = { server.organization.role = "member" }) { scene, _ -> scene.press("Members") }

    fun space(name: String, first: Boolean = false, setup: () -> Unit = {}, then: (ImageComposeScene, (String, String) -> String) -> Unit = { _, _ -> }) = picture(name, first, setup, destination = Destination.SPACE_SETTINGS) { scene, say ->
        scene.pressNamed(say("Shop", "Kedai"))
        scene.settle(millis = 900)
        then(scene, say)
    }
    space("2a-space-settings", first = true)
    space("2b-space-settings-more") { scene, _ -> scene.press("Rules") }
    space("2b2-space-settings-end") { scene, _ -> scene.press("Memory") }
    space("2b3-space-tools") { scene, _ ->
        scene.press("General")
        scene.press("Limit tools")
    }
    space("2b4a-space-member-menu", first = true) { scene, say ->
        scene.press(say("Members", "Ahli"))
        scene.pressNamed(say("More for Daniel Tan", "Lagi untuk Daniel Tan"))
    }
    space("2b4-space-remove") { scene, _ ->
        scene.press("Members")
        scene.pressNamed("More for Daniel Tan")
        scene.press("Remove from Space")
    }
    space("2b6-space-voice", first = true, setup = { server.voice.reset(); server.voice.ofSpace = "xai" }) { scene, say -> scene.press(say("Voice", "Suara")) }
    space("2b5-space-as-member", setup = { server.organization.role = "member" })

    val profile = HomeStart(chatWithBot = FakeBots.TRAVEL, profileOfBot = FakeBots.TRAVEL)
    fun access(name: String, first: Boolean = false, opens: Boolean = true, setup: () -> Unit = {}) = picture(
        name, first, start = profile, destination = Destination.CHATS,
        setup = {
            server.organization.firstIsShared = true
            setup()
            server.bots.computeIfPresent(FakeBots.TRAVEL) { _, bot -> bot.copy(settings = bot.settings + ("canManageAccess" to "true") + ("computerMode" to if (server.organization.cannotRestrict == null) "\"dedicated\"" else "\"team\"")) }
        },
    ) { scene, say ->
        val row = say("Who can use it", "Siapa boleh guna")
        if (opens) scene.press(row) else scene.reveal(row)
    }
    access("2c-bot-access-row", opens = false, setup = { server.organization.selected = true })
    access("2d-bot-access", first = true, setup = { server.organization.selected = true })
    access("2e-bot-access-team-computer", setup = { server.organization.cannotRestrict = "team_computer" })

    fun storage(name: String, first: Boolean = false, then: (ImageComposeScene) -> Unit = {}) = picture(name, first) { scene, say ->
        scene.press(say("Cloud storage", "Storan awan"))
        scene.settle(millis = 700)
        then(scene)
    }
    storage("3a-cloud-storage", first = true)
    storage("3b-cloud-storage-more") { scene -> scene.reveal("Largest files") }

    picture("4a-email-card", first = true, start = HomeStart(chatWithBot = FakeBots.NADI), destination = Destination.CHATS, setup = { server.thread = EMAIL_CARD.json() }) { _, _ -> }
    picture("4b-short-replies") { scene, _ ->
        scene.press("General")
        scene.settle(millis = 700)
        scene.reveal("Short replies in new chats")
    }
}

/** An email to one address the bot has written to before and two it has not. */
private val EMAIL_CARD = CardScreen(
    FakeBots.NADI, "Send Mei the order for Saturday.",
    listOf(
        """{"kind":"ask","text":"Allow Gmail send email?","approvalEffectId":"e","actions":[{"id":"allow","label":"Allow once"},{"id":"always","label":"Allow recipients for this bot"},{"id":"deny","label":"Deny"}],
            "detail":"Order for Saturday\n\nHi Mei,\n\nPlease send 12 kg of the house blend and 4 kg of decaf to the shop on Saturday before 9.\n\nThe invoice goes to Daniel.\n\nThank you,\nAina","detailFormat":"text",
            "emailEnvelope":{"to":["mei@beans.example"],"cc":["daniel@kopiutara.example","accounts@beans.example"]},"emailRecipients":["mei@beans.example","accounts@beans.example"]}""",
    ),
)
