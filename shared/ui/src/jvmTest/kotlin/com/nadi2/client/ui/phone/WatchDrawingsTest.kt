package com.nadi2.client.ui.phone

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.Density
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.chats.ChatRow
import com.nadi2.client.ui.photo.BotPhotos
import com.nadi2.client.ui.photo.decodePhoto
import com.nadi2.client.ui.theme.DarkColors
import com.nadi2.client.ui.theme.userBubbleColors
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Rule
import org.junit.rules.Timeout

class WatchDrawingsTest {
    /** Reading the font blocks its thread, so a mistake here would wait forever. */
    @get:Rule
    val limit: Timeout = Timeout.seconds(60)

    // Not on Dispatchers.Unconfined: what ends that wait would then be queued behind the thread that waits.
    @OptIn(ExperimentalComposeUiApi::class)
    private val drawings = WatchDrawings(BotPhotos { Nadi2Result.Failure(Nadi2Error.Network("")) }, Dispatchers.Default, { pixels, content ->
        val scene = ImageComposeScene(pixels, pixels, Density(WatchDrawings.DENSITY)) { content() }
        try {
            scene.render().toComposeImageBitmap()
        } finally {
            scene.close()
        }
    }) { image, png -> Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(if (png) EncodedImageFormat.PNG else EncodedImageFormat.JPEG, 85)?.bytes }

    /** watchOS opens these two, and no WebP. */
    private fun kind(bytes: ByteArray) = when {
        bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() -> "png"
        bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpeg"
        else -> "other"
    }

    private fun row(color: String?, members: List<String> = emptyList(), kind: ChatRow.Kind = if (members.isEmpty()) ChatRow.Kind.BOT else ChatRow.Kind.GROUP) =
        ChatRow("b1", kind, "Bot", "", null, color, members, members.indices.map { "m$it" }, pinned = false, unread = false)

    private fun bubble(color: String?, members: List<String> = emptyList()) = drawings.colors(row(color, members)).let { it.bubble to it.bubbleText }

    @Test
    fun aChatHasTheColoursOfTheIPhone() {
        // As in the approved pictures.
        assertEquals("#8A694A" to "#FFFFFF", bubble("#A27952"))
        assertEquals("#8463C8" to "#FFFFFF", bubble("#A97EFE"))
        assertEquals("#D86C2A" to "#0B0B0F", bubble("#FF781C"))
        assertEquals("#2677CC" to "#FFFFFF", bubble("#2A92FE"))
        assertEquals("#43AF62" to "#0B0B0F", bubble("#3ECB6B"))
        for (grey in listOf(bubble(null, listOf("#A27952", "#A97EFE")), bubble("data:image/png;base64,AA=="), bubble(null))) assertEquals("#5C5C5C" to "#FFFFFF", grey)
        for (color in listOf("#A27952::shape_3", "#00FF00", "#102030", "#FFFFFF")) {
            val phone = userBubbleColors(DarkColors, color, group = false)
            assertEquals(phone.background.toString(), androidx.compose.ui.graphics.Color(("FF" + bubble(color).first.drop(1)).toLong(16)).toString())
        }
        assertNull(drawings.colors(row(null, listOf("#A27952"))).face)
    }

    @Test
    fun picturesAreClearAroundTheBotAndFitAMessage() = runBlocking<Unit> {
        for (chat in listOf(row("#FF781C"), row("#A27952::shape_3"), row(null, listOf("#A27952", "#A97EFE")))) {
            val small = assertNotNull(drawings.row(chat))
            assertTrue(small.size < 14_000, "${small.size} bytes")
            assertEquals("png", kind(small))
            val image = decodePhoto(small)!!
            assertEquals(84, image.width)
            assertEquals(0f, image.toPixelMap()[0, 0].alpha)
            assertTrue(image.toPixelMap()[42, 42].alpha > 0.9f || chat.kind == ChatRow.Kind.GROUP)
            val face = assertNotNull(drawings.face(chat))
            assertTrue(face.size < 44_000, "${face.size} bytes")
            assertEquals("png", kind(face))
            assertEquals(128, decodePhoto(face)!!.width)
        }
        assertNull(drawings.row(row("/api/v1/bot-avatars/s1/b1")), "a photo that cannot be read comes later")
    }

    @Test
    fun aBotAtWorkMovesAndAPhotoOrGroupHoldsStill() = runBlocking<Unit> {
        val strip = assertNotNull(drawings.moving(row("#FF781C"), 12))
        assertTrue(strip.size < 44_000, "${strip.size} bytes")
        val image = decodePhoto(strip)!!
        assertEquals("jpeg", kind(strip))
        val side = image.height / 2
        assertEquals(image.width, side * 12)
        val pixels = image.toPixelMap()
        val frames = (0 until 12).map { f -> (0 until side step 3).flatMap { y -> (0 until side step 3).map { x -> pixels[f * side + x, y] } } }
        // Below: clear in the corner, solid in the middle.
        assertTrue(pixels[1, side + 1].red < 0.1f && pixels[side / 2, side + side / 2].red > 0.9f)
        for (f in 1 until 12) assertNotEquals(frames[f - 1], frames[f], "frame $f")
        assertNull(drawings.moving(row(null, listOf("#A27952")), 12))
        assertNull(drawings.moving(row("data:image/png;base64,AA=="), 12))
    }

    /** Writes the pictures to `build/watch`, for the Watch app's made-up chats: see docs/development.md. */
    @Test
    fun picturesOfTheMadeUpChats() = runBlocking<Unit> {
        val folder = File("build/watch").apply { mkdirs() }
        val bots = mapOf("nadi" to "#FF781C::shape_7", "writer" to "#A27952::shape_2", "travel" to "#A97EFE::shape_813", "researcher" to "#2A92FE::shape_2", "budget" to "#3ECB6B::shape_0").mapValues { row(it.value) }
        for ((name, chat) in bots + ("trip" to row(null, listOf("#A97EFE", "#3ECB6B")))) {
            File(folder, "$name.png").writeBytes(assertNotNull(drawings.row(chat)))
            drawings.moving(chat, 12)?.let { File(folder, "$name-moving.jpg").writeBytes(it) }
        }
    }
}
