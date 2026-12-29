package com.nadi2.client.computer.host

import com.nadi2.client.computer.live.LiveDevice
import com.nadi2.client.computer.live.LiveHome
import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A computer of temporary folders: a home of a person, and the app's own folder for bots. */
internal class TestComputer(scope: CoroutineScope = CoroutineScope(Dispatchers.Default), val screen: FakeScreen = FakeScreen(), used: HostScreen = screen, hold: BotHold = BotHold(), live: LiveDevice? = null, liveHome: () -> LiveHome? = { null }) {
    private val base: Path = Files.createTempDirectory("nadi2-host").toRealPath()
    val home: Path = Files.createDirectory(base.resolve("home"))
    val root: Path = base.resolve("computers")
    val environment = mapOf("PATH" to "/usr/bin:/bin:/usr/sbin:/sbin", "HOME" to home.toString(), "SECRET_OF_THE_APP" to "hidden")
    val shellPath = ShellPath(scope, home, "/bin/sh", environment)
    val runner = HostRunner(root, home, Terminal(home, shellPath, environment, hold), UserFiles(home), FolderFacts(home) { environment }, used, "/bin/zsh", live = live, home = liveHome)

    /** The folder of the bot the tests ask for. */
    val botHome: Path get() = Files.list(root.resolve("desktop-computers")).use { all -> all.filter(Files::isDirectory).findFirst().get() }

    suspend fun ask(request: String, frames: MutableList<HostFrame> = CopyOnWriteArrayList()): List<HostFrame> {
        withTimeout(20_000) { runner.answer(json(request)) { frames += it } }
        return frames
    }

    suspend fun provision() = ask("""{"method":"provision","botId":"bot"}""")

    suspend fun shell(script: String, more: String = "", run: String? = null, frames: MutableList<HostFrame> = CopyOnWriteArrayList()): Ran =
        Ran(ask(execute(script, more, run), frames))

    fun delete() {
        runner.close()
        base.toFile().deleteRecursively()
    }
}

internal fun execute(script: String, more: String = "", run: String? = null) =
    """{"method":"execute","botId":"bot"${run?.let { ""","runId":"$it"""" }.orEmpty()},"command":{"argv":["/bin/sh","-c",${JsonText(script)}]$more}}"""

internal fun JsonText(text: String) = kotlinx.serialization.json.JsonPrimitive(text).toString()

internal fun json(text: String): JsonElement = hostJson.parseToJsonElement(text)

internal class Ran(val frames: List<HostFrame>) {
    private val events = frames.filterIsInstance<HostFrame.Value>().map { it.value.jsonObject }
    val out = text("stdout")
    val errors = text("stderr")
    val code = events.lastOrNull { it["type"]?.jsonPrimitive?.content == "exit" }?.get("code")?.jsonPrimitive?.content?.toInt()

    private fun text(type: String) = events.filter { it["type"]?.jsonPrimitive?.content == type }.joinToString("") { it.getValue("data").jsonPrimitive.content }
}

internal val List<HostFrame>.value: JsonElement get() = (first() as HostFrame.Value).value
internal val List<HostFrame>.fields: JsonObject get() = value.jsonObject
internal val List<HostFrame>.words: List<String> get() = value.jsonArray.map { it.jsonPrimitive.content }
internal val List<HostFrame>.error: String? get() = (last() as? HostFrame.Failed)?.message

internal fun String.base64(): String = Base64.getEncoder().encodeToString(toByteArray())
internal fun JsonElement.fromBase64(): String = String(Base64.getDecoder().decode(jsonPrimitive.content))

internal suspend fun eventually(what: String = "it happens", check: () -> Boolean) = try {
    withTimeout(10_000) { while (!check()) delay(20) }
} catch (e: kotlinx.coroutines.TimeoutCancellationException) {
    throw AssertionError("Waited too long until $what", e)
}

/** Whether a program with this number still runs. */
internal fun runs(pid: String): Boolean = ProcessHandle.of(pid.trim().toLong()).map { it.isAlive }.orElse(false)

internal class FakeScreen : HostScreen {
    val asked = CopyOnWriteArrayList<String>()
    var hold = false

    @Volatile
    var closed = false

    override suspend fun observe(app: String, query: String?): JsonElement {
        asked += "observe $app ${query.orEmpty()}".trim()
        if (hold) kotlinx.coroutines.awaitCancellation()
        return JsonNull
    }

    override suspend fun act(app: String, actions: List<ScreenAction>): JsonElement {
        asked += "act $app ${actions.size}"
        return JsonNull
    }

    override suspend fun close() {
        closed = true
    }
}
