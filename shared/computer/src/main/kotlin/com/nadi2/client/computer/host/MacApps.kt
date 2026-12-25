package com.nadi2.client.computer.host

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runInterruptible

/** An app on this Mac, by the folder that is the app. */
internal data class MacApp(val path: Path) {
    val name: String get() = path.fileName.toString().removeSuffix(".app")
}

internal interface Apps {
    suspend fun installed(): List<MacApp>

    /** The app a running program belongs to. */
    fun running(processId: Long): MacApp?

    suspend fun bundleId(app: MacApp): String?

    /** Starts the app, or has it open a window again as its icon in the Dock does. It does not come to the front. */
    suspend fun open(app: MacApp)

    fun isRunning(app: MacApp): Boolean
}

internal class MacApps(home: Path) : Apps {
    private val folders = listOf("/Applications", "/System/Applications", "/System/Library/CoreServices").map(Path::of) + home.resolve("Applications")
    private val bundleIds = ConcurrentHashMap<Path, String>()

    override suspend fun installed(): List<MacApp> = runInterruptible(Terminal.threads) {
        folders.flatMap { folder -> entries(folder) }.flatMap { if (it.isApp()) listOf(it) else entries(it).filter { inner -> inner.isApp() } }.map(::MacApp)
    }

    override fun running(processId: Long): MacApp? {
        val program = ProcessHandle.of(processId).flatMap { it.info().command() }.orElse(null) ?: return null
        // The outermost one: a browser's helpers are apps inside the app.
        return generateSequence(Path.of(program), Path::getParent).filter { it.isApp() }.lastOrNull()?.let(::MacApp)
    }

    override suspend fun bundleId(app: MacApp): String? = bundleIds[app.path] ?: runInterruptible(Terminal.threads) {
        said("/usr/bin/plutil", "-extract", "CFBundleIdentifier", "raw", "-o", "-", app.path.resolve("Contents/Info.plist").toString())
    }?.also { bundleIds[app.path] = it }

    override suspend fun open(app: MacApp) {
        runInterruptible(Terminal.threads) { said("/usr/bin/open", "-g", app.path.toString()) }
    }

    override fun isRunning(app: MacApp): Boolean = ProcessHandle.allProcesses().anyMatch { it.info().command().orElse("").startsWith("${app.path}/") }

    private fun said(vararg command: String): String? = try {
        val process = ProcessBuilder(*command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            process.outputStream.close()
            val text = process.inputStream.readNBytes(1024).decodeToString().trim()
            text.takeIf { process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0 && it.isNotEmpty() }
        } finally {
            process.destroy()
        }
    } catch (_: IOException) {
        null
    }

    private fun entries(folder: Path): List<Path> = try {
        Files.newDirectoryStream(folder).use { it.toList() }
    } catch (_: IOException) {
        emptyList()
    }

    private fun Path.isApp() = fileName?.toString().orEmpty().endsWith(".app")
}
