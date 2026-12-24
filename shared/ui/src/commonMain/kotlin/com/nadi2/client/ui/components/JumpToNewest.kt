package com.nadi2.client.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.chat_jump_newest
import com.nadi2.client.ui.theme.LocalReduceMotion
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.menuShadow
import org.jetbrains.compose.resources.stringResource

/** How far from the newest message the reader must be before [JumpToNewest] shows. */
val JUMP_TO_NEWEST_DISTANCE: Dp = 80.dp

/**
 * Whether a transcript drawn newest first ([LazyListState] with `reverseLayout`) is scrolled more
 * than [distance] away from its newest message. [room] is what the first row, with the gap over it,
 * keeps free under that message; 0 where the message is the first row itself.
 */
@Composable
fun rememberAwayFromNewest(listState: LazyListState, distance: Dp = JUMP_TO_NEWEST_DISTANCE, room: Dp = 0.dp): Boolean {
    val density = LocalDensity.current
    val away by remember(listState, density, distance, room) { derivedStateOf { listState.isAwayFromNewest(density, room, distance) } }
    return away
}

internal fun LazyListState.isAwayFromNewest(density: Density, room: Dp, distance: Dp = JUMP_TO_NEWEST_DISTANCE): Boolean = with(density) {
    when {
        firstVisibleItemIndex == 0 -> firstVisibleItemScrollOffset > distance.roundToPx()
        firstVisibleItemIndex == 1 && room > 0.dp -> room.roundToPx() + firstVisibleItemScrollOffset > distance.roundToPx()
        else -> true
    }
}

/**
 * The round button over the bottom of a chat that brings back the newest message: 44 points on a
 * phone, 36 on a computer, in the menus' colour and shadow. It fades in and out, or just appears
 * while Reduce Motion is on.
 */
@Composable
fun JumpToNewest(visible: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Nadi2Theme.colors
    val size = if (Nadi2Theme.isDesktop) 36.dp else 44.dp
    val fade = if (LocalReduceMotion.current) 0 else 200
    val label = stringResource(Res.string.chat_jump_newest)
    AnimatedVisibility(visible, modifier, enter = fadeIn(tween(fade)), exit = fadeOut(tween(fade))) {
        Box(
            Modifier
                .size(size)
                .menuShadow(CircleShape)
                .clip(CircleShape)
                .background(colors.popover)
                .hairline(colors.border, CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Nadi2Icon(Nadi2Icons.ArrowDown, if (Nadi2Theme.isDesktop) 16.dp else 20.dp, colors.foreground)
        }
    }
}
