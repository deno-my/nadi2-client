package com.nadi2.client.computer.live

import com.nadi2.client.computer.helper.HelperBackend
import com.nadi2.client.computer.helper.helperJson
import java.nio.file.Path
import kotlin.io.path.appendText
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * A stand-in for the helper that checks nothing itself, as a process of its own. The first argument is the list of
 * windows it gives, the second where it notes its requests. Without a window none comes to the front. What is in the
 * file beside the notes with `.<method>` at its end is its whole answer to that method, as long as it is there. With
 * `.<method>.waits` it answers nothing until that file is gone.
 */
internal object LiveFakeHelperMain {
    @JvmStatic
    fun main(args: Array<String>) {
        val log = Path.of(args[1])
        while (true) {
            val line = readlnOrNull() ?: break
            log.appendText(line + "\n")
            val request = helperJson.parseToJsonElement(line).jsonObject
            val id = request.getValue("id").jsonPrimitive.content
            val session = request.getValue("session").jsonPrimitive.content
            fun ok(result: String) = println("""{"v":1,"id":$id,"session":$session,"ok":$result}""")
            val method = request.getValue("method").jsonPrimitive.content
            while (Path.of("${args[1]}.$method.waits").exists()) Thread.sleep(5)
            val told = Path.of("${args[1]}.$method")
            if (told.exists()) {
                println("""{"v":1,"id":$id,"session":$session,${told.readText()}}""")
                continue
            }
            when (method) {
                "status" -> ok("""{"protocol":1,"screen_recording":true,"accessibility":true}""")
                "window_at" -> ok("""{"window":11,"pid":${args[2]},"started_ms":5,"app":"Notes","title":"Plan","bounds":[100,100,400,300],"spot":[3,4]}""")
                "front_window" -> ok("""{"window":12,"pid":${args[2]},"started_ms":5,"app":"Notes","title":"In front","bounds":[100,100,400,300],"spot":null}""")
                "window_again" -> {
                    // Those of `others` keep their titles.
                    val title = when (request.getValue("params").jsonObject.getValue("window").jsonPrimitive.content) {
                        "21" -> "Inbox"
                        "22" -> "Draft"
                        else -> "Plan"
                    }
                    ok("""{"title":"$title","bounds":[100,100,400,300],"hidden":false}""")
                }
                "open" -> ok("""{"target":7}""")
                "others" -> ok("""{"windows":[{"window":21,"pid":300,"started_ms":9,"app":"Mail","title":"Inbox","bounds":[0,0,500,400]},{"window":22,"pid":300,"started_ms":9,"app":"Mail","title":"Draft","bounds":[0,0,500,400]},{"window":23,"pid":${ProcessHandle.current().parent().get().pid()},"started_ms":9,"app":"Nadi Bot","title":"Nadi Bot","bounds":[0,0,500,400]}]}""")
                "switch" -> ok("""{"target":8}""")
                "windows" -> ok("""{"windows":[${args[0]}]}""")
                "forward" if args[0].isEmpty() -> println("""{"v":1,"id":$id,"session":$session,"error":{"code":"not_in_front","message":"why"}}""")
                "forward" -> {
                    for (what in listOf("move", "click", "scroll", "key", "something_new")) println("""{"v":1,"session":$session,"event":"person","what":"$what"}""")
                    ok("{}")
                }
                "controls" -> ok("""{"revision":1,"full":true,"controls":[{"id":"99/1","role":"AXButton","name":"Pay","bounds":[0,0,9,9]}]}""")
                "screenshot" -> ok("""{"frame":3,"unchanged":false,"width":200,"height":150,"jpeg":"AQID"}""")
                "press" -> println("""{"v":1,"id":$id,"session":$session,"error":{"code":"${request.getValue("params").jsonObject.getValue("control").jsonObject.getValue("name").jsonPrimitive.content}","message":"why"}}""")
                else -> ok("""{"at":[5,6],"bounds":[1,2,3,4]}""")
            }
        }
    }
}

/** Starts the stand-in, which says that these are the windows on the screen. */
internal suspend fun liveFake(log: Path, windows: String, process: Long = 100): HelperBackend = HelperBackend.start(
    listOf(ProcessHandle.current().info().command().get(), "-XX:TieredStopAtLevel=1", "-cp", System.getProperty("java.class.path"), LiveFakeHelperMain::class.java.name, windows, log.toString(), process.toString()),
)
