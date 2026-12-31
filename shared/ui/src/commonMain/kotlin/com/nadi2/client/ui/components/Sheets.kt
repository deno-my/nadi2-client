package com.nadi2.client.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nadi2.client.ui.AsksPerson
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.pages.CoversNativeViews
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.resources.common_close
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.dialogDrawsOwnScrim
import com.nadi2.client.ui.theme.nadi2DialogProperties
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The sheet's drag handle: 36 by 5 points in the input grey, 6 points from the top. */
@Composable
fun SheetHandle(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp, 5.dp).clip(RoundedCornerShape(3.dp)).background(Nadi2Theme.colors.input))
    }
}

/**
 * The header row of a sheet: Cancel on the left, the title centred, and an optional action on
 * the right, 48 points tall.
 */
@Composable
fun SheetHeader(title: String, onCancel: () -> Unit, modifier: Modifier = Modifier, action: @Composable RowScope.() -> Unit = {}) {
    Box(modifier.fillMaxWidth().height(48.dp).padding(horizontal = Nadi2Spacing.sm)) {
        Text(
            title,
            Modifier.align(Alignment.Center),
            color = Nadi2Theme.colors.foreground,
            style = Nadi2Theme.type.body.copy(fontWeight = FontWeight.SemiBold),
        )
        Nadi2Button(stringResource(Res.string.common_cancel), onCancel, Modifier.align(Alignment.CenterStart), variant = ButtonVariant.GHOST, size = ButtonSize.SMALL)
        Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically, content = action)
    }
}

/**
 * A bottom sheet (touch): the dialog colour, 28-point top corners, the drag handle, and the
 * token scrim behind it. A menu opened from inside it is over it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Nadi2BottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    container: Color = Nadi2Theme.colors.dialog,
    /** False where the content runs to the screen's bottom edge and keeps clear of it by itself. */
    insets: Boolean = true,
    /** False while the content goes back by itself: on an iPhone the sheet would take the swipe from the edge and close. */
    closesOnBack: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    AsksPerson()
    val colors = Nadi2Theme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier.closesWhenPulledDown(sheetState, onDismiss),
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = Nadi2Radius.sheet, topEnd = Nadi2Radius.sheet),
        containerColor = container,
        contentColor = colors.foreground,
        tonalElevation = 0.dp,
        scrimColor = colors.overlay,
        dragHandle = { SheetHandle() },
        contentWindowInsets = { if (insets) BottomSheetDefaults.modalWindowInsets else WindowInsets(0) },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = closesOnBack),
        content = { SheetMenus { content() } },
    )
}

/**
 * Closes a sheet that is let go well below its place, unless the finger was on its way back up. The
 * sheet decides this too, but it measures the finger against itself while it moves: on an iPhone a
 * late frame then looks like a flick upwards, and the sheet springs back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Modifier.closesWhenPulledDown(sheet: SheetState, onClosed: () -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val closed by rememberUpdatedState(onClosed)
    return pointerInput(sheet) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val place = sheet.requireOffset()
            val finger = VelocityTracker()
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                finger.addPosition(change.uptimeMillis, change.position + Offset(0f, sheet.requireOffset()))
                if (!change.pressed) break
            }
            if (!isPulledDown((sheet.requireOffset() - place).toDp(), finger.calculateVelocity().y.toDp())) return@awaitEachGesture
            scope.launch {
                // After the sheet has made its own choice, which this replaces.
                withFrameNanos {}
                sheet.hide()
            }.invokeOnCompletion { if (!sheet.isVisible) closed() }
        }
    }
}

/** Whether a sheet let go [moved] below its place, at [velocity] a second, is to close. */
internal fun isPulledDown(moved: Dp, velocity: Dp): Boolean = moved > 120.dp && velocity > (-125).dp

/**
 * The surface of a sheet or dialog drawn in place, without a window: what [Nadi2BottomSheet] and
 * [Nadi2Dialog] show, for layouts that host it themselves and for previews.
 */
@Composable
fun SheetSurface(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = Nadi2Radius.sheet, topEnd = Nadi2Radius.sheet))
            .background(Nadi2Theme.colors.dialog),
    ) {
        SheetHandle()
        content()
    }
}

/**
 * A dialog's card: the dialog colour, with 12-point corners, 16 of padding and a hairline on desktop and
 * 28-point corners on touch.
 */
@Composable
fun DialogSurface(modifier: Modifier = Modifier, width: Dp? = null, padding: PaddingValues? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val shape = RoundedCornerShape(Nadi2Theme.dimens.dialogRadius)
    Column(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier.widthIn(max = 400.dp))
            .clip(shape)
            .background(colors.dialog)
            .then(if (desktop) Modifier.hairline(colors.border, shape) else Modifier)
            .padding(padding ?: Nadi2Theme.dimens.dialogPadding),
        content = content,
    )
}

/** A dialog's title: 15 on 22 on a computer, as its controls are compact there. */
val dialogTitleStyle: TextStyle
    @Composable get() = if (Nadi2Theme.isDesktop) Nadi2Theme.type.cardTitle.copy(fontWeight = FontWeight.SemiBold) else Nadi2Theme.type.headline

/** A centred modal dialog over the token scrim; a tap on the scrim dismisses it. */
@Composable
fun Nadi2Dialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AsksPerson()
    Dialog(onDismissRequest = onDismiss, properties = nadi2DialogProperties()) {
        DialogScrim(onDismiss, drawScrim = dialogDrawsOwnScrim, content = content)
    }
}

/** The scrim and centring of a dialog; also used to draw a dialog in place in previews. */
@Composable
fun DialogScrim(onDismiss: () -> Unit, drawScrim: Boolean = true, content: @Composable () -> Unit) {
    CoversNativeViews()
    val colors = Nadi2Theme.colors
    Box(
        Modifier
            .fillMaxSize()
            .then(if (drawScrim) Modifier.background(colors.overlay) else Modifier)
            // A tap outside the card dismisses. Plain tap handling rather than `clickable`, so
            // neither the scrim nor the card becomes a screen-sized, unnamed button to assistive
            // technology, in front of the dialog's own buttons. Escape or Back still dismisses.
            .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 36.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Taps on the card itself must not reach the scrim.
        Box(Modifier.pointerInput(Unit) { detectTapGestures { } }) { content() }
    }
}

/**
 * A confirmation, such as "Sign out?": a title, what will happen, and Cancel beside the action.
 * A [destructive] action takes the destructive fill (a pill on touch). [content] goes under the
 * message. While [busy] nothing can be pressed; [error] says why the action failed.
 */
@Composable
fun ConfirmContent(
    title: String,
    message: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    busy: Boolean = false,
    error: String? = null,
    /** In place of "Cancel", where that is the name of the action. */
    dismissLabel: String = stringResource(Res.string.common_cancel),
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    DialogSurface(width = if (desktop) 380.dp else null) {
        Text(title, color = colors.foreground, style = dialogTitleStyle)
        if (message != null) {
            Spacer(Modifier.height(if (desktop) Nadi2Spacing.xs else 10.dp))
            Text(message, color = colors.mutedForeground, style = Nadi2Theme.type.secondary)
        }
        content()
        if (error != null) {
            Spacer(Modifier.height(Nadi2Spacing.md))
            Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.destructive, style = Nadi2Theme.type.secondary)
        }
        Spacer(Modifier.height(if (desktop) Nadi2Spacing.lg else 22.dp))
        DialogButtons(confirmLabel, onConfirm, onDismiss, destructive = destructive, enabled = confirmEnabled, busy = busy, dismissLabel = dismissLabel)
    }
}

/** Cancel and the action, at the end of a dialog. While [busy] neither can be pressed. */
@Composable
internal fun DialogButtons(
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    dismissLabel: String = stringResource(Res.string.common_cancel),
) {
    val desktop = Nadi2Theme.isDesktop
    // Names too long for one line go under each other.
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.sm, Alignment.End), verticalArrangement = Arrangement.spacedBy(Nadi2Spacing.xs)) {
        Nadi2Button(
            dismissLabel, onDismiss,
            variant = if (desktop) ButtonVariant.SECONDARY else ButtonVariant.GHOST,
            enabled = !busy,
            height = if (desktop) null else 40.dp,
        )
        Nadi2Button(
            confirmLabel, onConfirm,
            variant = if (destructive) ButtonVariant.DESTRUCTIVE else ButtonVariant.PRIMARY,
            pill = !desktop,
            height = if (desktop) null else 40.dp,
            enabled = enabled && !busy,
        )
    }
}

/** [ConfirmContent] in a [Nadi2Dialog]. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    dismissLabel: String = stringResource(Res.string.common_cancel),
) {
    Nadi2Dialog(onDismiss) { ConfirmContent(title, message, confirmLabel, onConfirm, onDismiss, destructive, dismissLabel = dismissLabel) }
}

/** The close button of a desktop dialog or inspector. */
@Composable
fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Nadi2IconButton(Nadi2Icons.X, stringResource(Res.string.common_close), onClick, modifier, tint = Nadi2Theme.colors.mutedForeground, iconSize = 16.dp, square = true)
}
