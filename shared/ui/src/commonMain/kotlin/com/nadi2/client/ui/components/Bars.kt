package com.nadi2.client.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme

/**
 * What the window around the app draws. On a Mac the app runs in a native window with a
 * transparent title bar: the traffic lights sit over the app's top-left corner, and the strip
 * across the top doubles as the title bar, so it must let the window be dragged by it.
 */
class WindowChrome(
    /** Space to keep clear at the top left for the window's own buttons (the traffic lights). */
    val titleBarInset: Dp = 0.dp,
    /** Space to keep clear across the top for the system's clock and battery, and a small iPad window's buttons. */
    val topInsets: @Composable () -> WindowInsets = { WindowInsets.statusBars },
    /** Wraps a bar so the window can be dragged by it. */
    val dragArea: @Composable (modifier: Modifier, content: @Composable () -> Unit) -> Unit = { modifier, content ->
        Box(modifier) { content() }
    },
)

/** The window chrome of the running app; none by default (phones, the web). */
val LocalWindowChrome = staticCompositionLocalOf { WindowChrome() }

/**
 * The phone's top bar: 52 points, actions at both ends, and the title (or an avatar and a title)
 * centred over the whole width. [hairline] draws the 1-point line under it, for screens whose
 * content scrolls beneath.
 */
@Composable
fun TopBar(
    modifier: Modifier = Modifier,
    hairline: Boolean = false,
    leading: @Composable RowScope.() -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
    center: @Composable BoxScope.() -> Unit = {},
) {
    val chrome = LocalWindowChrome.current
    Column(modifier.fillMaxWidth()) {
        // In a desktop window this bar is the title bar: it drags the window and keeps clear of the traffic lights.
        chrome.dragArea(Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight)) {
            Box(Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight).padding(start = Nadi2Spacing.sm + chrome.titleBarInset, end = Nadi2Spacing.sm)) {
                Box(Modifier.align(Alignment.Center), contentAlignment = Alignment.Center, content = center)
                Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically, content = leading)
                Row(
                    Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs),
                    content = trailing,
                )
            }
        }
        if (hairline) HorizontalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
    }
}

/** The centred title of a [TopBar]. */
@Composable
fun TopBarTitle(title: String) {
    Text(
        title,
        color = Nadi2Theme.colors.foreground,
        style = Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * The header inside a desktop panel: 52 points, the title on the left, actions on the right,
 * and with [hairline] a line under it.
 */
@Composable
fun PaneHeader(
    modifier: Modifier = Modifier,
    hairline: Boolean = true,
    startInset: Dp = 0.dp,
    actions: @Composable RowScope.() -> Unit = {},
    title: @Composable RowScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(Nadi2Layout.topBarHeight).padding(start = Nadi2Spacing.lg + startInset, end = Nadi2Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm),
        ) {
            title()
            Box(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.xxs), content = actions)
        }
        if (hairline) HorizontalDivider(thickness = Nadi2Layout.hairline, color = Nadi2Theme.colors.border)
    }
}
