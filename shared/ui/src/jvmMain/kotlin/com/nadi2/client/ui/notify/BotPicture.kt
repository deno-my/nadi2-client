package com.nadi2.client.ui.notify

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.BotFace
import com.nadi2.client.ui.phone.BotFacePicture
import org.jetbrains.skia.EncodedImageFormat

/** The bot as the chat list draws it, [pixels] wide, as PNG. Call it on the AWT event thread. */
fun BotFace.png(pixels: Int): ByteArray? {
    val size = pixels / DENSITY
    val scene = ImageComposeScene(pixels, pixels, Density(DENSITY)) {
        BotFacePicture(this@png, size.dp)
    }
    return try {
        scene.render().encodeToData(EncodedImageFormat.PNG)?.bytes
    } finally {
        scene.close()
    }
}

private const val DENSITY = 2f
