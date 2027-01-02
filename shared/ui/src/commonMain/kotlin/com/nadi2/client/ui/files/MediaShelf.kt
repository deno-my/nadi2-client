package com.nadi2.client.ui.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Gives [image]'s pixels back now, where the platform can, rather than when garbage is next
 * collected. Nothing may read or draw it afterwards. A frame that was recorded with it keeps the
 * pixels for itself until it is off the screen.
 */
internal expect fun freePixels(image: ImageBitmap)

/** Lets go of the picture [canvas] draws on. Nothing may be drawn on it afterwards. */
internal expect fun freeCanvas(canvas: Canvas)

/** [bytes] as a picture, as `decodeToImageBitmap` reads it, with nothing of the reading left in memory. Throws when it is none. */
internal expect fun decodedPicture(bytes: ByteArray): ImageBitmap

/** Runs [work] while no other thread runs its own, where there are several. It may be called within itself. */
internal expect fun <T> oneAtATime(work: () -> T): T

/** What the pixels take in memory. */
internal val ImageBitmap.pixelBytes: Long get() = width.toLong() * height * 4

/** A decoded picture that someone looks at. It is not freed before each who holds it has called [letGo]. */
class Held<V : Any> private constructor(private val shared: Shared<V>) {
    private class Shared<V : Any>(val value: V, val onUnused: (V) -> Unit) {
        var holders = 0
    }

    constructor(value: V, onUnused: (V) -> Unit = {}) : this(Shared(value, onUnused))

    private var gone = false

    init {
        oneAtATime { shared.holders++ }
    }

    val value: V get() = shared.value

    /** The same picture, held once more for someone else. */
    fun again(): Held<V> = Held(shared)

    /** Says this holder is done with it. Only the first call counts. */
    fun letGo() = oneAtATime {
        if (!gone) {
            gone = true
            if (--shared.holders == 0) shared.onUnused(shared.value)
        }
    }
}

/**
 * Decoded media by key, in memory only while it is looked at. Once the last holder of an entry lets
 * go, it may stay within [spareBytes], for a picture scrolled just out of sight, as long as another
 * is still shown. When nothing is shown any more, all of it is freed: it is read from disk again.
 *
 * With [stays], for what is slow to make again, entries stay within [spareBytes] though nothing is shown.
 */
internal class MediaShelf<K : Any, V : Any>(
    private val spareBytes: Long,
    private val stays: Boolean = false,
    private val mostSpare: Int = Int.MAX_VALUE,
    private val bytesOf: (V) -> Long,
    private val free: (V) -> Unit,
) {
    private class Entry<V : Any>(val value: V, val bytes: Long) {
        var held: Held<V>? = null
    }

    private val entries = LinkedHashMap<K, Entry<V>>()

    /** How many are in memory, and what they take. */
    val size: Int get() = entries.size
    val bytes: Long get() = oneAtATime { entries.values.sumOf { it.bytes } }

    /** The entry for [key], held for the caller; null when it is not in memory. */
    fun hold(key: K): Held<V>? = oneAtATime {
        entries.remove(key)?.let { entry ->
            // Last again, as the first goes first.
            entries[key] = entry
            entry.held?.again() ?: Held(entry.value) { unused(key, entry) }.also { entry.held = it }
        }
    }

    /** Keeps [value] under [key], held for the caller. When one came first, [value] is freed and that one is held. */
    fun put(key: K, value: V): Held<V> = oneAtATime {
        val first = hold(key)
        if (first != null) {
            if (first.value !== value) free(value)
            first
        } else {
            entries[key] = Entry(value, bytesOf(value))
            hold(key)!!.also { trim() }
        }
    }

    /** Forgets everything. What is still shown is freed when it is let go. */
    fun clear() = oneAtATime {
        val all = entries.values.toList()
        entries.clear()
        for (entry in all) if (entry.held == null) free(entry.value)
    }

    private fun unused(key: K, entry: Entry<V>) {
        entry.held = null
        if (entries[key] === entry) trim() else free(entry.value)
    }

    private fun trim() {
        val spare = entries.entries.filter { it.value.held == null }
        val allowed = if (stays || spare.size < entries.size) spareBytes else 0
        var left = spare.sumOf { it.value.bytes }
        var count = spare.size
        for ((key, entry) in spare.map { it.key to it.value }) {
            if (left <= allowed && count <= mostSpare) return
            entries.remove(key)
            left -= entry.bytes
            count--
            free(entry.value)
        }
    }
}

/** Media a composable shows: [value] once it is there. It is let go when the composable leaves. */
@Stable
internal class ShownMedia<V : Any>(first: Held<V>?) : RememberObserver {
    private var held: Held<V>? = first
    private var left = false

    var value: V? by mutableStateOf(first?.value)
        private set

    /** It could not be read. */
    var failed: Boolean by mutableStateOf(false)
        private set

    /** Another hold on what is shown, for work that may outlive the composable; null while there is nothing. */
    fun again(): Held<V>? = oneAtATime { held?.again() }

    /** Shows what [read] gives. What showed before stays when that is nothing, and until the new one is drawn. */
    suspend fun load(read: suspend () -> Held<V>?) {
        val next = read()
        if (next == null) {
            failed = value == null
            return
        }
        var before: Held<V>? = null
        oneAtATime {
            if (left) next.letGo() else {
                before = held
                held = next
                value = next.value
                failed = false
            }
        }
        val old = before ?: return
        try {
            repeat(2) { withFrameNanos { } }
        } finally {
            old.letGo()
        }
    }

    override fun onRemembered() = Unit

    override fun onForgotten() = oneAtATime {
        left = true
        held?.letGo()
        held = null
    }

    override fun onAbandoned() = onForgotten()
}

/**
 * Shows the media [keys] name: what [cached] has at once, else what [load] reads; a null [load] reads
 * nothing. Other [keys], such as another attempt, start again.
 */
@Composable
internal fun <V : Any> rememberMedia(vararg keys: Any?, cached: () -> Held<V>?, load: (suspend () -> Held<V>?)?): ShownMedia<V> {
    val shown = remember(*keys) { ShownMedia(cached()) }
    LaunchedEffect(shown) { if (load != null && shown.value == null) shown.load(load) }
    return shown
}
