package com.nadi2.client.computer.host

import com.sun.jna.Memory
import com.sun.jna.StringArray
import com.sun.jna.ptr.IntByReference
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Path

/** What a command wrote, as text. */
internal class CommandOutput(val fromErrors: Boolean, val text: String)

/** How a command ended: with a [code], or by a [signal]. */
internal class CommandEnd(val code: Int, val signal: Int?)

/**
 * One command and everything it started, in a process group of their own, so that [kill] reaches all of
 * them. Java can start a process but not in its own group. The command gets no input, and none of this
 * app's open files.
 *
 * A program can leave the group. [kill] still reaches it while the one that started it runs, and so on up to the
 * group: only the command can have started those. One whose starter has ended belongs to nobody any more, and is
 * left alone: a server such as tmux's or Gradle's may by then run what the person started in it.
 */
internal class OwnedCommand private constructor(private val pid: Int, private val streams: List<Stream>) : AutoCloseable {
    private class Stream(val descriptor: Int, val errors: Boolean) {
        // Kept from piece to piece, as one can end in the middle of a character.
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE)
        var left = ByteArray(0)
        var open = true

        fun text(bytes: ByteArray, last: Boolean): String {
            val input = ByteBuffer.wrap(left + bytes)
            val output = CharBuffer.allocate(input.remaining() + 2)
            decoder.decode(input, output, last)
            if (last) decoder.flush(output)
            left = ByteArray(input.remaining()).also(input::get)
            return output.flip().toString()
        }
    }

    private val buffer = Memory(PIECE.toLong())
    private var end: CommandEnd? = null
    private var closed = false

    /** Whether the command or anything it started still runs. */
    fun groupAlive(): Boolean = c.kill(-pid, 0) == 0

    fun kill() = killAll(listOf(this))

    /** Has the command and everything in its group stand still, or go on. A [kill] reaches them either way. */
    fun hold(still: Boolean) {
        c.kill(-pid, if (still) SIGSTOP else SIGCONT)
    }

    /**
     * Waits up to [millis] for something to happen, and returns what was written meanwhile. Not for more than
     * one thread at a time.
     */
    fun read(millis: Int): List<CommandOutput> {
        val open = streams.filter { it.open }
        if (open.isEmpty()) {
            if (!reaped()) Thread.sleep(minOf(millis, REAP_MILLIS).toLong())
            return emptyList()
        }
        val asked = Memory(open.size * POLL_BYTES)
        open.forEachIndexed { index, stream ->
            asked.setInt(index * POLL_BYTES, stream.descriptor)
            asked.setShort(index * POLL_BYTES + 4, POLLIN)
            asked.setShort(index * POLL_BYTES + 6, 0)
        }
        if (c.poll(asked, open.size, millis) <= 0) return emptyList()
        return open.filterIndexed { index, _ -> asked.getShort(index * POLL_BYTES + 6) != 0.toShort() }.mapNotNull { stream ->
            val count = c.read(stream.descriptor, buffer, PIECE.toLong()).toInt()
            val text = if (count > 0) {
                stream.text(buffer.getByteArray(0, count), last = false)
            } else {
                stream.open = false
                stream.text(ByteArray(0), last = true)
            }
            text.takeIf { it.isNotEmpty() }?.let { CommandOutput(stream.errors, it) }
        }
    }

    /** How it ended, once it did and all it wrote was read. */
    fun ended(): CommandEnd? = if (streams.none { it.open } && reaped()) end else null

    private fun reaped(): Boolean {
        if (end != null) return true
        val status = IntByReference()
        val answer = c.waitpid(pid, status, WNOHANG)
        if (answer == 0) return false
        val signal = status.value and 0x7f
        end = if (answer < 0) CommandEnd(1, null) else CommandEnd(if (signal == 0) status.value shr 8 and 0xff else 1, signal.takeIf { it != 0 })
        return true
    }

    /** Lets go of the streams. What the command left running in the background goes on until [kill]. */
    override fun close() {
        if (closed) return
        closed = true
        streams.forEach { c.close(it.descriptor) }
        // One that was killed is gone in a moment, and until it is waited for its number stays taken.
        if (!reaped()) Thread { c.waitpid(pid, IntByReference(), 0) }.apply { isDaemon = true }.start()
    }

    companion object {
        private const val PIECE = 64 * 1024
        private const val POLL_BYTES = 8L
        private const val POLLIN: Short = 1
        private const val WNOHANG = 1
        private const val SIGKILL = 9

        /** As macOS and the BSDs number them, and as Linux does. */
        private val SIGSTOP get() = if (onMac) 17 else 19
        private val SIGCONT get() = if (onMac) 19 else 18

        /** Looks for programs that left a group. Each finds what was started before the last one held its starters. */
        private const val MAX_LOOKS = 8
        private const val REAP_MILLIS = 10

        private const val SETPGROUP = 0x02
        private const val SETSIGDEF = 0x04
        private const val SETSIGMASK = 0x08

        /** macOS only: the command gets no open file but the ones named. */
        private const val CLOEXEC_DEFAULT = 0x4000

        /** More than either system's own types take. */
        private const val OPAQUE_BYTES = 1024L

        private val c get() = CLibrary.instance
        private val onMac = System.getProperty("os.name").startsWith("Mac")

        /** Ends [commands] with all they started. */
        fun killAll(commands: Collection<OwnedCommand>) {
            val groups = commands.filter { it.groupAlive() }.mapTo(HashSet()) { it.pid }
            if (groups.isEmpty()) return
            val left = LinkedHashSet<ProcessHandle>()
            try {
                // Held first, so that none starts another one while they are looked for.
                groups.forEach { c.kill(-it, SIGSTOP) }
                for (look in 1..MAX_LOOKS) {
                    val found = leftGroups(groups) - left
                    if (found.isEmpty()) break
                    found.forEach { if (it.isAlive) c.kill(it.pid().toInt(), SIGSTOP) }
                    left += found
                }
            } finally {
                groups.forEach { c.kill(-it, SIGKILL) }
                // A handle knows when its program started, so a number given out again is not taken for it.
                left.forEach { it.destroyForcibly() }
            }
        }

        /** The programs that are in none of [groups] and were started by one that is, or by one of these. */
        private fun leftGroups(groups: Set<Int>): Set<ProcessHandle> {
            val all = ProcessHandle.allProcesses().toList()
            val startedBy = all.groupBy { it.parent().map(ProcessHandle::pid).orElse(0) }
            val members = all.filter { c.getpgid(it.pid().toInt()) in groups }.toSet()
            val left = LinkedHashSet<ProcessHandle>()
            val next = ArrayDeque(members)
            while (next.isNotEmpty()) {
                for (child in startedBy[next.removeFirst().pid()].orEmpty()) if (child !in members && left.add(child)) next += child
            }
            return left
        }

        /** Starts [argv] in [cwd] with exactly [env]. Throws [IOException] when it cannot be started. */
        fun start(argv: List<String>, cwd: Path, env: Map<String, String>): OwnedCommand {
            val program = program(argv.first(), env["PATH"]) ?: throw IOException("spawn ${argv.first()} ENOENT")
            val out = pipe()
            val errors = try {
                pipe()
            } catch (e: IOException) {
                out.forEach(c::close)
                throw e
            }
            val attributes = Memory(OPAQUE_BYTES)
            val actions = Memory(OPAQUE_BYTES)
            val signals = Memory(OPAQUE_BYTES)
            c.posix_spawnattr_init(attributes)
            c.posix_spawn_file_actions_init(actions)
            val pid = IntByReference()
            val failure = try {
                c.posix_spawnattr_setflags(attributes, (SETPGROUP or SETSIGDEF or SETSIGMASK or (if (onMac) CLOEXEC_DEFAULT else 0)).toShort())
                c.posix_spawnattr_setpgroup(attributes, 0)
                // The app's own runtime ignores and blocks some, which a command must not take over.
                c.sigfillset(signals)
                c.posix_spawnattr_setsigdefault(attributes, signals)
                c.sigemptyset(signals)
                c.posix_spawnattr_setsigmask(attributes, signals)
                c.posix_spawn_file_actions_addopen(actions, 0, "/dev/null", 0, 0)
                c.posix_spawn_file_actions_adddup2(actions, out[1], 1)
                c.posix_spawn_file_actions_adddup2(actions, errors[1], 2)
                (out + errors).filter { it > 2 }.forEach { c.posix_spawn_file_actions_addclose(actions, it) }
                c.posix_spawn_file_actions_addchdir_np(actions, cwd.toString())
                c.posix_spawn(pid, program, actions, attributes, StringArray(argv.toTypedArray(), "UTF-8"), StringArray(env.map { (name, value) -> "$name=$value" }.toTypedArray(), "UTF-8"))
            } finally {
                c.posix_spawn_file_actions_destroy(actions)
                c.posix_spawnattr_destroy(attributes)
                c.close(out[1])
                c.close(errors[1])
            }
            if (failure != 0) {
                c.close(out[0])
                c.close(errors[0])
                throw IOException("spawn ${argv.first()} failed ($failure)")
            }
            return OwnedCommand(pid.value, listOf(Stream(out[0], errors = false), Stream(errors[0], errors = true)))
        }

        private fun pipe(): List<Int> = IntArray(2).also { if (c.pipe(it) != 0) throw IOException("no pipe") }.toList()

        /** The program a shell would find for [name] with this [path]. */
        private fun program(name: String, path: String?): String? {
            if ('/' in name) return name
            return (path ?: "/usr/bin:/bin").split(':').filter { it.isNotEmpty() }
                .map { java.io.File(it, name) }
                .firstOrNull { it.isFile && it.canExecute() }?.path
        }
    }
}
