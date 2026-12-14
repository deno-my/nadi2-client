package com.nadi2.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.Nadi2Icon
import com.nadi2.client.ui.icons.Nadi2Icons
import com.nadi2.client.ui.photo.PhotoCropFlow
import com.nadi2.client.ui.photo.PhotoSource
import com.nadi2.client.ui.photo.avatarDataUrl
import com.nadi2.client.ui.photo.decodePhoto
import com.nadi2.client.ui.photo.photoDropTarget
import com.nadi2.client.ui.photo.rememberPhotoPicker
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.bot_photo_add
import com.nadi2.client.ui.resources.bot_photo_change
import com.nadi2.client.ui.resources.bot_photo_choose_file
import com.nadi2.client.ui.resources.bot_photo_drop_hint
import com.nadi2.client.ui.resources.bot_photo_file_title
import com.nadi2.client.ui.resources.bot_photo_library
import com.nadi2.client.ui.resources.bot_photo_menu
import com.nadi2.client.ui.resources.bot_photo_nothing_to_paste
import com.nadi2.client.ui.resources.bot_photo_paste
import com.nadi2.client.ui.resources.bot_photo_remove
import com.nadi2.client.ui.resources.bot_photo_take
import com.nadi2.client.ui.resources.bot_photo_too_big
import com.nadi2.client.ui.resources.bot_photo_unreadable
import com.nadi2.client.ui.resources.common_cancel
import com.nadi2.client.ui.theme.Nadi2Layout
import com.nadi2.client.ui.theme.Nadi2Radius
import com.nadi2.client.ui.theme.Nadi2Spacing
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.nadi2DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** One way to change the photo, as the menu lists it. */
private class PhotoAction(val label: StringResource, val icon: ImageVector, val destructive: Boolean = false, val run: () -> Unit)

/**
 * The form's photo: the avatar with a camera badge and "Add photo" or "Change photo" under it,
 * which open the photo menu (a popover on a computer, an action sheet on a phone). A picked
 * picture opens the crop view; the cropped circle is shrunk to a `data:` URL the server takes and
 * handed to [onPhoto]. On a computer an image can also be dropped on the avatar.
 */
@Composable
internal fun BotPhotoField(
    photo: String?,
    color: String,
    avatarId: String,
    logo: Boolean,
    size: Dp,
    onPhoto: (String?) -> Unit,
    onProblem: (BotMessage) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Nadi2Theme.colors
    val desktop = Nadi2Theme.isDesktop
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<ImageBitmap?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val receive: (ByteArray) -> Unit = { bytes ->
        scope.launch {
            val image = withContext(Dispatchers.Default) { decodePhoto(bytes) }
            if (image == null) onProblem(BotMessage.Known(Res.string.bot_photo_unreadable)) else picked = image
        }
    }
    val picker = rememberPhotoPicker(
        stringResource(Res.string.bot_photo_file_title),
        onPicked = receive,
        onNothing = { onProblem(BotMessage.Known(Res.string.bot_photo_nothing_to_paste)) },
    )
    val actions = buildList {
        picker.sources.forEach { source ->
            val (label, icon) = when (source) {
                PhotoSource.LIBRARY -> Res.string.bot_photo_library to Nadi2Icons.Images
                PhotoSource.CAMERA -> Res.string.bot_photo_take to Nadi2Icons.Camera
                PhotoSource.FILE -> Res.string.bot_photo_choose_file to Nadi2Icons.Folder
                PhotoSource.PASTE -> Res.string.bot_photo_paste to Nadi2Icons.Clipboard
            }
            add(PhotoAction(label, icon) { picker.pick(source) })
        }
        if (photo != null) add(PhotoAction(Res.string.bot_photo_remove, Nadi2Icons.Trash2, destructive = true) { onPhoto(null) })
    }
    val canChange = actions.isNotEmpty()
    val menuLabel = stringResource(Res.string.bot_photo_menu)

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.photoDropTarget(receive)) {
            BotAvatar(photo ?: color, avatarId, size, logo = logo)
            if (canChange) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(4.dp, 2.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colors.dialog)
                        .border(Nadi2Layout.hairline, colors.border, CircleShape)
                        .clickable(role = Role.Button) { menuOpen = true }
                        .semantics { contentDescription = menuLabel },
                    contentAlignment = Alignment.Center,
                ) { Nadi2Icon(Nadi2Icons.Camera, 15.dp, colors.foreground) }
            }
        }
        if (canChange) {
            Box {
                Text(
                    stringResource(if (photo == null) Res.string.bot_photo_add else Res.string.bot_photo_change),
                    Modifier
                        .padding(top = Nadi2Spacing.sm)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(role = Role.Button) { menuOpen = true }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    color = colors.link,
                    style = Nadi2Theme.type.body,
                )
                if (desktop) {
                    DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }, containerColor = colors.dialog) {
                        actions.forEachIndexed { index, action ->
                            if (action.destructive && index > 0) HorizontalDivider(color = colors.border)
                            val ink = if (action.destructive) colors.destructive else colors.foreground
                            DropdownMenuItem(
                                text = { Text(stringResource(action.label), color = ink, style = Nadi2Theme.type.body) },
                                leadingIcon = { Nadi2Icon(action.icon, 17.dp, ink) },
                                onClick = {
                                    menuOpen = false
                                    action.run()
                                },
                            )
                        }
                    }
                }
            }
            if (desktop && PhotoSource.FILE in picker.sources) {
                Text(stringResource(Res.string.bot_photo_drop_hint), Modifier.padding(top = Nadi2Spacing.xxs), color = colors.mutedForeground, style = Nadi2Theme.type.caption)
            }
        }
    }

    if (!desktop && menuOpen) {
        PhotoActionSheet(actions, onDismiss = { menuOpen = false })
    }
    picked?.let { image ->
        PhotoCropFlow(
            image,
            onUse = { source ->
                picked = null
                scope.launch {
                    val url = withContext(Dispatchers.Default) { avatarDataUrl(image, source) }
                    if (url == null) onProblem(BotMessage.Known(Res.string.bot_photo_too_big)) else onPhoto(url)
                }
            },
            onCancel = { picked = null },
            onChooseAnother = if (PhotoSource.FILE in picker.sources) ({
                picked = null
                picker.pick(PhotoSource.FILE)
            }) else null,
        )
    }
}

/** A phone action sheet: the actions in one card, and Cancel in its own card under it. */
@Composable
private fun PhotoActionSheet(actions: List<PhotoAction>, onDismiss: () -> Unit) {
    val colors = Nadi2Theme.colors
    val shape = RoundedCornerShape(Nadi2Radius.card)
    Dialog(onDismissRequest = onDismiss, properties = nadi2DialogProperties()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(colors.overlay)
                .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
                .safeDrawingPadding()
                .padding(horizontal = Nadi2Spacing.sm, vertical = Nadi2Spacing.sm),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(Modifier.pointerInput(Unit) { detectTapGestures { } }) {
                Column(Modifier.fillMaxWidth().clip(shape).background(colors.dialog)) {
                    actions.forEachIndexed { index, action ->
                        if (index > 0) HorizontalDivider(thickness = Nadi2Layout.hairline, color = colors.border)
                        SheetActionRow(stringResource(action.label), action.icon, if (action.destructive) colors.destructive else colors.link) {
                            onDismiss()
                            action.run()
                        }
                    }
                }
                Spacer(Modifier.height(Nadi2Spacing.sm))
                Box(Modifier.fillMaxWidth().clip(shape).background(colors.dialog)) {
                    SheetActionRow(stringResource(Res.string.common_cancel), null, colors.link, bold = true, onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(text: String, icon: ImageVector?, ink: Color, bold: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).clickable(role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(Nadi2Spacing.md, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Nadi2Icon(icon, 22.dp, ink)
        Text(text, color = ink, style = Nadi2Theme.type.title.copy(fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal, fontSize = Nadi2Theme.type.body.fontSize * 1.18f))
    }
}
