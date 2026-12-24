package com.nadi2.client.computer.host

import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * What the server's approval rules may ask about a folder: its real path, and what git says of it. Only git
 * runs, with fixed words, inside a repository, and for two seconds at most.
 */
internal class FolderFacts(private val home: Path, private val environment: () -> Map<String, String>) {
    /** Null when it cannot be told, which the rules take as not known. */
    suspend fun read(probe: FolderProbe): String? = withContext(Terminal.threads) {
        val folder = resolve(probe.folder) ?: return@withContext null
        val real = try {
            folder.toRealPath()
        } catch (_: IOException) {
            return@withContext null
        }
        if (!Files.isDirectory(real)) return@withContext null
        if (probe.kind == "realPath") return@withContext real.toString()
        if (generateSequence(real, Path::getParent).none { Files.exists(it.resolve(".git")) }) return@withContext null
        when (probe.kind) {
            "repositoryRoot" -> git(real, "rev-parse", "--show-toplevel").line()
            "originRemote" -> git(real, "remote", "get-url", "origin").line()?.let(::withoutSecrets)
            "branch" -> git(real, "branch", "--show-current").line()
            "repositoryPrograms" -> "none".takeIf { runsNoPrograms(real) }
            else -> null
        }
    }

    private fun String?.line() = this?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Whether nothing in the repository makes a git command that only reads run a program: no such setting of
     * its own, no hook for the index that `git status` writes, and no repository inside it.
     */
    private suspend fun runsNoPrograms(folder: Path): Boolean {
        val settings = git(folder, "config", "--show-scope", "--name-only", "--get-regexp", "^(${PROGRAM_SETTINGS.joinToString("|")})$") ?: return false
        // Our own `-c core.fsmonitor` is always in the answer, so an empty one is none.
        if (settings.trim().split('\n').any { it.substringBefore('\t') !in OWNER_SCOPES }) return false
        val places = git(folder, "rev-parse", "--show-toplevel", "--git-path", "hooks/post-index-change")?.trim()?.split('\n')
        val (root, hook) = places?.takeIf { it.size == 2 } ?: return false
        // git names the hook from the folder, or from the root when the setting for hooks is a relative path.
        if (listOf(folder, Path.of(root)).any { Files.exists(it.resolve(hook)) }) return false
        val files = git(folder, "ls-files", "--stage", "--", ":/") ?: return false
        return files.lineSequence().none { it.startsWith("160000 ") }
    }

    private suspend fun git(folder: Path, vararg words: String): String? {
        val env = environment().filterKeys { !it.startsWith("GIT_") } + mapOf("GIT_TERMINAL_PROMPT" to "0", "GIT_OPTIONAL_LOCKS" to "0")
        val command = try {
            OwnedCommand.start(listOf("git", "-c", "core.fsmonitor=false", "-C", folder.toString(), *words), folder, env)
        } catch (_: IOException) {
            return null
        }
        var ended = false
        try {
            val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
            val said = StringBuilder()
            while (System.nanoTime() - until < 0 && said.length <= MAX_SAID) {
                currentCoroutineContext().ensureActive()
                command.read(50).filter { !it.fromErrors }.forEach { said.append(it.text) }
                val end = command.ended() ?: continue
                ended = true
                return said.toString().takeIf { end.code == 0 && end.signal == null }
            }
            return null
        } finally {
            if (!ended) command.kill()
            command.close()
        }
    }

    private fun resolve(folder: String): Path? {
        val text = folder.trim()
        return when {
            text.isEmpty() || '\u0000' in text -> null
            text == "~" -> home
            text.startsWith("~/") -> home.resolve(text.drop(2).trimStart('/'))
            text.startsWith("~") -> null
            else -> home.resolve(text)
        }?.normalize()
    }

    companion object {
        /** Room for the list of files of a large repository. */
        private const val MAX_SAID = 32 * 1024 * 1024

        private val OWNER_SCOPES = setOf("system", "global", "command")
        private val PROGRAM_SETTINGS = listOf(
            "core\\.(fsmonitor|pager)", "pager\\..*", "diff\\.(external|.*\\.(command|textconv))", "filter\\..*\\.(clean|smudge|process)", "lfs\\.extension\\..*",
            "merge\\..*\\.driver", "gpg\\.(.*\\.)?program", "hook\\..*", "extensions\\.partialclone", "remote\\..*\\.(promisor|partialclonefilter)",
        )

        /** The address of a remote with nothing in it that signs in; null when it cannot be read. */
        fun withoutSecrets(remote: String): String? {
            val text = remote.trim()
            if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(text)) {
                val address = try {
                    URI(text)
                } catch (_: java.net.URISyntaxException) {
                    return null
                }
                val host = address.host ?: return null
                return "${address.scheme}://$host${if (address.port >= 0) ":${address.port}" else ""}${address.rawPath.orEmpty()}"
            }
            if (Regex("^(/|\\.{1,2}/|~/)").containsMatchIn(text)) return text.split('?', '#').first()
            val beforePath = text.substringBefore('/')
            val at = beforePath.lastIndexOf('@')
            val rest = text.drop(at + 1).split('?', '#').first()
            val host = Regex("^[^\\s/:@]+([:/])").find(rest) ?: return null
            return rest.takeIf { host.groupValues[1] == ":" || at >= 0 }
        }
    }
}
