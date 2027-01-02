package com.nadi2.client.ui.pages

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.io.File
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Image

/** [html] in the system's own WebKit in a window that is never shown, which the app speaks with through [talk]. */
internal open class OffscreenWeb(program: File, html: String, talk: WebTalk?, private var width: Float, height: Float) : AutoCloseable {
    private val file = File.createTempFile("page", ".html").apply { writeText(html) }
    private val process = ProcessBuilder(program.path, file.path, "$width", "$height").redirectError(ProcessBuilder.Redirect.DISCARD).start()
    private val commands = process.outputStream.bufferedWriter()
    private val answers = process.inputStream.bufferedReader()
    private val showing = talk?.showing { run(it.script) }

    init {
        check(ask("ready") == "ok")
        showing?.loaded()
    }

    /** One at a time, as the app can answer a page from any thread here. */
    @Synchronized
    fun ask(command: String): String {
        commands.write(command + "\n")
        commands.flush()
        return answers.readLine().orEmpty()
    }

    private fun coded(script: String) = Base64.getEncoder().encodeToString(script.encodeToByteArray())

    fun run(script: String) = ask("run ${coded("void ($script)")}")

    fun inside(script: String) = ask("inside ${coded(script)}")

    /** Tells the app what the page said since. */
    fun hear() {
        for (said in Json.parseToJsonElement(ask("heard")).jsonArray) showing?.hear(said.jsonPrimitive.content)
    }

    fun resize(width: Float, height: Float) {
        this.width = width
        ask("resize $width $height")
    }

    /** What it shows, [scale] times its size, at two pixels a point. */
    fun picture(scale: Float = 1f): ImageBitmap? {
        val drawn = File.createTempFile("picture", ".png")
        try {
            if (ask("picture ${width * scale} ${drawn.path}") != "ok") return null
            return Image.makeFromEncoded(drawn.readBytes()).toComposeImageBitmap()
        } finally {
            drawn.delete()
        }
    }

    override fun close() {
        showing?.gone()
        process.destroy()
        file.delete()
    }
}
