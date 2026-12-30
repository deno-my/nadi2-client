package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.home_details
import com.nadi2.client.ui.resources.home_try_again
import com.nadi2.client.ui.resources.home_try_now
import com.nadi2.client.ui.resources.offline_check
import com.nadi2.client.ui.resources.offline_title
import com.nadi2.client.ui.resources.offline_title_host
import com.nadi2.client.ui.resources.offline_trying
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * A screen with nothing in it yet: an icon in a muted circle, a title, a line saying what will
 * appear here, and an optional action (a pill on touch). [compact] is the smaller one for a list's
 * narrow column.
 */
@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Nadi2Icons.MessageSquare,
    actionLabel: String? = null,
    actionIcon: ImageVector? = Nadi2Icons.Plus,
    onAction: () -> Unit = {},
    compact: Boolean = false,
    /** A second, quieter way in, as a link under the action. */
    linkLabel: String? = null,
    onLink: () -> Unit = {},
    /** Something else in the action's place. */
    action: (@Composable () -> Unit)? = null,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val type = Nadi2Theme.type
    val titleStyle = when {
        !desktop -> type.headline
        compact -> type.cardTitle.copy(fontWeight = FontWeight.SemiBold)
        else -> type.title
    }
    val messageStyle = when {
        !desktop -> type.secondary
        compact -> type.caption
        else -> type.body
    }
    val messageWidth = when {
        compact -> 240.dp
        desktop -> 420.dp
        else -> 260.dp
    }
    Column(modifier.padding(horizontal = if (compact) 20.dp else 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(if (compact) 56.dp else 64.dp).clip(CircleShape).background(colors.muted), contentAlignment = Alignment.Center) {
            Nadi2Icon(icon, if (compact) 24.dp else 28.dp, colors.mutedForeground)
        }
        Spacer(Modifier.height(if (compact) 14.dp else 16.dp))
        Text(title, color = colors.foreground, style = titleStyle, textAlign = TextAlign.Center)
        Spacer(Modifier.height(if (compact) 8.dp else 10.dp))
        Text(
            message,
            Modifier.widthIn(max = messageWidth),
            color = colors.mutedForeground,
            style = messageStyle,
            textAlign = TextAlign.Center,
        )
        if (action != null) {
            Spacer(Modifier.height(if (desktop) 24.dp else 28.dp))
            action()
        }
        if (actionLabel != null) {
            Spacer(Modifier.height(if (desktop) 24.dp else 28.dp))
            Nadi2Button(actionLabel, onAction, icon = actionIcon, pill = !desktop)
        }
        if (linkLabel != null) {
            Spacer(Modifier.height(if (desktop) Nadi2Spacing.md else Nadi2Spacing.lg))
            Text(
                linkLabel,
                Modifier.clip(RoundedCornerShape(Nadi2Radius.mark)).clickable(role = Role.Button, onClick = onLink).padding(horizontal = Nadi2Spacing.sm, vertical = Nadi2Spacing.xs),
                color = colors.link,
                style = if (desktop) type.control else type.secondary,
            )
        }
    }
}

/** The server this session is on, when it is not Nadi Bot's own, as the messages about it name it. */
val LocalServerHost = staticCompositionLocalOf<String?> { null }

/** The chat list's connection is down: it is [trying] again, or [retry] does so now. */
@Immutable
class ListOffline(val trying: Boolean, val retry: () -> Unit)

/** Set where the chat list stands beside a chat: the chat's side says for both that the server is out of reach. */
val LocalListOffline = compositionLocalOf<ListOffline?> { null }

/** "Can’t reach Nadi Bot", or the address of a server of one's own. */
@Composable
internal fun cannotReach(): String = LocalServerHost.current?.let { stringResource(Res.string.offline_title_host, it) } ?: stringResource(Res.string.offline_title)

/** [trying] for long enough to be seen, as a refused connection ends at once. */
@Composable
private fun shownTrying(trying: Boolean): Boolean {
    var shown by remember { mutableStateOf(trying) }
    LaunchedEffect(trying) {
        if (!trying && shown) delay(TRYING_SHOWN_MS)
        shown = trying
    }
    return shown || trying
}

private const val TRYING_SHOWN_MS = 700L

/**
 * In place of what could not be loaded at all, because the server cannot be reached. The app keeps
 * trying by itself; [trying] says it does so right now.
 */
@Composable
fun ServerUnreachable(trying: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val busy = shownTrying(trying)
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(cannotReach(), stringResource(Res.string.offline_check), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, icon = Nadi2Icons.WifiOff) {
            // The words take the button's place, so nothing moves.
            Box(Modifier.heightIn(min = Nadi2Theme.dimens.buttonHeight), contentAlignment = Alignment.Center) {
                if (busy) Text(stringResource(Res.string.offline_trying), color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
                else Nadi2Button(stringResource(Res.string.home_try_again), onRetry, variant = ButtonVariant.SECONDARY, pill = !Nadi2Theme.isDesktop)
            }
        }
    }
}

/**
 * The offline notice. On touch it is a card at the top of the list; on desktop a strip across the
 * top of the pane with a hairline under it and a "Try now" button. While [trying] it says so instead.
 * One that says something else is not [offline] and has no icon of a lost connection.
 */
@Composable
fun OfflineBanner(message: String, modifier: Modifier = Modifier, trying: Boolean = false, offline: Boolean = true, onRetry: (() -> Unit)? = null) {
    val colors = Nadi2Theme.colors
    val busy = shownTrying(trying)
    val type = Nadi2Theme.type
    if (Nadi2Theme.isDesktop) {
        Column(modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().background(colors.muted).padding(horizontal = Nadi2Spacing.lg, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (offline) Nadi2Icon(Nadi2Icons.WifiOff, 16.dp, colors.mutedForeground, Modifier.testTag(OFFLINE_ICON_TAG))
                Text(message, Modifier.weight(1f), color = colors.foreground, style = type.secondary)
                BannerAction(busy, onRetry)
            }
            HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
        }
    } else {
        Row(
            modifier
                .fillMaxWidth()
                .padding(horizontal = Nadi2Spacing.lg, vertical = Nadi2Spacing.xs)
                .clip(RoundedCornerShape(Nadi2Radius.card))
                .background(colors.card)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (offline) Nadi2Icon(Nadi2Icons.WifiOff, 17.dp, colors.mutedForeground, Modifier.testTag(OFFLINE_ICON_TAG))
            Text(message, Modifier.weight(1f), color = colors.foreground, style = type.caption)
            BannerAction(busy, onRetry)
        }
    }
}

internal const val OFFLINE_ICON_TAG = "offline-icon"

@Composable
private fun BannerAction(trying: Boolean, onRetry: (() -> Unit)?) {
    if (onRetry == null) return
    if (trying) Text(stringResource(Res.string.offline_trying), color = Nadi2Theme.colors.mutedForeground, style = Nadi2Theme.type.caption)
    else Nadi2Button(stringResource(Res.string.home_try_now), onRetry, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
}

/**
 * Something went wrong with a reply or a load: a warning icon, what happened, what fixes it, and
 * Try again (with an optional Details).
 */
@Composable
fun ErrorCard(
    title: String,
    message: String,
    /** Null leaves out Try again, for a failure that would fail the same way again. */
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onDetails: (() -> Unit)? = null,
    /** What else fixes it, each a label and what it does, ahead of Try again. */
    actions: List<Pair<String, () -> Unit>> = emptyList(),
) {
    val colors = Nadi2Theme.colors
    val type = Nadi2Theme.type
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Nadi2Radius.bubble))
            .background(colors.card)
            .padding(horizontal = Nadi2Spacing.lg, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md),
    ) {
        Nadi2Icon(Nadi2Icons.TriangleAlert, 18.dp, colors.warning, Modifier.padding(top = 1.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.foreground, style = type.secondary.copy(fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.height(Nadi2Spacing.xxs))
            Text(message, color = colors.mutedForeground, style = type.caption)
            if (onRetry == null && onDetails == null && actions.isEmpty()) return@Column
            Spacer(Modifier.height(Nadi2Spacing.md))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm)) {
                actions.forEachIndexed { i, (label, act) -> Nadi2Button(label, act, variant = if (i == 0) ButtonVariant.PRIMARY else ButtonVariant.SECONDARY, size = ButtonSize.SMALL) }
                if (onRetry != null) Nadi2Button(stringResource(Res.string.home_try_again), onRetry, variant = if (actions.isEmpty()) ButtonVariant.PRIMARY else ButtonVariant.SECONDARY, size = ButtonSize.SMALL, icon = Nadi2Icons.RefreshCw)
                if (onDetails != null) Nadi2Button(stringResource(Res.string.home_details), onDetails, variant = ButtonVariant.SECONDARY, size = ButtonSize.SMALL)
            }
        }
    }
}
