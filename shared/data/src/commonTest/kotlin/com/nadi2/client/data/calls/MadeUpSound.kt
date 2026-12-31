package com.nadi2.client.data.calls

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Sound for the tests, made of numbers alone: no microphone and no recording of anybody. Loudness is in decibels, 0 being the loudest. */
class MadeUpSound(seed: Int = 1) {
    private val random = Random(seed)

    private fun samples(seconds: Double) = (seconds * LiveLine.SAMPLE_RATE).toInt()

    /** [sound] as loud as [decibels] where it is not silent. */
    private fun FloatArray.at(decibels: Double): FloatArray {
        val heard = filter { it != 0f }
        if (heard.isEmpty()) return this
        val factor = (10.0.pow(decibels / 20) / sqrt(heard.sumOf { it.toDouble() * it } / heard.size)).toFloat()
        return FloatArray(size) { this[it] * factor }
    }

    fun silence(seconds: Double) = FloatArray(samples(seconds))

    /** Words: syllables of a voice of [pitch] waves a second, with an s or a short gap between them. */
    fun words(seconds: Double, decibels: Double = -25.0, pitch: Double = 120.0): FloatArray {
        val out = FloatArray(samples(seconds))
        var at = 0
        var wave = 0.0
        while (at < out.size) {
            val vowel = samples(random.nextDouble(0.11, 0.2))
            val formant = random.nextDouble(400.0, 900.0)
            val loud = random.nextDouble(0.5, 1.0)
            for (i in 0 until vowel) {
                if (at + i >= out.size) break
                wave += pitch * (1 + 0.1 * sin(2 * PI * 3 * (at + i) / LiveLine.SAMPLE_RATE)) / LiveLine.SAMPLE_RATE
                val shape = sin(PI * i / vowel).pow(0.5) * loud
                out[at + i] = (shape * (1..20).sumOf { n -> sin(2 * PI * n * wave) / (1 + ((n * pitch - formant) / 300).pow(2)) }).toFloat()
            }
            at += vowel
            val between = samples(random.nextDouble(0.04, 0.09))
            if (random.nextBoolean()) for (i in at until minOf(at + between, out.size)) out[i] = random.nextDouble(-0.3, 0.3).toFloat()
            at += between
        }
        return out.at(decibels)
    }

    /** Words without a voice. */
    fun whisper(seconds: Double, decibels: Double): FloatArray {
        val length = samples(0.22)
        return hiss(seconds, 0.0).let { noise -> FloatArray(noise.size) { i -> if (i % length < length * 0.7) noise[i] * sin(PI * (i % length) / (length * 0.7)).toFloat() else 0f } }.at(decibels)
    }

    fun hiss(seconds: Double, decibels: Double) = FloatArray(samples(seconds)) { random.nextDouble(-1.0, 1.0).toFloat() }.at(decibels)

    /** A fan or a road: mostly low, and steady. */
    fun fan(seconds: Double, decibels: Double): FloatArray {
        var low = 0.0
        return FloatArray(samples(seconds)) {
            low = 0.97 * low + random.nextDouble(-1.0, 1.0)
            low.toFloat()
        }.at(decibels)
    }

    /** Many people at other tables. */
    fun crowd(seconds: Double, decibels: Double) = (0 until 6).map { words(seconds, pitch = 100.0 + 25 * it) }.reduce { all, one -> all with one }.at(decibels)

    fun click(decibels: Double) = FloatArray(samples(0.02)) { (random.nextDouble(-1.0, 1.0) * exp(-it / 60.0)).toFloat() }.at(decibels)

    fun cough(decibels: Double) = FloatArray(samples(0.3)) { (random.nextDouble(-1.0, 1.0) * exp(-it / 2_500.0)).toFloat() }.at(decibels)
}

infix fun FloatArray.with(other: FloatArray) = FloatArray(maxOf(size, other.size)) { getOrElse(it) { 0f } + other.getOrElse(it) { 0f } }

/** As the microphone gives it. */
fun FloatArray.pcm(): ByteArray {
    val out = ByteArray(size * 2)
    for ((i, one) in withIndex()) {
        val sample = (one.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt()
        out[i * 2] = sample.toByte()
        out[i * 2 + 1] = (sample shr 8).toByte()
    }
    return out
}
