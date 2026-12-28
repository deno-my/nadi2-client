package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.data.needsyou.WaitingCard
import com.nadi2.client.data.thread.CardAccess
import com.nadi2.client.data.thread.ChatMessage
import com.nadi2.client.data.thread.DraftKind
import com.nadi2.client.data.thread.MessagePart
import com.nadi2.client.data.thread.ThreadState
import com.nadi2.client.data.thread.waitsForPerson
import com.nadi2.client.ui.cards.askTitle
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.card_tool_title
import com.nadi2.client.ui.resources.computer_title
import com.nadi2.client.ui.resources.needs_you_at
import com.nadi2.client.ui.resources.needs_you_colon
import com.nadi2.client.ui.resources.needs_you_email
import com.nadi2.client.ui.resources.needs_you_next
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** A card the notice of a chat can lead to. */
@Immutable
internal data class NeededCard(
    val messageId: String,
    /** Null for a card this version cannot draw, which its message says in words. */
    val card: MessagePart?,
    val words: String = "",
    /** Set in the notice of the bot's chat, for a card in one of its side chats. */
    val sideChatId: String? = null,
)

/**
 * The cards that wait for the person in an open chat, oldest first: those among its loaded messages,
 * and what the server [listed] for it beyond them. What a loaded message says of its card counts
 * more than the list, which is a moment behind.
 */
internal fun neededCards(state: ThreadState, listed: List<WaitingCard>, sideChatId: String? = null): List<NeededCard> {
    val messages = state.messages.associateBy { it.id }
    val elsewhere = listed.filter { card ->
        val loaded = messages[card.id]
        loaded == null || card.sideChatId == sideChatId && loaded.parts.none { it.isCard }
    }.map { card ->
        card.since to NeededCard(card.id, card.card, card.message.cardWords, card.sideChatId.takeIf { it != sideChatId })
    }
    // The server lists only the person's own, so a card in it is theirs also before the chat knows who they are.
    val theirs = listed.mapTo(HashSet()) { it.id } + state.needingYou.map { it.id }
    val here = state.messages.filter { m -> m.id in theirs && m.parts.any { it.waitsForPerson && state.cardAccess(m, it) == CardAccess.OPEN } }.map { message -> message.createdAt to NeededCard(message.id, message.parts.firstOrNull { it.waitsForPerson }) }
    return (elsewhere + here).sortedWith(compareBy(nullsLast()) { it.first }).map { it.second }
}

/** What a message says in words, also of a card this version cannot draw. */
internal val ChatMessage.cardWords: String
    get() = parts.mapNotNull { (it as? MessagePart.Text)?.text ?: (it as? MessagePart.Notice)?.text }.joinToString("\n")

/** Which of the waiting cards the notice names. It keeps to that one while others come and go, and goes on to the next once it was answered. */
@Stable
internal class NoticePlace {
    private var id: String? = null
    private var index = 0

    @Composable
    fun of(cards: List<NeededCard>): Int {
        val at = cards.indexOfFirst { it.messageId == id }.takeIf { it >= 0 } ?: index.coerceIn(0, (cards.size - 1).coerceAtLeast(0))
        SideEffect { show(cards, at) }
        return at
    }

    fun show(cards: List<NeededCard>, at: Int) {
        id = cards.getOrNull(at)?.messageId
        index = at
    }
}

/** Where the notice's only card is from what shows of the chat. */
internal enum class CardSide { ABOVE, IN_VIEW, BELOW }

/** What a card asks, in a few words. */
@Composable
internal fun NeededCard.subject(): String = when (card) {
    is MessagePart.Ask -> if (card.email != null || card.draft?.kind == DraftKind.EMAIL) stringResource(Res.string.needs_you_email) else askTitle(card)
    is MessagePart.Secret -> card.text
    is MessagePart.ToolQuestion -> card.message.ifBlank { stringResource(Res.string.card_tool_title, card.source) }
    is MessagePart.Computer -> card.text.ifBlank { stringResource(Res.string.computer_title) }
    else -> words
}

/**
 * Under the chat's header while a card in it waits. All of it is pressed to go to the card it names;
 * with several ([all]), Next names the one after and goes there.
 */
@Composable
internal fun NeedsYouNotice(subject: String, at: Int, all: Int, side: CardSide, onOpen: () -> Unit, onNext: () -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val label = stringResource(Res.string.needs_you_colon)
    val count = @Composable { Text(stringResource(Res.string.needs_you_at, at, all), color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontFeatureSettings = "tnum"), maxLines = 1) }
    val line = @Composable { modifier: Modifier ->
        Row(modifier.clickable(role = Role.Button, onClick = onOpen), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 10.dp else 8.dp)) {
            Nadi2Icon(Nadi2Icons.Hand, if (desktop) 16.dp else 18.dp, colors.needsYou)
            Column(Modifier.weight(1f).padding(vertical = if (desktop) 9.dp else 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.needsYou, fontWeight = FontWeight.SemiBold)) { append(label) }
                        append(" ")
                        append(subject.replace('\n', ' '))
                    },
                    color = colors.foreground,
                    style = if (desktop) Nadi2Theme.type.secondary else Nadi2Theme.type.caption.copy(fontSize = 15.sp, lineHeight = 20.sp),
                    maxLines = 4, overflow = TextOverflow.Ellipsis,
                )
                // Under the words on a phone, where a long language would leave them no width beside it.
                if (all > 1 && !desktop) count()
            }
            if (all > 1) {
                if (desktop) count()
                Nadi2Button(stringResource(Res.string.needs_you_next), onNext, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, height = if (desktop) null else 32.dp)
            } else if (side != CardSide.IN_VIEW) {
                Nadi2Icon(if (side == CardSide.ABOVE) Nadi2Icons.ArrowUp else Nadi2Icons.ArrowDown, if (desktop) 16.dp else 18.dp, colors.mutedForeground)
            }
        }
    }
    if (desktop) {
        Column(Modifier.fillMaxWidth()) {
            line(Modifier.fillMaxWidth().background(colors.needsYouTint).heightIn(min = 40.dp).padding(horizontal = Nadi2Spacing.lg))
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
        }
    } else {
        line(
            Modifier.fillMaxWidth().padding(horizontal = Nadi2Spacing.md, vertical = Nadi2Spacing.sm).clip(RoundedCornerShape(Nadi2Radius.card))
                .background(colors.needsYouTint).heightIn(min = Nadi2Layout.touchTarget).padding(start = 12.dp, end = if (all > 1) 6.dp else 12.dp),
        )
    }
}
