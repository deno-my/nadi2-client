package com.nadi2.client.ui.pointask

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.point.PointBot
import com.nadi2.client.data.point.PointSending
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.ServerCardStatus
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.transcriptView
import com.nadi2.client.data.thread.waitsForPerson
import com.nadi2.client.data.thread.botsAtWork
import com.nadi2.client.ui.BotsPausedCard
import com.nadi2.client.ui.ChatHeader
import com.nadi2.client.ui.ChatItem
import com.nadi2.client.ui.ChatRowItem
import com.nadi2.client.ui.FailedReply
import com.nadi2.client.ui.FileNoticeToast
import com.nadi2.client.ui.LiveReply
import com.nadi2.client.ui.LocalChatChoices
import com.nadi2.client.ui.LocalOpenSteps
import com.nadi2.client.ui.MessageRow
import com.nadi2.client.ui.OpenSteps
import com.nadi2.client.ui.PLAN_ENDED
import com.nadi2.client.ui.RetryLine
import com.nadi2.client.ui.RunErrorFixes
import com.nadi2.client.ui.WorkingGap
import com.nadi2.client.ui.calls.CallCard
import com.nadi2.client.ui.cards.CardHost
import com.nadi2.client.ui.cards.AskFormState
import com.nadi2.client.ui.cards.DraftFormState
import com.nadi2.client.ui.cards.LocalCardHost
import com.nadi2.client.ui.cards.ToolFormState
import com.nadi2.client.ui.chatItems
import com.nadi2.client.ui.chatRows
import com.nadi2.client.ui.chatTimeLabels
import com.nadi2.client.ui.bots.BotStates
import com.nadi2.client.ui.bots.FollowBots
import com.nadi2.client.ui.bots.LocalBotStates
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.DropdownChoice
import com.nadi2.client.ui.components.JumpToNewest
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dropdown
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.OfflineBanner
import com.nadi2.client.ui.components.cannotReach
import com.nadi2.client.ui.components.rememberAwayFromNewest
import com.nadi2.client.ui.components.workingRowHeight
import com.nadi2.client.ui.files.ChatFileHost
import com.nadi2.client.ui.files.LocalChatFileHost
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.isStepsOnly
import com.nadi2.client.ui.needsyou.OnlyInChat
import com.nadi2.client.ui.needsyou.cardWords
import com.nadi2.client.ui.pages.LocalOpenPage
import com.nadi2.client.ui.pulledUp
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.resources.home_offline
import com.nadi2.client.ui.resources.pointask_ask_more
import com.nadi2.client.ui.resources.pointask_change_bot
import com.nadi2.client.ui.resources.routine_open_chat
import com.nadi2.client.ui.shown
import com.nadi2.client.ui.text
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import com.nadi2.client.ui.userText
import com.nadi2.client.ui.WorkingRows
import com.nadi2.client.ui.workingRoom
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import org.jetbrains.compose.resources.stringResource

/** The answer [panel]: its bot, what was asked and answered, drawn as in the chat, and the box to ask more. [bar] is for the strip at the top, which moves it. */
@Composable
fun AnswerView(panel: AnswerPanel, modifier: Modifier = Modifier, bar: Modifier = Modifier) {
    val talk by panel.talk.collectAsState()
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(20.dp)
    val scope = rememberCoroutineScope()
    val states = remember { BotStates(scope) }
    CompositionLocalProvider(LocalBotStates provides states) {
        FollowBots(talk.chat.store, talk.bot.id)
        Column(modifier.size(PanelPlace.WIDTH.dp, PanelPlace.HEIGHT.dp).menuShadow(shape).clip(shape).background(colors.background).border(Nadi2Layout.hairline, colors.glassStroke, shape)) {
            TopStrip(panel, talk.bot, bar)
            key(talk) { Exchange(panel, talk, Modifier.weight(1f)) }
            AskMore(panel)
        }
    }
}

@Composable
private fun TopStrip(panel: AnswerPanel, asked: PointBot, modifier: Modifier) = Box(modifier.fillMaxWidth().height(52.dp).padding(horizontal = 12.dp)) {
    val bots by panel.bots.collectAsState()
    val bot = bots?.firstOrNull { it.id == asked.id } ?: asked
    val others = bots.orEmpty().size > 1
    var choosing by remember { mutableStateOf(false) }
    Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), panel.onClose, Modifier.align(Alignment.CenterStart), iconSize = 16.dp, size = 28.dp)
    Box(Modifier.align(Alignment.Center)) {
        Row(
            Modifier.clip(CircleShape).background(Nadi2Theme.colors.secondary)
                .clickable(enabled = others && panel.writing.editable, onClickLabel = stringResource(Res.string.pointask_change_bot), role = Role.DropdownList) { choosing = true }
                .height(Nadi2Layout.controlHeight).padding(horizontal = 10.dp),
            Arrangement.spacedBy(Nadi2Spacing.sm), Alignment.CenterVertically,
        ) {
            Face(bot, panel.faceOf, 18.dp)
            Text(bot.name, Modifier.widthIn(max = 160.dp), color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (others) Nadi2Icon(Nadi2Icons.ChevronDown, 14.dp, Nadi2Theme.colors.mutedForeground)
        }
        Nadi2Dropdown(choosing, { choosing = false }) {
            for (one in bots.orEmpty()) DropdownChoice(one.name, checked = one.id == bot.id, picks = true) {
                choosing = false
                panel.changeBot(one)
            }
        }
    }
    Nadi2Button(stringResource(Res.string.routine_open_chat), panel::openChat, Modifier.align(Alignment.CenterEnd), variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.ExternalLink)
}

/** What was said since the first question, by the chat's own rows and states. What cannot be done here leads to the chat. */
@Composable
private fun Exchange(panel: AnswerPanel, talk: AnswerPanel.Talk, modifier: Modifier) {
    val store = talk.chat.store
    val chat by store.state.collectAsState()
    val state = remember(chat) { talk.chat.exchange(chat) }
    val bot = talk.bot
    val header = remember(bot) { ChatHeader(bot.name, bot.color, group = false) { size -> BotAvatar(bot.color, bot.id, size) } }
    val choices = LocalChatChoices.current
    val scope = rememberCoroutineScope()
    val writing = remember(state.writing, choices) { state.writing.map { it.shown(choices) } }
    val atWork = remember(state.writing, choices.streamReplies) { botsAtWork(state.writing, group = false, streamed = choices.streamReplies) }
    val labels = chatTimeLabels()
    val items = remember(state.messages, state.helpers, state.runTriggers, state.userId, choices.toolActivity, labels) {
        val shown = transcriptView(state.shown, state.runTriggers, state.userId).messages.filter { choices.toolActivity || !it.isStepsOnly }
        chatItems(shown, Clock.System.now(), TimeZone.currentSystemDefault(), group = false, labels).filter { it is ChatItem.Message || it is ChatItem.Call }
    }
    val paused = state.failures.any { it.message.trim() == PLAN_ENDED }
    val waiting = rememberWaitingElsewhere(chat, state)
    val rows = remember(items, state.failures, writing, atWork, waiting) {
        chatRows(items, state.failures.filter { it.message.trim() != PLAN_ENDED }, writing, atWork).filterNot { waiting.isNotEmpty() && it is ChatRowItem.Working && it.bots.isEmpty() }
    }
    val forms = remember { HashMap<String, ToolFormState>() }
    val drafts = remember { HashMap<String, DraftFormState>() }
    val asks = remember { HashMap<String, AskFormState>() }
    val steps = remember { OpenSteps() }
    var notice by remember { mutableStateOf<String?>(null) }
    val cards = CardHost(
        access = chat::cardAccess,
        sent = chat.answers::get,
        onAnswer = { id, answer -> scope.launch { store.answer(id, answer) } },
        onDismiss = { id -> scope.launch { store.dismiss(id) } },
        onChoose = { id, option -> scope.launch { store.choose(id, option) } },
        onDismissChoice = { id -> scope.launch { store.dismissChoice(id) } },
        onConnectApp = { _, _ -> panel.openChat() },
        onToolAnswer = { id, values -> scope.launch { store.answerToolQuestion(id, values) } },
        onSecret = { _, _ -> panel.openChat() },
        onOpenForm = { panel.openChat() },
        forms = forms, drafts = drafts, asks = asks, onPicks = { id, picks -> scope.launch { store.answer(id, picks) } }, savedRule = chat.savedRules::get,
    )
    val files = remember(store) { ChatFileHost(store.target, onOpenImage = { panel.openChat() }, onNotice = { notice = it }) }
    val list = rememberLazyListState()
    LaunchedEffect(items.lastOrNull()?.key) {
        if ((items.lastOrNull() as? ChatItem.Message)?.message?.clientNonce != null || list.firstVisibleItemIndex <= 2) list.animateScrollToItem(0)
    }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(NOTICE_MILLIS)
        notice = null
    }
    Column(modifier.fillMaxWidth()) {
        if (chat.offline) OfflineBanner(stringResource(Res.string.home_offline, cannotReach()), trying = chat.trying, onRetry = { scope.launch { store.load(userInitiated = true) } })
        else chat.error?.let { RetryLine(it.userText()) { scope.launch { store.load(userInitiated = true) } } }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CompositionLocalProvider(LocalCardHost provides cards, LocalChatFileHost provides files, LocalOpenSteps provides steps, LocalOpenPage provides { _, _ -> panel.openChat() }) {
                LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(horizontal = 14.dp, vertical = 6.dp), reverseLayout = true, verticalArrangement = Arrangement.spacedBy(Nadi2Theme.dimens.messageGap, Alignment.Top)) {
                    items(waiting.asReversed(), key = { "waits-${it.id}" }) { OnlyInChat(it.id, it.card, it.words, panel::openChat) }
                    items(rows.asReversed(), key = { it.key }) { row ->
                        when (row) {
                            is ChatRowItem.Working -> Box(Modifier.fillMaxWidth().pulledUp(Nadi2Theme.dimens.messageGap - WorkingGap).heightIn(min = workingRowHeight()), Alignment.CenterStart) {
                                WorkingRows(row.bots, header, emptyMap())
                            }
                            is ChatRowItem.Live -> LiveReply(row.run, header, emptyMap())
                            is ChatRowItem.Failed -> FailedReply(row.failure, RunErrorFixes(), onRetry = { scope.launch { store.retry(row.failure.runId) } }, botName = bot.name)
                            is ChatRowItem.Item -> (row.item as? ChatItem.Call)?.let { CallCard(it.call, bot.name, wide = false) } ?: (row.item as? ChatItem.Message)?.let { item ->
                                val there = item.message.parts.filter { it.needsChat }
                                val rest = item.message.parts - there
                                Column(verticalArrangement = Arrangement.spacedBy(Nadi2Theme.dimens.messageGap)) {
                                    if (rest.isNotEmpty()) MessageRow(if (there.isEmpty()) item else item.copy(message = item.message.copy(parts = rest)), header, emptyMap(), onQuote = null, onResend = store::resend, onDiscard = store::discard)
                                    for (card in there) OnlyInChat(item.message.id, card, item.message.cardWords, panel::openChat)
                                }
                            }
                        }
                    }
                }
            }
            JumpToNewest(rememberAwayFromNewest(list, room = workingRoom()), onClick = { scope.launch { list.animateScrollToItem(0) } }, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
            notice?.let { FileNoticeToast(it, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) }
        }
        state.notice?.let { Text(it.text(), Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = Nadi2Theme.colors.destructive, style = Nadi2Theme.type.caption) }
        if (paused) BotsPausedCard(onResubscribe = null, Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp))
    }
}

/** Something the bot waits for that no row of the panel shows. [card] is null while it is not known what. */
private data class WaitingElsewhere(val id: String, val card: MessagePart?, val words: String)

/**
 * What the bot waits for from this person outside [exchange]: a card from before the question, or one the chat as
 * loaded does not have. Without a word about it the panel would only stand still.
 */
@Composable
private fun rememberWaitingElsewhere(chat: ThreadState, exchange: ThreadState): List<WaitingElsewhere> {
    if (exchange.messages.isEmpty()) return emptyList()
    val here = exchange.messages.mapTo(HashSet(), ChatMessage::id)
    val known = chat.needingYou
    val unknown = chat.runs.firstOrNull { run ->
        run.waiting && (run.userId == null || chat.userId == null || run.userId == chat.userId) && known.none { it.runId == run.runId } &&
            chat.messages.none { it.runId == run.runId && chat.answers[it.id]?.busy == true }
    }?.runId
    // An answer just given takes a moment to set the run going again.
    var lasts by remember(unknown) { mutableStateOf(false) }
    LaunchedEffect(unknown) {
        delay(UNKNOWN_MILLIS)
        lasts = unknown != null
    }
    return known.filter { it.id !in here }.map { WaitingElsewhere(it.id, it.parts.firstOrNull { part -> part.waitsForPerson }, it.cardWords) } +
        listOfNotNull(unknown?.takeIf { lasts }?.let { WaitingElsewhere(it, null, "") })
}

/** A card that takes a secret, a sign-in or a look at more than the panel has. */
private val MessagePart.needsChat: Boolean get() = when (this) {
    is MessagePart.Secret, is MessagePart.Computer -> waitsForPerson
    is MessagePart.AppConnect -> !connected
    is MessagePart.ServerApproval -> status == ServerCardStatus.PENDING
    is MessagePart.SkillInstall, is MessagePart.SkillDraft -> true
    else -> false
}

@Composable
private fun AskMore(panel: AnswerPanel) {
    val writing = panel.writing
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(22.dp)
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(panel, writing.dictates) { focus.requestFocus() }
    Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp).fillMaxWidth().background(colors.popover, shape).border(Nadi2Layout.hairline, colors.glassStroke, shape)) {
        Row(Modifier.padding(start = if (writing.dictates) 10.dp else 14.dp, end = 7.dp, top = 7.dp, bottom = 7.dp), Arrangement.spacedBy(10.dp), Alignment.Bottom) {
            Asking(writing, panel::send) { QuestionField(
                writing, stringResource(Res.string.pointask_ask_more),
                Modifier.fillMaxWidth().padding(vertical = 5.dp).focusRequester(focus).onPreviewKeyEvent { event ->
                    // While an input method writes, its keys are its own.
                    if (event.type != KeyEventType.KeyDown || event.isMetaPressed || event.isCtrlPressed || event.isAltPressed || writing.text.composition != null) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.Enter, Key.NumPadEnter -> if (event.isShiftPressed) return@onPreviewKeyEvent false else panel.send()
                        Key.Tab -> focusManager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                },
                maxLines = 4,
            ) }
        }
        BelowWords(writing)
    }
}

private const val NOTICE_MILLIS = 2_500L
private const val UNKNOWN_MILLIS = 1_500L
