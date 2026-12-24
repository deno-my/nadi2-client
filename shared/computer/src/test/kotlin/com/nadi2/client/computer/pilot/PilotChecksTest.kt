package com.nadi2.client.computer.pilot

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
}
