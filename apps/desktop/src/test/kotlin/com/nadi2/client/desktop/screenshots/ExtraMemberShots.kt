package com.nadi2.client.desktop.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import com.nadi2.client.desktop.fake.FakeNadi2Server
import com.nadi2.client.desktop.fake.FakeProviders
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.HomeStart

/** Settings, Organization, Members of a plan that decides about extra members: who looks, how it is billed, and the questions before the bill changes. */
internal fun extraMemberShots(server: FakeNadi2Server, phone: Boolean, home: @Composable (HomeStart, Destination) -> Unit, shot: (SpaceOrganizationShot) -> Unit) {
    fun picture(name: String, plan: String?, role: String = "owner", then: (ImageComposeScene, (String, String) -> String) -> Unit = { _, _ -> }) {
        for (ms in listOf(false, true)) shot(
            SpaceOrganizationShot(
                if (ms) "extra-members-$name-malay" else "extra-members-$name", ms,
                setup = {
                    server.organization.shown = true
                    server.organization.plan = plan
                    server.organization.role = role
                    server.providers = FakeProviders()
                },
                interact = { scene ->
                    val say = { en: String, malay: String -> if (ms) malay else en }
                    scene.settle(millis = 1_000)
                    scene.press(say("People and sharing", "Orang dan perkongsian"))
                    scene.settle(millis = 700)
                    scene.press(say("Members", "Ahli"))
                    scene.settle(millis = 500)
                    then(scene, say)
                    scene.settle(millis = 900)
                },
            ) { home(HomeStart(), Destination.SETTINGS) },
        )
    }
    picture("1-owner", "pro")
    picture("4-apple", "apple")
    picture("5-starter", "starter")
    picture("7-admin", "pro", role = "admin")
    picture("8-member", "pro", role = "member")
    picture("9-off", null)
    if (phone) return picture("6-person", "pro") { scene, _ -> scene.press("Daniel Tan") }
    picture("4b-google", "google")
    val three = listOf("farah@kopiutara.example", "kumar@kopiutara.example", "lim@kopiutara.example")
    for ((name, count) in listOf("2-invite" to 2, "2b-invite-one" to 1, "2c-invite-three" to 3)) picture(name, "pro") { scene, say ->
        scene.typeInto(say("Email addresses", "Alamat e-mel"), three.take(count).joinToString(", "))
        scene.press(say("Invite", "Jemput"))
        scene.settle(millis = 700)
    }
    for ((name, person) in listOf("3-remove" to "Mei Lin Wong", "3b-remove-guest" to "Siti Hajar")) picture(name, "pro") { scene, say ->
        scene.pressNamed(say("More for $person", "Lagi untuk $person"))
        scene.press(say("Remove from organization", "Keluarkan daripada organisasi"))
    }
}
