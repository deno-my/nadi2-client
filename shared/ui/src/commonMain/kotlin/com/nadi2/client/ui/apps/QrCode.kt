package com.nadi2.client.ui.apps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** [text] as a QR code, black on white in both themes so that every camera reads it. Nothing when it is too long for one. */
@Composable
internal fun QrCode(text: String, label: String, size: Dp, modifier: Modifier = Modifier) {
    val code = remember(text) { qrCode(text) } ?: return
    Canvas(
        modifier.semantics {
            contentDescription = label
            role = Role.Image
        }.background(Color.White).padding(6.dp).size(size - 12.dp),
    ) {
        val side = this.size.minDimension / code.size
        code.forEachIndexed { y, row ->
            // A run of squares is one rectangle, so no line shows between them.
            var from = 0
            while (from < row.size) {
                var to = from
                while (to < row.size && row[to]) to++
                if (to > from) drawRect(Color.Black, Offset(from * side, y * side), Size((to - from) * side, side + 0.5f))
                from = to + 1
            }
        }
    }
}

/** The largest version made here, with room for 213 bytes: more than a link needs. */
private const val MAX_VERSION = 10

/** Of each version from 1, with the medium error correction: check bytes in a block, and blocks. */
private val CHECK_BYTES = intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26)
private val BLOCKS = intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5)

/**
 * The squares of a QR code (ISO/IEC 18004) of [text], row by row, true where they are black:
 * bytes, medium error correction, versions 1 to 10. Null when [text] does not fit.
 */
internal fun qrCode(text: String): Array<BooleanArray>? {
    val bytes = text.encodeToByteArray()
    val version = (1..MAX_VERSION).firstOrNull { 4 + lengthBits(it) + bytes.size * 8 <= dataBytes(it) * 8 } ?: return null
    return QrDrawing(version).draw(withChecks(version, data(version, bytes)))
}

private fun lengthBits(version: Int) = if (version < 10) 8 else 16

/** The places for bits: every square but the patterns, the timing and the format. */
private fun allBytes(version: Int): Int {
    var bits = (16 * version + 128) * version + 64
    if (version >= 2) {
        val marks = version / 7 + 2
        bits -= (25 * marks - 10) * marks - 55
        if (version >= 7) bits -= 36
    }
    return bits / 8
}

private fun dataBytes(version: Int) = allBytes(version) - CHECK_BYTES[version - 1] * BLOCKS[version - 1]

private fun data(version: Int, bytes: ByteArray): IntArray {
    val bits = ArrayList<Boolean>()
    fun add(value: Int, count: Int) = (count - 1 downTo 0).forEach { bits += value shr it and 1 == 1 }
    add(0b0100, 4)
    add(bytes.size, lengthBits(version))
    bytes.forEach { add(it.toInt() and 0xFF, 8) }
    val room = dataBytes(version) * 8
    add(0, minOf(4, room - bits.size))
    add(0, (8 - bits.size % 8) % 8)
    var pad = 0xEC
    while (bits.size < room) {
        add(pad, 8)
        pad = pad xor 0xEC xor 0x11
    }
    return IntArray(room / 8) { at -> (0 until 8).fold(0) { byte, bit -> byte shl 1 or if (bits[at * 8 + bit]) 1 else 0 } }
}

/** Splits [data] into blocks, adds each one's check bytes, and takes a byte of each in turn. */
private fun withChecks(version: Int, data: IntArray): IntArray {
    val blocks = BLOCKS[version - 1]
    val checks = CHECK_BYTES[version - 1]
    val short = data.size / blocks
    val longer = data.size % blocks
    val divisor = divisor(checks)
    var from = 0
    val parts = List(blocks) { at ->
        val size = short + if (at >= blocks - longer) 1 else 0
        data.copyOfRange(from, from + size).also { from += size }
    }
    val sums = parts.map { remainder(it, divisor) }
    val out = ArrayList<Int>()
    for (at in 0..short) parts.forEach { if (at < it.size) out += it[at] }
    for (at in 0 until checks) sums.forEach { out += it[at] }
    return out.toIntArray()
}

private fun times(x: Int, y: Int): Int {
    var z = 0
    for (bit in 7 downTo 0) {
        z = z shl 1 xor (z ushr 7) * 0x11D
        z = z xor (y ushr bit and 1) * x
    }
    return z
}

private fun divisor(degree: Int): IntArray {
    val out = IntArray(degree).also { it[degree - 1] = 1 }
    var root = 1
    repeat(degree) {
        for (at in out.indices) {
            out[at] = times(out[at], root)
            if (at + 1 < out.size) out[at] = out[at] xor out[at + 1]
        }
        root = times(root, 2)
    }
    return out
}

private fun remainder(data: IntArray, divisor: IntArray): IntArray {
    val out = IntArray(divisor.size)
    data.forEach { byte ->
        val factor = byte xor out[0]
        out.copyInto(out, 0, 1)
        out[out.lastIndex] = 0
        divisor.forEachIndexed { at, value -> out[at] = out[at] xor times(value, factor) }
    }
    return out
}

private class QrDrawing(private val version: Int) {
    private val size = version * 4 + 17
    private val black = Array(size) { BooleanArray(size) }
    private val fixed = Array(size) { BooleanArray(size) }

    private fun set(x: Int, y: Int, on: Boolean) {
        black[y][x] = on
        fixed[y][x] = true
    }

    fun draw(bytes: IntArray): Array<BooleanArray> {
        patterns()
        place(bytes)
        // The mask that leaves the fewest patterns a reader could mistake.
        val best = (0 until 8).minBy { mask ->
            mask(mask)
            format(mask)
            penalty().also { mask(mask) }
        }
        mask(best)
        format(best)
        return black
    }

    private fun patterns() {
        for (at in 0 until size) {
            set(6, at, at % 2 == 0)
            set(at, 6, at % 2 == 0)
        }
        listOf(3 to 3, size - 4 to 3, 3 to size - 4).forEach { (cx, cy) ->
            for (dy in -4..4) for (dx in -4..4) {
                val far = maxOf(abs(dx), abs(dy))
                if (cx + dx in 0 until size && cy + dy in 0 until size) set(cx + dx, cy + dy, far != 2 && far != 4)
            }
        }
        val marks = marks()
        marks.forEachIndexed { i, x ->
            marks.forEachIndexed { j, y ->
                val atCorner = i == 0 && j == 0 || i == 0 && j == marks.lastIndex || i == marks.lastIndex && j == 0
                if (!atCorner) for (dy in -2..2) for (dx in -2..2) set(x + dx, y + dy, maxOf(abs(dx), abs(dy)) != 1)
            }
        }
        format(0)
        if (version >= 7) {
            var rest = version
            repeat(12) { rest = rest shl 1 xor (rest ushr 11) * 0x1F25 }
            val bits = version shl 12 or rest
            for (at in 0 until 18) {
                val on = bits ushr at and 1 == 1
                set(size - 11 + at % 3, at / 3, on)
                set(at / 3, size - 11 + at % 3, on)
            }
        }
    }

    private fun marks(): List<Int> {
        if (version == 1) return emptyList()
        val count = version / 7 + 2
        val step = (version * 4 + count * 2 + 1) / (count * 2 - 2) * 2
        return listOf(6) + List(count - 1) { size - 7 - it * step }.reversed()
    }

    private fun format(mask: Int) {
        // Medium error correction is 00.
        var rest = mask
        repeat(10) { rest = rest shl 1 xor (rest ushr 9) * 0x537 }
        val bits = (mask shl 10 or rest) xor 0x5412
        fun bit(at: Int) = bits ushr at and 1 == 1
        for (at in 0..5) set(8, at, bit(at))
        set(8, 7, bit(6))
        set(8, 8, bit(7))
        set(7, 8, bit(8))
        for (at in 9 until 15) set(14 - at, 8, bit(at))
        for (at in 0 until 8) set(size - 1 - at, 8, bit(at))
        for (at in 8 until 15) set(8, size - 15 + at, bit(at))
        set(8, size - 8, true)
    }

    private fun place(bytes: IntArray) {
        var at = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (step in 0 until size) for (column in 0..1) {
                val x = right - column
                val up = right + 1 and 2 == 0
                val y = if (up) size - 1 - step else step
                if (!fixed[y][x] && at < bytes.size * 8) {
                    black[y][x] = bytes[at ushr 3] ushr (7 - (at and 7)) and 1 == 1
                    at++
                }
            }
            right -= 2
        }
    }

    private fun mask(mask: Int) {
        for (y in 0 until size) for (x in 0 until size) {
            val flips = when (mask) {
                0 -> (x + y) % 2
                1 -> y % 2
                2 -> x % 3
                3 -> (x + y) % 3
                4 -> (x / 3 + y / 2) % 2
                5 -> x * y % 2 + x * y % 3
                6 -> (x * y % 2 + x * y % 3) % 2
                else -> ((x + y) % 2 + x * y % 3) % 2
            } == 0
            if (flips && !fixed[y][x]) black[y][x] = !black[y][x]
        }
    }

    private fun penalty(): Int {
        var total = 0
        val lines = List(size) { y -> List(size) { x -> black[y][x] } } + List(size) { x -> List(size) { y -> black[y][x] } }
        lines.forEach { line ->
            var run = 1
            for (at in 1..size) {
                if (at < size && line[at] == line[at - 1]) {
                    run++
                } else {
                    if (run >= 5) total += run - 2
                    run = 1
                }
            }
            for (at in 0..size - FINDER.size) if (FINDER.indices.all { line[at + it] == FINDER[it] } || FINDER.indices.all { line[at + it] == FINDER[FINDER.lastIndex - it] }) total += 40
        }
        for (y in 0 until size - 1) for (x in 0 until size - 1) {
            if (black[y][x] == black[y][x + 1] && black[y][x] == black[y + 1][x] && black[y][x] == black[y + 1][x + 1]) total += 3
        }
        val dark = black.sumOf { row -> row.count { it } }
        return total + abs(dark * 20 - size * size * 10) / (size * size) * 10
    }

    private companion object {
        /** What looks like a corner: 1:1:3:1:1 with white beside it. */
        val FINDER = listOf(true, false, true, true, true, false, true, false, false, false, false)
    }
}
