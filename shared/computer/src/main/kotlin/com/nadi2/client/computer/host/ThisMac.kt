package com.nadi2.client.computer.host

import java.io.IOException
import java.net.InetAddress
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** How this Mac is known to the server: the name the person gave it, and a number that is always the same. */
internal class ThisMac(private val said: (List<String>) -> String? = ::said) {
    val name: String
        get() {
            val given = said(listOf("/usr/sbin/scutil", "--get", "ComputerName"))?.trim().orEmpty()
            return given.ifEmpty { runCatching { InetAddress.getLocalHost().hostName.removeSuffix(".local") }.getOrDefault("") }.ifEmpty { "Mac" }.take(128)
        }

    /**
     * Lets a computer that lost its pairing be the same one again. The hardware's own number stays here. It is not
     * the one the earlier app sends, or each of the two would take the other's place while both are installed.
     */
    val idHash: String?
        get() {
            val id = said(listOf("/usr/sbin/ioreg", "-rd1", "-c", "IOPlatformExpertDevice"))?.let { Regex("\"IOPlatformUUID\"\\s*=\\s*\"([^\"]+)\"").find(it) }?.groupValues?.get(1) ?: return null
            return MessageDigest.getInstance("SHA-256").digest("nadi2-client-v1:$id".toByteArray()).hex()
        }

    private companion object {
        fun said(command: List<String>): String? = try {
            val process = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            process.outputStream.close()
            val text = process.inputStream.readNBytes(256 * 1024).decodeToString()
            text.takeIf { process.waitFor(3, TimeUnit.SECONDS) && process.exitValue() == 0 }.also { process.destroy() }
        } catch (_: IOException) {
            null
        }
    }
}
