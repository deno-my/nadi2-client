package com.nadi2.client.data.update

import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Updates of the Mac app from a feed: a folder on a web server with [FEED_FILE], which names the
 * newest version and its zipped app for each kind of Mac.
 *
 * What the feed says is not trusted. An update is taken only when macOS confirms that it carries
 * the signature of whoever signed the running app, and its own Info.plist says it is the same app,
 * of the same release line, and newer. That is checked once downloaded, and the signature again
 * right before it replaces the app, which a small script does once this process has ended.
 */
class MacUpdateSource(
    /** The folder's address; empty in a build that does not update itself. */
    feed: String,
    /** The running app's bundle, such as `/Applications/Nadi Bot.app`; null when it does not run from one. */
    private val bundle: File?,
    private val version: String,
    /** Where downloads are kept. Everything in it belongs to this. */
    private val folder: File,
    /** What macOS must find true of an update's signature; only a test names another than the running app's own. */
    requirement: String? = null,
    private val systemVersion: String = System.getProperty("os.version").orEmpty(),
    /** The process whose end the replacement waits for. */
    private val process: Long = ProcessHandle.current().pid(),
    private val arch: String = if (System.getProperty("os.arch") == "aarch64") "arm64" else "x64",
) : UpdateSource {
    private val feed = feed.trim().trimEnd('/').takeIf { it.isNotEmpty() && mayRead(it) }
    private val plist = bundle?.let { readPlist(it) }
    private val requirement by lazy { requirement ?: bundle?.let(::requirementOf) }

    @Volatile
    private var found: Found? = null

    private class Found(val version: String, val file: FeedFile)

    @Volatile
    private var ready: File? = null

    // An app without a developer's signature has nothing to compare an update's with.
    override val unsupported: UpdateProblem? by lazy {
        when {
            bundle == null -> UpdateProblem.NOT_INSTALLED
            this.feed == null || plist == null || this.requirement == null -> UpdateProblem.TURNED_OFF
            else -> null
        }
    }

    @Serializable
    private class Feed(val line: String, val version: String, val files: List<FeedFile>, val minimumSystemVersion: String? = null)

    @Serializable
    private class FeedFile(val arch: String, val name: String, val sha512: String, val size: Long)

    override suspend fun newest(): String? = work {
        val feed = open(FEED_FILE) { json.decodeFromString<Feed>(it.readNBytes(MAX_FEED_BYTES).decodeToString()) }
        // Never an update of another line, whatever address the build was given.
        if (feed.line != LINE) throw UpdateException(UpdateProblem.FAILED)
        if (!isNewerVersion(feed.version, version)) {
            // What was downloaded for this version is no longer needed.
            folder.deleteRecursively()
            return@work null
        }
        if (feed.minimumSystemVersion?.let { isNewerVersion(it, systemVersion) } == true) return@work null
        val file = feed.files.firstOrNull { it.arch == arch } ?: return@work null
        // A plain name, so it can only be a file beside the feed.
        if (!FILE_NAME.matches(file.name) || !SHA512.matches(file.sha512) || file.size !in 1..MAX_APP_BYTES) throw UpdateException(UpdateProblem.FAILED)
        found = Found(feed.version, file)
        feed.version
    }

    override suspend fun download(onProgress: (Int) -> Unit) = work {
        val found = found ?: throw UpdateException(UpdateProblem.FAILED)
        if (!replaceable()) throw UpdateException(UpdateProblem.MOVE_TO_APPLICATIONS)
        ready = null
        folder.mkdirs()
        val zip = File(folder, "${found.version}-$arch.zip")
        folder.listFiles()?.filter { it != zip }?.forEach { it.deleteRecursively() }
        // The archive, and the app unpacked from it.
        if (folder.usableSpace < found.file.size * 4) throw UpdateException(UpdateProblem.DISK_FULL)
        if (!(zip.length() == found.file.size && sha512(zip) == found.file.sha512.lowercase())) {
            fetch(found.file, zip, onProgress)
            if (sha512(zip) != found.file.sha512.lowercase()) {
                zip.delete()
                throw UpdateException(UpdateProblem.UNVERIFIED)
            }
        }
        coroutineContext.ensureActive()
        ready = unpack(zip, found.version)
    }

    private suspend fun fetch(file: FeedFile, to: File, onProgress: (Int) -> Unit) {
        val context = kotlin.coroutines.coroutineContext
        open(file.name) { input ->
            to.outputStream().use { output ->
                val piece = ByteArray(128 * 1024)
                var done = 0L
                while (true) {
                    context.ensureActive()
                    val read = input.read(piece)
                    if (read < 0) break
                    done += read
                    // More than was said is not the file that was meant.
                    if (done > file.size) throw UpdateException(UpdateProblem.UNVERIFIED)
                    output.write(piece, 0, read)
                    onProgress((done * 100 / file.size).toInt())
                }
            }
        }
    }

    private fun unpack(zip: File, version: String): File {
        ZipFile(zip).use { names -> if (names.entries().asSequence().any { it.name.startsWith('/') || ".." in it.name.split('/') }) throw UpdateException(UpdateProblem.UNVERIFIED) }
        val place = File(folder, "unpacked").apply { deleteRecursively() }
        run("/usr/bin/ditto", "-x", "-k", zip.path, place.path).let { if (it.code != 0) throw if ("No space left" in it.text) UpdateException(UpdateProblem.DISK_FULL) else UpdateException(UpdateProblem.FAILED) }
        val app = place.listFiles { file -> file.name.endsWith(".app") }?.singleOrNull() ?: throw UpdateException(UpdateProblem.UNVERIFIED)
        val new = readPlist(app)
        val genuine = new != null && new.id == plist?.id && new.line == LINE && new.version == version && isNewerVersion(new.version, this.version) &&
            requirement?.let { run("/usr/bin/codesign", "--verify", "--deep", "--strict", "-R=$it", app.path).code == 0 } == true
        if (!genuine) {
            place.deleteRecursively()
            throw UpdateException(UpdateProblem.UNVERIFIED)
        }
        return app
    }

    /** macOS runs an app opened from a disk image or straight from the downloads from a place nothing can be written to. */
    private fun replaceable(): Boolean = bundle != null && "/AppTranslocation/" !in bundle.path && bundle.canWrite() && bundle.parentFile.canWrite()

    override fun installedElsewhere(): Boolean = bundle?.let { readPlist(it) }?.version != version

    override fun installAfterQuit(reopen: Boolean) {
        val app = ready?.takeIf { it.isDirectory } ?: throw UpdateException(UpdateProblem.FAILED)
        script(app.path, reopen)
    }

    override fun openAfterQuit() = script("", reopen = true)

    private fun script(new: String, reopen: Boolean) {
        val app = bundle ?: throw UpdateException(UpdateProblem.FAILED)
        ProcessBuilder("/bin/sh", "-c", REPLACE, "nadi-update", process.toString(), app.path, new, requirement.orEmpty(), if (reopen) "open" else "")
            .redirectErrorStream(true)
            .redirectOutput(File(folder.apply { mkdirs() }, "install.log"))
            .redirectInput(File("/dev/null"))
            .start()
    }

    private fun <T> open(name: String, read: (InputStream) -> T): T {
        val connection = URI("$feed/$name").toURL().openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.useCaches = false
        try {
            when (val status = connection.responseCode) {
                200 -> Unit
                404 -> throw UpdateException(UpdateProblem.NO_RELEASES)
                429, in 500..599 -> throw UpdateException(UpdateProblem.UNREACHABLE)
                else -> throw UpdateException(UpdateProblem.FAILED, IOException("status $status"))
            }
            return connection.inputStream.use(read)
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun <T> work(block: suspend kotlinx.coroutines.CoroutineScope.() -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: FileNotFoundException) {
            throw UpdateException(UpdateProblem.FAILED, e)
        } catch (e: IOException) {
            throw UpdateException(if ("No space left" in e.message.orEmpty()) UpdateProblem.DISK_FULL else UpdateProblem.UNREACHABLE, e)
        } catch (e: IllegalArgumentException) {
            // The feed is not what it should be.
            throw UpdateException(UpdateProblem.FAILED, e)
        }
    }

    internal class Plist(val id: String, val version: String, val line: String?)

    companion object {
        const val FEED_FILE = "beta-mac.json"

        /** The release line of this app. The app before it is the Stable one, with a feed of its own. */
        const val LINE = "beta"

        /** The Info.plist key that names an app's release line. */
        const val LINE_KEY = "NadiReleaseLine"

        private const val TIMEOUT_MS = 20_000
        private const val MAX_FEED_BYTES = 64 * 1024
        private const val MAX_APP_BYTES = 1L shl 30
        private val FILE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,120}\\.zip")
        private val SHA512 = Regex("[0-9a-fA-F]{128}")
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Waits for the app to end, looks at the update's signature once more, and swaps the two. If
         * the new app cannot take its place, the old one comes back.
         */
        private val REPLACE = """
            pid=${'$'}1; app=${'$'}2; new=${'$'}3; requirement=${'$'}4; reopen=${'$'}5
            tries=0
            while kill -0 "${'$'}pid" 2>/dev/null; do
              tries=${'$'}((tries + 1)); [ "${'$'}tries" -gt 300 ] && exit 1; sleep 0.1
            done
            if [ -n "${'$'}new" ] && /usr/bin/codesign --verify --deep --strict -R="${'$'}requirement" "${'$'}new"; then
              old="${'$'}(/usr/bin/dirname "${'$'}app")/.${'$'}(/usr/bin/basename "${'$'}app").old"
              rm -rf "${'$'}old"
              if mv "${'$'}app" "${'$'}old"; then
                if mv "${'$'}new" "${'$'}app"; then rm -rf "${'$'}old"; else rm -rf "${'$'}app"; mv "${'$'}old" "${'$'}app"; fi
              fi
            fi
            [ -n "${'$'}reopen" ] && /usr/bin/open "${'$'}app"
        """.trimIndent()

        /** The bundle this process was started from, when it was: `…/Nadi Bot.app/Contents/MacOS/Nadi Bot` names it. */
        fun runningBundle(): File? = System.getProperty("jpackage.app-path")?.let(::File)?.parentFile?.parentFile?.parentFile?.takeIf { it.name.endsWith(".app") }

        fun idOf(bundle: File): String? = readPlist(bundle)?.id

        /** HTTPS, or this computer itself for a test. Never the Stable line's feed. */
        internal fun mayRead(feed: String): Boolean {
            val address = runCatching { URI(feed) }.getOrNull() ?: return false
            val host = address.host?.lowercase()?.trimEnd('.') ?: return false
            if (address.userInfo != null || address.query != null || address.fragment != null) return false
            val stable = host in STABLE_HOSTS && address.normalize().path.orEmpty().lowercase().split('/').firstOrNull { it.isNotEmpty() } == "mac"
            return !stable && (address.scheme == "https" || address.scheme == "http" && host in setOf("127.0.0.1", "localhost"))
        }

        private val STABLE_HOSTS = setOf("downloads.nadi2.com", "downloads.nadi.bot")

        /** Read from the disk each time, as another copy may have been put there. */
        internal fun readPlist(app: File): Plist? {
            val text = runCatching { File(app, "Contents/Info.plist").readText() }.getOrNull() ?: return null
            fun value(key: String) = Regex("<key>$key</key>\\s*<string>([^<]*)</string>").find(text)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
            return Plist(value("CFBundleIdentifier") ?: return null, value("CFBundleShortVersionString") ?: return null, value(LINE_KEY))
        }

        /** What the signature of [app] asks of a later version of itself; null when no developer signed it. */
        private fun requirementOf(app: File): String? =
            run("/usr/bin/codesign", "-d", "-r-", app.path).takeIf { it.code == 0 }?.text?.lineSequence()
                ?.firstOrNull { it.startsWith("designated => ") }?.removePrefix("designated => ")?.takeIf { "anchor apple" in it }

        private fun sha512(file: File): String {
            val digest = MessageDigest.getInstance("SHA-512")
            file.inputStream().use { input ->
                val piece = ByteArray(128 * 1024)
                while (true) {
                    val read = input.read(piece)
                    if (read < 0) break
                    digest.update(piece, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private class Ran(val code: Int, val text: String)

        private fun run(vararg command: String): Ran {
            val process = ProcessBuilder(*command).redirectErrorStream(true).redirectInput(File("/dev/null")).start()
            val text = process.inputStream.bufferedReader().readText()
            return Ran(process.waitFor(), text)
        }
    }
}
