package com.nadi2.client.computer.pilot

import com.nadi2.client.computer.helper.WireExplained
import com.nadi2.client.computer.helper.WireListed
import java.awt.Color
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.abs

/** Pixels of a picture that have something in common: how many, and where. */
internal class Spots {
    var count = 0
        private set
    private var left = Int.MAX_VALUE
    private var top = Int.MAX_VALUE
    private var right = -1
    private var bottom = -1

    fun add(x: Int, y: Int) {
        count++
        left = minOf(left, x)
        top = minOf(top, y)
        right = maxOf(right, x)
        bottom = maxOf(bottom, y)
    }

    override fun toString() = if (count == 0) "0 pixels" else "$count pixels, all from $left,$top to $right,$bottom"
}

/**
 * Two pictures of the target, one from before another window was put over it and one from under that window.
 * The other window is covered with magenta and green squares, which nothing in the target has. The target's
 * [controls], in pixels, may look different once another app is in front, and nothing else of it may.
 */
internal class LeakCheck(before: BufferedImage, under: BufferedImage, controls: List<Rectangle>) {
    val size = "${under.width}x${under.height}"
    private val sameSize = before.width == under.width && before.height == under.height
    val pixels = under.width * under.height
    val targetBefore = Spots()
    val targetUnder = Spots()
    val otherBefore = Spots()
    val otherUnder = Spots()

    /** In the other window's colours, where the first picture was not. */
    val otherNew = Spots()
    val changed = Spots()
    val changedOutside = Spots()

    init {
        if (sameSize) {
            for (y in 0 until under.height) {
                for (x in 0 until under.width) {
                    val was = Color(before.getRGB(x, y))
                    val now = Color(under.getRGB(x, y))
                    if (was.isTarget()) targetBefore.add(x, y)
                    if (now.isTarget()) targetUnder.add(x, y)
                    if (was.isOther()) otherBefore.add(x, y)
                    if (now.isOther()) otherUnder.add(x, y)
                    if (now.isOther() && !was.isOther()) otherNew.add(x, y)
                    if (was.farFrom(now)) {
                        changed.add(x, y)
                        if (controls.none { it.contains(x, y) }) changedOutside.add(x, y)
                    }
                }
            }
        }
    }

    val onlyTarget = sameSize &&
        targetBefore.count > pixels / 2 &&
        targetUnder.count > pixels / 2 &&
        otherNew.count == 0 &&
        changedOutside.count == 0

    fun asLines() = if (!sameSize) {
        listOf("The two pictures are not of the same size")
    } else {
        listOf(
            "Pictures of the target, $size, $pixels pixels each, before the other window opened and under it",
            "In the target's colour: before ${targetBefore.count} pixels, under ${targetUnder.count} pixels",
            "In the other window's colours: before $otherBefore; under $otherUnder; new $otherNew",
            "Changed: $changed; outside the target's controls: $changedOutside",
        )
    }

    companion object {
        fun image(jpeg: ByteArray): BufferedImage = ImageIO.read(ByteArrayInputStream(jpeg))

        // By hue, since a screen's colours are not exactly those that were asked for.
        private fun Color.isTarget() = hasHue(0.45f..0.60f)
        private fun Color.isOther() = hasHue(0.78f..0.90f) || hasHue(0.25f..0.42f)

        private fun Color.hasHue(range: ClosedFloatingPointRange<Float>): Boolean {
            val (hue, saturation, brightness) = Color.RGBtoHSB(red, green, blue, null)
            // Grey and nearly black have a hue too, by chance.
            return saturation >= 0.4f && brightness >= 0.3f && hue in range
        }

        /** More than packing the same picture as a JPEG makes of it. */
        private fun Color.farFrom(other: Color) =
            maxOf(abs(red - other.red), abs(green - other.green), abs(blue - other.blue)) > 40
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
    val margin = it.frame?.takeIf { frame -> frame != it.bounds }?.let { frame -> " (without its margin at ${frame.joinToString(",")})" }.orEmpty()
    "window ${it.window}, layer ${it.layer}, ${it.order}, at ${it.bounds.joinToString(",")}$margin, $listed$middle; $judged"
} + notOnScreen.map { "not on the screen: ${it.listed.asText()}, at ${it.bounds?.joinToString(",") ?: "no place"}" }

private fun WireListed.asText() = "listed as ${role.ifEmpty { "no role" }}/${subrole.ifEmpty { "no subrole" }}${if (modal) ", modal" else ", not modal"}"
