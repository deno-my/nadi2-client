package com.nadi2.client.computer.helper

import java.nio.file.Path
import kotlin.io.path.appendText
import kotlin.system.exitProcess
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A stand-in for the helper, as a process of its own. The first argument says how it misbehaves, the second
 * where it notes its requests.
 */
internal object FakeHelperMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val behaviour = args[0]
        val log = Path.of(args[1])
        if (behaviour == "crash") {
            System.err.println("no window server")
            exitProcess(3)
        }
        if (behaviour == "silent") Thread.sleep(60_000)
        var held: Long? = null
        while (true) {
            val line = readlnOrNull() ?: break
            log.appendText(line + "\n")
            val request = helperJson.parseToJsonElement(line).jsonObject
            val id = request.getValue("id").jsonPrimitive.content.toLong()
            when (val method = request.getValue("method").jsonPrimitive.content) {
                "status" -> {
                    val protocol = if (behaviour == "newer") 2 else 1
                    ok(id, """{"protocol":$protocol,"screen_recording":true,"accessibility":false,"later":1}""")
                }
                "windows" -> ok(id, WINDOWS)
                "open" -> ok(id, """{"target":7}""")
                "cancel" -> {
                    held?.let { error(it, "cancelled") }
                    held = null
                    if (behaviour != "deaf") ok(id, "{}")
                }
                "type" -> held = id
                "hotkey" -> exitProcess(9)
                "scroll" -> println("not an answer: secret")
                "press" -> error(id, request.name())
                else -> ok(id, if (method == "controls") """{"revision":"secret"}""" else "{}")
            }
        }
        log.appendText("closed\n")
        if (behaviour == "stubborn") Thread.sleep(60_000)
    }

    /** The control's name is the code to answer with. */
    private fun JsonObject.name() = getValue("params").jsonObject.getValue("control").jsonObject.getValue("name").jsonPrimitive.content

    private fun ok(id: Long, result: String) = println("""{"v":1,"id":$id,"ok":$result}""")

    private fun error(id: Long, code: String) = println("""{"v":1,"id":$id,"error":{"code":"$code","message":"why"}}""")

    private const val WINDOWS = """{"windows":[""" +
        """{"window":12,"pid":100,"started_ms":1700000000000,"app":"Notes","title":"","bounds":[1,2,3,4],"belongs_as":"menu"},""" +
        """{"window":11,"pid":100,"started_ms":1700000000000,"app":"Notes","title":"Plan","bounds":[-5,0,30,40],"belongs_as":null}]}"""
}

/** Starts the stand-in, which behaves as [behaviour] says. */
internal fun fakeHelper(behaviour: String): List<String> {
    val log = kotlin.io.path.createTempFile("nadi2-helper").also { it.toFile().deleteOnExit() }
    return listOf(ProcessHandle.current().info().command().get(), "-cp", System.getProperty("java.class.path"), "com.nadi2.client.computer.helper.FakeHelperMain", behaviour, log.toString())
}
