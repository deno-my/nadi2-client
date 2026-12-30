package com.nadi2.client.ui.computers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.nadi2.client.data.computers.ScreenAddress
import com.nadi2.client.data.computers.ScreenPageState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A live screen to show, and what its page tells. */
@Immutable
class ScreenFrame(
    val address: ScreenAddress,
    /** Goes up when the page is to be loaded afresh. */
    val load: Int,
    /** The person uses the screen. Without it the page is only looked at. */
    val control: Boolean,
    /** Keys from a keyboard of the app's own, where the page is not to open one. */
    val keys: ScreenKeys? = null,
    /** How many times its place the screen is wide; two fingers then move it. Only where [screenWebMagnifies]. */
    val scale: Float = 1f,
    val onSay: (ScreenPageState) -> Unit = {},
    /** The person typed or pressed on it. */
    val onTouched: () -> Unit = {},
) {
    /** Takes a [message] of the page. */
    internal fun heard(message: String) {
        val word = runCatching { Json.parseToJsonElement(message) as? JsonObject }.getOrNull()?.get("nadi2Screen") as? JsonPrimitive ?: return
        when (val said = word.contentOrNull) {
            null -> Unit
            "input" -> onTouched()
            else -> ScreenPageState.of(said)?.let(onSay)
        }
    }
}

/** Whether [ScreenWeb] can show a live screen here. Elsewhere its picture is read now and then. */
expect val screenWebAvailable: Boolean

/** Whether [ScreenFrame.scale] has a meaning here. */
expect val screenWebMagnifies: Boolean

/**
 * A computer's live screen in the platform's own web view. The page gets nothing of the app's: no
 * session and no cookies, as its address alone lets it in. That address is never logged.
 */
@Composable
expect fun ScreenWeb(frame: ScreenFrame, modifier: Modifier)

/** What tests and pictures draw in place of [ScreenWeb]. */
val LocalScreenDrawing = staticCompositionLocalOf<(@Composable (ScreenFrame, Modifier) -> Unit)?> { null }

/** Before the page's own scripts: lets it tell the app how it is doing, and with [ownKeys] leaves the keyboard to the app. */
internal fun screenBootScript(ownKeys: Boolean): String =
    "window.ReactNativeWebView={postMessage:function(m){window.webkit.messageHandlers.$SCREEN_BRIDGE.postMessage(String(m))}};" + if (ownKeys) OWN_KEYS_SCRIPT else ""

internal const val OWN_KEYS_SCRIPT = "window.__nadi2NativeKeys=true;"

internal const val SCREEN_BRIDGE = "nadi2Screen"

/** How long Apple's view of a closed screen is kept: far longer than Screen Time was seen to take, which was at most a seventh of a second. */
internal const val SCREEN_HELD_MS = 10_000L

/** The keys a phone's keyboard has not, by the page's names. */
enum class ScreenKey(val wire: String) {
    ESCAPE("Escape"), TAB("Tab"), RETURN("Return"), BACKSPACE("Backspace"), LEFT("ArrowLeft"), RIGHT("ArrowRight"), UP("ArrowUp"), DOWN("ArrowDown")
}

/** Types on a live screen for the person. What is typed before the page can take it waits. */
class ScreenKeys {
    private val waiting = ArrayDeque<String>()
    private var run: ((script: String) -> Unit)? = null

    /** The next key goes together with Control. */
    fun press(key: ScreenKey, control: Boolean = false) = send("type" to JsonPrimitive("key"), "name" to JsonPrimitive(key.wire), control = control)

    /** Types what changed in a text field: [change] of it, the first of which goes with Control when [control] is on. */
    fun type(change: TypedChange, control: Boolean = false) {
        var held = control
        fun held() = held.also { held = false }
        if (change.removed > 0) {
            val withControl = held()
            if (withControl) press(ScreenKey.BACKSPACE, control = true)
            val rest = change.removed - if (withControl) 1 else 0
            if (rest > 0) send("type" to JsonPrimitive("backspace"), "count" to JsonPrimitive(rest))
        }
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) send("type" to JsonPrimitive("text"), "text" to JsonPrimitive(plain.toString()))
            plain.clear()
        }
        for (character in change.added.replace("\r\n", "\n").characters()) when {
            character == "\n" || character == "\r" -> {
                flush()
                press(ScreenKey.RETURN, held())
            }
            held -> {
                held()
                send("type" to JsonPrimitive("char"), "text" to JsonPrimitive(character), control = true)
            }
            else -> plain.append(character)
        }
        flush()
    }

    /** The page can run scripts: [runs] one, or null as it goes. */
    internal fun attach(runs: ((script: String) -> Unit)?) {
        run = runs
        if (runs == null) waiting.clear() else flushWaiting()
    }

    /** The page is connected, and what waited is typed. */
    internal fun flushWaiting() {
        val runs = run ?: return
        while (waiting.isNotEmpty()) runs(waiting.removeFirst())
    }

    private fun send(vararg fields: Pair<String, JsonElement>, control: Boolean = false) {
        val command = JsonObject(fields.toMap() + if (control) mapOf("control" to JsonPrimitive(true)) else emptyMap())
        // The page takes commands once its keyboard is there, so an early one is kept in the page.
        waiting += "(function(c){var w=window,k=w.nadi2ComputerKeyboard;if(k){k.run(c);return}" +
            "(w.__nadi2Keys=w.__nadi2Keys||[]).push(c);if(w.__nadi2KeysTimer)return;" +
            "w.__nadi2KeysTimer=setInterval(function(){var b=w.nadi2ComputerKeyboard;if(!b)return;clearInterval(w.__nadi2KeysTimer);w.__nadi2KeysTimer=0;" +
            "w.__nadi2Keys.splice(0).forEach(function(x){b.run(x)})},100)}).apply(null,${JsonArray(listOf(command)).forScript()})"
        flushWaiting()
    }
}

/** JSON that a script can hold: these two end a line in older scripts. */
private fun JsonElement.forScript(): String = toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

/** How a text field changed at its end: [removed] characters went, and then [added] came. */
data class TypedChange(val removed: Int, val added: String) {
    companion object {
        /** Keeps the start both have, as a keyboard can rewrite what it typed before. */
        fun of(before: String, after: String): TypedChange {
            val old = before.characters()
            val new = after.characters()
            var same = 0
            while (same < old.size && same < new.size && old[same] == new[same]) same++
            return TypedChange(old.size - same, new.drop(same).joinToString(""))
        }
    }
}

/** The text in whole characters: a pair of surrogates is one. */
private fun String.characters(): List<String> = buildList {
    var i = 0
    while (i < this@characters.length) {
        val pair = this@characters[i].isHighSurrogate() && i + 1 < this@characters.length && this@characters[i + 1].isLowSurrogate()
        add(this@characters.substring(i, i + if (pair) 2 else 1))
        i += if (pair) 2 else 1
    }
}
