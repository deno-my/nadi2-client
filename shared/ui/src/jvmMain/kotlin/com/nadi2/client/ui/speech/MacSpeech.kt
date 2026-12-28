package com.nadi2.client.ui.speech

import java.io.IOException
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull

/**
 * The Mac's speech recognition, through the helper program in `shared/computer/mac/speech`: one process each
 * time, which holds the microphone and ends with it. What was said is nowhere but in its answer.
 */
class MacSpeech internal constructor(private val command: List<String>, private val lastWords: Duration) : SystemSpeech {
    constructor(program: Path) : this(listOf(program.toString()), LAST_WORDS)

    override val settings = "x-apple.systempreferences:com.apple.preference.security?Privacy_SpeechRecognition"

    override suspend fun listen(language: String, stop: Deferred<Unit>, onLevel: (Float) -> Unit): HeardSpeech = withContext(Dispatchers.IO) {
        val process = try {
            ProcessBuilder(command + language).redirectError(ProcessBuilder.Redirect.DISCARD).apply { environment().keys.retainAll(PASSED_ON) }.start()
        } catch (_: IOException) {
            return@withContext HeardSpeech("", SpeechProblem.UNAVAILABLE)
        }
        val stopping = launch {
            withTimeoutOrNull(MAX_RECORDING_MS.milliseconds) { stop.await() }
            try {
                process.outputStream.apply {
                    write("stop\n".toByteArray())
                    flush()
                }
            } catch (_: IOException) {
                // It ended by itself, and has said why.
            }
            delay(lastWords)
            process.destroyForcibly()
        }
        try {
            async { read(process, onLevel) }.await()
        } finally {
            stopping.cancel()
            process.destroyForcibly()
        }
    }

    private fun read(process: Process, onLevel: (Float) -> Unit): HeardSpeech {
        var heard = HeardSpeech("")
        try {
            process.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    val said = Json.parseToJsonElement(line) as? JsonObject ?: break
                    fun text(name: String) = (said[name] as? JsonPrimitive)?.contentOrNull
                    when (text("type")) {
                        "level" -> onLevel((said["level"] as? JsonPrimitive)?.floatOrNull ?: 0f)
                        "words" -> heard = HeardSpeech(text("text").orEmpty())
                        "error" -> heard = heard.copy(problem = PROBLEMS[text("error")] ?: SpeechProblem.UNAVAILABLE)
                        "end" -> return heard
                    }
                }
            }
        } catch (_: IOException) {
            // Stopped by force: below.
        } catch (_: IllegalArgumentException) {
            // Not a line of the helper's: below.
        }
        // It ended without saying so.
        return heard.copy(problem = heard.problem ?: SpeechProblem.UNAVAILABLE)
    }

    private companion object {
        /** A little longer than the helper itself waits for them. */
        val LAST_WORDS = 6.seconds

        /** The helper gets these and nothing else of the app's environment, which can hold secrets. */
        val PASSED_ON = setOf("HOME", "USER", "LANG", "LC_ALL", "TMPDIR")

        val PROBLEMS = mapOf(
            "microphone_refused" to SpeechProblem.MICROPHONE_REFUSED,
            "no_microphone" to SpeechProblem.NO_MICROPHONE,
            "speech_refused" to SpeechProblem.SPEECH_REFUSED,
        )
    }
}
