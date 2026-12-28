package com.nadi2.client.ui.menu

import com.sun.jna.Function
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/** A picture handed to AppKit, which only a Mac has. */
class MacMenuPictureTest {
    private fun png(side: Int) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray()

    @Test
    fun aPictureKeepsOneForEachScaleOfScreen() {
        if (!System.getProperty("os.name").startsWith("Mac")) return
        NativeLibrary.getInstance("AppKit")
        val objc = NativeLibrary.getInstance("objc")
        val message: Function = objc.getFunction("objc_msgSend")
        fun send(receiver: Pointer?, selector: String, vararg arguments: Any?): Pointer? =
            message.invokePointer(arrayOf(receiver, objc.getFunction("sel_registerName").invokePointer(arrayOf(selector)), *arguments))
        for (sides in listOf(listOf(18, 36), listOf(36))) {
            val drawn = send(MacMenus.image(sides.map(::png)), "representations")
            val count = Pointer.nativeValue(send(drawn, "count"))
            assertEquals(sides.map { it.toLong() }, (0 until count).map { Pointer.nativeValue(send(send(drawn, "objectAtIndex:", it), "pixelsWide")) })
        }
    }
}
