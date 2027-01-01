package com.nadi2.client.data.apps

import com.nadi2.client.data.spaces.SpaceItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PluginListTest {
    private val catalog = AppCatalog(apps = listOf(CatalogApp("github", "GitHub", "engineering"), CatalogApp("notion", "Notion", "productivity"), CatalogApp("outlook", "Outlook", "productivity")))

    private fun account(id: String, app: String?, name: String = "Work", all: Boolean = true, bots: List<String> = emptyList(), status: AccountStatus = AccountStatus.CONNECTED, kind: AccountKind = AccountKind.SIGN_IN, organization: Boolean = false) =
        AppAccount(id, app, name, status, allBots = all, botIds = bots, kind = kind, canManage = !organization, organization = organization)

    private fun server(id: String, name: String, vararg spaces: String) = item(SpaceItem.MCP_SERVER, id, name, *spaces)

    /** In [spaces], or in all of them when there are none. */
    private fun item(kind: String, id: String, name: String, vararg spaces: String) = SpaceItem(kind, id, name, SpaceItem.Availability(spaces.isEmpty(), spaces.toList()))

    private fun skill(id: String, name: String, kind: String = LibrarySkill.YOURS, bots: List<String> = listOf("b1", "b2"), also: List<String> = emptyList(), from: String? = null, organization: Boolean = false) =
        LibrarySkill(id, name, kind = kind, botIds = bots, removesAlso = also, source = from?.let { SkillSource(it, "https://github.com/$it") }, organization = organization)

    private fun list(accounts: List<AppAccount> = emptyList(), skills: List<LibrarySkill> = emptyList(), items: List<SpaceItem>? = emptyList(), more: MoreAppsState = MoreAppsState(), channels: ChatChannels = ChatChannels(), asked: Map<String, SpacePlugins> = emptyMap(), bots: Set<String> = setOf("b1", "b2")) =
        pluginList("work", bots, AppsState(catalog, accounts, accountsRead = true), skills, more, channels, items, asked)

    @Test
    fun appsComeFirstThenSkillsThenServersEachByName() {
        val list = list(
            listOf(account("m1", null, "Stock"), account("m2", "notion"), account("m3", "github")), listOf(skill("k1", "quote-writer"), skill("k2", "Brand")),
            listOf(server("m1", "Stock"), server("m2", "Notion"), server("m3", "GitHub", "work", "home"), item(SpaceItem.SKILL, "k1", "quote-writer", "work"), item(SpaceItem.SKILL, "k2", "Brand")),
        )
        assertEquals(listOf("GitHub", "Notion", "Brand", "quote-writer", "Stock"), list.here.map { it.name })
        assertEquals(listOf(PluginKind.APP, PluginKind.APP, PluginKind.SKILL, PluginKind.SKILL, PluginKind.SERVER), list.here.map { it.kind })
        assertEquals(listOf(PluginPlace.Spaces(listOf("work", "home")), PluginPlace.AllSpaces, PluginPlace.AllSpaces, PluginPlace.Spaces(listOf("work")), PluginPlace.AllSpaces), list.here.map { it.place })
        assertEquals(listOf("github", "notion", "skill:k2", "skill:k1", "account:m1"), list.here.map { it.opens })
        assertTrue(list.elsewhere.isEmpty())
    }

    @Test
    fun whatDoesNotWorkHereIsApartAndTakesItsKindFromTheSpaceItIsIn() {
        val items = listOf(server("m1", "GitHub", "home"), server("m2", "Stock", "home"), item(SpaceItem.SKILL, "k1", "quote-writer", "home"), server("m3", "Notion"))
        val first = list(listOf(account("m3", "notion")), items = items)
        assertEquals(listOf("Notion"), first.here.map { it.name })
        assertEquals(listOf("GitHub" to null, "Stock" to null, "quote-writer" to PluginKind.SKILL), first.elsewhere.map { it.name to it.kind })
        assertEquals(listOf(true, true, false), first.elsewhere.map { it.botsPerSpace })
        assertEquals(mapOf("home" to false), items.spacesToAsk("work"))

        val then = list(listOf(account("m3", "notion")), items = items, asked = mapOf("home" to SpacePlugins(listOf(account("m1", "github", all = false, bots = listOf("h1")), account("m2", null, "Stock")))))
        assertEquals(listOf("GitHub" to PluginKind.APP, "quote-writer" to PluginKind.SKILL, "Stock" to PluginKind.SERVER), then.elsewhere.map { it.name to it.kind })
        assertEquals(listOf(true, false, true), then.elsewhere.map { it.botsPerSpace })
        assertEquals("github", then.elsewhere[0].appId)
    }

    @Test
    fun anAppWhoseSignInWasNeverFinishedIsNotListed() {
        val items = listOf(server("m1", "GitHub", "home"), server("m2", "Notion"))
        val list = list(items = items, asked = mapOf("home" to SpacePlugins(emptyList())))
        assertTrue(list.here.isEmpty())
        assertTrue(list.elsewhere.isEmpty())
    }

    @Test
    fun oneThatCannotBeMovedSaysWhereItWorksAndHasNothingToMove() {
        val list = list(
            listOf(account("c1", "outlook", kind = AccountKind.MICROSOFT), account("o1", null, "Company wiki", organization = true)), listOf(skill("k9", "house", organization = true)), emptyList(),
            more = MoreAppsState(accounts = listOf(MoreAppAccount("x1", "composio:sheets", "Aina")), connected = listOf(MoreApp("composio:sheets", "Sheets"))),
        )
        assertEquals(listOf("Outlook" to PluginPlace.ThisSpace, "Sheets" to PluginPlace.ThisSpace, "house" to PluginPlace.Organization, "Company wiki" to PluginPlace.Organization), list.here.map { it.name to it.place })
        assertTrue(list.here.all { it.item == null })
        assertEquals("more:composio:sheets", list.here[1].opens)
    }

    @Test
    fun aServerThatDoesNotSayHasNoPlacesAndNothingElsewhere() {
        val list = list(listOf(account("m1", "github"), account("c1", "outlook", kind = AccountKind.MICROSOFT)), listOf(skill("k1", "notes")), items = null)
        assertEquals(listOf("GitHub", "Outlook", "notes"), list.here.map { it.name })
        assertTrue(list.here.all { it.place == null && it.item == null })
        assertTrue(list.elsewhere.isEmpty())
    }

    @Test
    fun accountsOfOneAppAreOneLineUntilEachCanBeMoved() {
        val second = account("m2", "notion", "Personal", all = false, bots = listOf("b2"))
        val one = list(listOf(account("m1", "notion", all = false, bots = listOf("b1")), second.copy(status = AccountStatus.NEEDS_SIGN_IN)), items = listOf(server("m1", "Notion"))).here.single()
        assertEquals(listOf("b1", "b2"), one.bots?.ids)
        assertEquals(AccountStatus.NEEDS_SIGN_IN, one.needs)
        val two = list(listOf(account("m1", "notion"), second), items = listOf(server("m1", "Notion"), server("m2", "Notion 2", "work")))
        assertEquals(listOf("Notion" to PluginPlace.AllSpaces, "Notion 2" to PluginPlace.Spaces(listOf("work"))), two.here.map { it.name to it.place })
        assertEquals(listOf("notion", "notion"), two.here.map { it.opens })
    }

    @Test
    fun aSkillThatCameAsAPluginIsMovedAsThePlugin() {
        val pdf = item(SpaceItem.PLUGIN, "p1", "pdf", "work")
        val row = list(skills = listOf(skill("k7", "pdf", LibrarySkill.READY_MADE, from = "o/skills/pdf")), items = listOf(pdf)).here.single()
        assertEquals(Triple(PluginKind.SKILL, pdf, "skill:k7"), Triple(row.kind, row.item, row.opens))
        // The person's own skill of that name is not the plugin's.
        val own = list(skills = listOf(skill("k1", "pdf")), items = listOf(pdf, item(SpaceItem.SKILL, "k1", "pdf"))).here
        assertEquals(listOf("k1", "p1"), own.map { it.item?.id })
        assertEquals(PluginKind.PLUGIN, own.last().kind)
    }

    @Test
    fun whatCameTogetherIsOneLine() {
        val pack = item(SpaceItem.PLUGIN, "p1", "office-pack")
        val skills = listOf(skill("k1", "menus", LibrarySkill.IMPORTED, also = listOf("rota"), from = "o/office-pack"), skill("k2", "rota", LibrarySkill.IMPORTED, bots = listOf("b1"), also = listOf("menus"), from = "o/office-pack"))
        val row = list(skills = skills, items = listOf(pack)).here.single()
        assertEquals("office-pack" to 2, row.name to row.skills)
        assertEquals(PluginKind.SKILL, row.kind)
        assertTrue(row.bots!!.every)
        // With a server of its own it is more than its skills, and the server is no line of its own.
        val both = list(listOf(account("m9", null, "office-pack: Stock", all = false, bots = listOf("b2"), status = AccountStatus.NOT_WORKING)), skills, listOf(pack)).here.single()
        assertEquals(PluginKind.PLUGIN to AccountStatus.NOT_WORKING, both.kind to both.needs)
        assertEquals(listOf(false, true), listOf(row.botsPerSpace, both.botsPerSpace))
    }

    @Test
    fun aPluginWithOneServerHasOneNameHereAndElsewhere() {
        val its = account("m9", null, "desk: tools")
        val here = list(listOf(its), items = listOf(item(SpaceItem.PLUGIN, "p1", "desk", "work"))).here.single()
        val elsewhere = list(items = listOf(item(SpaceItem.PLUGIN, "p1", "desk", "home")), asked = mapOf("home" to SpacePlugins(listOf(its), emptyList()))).elsewhere.single()
        assertEquals(listOf("desk", "desk"), listOf(here.name, elsewhere.name))
        assertEquals(listOf(PluginKind.SERVER, PluginKind.SERVER), listOf(here.kind, elsewhere.kind))
        assertTrue(here.matches("tools"), "a search still finds the server")
    }

    @Test
    fun aPluginElsewhereIsToldByTheSkillsOfItsSpace() {
        val items = listOf(item(SpaceItem.PLUGIN, "p1", "pdf", "home"))
        assertEquals(mapOf("home" to true), items.spacesToAsk("work"))
        val unasked = list(items = items).elsewhere.single()
        assertNull(unasked.kind)
        assertNull(unasked.botsPerSpace, "not known yet")
        val row = list(items = items, asked = mapOf("home" to SpacePlugins(emptyList(), listOf(skill("k7", "pdf", LibrarySkill.READY_MADE))))).elsewhere.single()
        assertEquals(PluginKind.SKILL to false, row.kind to row.botsPerSpace)
    }

    @Test
    fun builtInSkillsAreNotListedAndASkillForNoBotSaysSo() {
        val list = list(skills = listOf(skill("k0", "browse", LibrarySkill.BUILT_IN), skill("k1", "notes", bots = emptyList()), skill("k2", "quotes", bots = listOf("b2"))), items = listOf(item(SpaceItem.SKILL, "k1", "notes"), item(SpaceItem.SKILL, "k2", "quotes")))
        assertEquals(listOf(PluginBots(false, emptyList()), PluginBots(false, listOf("b2"))), list.here.map { it.bots })
    }

    @Test
    fun aChatAppStandsAmongTheAppsWithItsBot() {
        val channels = ChatChannels(listOf(ChatChannel("telegram", "Telegram", linked = true), ChatChannel("slack", "Slack")), links = listOf(ChannelLink("i1", "telegram", "@aina", "b2", "Writer")))
        val row = list(channels = channels).here.single()
        assertEquals(Triple(PluginKind.CHANNEL, PluginPlace.ThisSpace, "Writer"), Triple(row.kind, row.place, row.bots?.name))
        assertEquals(emptyList(), list(channels = channels, bots = setOf("other")).here, "its bot is in another Space")
        assertNull(list(channels = channels, bots = setOf("other"), items = null).here.single().place, "a server that does not say where")
    }
}
