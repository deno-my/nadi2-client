package com.nadi2.client.computer.host

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.StringArray
import com.sun.jna.ptr.IntByReference

/** The few system calls Java has no way to make. */
@Suppress("FunctionName", "ktlint:standard:function-naming")
internal interface CLibrary : Library {
    fun posix_spawn(pid: IntByReference, path: String, actions: Pointer, attributes: Pointer, argv: StringArray, env: StringArray): Int
    fun posix_spawnattr_init(attributes: Pointer): Int
    fun posix_spawnattr_destroy(attributes: Pointer): Int
    fun posix_spawnattr_setflags(attributes: Pointer, flags: Short): Int
    fun posix_spawnattr_setpgroup(attributes: Pointer, group: Int): Int
    fun posix_spawnattr_setsigdefault(attributes: Pointer, signals: Pointer): Int
    fun posix_spawnattr_setsigmask(attributes: Pointer, signals: Pointer): Int
    fun posix_spawn_file_actions_init(actions: Pointer): Int
    fun posix_spawn_file_actions_destroy(actions: Pointer): Int
    fun posix_spawn_file_actions_adddup2(actions: Pointer, from: Int, to: Int): Int
    fun posix_spawn_file_actions_addclose(actions: Pointer, descriptor: Int): Int
    fun posix_spawn_file_actions_addopen(actions: Pointer, descriptor: Int, path: String, flags: Int, mode: Int): Int
    fun posix_spawn_file_actions_addchdir_np(actions: Pointer, path: String): Int
    fun sigfillset(signals: Pointer): Int
    fun sigemptyset(signals: Pointer): Int
    fun pipe(ends: IntArray): Int
    fun poll(descriptors: Memory, count: Int, millis: Int): Int
    fun read(descriptor: Int, buffer: Memory, count: Long): Long
    fun close(descriptor: Int): Int
    fun waitpid(pid: Int, status: IntByReference, options: Int): Int
    fun kill(pid: Int, signal: Int): Int
    fun getpgid(pid: Int): Int

    companion object {
        // Paths and arguments go as UTF-8, whatever the app was started with.
        val instance: CLibrary by lazy { Native.load("c", CLibrary::class.java, mapOf(Library.OPTION_STRING_ENCODING to "UTF-8")) }
    }
}
