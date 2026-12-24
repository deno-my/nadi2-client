package com.nadi2.client.computer.host

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive

class FolderFactsTest {
    private val computer = TestComputer()
    private val repository: Path = Files.createDirectories(computer.home.resolve("code/app"))

    @AfterTest
    fun tearDown() = computer.delete()

    private suspend fun fact(kind: String, folder: String = "~/code/app"): String? =
        computer.ask("""{"method":"factProbe","botId":"bot","probe":{"kind":"$kind","folder":"$folder"}}""").value.takeIf { it != JsonNull }?.jsonPrimitive?.content

    private fun git(vararg words: String) {
        val process = ProcessBuilder("git", *words).directory(repository.toFile()).redirectErrorStream(true)
        process.environment().putAll(mapOf("HOME" to computer.home.toString(), "GIT_CONFIG_NOSYSTEM" to "1"))
        val running = process.start()
        val said = running.inputStream.readAllBytes()
        check(running.waitFor() == 0) { String(said) }
    }

    @Test
    fun aRepositoryIsDescribed() = runBlocking<Unit> {
        git("init", "-b", "main")
        git("remote", "add", "origin", "https://someone:token@example.com/team/app.git?x=1")
        assertEquals(repository.toString(), fact("realPath"))
        assertEquals(repository.toString(), fact("repositoryRoot"))
        assertEquals("https://example.com/team/app.git", fact("originRemote"))
        assertEquals("main", fact("branch"))
        assertEquals("none", fact("repositoryPrograms"))
    }

    @Test
    fun aRepositoryThatRunsAProgramIsNotCalledSafe() = runBlocking<Unit> {
        git("init")
        git("config", "filter.x.clean", "touch ran")
        assertNull(fact("repositoryPrograms"))
        git("config", "--unset", "filter.x.clean")
        assertEquals("none", fact("repositoryPrograms"))
        Files.writeString(repository.resolve(".git/hooks/post-index-change"), "#!/bin/sh\n")
        assertNull(fact("repositoryPrograms"))
    }

    @Test
    fun whatCannotBeToldIsNull() = runBlocking<Unit> {
        assertNull(fact("branch"))
        assertNull(fact("realPath", "~/none"))
        assertNull(fact("realPath", "~other"))
        assertNull(fact("somethingNew"))
    }

    @Test
    fun aRemoteIsToldWithoutItsSecrets() {
        assertEquals("example.com:team/app.git", FolderFacts.withoutSecrets("git@example.com:team/app.git"))
        assertEquals("ssh://example.com:22/app", FolderFacts.withoutSecrets("ssh://git:pw@example.com:22/app#x"))
        assertEquals("/srv/app.git", FolderFacts.withoutSecrets("/srv/app.git?token=1"))
        assertNull(FolderFacts.withoutSecrets("example.com/app"))
    }
}
