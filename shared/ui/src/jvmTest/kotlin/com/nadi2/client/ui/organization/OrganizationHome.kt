package com.nadi2.client.ui.organization

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.ui.Destination
import com.nadi2.client.ui.FakeHome
import com.nadi2.client.ui.PlanSale
import com.nadi2.client.ui.theme.Nadi2FormFactor

/** The app on a made-up server where the person is [role] in the organization Bakery. */
internal class OrganizationHome(private val role: String, without: Set<ServerRoute> = emptySet(), private val guest: Boolean = false) {
    val home = FakeHome(without)
    private val manages = role != "member"

    /** The budget of Daniel in cents, as it was last saved. */
    var budget: String = "3000"
    var bots: String = "\"a\""
    var signedIn = false

    init {
        home.answer(
            "/organizations",
            """{"activeOrganizationId":"o1","canCreateOrganization":${!guest},"organizations":[{"id":"o1","name":"Bakery","defaultSpaceId":"home","spaceIds":["home"],"canManage":${role == "owner"},"role":"$role","memberCount":4}]}""",
        )
        home.answers["/organizations/o1/members"] = { 200 to people() }
        home.answers["/organizations/o1/members/u2/budget"] = { body ->
            budget = body.substringAfter("\"budgetCents\":").substringBefore('}')
            200 to OK
        }
        home.answer("/organizations/o1/members/u2/role", OK)
        home.answer("/organizations/o1/members/u2/remove", OK)
        home.answer("/organizations/o1/invitations", """{"failed":["bad@example.com"],"manual":[{"email":"jo@example.com","url":"https://example.test/join/9"}]}""")
        home.answer("/organizations/o1/models", """{"connections":[{"id":"c1","provider":"openai","modelId":"gpt-big","label":"House model"}],"canManage":true}""")
        home.answers["/organizations/o1/vault"] = {
            200 to """{"signInAvailable":true,"agents":[{"id":"a","name":"Writer","spaceName":"Home"},{"id":"b","name":"Researcher","spaceName":"Home"}],"logins":[${login()}]}"""
        }
        home.answers["/organizations/o1/vault/l1/bots"] = { body ->
            bots = body.substringAfter("\"botIds\":[").substringBefore(']')
            200 to login()
        }
        home.answers["/organizations/o1/vault/l1/sign-in"] = {
            signedIn = true
            200 to login()
        }
        home.answer("/organizations/o1/apps", """[{"kind":"app","name":"Notion","connectedMembers":3},{"kind":"mcp","name":null,"connectedMembers":1,"shared":true}]""")
        home.answer("/storage-usage", STORAGE)
    }

    private fun login() = """{"id":"l1","origin":"https://shop.example.com","name":"Supplier shop","botIds":[$bots],"hasSession":$signedIn}"""

    private fun people(): String {
        fun usage(cents: String, used: Double) = ""","monthlyUsage":{"editable":$manages,"calls":1200,"tokens":3400000,"missingTokens":2,"measuredUsd":10.5,"estimatedUsd":1.5,"unpriced":3,"settledUsd":$used,"reservedUsd":0,"budgetCents":$cents}"""
        // As the server does: a member sees no guest, no invitation and no one's use but none.
        val more = if (manages) ""","manageable":true,"roleChangeable":${role == "owner"}${usage(budget, 12.0)}""" else ""
        val members = listOfNotNull(
            """{"userId":"u1","name":"Aina","email":"aina@example.com","role":"owner"${if (manages) usage("null", 4.0) else ""}}""",
            """{"userId":"u2","name":"Daniel Tan","email":"daniel@example.com","role":"member"$more}""",
            """{"userId":"u3","name":"Siti","email":"siti@example.com","role":"admin"}""",
            """{"userId":"u4","name":"Jo","email":"jo@else.org","role":"member","guest":true,"manageable":true}""".takeIf { manages },
        )
        val invitations = if (manages) """{"id":"i1","email":"mei@example.com","url":"https://example.test/join/1","expiresAt":"2027-01-05T00:00:00Z"}""" else ""
        return """{"members":[${members.joinToString(",")}],"invitations":[$invitations],"canManage":$manages,"allowedDomains":["example.com"]}"""
    }

    fun section(form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, name: String = "People and sharing", test: ComposeUiTest.() -> Unit) = home.open(form, chat = null, shown = name, destination = Destination.SETTINGS, sale = if (form == Nadi2FormFactor.DESKTOP) PlanSale.Browser else PlanSale.None) {
        press(name)
        test()
    }

    companion object {
        const val OK = """{"ok":true}"""
        const val STORAGE = """{"files":{"bytes":3221225472,"count":120},"computers":{"bytes":19327352832,"count":1},
            "bots":[{"bot":{"id":"a","name":"Writer"},"owner":"bot","space":{"id":"home","name":"Home"},"fileBytes":2147483648,"computer":{"kind":"shared","bytes":null},"totalBytes":2147483648},
              {"bot":null,"owner":"deleted-bots","space":{"id":"home","name":"Home"},"fileBytes":1073741824,"computer":{"kind":"none"},"totalBytes":1073741824}],
            "computerList":[{"id":"c1","scope":"team","botName":null,"personName":null,"spaceName":"Home","bytes":19327352832,"savedAt":"2026-12-25T01:00:00.000Z"}],
            "largestFiles":[{"id":"f1","kind":"artifact","name":"menu.pdf","botName":"Writer","spaceName":"Home","bytes":524288000}]}"""
    }
}

/** Turns the switch beside [title], which is a thing of its own. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.flip(title: String) {
    runCatching { onAllNodesWithText(title).onLast().performScrollTo() }
    val beside = onAllNodesWithText(title).onLast().fetchSemanticsNode().boundsInRoot.center.y
    val all = onAllNodes(isToggleable())
    all[all.fetchSemanticsNodes().indexOfFirst { beside in it.boundsInRoot.top..it.boundsInRoot.bottom }].performClick()
    waitForIdle()
}

/** Presses the first [text], or the [last], wherever it is on the page; a question over it does not scroll. */
@OptIn(ExperimentalTestApi::class)
internal fun ComposeUiTest.press(text: String, last: Boolean = false) {
    val all = onAllNodesWithText(text)
    val node = if (last) all.onLast() else all.onFirst()
    runCatching { node.performScrollTo() }
    node.performClick()
    waitForIdle()
}
