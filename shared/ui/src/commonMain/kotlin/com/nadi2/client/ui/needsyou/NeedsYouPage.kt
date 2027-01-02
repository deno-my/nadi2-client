package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.needsyou.NeedsYouItem
import com.nadi2.client.data.needsyou.WaitingCard
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.ui.ChatAvatar
import com.nadi2.client.ui.apps.LocalChatBot
import com.nadi2.client.ui.cards.CardButton
import com.nadi2.client.ui.cards.CardHint
import com.nadi2.client.ui.cards.CardHost
import com.nadi2.client.ui.cards.CardPlace
import com.nadi2.client.ui.cards.CardRuleHost
import com.nadi2.client.ui.cards.CardSendLine
import com.nadi2.client.ui.cards.CardShell
import com.nadi2.client.ui.cards.CardText
import com.nadi2.client.ui.cards.CardTools
import com.nadi2.client.ui.cards.LocalCardHost
import com.nadi2.client.ui.cards.LocalCardTools
import com.nadi2.client.ui.cards.MessageCards
import com.nadi2.client.ui.cards.icon
import com.nadi2.client.ui.cards.vaultKind
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.EmptyState
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.TopBar
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_done_dismissed
import com.nadi2.client.ui.resources.common_back
import com.nadi2.client.ui.resources.computer_needs_you
import com.nadi2.client.ui.resources.computer_title
import com.nadi2.client.ui.resources.needs_you
import com.nadi2.client.ui.resources.needs_you_answered
import com.nadi2.client.ui.resources.needs_you_days
import com.nadi2.client.ui.resources.needs_you_empty
import com.nadi2.client.ui.resources.needs_you_empty_body
import com.nadi2.client.ui.resources.needs_you_hours
import com.nadi2.client.ui.resources.needs_you_in
import com.nadi2.client.ui.resources.needs_you_in_side_chat
import com.nadi2.client.ui.resources.needs_you_in_team_chat
import com.nadi2.client.ui.resources.needs_you_minutes
import com.nadi2.client.ui.resources.needs_you_now
import com.nadi2.client.ui.resources.needs_you_only_chat
import com.nadi2.client.ui.resources.needs_you_open
import com.nadi2.client.ui.resources.needs_you_over
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.vault.label
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Every card of one Space that waits for the person, the oldest first, to answer without opening
 * its chat. What needs the chat around it only says what it asks and leads there.
 */
@Composable
internal fun NeedsYouPane(
    needs: NeedsYou,
    spaceId: String,
    /** The chat a card is in, as the list has it. */
    rowOf: (WaitingCard) -> ChatRow?,
    /** Opens the chat of a card and leads to it there. */
    onOpen: (WaitingCard) -> Unit,
    onOpenPlace: (botId: String, CardPlace) -> Unit,
    /** The server writes rules from cards. */
    canWriteRules: Boolean = false,
) {
    LaunchedEffect(needs, spaceId) { needs.store.refresh() }
    val state by needs.store.state.collectAsState()
    // Nothing is said of a Space that was not read yet.
    if (state.count(spaceId) == null) return
    val items = state.items(spaceId)
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(bottom = 60.dp), contentAlignment = Alignment.Center) {
            EmptyState(stringResource(Res.string.needs_you_empty), stringResource(Res.string.needs_you_empty_body), icon = Nadi2Icons.Hand)
        }
        return
    }
    val now by produceState(Clock.System.now()) {
        while (true) {
            delay(30_000)
            value = Clock.System.now()
        }
    }
    val scope = needs.scope
    val store = needs.store
    val host = CardHost(
        access = { message, _ -> if (state.waits(message.id)) CardAccess.OPEN else CardAccess.CLOSED },
        sent = state.sends::get,
        onAnswer = { id, answer -> scope.launch { store.answer(id, answer, needs.drafts[id]?.edit) } },
        onDismiss = { id -> scope.launch { store.dismiss(id) } },
        onChoose = { _, _ -> }, onDismissChoice = { }, onConnectApp = { _, _ -> },
        onToolAnswer = { id, values -> scope.launch { store.answerTool(id, values) } },
        onSecret = { _, _ -> }, onOpenForm = { },
        forms = needs.forms, drafts = needs.drafts, asks = needs.asks, onPicks = { id, picks -> scope.launch { store.answer(id, picks) } }, savedRule = state.savedRules::get,
    )
    val rules = if (canWriteRules) needs.rulesIn(spaceId) else null
    rules?.open?.let { rule ->
        if (rule.messageId in state.sends || rules.waits(rule.messageId)) CardRuleHost(rules, rule, state.sends[rule.messageId]) else LaunchedEffect(rule) { rules.close() }
    }
    val inChats = remember(rules, onOpenPlace) { CardTools(rules, onOpenPlace) }
    // The server looks for the card of a rule in the bot's main chat or a group only.
    val elsewhere = remember(onOpenPlace) { CardTools(null, onOpenPlace) }
    val desktop = Nadi2Theme.isDesktop
    val side = if (desktop) 32.dp else 16.dp
    CompositionLocalProvider(LocalCardHost provides host) {
        LazyColumn(
            Modifier.fillMaxSize().imePadding(),
            contentPadding = PaddingValues(start = side, end = side, top = if (desktop) 24.dp else 16.dp, bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (desktop) 28.dp else 30.dp),
        ) {
            items(items, key = { it.card.id }) { item ->
                val card = item.card
                CompositionLocalProvider(
                    LocalChatBot provides card.botId,
                    LocalCardTools provides if (card.sideChatId == null && card.teamChatId == null) inChats else elsewhere,
                ) { NeedsYouEntry(item, rowOf(card), now, Modifier.animateItem()) { onOpen(card) } }
            }
        }
    }
}

/** One card: whose it is, where, how long it has waited, and the card or what it asks. */
@Composable
private fun NeedsYouEntry(item: NeedsYouItem, row: ChatRow?, now: Instant, modifier: Modifier, onOpen: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val card = item.card
    val here = item.over || card.answersAnywhere
    Column(modifier.widthIn(max = 520.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val size: Dp = if (desktop) 32.dp else 38.dp
            if (row != null) ChatAvatar(row, size) else BotAvatar(null, card.botId, size)
            Column(Modifier.weight(1f)) {
                Text(card.botName, color = colors.foreground, style = Nadi2Theme.type.cardTitle, maxLines = 3, overflow = TextOverflow.Ellipsis)
                place(card)?.let { Text(it, color = colors.mutedForeground, style = Nadi2Theme.type.caption, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                Text(
                    when {
                        item.answered && (card.card as? MessagePart.Ask)?.dismissed == true -> stringResource(Res.string.card_done_dismissed)
                        item.answered -> stringResource(Res.string.needs_you_answered)
                        item.over -> stringResource(Res.string.needs_you_over)
                        else -> waitedText(card.since, now)
                    },
                    Modifier.semantics { if (item.over) liveRegion = LiveRegionMode.Polite },
                    color = colors.mutedForeground, style = Nadi2Theme.type.caption,
                )
            }
            if (here && !item.over) Nadi2Button(stringResource(Res.string.needs_you_open), onOpen, variant = ButtonVariant.OUTLINE, size = ButtonSize.SMALL, height = if (desktop) null else 36.dp)
        }
        if (here) MessageCards(card.message) else OnlyInChat(card.id, card.card, card.message.cardWords, onOpen)
    }
}

@Composable
private fun place(card: WaitingCard): String? = when {
    card.teamChatId != null -> stringResource(Res.string.needs_you_in_team_chat)
    card.sideChatId != null -> stringResource(Res.string.needs_you_in_side_chat)
    card.groupId != null -> card.groupName?.takeIf { it.isNotBlank() }?.let { stringResource(Res.string.needs_you_in, it) }
    else -> null
}

/**
 * A card that takes a secret, a screen or the person's own words: what is asked, and the way to its chat. A question can also be dismissed here.
 * [card] is null for one that is not known here, which [words] tell of.
 */
@Composable
internal fun OnlyInChat(messageId: String, card: MessagePart?, words: String, onOpen: () -> Unit) {
    val asked = NeededCard(messageId, card, words)
    val computer = card is MessagePart.Computer
    val host = LocalCardHost.current
    val sent = host?.sent?.invoke(messageId)
    CardShell(
        icon = when (card) {
            is MessagePart.Secret -> card.kind.icon
            is MessagePart.Computer -> Nadi2Icons.Monitor
            is MessagePart.Ask -> Nadi2Icons.CircleQuestionMark
            else -> Nadi2Icons.Hand
        },
        title = if (computer) stringResource(Res.string.computer_needs_you) else asked.subject().ifBlank { stringResource(Res.string.needs_you) },
        sub = when (card) {
            is MessagePart.Secret -> card.kind.vaultKind?.let { stringResource(it.label) } ?: card.origin.orEmpty()
            is MessagePart.Computer -> stringResource(Res.string.computer_title)
            is MessagePart.Ask -> card.detail?.takeIf { !card.detailIsCode }.orEmpty()
            else -> ""
        },
        subIsMarkdown = card is MessagePart.Ask && card.detailIsMarkdown,
        onDismiss = if (host != null && card is MessagePart.Ask && sent?.busy != true) ({ host.onDismiss(messageId) }) else null,
        asks = card is MessagePart.Ask,
    ) {
        if (computer && card.text.isNotBlank()) CardText(card.text)
        CardHint(stringResource(Res.string.needs_you_only_chat), Nadi2Icons.Lock)
        Row { CardButton(stringResource(Res.string.needs_you_open), ButtonVariant.PRIMARY, enabled = true, onClick = onOpen) }
        CardSendLine(sent)
    }
}

/** How long a card has waited, in its largest unit. */
@Composable
private fun waitedText(since: Instant, now: Instant): String {
    val minutes = (now - since).inWholeMinutes.toInt()
    val hours = minutes / 60
    return when {
        since == Instant.DISTANT_PAST -> ""
        minutes < 1 -> stringResource(Res.string.needs_you_now)
        hours < 1 -> pluralStringResource(Res.plurals.needs_you_minutes, minutes, minutes)
        hours < 24 -> pluralStringResource(Res.plurals.needs_you_hours, hours, hours)
        else -> pluralStringResource(Res.plurals.needs_you_days, hours / 24, hours / 24)
    }
}

/** The page's name and its Space, in the window's top strip. */
@Composable
internal fun NeedsYouTitle(space: String) {
    Row(Modifier.padding(horizontal = Nadi2Spacing.sm).semantics { heading() }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        NeedsYouWords(Nadi2Theme.type.cardTitle, 16.dp)
        Text(space, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The same as a page of its own, on a phone or in a narrow window. */
@Composable
internal fun NeedsYouPage(space: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(Nadi2Theme.colors.background)) {
        TopBar(
            hairline = true,
            leading = { Nadi2IconButton(Nadi2Icons.ChevronLeft, stringResource(Res.string.common_back), onBack, iconSize = 26.dp) },
            center = {
                Column(Modifier.semantics { heading() }, horizontalAlignment = Alignment.CenterHorizontally) {
                    NeedsYouWords(Nadi2Theme.type.cardTitle, 16.dp)
                    Text(space, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.footnote, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
        )
        content()
    }
}
