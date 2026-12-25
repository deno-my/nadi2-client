package com.nadi2.client.computer.host

import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class FilesTest {
    private val computer = TestComputer()
    private val home get() = computer.home

    @AfterTest
    fun tearDown() = computer.delete()

    private suspend fun write(path: String, text: String, executable: Boolean = false) =
        computer.ask("""{"method":"writeFile","botId":"bot","file":{"path":"$path","content":"${text.base64()}","executable":$executable}}""")

    private suspend fun read(path: String, more: String = "") = computer.ask("""{"method":"readFile","botId":"bot","path":"$path"$more}""")

    @Test
    fun aBotsFilesAreWrittenReadAndListed() = runBlocking<Unit> {
        computer.provision()
        write("/home-less/notes.txt", "long first text")
        write("home-less/notes.txt", "short")
        write("run.sh", "#!/bin/sh", executable = true)
        assertEquals("short", read("home-less/notes.txt").value.fromBase64())
        val listed = computer.ask("""{"method":"listFiles","botId":"bot","path":""}""").value.jsonArray.map { it.jsonObject }
        assertEquals(setOf("home-less" to "dir", "run.sh" to "file"), listed.map { it.getValue("path").jsonPrimitive.content to it.getValue("kind").jsonPrimitive.content }.toSet())
        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(computer.botHome.resolve("run.sh"))))
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(computer.botHome.resolve("home-less/notes.txt"))))
    }

    @Test
    fun aBotsFilePathCannotLeaveItsFolder() = runBlocking<Unit> {
        computer.provision()
        Files.writeString(home.resolve("private.txt"), "private")
        Files.createSymbolicLink(computer.botHome.resolve("out"), home)
        Files.createSymbolicLink(computer.botHome.resolve("file"), home.resolve("private.txt"))
        Files.createLink(computer.botHome.resolve("second"), home.resolve("private.txt"))
        val outside = "Path escapes the computer workspace"
        for (path in listOf("../x", "a/../../x", "out/private.txt", "file")) assertEquals(outside, read(path).error, path)
        for (path in listOf("../x", "out/new.txt", "file", "second")) assertEquals(outside, write(path, "changed").error, path)
        assertEquals("private", Files.readString(home.resolve("private.txt")))
        assertFalse(Files.exists(home.resolve("new.txt")))
        val listed = computer.ask("""{"method":"listFiles","botId":"bot","path":"."}""").value.jsonArray.map { it.jsonObject.getValue("path").jsonPrimitive.content }
        assertEquals(listOf("second"), listed)
    }

    @Test
    fun aFileOverTheLimitIsNotRead() = runBlocking<Unit> {
        computer.provision()
        write("big", "12345")
        assertEquals("computer file exceeds 4 bytes", read("big", ""","maxBytes":4""").error)
        assertEquals("computer file not found", read("missing").error)
        assertEquals("That path is a folder, not a file.", computer.ask("""{"method":"workspaceDirectories","botId":"bot","directories":{"action":"ensure","paths":["bots/b1"]}}""").let { read("bots") }.error)
        assertEquals("Local computer request is invalid", read("big", ""","maxBytes":99999999""").error)
    }

    @Test
    fun theFoldersForBotsAreMadeListedAndRemoved() = runBlocking<Unit> {
        computer.provision()
        computer.ask("""{"method":"workspaceDirectories","botId":"bot","directories":{"action":"ensure","paths":["bots/b1","bots/b2","other"]}}""")
        Files.createSymbolicLink(computer.botHome.resolve("bots/b1/link"), home)
        Files.writeString(home.resolve("kept.txt"), "kept")
        val list = """{"method":"workspaceDirectories","botId":"bot","directories":{"action":"list"}}"""
        assertEquals(setOf("bots/b1", "bots/b2"), computer.ask(list).words.toSet())
        computer.ask("""{"method":"workspaceDirectories","botId":"bot","directories":{"action":"remove","parent":"bots","names":["b1"]}}""")
        assertEquals(listOf("bots/b2"), computer.ask(list).words)
        assertTrue(Files.exists(home.resolve("kept.txt")))
        assertEquals("Path escapes the computer workspace", computer.ask("""{"method":"workspaceDirectories","botId":"bot","directories":{"action":"remove","parent":"bots","names":[".."]}}""").error)
    }

    @Test
    fun aSavedCopyLeavesOutCaches() = runBlocking<Unit> {
        computer.provision()
        for (path in listOf("src/a.kt", "src/node_modules/x.js", ".cache/y", "build.log", "go/pkg/mod/z", "src/go/pkg/mod/kept", ".browser-profiles/p/Cache/c", ".browser-profiles/p/Cookies", "made/x")) write(path, "x")
        write("made/CACHEDIR.TAG", "Signature: 8a477f597d28d172789f06886806bc55\n")
        val files = computer.ask("""{"method":"exportWorkspace","botId":"bot"}""").filterIsInstance<HostFrame.Value>().map { it.value.jsonObject.getValue("path").jsonPrimitive.content }
        assertEquals(setOf("src/a.kt", "src/go/pkg/mod/kept", ".browser-profiles/p/Cookies"), files.toSet())
    }

    @Test
    fun oneOfThePersonsFilesIsReadInPieces() = runBlocking<Unit> {
        val file = home.resolve("Report.txt")
        Files.writeString(file, "one two three")
        val stat = computer.ask("""{"method":"statUserFile","botId":"bot","path":"~/Report.txt","hashMaxBytes":100}""").fields
        assertEquals(file.toString(), stat.text("path"))
        assertEquals("13", stat.text("size"))
        assertEquals(sha256("one two three"), stat.text("sha256"))
        fun piece(offset: Int) = """{"method":"readUserFile","botId":"bot","path":"~/Report.txt","realPath":"$file","version":"${stat.text("version")}","offset":$offset,"length":8,"maxBytes":100}"""
        assertEquals("one two ", computer.ask(piece(0)).value.fromBase64())
        assertEquals("three", computer.ask(piece(8)).value.fromBase64())
        Files.writeString(file, "one two THREE!")
        assertEquals("The file changed while it was being copied. Try again once it is saved.", computer.ask(piece(8)).error)
    }

    @Test
    fun anotherFileThanTheApprovedOneIsNotRead() = runBlocking<Unit> {
        val (approved, other) = listOf("approved.txt", "other.txt").map { Files.writeString(home.resolve(it), it) }
        val link = home.resolve("link")
        Files.createSymbolicLink(link, other)
        assertEquals("The file changed after you approved it. Nothing was copied.", computer.ask("""{"method":"statUserFile","botId":"bot","path":"link","realPath":"$approved"}""").error)
        assertEquals("computer file not found", computer.ask("""{"method":"statUserFile","botId":"bot","path":"none"}""").error)
        assertEquals("That path is a folder, not a file.", computer.ask("""{"method":"statUserFile","botId":"bot","path":"~"}""").error)
        assertEquals("computer file exceeds 3 bytes", computer.ask("""{"method":"statUserFile","botId":"bot","path":"other.txt","hashMaxBytes":3}""").error)
        ProcessBuilder("mkfifo", home.resolve("pipe").toString()).start().waitFor()
        assertEquals("That path is not a regular file.", computer.ask("""{"method":"statUserFile","botId":"bot","path":"pipe"}""").error)
    }

    private fun piece(path: String, offset: Int, text: String, parents: Boolean = false, max: Int = 100) =
        """{"method":"writeUserFile","botId":"bot","path":"$path","transferId":"transfer-1","offset":$offset,"data":"${text.base64()}","createParents":$parents,"maxBytes":$max}"""

    private fun commit(path: String, text: String, overwrite: Boolean = false, parents: Boolean = false) =
        """{"method":"commitUserFile","botId":"bot","path":"$path","transferId":"transfer-1","size":${text.length},"sha256":"${sha256(text)}","overwrite":$overwrite,"createParents":$parents,"maxBytes":100}"""

    private fun left(): List<String> = Files.walk(home).use { all -> all.filter(Files::isRegularFile).map { home.relativize(it).toString() }.sorted().toList() }

    @Test
    fun aCopyAppearsOnlyWhenItIsComplete() = runBlocking<Unit> {
        val path = "$home/new/folder/copy.txt"
        assertEquals("That folder does not exist on this computer. Pass createParents: true to create it.", computer.ask("""{"method":"resolveUserFileTarget","botId":"bot","path":"$path","createParents":false}""").error)
        val target = computer.ask("""{"method":"resolveUserFileTarget","botId":"bot","path":"$path","createParents":true}""").fields
        assertEquals(listOf(path, "false", "true"), listOf("path", "exists", "missingFolders").map(target::text))
        assertFalse(Files.exists(home.resolve("new")))
        computer.ask(piece(path, 0, "one ", parents = true))
        computer.ask(piece(path, 4, "two", parents = true))
        assertEquals(listOf("new/folder/.copy.txt.nadi2-transfer-1.part"), left())
        assertEquals(path, computer.ask(commit(path, "one two", parents = true)).fields.text("path"))
        assertEquals(listOf("new/folder/copy.txt"), left())
        assertEquals("one two", Files.readString(home.resolve("new/folder/copy.txt")))
    }

    @Test
    fun aFileThatIsThereIsReplacedOnlyWhenAskedTo() = runBlocking<Unit> {
        val path = "$home/there.txt"
        Files.writeString(Path.of(path), "before")
        val exists = "A file already exists there. Pass overwrite: true to replace it, or pick another destination."
        computer.ask(piece(path, 0, "after"))
        assertEquals(exists, computer.ask(commit(path, "after")).error)
        assertEquals("before", Files.readString(Path.of(path)))
        assertEquals(listOf("there.txt"), left())
        computer.ask(piece(path, 0, "after"))
        computer.ask(commit(path, "after", overwrite = true))
        assertEquals("after", Files.readString(Path.of(path)))
    }

    @Test
    fun aCopyThatWentWrongLeavesNothing() = runBlocking<Unit> {
        val path = "$home/copy.txt"
        computer.ask(piece(path, 0, "one"))
        assertEquals("The copy arrived out of order. Try again.", computer.ask(piece(path, 9, "two")).error)
        assertEquals(emptyList(), left())
        computer.ask(piece(path, 0, "one"))
        assertEquals("The copied file did not match the original. Nothing was saved; try again.", computer.ask(commit(path, "two")).error)
        assertEquals(emptyList(), left())
        assertEquals("computer file exceeds 2 bytes", computer.ask(piece(path, 0, "one", max = 2)).error)
        computer.ask(piece(path, 0, "one"))
        computer.ask("""{"method":"abortUserFile","botId":"bot","path":"$path","transferId":"transfer-1"}""")
        assertEquals(emptyList(), left())
    }

    @Test
    fun aFolderChangedForALinkIsNotWrittenTo() = runBlocking<Unit> {
        Files.createDirectory(home.resolve("other"))
        Files.createSymbolicLink(home.resolve("docs"), home.resolve("other"))
        assertEquals("The destination changed after you approved it. Nothing was written.", computer.ask(piece("$home/docs/copy.txt", 0, "one")).error)
        assertEquals(emptyList(), left())
    }

    @Test
    fun turningItOffRemovesAHalfCopiedFile() = runBlocking<Unit> {
        computer.ask(piece("$home/copy.txt", 0, "one"))
        assertEquals(1, left().size)
        computer.runner.close()
        assertEquals(emptyList(), left())
        assertEquals(STOPPED, computer.ask(piece("$home/copy.txt", 0, "one")).error)
    }

    @Test
    fun aDiskWithoutSecondNamesStillGetsTheFile() {
        val files = UserFiles(home)
        val part = Files.writeString(home.resolve("part"), "text")
        val target = home.resolve("target")
        val noLinks = { _: Path, _: Path -> throw FileSystemException("target", null, "Operation not supported") }
        files.placeWithoutReplacing(part, target, noLinks)
        assertContentEquals("text".toByteArray(), Files.readAllBytes(target))
        assertFailsWith<HostRefusal> { files.placeWithoutReplacing(part, target, noLinks) }
    }

    @Test
    fun whatTheSystemSaysOfAFileStaysHere() {
        val text = textForServer(FileSystemException("/Users/someone/secret", null, "Operation not permitted"))
        assertEquals("This computer does not allow that file to be read or written.", text)
        assertEquals("Local computer operation failed", textForServer(IllegalStateException("/Users/someone/secret")))
    }

    private fun sha256(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).hex()
}

private fun kotlinx.serialization.json.JsonObject.text(name: String) = getValue(name).jsonPrimitive.content
