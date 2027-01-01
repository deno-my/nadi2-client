package com.nadi2.client.ui.phone

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nadi2.client.data.bots.isBotPhoto
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.data.watch.WatchColors
import com.nadi2.client.data.watch.WatchLooks
import com.nadi2.client.ui.bots.BOT_CANVAS
import com.nadi2.client.ui.bots.BotFrame
import com.nadi2.client.ui.bots.BotPainter
import com.nadi2.client.ui.bots.BotPuppet
import com.nadi2.client.ui.bots.BotState
import com.nadi2.client.ui.bots.STILL_MARGIN
import com.nadi2.client.ui.bots.botTraits
import com.nadi2.client.ui.bots.moldOf
import com.nadi2.client.ui.bots.tonesOf
import com.nadi2.client.ui.components.AvatarMember
import com.nadi2.client.ui.components.BotAvatar
import com.nadi2.client.ui.components.GroupAvatar
import com.nadi2.client.ui.components.botLook
import com.nadi2.client.ui.photo.BotPhotos
import com.nadi2.client.ui.photo.LocalBotPhotos
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.Nadi2Theme
import com.nadi2.client.ui.theme.userBubbleColors
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Chats as the Apple Watch shows them, drawn by the code that draws the chat list. The Watch is
 * always dark.
 *
 * @param render draws what it is given on a clear square so many pixels wide.
 * @param encode writes a picture as PNG, or as JPEG without transparency. watchOS reads no WebP.
 * @param main where [render] may be called.
 */
internal class WatchDrawings(
    private val photos: BotPhotos,
    private val main: CoroutineDispatcher,
    private val render: (pixels: Int, content: @Composable () -> Unit) -> ImageBitmap?,
    private val encode: (image: ImageBitmap, png: Boolean) -> ByteArray?,
) : WatchLooks {
    override fun colors(row: ChatRow): WatchColors {
        val group = row.kind == ChatRow.Kind.GROUP
        val bubble = userBubbleColors(DarkColors, row.color, group)
        return WatchColors(
            face = row.color?.takeUnless { group || isBotPhoto(it) }?.let { botLook(it, row.id).color.hex() },
            bubble = bubble.background.hex(),
            bubbleText = bubble.foreground.hex(),
        )
    }

    override suspend fun row(row: ChatRow): ByteArray? = still(row, ROW)

    override suspend fun face(row: ChatRow): ByteArray? = still(row, FACE)

    private suspend fun still(row: ChatRow, pixels: Int): ByteArray? {
        for (look in listOfNotNull(row.color) + row.memberColors.take(SHOWN_MEMBERS)) if (isBotPhoto(look)) photos.image(look) ?: return null
        return withContext(main) {
            render(pixels) {
                CompositionLocalProvider(LocalBotPhotos provides photos) {
                    Nadi2Theme(darkTheme = true) {
                        val side = (pixels / DENSITY).dp
                        if (row.kind == ChatRow.Kind.GROUP) GroupAvatar(row.memberIds.zip(row.memberColors, ::AvatarMember), side) else BotAvatar(row.color, row.id, side)
                    }
                }
            }?.let { image ->
                // A large photo as PNG can be too much for one message. Its corners are then black, and the watch face shows it round.
                encode(image, true)?.takeIf { it.size <= PICTURE_BYTES } ?: encode(image, false)
            }
        }
    }

    override suspend fun moving(row: ChatRow, frames: Int): ByteArray? {
        val color = row.color
        if (row.kind == ChatRow.Kind.GROUP || color == null || isBotPhoto(color)) return null
        return withContext(main) { encode(withOpacityBelow(strip(row.id, color, frames)), false) }
    }

    /** The bot thinking, as the chat list shows one at work: [frames] moments from left to right, each with the room around it that it needs to move. */
    internal fun strip(id: String, color: String, frames: Int): ImageBitmap {
        val look = botLook(color, id)
        val margin = ceil(MOVING * STILL_MARGIN / BOT_CANVAS).toInt()
        val whole = MOVING + margin * 2
        val image = ImageBitmap(whole * frames, whole)
        val puppet = BotPuppet(botTraits(id), moldOf(look.shape), BotState.THINKING)
        val frame = BotFrame()
        val painter = BotPainter(tonesOf(look.body, onDark = true), small = true)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), whole.toFloat())) {
            repeat(frames) { i ->
                // In steps as short as on screen, which the springs need.
                if (i > 0) repeat(STEPS) { puppet.advance(FRAME_SECONDS / STEPS) }
                puppet.draw(frame, small = true)
                translate((whole * i + margin).toFloat(), margin.toFloat()) { with(painter) { paint(frame, side = MOVING.toFloat(), clean = true) } }
            }
        }
        return image
    }

    /** [image] on black, and under it how solid each of its points is, from black to white. As JPEG that is a third of a PNG, which has the same in one. */
    private fun withOpacityBelow(image: ImageBitmap): ImageBitmap {
        val both = ImageBitmap(image.width, image.height * 2)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(both), Size(both.width.toFloat(), both.height.toFloat())) {
            drawRect(Color.Black)
            drawImage(image)
            translate(top = image.height.toFloat()) { drawImage(image, colorFilter = ColorFilter.tint(Color.White)) }
        }
        return both
    }

    companion object {
        /** Pixels for a point, as on every Apple Watch. */
        const val DENSITY = 2f
        private const val ROW = 84
        
        /** The largest a watch face shows one. */
        private const val FACE = 128

        /** The bot without the room around it. */
        private const val MOVING = 72
        private const val STEPS = 8

        /** How long the Watch shows each, in `Pieces.swift`. */
        private const val FRAME_SECONDS = 0.16

        /** As `WatchRelay` lets through. */
        private const val PICTURE_BYTES = 44_000

        /** A group shows at most so many of its bots. */
        private const val SHOWN_MEMBERS = 3
    }
}

private fun Color.hex() = "#" + (toArgb() and 0xffffff).toString(16).padStart(6, '0').uppercase()
