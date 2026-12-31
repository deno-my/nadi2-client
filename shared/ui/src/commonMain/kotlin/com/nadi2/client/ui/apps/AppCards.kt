package com.nadi2.client.ui.apps

import androidx.compose.runtime.staticCompositionLocalOf
import com.nadi2.client.data.apps.AccountStatus
import com.nadi2.client.data.apps.BotAppState
import com.nadi2.client.data.apps.ConnectKind
import com.nadi2.client.data.apps.forBot

/**
 * App Connect in each Space, and what a chat's app card needs from it: how the app stands for the
 * chat's bot, and what its buttons do. A sign-in app starts its sign-in right in the chat; any other
 * opens its page in App Connect, and an app outside the catalog opens the web chat, which can connect it.
 */
class AppCards(private val connectIn: (spaceId: String?) -> AppsViewModel) {
    private val models = HashMap<String?, AppsViewModel>()

    /** App Connect as [spaceId] has it. Each Space keeps its own, so what one answers late never shows in another. */
    fun modelIn(spaceId: String?): AppsViewModel = models.getOrPut(spaceId) { connectIn(spaceId) }

    /** App Connect in the Space of [botId]. */
    fun modelOf(botId: String?): AppsViewModel = modelIn(botId?.let(spaceOf))

    /** The Space a bot is in. Set by the home's content. */
    var spaceOf: (botId: String) -> String? = { null }

    /** Opens App Connect at the app. Set by the home's content. */
    var openApp: (appId: String) -> Unit = {}

    /** Opens the bot's chat on the web. Set by the home's content. */
    var openWeb: (botId: String) -> Unit = {}

    /** A bot's name, for "Use in Nadi" and the toast. Set by the home's content. */
    var botName: (botId: String) -> String? = { null }

    /** How [appId] stands for [botId]; null when the app is not in the catalog or nothing is read yet. */
    fun state(appId: String?, botId: String?): BotAppState? {
        val state = modelOf(botId).state.value
        if (appId == null || botId == null || !state.accountsRead || state.app(appId) == null) return null
        return state.forBot(appId, botId)
    }

    fun connect(appId: String?, botId: String?, messageId: String) {
        val model = modelOf(botId)
        val app = model.state.value.app(appId)
        if (app == null || botId == null) {
            botId?.let(openWeb)
            return
        }
        val name = botName(botId) ?: ""
        when (app.connect) {
            ConnectKind.SIGN_IN, ConnectKind.SIGN_IN_OR_KEY, ConnectKind.OPEN, ConnectKind.MICROSOFT -> model.connect(app, bot = botId to name, botOnly = false)
            else -> openApp(app.id)
        }
    }

    /** Lets the chat's bot use the app's first working account, as "Use in Nadi" does. The card names
     *  no account, so the server is not told which message it was. */
    fun useInBot(appId: String?, botId: String?) {
        val model = modelOf(botId)
        val state = model.state.value
        val app = state.app(appId) ?: return
        val account = state.accountsOf(app.id).firstOrNull { it.status == AccountStatus.CONNECTED } ?: return
        if (botId != null) model.useInBot(botId, botName(botId).orEmpty(), account, app.name)
    }
}

/** App Connect for the chat cards; null in previews, where a card only shows the app. */
val LocalAppCards = staticCompositionLocalOf<AppCards?> { null }

/** The bot of the open chat, for a card in a message that does not name its bot. */
val LocalChatBot = staticCompositionLocalOf<String?> { null }

internal val BotAppState.connectedHere: Boolean get() = this == BotAppState.CONNECTED
