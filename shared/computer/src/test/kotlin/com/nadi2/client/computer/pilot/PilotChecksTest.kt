package com.nadi2.client.computer.pilot

import com.nadi2.client.computer.helper.WireExplained
import com.nadi2.client.computer.helper.helperJson
import java.awt.Color
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PilotChecksTest {
    private val button = Rectangle(20, 40, 60, 20)

    /** The target as a JPEG: teal, with a button and an orange face in it. [over] draws what leaked in. */
    private fun picture(label: Color = Color.WHITE, width: Int = 200, over: (Graphics2D) -> Unit = {}): BufferedImage {
        val image = BufferedImage(width, 100, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        graphics.color = Color(48, 176, 199)
        graphics.fillRect(0, 0, width, 100)
        graphics.color = label
        graphics.fill(button)
        graphics.color = Color(255, 149, 0)
        graphics.fillOval(100, 45, 12, 12)
        over(graphics)
        return LeakCheck.image(ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray())
    }

    private fun check(under: BufferedImage) = LeakCheck(picture(), under, listOf(Rectangle(12, 32, 76, 36)))

    @Test
    fun `a target that only looks out of use is still the target alone`() {
        assertTrue(check(picture()).onlyTarget)
        val dimmed = check(picture(label = Color.LIGHT_GRAY))
        assertTrue(dimmed.onlyTarget, dimmed.asLines().joinToString())
        assertTrue(dimmed.changed.count > 0)
        assertEquals(0, dimmed.changedOutside.count)
    }

    @Test
    fun `a piece of the other window is noticed, also over a control and with its place`() {
        for (colour in listOf(Color.MAGENTA, Color.GREEN)) {
            val leaked = check(picture { it.apply { color = colour }.fillRect(32, 40, 16, 16) })
            assertFalse(leaked.onlyTarget)
            assertTrue(leaked.otherNew.count > 100, "${leaked.otherNew}")
            assertEquals(0, leaked.otherBefore.count)
            assertTrue("from 32,40 to 47,55" in leaked.otherNew.toString(), "${leaked.otherNew}")
        }
    }

    @Test
    fun `another window that shines through is noticed by the change`() {
        val leaked = check(picture { it.apply { color = Color(255, 0, 255, 80) }.fillRect(150, 0, 50, 50) })
        assertEquals(0, leaked.otherNew.count)
        assertTrue(leaked.changedOutside.count > 2_000, "${leaked.changedOutside}")
        assertFalse(leaked.onlyTarget)
    }

    @Test
    fun `pictures that cannot be compared are not taken for a good result`() {
        assertFalse(check(picture(width = 100)).onlyTarget)
        val blank = BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB)
        assertFalse(LeakCheck(blank, blank, emptyList()).onlyTarget)
    }

    @Test
    fun `an open port is told apart from files and from other programs`() {
        val lines = """
            COMMAND   PID USER   FD   TYPE             DEVICE SIZE/OFF NODE NAME
            helper    42 me    cwd    DIR               1,18      640    2 /
            helper    42 me      0u  unix 0x1234567890      0t0      ->0x12
            helper    42 me      5u  IPv4 0x1234567890      0t0  TCP 127.0.0.1:5000 (LISTEN)
            other     43 me      5u  IPv6 0x1234567890      0t0  TCP *:80 (LISTEN)
        """.trimIndent().lines()
        assertEquals(OpenFiles(3, listOf("TCP 127.0.0.1:5000 (LISTEN)"), 1), OpenFiles.parse(lines, 42))
        assertFailsWith<IllegalStateException> { OpenFiles.parse(lines, 44) }
    }

    @Test
    fun `what the helper saw of each window is written in one line`() {
        val answer = """{"on_screen":[
            {"window":7,"layer":0,"order":"target","bounds":[0,0,9,9],"listed":[{"role":"AXWindow","subrole":"AXUnknown","modal":false,"is_target":true}],"middle":null,"counted_as":null,"why_not":"is_target"},
            {"window":8,"layer":8,"order":"behind","bounds":[1,2,30,40],"frame":[6,7,20,30],"listed":[],"middle":null,"counted_as":null,"why_not":"behind_target"}
            ],"not_on_screen":[{"bounds":null,"listed":{"role":"AXWindow","subrole":"AXDialog","modal":true,"is_target":false}}]}"""
        val expected = listOf(
            "window 7, layer 0, target, at 0,0,9,9, listed as AXWindow/AXUnknown, not modal; not counted: is_target",
            "window 8, layer 8, behind, at 1,2,30,40 (without its margin at 6,7,20,30), not listed by Accessibility; not counted: behind_target",
            "not on the screen: listed as AXWindow/AXDialog, modal, at no place",
        )
        assertEquals(expected, helperJson.decodeFromString<WireExplained>(answer).asLines())
    }
}
