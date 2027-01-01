package com.nadi2.client.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.apps.AppAccount
import com.nadi2.client.data.apps.AppsStore
import com.nadi2.client.data.apps.BotAccess
import com.nadi2.client.data.apps.CatalogApp
import com.nadi2.client.data.apps.ChannelLink
import com.nadi2.client.data.apps.ChannelWorkspace
import com.nadi2.client.data.apps.ChatChannel
import com.nadi2.client.data.apps.ChatChannelsStore
import com.nadi2.client.data.apps.ConnectOutcome
import com.nadi2.client.data.apps.LoopbackReturn
import com.nadi2.client.data.apps.MoreApp
import com.nadi2.client.data.apps.MoreAppAccount
import com.nadi2.client.data.apps.MoreAppsStore
import com.nadi2.client.data.apps.PluginRow
import com.nadi2.client.data.apps.ServerAccess
import com.nadi2.client.data.apps.ServerClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The views of App Connect; [CONNECTED] has everything that was added, [SKILLS] is only on a server that takes them from an app, and [MORE] on one that offers more apps. */
enum class AppsTab { ALL, CONNECTED, SKILLS, MORE }

/** What "Add custom" adds. */
enum class AddCustom { SERVER, SKILL_FROM_GITHUB, SKILL }

/** A line App Connect shows for a moment. */
sealed interface AppsToast {
    /** [botName] is set when the app was connected for one bot. */
    data class Connected(val appName: String, val botName: String? = null) : AppsToast

    data class Working(val accountName: String) : AppsToast
}

/** What this device does with pages outside the app. */
class ConnectPages(
    /** Opens a page in the system browser, and answers whether it could. */
    val open: (url: String) -> Boolean = { false },
    /** How a page that adds a chat workspace comes back; null where one cannot be added. */
    val loopback: LoopbackReturn? = null,
)

/**
 * App Connect for the signed-in person: the catalog and their accounts ([store]), and what the
 * page shows: the tab, a category's See all, the open app, and the bot it was opened for. Work
 * outlives the page that asked for it, so a sign-in in progress still finishes.
 */
class AppsViewModel(
    val store: AppsStore,
    /** Where the work runs; the view model's own scope unless a test gives one. */
    scope: CoroutineScope? = null,
    pages: ConnectPages = ConnectPages(),
    /** How to know in which Spaces a plugin works; null where nothing is said of them. */
    spaces: PluginSpaces? = null,
) : ViewModel() {
    private val work: CoroutineScope = scope ?: viewModelScope
    val state = store.state

    /** The apps beyond the catalog. */
    val more = MoreAppsStore(store.api.more, store.client, pages.open)

    /** The chat apps the bots can be messaged from. */
    val channels = ChatChannelsStore(store.api.channels, pages.loopback)
    val skills = SkillsModel(store.api.skills, work)

    /** In which Spaces the person's plugins work. */
    val places = PluginPlaces(spaces, work, readAgain = { work.launch { readAll() } }, onLeft = { closes(it) })

    private val mutableTab = MutableStateFlow(AppsTab.ALL)
    val tab: StateFlow<AppsTab> = mutableTab.asStateFlow()

    private val mutableCategory = MutableStateFlow<String?>(null)

    /** The category whose See all is open. */
    val category: StateFlow<String?> = mutableCategory.asStateFlow()

    private val mutableOpen = MutableStateFlow<String?>(null)

    /**
     * The app shown: by catalog id, `account:<id>` for a custom server, `more:<id>` for an app
     * beyond the catalog, or `channel:<provider>` for a chat app.
     */
    val open: StateFlow<String?> = mutableOpen.asStateFlow()

    /** The app [open] was opened from, to go back to. */
    private var openedFrom: String? = null

    private val mutableForOrganization = MutableStateFlow(false)

    /** The next account of an app beyond the catalog is for the whole organization. */
    val forOrganization: StateFlow<Boolean> = mutableForOrganization.asStateFlow()

    fun forOrganization(on: Boolean) {
        mutableForOrganization.value = on
    }

    private val mutableForBot = MutableStateFlow<Pair<String, String>?>(null)

    /** The bot (id and name) App Connect was opened for, from its apps page; a connect gives it the new account. */
    val forBot: StateFlow<Pair<String, String>?> = mutableForBot.asStateFlow()

    private val mutablePicker = MutableStateFlow<String?>(null)

    /** The account whose bots are being chosen, opened after "Add another account". */
    val picker: StateFlow<String?> = mutablePicker.asStateFlow()

    private val mutableClientFor = MutableStateFlow<String?>(null)

    /** The account whose service now asks for a client, to open its form. */
    val clientFor: StateFlow<String?> = mutableClientFor.asStateFlow()

    private val mutableAdding = MutableStateFlow<AddCustom?>(null)

    /** The form of something of the person's own that is open. */
    val adding: StateFlow<AddCustom?> = mutableAdding.asStateFlow()

    fun add(kind: AddCustom?) {
        mutableAdding.value = kind
    }

    private val mutableMissedSkills = MutableStateFlow<Map<String, List<String>>>(emptyMap())

    /** The skills that come with an app and could not be added, by the app's id. */
    val missedSkills: StateFlow<Map<String, List<String>>> = mutableMissedSkills.asStateFlow()

    private val mutableToast = MutableStateFlow<AppsToast?>(null)
    val toast: StateFlow<AppsToast?> = mutableToast.asStateFlow()

    private val mutableBusy = MutableStateFlow(false)

    /** A connect, sign-in or key is on its way. */
    val busy: StateFlow<Boolean> = mutableBusy.asStateFlow()

    private var connecting: Job? = null

    fun refresh() {
        read = true
        work.launch { readAll() }
        places.reload()
        work.launch { more.refresh() }
        work.launch { channels.refresh() }
    }

    /** Closes the page of a plugin that no longer works in the Space that shows. */
    private fun closes(left: PluginRow) {
        val key = open.value ?: return
        if (key == left.opens || listOf(ACCOUNT_PREFIX, SKILL_PREFIX).any { key.startsWith(it) && left.has(key.removePrefix(it)) }) open(null)
    }

    private suspend fun readAll() {
        store.refresh()
        if (state.value.takesServers) skills.load()
    }

    private var searching: Job? = null

    /** Searches the apps beyond the catalog, which the server does, once the person stops typing. */
    fun search(query: String) {
        searching?.cancel()
        searching = work.launch {
            if (query.isNotBlank()) delay(SEARCH_AFTER_MS)
            more.search(query)
        }
    }

    fun readMore() {
        work.launch { more.readMore() }
    }

    private var read = false

    /** Reads the catalog and accounts once, for a chat card or a bot's profile shown before App Connect. */
    fun readOnce() {
        if (!read) refresh()
    }

    fun showTab(tab: AppsTab) {
        mutableTab.value = tab
        mutableCategory.value = null
    }

    fun showCategory(id: String?) {
        mutableCategory.value = id
    }

    fun open(appId: String?) {
        openedFrom = null
        show(appId)
    }

    private fun show(key: String?) {
        if (key != mutableOpen.value) {
            mutableForOrganization.value = false
            channels.stopLinking()
        }
        mutableOpen.value = key
        if (key == null) mutablePicker.value = null
    }

    fun openMore(app: MoreApp) {
        more.keep(app)
        open("$MORE_PREFIX${app.id}")
        if (more.state.value.accountsOf(app.id).isNotEmpty()) readTools(app.id)
    }

    /** Opens one of the Added list by what it [key]s. */
    fun openPlugin(key: String) {
        val beyond = if (key.startsWith(MORE_PREFIX)) more.state.value.app(key.removePrefix(MORE_PREFIX)) else null
        if (beyond != null) openMore(beyond) else open(key)
    }

    /** Opens a chat app's page over the app shown, which going back shows again. */
    fun openChannelFromApp(provider: String) {
        val from = mutableOpen.value
        show("$CHANNEL_PREFIX$provider")
        openedFrom = from
    }

    fun openChannel(provider: String) = open("$CHANNEL_PREFIX$provider")

    /** Closes the app shown, or goes back to the one it was opened from. */
    fun back() = open(openedFrom)

    fun readTools(appId: String) {
        work.launch { more.readTools(appId) }
    }

    fun openAccount(account: AppAccount) = open(account.appId?.takeIf { state.value.app(it) != null } ?: "$ACCOUNT_PREFIX${account.id}")

    /** Opens App Connect for one bot, or for every bot again with null. */
    fun forBot(bot: Pair<String, String>?) {
        mutableForBot.value = bot
    }

    fun openPicker(accountId: String?) {
        mutablePicker.value = accountId
    }

    fun dismissToast() {
        mutableToast.value = null
    }

    fun dismissNotice() {
        places.dismissProblem()
        store.dismissNotice()
        more.dismissNotice()
        channels.dismissNotice()
    }

    /** The window is in front again: a sign-in in the browser may be done. */
    fun recheck() {
        store.recheck()
        more.recheck()
        channels.recheck()
    }

    private var connectingMore: Job? = null

    /** Connects one more account of [app], for the person or, when they chose so, their organization. */
    fun connectMore(app: MoreApp) = signInMore(app.name) { more.connect(app, organization = forOrganization.value && more.state.value.organization != null) }

    fun signInAgain(account: MoreAppAccount, appName: String) = signInMore(appName) { more.signInAgain(account) }

    private fun signInMore(appName: String, block: suspend () -> ConnectOutcome) {
        if (connectingMore?.isActive == true) return
        connectingMore = work.launch {
            if (block() is ConnectOutcome.Connected) mutableToast.value = AppsToast.Connected(appName)
        }
    }

    /** Stops waiting for a sign-in to an app beyond the catalog. */
    fun cancelMore() {
        connectingMore?.cancel()
    }

    fun rename(account: MoreAppAccount, name: String) {
        work.launch { more.rename(account.id, name) }
    }

    fun remove(account: MoreAppAccount) {
        work.launch { more.remove(account.id) }
    }

    private var linking: Job? = null

    /** Shows a code that links the person's account on [channel] to [botId], and waits until it was sent. */
    fun link(channel: ChatChannel, botId: String) {
        linking?.cancel()
        linking = work.launch { if (channels.link(channel.provider, botId)) mutableToast.value = AppsToast.Connected(channel.name) }
    }

    fun setBot(link: ChannelLink, botId: String) {
        work.launch { channels.setLinkBot(link, botId) }
    }

    fun unlink(link: ChannelLink) {
        work.launch { channels.unlink(link) }
    }

    fun setBot(workspace: ChannelWorkspace, botId: String) {
        work.launch { channels.setWorkspaceBot(workspace, botId) }
    }

    fun remove(workspace: ChannelWorkspace) {
        work.launch { channels.removeWorkspace(workspace) }
    }

    private var installing: Job? = null

    /** Adds [botId] to a workspace of [channel], on its page in the computer's browser. */
    fun addWorkspace(channel: ChatChannel, botId: String) {
        if (installing?.isActive == true) return
        installing = work.launch { if (channels.installSlack(botId) is ConnectOutcome.Connected) mutableToast.value = AppsToast.Connected(channel.name) }
    }

    /** Stops waiting for the workspace's page. */
    fun cancelInstall() {
        installing?.cancel()
    }

    /**
     * Connects [app], by its sign-in or with [key]. From a bot's apps page the new account is that
     * bot's alone, and its bots open to widen it; so does another account of an app.
     */
    fun connect(
        app: CatalogApp,
        key: String? = null,
        label: String? = null,
        newAccount: Boolean = false,
        /** The bot (id and name) to connect it for; a chat card's bot keeps the first account for every bot. */
        bot: Pair<String, String>? = forBot.value,
        botOnly: Boolean = bot != null,
        /** The person's own server, for an app that asks for it. */
        address: String? = null,
        onDone: (ConnectOutcome) -> Unit = {},
    ) {
        run(onDone) {
            store.connect(app, key, label, newAccount, botId = bot?.first, botOnly = botOnly, address = address).also { outcome ->
                if (outcome is ConnectOutcome.Connected) {
                    mutableToast.value = AppsToast.Connected(app.name, bot?.second)
                    // An address the app does not know as its own makes a custom server.
                    if (address != null) state.value.accounts.firstOrNull { it.id == outcome.accountId && it.appId != app.id }?.let(::openAccount)
                    if (newAccount || botOnly) mutablePicker.value = outcome.accountId
                    addSkills(app.id, app.skills)
                }
            }
        }
    }

    /** Connects a service whose agents bots start, for the bots of [access]. */
    fun connectCloudAgent(app: CatalogApp, key: String, label: String?, access: BotAccess, onDone: (ConnectOutcome) -> Unit) = run(onDone) {
        store.connectCloudAgent(app, key, label, access).also { if (it is ConnectOutcome.Connected) mutableToast.value = AppsToast.Connected(app.name) }
    }

    /** Saves the client [account]'s service asks for, then signs in. */
    fun saveClient(account: AppAccount, clientId: String, secret: String, onDone: (ConnectOutcome) -> Unit) = run(onDone) { store.saveClient(account, clientId, secret) }

    /** Adds a custom server and opens its page. */
    fun addServer(name: String, access: ServerAccess, signsIn: Boolean, client: ServerClient?, onDone: (ConnectOutcome) -> Unit) = run(onDone) {
        store.addServer(name, access, signsIn, client).also { outcome ->
            if (outcome is ConnectOutcome.Connected) {
                showTab(AppsTab.CONNECTED)
                state.value.accounts.firstOrNull { it.id == outcome.accountId }?.let {
                    openAccount(it)
                    if (it.connected) mutableToast.value = AppsToast.Connected(it.name)
                }
            }
        }
    }

    fun askClient(accountId: String?) {
        mutableClientFor.value = accountId
    }

    /** Adds the skills that come with the app, and keeps the [names] that could not be added to try again. */
    fun addSkills(appId: String, names: List<String>) {
        if (names.isEmpty()) return
        work.launch {
            val missed = names.filter { store.api.skills.addReady(it) is Nadi2Result.Failure }
            mutableMissedSkills.update { it + (appId to missed) }
            skills.load()
        }
    }

    fun signInAgain(account: AppAccount, onDone: (ConnectOutcome) -> Unit = {}) = run(onDone) { store.signInAgain(account) }

    /** Signs in to the server a card in [botId]'s chat asks about. */
    fun signInToServer(botId: String, serverId: String, threadId: String?, messageId: String, onDone: (ConnectOutcome) -> Unit) =
        run(onDone) { store.signInToServer(botId, serverId, threadId, messageId) }

    fun updateKey(account: AppAccount, key: String, onDone: (ConnectOutcome) -> Unit) = run(onDone) { store.updateKey(account, key) }

    /** Stops waiting for a sign-in in the computer's browser. */
    fun cancelSignIn() {
        connecting?.cancel()
    }

    private fun run(onDone: (ConnectOutcome) -> Unit, block: suspend () -> ConnectOutcome) {
        if (connecting?.isActive == true) return
        connecting = work.launch {
            mutableBusy.value = true
            try {
                val outcome = block()
                if (outcome is ConnectOutcome.NeedsClient) state.value.accounts.firstOrNull { it.id == outcome.accountId }?.let {
                    openAccount(it)
                    askClient(it.id)
                }
                onDone(outcome)
            } finally {
                mutableBusy.value = false
            }
        }
    }

    fun setBots(account: AppAccount, allBots: Boolean, botIds: List<String>) {
        work.launch { store.setBots(account.id, allBots, botIds) }
    }

    fun setForBot(account: AppAccount, botId: String, on: Boolean, everyBot: List<String>) {
        work.launch { store.setForBot(account.id, botId, on, everyBot) }
    }

    fun useInBot(botId: String, botName: String, account: AppAccount, appName: String) {
        work.launch {
            if (store.useInBot(botId, account.id)) mutableToast.value = AppsToast.Connected(appName, botName)
        }
    }

    fun test(account: AppAccount) {
        work.launch {
            val now = store.test(account.id)
            if (now?.connected == true) mutableToast.value = AppsToast.Working(now.name)
        }
    }

    fun rename(account: AppAccount, name: String) {
        work.launch { store.rename(account.id, name) }
    }

    fun remove(account: AppAccount, onRemoved: () -> Unit = {}) {
        work.launch { if (store.remove(account.id)) onRemoved() }
    }

    companion object {
        /** Starts [open] for a custom server, which has no catalog app. */
        const val ACCOUNT_PREFIX = "account:"

        /** Start [open] for a skill of the person's, by its id, and for a ready-made one, by its name. */
        const val SKILL_PREFIX = "skill:"

        /** Start [open] for an app beyond the catalog, by its id, and for a chat app, by its provider. */
        const val MORE_PREFIX = "more:"
        const val CHANNEL_PREFIX = "channel:"

        private const val SEARCH_AFTER_MS = 250L
        const val READY_PREFIX = "ready:"
    }
}

/** The apps whose name, line or keywords hold every word of [query], as the web's search does. */
fun List<CatalogApp>.matching(query: String): List<CatalogApp> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return this
    return filter { app ->
        val text = (listOf(app.name, app.line) + app.keywords).joinToString(" ").lowercase()
        words.all { it in text }
    }
}
