package com.nadi2.client.ui

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.lifecycle.ViewModel
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.models.ConnectRequest
import com.nadi2.client.data.models.ConnectionKind
import com.nadi2.client.data.models.DisconnectPreview
import com.nadi2.client.data.models.MAX_CONNECTION_NAME
import com.nadi2.client.data.models.MAX_SERVER_HEADERS
import com.nadi2.client.data.models.MIN_KEY_LENGTH
import com.nadi2.client.data.models.ModelLimits
import com.nadi2.client.data.models.ProviderCatalog
import com.nadi2.client.data.models.ProviderConnection
import com.nadi2.client.data.models.ProviderModel
import com.nadi2.client.data.models.ProviderOffer
import com.nadi2.client.data.models.ProviderRepository
import com.nadi2.client.data.models.ProviderSignIn
import com.nadi2.client.data.models.RoutingField
import com.nadi2.client.data.models.ServerHeader
import com.nadi2.client.data.models.ServerProtocol
import com.nadi2.client.data.models.SignInStatus
import com.nadi2.client.data.models.SignInStop
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.provider_limit_context
import com.nadi2.client.ui.resources.provider_limit_images
import com.nadi2.client.ui.resources.provider_limit_output
import com.nadi2.client.ui.resources.provider_limit_room
import com.nadi2.client.ui.resources.provider_signin_expired
import com.nadi2.client.ui.resources.provider_signin_failed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** A page of the provider screens. */
sealed interface ProviderPage {
    /** Settings, Models: what is connected. */
    data object Connected : ProviderPage

    data object Choose : ProviderPage

    /** Connecting a provider, with a key or by signing in. */
    data class Connect(val form: ProviderForm) : ProviderPage

    /** Signing in again to a connection that stopped working. */
    data class Reconnect(val connectionId: String) : ProviderPage

    /** A custom server not connected yet. */
    data class Server(val form: ProviderForm) : ProviderPage

    /** One connection; [form] edits it when it is a custom server. */
    data class Detail(val connectionId: String, val form: ProviderForm?) : ProviderPage

    data class ReplaceKey(val connectionId: String, val form: ProviderForm) : ProviderPage

    data class Limits(val connectionId: String, val model: ProviderModel, val form: LimitsForm) : ProviderPage

    /** Every bot and routine with a model of its own. */
    data object OwnModels : ProviderPage
}

/** A header being typed. */
@Stable
class HeaderRow {
    val name = TextFieldState()
    val value = TextFieldState()
}

/**
 * What is typed to connect a provider or change a connection. It is kept only while its page is
 * open, and [forget] empties it: a key must not outlive the form.
 */
@Stable
class ProviderForm(val offer: ProviderOffer?, val connection: ProviderConnection? = null) {
    val provider: String = connection?.provider ?: offer?.provider.orEmpty()
    val isServer: Boolean = connection?.kind == ConnectionKind.SERVER || connection == null && offer?.isServer == true

    /** A ready-made server: its address is known, and it always needs a key. */
    val readyMade: Boolean = connection == null && offer?.baseUrl != null

    val key = TextFieldState()
    val routing: Map<RoutingField, TextFieldState> = offer?.routing.orEmpty().associateWith {
        TextFieldState(connection?.routing?.get(it) ?: if (it == RoutingField.REGION) DEFAULT_REGION else "")
    }
    var modelId: String? by mutableStateOf(connection?.modelId ?: offer?.firstModel?.id)
    var zeroRetention: Boolean by mutableStateOf(connection?.zeroRetention == true)

    val url = TextFieldState(connection?.baseUrl ?: offer?.baseUrl.orEmpty())

    /** The model's id where it is typed, as the server does not list it. */
    val typedModel = TextFieldState(if (isServer) connection?.modelId.orEmpty() else "")

    /** What the server lists; null until it was asked. */
    var found: List<String>? by mutableStateOf(null)
    val enabled = mutableStateListOf<String>().apply { addAll(connection?.enabledModels.orEmpty()) }
    var protocol: ServerProtocol by mutableStateOf(connection?.protocol ?: offer?.protocol ?: ServerProtocol.CHAT_COMPLETIONS)
    val headers = mutableStateListOf<HeaderRow>()

    /** The saved headers are replaced by [headers]; until then they stay as they are. */
    var headersChanged: Boolean by mutableStateOf(false)
    var probing: Boolean by mutableStateOf(false)
    var unreachable: BotMessage? by mutableStateOf(null)
    var busy: Boolean by mutableStateOf(false)
    var error: BotMessage? by mutableStateOf(null)

    /** The address the key, the headers and the ticks belong to. */
    private var endpoint = endpointOf(url.text.toString())

    val keyText: String get() = key.text.filterNot { it.isWhitespace() }.toString()

    /** The models to choose from: the saved ones, then what the server lists. */
    val rows: List<String> get() = (connection?.takeIf { sameServer }?.let { it.enabledModels + listOfNotNull(it.modelId) }.orEmpty() + enabled + found.orEmpty()).distinct()

    /** The server's model: picked from [rows], or typed. */
    val serverModel: String get() = typedModel.text.toString().trim()

    private val sameServer: Boolean get() = endpointOf(url.text.toString()) == endpointOf(connection?.baseUrl.orEmpty())

    /** The server asks for a key to list its models, and none was typed or saved. */
    private val keyMissing: Boolean get() = readyMade && keyText.isEmpty()

    val canProbe: Boolean get() = isServer && !keyMissing && isWebAddress(url.text.toString()) && headerList != null

    /** The typed headers; null when one is not valid yet. */
    private val headerList: List<ServerHeader>?
        get() = headers.filter { it.name.text.isNotBlank() || it.value.text.isNotEmpty() }
            .map { ServerHeader(it.name.text.toString().trim(), it.value.text.toString()) }
            .takeIf { list -> list.all { HeaderName.matches(it.name) && it.value.isNotEmpty() } && list.distinctBy { it.name.lowercase() }.size == list.size }

    val sentHeaders: List<ServerHeader>? get() = if (headersChanged) headerList else null

    private val routingReady: Boolean get() = routing.values.all { RoutingId.matches(it.text.trim()) }

    /** A saved connection with nothing typed has nothing to replace. */
    val ready: Boolean
        get() = !busy && if (isServer) {
            isWebAddress(url.text.toString()) && serverModel.isNotEmpty() && !keyMissing && headerList != null
        } else {
            keyText.length >= MIN_KEY_LENGTH && routingReady
        }

    /** Another address is another server: what was typed for the last one must not be sent to it. */
    fun addressChanged() {
        val next = endpointOf(url.text.toString())
        if (next == endpoint) return
        if (endpoint.isNotEmpty()) key.forget()
        endpoint = next
        headers.clear()
        headersChanged = !sameServer && connection?.headerNames?.isNotEmpty() == true
        enabled.clear()
        if (sameServer) enabled += connection?.enabledModels.orEmpty()
        found = null
        unreachable = null
        error = null
    }

    fun addHeader() {
        if (headers.size >= MAX_SERVER_HEADERS) return
        headers += HeaderRow()
        headersChanged = true
    }

    fun removeHeader(row: HeaderRow) {
        row.value.forget()
        headers -= row
        // Back to the saved ones once nothing is typed in their place.
        if (headers.isEmpty() && sameServer) headersChanged = false
    }

    fun removeSavedHeaders() {
        headersChanged = true
    }

    /** The saved headers still in use, by name. */
    val savedHeaders: List<String> get() = if (headersChanged) emptyList() else connection?.headerNames.orEmpty()

    fun pickModel(id: String) = typedModel.setTextAndPlaceCursorAtEnd(id)

    fun setEnabled(id: String, on: Boolean) {
        enabled -= id
        if (on) enabled += id
    }

    fun request(makeDefault: Boolean): ConnectRequest = if (isServer) {
        ConnectRequest(
            provider = provider,
            connectionId = connection?.id,
            label = offer?.name.takeIf { connection == null },
            apiKey = keyText.ifEmpty { null },
            modelId = serverModel,
            baseUrl = url.text.trim().toString(),
            protocol = protocol,
            headers = sentHeaders,
            enabledModels = enabled.filter { it != serverModel },
            makeDefault = makeDefault,
        )
    } else {
        ConnectRequest(
            provider = provider,
            connectionId = connection?.id,
            label = offer?.name.takeIf { connection == null },
            apiKey = keyText.ifEmpty { null },
            modelId = modelId,
            routing = routing.mapValues { (_, field) -> field.text.trim().toString() },
            zeroRetention = zeroRetention.takeIf { offer?.retentionControl == true },
            makeDefault = makeDefault,
        )
    }

    fun forget() {
        key.forget()
        headers.forEach { it.value.forget() }
    }

    private companion object {
        const val DEFAULT_REGION = "global"
        val RoutingId = Regex("[A-Za-z0-9_-]{1,64}")
        val HeaderName = Regex("[!#$%&'*+.^_`|~0-9A-Za-z-]{1,256}")

        fun isWebAddress(url: String): Boolean = Regex("https?://[^\\s/]+(/\\S*)?", RegexOption.IGNORE_CASE).matches(url.trim())

        /** An address without what does not change the server: case, a last slash and the `/v1` it adds itself. */
        fun endpointOf(url: String): String = url.trim().lowercase().trimEnd('/').removeSuffix("/v1")
    }
}

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun TextFieldState.forget() {
    clearText()
    undoState.clearHistory()
}

/** The limits of one model as they are typed. */
@Stable
class LimitsForm(connection: ProviderConnection, private val model: ProviderModel) {
    private val own = connection.modelLimits[model.id]?.takeUnless { it.isEmpty }
    private val runs = connection.modelDefaults[model.id]
    private val server = connection.kind == ConnectionKind.SERVER
    private val saved = own ?: connection.limits

    /** Whether it sees images and thinks can be said only where the catalog does not know. */
    val capabilities: Boolean = server || model.live
    val customized: Boolean = own != null
    val contextDefault: Long? = if (server) runs?.contextWindow ?: DEFAULT_CONTEXT else model.contextWindow
    val outputDefault: Long? = if (server) runs?.maxTokens ?: DEFAULT_OUTPUT else model.maxTokens

    val context = TextFieldState(saved.contextWindow?.toString().orEmpty())
    val output = TextFieldState(saved.maxTokens?.toString().orEmpty())
    private val imagesBefore = saved.images ?: runs?.images ?: model.images
    var images: Boolean by mutableStateOf(imagesBefore)
    val maxImages = TextFieldState(saved.maxImages?.toString().orEmpty())

    val levels: List<String> = listOf("off") + (model.thinkingLevels ?: if (connection.protocol == ServerProtocol.ANTHROPIC_MESSAGES) SERVER_LEVELS.take(4) else SERVER_LEVELS).filter { it != "off" }

    /** The level it runs at; "off" when it does not think. */
    private val thinkingBefore: String = run {
        val level = saved.thinking ?: connection.thinking?.takeIf { connection.modelId == model.id && it != "off" } ?: "medium"
        if (saved.reasoning ?: runs?.reasoning ?: model.reasoning) level.takeIf { it in levels } ?: levels.last() else "off"
    }
    var thinking: String by mutableStateOf(thinkingBefore)
    var busy: Boolean by mutableStateOf(false)
    var error: BotMessage? by mutableStateOf(null)

    private val typedBefore = typed()

    private fun typed() = listOf(context, output, maxImages).map { it.text.trim().toString() }

    val changed: Boolean get() = typed() != typedBefore || images != imagesBefore || thinking != thinkingBefore

    /** What to save, or null with [error] saying which number is wrong. */
    fun limits(): ModelLimits? {
        fun number(field: TextFieldState, max: Long): Result<Long?> {
            val text = field.text.trim().toString()
            if (text.isEmpty()) return Result.success(null)
            return text.toLongOrNull()?.takeIf { it in 1..max }?.let { Result.success(it) } ?: Result.failure(IllegalArgumentException())
        }
        fun refuse(text: org.jetbrains.compose.resources.StringResource): ModelLimits? {
            error = BotMessage.Known(text)
            return null
        }
        val window = number(context, MAX_TOKENS).getOrElse { return refuse(Res.string.provider_limit_context) }
        val out = number(output, MAX_TOKENS).getOrElse { return refuse(Res.string.provider_limit_output) }
        if (window != null || out != null) {
            val room = window ?: contextDefault
            val used = out ?: outputDefault
            if (room != null && used != null && used >= room) return refuse(Res.string.provider_limit_room)
        }
        val pictures = if (images) number(maxImages, MAX_IMAGES).getOrElse { return refuse(Res.string.provider_limit_images) } else null
        val thinks = thinking != "off"
        return ModelLimits(
            contextWindow = window,
            maxTokens = out,
            images = images.takeIf { capabilities },
            maxImages = pictures,
            reasoning = thinks.takeIf { capabilities },
            // A level nobody chose keeps following the connection.
            thinking = if (capabilities && thinks) thinking.takeIf { it != thinkingBefore } ?: saved.thinking else null,
        )
    }

    private companion object {
        const val DEFAULT_CONTEXT = 262_144L
        const val DEFAULT_OUTPUT = 4_096L
        const val MAX_TOKENS = 2_147_483_647L
        const val MAX_IMAGES = 1_000L
        val SERVER_LEVELS = listOf("minimal", "low", "medium", "high", "xhigh", "max")
    }
}

/** A sign-in on the page that is open. */
@Immutable
data class ProviderSignInState(
    val starting: Boolean = false,
    /** Under way at the provider; null before it starts. */
    val attempt: ProviderSignIn? = null,
    /** The pasted code is being checked. */
    val submitting: Boolean = false,
    /** The provider gave a code before it ended, so what it needs turned on was. */
    val begun: Boolean = false,
    val error: BotMessage? = null,
    /** The connection it made. */
    val done: String? = null,
)

/** The question "Disconnect OpenRouter?". */
@Immutable
data class Disconnecting(
    val connectionId: String,
    /** Null until the server says what uses it. */
    val preview: DisconnectPreview? = null,
    val busy: Boolean = false,
    val error: BotMessage? = null,
)

@Immutable
data class ProvidersUiState(
    val catalog: ProviderCatalog? = null,
    val error: BotMessage? = null,
    /** The open pages, the shown one last. */
    val pages: List<ProviderPage>,
    val signIn: ProviderSignInState = ProviderSignInState(),
    val disconnecting: Disconnecting? = null,
    /** The name is being edited. */
    val renaming: Boolean = false,
    val saving: Boolean = false,
    /** Why a change on the connection's page was put back. */
    val notice: BotMessage? = null,
    /** Just connected, until [ProvidersViewModel.connectedSeen]. */
    val connected: ProviderConnection? = null,
) {
    val page: ProviderPage get() = pages.last()
    val atRoot: Boolean get() = pages.size == 1

    fun connection(id: String): ProviderConnection? = catalog?.connection(id)
}

/**
 * Connects, changes and disconnects providers: Settings' Models pages, and the sheet "+ Provider"
 * opens on a phone, which starts at the list to choose from ([root]).
 */
class ProvidersViewModel(
    private val repository: ProviderRepository,
    private val root: ProviderPage = ProviderPage.Connected,
    /** Where the work runs; closed with the view model. Tests pass their own. */
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** A new connection becomes the main model whatever the server runs on now, as when a new account sets up its AI. */
    private val setsMainModel: Boolean = false,
) : ViewModel(scope) {
    private val mutableState = MutableStateFlow(ProvidersUiState(pages = listOf(root)))

    val state: StateFlow<ProvidersUiState> = mutableState.asStateFlow()

    val newName = TextFieldState()

    /** The code pasted from the provider's page. */
    val pastedCode = TextFieldState()

    private val becomesMain: Boolean get() = setsMainModel || state.value.catalog?.firstConnection == true

    private var signingIn: Job? = null
    private var probe: Job? = null

    /** Reads what is connected; a page that shows it asks when it opens. */
    fun load() {
        scope.launch { reload() }
    }

    private suspend fun reload() {
        when (val result = repository.load()) {
            is Nadi2Result.Success -> mutableState.update { state ->
                // A connection removed on another device takes its pages with it.
                val pages = state.pages.takeWhile { page -> page.connectionId?.let { result.value.connection(it) != null } ?: true }
                state.copy(catalog = result.value, error = null, pages = pages.ifEmpty { listOf(root) })
            }
            is Nadi2Result.Failure -> mutableState.update { it.copy(error = result.error.botLoadText()) }
        }
    }

    // ---- moving between pages ----

    private fun open(page: ProviderPage) {
        leave(state.value.page)
        mutableState.update { it.copy(pages = it.pages + page, notice = null, renaming = false) }
    }

    /** The choose page over the list, as "+ Provider" opens it on a computer. */
    fun startConnecting() {
        toRoot()
        if (root != ProviderPage.Choose) open(ProviderPage.Choose)
        load()
    }

    fun openChoose() = open(ProviderPage.Choose)

    fun openOwnModels() = open(ProviderPage.OwnModels)

    fun choose(offer: ProviderOffer) = open(ProviderForm(offer).let { if (it.isServer) ProviderPage.Server(it) else ProviderPage.Connect(it) })

    fun openConnection(connection: ProviderConnection) =
        open(ProviderPage.Detail(connection.id, if (connection.kind == ConnectionKind.SERVER) ProviderForm(state.value.catalog?.customServer, connection) else null))

    fun openReconnect(connection: ProviderConnection) = open(if (connection.kind == ConnectionKind.SIGN_IN) ProviderPage.Reconnect(connection.id) else replaceKeyPage(connection))

    fun openReplaceKey(connection: ProviderConnection) = open(replaceKeyPage(connection))

    private fun replaceKeyPage(connection: ProviderConnection) = ProviderPage.ReplaceKey(connection.id, ProviderForm(state.value.catalog?.offerOf(connection), connection))

    fun openModel(connection: ProviderConnection, model: ProviderModel) = open(ProviderPage.Limits(connection.id, model, LimitsForm(connection, model)))

    /** Back one page; false at the first. */
    fun back(): Boolean {
        if (state.value.atRoot) return false
        leave(state.value.page)
        state.value.page.forget()
        mutableState.update { it.copy(pages = it.pages.dropLast(1), notice = null, renaming = false) }
        return true
    }

    /** Leaves every page and what was typed on them, as when the sheet closes. */
    fun toRoot() {
        leave(state.value.page)
        state.value.pages.forEach { it.forget() }
        mutableState.update { it.copy(pages = listOf(root), notice = null, renaming = false, disconnecting = null) }
    }

    private fun leave(page: ProviderPage) {
        probe?.cancel()
        if (page is ProviderPage.Connect || page is ProviderPage.Reconnect) stopSignIn(SignInStop.LEFT)
    }

    private fun ProviderPage.forget() {
        form?.forget()
    }

    private val ProviderPage.form: ProviderForm?
        get() = when (this) {
            is ProviderPage.Connect -> form
            is ProviderPage.Server -> form
            is ProviderPage.Detail -> form
            is ProviderPage.ReplaceKey -> form
            else -> null
        }

    private val ProviderPage.connectionId: String?
        get() = when (this) {
            is ProviderPage.Reconnect -> connectionId
            is ProviderPage.Detail -> connectionId
            is ProviderPage.ReplaceKey -> connectionId
            is ProviderPage.Limits -> connectionId
            else -> null
        }

    // ---- keys and custom servers ----

    /** Saves the key or server of [form]; the server tries it at the provider first. */
    fun save(form: ProviderForm) {
        if (!form.ready) return
        val request = form.request(makeDefault = becomesMain)
        form.busy = true
        form.error = null
        scope.launch {
            when (val result = repository.connect(request)) {
                is Nadi2Result.Success -> {
                    form.forget()
                    reload()
                    form.busy = false
                    // Somebody who went on to another page is not taken away from it.
                    if (form.connection != null) saved(result.value) else if (state.value.page.form === form) connected(result.value)
                }
                is Nadi2Result.Failure -> {
                    form.busy = false
                    form.error = result.error.botWriteText()
                }
            }
        }
    }

    private fun connected(id: String) {
        toRoot()
        mutableState.update { it.copy(connected = it.connection(id)) }
    }

    fun connectedSeen() = mutableState.update { it.copy(connected = null) }

    /** Back on the connection's page, with a form that starts from what is now saved. */
    private fun saved(id: String) {
        val connection = state.value.connection(id) ?: return
        mutableState.update { state ->
            val pages = state.pages.filterNot { it is ProviderPage.ReplaceKey }.map {
                if (it is ProviderPage.Detail && it.form != null) ProviderPage.Detail(id, ProviderForm(state.catalog?.customServer, connection)) else it
            }
            state.copy(pages = pages)
        }
    }

    /** Asks a custom server for its models. */
    fun probe(form: ProviderForm) {
        probe?.cancel()
        form.unreachable = null
        if (!form.canProbe) {
            form.probing = false
            return
        }
        form.probing = true
        probe = scope.launch {
            try {
                val result = repository.probe(form.url.text.trim().toString(), form.connection?.id, form.keyText.ifEmpty { null }, form.sentHeaders, form.protocol)
                when (result) {
                    is Nadi2Result.Success -> {
                        form.found = result.value
                        if (form.serverModel.isEmpty()) result.value.firstOrNull()?.let(form::pickModel)
                    }
                    is Nadi2Result.Failure -> {
                        form.found = null
                        form.unreachable = result.error.botLoadText()
                    }
                }
            } finally {
                form.probing = false
            }
        }
    }

    // ---- signing in ----

    /** Starts a sign-in, or starts over: for [connection] again, or to add one of [offer]. */
    fun startSignIn(offer: ProviderOffer?, connection: ProviderConnection? = null) {
        val provider = connection?.provider ?: offer?.provider ?: return
        stopSignIn(SignInStop.REPLACED)
        mutableState.update { it.copy(signIn = ProviderSignInState(starting = true)) }
        signingIn = scope.launch {
            val makeDefault = connection == null && becomesMain
            when (val result = repository.beginSignIn(provider, connection?.id, offer?.name, connection?.modelId, makeDefault)) {
                is Nadi2Result.Failure -> mutableState.update { it.copy(signIn = ProviderSignInState(error = result.error.botWriteText())) }
                is Nadi2Result.Success -> {
                    val attempt = result.value
                    mutableState.update { it.copy(signIn = ProviderSignInState(attempt = attempt)) }
                    val ready = withTimeoutOrNull(attempt.expiresInSeconds * 1000) {
                        // A code typed at the provider is noticed by asking; a pasted one is sent by [submitCode].
                        if (attempt.userCode == null) awaitCode(attempt) else awaitReady(attempt)
                    }
                    if (ready == true) finish(attempt)
                    if (ready == null) endSignIn(attempt, ProviderSignInState(error = BotMessage.Known(Res.string.provider_signin_expired)))
                }
            }
        }
    }

    private var openedFor: String? = null

    /** The provider's page to open by itself: once for each sign-in whose code is pasted here. */
    fun pageToOpen(): String? {
        val attempt = state.value.signIn.attempt?.takeIf { it.userCode == null && it.id != openedFor } ?: return null
        openedFor = attempt.id
        return attempt.url
    }

    private val submitted = MutableStateFlow(0)

    /** Sends the pasted code. */
    fun submitCode() {
        val signIn = state.value.signIn
        if (signIn.attempt == null || signIn.submitting || pastedCode.text.isBlank()) return
        mutableState.update { it.copy(signIn = signIn.copy(submitting = true, error = null)) }
        submitted.value++
    }

    private suspend fun awaitCode(attempt: ProviderSignIn): Boolean {
        var seen = submitted.value
        while (true) {
            seen = submitted.first { it != seen }
            when (val result = repository.submitCode(attempt.id, pastedCode.text.trim().toString())) {
                is Nadi2Result.Success -> {
                    pastedCode.forget()
                    return awaitReady(attempt)
                }
                // The code stays in its field to be tried again.
                is Nadi2Result.Failure -> mutableState.update { it.copy(signIn = it.signIn.copy(submitting = false, error = result.error.botWriteText())) }
            }
        }
    }

    /** True once the sign-in can be saved, false when it ended, which is then on the page. */
    private suspend fun awaitReady(attempt: ProviderSignIn): Boolean {
        while (true) {
            when (val result = repository.signInStatus(attempt.id)) {
                is Nadi2Result.Success -> when (val status = result.value) {
                    SignInStatus.Ready -> return true
                    is SignInStatus.Failed -> {
                        endSignIn(attempt, ProviderSignInState(error = status.message.ifBlank { null }?.let(BotMessage::Server) ?: BotMessage.Known(Res.string.provider_signin_failed)))
                        return false
                    }
                    SignInStatus.Pending -> Unit
                }
                // Not being able to ask does not mean the sign-in failed.
                is Nadi2Result.Failure -> if (!result.error.passes) {
                    endSignIn(attempt, ProviderSignInState(error = result.error.botLoadText()))
                    return false
                }
            }
            delay(if (attempt.userCode == null) PASTED_POLL_MS else TYPED_POLL_MS)
        }
    }

    private val Nadi2Error.passes: Boolean get() = this is Nadi2Error.Network || this is Nadi2Error.Http && (status >= 500 || status == 429)

    private suspend fun finish(attempt: ProviderSignIn) {
        when (val result = repository.finishSignIn(attempt.id)) {
            is Nadi2Result.Failure -> endSignIn(attempt, ProviderSignInState(error = result.error.botWriteText()))
            is Nadi2Result.Success -> {
                // Saved from here on, so leaving the page cancels nothing.
                mutableState.update { it.copy(signIn = it.signIn.copy(attempt = null, submitting = true)) }
                // In the view model's scope, so the list has it even when the page is left now.
                scope.launch { reload() }.join()
                mutableState.update { it.copy(signIn = ProviderSignInState(done = result.value)) }
            }
        }
    }

    private fun endSignIn(attempt: ProviderSignIn, state: ProviderSignInState) {
        pastedCode.forget()
        mutableState.update { it.copy(signIn = state.copy(begun = true)) }
        scope.launch { repository.cancelSignIn(attempt.id, SignInStop.INTERRUPTED) }
    }

    private fun stopSignIn(reason: SignInStop) {
        signingIn?.cancel()
        signingIn = null
        pastedCode.forget()
        state.value.signIn.attempt?.let { scope.launch { repository.cancelSignIn(it.id, reason) } }
        mutableState.update { it.copy(signIn = ProviderSignInState()) }
    }

    /** Done, on the page that says the sign-in worked. */
    fun signInSeen() {
        val id = state.value.signIn.done ?: return
        if (state.value.page is ProviderPage.Reconnect) back() else connected(id)
    }

    // ---- one connection ----

    fun startRename(connection: ProviderConnection) {
        newName.setTextAndPlaceCursorAtEnd(connection.label.orEmpty())
        mutableState.update { it.copy(renaming = true, notice = null) }
    }

    fun cancelRename() = mutableState.update { it.copy(renaming = false, notice = null) }

    fun rename(connection: ProviderConnection) {
        val name = newName.text.trim().toString().take(MAX_CONNECTION_NAME)
        if (name.isEmpty() || state.value.saving) return
        if (name == connection.label) return cancelRename()
        change { repository.rename(connection.id, name) }
    }

    fun setZeroRetention(connection: ProviderConnection, on: Boolean) {
        if (state.value.saving) return
        change { repository.connect(ConnectRequest(connection.provider, connection.id, modelId = connection.modelId, routing = connection.routing, zeroRetention = on)) }
    }

    private fun change(save: suspend () -> Nadi2Result<*>) {
        mutableState.update { it.copy(saving = true, notice = null) }
        scope.launch {
            val result = save()
            if (result is Nadi2Result.Success) reload()
            mutableState.update {
                if (result is Nadi2Result.Failure) it.copy(saving = false, notice = result.error.botWriteText()) else it.copy(saving = false, renaming = false)
            }
        }
    }

    fun askDisconnect(connection: ProviderConnection) {
        mutableState.update { it.copy(disconnecting = Disconnecting(connection.id)) }
        scope.launch {
            val preview = (repository.disconnectPreview(connection) as? Nadi2Result.Success)?.value ?: return@launch
            mutableState.update { state -> state.copy(disconnecting = state.disconnecting?.let { if (it.connectionId == connection.id) it.copy(preview = preview) else it }) }
        }
    }

    fun cancelDisconnect() = mutableState.update { if (it.disconnecting?.busy == true) it else it.copy(disconnecting = null) }

    fun disconnect() {
        val asked = state.value.disconnecting ?: return
        val connection = state.value.connection(asked.connectionId) ?: return cancelDisconnect()
        if (asked.busy) return
        mutableState.update { it.copy(disconnecting = asked.copy(busy = true, error = null)) }
        scope.launch {
            when (val result = repository.disconnect(connection)) {
                is Nadi2Result.Success -> {
                    reload()
                    toRoot()
                }
                is Nadi2Result.Failure -> mutableState.update { it.copy(disconnecting = it.disconnecting?.copy(busy = false, error = result.error.botWriteText())) }
            }
        }
    }

    // ---- one model ----

    fun saveLimits(page: ProviderPage.Limits) {
        if (page.form.busy) return
        page.form.error = null
        saveLimits(page, page.form.limits() ?: return)
    }

    fun resetLimits(page: ProviderPage.Limits) {
        if (!page.form.busy) saveLimits(page, ModelLimits())
    }

    private fun saveLimits(page: ProviderPage.Limits, limits: ModelLimits) {
        page.form.busy = true
        page.form.error = null
        scope.launch {
            val result = repository.saveLimits(page.connectionId, page.model.id, limits)
            if (result is Nadi2Result.Success) reload()
            page.form.busy = false
            if (result is Nadi2Result.Failure) page.form.error = result.error.botWriteText() else if (state.value.page === page) back()
        }
    }

    private companion object {
        const val PASTED_POLL_MS = 1_000L
        const val TYPED_POLL_MS = 5_000L
    }
}
