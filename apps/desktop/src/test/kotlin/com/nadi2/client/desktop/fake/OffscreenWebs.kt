package com.nadi2.client.desktop.fake

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.nadi2.client.ui.pages.HiddenWebs
import com.nadi2.client.ui.pages.PreviewWeb
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Image

/** The system's own WebKit with no window, through a small Swift program, so that a screenshot has what only a web view draws. */
internal class OffscreenWebs private constructor(private val program: File) : HiddenWebs {
    override suspend fun <T> open(html: String, width: Float, height: Float, density: Float, work: suspend (PreviewWeb) -> T): T? {
        val page = File.createTempFile("page", ".html").apply { writeText(html) }
        val process = ProcessBuilder(program.path, page.path, "$width", "$height").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            return work(Web(process, width))
        } finally {
            process.destroy()
            page.delete()
        }
    }

    private class Web(process: Process, private var width: Float) : PreviewWeb {
        private val commands = process.outputStream.bufferedWriter()
        private val answers = process.inputStream.bufferedReader()

        private suspend fun ask(command: String): String? = withContext(Dispatchers.IO) {
            commands.write(command + "\n")
            commands.flush()
            answers.readLine()
        }

        override suspend fun title(): String? = ask("title")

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

    companion object {
        /** Null where there is no Swift compiler, as on Linux. */
        val shared: OffscreenWebs? by lazy {
            val source = File.createTempFile("offscreen-web", ".swift").apply { writeText(OffscreenWebs::class.java.getResource("/offscreen-web.swift")!!.readText()) }
            val program = File(source.path.removeSuffix(".swift")).apply { deleteOnExit() }
            source.deleteOnExit()
            runCatching { ProcessBuilder("swiftc", "-O", source.path, "-o", program.path).inheritIO().start().waitFor() }.getOrNull().takeIf { it == 0 }?.let { OffscreenWebs(program) }
        }
    }
}
