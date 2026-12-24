package com.nadi2.client.computer.pilot

import com.nadi2.client.computer.helper.WireExplained
import com.nadi2.client.computer.helper.helperJson
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PilotChecksTest {
    private fun picture(decoyRows: Int): ByteArray {
        val image = BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        graphics.color = Color(48, 176, 199)
        graphics.fillRect(0, 0, 200, 100)
        graphics.color = Color.WHITE
        graphics.fillRect(20, 40, 60, 20)
        graphics.color = Color(255, 149, 0)
        graphics.fillRect(0, 0, 200, decoyRows)
        return ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
    }

    @Test
    fun `a piece of the other window in a picture is noticed`() {
        val clean = WindowColours.of(picture(decoyRows = 0))
        assertEquals(0, clean.decoy)
        assertTrue(clean.target > 80, "$clean")
        assertTrue(WindowColours.of(picture(decoyRows = 8)).decoy > 0)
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
            {"window":8,"layer":8,"order":"behind","bounds":[1,2,3,4],"listed":[],"middle":null,"counted_as":null,"why_not":"behind_target"}
            ],"not_on_screen":[{"bounds":null,"listed":{"role":"AXWindow","subrole":"AXDialog","modal":true,"is_target":false}}]}"""
        val expected = listOf(
            "window 7, layer 0, target, at 0,0,9,9, listed as AXWindow/AXUnknown, not modal; not counted: is_target",
            "window 8, layer 8, behind, at 1,2,3,4, not listed by Accessibility; not counted: behind_target",
            "not on the screen: listed as AXWindow/AXDialog, modal, at no place",
        )
        assertEquals(expected, helperJson.decodeFromString<WireExplained>(answer).asLines())
    }
}
