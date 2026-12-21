package com.nadi2.client.desktop.screenshots

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import com.nadi2.client.ui.quotes.CiteDraft
import com.nadi2.client.ui.quotes.CiteSpikeScreen
import com.nadi2.client.ui.quotes.isChipChar
import com.nadi2.client.ui.theme.Nadi2FormFactor
import com.nadi2.client.ui.theme.Nadi2Theme
import java.io.File
import org.jetbrains.skia.EncodedImageFormat

/*
 * SPIKE: renders the inline quote chips screen offscreen and drives it like a person would:
 * pointer clicks on Cite, the chips and Send; text committed the way an input method commits it
 * (the field's InsertTextAtCursor action); Left, Backspace and Command-A as key events through the
 * same Compose key handling the Mac app uses. Run: ./gradlew :apps:desktop:renderCiteSpike
 */

private const val SCALE = 2f

private class Spike(val name: String, val width: Int, val height: Int, val form: Nadi2FormFactor) {
    val state = TextFieldState()
    val draft = CiteDraft()
    val scene = ImageComposeScene((width * SCALE).toInt(), (height * SCALE).toInt(), Density(SCALE)) {
        Nadi2Theme(darkTheme = false, formFactor = form) { CiteSpikeScreen(state, draft) }
    }
    val touch = form == Nadi2FormFactor.TOUCH

    fun settle(ms: Long = 250) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { scene.render(System.nanoTime()); Thread.sleep(16) }
    }

    fun nodes(): List<SemanticsNode> {
        fun SemanticsNode.all(): List<SemanticsNode> = listOf(this) + children.flatMap { it.all() }
        return scene.semanticsOwners.flatMap { it.rootSemanticsNode.all() }
    }

    fun texts(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    fun descs(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    fun click(at: Offset) {
        val type = if (touch) PointerType.Touch else PointerType.Mouse
        scene.sendPointerEvent(PointerEventType.Move, at, type = type); settle(30)
        scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), type = type); settle(30)
        scene.sendPointerEvent(PointerEventType.Release, at, type = type); settle(200)
    }

    fun clickNode(match: (SemanticsNode) -> Boolean, dx: Float? = null) {
        val n = nodes().last { SemanticsActions.OnClick in it.config && match(it) }
        val b = n.boundsInRoot
        click(if (dx == null) b.center else Offset(b.left + dx * SCALE, b.center.y))
    }

    fun cite(index: Int) {
        val buttons = nodes().filter { SemanticsActions.OnClick in it.config && "Cite" in texts(it) + it.children.flatMap(::texts) }
        click(buttons[index].boundsInRoot.center)
    }

    /** What an input method does when it commits text: insert at the caret. */
    fun commit(text: String) {
        val field = nodes().last { SemanticsActions.InsertTextAtCursor in it.config }
        field.config[SemanticsActions.InsertTextAtCursor].action?.invoke(AnnotatedString(text))
        settle(150)
    }

    @OptIn(androidx.compose.ui.InternalComposeUiApi::class)
    fun key(key: Key, meta: Boolean = false) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown, isMetaPressed = meta))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp, isMetaPressed = meta))
        settle(80)
    }

    fun shot(out: File, file: String) {
        settle(400)
        val image = scene.render(System.nanoTime())
        val f = File(out, file)
        f.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("  $file  ${image.width}x${image.height}  text=${state.text.toString().map { if (isChipChar(it)) '◆' else it }.joinToString("").take(90)}")
    }

    fun mockupDraft() {
        cite(0)
        commit("Can we make it 9? We land late the night before. ")
        cite(1)
        commit("Is there somewhere quieter nearby?")
    }

    fun chip(n: Int) = nodes().filter { descs(it).any { d -> d.startsWith("Cite:") } }[n]
}

fun main(args: Array<String>) {
    System.setProperty("java.awt.headless", "true")
    val out = File(args.firstOrNull() ?: "build/cite-spike").apply { mkdirs() }

    fun spike(name: String, form: Nadi2FormFactor = Nadi2FormFactor.DESKTOP, block: Spike.() -> Unit) {
        val s = if (form == Nadi2FormFactor.DESKTOP) Spike(name, 1280, 800, form) else Spike(name, 390, 844, form)
        try { s.settle(400); s.block() } finally { s.scene.close() }
    }

    // Two chips at the caret, each followed by its answer, as in mac-2-composer.
    spike("composer") {
        commit("Two quick questions. ")
        mockupDraft()
        shot(out, "mac-1-composer.png")
        // Clicking chip 1 opens its passage, as in mac-3-chip.
        clickNode({ it.id == chip(0).id }, dx = 40f)
        shot(out, "mac-2-popover.png")
        clickNode({ "Remove" in texts(it) + it.children.flatMap(::texts) })
        shot(out, "mac-3-removed-answer-stays.png")
        println("    serialise: ${draft.serialise(state.text)}")
    }

    // Left steps over a chip as one character; Backspace right after it takes the whole chip.
    spike("keys") {
        mockupDraft()
        val text = state.text.toString()
        val after = text.lastIndexOf(text.last(::isChipChar)) + 1
        repeat(text.length - after) { key(Key.DirectionLeft) }
        println("    caret ${state.selection} right after chip 2 at $after")
        shot(out, "mac-4-caret-after-chip.png")
        key(Key.Backspace)
        println("    after one Backspace: chips=${draft.chipCount(state.text)}")
        shot(out, "mac-5-backspace-removed-chip.png")
        key(Key.A, meta = true)
        shot(out, "mac-6-select-all.png")
        key(Key.Backspace)
        println("    after Command-A, Backspace: '${state.text}' chips=${draft.chipCount(state.text)}")
    }

    // Near the 500 limit the counter shows; typing past it is blocked.
    spike("limit") {
        cite(2)
        commit("Penang Hill sounds good, but ".plus("we would rather avoid the crowds at sunset. ".repeat(12)).take(480))
        println("    after the 480-char answer: ${draft.spans(state.text).single().answerLength}")
        shot(out, "mac-7-counter.png")
        commit("x".repeat(30))
        println("    after a 30-char paste at 480: ${draft.spans(state.text).single().answerLength}")
        commit("abcdefghijklmnopqrst")
        println("    after +20: ${draft.spans(state.text).single().answerLength}")
        shot(out, "mac-8-at-limit.png")
    }

    // Send shows what would go to the server.
    spike("send") {
        commit("Two quick questions. ")
        mockupDraft()
        clickNode({ "Send" in descs(it) || it.children.any { c -> "Send" in descs(c) } })
        shot(out, "mac-9-would-send.png")
    }

    // The phone layout, for comparison with what the iOS simulator shows.
    spike("phone", Nadi2FormFactor.TOUCH) {
        mockupDraft()
        shot(out, "offscreen-phone-1-composer.png")
        clickNode({ it.id == chip(0).id }, dx = 40f)
        shot(out, "offscreen-phone-2-popover.png")
    }
}
