package com.nadi2.client.ui.meetings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.meetings.Meeting
import com.nadi2.client.data.meetings.MeetingChat
import com.nadi2.client.data.meetings.MeetingState
import com.nadi2.client.data.meetings.Meetings
import com.nadi2.client.data.meetings.SessionMeetingServer
import com.nadi2.client.data.meetings.StartProblem
import com.nadi2.client.ui.ChatFeature
import com.nadi2.client.ui.ChatPlace
import com.nadi2.client.ui.PlaceAction
import com.nadi2.client.ui.components.ConfirmDialog
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.meeting_delete_body
import com.nadi2.client.ui.resources.meeting_delete_confirm
import com.nadi2.client.ui.resources.meeting_delete_title
import com.nadi2.client.ui.resources.meeting_keep_recording
import com.nadi2.client.ui.resources.meeting_quit_body
import com.nadi2.client.ui.resources.meeting_quit_confirm
import com.nadi2.client.ui.resources.meeting_quit_title
import com.nadi2.client.ui.resources.meeting_record
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource

/** A page of the recorder, in the place of the chat it belongs to. */
internal sealed interface MeetingPage {
    val chat: MeetingChat

    /** Before a recording starts: who the words go to, and Start. */
    @Stable
    class New(chat: MeetingChat) : MeetingPage {
        override var chat by mutableStateOf(chat)

        /** The server said which chat it is and who reads it, or did not answer. */
        var looked by mutableStateOf(false)
        var starting by mutableStateOf(false)
        var problem: StartProblem? by mutableStateOf(null)
    }

    /** One recording, while it goes on and after. */
    class Of(val meeting: Meeting) : MeetingPage {
        override val chat get() = meeting.state.value.record.chat
    }

    /** What this device has from one chat. */
    class Recordings(override val chat: MeetingChat) : MeetingPage
}

internal sealed interface MeetingQuestion {
    class Delete(val meeting: Meeting) : MeetingQuestion

    /** Something, such as quitting, would end the recording. */
    class Stop(val then: () -> Unit) : MeetingQuestion
}

/**
 * The meeting recorder for the app's screens. It lives as long as the app: the [meetings] and the
 * page that is open belong to no chat, so opening another one ends nothing. Used from the main thread.
 */
@Stable
class MeetingHost(
    val meetings: Meetings,
    session: SessionManager,
    private val device: MeetingDevice,
    internal val scope: CoroutineScope,
) {
    private var open by mutableStateOf(emptyList<MeetingPage>())

    /** The recording that is about to start, from its page. */
    private var starting: Pair<MeetingPage.New, Job>? = null

    /** The open pages, the shown one last. Leaving the page of a recording that has not started yet gives it up. */
    internal var pages: List<MeetingPage>
        get() = open
        private set(value) {
            open = value
            starting?.let { (page, start) -> if (page !in value) start.cancel() }
        }

    internal val page: MeetingPage? get() = pages.lastOrNull()

    /** The recording to show as soon as its chat is open, in another organization. */
    internal var returning: Meeting? by mutableStateOf(null)

    internal var question: MeetingQuestion? by mutableStateOf(null)

    /** In Settings: the list of all recordings is open, and one of them over it. */
    internal var listInSettings by mutableStateOf(false)
    internal var meetingInSettings: Meeting? by mutableStateOf(null)

    /** The phone would show the clock and Stop outside the app, but the person turned that off. */
    internal val cardIsOff: Boolean get() = device.card?.allowed == false

    init {
        scope.launch {
            session.state.collect {
                when (it) {
                    SessionState.Loading -> Unit
                    is SessionState.SignedIn -> meetings.signedIn(it.config.baseUrl, it.token)
                    is SessionState.SignedOut -> signedOut()
                }
            }
        }
        scope.launch { meetings.current.collect { if (it != null) scope.launch { accompany(it) } } }
    }

    /** The card stands while it records, and the app may go on until the words are there and sent. */
    private suspend fun accompany(meeting: Meeting) {
        var shown = false
        var finish: (() -> Unit)? = null
        try {
            meeting.state.first { state ->
                if (state.phase == MeetingState.Phase.RECORDING && !shown) {
                    shown = true
                    device.card?.show(state.record.chat, state.millis)
                }
                state.phase == MeetingState.Phase.SAVING || !state.live
            }
            finish = device.finish()
            if (shown) device.card?.hide()
            shown = false
            withTimeoutOrNull(FINISHING) { meeting.state.first { !it.live && !it.transcribing && !it.sending && !it.sendWhenDone && (it.complete || it.pause != null) } }
        } finally {
            if (shown) device.card?.hide()
            finish?.invoke()
        }
    }

    /** Opens the recorder for [chat]. What is recorded already comes first, as there is one at a time. */
    internal fun openNew(chat: MeetingChat) {
        pages = listOf(MeetingPage.New(chat))
    }

    internal fun show(meeting: Meeting) {
        returning = null
        pages = listOf(MeetingPage.Of(meeting))
    }

    internal fun openRecordings(chat: MeetingChat) {
        val open = pages.indexOfLast { it is MeetingPage.Recordings }
        pages = if (open >= 0) pages.take(open + 1) else pages + MeetingPage.Recordings(chat)
        meetings.refresh()
    }

    internal fun openSaved(id: String) {
        scope.launch {
            val from = page
            val meeting = meetings.open(id) ?: return@launch
            if (page === from) pages = pages + MeetingPage.Of(meeting)
        }
    }

    internal fun openInSettings(id: String) {
        scope.launch { meetingInSettings = meetings.open(id) }
    }

    /** Back to the page before, or to the chat. False when no page is open. */
    internal fun back(): Boolean = pages.isNotEmpty().also { pages = pages.dropLast(1) }

    /** Another page or chat is opened. The recording goes on. */
    internal fun close() {
        if (pages.isNotEmpty()) pages = emptyList()
    }

    internal fun backInSettings(): Boolean = when {
        meetingInSettings != null -> true.also { meetingInSettings = null }
        listInSettings -> true.also { listInSettings = false }
        else -> false
    }

    internal fun closeInSettings() {
        meetingInSettings = null
        listInSettings = false
    }

    /** Asks the server who reads the chat, for the words the person agrees to. */
    internal suspend fun look(page: MeetingPage.New) {
        if (page.looked) return
        page.chat = withTimeoutOrNull(LOOKING) { meetings.look(page.chat) } ?: page.chat.copy(threadId = null, privacy = null)
        page.looked = true
    }

    internal fun start(page: MeetingPage.New) {
        if (page.starting) return
        page.starting = true
        page.problem = null
        val start = scope.launch(start = CoroutineStart.LAZY) {
            val problem = try {
                meetings.start(page.chat)
            } finally {
                if (starting?.first === page) starting = null
                page.starting = false
            }
            when (problem) {
                null -> meetings.current.value?.let { if (this@MeetingHost.page === page) pages = pages.dropLast(1) + MeetingPage.Of(it) }
                // The person said no a moment ago.
                StartProblem.NoConsent -> Unit
                else -> {
                    if (problem is StartProblem.ChatChanged) page.chat = problem.now
                    page.problem = problem
                }
            }
        }
        starting = page to start
        start.start()
    }

    internal fun stop(meeting: Meeting, send: Boolean) {
        // Begun at once, so that a second press finds it stopping.
        scope.launch(start = CoroutineStart.UNDISPATCHED) { meeting.stop(send) }
    }

    /** Stop, pressed outside the app: what is recorded is saved, and [done] is called once it is. */
    fun stopAndSave(done: () -> Unit = {}) {
        scope.launch {
            meetings.stop()
            done()
        }
    }

    /**
     * Whether [then], which would end a recording, has to wait: the person is asked first, and it
     * runs once they agreed and the recording is saved.
     */
    fun asksBefore(then: () -> Unit): Boolean {
        if (!meetings.recording) return false
        question = MeetingQuestion.Stop(then)
        return true
    }

    internal fun delete(meeting: Meeting) {
        pages = pages.filterNot { (it as? MeetingPage.Of)?.meeting === meeting }
        if (meetingInSettings === meeting) meetingInSettings = null
        scope.launch { meetings.delete(meeting) }
    }

    /** The person signs out: what is recorded is saved first, while the app is still theirs. */
    internal suspend fun signedOut() {
        pages = emptyList()
        returning = null
        question = null
        closeInSettings()
        meetings.signedOut()
    }

    /** The account is gone, and its recordings on this device go with it. */
    internal suspend fun accountDeleted() {
        pages = emptyList()
        closeInSettings()
        meetings.deleteAll()
    }

    companion object {
        private val LOOKING = 8.seconds
        private val FINISHING = 10.minutes

        /** The recorder of this device for the whole life of the app; null where meetings are not recorded. */
        fun create(session: SessionManager, device: MeetingDevice? = meetingDevice()): MeetingHost? {
            if (device == null) return null
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            val meetings = Meetings(device.disk, device.microphone, SessionMeetingServer(session), scope, device.stayAwake, now = { Clock.System.now().toEpochMilliseconds() })
            return MeetingHost(meetings, session, device, scope)
        }
    }
}

/** The app's recorder; null where meetings are not recorded. */
val LocalMeetings = staticCompositionLocalOf<MeetingHost?> { null }

/** Leads back to the recording that goes on, in the chat it belongs to, from wherever the person is. */
internal val LocalOpenMeeting = staticCompositionLocalOf<() -> Unit> { {} }

/** Puts the recorder in the plus menu of a bot's chat. */
internal class MeetingFeature(private val host: MeetingHost, private val spaceOf: (ChatRow) -> String?) : ChatFeature {
    @Composable
    override fun composerActions(chat: ChatPlace): List<PlaceAction> {
        val row = chat.row
        if (row.kind != ChatRow.Kind.BOT) return emptyList()
        val back = LocalOpenMeeting.current
        return listOf(
            PlaceAction(stringResource(Res.string.meeting_record), Nadi2Icons.AudioLines) {
                if (host.meetings.recording) back()
                else host.openNew(MeetingChat(row.id, row.name, row.color, row.logoAvatar, spaceOf(row)))
            },
        )
    }
}

/** What the recorder asks before it deletes or stops, over whatever is open. */
@Composable
fun MeetingQuestions(host: MeetingHost) {
    val question = host.question ?: return
    val dismiss = { host.question = null }
    when (question) {
        is MeetingQuestion.Delete -> ConfirmDialog(
            title = stringResource(Res.string.meeting_delete_title),
            message = stringResource(Res.string.meeting_delete_body),
            confirmLabel = stringResource(Res.string.meeting_delete_confirm),
            destructive = true,
            onConfirm = {
                dismiss()
                host.delete(question.meeting)
            },
            onDismiss = dismiss,
        )
        is MeetingQuestion.Stop -> ConfirmDialog(
            title = stringResource(Res.string.meeting_quit_title),
            message = stringResource(Res.string.meeting_quit_body),
            confirmLabel = stringResource(Res.string.meeting_quit_confirm),
            destructive = true,
            onConfirm = {
                dismiss()
                host.stopAndSave(question.then)
            },
            onDismiss = dismiss,
            dismissLabel = stringResource(Res.string.meeting_keep_recording),
        )
    }
}

/** Closes the recorder's page as soon as [place] is somewhere else than [stays]. */
@Composable
internal fun ClosesMeetingPage(host: MeetingHost?, vararg place: Any?, stays: (MeetingPage) -> Boolean) {
    if (host != null) LaunchedEffect(*place) { host.page?.let { if (!stays(it)) host.close() } }
}
