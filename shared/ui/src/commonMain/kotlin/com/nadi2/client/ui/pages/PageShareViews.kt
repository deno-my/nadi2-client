package com.nadi2.client.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.data.pages.PageGrant
import com.nadi2.client.data.pages.PageVisibility
import com.nadi2.client.ui.components.ButtonVariant
import com.nadi2.client.ui.components.ConfirmContent
import com.nadi2.client.ui.components.DialogSurface
import com.nadi2.client.ui.components.MenuPosition
import com.nadi2.client.ui.components.Nadi2BottomSheet
import com.nadi2.client.ui.components.Nadi2Button
import com.nadi2.client.ui.components.Nadi2Dialog
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.components.Nadi2IconButton
import com.nadi2.client.ui.components.Nadi2TextField
import com.nadi2.client.ui.components.PersonAvatar
import com.nadi2.client.ui.components.menuSurface
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.page_share_add
import com.nadi2.client.ui.resources.page_share_copied
import com.nadi2.client.ui.resources.page_share_copy
import com.nadi2.client.ui.resources.page_share_email
import com.nadi2.client.ui.resources.page_share_link
import com.nadi2.client.ui.resources.page_share_link_detail
import com.nadi2.client.ui.resources.page_share_link_from_people
import com.nadi2.client.ui.resources.page_share_owner
import com.nadi2.client.ui.resources.page_share_people
import com.nadi2.client.ui.resources.page_share_people_detail
import com.nadi2.client.ui.resources.page_share_private
import com.nadi2.client.ui.resources.page_share_private_from_link
import com.nadi2.client.ui.resources.page_share_private_from_people
import com.nadi2.client.ui.resources.page_share_problem_add
import com.nadi2.client.ui.resources.page_share_problem_change
import com.nadi2.client.ui.resources.page_share_problem_read
import com.nadi2.client.ui.resources.page_share_problem_remove
import com.nadi2.client.ui.resources.page_share_remove
import com.nadi2.client.ui.resources.page_share_remove_body
import com.nadi2.client.ui.resources.page_share_remove_confirm
import com.nadi2.client.ui.resources.page_share_remove_title
import com.nadi2.client.ui.resources.page_share_send_copy
import com.nadi2.client.ui.resources.page_share_title
import com.nadi2.client.ui.resources.page_share_who
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.compose.resources.stringResource

internal const val PAGE_POPOVER_TAG = "page-popover"

/** A panel under a button of the page's bar on a computer. The page behind it stays in sight. */
@Composable
internal fun PagePopover(width: Dp, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    CoversNativeViews()
    val position = with(LocalDensity.current) { MenuPosition(IntOffset(-(width - 60.dp).roundToPx(), 6.dp.roundToPx()), margin = 8.dp.roundToPx()) }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Box(Modifier.width(width).testTag(PAGE_POPOVER_TAG).menuSurface().padding(11.dp)) { content() }
    }
}

/** Share on a phone, for the open page or a pinned one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageShareSheet(share: PageShareModel, onDismiss: () -> Unit, onSendCopy: (() -> Unit)?) {
    Nadi2BottomSheet(onDismiss) {
        Box(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 16.dp).imePadding().navigationBarsPadding()) { PageShareContent(share, onSendCopy) }
    }
}

/** Share over the middle of a computer's window, for a page that is not open. */
@Composable
internal fun PageShareDialog(share: PageShareModel, onDismiss: () -> Unit) {
    Nadi2Dialog(onDismiss) { DialogSurface(width = SHARE_WIDTH) { PageShareContent(share, onSendCopy = null) } }
}

internal val SHARE_WIDTH = 352.dp

/** Who can open the page, in plain words, and what changes with each choice. Nothing is chosen for the person. */
@Suppress("DEPRECATION") // LocalClipboard needs a platform ClipEntry; the text clipboard works on every target.
@Composable
internal fun PageShareContent(share: PageShareModel, onSendCopy: (() -> Unit)?) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    val clipboard = LocalClipboardManager.current
    var removing by remember { mutableStateOf<PageGrant?>(null) }
    var copied by remember(share.shareUrl) { mutableStateOf(false) }
    LaunchedEffect(share) { share.load() }
    val now = share.visibility
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(Res.string.page_share_title, share.title), Modifier.semantics { heading() }, color = colors.foreground,
            style = if (desktop) type.body.copy(fontWeight = FontWeight.SemiBold) else type.cardTitle.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Text(stringResource(Res.string.page_share_who), Modifier.padding(top = 12.dp, bottom = 6.dp), color = colors.mutedForeground, style = type.caption)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            @Composable
            fun choice(value: PageVisibility, icon: ImageVector, label: String, detail: String?) =
                ShareChoice(icon, label, detail, now == value, enabled = !share.busy) { share.choose(value) }
            choice(
                PageVisibility.PRIVATE, Nadi2Icons.Lock, stringResource(Res.string.page_share_private),
                when (now) {
                    PageVisibility.LINK -> stringResource(Res.string.page_share_private_from_link)
                    PageVisibility.PEOPLE -> if (share.people.isNullOrEmpty()) null else stringResource(Res.string.page_share_private_from_people)
                    else -> null
                },
            )
            choice(PageVisibility.PEOPLE, Nadi2Icons.Users, stringResource(Res.string.page_share_people), stringResource(Res.string.page_share_people_detail))
            choice(
                PageVisibility.LINK, Nadi2Icons.Globe, stringResource(Res.string.page_share_link),
                stringResource(if (now == PageVisibility.PEOPLE && !share.people.isNullOrEmpty()) Res.string.page_share_link_from_people else Res.string.page_share_link_detail),
            )
        }
        if (now == PageVisibility.PEOPLE) {
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                Nadi2TextField(share.email, stringResource(Res.string.page_share_email), Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false))
                Nadi2Button(stringResource(Res.string.page_share_add), share::add, variant = ButtonVariant.SECONDARY, enabled = share.canAdd)
            }
            Column(Modifier.padding(top = 6.dp).heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                share.owner?.let { PersonRow(it.name, it.email) { Text(stringResource(Res.string.page_share_owner), color = colors.mutedForeground, style = type.caption) } }
                for (person in share.people.orEmpty()) PersonRow(person.name.orEmpty(), person.email) {
                    Nadi2IconButton(
                        Nadi2Icons.X, stringResource(Res.string.page_share_remove, person.name?.ifBlank { null } ?: person.email), { if (desktop) share.remove(person) else removing = person },
                        tint = colors.mutedForeground, iconSize = if (desktop) 13.dp else 17.dp, size = if (desktop) 24.dp else 40.dp, square = desktop, enabled = !share.busy,
                    )
                }
            }
        }
        share.problem?.let {
            Text(
                stringResource(
                    when (it) {
                        ShareProblem.READ -> Res.string.page_share_problem_read
                        ShareProblem.CHANGE -> Res.string.page_share_problem_change
                        ShareProblem.ADD -> Res.string.page_share_problem_add
                        ShareProblem.REMOVE -> Res.string.page_share_problem_remove
                    },
                ),
                Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.destructive, style = type.caption,
            )
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp), thickness = Nadi2Layout.hairline, color = colors.border)
        Row(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
            val room = if (desktop) Modifier else Modifier.weight(1f)
            Nadi2Button(
                stringResource(if (copied) Res.string.page_share_copied else Res.string.page_share_copy),
                {
                    share.link?.let {
                        clipboard.setText(AnnotatedString(it))
                        copied = true
                    }
                },
                room, icon = if (copied) Nadi2Icons.Check else Nadi2Icons.Link, enabled = share.link != null,
            )
            if (onSendCopy != null) Nadi2Button(stringResource(Res.string.page_share_send_copy), onSendCopy, room, variant = ButtonVariant.SECONDARY)
        }
    }
    removing?.let { person ->
        Nadi2Dialog({ removing = null }) {
            ConfirmContent(
                stringResource(Res.string.page_share_remove_title), stringResource(Res.string.page_share_remove_body, person.name?.ifBlank { null } ?: person.email),
                stringResource(Res.string.page_share_remove_confirm),
                onConfirm = {
                    removing = null
                    share.remove(person)
                },
                onDismiss = { removing = null }, destructive = true,
            )
        }
    }
}

@Composable
private fun ShareChoice(icon: ImageVector, label: String, detail: String?, on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(if (desktop) Nadi2Radius.control else 10.dp)).background(if (on) colors.accent else Color.Transparent)
            .selectable(on, enabled = enabled, role = Role.RadioButton, onClick = onClick).heightIn(min = if (desktop) 32.dp else 48.dp).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Nadi2Icon(icon, if (desktop) 15.dp else 19.dp, colors.mutedForeground)
        Column(Modifier.weight(1f)) {
            Text(label, color = colors.foreground, style = if (desktop) type.control else type.body)
            detail?.let { Text(it, color = colors.mutedForeground, style = if (desktop) type.footnote else type.secondary) }
        }
        if (on) Nadi2Icon(Nadi2Icons.Check, if (desktop) 14.dp else 18.dp, colors.foreground)
    }
}

/** [name] over [email], or the email alone while no name is known. */
@Composable
private fun PersonRow(name: String, email: String, end: @Composable () -> Unit) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    val desktop = Nadi2Theme.isDesktop
    Row(Modifier.fillMaxWidth().padding(vertical = if (desktop) 4.dp else 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PersonAvatar(name.ifBlank { email }, if (desktop) 26.dp else 34.dp)
        Column(Modifier.weight(1f)) {
            Text(name.ifBlank { email }, color = colors.foreground, style = if (desktop) type.control else type.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (name.isNotBlank() && email.isNotBlank()) Text(email, color = colors.mutedForeground, style = if (desktop) type.footnote else type.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}
