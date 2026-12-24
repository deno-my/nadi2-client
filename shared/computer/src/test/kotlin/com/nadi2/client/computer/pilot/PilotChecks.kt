package com.nadi2.client.computer.pilot

import com.nadi2.client.computer.helper.WireExplained
import com.nadi2.client.computer.helper.WireListed
import java.awt.Color
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/** How much of a picture, in percent, is in the background colour of each test window (teal and orange). */
internal data class WindowColours(val target: Int, val decoy: Int) {
    companion object {
        fun of(jpeg: ByteArray): WindowColours {
            val image = ImageIO.read(ByteArrayInputStream(jpeg))
            var target = 0
            var decoy = 0
            var all = 0
            for (y in 0 until image.height step 4) {
                for (x in 0 until image.width step 4) {
                    val colour = Color(image.getRGB(x, y))
                    val (hue, saturation) = Color.RGBtoHSB(colour.red, colour.green, colour.blue, null)
                    all++
                    if (saturation < 0.4f) continue
                    // By hue, since a screen's colours are not exactly those that were asked for.
                    if (hue in 0.45f..0.60f) target++
                    if (hue in 0.04f..0.14f) decoy++
                }
            }
            // Rounded up, so that a little of the other window is not called none.
            return WindowColours(100 * target / all, (100 * decoy + all - 1) / all)
        }
    }
}

/** What a process has open, as `lsof` sees it from outside. */
internal data class OpenFiles(val count: Int, val ports: List<String>, val sockets: Int) {
    companion object {
        fun of(pid: Long): OpenFiles {
            val lsof = ProcessBuilder("/usr/sbin/lsof", "-nP", "-p", "$pid").redirectError(ProcessBuilder.Redirect.DISCARD).start()
            val lines = lsof.inputStream.bufferedReader().readLines()
            lsof.waitFor()
            return parse(lines, pid)
        }

        fun parse(lines: List<String>, pid: Long): OpenFiles {
            // COMMAND PID USER FD TYPE …
            val rows = lines.map { it.trim().split(Regex("\\s+")) }.filter { it.size > 4 && it[1] == "$pid" }
            check(rows.isNotEmpty()) { "lsof says nothing about the helper" }
            val ports = rows.filter { it[4] in setOf("IPv4", "IPv6") }.map { it.drop(7).joinToString(" ") }
            return OpenFiles(rows.size, ports, sockets = rows.count { it[4] == "unix" })
        }
    }
}

/** One line for each window of the test app: what the helper saw, and why it was counted as the target's or not. */
internal fun WireExplained.asLines(): List<String> = onScreen.map {
    val listed = if (it.listed.isEmpty()) "not listed by Accessibility" else it.listed.joinToString(" or ") { l -> l.asText() }
    val middle = it.middle?.let { m -> ", its middle: $m" }.orEmpty()
    val judged = it.countedAs?.let { kind -> "counted as $kind" } ?: "not counted: ${it.whyNot}"
    "window ${it.window}, layer ${it.layer}, ${it.order}, at ${it.bounds.joinToString(",")}, $listed$middle; $judged"
} + notOnScreen.map { "not on the screen: ${it.listed.asText()}, at ${it.bounds?.joinToString(",") ?: "no place"}" }

private fun WireListed.asText() = "listed as ${role.ifEmpty { "no role" }}/${subrole.ifEmpty { "no subrole" }}${if (modal) ", modal" else ", not modal"}"
