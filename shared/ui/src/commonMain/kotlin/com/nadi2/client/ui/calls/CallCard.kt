package com.nadi2.client.ui.calls

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.calls.CallWords
import com.nadi2.client.data.calls.PhoneCall
import com.nadi2.client.ui.LocalFindMarks
import com.nadi2.client.ui.components.LocalBubbleRing
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.jumpRing
import com.nadi2.client.ui.findCount
import com.nadi2.client.ui.findMarked
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.markdownPlainText
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.call_card_hide
import com.nadi2.client.ui.resources.call_card_show
import com.nadi2.client.ui.resources.call_card_title
import com.nadi2.client.ui.resources.pins_you
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

/** The words as the card shows them: the person's as they are, the bot's without their Markdown. */
internal val CallWords.shown: String get() = if (mine) text else markdownPlainText(text)

/** `4:12`, or `1:02:04` from an hour on. */
internal fun callLength(seconds: Int): String {
    fun two(value: Int) = value.toString().padStart(2, '0')
    val minutes = seconds / 60
    return (if (minutes >= 60) "${minutes / 60}:${two(minutes % 60)}" else "$minutes") + ":${two(seconds % 60)}"
}

/** Something said in a call and by whom, the same while it goes on and in its card. */
@Composable
internal fun SaidLine(who: String, words: AnnotatedString) = Column {
    Text(who, color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontWeight = FontWeight.Medium))
    Text(words, color = Nadi2Theme.colors.foreground, style = Nadi2Theme.type.body)
}

@Composable
internal fun SaidLine(who: String, words: String) = SaidLine(who, AnnotatedString(words))

/**
 * A call the person made, on their side of the chat: how long it took, and a line about it. A press
 * opens what was said. It opens by itself for a message in it that was jumped to ([ringed]) and for
 * the current match of the find bar.
 */
@Composable
internal fun CallCard(call: PhoneCall, botName: String, wide: Boolean, ringed: Boolean = false) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val marks = LocalFindMarks.current
    val lines = remember(call) { call.words.map { it to it.shown } }
    var open by rememberSaveable { mutableStateOf(false) }
    val sought = ringed || marks != null && marks.current >= 0
    LaunchedEffect(sought, marks?.current) { if (sought) open = true }
    val opens = lines.isNotEmpty()
    val about = call.title.ifEmpty { lines.firstOrNull()?.second.orEmpty().replace('\n', ' ') }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        CompositionLocalProvider(LocalBubbleRing provides if (ringed) colors.ring else null) {
            Column(Modifier.widthIn(max = if (wide) 400.dp else 310.dp).fillMaxWidth().jumpRing(Nadi2Radius.card).clip(RoundedCornerShape(Nadi2Radius.card)).background(colors.card)) {
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (opens) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(if (open) Res.string.call_card_hide else Res.string.call_card_show)) { open = !open } else Modifier)
                        .heightIn(min = if (Nadi2Theme.isDesktop) 0.dp else Nadi2Layout.touchTarget)
                        .padding(horizontal = Nadi2Spacing.md, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(colors.secondary), contentAlignment = Alignment.Center) { Nadi2Icon(Nadi2Icons.Phone, 16.dp, colors.foreground) }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(Res.string.call_card_title), Modifier.weight(1f, fill = false), color = colors.foreground, style = type.control.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(callLength(call.seconds), color = colors.mutedForeground, style = type.secondary.copy(fontFeatureSettings = "tnum"), maxLines = 1)
                        }
                        if (!open && about.isNotEmpty()) Text(about, color = colors.mutedForeground, style = type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (opens) Nadi2Icon(if (open) Nadi2Icons.ChevronUp else Nadi2Icons.ChevronDown, 18.dp, colors.mutedForeground)
                }
                if (open && opens) {
                    HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
                    val you = stringResource(Res.string.pins_you)
                    // Where each line's find matches start among the call's.
                    val starts = remember(lines, marks?.query) { lines.runningFold(0) { before, (_, text) -> before + if (marks == null) 0 else findCount(listOf(text), marks.query) } }
                    SelectionContainer {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            lines.forEachIndexed { i, (said, text) ->
                                SaidLine(if (said.mine) you else botName, AnnotatedString(text).findMarked(starts[i]))
                            }
                        }
                    }
                }
            }
        }
    }
}
