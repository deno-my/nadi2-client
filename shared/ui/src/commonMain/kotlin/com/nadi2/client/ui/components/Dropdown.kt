package com.nadi2.client.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.nadi2.client.ui.haptics.HapticMoment
import com.nadi2.client.ui.haptics.LocalHaptics
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Theme

internal const val DROPDOWN_TAG = "dropdown"

/**
 * A menu hanging from a button or a field, with the same card and rows as the app's other menus:
 * 24-point rows on a computer, 44 on touch. Material's own has rows of at least 48. Place it in a
 * Box with what it hangs from, and fill it with [DropdownChoice].
 */
@Composable
fun Nadi2Dropdown(expanded: Boolean, onDismiss: () -> Unit, minWidth: Dp = 188.dp, content: @Composable ColumnScope.() -> Unit) {
    if (!expanded) return
    val desktop = Nadi2Theme.isDesktop
    val position = with(LocalDensity.current) { MenuPosition(IntOffset(0, 4.dp.roundToPx()), margin = (if (desktop) 8.dp else 48.dp).roundToPx()) }
    Popup(popupPositionProvider = position, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val focus = LocalFocusManager.current
        val keys = remember { FocusRequester() }
        LaunchedEffect(Unit) { keys.requestFocus() }
        Column(
            Modifier
                .testTag(DROPDOWN_TAG)
                .widthIn(min = minWidth, max = 340.dp)
                .width(IntrinsicSize.Max)
                .heightIn(max = 420.dp)
                .menuSurface()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.Escape -> onDismiss()
                        Key.DirectionDown -> focus.moveFocus(FocusDirection.Next)
                        Key.DirectionUp -> focus.moveFocus(FocusDirection.Previous)
                        else -> return@onKeyEvent false
                    }
                    true
                }
                .focusRequester(keys)
                .focusable()
                .verticalScroll(rememberScrollState()),
            content = content,
        )
    }
}

/**
 * One choice of a [Nadi2Dropdown]. [startsGroup] parts it from the one before with a line. [picks]
 * is for the menus that hold one value: another choice than the [checked] one is felt.
 */
@Composable
fun DropdownChoice(
    label: String,
    icon: ImageVector? = null,
    detail: String? = null,
    checked: Boolean = false,
    destructive: Boolean = false,
    startsGroup: Boolean = false,
    unread: Boolean = false,
    picks: Boolean = false,
    onClick: () -> Unit,
) {
    val haptics = LocalHaptics.current
    if (startsGroup) MenuLine()
    MenuChoice(icon, label, if (checked) Modifier.semantics { selected = true } else Modifier, detail, checked = checked, destructive = destructive, unread = unread) {
        if (picks && !checked) haptics.perform(HapticMoment.SELECTION)
        onClick()
    }
}

/** A quiet heading over some of a [Nadi2Dropdown]'s choices, under a line. */
@Composable
fun DropdownHeading(text: String) {
    MenuLine()
    Text(
        text,
        Modifier.padding(horizontal = if (Nadi2Theme.isDesktop) 6.dp else 16.dp, vertical = 4.dp).semantics { heading() },
        color = Nadi2Theme.colors.mutedForeground,
        style = Nadi2Theme.type.caption,
    )
}

/** The line between groups of a menu's choices. */
@Composable
internal fun MenuLine() {
    val desktop = Nadi2Theme.isDesktop
    HorizontalDivider(
        if (desktop) Modifier.padding(horizontal = 6.dp, vertical = 4.dp) else Modifier,
        Nadi2Layout.hairline,
        Nadi2Theme.colors.border,
    )
}
