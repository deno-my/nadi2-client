package com.nadi2.client.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nadi2.client.api.AppApiTransport
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.apps.TeamChat
import com.nadi2.client.data.apps.TeamChatAsksStore
import com.nadi2.client.data.apps.TeamChatsApi
import com.nadi2.client.data.apps.waiting
import com.nadi2.client.data.apps.waitsForAnswer
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.SecretKind
import com.nadi2.client.data.vault.VaultItem
import com.nadi2.client.data.vault.savedContacts
import com.nadi2.client.ui.apps.title
import com.nadi2.client.ui.cards.CardHost
import com.nadi2.client.ui.cards.AskFormState
import com.nadi2.client.ui.cards.DraftFormState
import com.nadi2.client.ui.cards.LocalCardHost
import com.nadi2.client.ui.cards.LoginFormHost
import com.nadi2.client.ui.cards.MessageCards
import com.nadi2.client.ui.cards.SecretFormHost
import com.nadi2.client.ui.cards.ToolFormState
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.SectionHeader
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.needsyou.NeedsYouCount
import com.nadi2.client.ui.needsyou.needsYou
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.team_asks_again
import com.nadi2.client.ui.resources.team_asks_answer
import com.nadi2.client.ui.resources.team_asks_close
import com.nadi2.client.ui.resources.team_asks_empty
import com.nadi2.client.ui.resources.team_asks_failed
import com.nadi2.client.ui.resources.team_asks_gone
import com.nadi2.client.ui.resources.team_asks_section
import com.nadi2.client.ui.resources.team_asks_send
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** A team chat with [count] things that wait for the person. */
data class WaitingTeamChat(val chat: TeamChat, val spaceId: String, val count: Int)

/** The team chats, such as Slack channels, whose run waits for an answer from the person who brought them in. */
@Stable
internal class TeamChatQuestions(
    private val transportIn: (spaceId: String) -> AppApiTransport,
    /** A run started or ended somewhere. */
    private val changes: Flow<Unit>,
) : ViewModel() {
    /** Reads and answers run here, and go on when what shows them leaves the screen. */
    val scope: CoroutineScope get() = viewModelScope

    private val mutableWaiting = MutableStateFlow<List<WaitingTeamChat>>(emptyList())
    val waiting: StateFlow<List<WaitingTeamChat>> = mutableWaiting.asStateFlow()

    private var spaces: List<String> = emptyList()

    /** Reads what waits in [spaceIds]. A Space that cannot be read keeps what it showed. */
    suspend fun load(spaceIds: List<String> = spaces) {
        spaces = spaceIds
        val before = mutableWaiting.value.groupBy { it.spaceId }
        mutableWaiting.value = spaceIds.flatMap { spaceId ->
            val api = TeamChatsApi(transportIn(spaceId))
            when (val read = api.list()) {
                is Nadi2Result.Success -> {
                    val counts = api.waiting(read.value.chats)
                    read.value.chats.mapNotNull { chat -> counts[chat.id]?.let { WaitingTeamChat(chat, spaceId, it) } }
                }
                is Nadi2Result.Failure -> before[spaceId].orEmpty()
            }
        }
    }

    fun asksOf(chat: WaitingTeamChat) = TeamChatAsksStore(TeamChatsApi(transportIn(chat.spaceId)), chat.chat.id)

    suspend fun billingContactsOf(chat: WaitingTeamChat): List<VaultItem> = savedContacts(transportIn(chat.spaceId))

    /** Runs [read] now, when the window is looked at again, and shortly after a run started or ended. */
    @Composable
    fun KeepRead(key: Any, read: suspend () -> Unit) {
        val window = LocalWindowInfo.current
        LaunchedEffect(this, key) {
            var reading = scope.launch { read() }
            merge(snapshotFlow { window.isWindowFocused }.drop(1).filter { it }.map { }, changes).collectLatest {
                // Runs come in bursts, which one read answers.
                delay(SETTLE)
                reading.cancel()
                reading = scope.launch { read() }
            }
        }
    }

    private companion object {
        val SETTLE = 1.seconds
    }
}

/** The team chats of [spaceIds] that wait for the person, over the chats; nothing while none does. */
@Composable
internal fun WaitingTeamChatsSection(questions: TeamChatQuestions, spaceIds: List<String>, open: WaitingTeamChat?, onOpen: (WaitingTeamChat) -> Unit) {
    questions.KeepRead(spaceIds) { questions.load(spaceIds) }
    val waiting by questions.waiting.collectAsState()
    val shown = waiting.filter { it.spaceId in spaceIds }
    if (shown.isEmpty()) return
    Column {
        SectionHeader(stringResource(Res.string.team_asks_section))
        for (chat in shown) androidx.compose.runtime.key(chat.chat.id) { WaitingRow(chat, selected = open?.chat?.id == chat.chat.id) { onOpen(chat) } }
    }
}

@Composable
private fun WaitingRow(waiting: WaitingTeamChat, selected: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(Nadi2Radius.row))
            .background(if (selected) colors.sidebarAccent else if (hovered) colors.sidebarHover else Color.Transparent)
            .hoverable(interaction).clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .height(34.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { Nadi2Icon(Nadi2Icons.Hand, 16.dp, colors.needsYou) }
        Text(waiting.chat.title(), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        NeedsYouCount(waiting.count)
    }
}

/** What one team chat's runs wait on, in the chat's place: each question or permission as its card, with a field for the person's own words. */
@Composable
internal fun TeamChatQuestionsPane(questions: TeamChatQuestions, open: WaitingTeamChat) {
    val store = remember(questions, open.chat.id) { questions.asksOf(open) }
    questions.KeepRead(store) { store.refresh() }
    val state by store.state.collectAsState()
    val scope = questions.scope
    // An answer also changes what the list says still waits.
    val then = { sent: Boolean -> if (sent) scope.launch { questions.load() } }
    val forms = remember(store) { HashMap<String, ToolFormState>() }
    val drafts = remember(store) { HashMap<String, DraftFormState>() }
    val asks = remember(store) { HashMap<String, AskFormState>() }
    var formFor by remember(store) { mutableStateOf<String?>(null) }
    val host = CardHost(
        access = { _, _ -> CardAccess.OPEN },
        sent = state.sends::get,
        onAnswer = { id, answer -> scope.launch { then(store.answer(id, answer)) } },
        onDismiss = { id -> scope.launch { then(store.dismiss(id)) } },
        onChoose = { _, _ -> }, onDismissChoice = { }, onConnectApp = { _, _ -> }, onToolAnswer = { _, _ -> },
        onSecret = { id, value -> scope.launch { then(store.answerSecret(id, value)) } },
        onOpenForm = { formFor = it },
        forms = forms, drafts = drafts, asks = asks, onPicks = { id, picks -> scope.launch { then(store.answer(id, picks)) } },
    )
    val messages = state.asks?.messages
    val asked = messages?.firstOrNull { it.id == formFor }?.parts?.firstNotNullOfOrNull { part -> (part as? MessagePart.Secret)?.takeIf { it.waitsForAnswer } }
    if (asked != null) {
        val id = formFor!!
        val closeIf = { sent: Boolean ->
            if (sent && formFor == id) formFor = null
            then(sent)
        }
        if (asked.kind == SecretKind.LOGIN) LoginFormHost(
            asked, state.sends[id],
            onSend = { values, remember -> scope.launch { closeIf(store.answerLogin(id, values, remember)) } },
            onDismissRequest = { scope.launch { closeIf(store.dismiss(id)) } },
            onClose = { formFor = null },
        ) else androidx.compose.runtime.key(id) {
            SecretFormHost(
                asked, state.sends[id], { questions.billingContactsOf(open) },
                onSend = { value, failed -> scope.launch { store.answerSecret(id, value).also { if (!it) failed() }.let(closeIf) } },
                onDismissRequest = { failed -> scope.launch { store.dismiss(id).also { if (!it) failed() }.let(closeIf) } },
                onClose = { formFor = null },
            )
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        when {
            state.gone -> Quiet(stringResource(Res.string.team_asks_gone))
            state.failed -> EmptyState(
                stringResource(Res.string.team_asks_failed), "", icon = Nadi2Icons.CircleQuestionMark,
                actionLabel = stringResource(Res.string.team_asks_again), actionIcon = Nadi2Icons.RefreshCw, onAction = { scope.launch { store.refresh() } },
            )
            messages == null -> Unit
            messages.isEmpty() -> Quiet(stringResource(Res.string.team_asks_empty))
            else -> androidx.compose.runtime.CompositionLocalProvider(LocalCardHost provides host) {
                Column(
                    Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(Nadi2Spacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.lg),
                ) {
                    for (message in messages) androidx.compose.runtime.key(message.id) {
                        Question(message, busy = state.sends[message.id]?.busy == true) { answer, onSent ->
                            scope.launch {
                                val sent = store.answer(message.id, answer)
                                if (sent) onSent()
                                then(sent)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The same as a page of its own, in a window too narrow for the list beside it. */
@Composable
internal fun TeamChatQuestionsPage(questions: TeamChatQuestions, open: WaitingTeamChat, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        TopBar(
            hairline = true,
            leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.team_asks_close), onBack) },
            center = { Text(open.chat.title(), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
        TeamChatQuestionsPane(questions, open)
    }
}

@Composable
private fun Quiet(text: String) = Text(
    text, Modifier.widthIn(max = COLUMN).fillMaxWidth().padding(Nadi2Spacing.lg), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.body,
)

@Composable
private fun Question(message: ChatMessage, busy: Boolean, onAnswer: (answer: String, onSent: () -> Unit) -> Unit) {
    val waiting = message.copy(parts = message.parts.filter { it.waitsForAnswer })
    Column(Modifier.widthIn(max = COLUMN).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
        MessageCards(waiting)
        // A question with options has a row for the person's own words; a permission takes only its buttons.
        if (waiting.parts.none { it is MessagePart.Ask && !it.approval && it.draft == null && it.actions.isEmpty() }) return@Column
        val typed = remember { TextFieldState() }
        val send = {
            val answer = typed.text.toString().trim()
            if (answer.isNotEmpty() && !busy) onAnswer(answer) { typed.edit { replace(0, length, "") } }
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            Nadi2TextField(typed, stringResource(Res.string.team_asks_answer), Modifier.weight(1f), enabled = !busy, singleLine = false, label = stringResource(Res.string.team_asks_answer))
            Nadi2Button(stringResource(Res.string.team_asks_send), send, enabled = !busy && typed.text.isNotBlank())
        }
    }
}

/** As wide as a card, so that the reply under it lines up. */
private val COLUMN = 520.dp
