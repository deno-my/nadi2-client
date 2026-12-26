package com.nadi2.client.ui.phone

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.nadi2.client.ui.BotFace
import org.jetbrains.skia.EncodedImageFormat

/** The bot as the chat list draws it, [pixels] wide, as PNG. Call it on the main thread. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun BotFace.png(pixels: Int): ByteArray? {
    val scene = ImageComposeScene(pixels, pixels, Density(DENSITY)) { BotFacePicture(this@png, (pixels / DENSITY).dp) }
    return try {
        scene.render().encodeToData(EncodedImageFormat.PNG)?.bytes
    } finally {
        scene.close()
    }
}

private const val DENSITY = 3f
