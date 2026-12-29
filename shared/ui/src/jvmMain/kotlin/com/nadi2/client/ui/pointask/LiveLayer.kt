package com.nadi2.client.ui.pointask

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.live.LiveLook
import com.nadi2.client.data.live.LiveRefusal
import com.nadi2.client.data.live.LiveTarget
import com.nadi2.client.data.point.ScreenBox
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.CheckRow
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.live_ended
import com.nadi2.client.ui.resources.live_fact_acts
import com.nadi2.client.ui.resources.live_fact_blocked
import com.nadi2.client.ui.resources.live_fact_buys
import com.nadi2.client.ui.resources.live_fact_goes
import com.nadi2.client.ui.resources.live_hidden
import com.nadi2.client.ui.resources.live_hint_cancel
import com.nadi2.client.ui.resources.live_hint_click
import com.nadi2.client.ui.resources.live_no_changed
import com.nadi2.client.ui.resources.live_no_closed
import com.nadi2.client.ui.resources.live_no_command
import com.nadi2.client.ui.resources.live_no_connection
import com.nadi2.client.ui.resources.live_no_failed
import com.nadi2.client.ui.resources.live_no_front
import com.nadi2.client.ui.resources.live_no_locked
import com.nadi2.client.ui.resources.live_no_lost
import com.nadi2.client.ui.resources.live_no_outside
import com.nadi2.client.ui.resources.live_no_own
import com.nadi2.client.ui.resources.live_no_password
import com.nadi2.client.ui.resources.live_no_permission
import com.nadi2.client.ui.resources.live_no_person
import com.nadi2.client.ui.resources.live_no_private
import com.nadi2.client.ui.resources.live_no_silent
import com.nadi2.client.ui.resources.live_no_stopped
import com.nadi2.client.ui.resources.live_no_switching
import com.nadi2.client.ui.resources.live_no_unclear
import com.nadi2.client.ui.resources.live_not_started
import com.nadi2.client.ui.resources.live_once
import com.nadi2.client.ui.resources.live_risk
import com.nadi2.client.ui.resources.live_risk_accept
import com.nadi2.client.ui.resources.live_starts
import com.nadi2.client.ui.resources.live_starts_app
import com.nadi2.client.ui.resources.live_switching
import com.nadi2.client.ui.resources.live_switching_off
import com.nadi2.client.ui.resources.live_switching_on
import com.nadi2.client.ui.resources.live_title
import com.nadi2.client.ui.resources.mac_apps_allow
import com.nadi2.client.ui.resources.pointask_change
import com.nadi2.client.ui.resources.sharing_not_now
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import org.jetbrains.compose.resources.stringResource

/** What Live Assist draws over [screen]: the window under the pointer, or the permission for the chosen one. [pointer] is as for [PointLayer]. */
@Composable
fun LiveLayer(view: LiveView, screen: ScreenBox, pointer: () -> DpOffset?, here: Boolean, iconOf: suspend (processId: Long) -> ImageBitmap?) {
    val color = botLook(view.bot.color, view.bot.id, view.bot.logo).color
    val asking = view.asking
    if (asking != null) {
        Box(Modifier.fillMaxSize().background(Nadi2Theme.colors.overlay), contentAlignment = Alignment.Center) {
            if (view.askedAt?.let { it in screen } == true) LivePermission(view, asking, iconOf)
        }
        return
    }
    Box(Modifier.fillMaxSize()) {
        val hover = view.hover
        (hover as? LiveLook.Seen)?.target?.let { target ->
            Outline(target.box, screen, color, corner = 14.dp)
            if (here) AppLabel(target.processId, target.app, target.title.ifBlank { null }, target.box, screen, iconOf, overName = true)
        }
        if (!here) return@Box
        HintBar(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp)) {
            Text(stringResource(Res.string.live_hint_click), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.control, maxLines = 1)
            Hint("Esc", stringResource(Res.string.live_hint_cancel))
        }
        if (hover is LiveLook.Refused) Notice(refusalText(hover.why, chosen = false), pointer)
        BotPointer(view.bot.name, color, pointer)
    }
}

/**
 * Asks the person to let the bot use this Mac for one session. Neither button is the one to press, and nothing has the
 * keyboard as it opens. The note about the risk stays in sight with the buttons, however little room there is.
 */
@Composable
private fun LivePermission(view: LiveView, asking: LiveAsking, iconOf: suspend (Long) -> ImageBitmap?) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(14.dp)
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    // A key that is meant for what was there before must not find anything selected.
    LaunchedEffect(asking.settled) { focus.clearFocus() }
    LaunchedEffect(asking.why) { if (asking.why != null) scroll.animateScrollTo(0) }
    // Wider with larger text, so that more than the note about the risk fits.
    val width = 568.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.padding(24.dp)) {
        Column(Modifier.widthIn(max = width).heightIn(max = maxHeight).menuShadow(shape).background(colors.dialog, shape).border(1.dp, colors.cardOutline, shape).padding(20.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Face(view.bot, view.faceOf, 36.dp)
                    Column {
                        Text(stringResource(Res.string.live_title, view.bot.name), Modifier.semantics { heading() }, color = colors.foreground, style = Nadi2Theme.type.headline)
                        Text(stringResource(Res.string.live_once), color = colors.mutedForeground, style = Nadi2Theme.type.control)
                    }
                }
                Column(Modifier.padding(top = 16.dp).fillMaxWidth().border(1.dp, colors.cardOutline, RoundedCornerShape(10.dp))) {
                    StartsIn(asking, view::change, iconOf)
                    HorizontalDivider(thickness = 1.dp, color = colors.cardOutline)
                    CheckRow(
                        stringResource(Res.string.live_switching), asking.switching, view::switching, Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        detail = stringResource(if (asking.switching) Res.string.live_switching_on else Res.string.live_switching_off), style = Nadi2Theme.type.control,
                    )
                }
                Column(Modifier.padding(top = 5.dp)) {
                    Fact(Nadi2Icons.MousePointer, stringResource(Res.string.live_fact_acts))
                    Fact(Nadi2Icons.CreditCard, stringResource(Res.string.live_fact_buys))
                    Fact(Nadi2Icons.AudioLines, stringResource(Res.string.live_fact_goes, view.provider))
                    Fact(Nadi2Icons.Lock, stringResource(Res.string.live_fact_blocked))
                }
            }
            // There is more to read above it.
            if (scroll.canScrollForward) HorizontalDivider(thickness = 1.dp, color = colors.cardOutline)
            Risk()
            Row(Modifier.padding(top = 16.dp).align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Nadi2Button(stringResource(Res.string.sharing_not_now), view::close, variant = ButtonVariant.SECONDARY, wrap = true)
                Nadi2Button(stringResource(Res.string.mac_apps_allow), view::allow, variant = ButtonVariant.SECONDARY, enabled = asking.canAllow, wrap = true)
            }
        }
    }
}

/** The window it starts in, as it is now, and why it cannot. */
@Composable
private fun StartsIn(asking: LiveAsking, onChange: () -> Unit, iconOf: suspend (Long) -> ImageBitmap?) {
    val colors = Nadi2Theme.colors
    val target = asking.target
    val why = asking.why
    Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            AppIcon(target.processId, iconOf)
            Text(startsIn(target), Modifier.weight(1f), color = colors.foreground, style = Nadi2Theme.type.control, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val interaction = remember { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            val focused by interaction.collectIsFocusedAsState()
            Text(
                stringResource(Res.string.pointask_change), Modifier.clickable(interaction, null, role = Role.Button, onClick = onChange),
                color = if (hovered || focused) colors.foreground else colors.mutedForeground,
                style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.Medium, textDecoration = TextDecoration.Underline),
            )
        }
        val note = why?.let { refusalText(it, chosen = true) } ?: if (target.hidden) stringResource(Res.string.live_hidden) else return@Column
        Row(Modifier.padding(top = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (why != null) Nadi2Icon(Nadi2Icons.TriangleAlert, 18.dp, colors.warning) else Spacer(Modifier.size(18.dp))
            Text(note, color = if (why != null) colors.foreground else colors.mutedForeground, style = Nadi2Theme.type.control)
        }
    }
}

/** The app in bold. Its name and the title are put in last, as either may hold anything. */
@Composable
private fun startsIn(target: LiveTarget): AnnotatedString {
    val words = if (target.title.isBlank()) stringResource(Res.string.live_starts_app, APP) else stringResource(Res.string.live_starts, APP, TITLE)
    return buildAnnotatedString {
        for (char in words) when (char.toString()) {
            APP -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(target.app) }
            TITLE -> append(target.title)
            else -> append(char)
        }
    }
}

private const val APP = "\uE000"
private const val TITLE = "\uE001"

@Composable
private fun Fact(icon: ImageVector, text: String) = Row(Modifier.padding(top = 9.dp).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
    val colors = Nadi2Theme.colors
    Nadi2Icon(icon, 18.dp, colors.mutedForeground)
    Text(text, color = colors.foreground, style = Nadi2Theme.type.control)
}

@Composable
private fun Risk() {
    val colors = Nadi2Theme.colors
    Row(
        Modifier.padding(top = 16.dp).fillMaxWidth().background(if (colors.isDark) RISK_DARK else RISK_LIGHT, RoundedCornerShape(10.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Nadi2Icon(Nadi2Icons.TriangleAlert, 18.dp, colors.warning)
        Column {
            Text(stringResource(Res.string.live_risk), color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
            Text(stringResource(Res.string.live_risk_accept), Modifier.padding(top = 4.dp), color = colors.foreground, style = Nadi2Theme.type.control)
        }
    }
}

/** Why nothing started, or that the session ended by itself, over other apps. */
@Composable
fun LiveNotStarted(why: LiveRefusal) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.menuShadow(shape).background(colors.popover, shape).border(Nadi2Layout.hairline, colors.glassStroke, shape).padding(12.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Nadi2Icon(Nadi2Icons.TriangleAlert, 18.dp, colors.warning)
        Column {
            Text(stringResource(if (why == LiveRefusal.Silent) Res.string.live_ended else Res.string.live_not_started), color = colors.foreground, style = Nadi2Theme.type.control.copy(fontWeight = FontWeight.SemiBold))
            Text(refusalText(why, chosen = true), color = colors.mutedForeground, style = Nadi2Theme.type.control)
        }
    }
}

/** What each refusal means to a person; a window is [chosen] once it is in the permission. */
@Composable
internal fun refusalText(why: LiveRefusal, chosen: Boolean): String = stringResource(
    when (why) {
        LiveRefusal.Closed, LiveRefusal.Restarted -> Res.string.live_no_closed
        LiveRefusal.NotInFront -> Res.string.live_no_front
        LiveRefusal.Outside -> Res.string.live_no_outside
        LiveRefusal.Changed -> Res.string.live_no_changed
        LiveRefusal.Unclear -> if (chosen) Res.string.live_no_lost else Res.string.live_no_unclear
        LiveRefusal.Private -> Res.string.live_no_private
        LiveRefusal.Password -> Res.string.live_no_password
        LiveRefusal.OwnWindow -> Res.string.live_no_own
        LiveRefusal.Locked -> Res.string.live_no_locked
        LiveRefusal.Command -> Res.string.live_no_command
        LiveRefusal.NotAllowed -> Res.string.live_no_switching
        LiveRefusal.NoPermission -> Res.string.live_no_permission
        LiveRefusal.NotConnected -> Res.string.live_no_connection
        LiveRefusal.Person -> Res.string.live_no_person
        LiveRefusal.Stopped -> Res.string.live_no_stopped
        LiveRefusal.Silent -> Res.string.live_no_silent
        LiveRefusal.Failed -> Res.string.live_no_failed
    },
)

private val RISK_LIGHT = Color(0xFFFBEFD9)
private val RISK_DARK = Color(0xFF3A2F1C)
