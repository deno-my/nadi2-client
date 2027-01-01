package com.nadi2.client.data.apps

import com.nadi2.client.data.spaces.SpaceItem

/** What a plugin is. In this order the list shows them, but for a [CHANNEL], which stands among the apps. */
enum class PluginKind {
    APP,

    /** A chat app the bots can be messaged from. */
    CHANNEL,
    SKILL,
    SERVER,

    /** Something added as one that is more than a skill or a server, or that says no more than its name. */
    PLUGIN,
}

/** Where a plugin works. */
sealed interface PluginPlace {
    /** In every Space of the person's, and those made later. */
    data object AllSpaces : PluginPlace

    /** In these alone. */
    data class Spaces(val ids: List<String>) : PluginPlace

    /** In the Space that shows, where it was connected, and it cannot work anywhere else. */
    data object ThisSpace : PluginPlace

    /** Where the organization wants it. */
    data object Organization : PluginPlace
}

/** Which bots of the Space use a plugin: every one, those with [ids], or the one of a chat app, by its [name]. */
data class PluginBots(val every: Boolean, val ids: List<String> = emptyList(), val name: String? = null)

/** One line of the list. */
data class PluginRow(
    val key: String,
    /** Null until the Space it works in has said it. */
    val kind: PluginKind?,
    val name: String,
    val logo: String? = null,
    /** The catalog's app, for the picture the app has built in. */
    val appId: String? = null,
    /** The letters of a ready-made skill. */
    val mark: String? = null,
    /** How many skills came together, where they are one plugin. */
    val skills: Int = 1,
    /** Null while it is not known, and for one that does not work here. */
    val bots: PluginBots? = null,
    /** How it stands, when bots cannot use it until the person does something. */
    val needs: AccountStatus? = null,
    /** Null where the server does not say. */
    val place: PluginPlace? = null,
    /** What to name to the server to have it work elsewhere; null for what the person cannot move. */
    val item: SpaceItem? = null,
    /** The page it opens, an app's id, or `account:`, `skill:`, `more:` or `channel:` and an id. */
    val opens: String? = null,
    /** Only chosen bots use it, so that none has it in a Space it is added to. Null while that is not known. */
    val chosenBots: Boolean? = null,
    /** The ids of the skills and accounts it is, which all follow it. */
    val parts: List<String> = emptyList(),
    /** What its accounts are called, which a search finds too. */
    val accounts: List<String> = emptyList(),
) {
    /** Whether a search for [words] finds it. */
    fun matches(words: String): Boolean = name.contains(words, ignoreCase = true) || accounts.any { it.contains(words, ignoreCase = true) }

    /** Whether the skill or account [id] is this, or came with it. */
    fun has(id: String): Boolean = item?.id == id || id in parts
}

/** The plugins of the Space that shows, and the person's others. */
data class PluginList(val here: List<PluginRow>, val elsewhere: List<PluginRow>)

/** What works in another Space: its accounts and, where they were asked for, its skills. */
data class SpacePlugins(val accounts: List<AppAccount>, val skills: List<LibrarySkill>? = null)

/** The Spaces to ask what the plugins are that do not work in [spaceId], each with whether one is asked for its skills. */
fun List<SpaceItem>.spacesToAsk(spaceId: String): Map<String, Boolean> = filter { !it.worksIn(spaceId) && it.kind != SpaceItem.SKILL }
    .mapNotNull { item -> item.availability.spaceIds.firstOrNull()?.let { it to (item.kind == SpaceItem.PLUGIN) } }
    .groupBy({ it.first }, { it.second }).mapValues { (_, skills) -> skills.any { it } }

/**
 * Joins what the Space [spaceId] can use into one list. [items] are the person's own things in all
 * their Spaces; null on a server that does not say, where no line has a [PluginRow.place]. [bots] are
 * those of the Space, and [asked] is what other Spaces said of theirs.
 *
 * Skills and servers that came with a plugin follow it, so they are one line when there are several.
 */
fun pluginList(
    spaceId: String?,
    bots: Set<String>,
    apps: AppsState,
    skills: List<LibrarySkill>?,
    more: MoreAppsState = MoreAppsState(),
    channels: ChatChannels = ChatChannels(),
    items: List<SpaceItem>? = null,
    asked: Map<String, SpacePlugins> = emptyMap(),
): PluginList {
    val own = if (spaceId == null) null else items
    val here = own.orEmpty().filter { it.worksIn(spaceId!!) }
    val joined = PluginJoin(bots, apps, skills.orEmpty().filter { it.kind != LibrarySkill.BUILT_IN }, here, known = own != null, asked)
    val beyond = more.accounts.groupBy { it.appId }.mapNotNull { (appId, accounts) -> more.app(appId)?.let { beyond(it, accounts, known = own != null) } }
    val chats = channels.channels.mapNotNull { chat(it, channels, bots, known = own != null) }
    return PluginList((joined.rows() + beyond + chats).inOrder(), own.orEmpty().filter { !it.worksIn(spaceId!!) }.mapNotNull { joined.elsewhere(it) }.inOrder())
}

private fun List<PluginRow>.inOrder() = sortedWith(compareBy<PluginRow> { it.kind.order }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.key })

private val PluginKind?.order: Int get() = when (this) {
    PluginKind.APP, PluginKind.CHANNEL, null -> 0
    PluginKind.SKILL -> 1
    PluginKind.SERVER -> 2
    PluginKind.PLUGIN -> 3
}

private fun place(item: SpaceItem) = if (item.availability.allSpaces) PluginPlace.AllSpaces else PluginPlace.Spaces(item.availability.spaceIds)

/** An app beyond the catalog, which every bot has and which stays in the Space it was connected in. */
private fun beyond(app: MoreApp, accounts: List<MoreAppAccount>, known: Boolean) = PluginRow(
    "more:${app.id}", PluginKind.APP, app.name, app.logo, bots = PluginBots(every = true), needs = accounts.firstOrNull { !it.connected }?.status,
    place = if (!known) null else if (accounts.all { it.organization }) PluginPlace.Organization else PluginPlace.ThisSpace, opens = "more:${app.id}", accounts = accounts.map { it.name },
)

/**
 * A chat app that is linked, which is there for the bot it was linked to. The server answers those of
 * every Space, so where the list speaks of one only what is linked to a bot of it counts.
 */
private fun chat(channel: ChatChannel, all: ChatChannels, bots: Set<String>, known: Boolean): PluginRow? {
    val linked = (all.workspacesOf(channel.provider).map { it.botId to it.botName } + all.linksOf(channel.provider).map { it.botId to it.botName }).distinctBy { it.first }.filter { (id) -> !known || id in bots }
    if (linked.isEmpty()) return null
    return PluginRow(
        "channel:${channel.provider}", PluginKind.CHANNEL, channel.name, channel.logo,
        bots = PluginBots(every = false, linked.map { it.first }, linked.singleOrNull()?.second?.takeIf { it.isNotEmpty() }),
        place = PluginPlace.ThisSpace.takeIf { known }, opens = "channel:${channel.provider}",
    )
}

private class PluginJoin(
    private val bots: Set<String>,
    private val apps: AppsState,
    private val skills: List<LibrarySkill>,
    private val here: List<SpaceItem>,
    private val known: Boolean,
    private val asked: Map<String, SpacePlugins>,
) {
    private val servers = here.filter { it.kind == SpaceItem.MCP_SERVER }.associateBy { it.id }
    private val ownSkills = here.filter { it.kind == SpaceItem.SKILL }.associateBy { it.id }

    fun rows(): List<PluginRow> {
        val plugins = here.filter { it.kind == SpaceItem.PLUGIN }.map { it to partsOf(it, skills.filter { skill -> skill.id !in ownSkills }, apps.accounts.filter { account -> account.id !in servers }) }
        val parts = plugins.flatMap { (_, parts) -> parts.ids }.toSet()
        val accounts = apps.accounts.filter { it.id !in parts }
        // A server the answer of this Space does not have yet: it was added a moment ago.
        val late = servers.values.filter { item -> accounts.none { it.id == item.id } }.mapNotNull { item -> askedAccount(item.id)?.let { account(it, item).copy(bots = null, needs = null) } }
        return plugins.map { (item, parts) -> if (parts.ids.isEmpty()) unread(item) else plugin(item, parts) } +
            accounts.groupBy { if (apps.app(it.appId) == null) it.id else it.appId!! }.values.flatMap(::accounts) + late +
            skills.filter { it.id !in parts }.map { skill(it, ownSkills[it.id]) } +
            ownSkills.values.filter { item -> skills.none { it.id == item.id } }.map { PluginRow(it.id, PluginKind.SKILL, it.name, place = place(it), item = it) }
    }

    /** One line for an app's accounts, as those added later follow the first, or one for each that can be moved by itself. */
    private fun accounts(all: List<AppAccount>): List<PluginRow> {
        val movable = all.mapNotNull { account -> servers[account.id] }
        if (movable.size < 2) return listOf(account(all, movable.singleOrNull()))
        val (own, following) = all.partition { it.id in servers }
        return own.mapIndexed { at, account -> account(listOf(account) + if (at == 0) following else emptyList(), servers.getValue(account.id)).copy(name = servers.getValue(account.id).name) }
    }

    private fun account(one: AppAccount, item: SpaceItem?) = account(listOf(one), item)

    private fun account(all: List<AppAccount>, item: SpaceItem?): PluginRow {
        val first = all.first()
        val app = apps.app(first.appId)
        val opens = app?.id ?: "account:${first.id}"
        return PluginRow(
            item?.id ?: first.id, if (first.appId == null) PluginKind.SERVER else PluginKind.APP, app?.name ?: first.name, app?.logo, app?.id,
            bots = botsOf(all), needs = all.firstOrNull { it.needsYou }?.status,
            place = when {
                !known -> null
                item != null -> place(item)
                all.all { it.organization } -> PluginPlace.Organization
                all.all { it.kind == AccountKind.MICROSOFT || it.organization } -> PluginPlace.ThisSpace
                else -> null
            },
            item = item, opens = opens, chosenBots = item?.let { all.none { it.allBots } }, parts = all.map { it.id }, accounts = all.map { it.name },
        )
    }

    private fun botsOf(all: List<AppAccount>) = if (all.any { it.allBots }) PluginBots(every = true) else PluginBots(every = false, all.flatMap { it.botIds }.distinct())

    private fun skill(skill: LibrarySkill, item: SpaceItem?) = PluginRow(
        item?.id ?: skill.id, PluginKind.SKILL, skill.name, mark = skill.mark, bots = botsOfSkills(listOf(skill)),
        place = if (!known) null else if (skill.organization) PluginPlace.Organization else item?.let(::place), item = item, opens = "skill:${skill.id}", chosenBots = item?.let { false }, parts = listOf(skill.id),
    )

    private fun botsOfSkills(all: List<LibrarySkill>): PluginBots {
        val ids = all.flatMap { it.botIds }.distinct()
        return PluginBots(every = ids.containsAll(bots), ids)
    }

    /** A plugin whose skills and servers this Space has not said, as one that was added a moment ago. */
    private fun unread(item: SpaceItem) = elsewhere(item)!!.let { it.copy(kind = it.kind ?: PluginKind.PLUGIN) }

    private fun plugin(item: SpaceItem, parts: Parts): PluginRow {
        val single = parts.skills.singleOrNull()?.takeIf { parts.accounts.isEmpty() }
        if (single != null) return skill(single, item)
        if (parts.skills.isEmpty() && parts.accounts.size == 1) return account(parts.accounts, item).let { row ->
            // Its server is called "Plugin: server", which is not its name in the Spaces it is not in.
            row.copy(name = if (row.kind == PluginKind.SERVER) item.name else row.name, chosenBots = parts.accounts.none { it.allBots })
        }
        val bots = listOfNotNull(botsOfSkills(parts.skills).takeIf { parts.skills.isNotEmpty() }, botsOf(parts.accounts).takeIf { parts.accounts.isNotEmpty() })
        return PluginRow(
            item.id, if (parts.skills.isNotEmpty() && parts.accounts.isEmpty()) PluginKind.SKILL else PluginKind.PLUGIN, item.name, skills = parts.skills.size,
            bots = if (bots.isEmpty()) null else PluginBots(bots.any { it.every }, bots.flatMap { it.ids }.distinct()), needs = parts.accounts.firstOrNull { it.needsYou }?.status,
            place = place(item), item = item,
            opens = parts.skills.firstOrNull()?.let { "skill:${it.id}" } ?: parts.accounts.firstOrNull()?.let { account -> apps.app(account.appId)?.id ?: "account:${account.id}" },
            chosenBots = if (parts.accounts.isEmpty()) false.takeIf { parts.skills.isNotEmpty() } else parts.accounts.none { it.allBots }, parts = parts.ids, accounts = parts.accounts.map { it.name },
        )
    }

    /** One of the person's that does not work here, as far as the Spaces that were [asked] tell; null for one whose sign-in was never finished. */
    fun elsewhere(item: SpaceItem): PluginRow? {
        val from = asked[item.availability.spaceIds.firstOrNull()]
        val row = PluginRow(item.id, null, item.name, place = place(item), item = item)
        return when (item.kind) {
            SpaceItem.SKILL -> row.copy(kind = PluginKind.SKILL, chosenBots = false)
            SpaceItem.MCP_SERVER -> {
                val account = askedAccount(item.id) ?: apps.accounts.firstOrNull { it.id == item.id } ?: return row.takeIf { from == null }
                val app = apps.app(account.appId)
                row.copy(kind = if (account.appId == null) PluginKind.SERVER else PluginKind.APP, logo = app?.logo, appId = app?.id, chosenBots = !account.allBots)
            }
            else -> {
                val parts = partsOf(item, (from?.skills ?: return row) + skills, from.accounts + apps.accounts)
                val only = parts.skills.isNotEmpty() && parts.accounts.isEmpty()
                row.copy(
                    kind = if (only) PluginKind.SKILL else if (parts.skills.isEmpty() && parts.accounts.size == 1) PluginKind.SERVER else PluginKind.PLUGIN,
                    mark = parts.skills.singleOrNull()?.mark, skills = parts.skills.size, chosenBots = if (parts.accounts.isEmpty()) false.takeIf { only } else parts.accounts.none { it.allBots },
                )
            }
        }
    }

    private fun askedAccount(id: String) = asked.values.firstNotNullOfOrNull { space -> space.accounts.firstOrNull { it.id == id } }

    private class Parts(val skills: List<LibrarySkill>, val accounts: List<AppAccount>) {
        val ids get() = skills.map { it.id } + accounts.map { it.id }
    }

    /**
     * The skills and servers that came with a plugin. The server names no plugin on them, so they are
     * told by what it does say: a skill names those it came with and the address it is from, and a
     * server starts with the plugin's name. What fits no plugin, or two sets of skills, is left alone.
     */
    private fun partsOf(plugin: SpaceItem, skills: List<LibrarySkill>, accounts: List<AppAccount>): Parts {
        val name = plugin.name
        val sets = skills.filter { !it.organization && it.kind != LibrarySkill.YOURS && it.kind != LibrarySkill.BUILT_IN }.distinctBy { it.id }
            .groupBy { skill -> (skill.removesAlso + skill.name).map { it.lowercase() }.toSet() to skill.source?.url }
            .filter { (set, _) -> name.lowercase() in set.first || set.second?.substringBefore('#')?.trimEnd('/')?.substringAfterLast('/').equals(name, ignoreCase = true) }
        return Parts(sets.values.singleOrNull().orEmpty(), accounts.filter { !it.organization && it.name.startsWith("$name: ") }.distinctBy { it.id })
    }
}
