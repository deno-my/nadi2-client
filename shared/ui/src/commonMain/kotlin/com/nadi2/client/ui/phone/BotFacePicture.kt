package com.nadi2.client.ui.phone

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import com.nadi2.client.ui.BotFace
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.theme.Nadi2Theme

/** The bot at rest as the chat list draws it, for a picture shown outside the app. */
@Composable
fun BotFacePicture(face: BotFace, size: Dp) = Nadi2Theme(darkTheme = false) {
    val photo = face.photo
    if (photo != null) Image(photo, null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    else BotAvatar(face.color, face.id, size, logo = face.logo)
}
