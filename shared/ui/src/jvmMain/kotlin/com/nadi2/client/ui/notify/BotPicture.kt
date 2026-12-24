package com.nadi2.client.ui.notify

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.BotFace
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.theme.Nadi2Theme
import org.jetbrains.skia.EncodedImageFormat

/** The bot as the chat list draws it, [pixels] wide, as PNG. Call it on the AWT event thread. */
fun BotFace.png(pixels: Int): ByteArray? {
    val size = pixels / DENSITY
    val scene = ImageComposeScene(pixels, pixels, Density(DENSITY)) {
        Nadi2Theme(darkTheme = false) {
            val photo = photo
            if (photo != null) Image(photo, null, Modifier.size(size.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            else BotAvatar(color, id, size.dp, logo = logo)
        }
    }
    return try {
        scene.render().encodeToData(EncodedImageFormat.PNG)?.bytes
    } finally {
        scene.close()
    }
}

private const val DENSITY = 2f
