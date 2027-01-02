package com.nadi2.client.ui.pages

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.core.map
import com.nadi2.client.data.ServerRoute
import com.nadi2.client.data.pages.HeardFromPage
import com.nadi2.client.data.pages.PageAnswers
import com.nadi2.client.data.pages.PageCitation
import com.nadi2.client.data.pages.PageMessage
import com.nadi2.client.data.pages.PageReviewsApi
import com.nadi2.client.data.pages.PageSources
import com.nadi2.client.data.pages.PageStateQueue
import com.nadi2.client.data.pages.PageVisibility
import com.nadi2.client.data.pages.PagesApi
import com.nadi2.client.data.pages.RoutinePreview
import com.nadi2.client.data.pages.SavedPage
import com.nadi2.client.data.pages.SourceProblem
import com.nadi2.client.data.pages.SourceReading
import com.nadi2.client.data.pages.unsure
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

@OptIn(ExperimentalUuidApi::class)
internal fun newNonce(): String = Uuid.random().toString()

/** What pages do on this server besides being shown. Each needs its route, and is not offered without. */
@Stable
internal class PageDesk(private val transportIn: (spaceId: String?) -> AppApiTransport) : ViewModel() {
    var routes: Set<ServerRoute> by mutableStateOf(emptySet())

    /** Work a closed page still wants finished, such as saving its last tick. */
    val scope: CoroutineScope get() = viewModelScope

    /** The server lists the pages of a Space. */
    val lists: Boolean get() = ServerRoute.PAGES in routes
    val shares: Boolean get() = ServerRoute.SHARE_PAGE in routes
    val reviews: Boolean get() = ServerRoute.PAGE_REVIEWS in routes
    val asks: Boolean get() = ServerRoute.ASK_FROM_PAGE in routes
    val runsRoutines: Boolean get() = ServerRoute.PAGE_ROUTINE in routes
    val live: Boolean get() = ServerRoute.PAGE_SOURCE in routes

    val records: Boolean get() = ServerRoute.PAGE_RECORDS in routes

    fun pages(spaceId: String?) = PagesApi(transportIn(spaceId))

    fun reviewsIn(spaceId: String?) = PageReviewsApi(transportIn(spaceId))

    private val states = HashMap<String, PageStateQueue>()

    fun stateOf(request: PageRequest): PageStateQueue =
        states.getOrPut(request.pageId) { PageStateQueue(viewModelScope) { values -> pages(request.spaceId).saveState(request.pageId, values) } }

    /** The pages others shared with the person. */
    val shared: SharedPagesModel by lazy { SharedPagesModel(this) }

    /** Makes the page the person agreed to, and opens it with Share open. It is theirs alone until they choose there. */
    fun createPage(ask: ReplyPageAsk, host: PageHost) {
        if (ask.busy) return
        ask.busy = true
        ask.failed = false
        viewModelScope.launch {
            val made = pages(ask.spaceId).fromReply(ask.botId, ask.groupId, ask.messageId)
            ask.busy = false
            if (made is Nadi2Result.Success) {
                if (host.replyAsk === ask) host.replyAsk = null
                host.open(PageRequest(made.value, "", ask.spaceId), then = PagePanelPart.SHARE)
            } else {
                ask.failed = true
            }
        }
    }

    fun shareOf(pageId: String, title: String, spaceId: String?, known: PageVisibility? = null, onChanged: (PageVisibility) -> Unit = {}) =
        PageShareModel(pages(spaceId), viewModelScope, pageId, title, known, onChanged)
}

/** The message box of the chat beside the open page. */
internal interface PageMessageBox {
    /** Puts what the page says over the box, for the person to write about. */
    fun quote(citation: PageCitation)

    /** Puts [text] in the box as an answer to the page. The person sends it. */
    fun reply(page: PageCitation, text: String)
}

/** Something to say in a line under the page. */
internal enum class PageNotice { ROUTINE_STARTED, ROUTINE_GONE, ROUTINE_CHANGED, ROUTINE_FAILED, UNSAVED, PUBLISHED, PUBLISH_FAILED }

/** A routine a page's button asked for. Nothing runs until the person says so, seeing its name. */
@Stable
internal class PageRoutineRun(val routineId: String, val preview: RoutinePreview) {
    /** Sent with each try, so the server runs it once. */
    val nonce: String = newNonce()
    var busy: Boolean by mutableStateOf(false)

    /** It may have started: the server's answer was lost. */
    var unsure: Boolean by mutableStateOf(false)
}

/**
 * One open page and all that it may do. It ends with the page: a reading or an answer that comes
 * after goes nowhere. What the page says is checked twice, by [PageBridge] for its form and here
 * for whether this page may ask for it now.
 */
@Stable
internal class PageTalk(private val host: PageHost, val desk: PageDesk, val request: PageRequest, val page: SavedPage) {
    private val life: CoroutineScope = desk.scope + SupervisorJob(desk.scope.coroutineContext[Job])
    private val api = desk.pages(request.spaceId)
    private val states = if (page.readerState != null && page.document != null) desk.stateOf(request) else null

    /** Who can open it now, which decides whether its buttons may run routines. */
    private var visibility: PageVisibility? = page.visibility

    private val asks = desk.asks && SavedPage.ASK in page.abilities && !request.shared && (page.botId != null || page.groupId != null)
    private val live = desk.live && page.version != null && !request.shared
    private val runs: Boolean get() = desk.runsRoutines && !request.shared && page.copy(visibility = visibility).offersRoutines

    val bridge: PageBridge = PageBridge.open(::gone, ::heard)
    private val records = api.boardsOf(page.id, life, desk.scope, bridge::say)

    /** Answers the bot's draft that shows in place of the page. */
    private var drafted: PageBoards? = null

    /** Whether the page can be seen, without which its sources are not read and its boards not followed. */
    var visible: Boolean = true
        set(value) {
            if (value && !field) states?.retry()
            field = value
            records.visible = value
            drafted?.records?.visible = value
        }
    var openLink: (String) -> Unit = {}
    var copy: (String) -> Boolean = { false }

    var notice: PageNotice? by mutableStateOf(null)
    var routine: PageRoutineRun? by mutableStateOf(null)
        private set
    private var preparing: Job? = null

    val share: PageShareModel? = if (desk.shares && !request.shared) desk.shareOf(page.id, page.title, request.spaceId, page.visibility) {
        visibility = it
        host.forget(request)
    } else {
        null
    }

    val comments: PageCommentsModel? = page.standing?.takeIf { desk.reviews }?.let { standing ->
        PageCommentsModel(
            desk.reviewsIn(request.spaceId), life, page.id, standing, page.openComments,
            onMarks = bridge::mark, askSections = bridge::askSections,
            onPublished = {
                host.forget(request)
                host.reloadNotice = PageNotice.PUBLISHED
                desk.scope.launch { host.load(again = true) }
            },
            onNotice = { notice = it },
            written = host.writtenOn(page.id),
        )
    }

    private val sources = PageSources(life, { api.source(page.id, page.version ?: 0, it) }, { api.sourceTicks(page.id, page.version ?: 0, it) }, { visible }) { id, reading ->
        bridge.say(PageAnswers.source(id, reading))
    }

    init {
        comments?.let {
            it.load()
            bridge.askSections()
        }
        states?.let { queue -> life.launch { queue.unsaved.collectLatest { if (it) notice = PageNotice.UNSAVED } } }
    }

    /** The document to show, where the page can be answered; null where it is only drawn. */
    fun document(quoteLabel: String?, commentLabel: String?, touch: Boolean): String? = page.document?.let {
        bridge.wrap(
            it,
            PageOffers(
                reply = quoteLabel != null, ask = asks, runRoutine = runs, live = live, records = desk.records, touch = touch,
                quoteLabel = quoteLabel, commentLabel = commentLabel.takeIf { comments != null },
            ),
        )
    }

    /** For one showing of a draft; null where its boards cannot be read. */
    fun draftBoards(): PageBoards? = if (!desk.records) null else PageBoards(api, page.id, life, desk.scope).also {
        it.records.visible = visible
        drafted = it
    }

    fun close() {
        life.cancel()
        comments?.close()
    }

    /** No web view shows the page any more. */
    private fun gone() = records.stop()

    private fun heard(heard: HeardFromPage) {
        when (val message = heard.message) {
            is PageMessage.Sections -> comments?.sections = message.sections
            is PageMessage.State -> states?.let {
                it.put(message.values)
                // The copy kept from before has the old ticks in it.
                host.forget(request)
            }
            is PageMessage.Source -> if (live) sources.asked(message.id) else bridge.say(PageAnswers.source(message.id, SourceReading.Problem(SourceProblem.FAILED)))
            is PageMessage.Records -> if (desk.records) records.asked(message, heard.allowed) else bridge.say(PageAnswers.recordsFailed(message.id))
            is PageMessage.Act -> act(message, heard.allowed)
        }
    }

    private fun act(message: PageMessage.Act, allowed: Boolean) {
        when (message) {
            // The page waits for an answer to these two, also to a no.
            is PageMessage.Ask -> if (allowed && asks) life.launch { bridge.say(PageAnswers.asked(message.id, api.ask(page.id, message.text, newNonce()))) } else bridge.say(PageAnswers.asked(message.id, null))
            is PageMessage.Copy -> bridge.say(PageAnswers.copied(message.id, allowed && copy(message.text)))
            else -> if (allowed) when (message) {
                is PageMessage.Quote -> toBox { it.quote(PageCitation(page.id, page.title, message.passage)) }
                is PageMessage.Reply -> toBox { it.reply(PageCitation(page.id, page.title), message.text) }
                is PageMessage.Comment -> comments?.let {
                    it.about(message.passage)
                    host.panel = PagePanelPart.COMMENTS
                }
                is PageMessage.OpenLink -> openLink(message.url)
                is PageMessage.RunRoutine -> prepare(message.id)
                else -> Unit
            }
        }
    }

    private fun toBox(put: (PageMessageBox) -> Unit) {
        val box = host.messageBox?.takeIf { !request.shared } ?: return
        put(box)
        // The box is under a page over the whole window.
        host.fullSize = false
    }

    /** Asks what the routine is called now, to show that before anything runs. */
    private fun prepare(routineId: String) {
        val version = page.version ?: return
        if (!runs || routine != null) return
        preparing?.cancel()
        preparing = life.launch {
            when (val found = api.routine(page.id, version, routineId)) {
                is Nadi2Result.Success -> routine = PageRoutineRun(routineId, found.value)
                is Nadi2Result.Failure -> notice = PageNotice.ROUTINE_GONE
            }
        }
    }

    /** The person pressed Run. */
    fun run(run: PageRoutineRun) {
        val version = page.version ?: return
        if (run.busy || run !== routine) return
        run.busy = true
        desk.scope.launch {
            val result = api.runRoutine(page.id, version, run.routineId, run.preview, run.nonce)
            run.busy = false
            if (result is Nadi2Result.Failure && result.error.unsure) {
                run.unsure = true
                return@launch
            }
            if (routine === run) routine = null
            notice = when {
                result is Nadi2Result.Success -> PageNotice.ROUTINE_STARTED
                ((result as Nadi2Result.Failure).error as? Nadi2Error.Http)?.status == 409 -> PageNotice.ROUTINE_CHANGED
                else -> PageNotice.ROUTINE_FAILED
            }
        }
    }

    fun leaveRoutine() {
        if (routine?.busy != true) routine = null
    }
}

/** Reads the page of [request] as whoever asks may see it. */
internal suspend fun PageDesk.readShared(request: PageRequest): Nadi2Result<SavedPage> = reviewsIn(request.spaceId).page(request.pageId).map { it.saved }
