package com.nadi2.client.ui.needsyou

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nadi2.client.ui.components.ButtonSize
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CountBadge
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.UnreadDot
import com.nadi2.client.ui.icons.ICON_STROKE
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.theme.Nadi2Colors
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/*
 * Mockups of "Needs you", drawn by NeedsYouMockShots: what tells the person that a card waits for
 * them, and takes them to it. They are in the tests, so no build of the app has them, and none of
 * their buttons does anything. The words the app does not have yet are in [Words].
 */

// ---- how the state looks, the same in every place ----

/** Its words and its icon. */
internal val Nadi2Colors.needsYou: Color get() = destructive

/** The dot and the count, under white. */
internal val Nadi2Colors.needsYouFill: Color get() = destructiveFill

/** Behind the notice and the button. */
internal val Nadi2Colors.needsYouTint: Color get() = destructive.copy(alpha = 0.10f)

/** Lucide's "hand", drawn as [Nadi2Icons] are. The triangle and the circle with "!" already mean that something failed. */
internal val HandIcon: ImageVector by lazy {
    ImageVector.Builder("Hand", 24.dp, 24.dp, 24f, 24f).apply {
        for (path in listOf(
            "M18 11V6a2 2 0 0 0-2-2a2 2 0 0 0-2 2",
            "M14 10V4a2 2 0 0 0-2-2a2 2 0 0 0-2 2v2",
            "M10 10.5V6a2 2 0 0 0-2-2a2 2 0 0 0-2 2v8",
            "M18 8a2 2 0 1 1 4 0v6a8 8 0 0 1-8 8h-2c-2.8 0-4.5-.86-5.99-2.34l-3.6-3.6a2 2 0 0 1 2.83-2.82L7 15",
        )) addPath(addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = ICON_STROKE, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }.build()
}

/** The words the app would get, in both of its languages. */
internal class Words(
    val needsYou: String,
    val sendEmail: String,
    val next: String,
    val openInChat: String,
    val onlyInChat: String,
    val nothing: String,
    val nothingBody: String,
    val answered: String,
    val waited: (String) -> String,
    val of: (Int, Int) -> String,
)

internal val English = Words(
    needsYou = "Needs you",
    sendEmail = "Approve sending email",
    next = "Next",
    openInChat = "Open in chat",
    onlyInChat = "You can only answer this in the chat.",
    nothing = "Nothing needs you",
    nothingBody = "Approvals and questions from your bots show here.",
    answered = "Answered just now",
    waited = { "Waiting for $it" },
    of = { at, all -> "$at of $all" },
)

internal val Malay = Words(
    needsYou = "Perlukan anda",
    sendEmail = "Luluskan penghantaran e-mel",
    next = "Seterusnya",
    openInChat = "Buka dalam chat",
    onlyInChat = "Anda hanya boleh menjawabnya dalam chat.",
    nothing = "Tiada apa-apa yang perlukan anda",
    nothingBody = "Kelulusan dan soalan daripada bot anda dipaparkan di sini.",
    answered = "Baru sahaja dijawab",
    waited = { "Menunggu $it" },
    of = { at, all -> "$at daripada $all" },
)

internal val LocalWords = staticCompositionLocalOf { English }

/** How many cards wait, white on the red. As large as [CountBadge], which counts what is unread. */
@Composable
internal fun NeedsYouCount(count: Int, modifier: Modifier = Modifier) {
    val desktop = Nadi2Theme.isDesktop
    val size = if (desktop) 18.dp else 22.dp
    Box(modifier.height(size).widthIn(min = size).clip(CircleShape).background(Nadi2Theme.colors.needsYouFill).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
        Text(
            count.toString(), color = Color.White, maxLines = 1,
            style = Nadi2Theme.type.caption.copy(fontSize = if (desktop) 11.sp else 13.sp, lineHeight = if (desktop) 14.sp else 18.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
        )
    }
}

/** The dot of the icon bar and of the phone's Back button, cut out of [surface]. */
@Composable
internal fun NeedsYouDot(surface: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(12.dp).clip(CircleShape).background(surface), contentAlignment = Alignment.Center) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(Nadi2Theme.colors.needsYouFill))
    }
}

// ---- 1. the notice in a chat ----

/**
 * Under the chat's header while a card in it waits. All of it is pressed to go to the card it names;
 * with several ([all]), Next names the one after. [away] while that card is out of view, above.
 */
@Composable
internal fun NeedsYouNotice(subject: String, at: Int = 1, all: Int = 1, away: Boolean = true) {
    val colors = Nadi2Theme.colors
    val words = LocalWords.current
    val desktop = Nadi2Theme.isDesktop
    val count = @Composable { Text(words.of(at, all), color = colors.mutedForeground, style = Nadi2Theme.type.caption.copy(fontFeatureSettings = "tnum"), maxLines = 1) }
    val line = @Composable { modifier: Modifier ->
        Row(modifier.clickable(role = Role.Button) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 10.dp else 8.dp)) {
            Nadi2Icon(HandIcon, if (desktop) 16.dp else 18.dp, colors.needsYou)
            Column(Modifier.weight(1f).padding(vertical = if (desktop) 9.dp else 8.dp)) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = colors.needsYou, fontWeight = FontWeight.SemiBold)) { append("${words.needsYou}: ") }
                        append(subject)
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
                Nadi2Button(words.next, {}, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL, height = if (desktop) null else 32.dp)
            } else if (away) {
                Nadi2Icon(Nadi2Icons.ArrowUp, if (desktop) 16.dp else 18.dp, colors.mutedForeground)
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

/** What a card wears for a moment after the notice led to it, placed as the ring of a message that was jumped to. */
@Composable
internal fun Modifier.needsYouRing(): Modifier {
    val ring = Nadi2Theme.colors.needsYou
    return drawBehind {
        fun around(gap: Float, width: Float, color: Color) = drawRoundRect(
            color, Offset(-gap, -gap), Size(size.width + 2 * gap, size.height + 2 * gap), CornerRadius(Nadi2Radius.card.toPx() + gap), Stroke(width),
        )
        around(3.dp.toPx(), 2.dp.toPx(), ring)
        around(6.dp.toPx(), 4.dp.toPx(), ring.copy(alpha = 0.22f))
    }
}

// ---- 2. the button in the chat list ----

/** Over Pages on a computer, and first in the list on a phone. It is not there while nothing waits. */
@Composable
internal fun NeedsYouButton(count: Int, selected: Boolean = false) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.fillMaxWidth().padding(horizontal = if (desktop) 8.dp else 12.dp, vertical = if (desktop) 4.dp else 8.dp)
            .clip(RoundedCornerShape(Nadi2Radius.row)).background(if (selected) colors.sidebarAccent else colors.needsYouTint)
            .clickable(role = Role.Button) {}.heightIn(min = if (desktop) 36.dp else 48.dp).padding(horizontal = if (desktop) 12.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (desktop) 10.dp else 12.dp),
    ) {
        Nadi2Icon(HandIcon, if (desktop) 16.dp else 20.dp, colors.needsYou)
        Text(
            LocalWords.current.needsYou, Modifier.weight(1f), color = colors.needsYou,
            style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold, fontSize = if (desktop) 14.sp else 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        NeedsYouCount(count)
    }
}

// ---- 5. the row of a bot that waits ----

/**
 * [com.nadi2.client.ui.components.ChatRowItem] with "Needs you" for its last message, as it has
 * "Working…" today. What is unread stays: the dot, or [count] should the list ever count messages.
 */
@Composable
internal fun NeedsYouRow(name: String, time: String, unread: Boolean = false, count: Int = 0, selected: Boolean = false, avatar: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val dimens = Nadi2Theme.dimens
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val showUnread = (unread || count > 0) && !selected
    val weight = if (showUnread) FontWeight.SemiBold else FontWeight.Medium
    Row(
        Modifier.fillMaxWidth().padding(horizontal = dimens.chatRowInset).clip(RoundedCornerShape(if (desktop) Nadi2Radius.row else 0.dp))
            .background(if (selected) colors.sidebarAccent else Color.Transparent).clickable(role = Role.Button) {}.padding(dimens.chatRowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        avatar()
        Spacer(Modifier.width(dimens.chatRowGap))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name, Modifier.weight(1f), color = colors.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = if (desktop) type.cardTitle.copy(fontWeight = weight) else type.body.copy(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = weight),
                )
                Spacer(Modifier.width(Nadi2Spacing.sm))
                Text(time, color = if (selected) colors.sidebarAccentFaint else colors.faintForeground, style = if (desktop) type.footnote else type.caption, maxLines = 1, softWrap = false)
                if (showUnread) {
                    Spacer(Modifier.width(Nadi2Spacing.sm))
                    if (count > 0) CountBadge(count) else UnreadDot()
                }
            }
            if (!desktop) Spacer(Modifier.height(Nadi2Spacing.xxs))
            NeedsYouWords(type.secondary, if (desktop) 13.dp else 15.dp)
        }
    }
}

/** The icon and the words, as a row and the page's title have them. */
@Composable
internal fun NeedsYouWords(style: androidx.compose.ui.text.TextStyle, icon: Dp) {
    val colors = Nadi2Theme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (icon > 15.dp) 8.dp else 5.dp)) {
        Nadi2Icon(HandIcon, icon, colors.needsYou)
        Text(LocalWords.current.needsYou, color = colors.needsYou, style = style.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
