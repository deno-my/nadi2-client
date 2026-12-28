package com.nadi2.client.data.apps

import com.nadi2.client.core.AppMessages
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.said
import io.ktor.http.Url
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The page to open, and the `state` the browser must come back with. */
class LoopbackPage(val url: String, val state: String)

/** Listens on this computer for the system browser to come back from a page. Only a computer has one. */
fun interface LoopbackReturn {
    /**
     * Listens on a free port, asks [start] for the page to open with it, opens that, and answers
     * the link it came back on. Null when [start] has none, the browser did not open, or no one came back.
     */
    suspend fun receive(start: suspend (port: Int) -> LoopbackPage?): String?
}

/** A code shown for [provider], waiting for the person to send it from there to link [botId]. */
data class LinkingChannel(val provider: String, val botId: String, val code: ChannelCode)

data class ChatChannelsState(
    val channels: ChatChannels = ChatChannels(),
    val linking: LinkingChannel? = null,
    /** The browser is open to add a workspace. */
    val installing: Boolean = false,
    /** A change is on its way. */
    val busy: Boolean = false,
    val notice: AppsNotice? = null,
) {
    fun mark(provider: String): AppMark = if (channels.channel(provider)?.linked == true) AppMark.CONNECTED else AppMark.NONE
}

/** The chat apps the bots can be messaged from: linking the person's own account with a code, and Slack workspaces. */
class ChatChannelsStore(
    private val api: ChatChannelsApi,
    /** How a workspace's page comes back; null where one cannot be added. */
    private val loopback: LoopbackReturn? = null,
    private val checkEvery: Duration = 3.seconds,
    private val clock: Clock = Clock.System,
) {
    private val mutableState = MutableStateFlow(ChatChannelsState())
    val state: StateFlow<ChatChannelsState> = mutableState.asStateFlow()

    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Slack workspaces can be added from this device. */
    val addsWorkspaces: Boolean get() = loopback != null

    /** Reads the chat apps. A server without them offers none. */
    suspend fun refresh() {
        when (val read = api.read()) {
            is Nadi2Result.Success -> mutableState.update { it.copy(channels = read.value) }
            is Nadi2Result.Failure -> if (read.error.missingRoute) mutableState.update { it.copy(channels = ChatChannels()) }
        }
    }

    /** The app is in front again: the code may have been sent. */
    fun recheck() {
        wake.trySend(Unit)
    }

    fun dismissNotice() = mutableState.update { it.copy(notice = null) }

    /** Puts the code away. The one who asked for it stops waiting too. */
    fun stopLinking() = mutableState.update { it.copy(linking = null) }

    /**
     * Asks for a code to link [provider] to [botId], shows it, and waits until it was sent or it
     * expires. Answers whether the account is linked.
     */
    suspend fun link(provider: String, botId: String): Boolean {
        mutableState.update { it.copy(linking = null, busy = true, notice = null) }
        val known = state.value.channels.links.associate { it.id to it.botId }
        val issued = api.link(provider, botId)
        mutableState.update { it.copy(busy = false) }
        val code = when (issued) {
            is Nadi2Result.Success -> issued.value
            is Nadi2Result.Failure -> return refuse(issued.error)
        }
        val linking = LinkingChannel(provider, botId, code)
        mutableState.update { it.copy(linking = linking) }
        wake.tryReceive()
        val until = runCatching { Instant.parse(code.expiresAt) }.getOrDefault(clock.now() + 10.minutes)
        while (state.value.linking == linking && clock.now() < until) {
            withTimeoutOrNull(checkEvery) { wake.receive() }
            val now = (api.read() as? Nadi2Result.Success)?.value ?: continue
            val linked = now.links.any { it.provider == provider && it.botId == botId && known[it.id] != botId }
            mutableState.update { it.copy(channels = now, linking = if (linked && it.linking == linking) null else it.linking) }
            if (linked) return true
        }
        mutableState.update { if (it.linking == linking) it.copy(linking = null) else it }
        return false
    }

    /** Has another bot answer the linked account. */
    suspend fun setLinkBot(link: ChannelLink, botId: String): Boolean = link.botId == botId || change { api.setLinkBot(link.id, botId) }

    suspend fun unlink(link: ChannelLink): Boolean = change { api.unlink(link.id) }

    suspend fun setWorkspaceBot(workspace: ChannelWorkspace, botId: String): Boolean = workspace.botId == botId || change { api.setWorkspaceBot(workspace.id, botId) }

    suspend fun removeWorkspace(workspace: ChannelWorkspace): Boolean = change { api.removeWorkspace(workspace.id) }

    private suspend fun change(request: suspend () -> Nadi2Result<Unit>): Boolean {
        mutableState.update { it.copy(busy = true, notice = null) }
        return try {
            when (val changed = request()) {
                is Nadi2Result.Success -> {
                    refresh()
                    true
                }
                is Nadi2Result.Failure -> refuse(changed.error)
            }
        } finally {
            mutableState.update { it.copy(busy = false) }
        }
    }

    /** Adds [botId] to a Slack workspace, on Slack's page in the computer's browser. */
    suspend fun installSlack(botId: String): ConnectOutcome {
        val loopback = loopback ?: return ConnectOutcome.Failed(AppMessages.NO_SIGN_IN_PAGE)
        mutableState.update { it.copy(installing = true, notice = null) }
        val outcome = try {
            install(loopback, botId)
        } finally {
            mutableState.update { it.copy(installing = false) }
        }
        if (outcome is ConnectOutcome.Failed) mutableState.update { it.copy(notice = AppsNotice.Refused(outcome.message)) }
        if (outcome is ConnectOutcome.Connected) refresh()
        return outcome
    }

    private suspend fun install(loopback: LoopbackReturn, botId: String): ConnectOutcome {
        var refused: Nadi2Error? = null
        var state: String? = null
        val link = loopback.receive { port ->
            when (val started = api.installSlack(botId, port)) {
                is Nadi2Result.Success -> LoopbackPage(started.value.url, started.value.state).also { state = it.state }
                is Nadi2Result.Failure -> {
                    refused = started.error
                    null
                }
            }
        }
        refused?.let { return ConnectOutcome.Failed(it.said) }
        val query = link?.let { runCatching { Url(it).parameters }.getOrNull() } ?: return ConnectOutcome.Cancelled
        val code = query["code"]
        if (code == null || state == null || query["state"] != state || code == INSTALL_DENIED) return ConnectOutcome.Cancelled
        if (code == INSTALL_FAILED) return ConnectOutcome.Failed(AppMessages.COULD_NOT_CONNECT)
        return when (val done = api.completeSlack(state!!, code)) {
            is Nadi2Result.Success -> ConnectOutcome.Connected(null)
            // The server gives no reason for a workspace it refuses, such as one another person added.
            is Nadi2Result.Failure -> ConnectOutcome.Failed(if ((done.error as? Nadi2Error.Http)?.status == BAD_REQUEST) AppMessages.COULD_NOT_CONNECT else done.error.said)
        }
    }

    private fun refuse(error: Nadi2Error): Boolean {
        mutableState.update { it.copy(notice = AppsNotice.Refused(error.said)) }
        return false
    }

    companion object {
        /** The codes the server sends back when the person declined, and when Slack refused. */
        const val INSTALL_DENIED = "nadi2-install-denied"
        const val INSTALL_FAILED = "nadi2-install-failed"

        private const val BAD_REQUEST = 400
    }
}
