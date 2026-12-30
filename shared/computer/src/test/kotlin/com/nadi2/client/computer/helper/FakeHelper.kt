package com.nadi2.client.computer.helper

import java.nio.file.Path
import kotlin.io.path.appendText
import kotlin.io.path.readText
import kotlin.system.exitProcess
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A stand-in for the helper, as a process of its own. The first argument says how it misbehaves, the second
 * where it notes its requests.
 */
internal object FakeHelperMain {
    /** Whose request is being answered. */
    private var session = 0L

    /** These stop nothing that they do. */
    private val DEAF = setOf("deaf", "blind")

    @JvmStatic
    fun main(args: Array<String>) {
        val behaviour = args[0]
        val log = Path.of(args[1])
        if (behaviour == "crash") {
            System.err.println("no window server")
            exitProcess(3)
        }
        if (behaviour == "silent") Thread.sleep(60_000)
        // It is told the answer it had when it started, as macOS does.
        val denied = behaviour == "denied" || behaviour == "learns" && log.readText().isEmpty()
        val held = mutableMapOf<Long, Long>()
        while (true) {
            val line = readlnOrNull() ?: break
            log.appendText(line + "\n")
            val request = helperJson.parseToJsonElement(line).jsonObject
            val id = request.getValue("id").jsonPrimitive.content.toLong()
            session = request.getValue("session").jsonPrimitive.content.toLong() + if (behaviour == "mixes") 1 else 0
            when (val method = request.getValue("method").jsonPrimitive.content) {
                "status" -> {
                    val protocol = if (behaviour == "newer") 2 else 1
                    ok(id, """{"protocol":$protocol,"screen_recording":true,"accessibility":false,"later":1}""")
                }
                "windows" -> ok(id, WINDOWS)
                "open" -> ok(id, """{"target":7}""")
                "screenshot" -> if (behaviour == "second") error(id, "busy") else if (behaviour == "partial") error(id, "failed") else if (behaviour != "blind") ok(id, "{}")
                "cancel" -> {
                    held.remove(session)?.let { error(it, "cancelled") }
                    if (behaviour !in DEAF) ok(id, "{}")
                }
                "end" -> if (behaviour !in DEAF) ok(id, "{}")
                "type" -> held[session] = id
                "hotkey" -> exitProcess(9)
                "scroll" -> println("not an answer: secret")
                "press" -> if (behaviour in NO_PICTURES) ok(id, "{}") else error(id, request.name())
                "front" -> if (denied) error(id, "no_permission") else ok(id, """{"remembered":true}""")
                "point" -> point(id, request.getValue("params").jsonObject)
                "area" -> area(id, request.getValue("params").jsonObject)
                else -> ok(id, if (method == "controls") if (behaviour in NO_PICTURES) CONTROLS else """{"revision":"secret"}""" else "{}")
            }
        }
        log.appendText("closed\n")
        if (behaviour == "stubborn") Thread.sleep(60_000)
    }

    /** The place says what is there: a row, nothing that is understood, no answer at all, or one of [POINT_CODES]. */
    private fun point(id: Long, params: JsonObject) = when (val x = params.getValue("x").jsonPrimitive.double.toInt()) {
        -1 -> ok(id, ROW)
        -2 -> ok(id, """{"window":1,"title":"secret"}""")
        -3 -> Unit
        else -> error(id, POINT_CODES[x])
    }

    /** As [point] says it: a picture of one window, one of several apps, one that is not understood, or a code. */
    private fun area(id: Long, params: JsonObject) = when (val x = params.getValue("x").jsonPrimitive.double.toInt()) {
        -1 -> ok(id, """{"app":"Safari","pid":100,"title":"Costs","page":{"title":"Shop","url":"https://example.com"},"width":2,"height":1,"png":"AQID"}""")
        -2 -> ok(id, """{"app":null,"pid":null,"title":null,"page":null,"width":2,"height":1,"png":"AQID"}""")
        -3 -> ok(id, """{"app":"Safari","width":2,"height":1,"png":"not a picture"}""")
        else -> error(id, AREA_CODES[x])
    }

    /** The control's name is the code to answer with. */
    private fun JsonObject.name() = getValue("params").jsonObject.getValue("control").jsonObject.getValue("name").jsonPrimitive.content

    private fun ok(id: Long, result: String) = println("""{"v":1,"id":$id,"session":$session,"ok":$result}""")

    private fun error(id: Long, code: String) = println("""{"v":1,"id":$id,"session":$session,"error":{"code":"$code","message":"why"}}""")

    val POINT_CODES = listOf("protected", "private", "secret", "own_window", "locked", "no_permission", "ambiguous", "failed", "not_found", "bad_request")

    val AREA_CODES = listOf("protected", "private", "own_window", "locked", "no_permission", "no_recording", "ambiguous", "stale", "failed", "not_found", "busy")

    private const val ROW = """{"window":1,"pid":100,"app":"Safari","title":"Costs","bounds":[0,0,900,700],"elements":[""" +
        """{"role":"AXStaticText","name":"Rent","value":"","description":"","bounds":null},{"role":"AXRow","name":"","value":"RM 3,500","description":"d","bounds":[-5,2,3,4]}],""" +
        """"page":{"title":"Shop","url":"https://example.com"}}"""

    /** These answer all but the picture: one hangs on it, one is told that another helper takes them, and one has only a part of the window. */
    private val NO_PICTURES = setOf("blind", "second", "partial")

    private const val CONTROLS = """{"revision":1,"full":true,"truncated":false,"controls":[{"id":"12/1","role":"AXButton","name":"Save","bounds":[1,2,3,4]}]}"""

    private const val WINDOWS = """{"windows":[""" +
        """{"window":12,"pid":100,"started_ms":1700000000000,"app":"Notes","title":"","bounds":[1,2,3,4],"belongs_as":"menu"},""" +
        """{"window":11,"pid":100,"started_ms":1700000000000,"app":"Notes","title":"Plan","bounds":[-5,0,30,40],"belongs_as":null}]}"""
}

/** Starts the stand-in, which behaves as [behaviour] says. */
internal fun fakeHelper(behaviour: String): List<String> {
    val log = kotlin.io.path.createTempFile("nadi2-helper").also { it.toFile().deleteOnExit() }
    return listOf(ProcessHandle.current().info().command().get(), "-cp", System.getProperty("java.class.path"), "com.nadi2.client.computer.helper.FakeHelperMain", behaviour, log.toString())
}
