package com.nadi2.client.computer.apps

import java.io.IOException
import java.io.InputStream
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** What came of one command to one of the Mac's apps. A code never holds anything of the person's. */
internal sealed interface AppReply {
    class Ok(val value: JsonElement) : AppReply

    class Failed(val code: String) : AppReply
}

/** Reaches one of the Mac's apps. Cancelling ends the command. */
internal fun interface AppHelper {
    suspend fun run(app: String, command: String, input: JsonObject): AppReply
}

/**
 * The helper programs in `shared/computer/mac/apps`, one process for each command, and for Notes and Mail,
 * which only a script reaches, macOS's own `osascript`. The input goes over stdin, so it never shows in the
 * list of what runs. What goes wrong is only ever a code, and nothing is written to a log.
 */
internal class MacAppHelper(private val program: Path, private val limit: Duration = LIMIT) : AppHelper {
    override suspend fun run(app: String, command: String, input: JsonObject): AppReply {
        val line = SCRIPTS[app]?.let { listOf("/usr/bin/osascript", "-l", "JavaScript", "-e", it.value, command) } ?: listOf(program.toString(), app, command)
        return ask(line, input.toString(), limit)
    }

    companion object {
        /** Long enough for macOS's own question the first time, which waits for the person. */
        private val LIMIT = 90.seconds

        private const val MOST_BYTES = 4 * 1024 * 1024

        /** The helper gets these and nothing else of the app's environment, which can hold secrets. */
        private val PASSED_ON = setOf("HOME", "USER", "LANG", "LC_ALL", "TMPDIR")

        private val SCRIPTS = listOf("notes", "mail").associateWith { name -> lazy { script(name) } }

        internal fun script(name: String): String = listOf("script.js", "$name.js").joinToString("\n") { file ->
            checkNotNull(MacAppHelper::class.java.getResourceAsStream(file)) { "$file is missing" }.use { it.readBytes().decodeToString() }
        }

        internal suspend fun ask(command: List<String>, input: String, limit: Duration, more: Map<String, String> = emptyMap()): AppReply = withContext(Dispatchers.IO) {
            val process = try {
                ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).apply {
                    environment().keys.retainAll(PASSED_ON)
                    environment().putAll(more)
                }.start()
            } catch (_: IOException) {
                return@withContext FAILED
            }
            try {
                val answer = async {
                    try {
                        process.outputStream.use { it.write(input.toByteArray()) }
                    } catch (_: IOException) {
                        // It ended without reading, and its answer says why.
                    }
                    read(process.inputStream)
                }
                withTimeoutOrNull(limit) { answer.await() } ?: FAILED
            } finally {
                process.destroyForcibly()
            }
        }

        private val FAILED = AppReply.Failed("failed")

        private fun read(output: InputStream): AppReply = try {
            val bytes = output.readNBytes(MOST_BYTES + 1)
            val answer = if (bytes.size > MOST_BYTES) null else Json.parseToJsonElement(bytes.decodeToString()) as? JsonObject
            val error = (answer?.get("error") as? JsonPrimitive)?.contentOrNull
            answer?.get("ok")?.let { AppReply.Ok(it) } ?: error?.let { AppReply.Failed(it) } ?: FAILED
        } catch (_: IOException) {
            FAILED
        } catch (_: IllegalArgumentException) {
            FAILED
        }
    }
}
