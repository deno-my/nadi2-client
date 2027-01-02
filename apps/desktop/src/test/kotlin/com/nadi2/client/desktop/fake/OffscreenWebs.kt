package com.nadi2.client.desktop.fake

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.nadi2.client.ui.pages.HiddenWebs
import com.nadi2.client.ui.pages.WebTalk
import com.nadi2.client.ui.pages.PreviewWeb
import java.io.File
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Image

/** The system's own WebKit with no window, through a small Swift program, so that a screenshot has what only a web view draws. */
internal class OffscreenWebs private constructor(private val program: File) : HiddenWebs {
    override suspend fun <T> open(html: String, width: Float, height: Float, density: Float, talk: WebTalk?, work: suspend (PreviewWeb) -> T): T? {
        val page = File.createTempFile("page", ".html").apply { writeText(html) }
        val process = ProcessBuilder(program.path, page.path, "$width", "$height").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            return work(Web(process, width, talk))
        } finally {
            process.destroy()
            page.delete()
        }
    }

    private class Web(process: Process, private var width: Float, talk: WebTalk?) : PreviewWeb {
        private val commands = process.outputStream.bufferedWriter()
        private val answers = process.inputStream.bufferedReader()

        private val toSay = ArrayDeque<String>()
        private val showing = talk?.showing { toSay += it.script }

        private suspend fun ask(command: String): String? = withContext(Dispatchers.IO) {
            commands.write(command + "\n")
            commands.flush()
            answers.readLine()
        }

        override suspend fun title(): String? {
            // It is asked again and again until the page rests, which is when the app and the page hear each other.
            if (showing != null) {
                while (toSay.isNotEmpty()) ask("run ${Base64.getEncoder().encodeToString("void (${toSay.removeFirst()})".encodeToByteArray())}")
                for (said in Json.parseToJsonElement(ask("heard")!!).jsonArray) showing.hear(said.jsonPrimitive.content)
            }
            return ask("title")
        }

        override fun resize(width: Float, height: Float) {
            this.width = width
            commands.write("resize $width $height\n")
            commands.flush()
            answers.readLine()
        }

        override suspend fun picture(scale: Float): ImageBitmap? {
            val file = File.createTempFile("picture", ".png")
            try {
                if (ask("picture ${width * scale} ${file.path}") != "ok") return null
                return Image.makeFromEncoded(file.readBytes()).toComposeImageBitmap()
            } finally {
                file.delete()
            }
        }
    }

    /** An open page in WebKit, which the app and the page speak through [bridge], and a mouse of its own. */
    inner class TalkingPage(html: String, private var width: Float, private var height: Float, bridge: WebTalk?) : AutoCloseable {
        private val file = File.createTempFile("page", ".html").apply { writeText(html) }
        private val process = ProcessBuilder(program.path, file.path, "$width", "$height").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        private val commands = process.outputStream.bufferedWriter()
        private val answers = process.inputStream.bufferedReader()
        private val showing = bridge?.showing { ask("run ${coded("void (${it.script})")}") }
        var picture: ImageBitmap? by mutableStateOf(null)
            private set

        init {
            ask("ready")
            showing?.loaded()
        }

        private fun coded(script: String) = Base64.getEncoder().encodeToString(script.encodeToByteArray())

        private fun ask(command: String): String {
            commands.write(command + "\n")
            commands.flush()
            return answers.readLine().orEmpty()
        }

        fun resize(width: Float, height: Float) {
            if (width == this.width && height == this.height) return
            this.width = width
            this.height = height
            ask("resize $width $height")
        }

        /** Tells the app what the page said since, and draws it as it is now. */
        fun turn(millis: Long = 150) {
            Thread.sleep(millis)
            for (said in Json.parseToJsonElement(ask("heard")).jsonArray) showing?.hear(said.jsonPrimitive.content)
            val drawn = File.createTempFile("picture", ".png")
            if (ask("picture ${width * SHARP} ${drawn.path}") == "ok") picture = Image.makeFromEncoded(drawn.readBytes()).toComposeImageBitmap()
            drawn.delete()
        }

        fun inside(script: String) = ask("inside ${coded(script)}")

        /** The box around the first words that are [text], as left, top, right and bottom. */
        private fun box(text: String): List<Float> = inside(
            """(() => { const all = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT); for (let n = all.nextNode(); n; n = all.nextNode()) { const at = n.data.indexOf(${JsonPrimitive(text)}); if (at < 0 || /SCRIPT|STYLE/.test(n.parentNode.nodeName)) continue;
                const range = new Range(); range.setStart(n, at); range.setEnd(n, at + ${text.length}); const r = range.getBoundingClientRect(); return [r.left, r.top, r.right, r.bottom].join(' '); } return ''; })()""",
        ).split(' ').map { it.toFloat() }

        fun press(text: String) = box(text).let { (left, top, right, bottom) -> press((left + right) / 2, (top + bottom) / 2) }

        fun press(x: Float, y: Float) {
            ask("click $x $y")
        }

        /** Drags the mouse over [text], and gives the middle of its top. */
        fun select(text: String): Pair<Float, Float> = box(text).let { (left, top, right, bottom) ->
            ask("drag ${left + 1} ${(top + bottom) / 2} ${right + 1} ${(top + bottom) / 2}")
            (left + right) / 2 to top
        }

        override fun close() {
            showing?.gone()
            process.destroy()
            file.delete()
        }
    }

    /** [html] as WebKit draws it, for `LocalPageWeb`. [opened] gets the page while it shows. */
    @Composable
    fun Page(html: String, modifier: Modifier, bridge: WebTalk?, opened: (TalkingPage?) -> Unit) = BoxWithConstraints(modifier) {
        val page = remember(html, bridge) { TalkingPage(html, maxWidth.value, maxHeight.value, bridge) }
        SideEffect { page.resize(maxWidth.value, maxHeight.value) }
        DisposableEffect(page) {
            opened(page)
            page.turn()
            onDispose {
                opened(null)
                page.close()
            }
        }
        page.picture?.let { Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
    }

    companion object {
        private const val SHARP = 2f

        /** Null where there is no Swift compiler, as on Linux. */
        val shared: OffscreenWebs? by lazy {
            val source = File.createTempFile("offscreen-web", ".swift").apply { writeText(OffscreenWebs::class.java.getResource("/offscreen-web.swift")!!.readText()) }
            val program = File(source.path.removeSuffix(".swift")).apply { deleteOnExit() }
            source.deleteOnExit()
            runCatching { ProcessBuilder("swiftc", "-O", source.path, "-o", program.path).inheritIO().start().waitFor() }.getOrNull().takeIf { it == 0 }?.let { OffscreenWebs(program) }
        }
    }
}
