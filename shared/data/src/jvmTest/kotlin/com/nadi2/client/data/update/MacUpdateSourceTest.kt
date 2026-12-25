package com.nadi2.client.data.update

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

/** A feed on this computer, and small apps signed without a developer, so nothing real is read or replaced. */
class MacUpdateSourceTest {
    private val place: File = Files.createTempDirectory("updates").toFile()
    private val served = mutableMapOf<String, ByteArray>()

    /** Nothing answers, as without a network. */
    @Volatile
    private var offline = false
    private val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { exchange ->
            val name = exchange.requestURI.path.trimStart('/')
            asked += name
            if (offline) return@createContext exchange.close()
            val body = served[name]
            exchange.sendResponseHeaders(if (body == null) 404 else 200, body?.size?.toLong() ?: -1)
            body?.let { exchange.responseBody.write(it) }
            exchange.close()
        }
        start()
    }
    private val feed = "http://127.0.0.1:${server.address.port}"

    @AfterTest
    fun end() {
        server.stop(0)
        place.deleteRecursively()
    }

    private fun onlyOnAMac() = assumeTrue(System.getProperty("os.name").startsWith("Mac"))

    private fun run(vararg command: String): Int = ProcessBuilder(*command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor()

    private fun app(folder: String, version: String, id: String = ID, line: String? = "beta", words: String = version, sign: Boolean = true, opened: File? = null): File {
        val app = File(place, "$folder/Test.app")
        File(app, "Contents/MacOS").mkdirs()
        File(app, "Contents/Resources").mkdirs()
        val program = File(app, "Contents/MacOS/Test")
        // One that leaves a mark when it is opened, or one that does nothing.
        if (opened == null) File("/usr/bin/true").copyTo(program, overwrite = true) else program.writeText("#!/bin/sh\necho $version >> '${opened.path}'\n")
        program.setExecutable(true)
        File(app, "Contents/Resources/words.txt").writeText(words)
        val own = line?.let { "<key>NadiReleaseLine</key><string>$it</string>" }.orEmpty()
        File(app, "Contents/Info.plist").writeText(
            """<?xml version="1.0" encoding="UTF-8"?><plist version="1.0"><dict><key>CFBundleIdentifier</key><string>$id</string><key>CFBundleExecutable</key><string>Test</string>""" +
                """<key>CFBundlePackageType</key><string>APPL</string><key>LSBackgroundOnly</key><true/><key>CFBundleShortVersionString</key><string>$version</string>$own</dict></plist>""",
        )
        if (sign) check(run("/usr/bin/codesign", "--force", "-s", "-", app.path) == 0)
        return app
    }

    private fun zip(app: File): ByteArray {
        val zip = File(place, "made.zip").apply { delete() }
        check(run("/usr/bin/ditto", "-c", "-k", "--keepParent", app.path, zip.path) == 0)
        return zip.readBytes()
    }

    private fun publish(version: String, zip: ByteArray, line: String = "beta", name: String = "Test-$version.zip", size: Long = zip.size.toLong(), more: String = "") {
        val sum = MessageDigest.getInstance("SHA-512").digest(zip).joinToString("") { "%02x".format(it) }
        served[name] = zip
        served["beta-mac.json"] = """{"line":"$line","version":"$version","files":[{"arch":"arm64","name":"$name","sha512":"$sum","size":$size}]$more}""".toByteArray()
    }

    private fun source(installed: File?, feed: String = this.feed, requirement: String? = "identifier \"$ID\"", process: Long = -1) =
        MacUpdateSource(feed, installed, "2.0.0", File(place, "cache"), requirement, "27.0", process, "arm64")

    private fun problem(source: MacUpdateSource) = assertFailsWith<UpdateException> {
        runBlocking {
            source.newest()
            source.download {}
        }
    }.problem

    @Test
    fun takesTheNewVersionAndPutsItInPlaceOnceTheAppHasEnded() = runBlocking {
        onlyOnAMac()
        val installed = app("installed", "2.0.0")
        publish("2.1.0", zip(app("new", "2.1.0")))
        val running = ProcessBuilder("/bin/sleep", "1").start()
        val source = source(installed, process = running.pid())
        assertNull(source.unsupported)
        assertEquals("2.1.0", source.newest())
        val heard = mutableListOf<Int>()
        source.download { heard += it }
        assertEquals(100, heard.last())

        source.installAfterQuit(reopen = false)
        assertEquals("2.0.0", MacUpdateSource.readPlist(installed)?.version, "nothing changes while the app runs")
        assertFalse(source.installedElsewhere())
        waitFor { MacUpdateSource.readPlist(installed)?.version == "2.1.0" && installed.parentFile.list()?.size == 1 }
        assertEquals("2.1.0", File(installed, "Contents/Resources/words.txt").readText())
        assertEquals(0, run("/usr/bin/codesign", "--verify", "--strict", installed.path))
        assertTrue(source.installedElsewhere())
    }

    @Test
    fun aDownloadChangedAfterItWasCheckedIsNotInstalled() = runBlocking {
        onlyOnAMac()
        val installed = app("installed", "2.0.0")
        publish("2.1.0", zip(app("new", "2.1.0")))
        val running = ProcessBuilder("/bin/sleep", "1").start()
        val source = source(installed, process = running.pid())
        source.newest()
        source.download {}
        File(place, "cache/unpacked/Test.app/Contents/Resources/words.txt").writeText("other")
        source.installAfterQuit(reopen = false)
        running.waitFor()
        Thread.sleep(1500)
        assertEquals("2.0.0", MacUpdateSource.readPlist(installed)?.version)
    }

    @Test
    fun refusesAnythingThatIsNotThisAppsNextVersion() {
        onlyOnAMac()
        val installed = app("installed", "2.0.0")
        val cases = mapOf(
            "another app" to app("a", "2.1.0", id = "com.nadi2.desktop"),
            "the Stable line, which has the same id" to app("b", "2.1.0", line = null),
            "not the version that was offered" to app("c", "2.0.5"),
            "not signed" to app("d", "2.1.0", sign = false),
            "changed after it was signed" to app("e", "2.1.0").also { File(it, "Contents/Resources/words.txt").writeText("changed") },
        )
        for ((why, app) in cases) {
            publish("2.1.0", zip(app))
            assertEquals(UpdateProblem.UNVERIFIED, problem(source(installed)), why)
        }
        publish("2.1.0", zip(app("f", "2.1.0")))
        assertEquals(UpdateProblem.UNVERIFIED, problem(source(installed, requirement = "identifier \"$ID\" and anchor apple generic")), "signed by someone else")
    }

    @Test
    fun refusesAFileThatIsNotTheOneTheFeedNames() {
        onlyOnAMac()
        val installed = app("installed", "2.0.0")
        val good = zip(app("new", "2.1.0"))
        publish("2.1.0", good)
        served["Test-2.1.0.zip"] = good.copyOf().also { it[good.size / 2] = (it[good.size / 2] + 1).toByte() }
        assertEquals(UpdateProblem.UNVERIFIED, problem(source(installed)))
        publish("2.1.0", good, size = 100)
        assertEquals(UpdateProblem.UNVERIFIED, problem(source(installed)), "longer than was said")

        val outside = File(place, "outside.zip")
        ZipOutputStream(outside.outputStream()).use { it.putNextEntry(ZipEntry("../../escaped.txt")); it.write(1) }
        publish("2.1.0", outside.readBytes())
        assertEquals(UpdateProblem.UNVERIFIED, problem(source(installed)))
        assertFalse(File(place, "escaped.txt").exists())
    }

    @Test
    fun readsOnlyFilesBesideTheFeed() {
        val installed = app("installed", "2.0.0", sign = false)
        for (name in listOf("../other.zip", "https://example.test/a.zip", "a/b.zip", "/a.zip", "a.dmg", ".zip")) {
            publish("2.1.0", byteArrayOf(1), name = name)
            assertEquals(UpdateProblem.FAILED, problem(source(installed)), name)
        }
        assertTrue(asked.all { it == "beta-mac.json" })
    }

    @Test
    fun offersNothingThatIsNotNewerOrDoesNotRunHere() = runBlocking {
        val source = source(app("installed", "2.0.0", sign = false))
        for (version in listOf("2.0.0", "1.9.9", "2.1.0-beta.1")) {
            publish(version, byteArrayOf(1))
            assertNull(source.newest(), version)
        }
        publish("2.1.0", byteArrayOf(1), more = ""","minimumSystemVersion":"28.0"""")
        assertNull(source.newest())
        publish("2.1.0", byteArrayOf(1), line = "stable")
        assertEquals(UpdateProblem.FAILED, assertFailsWith<UpdateException> { source.newest() }.problem)
        served["beta-mac.json"] = "<html>".toByteArray()
        assertEquals(UpdateProblem.FAILED, assertFailsWith<UpdateException> { source.newest() }.problem)
        served.clear()
        assertEquals(UpdateProblem.NO_RELEASES, assertFailsWith<UpdateException> { source.newest() }.problem)
        server.stop(0)
        assertEquals(UpdateProblem.UNREACHABLE, assertFailsWith<UpdateException> { source.newest() }.problem)
    }

    @Test
    fun neverReadsTheStableFeed() {
        for (address in listOf("https://downloads.nadi2.com/mac", "https://downloads.nadi2.com/mac/", "https://DOWNLOADS.nadi2.com//mac", "https://downloads.nadi2.com/beta/../mac", "https://downloads.nadi.bot/mac/arm64", "https://downloads.nadi.bot./mac")) {
            assertFalse(MacUpdateSource.mayRead(address), address)
        }
        for (address in listOf("http://example.test/beta", "ftp://example.test", "beta", "https://a:b@example.test/beta", "https://example.test/beta?x=1")) assertFalse(MacUpdateSource.mayRead(address), address)
        assertTrue(MacUpdateSource.mayRead("https://downloads.nadi2.com/beta-mac"))
    }

    @Test
    fun aBuildWithoutAFeedOrADevelopersSignatureHasNoUpdates() {
        val installed = app("installed", "2.0.0", sign = System.getProperty("os.name").startsWith("Mac"))
        assertEquals(UpdateProblem.NOT_INSTALLED, source(null).unsupported)
        assertEquals(UpdateProblem.TURNED_OFF, source(installed, feed = "").unsupported)
        assertEquals(UpdateProblem.TURNED_OFF, source(installed, feed = "https://downloads.nadi2.com/mac").unsupported)
        onlyOnAMac()
        assertEquals(UpdateProblem.TURNED_OFF, source(installed, requirement = null).unsupported)
    }

    /** The whole way through the updater the app has, from a feed to the new version running. */
    @Test
    fun theAppGoesFromUpToDateToTheNewVersionRunning() = runBlocking {
        onlyOnAMac()
        val opened = File(place, "opened.txt")
        val installed = app("installed", "2.0.0", opened = opened)
        val running = ProcessBuilder("/bin/sleep", "60").start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var time = Instant.fromEpochSeconds(1_800_000_000)
        try {
            val updates = AppUpdates(source(installed, process = running.pid()), "2.0.0", scope, quit = { running.destroy() }, now = { time })
            suspend fun check(): UpdateState {
                time += AppUpdates.MIN_INTERVAL
                updates.check(asked = true)
                return updates.downloaded()
            }
            publish("2.0.0", byteArrayOf(1))
            assertEquals(UpdatePhase.IDLE to null, check().let { it.phase to it.problem }, "up to date")

            offline = true
            assertEquals(UpdatePhase.IDLE to UpdateProblem.UNREACHABLE, check().let { it.phase to it.problem })
            offline = false

            publish("2.1.0", zip(app("bad", "2.1.0", sign = false)))
            assertEquals(UpdatePhase.ERROR to UpdateProblem.UNVERIFIED, check().let { it.phase to it.problem }, "a bad signature")
            updates.restart()
            assertTrue(running.isAlive, "nothing to restart into")

            publish("2.2.0", zip(app("good", "2.2.0", opened = opened)))
            val ready = check()
            assertEquals(listOf(UpdatePhase.READY, "2.2.0", 100, null), listOf(ready.phase, ready.availableVersion, ready.percent, ready.problem))
            assertEquals("2.0.0", MacUpdateSource.readPlist(installed)?.version)

            updates.restart()
            waitFor { opened.exists() && opened.readText() == "2.2.0\n" }
            assertFalse(running.isAlive)
            assertEquals("2.2.0", MacUpdateSource.readPlist(installed)?.version)
        } finally {
            running.destroy()
            scope.cancel()
        }
    }

    private fun waitFor(done: () -> Boolean) {
        val end = System.nanoTime() + 15_000_000_000
        while (!done()) {
            check(System.nanoTime() < end) { "it did not happen: ${File(place, "cache/install.log").takeIf { it.exists() }?.readText()}" }
            Thread.sleep(50)
        }
    }

    private companion object {
        const val ID = "com.nadi2.desktop.test"
    }
}
