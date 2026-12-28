package com.nadi2.client.computer.host

import java.io.FileNotFoundException
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.NoSuchFileException
import java.nio.file.NotDirectoryException

/** A refusal written for the bot. It names nothing beyond what the request itself gave. */
internal open class HostRefusal(message: String) : Exception(message)

/** The server reads this text to know the limit, so it must stay as it is. */
internal class FileTooLarge(maxBytes: Long) : HostRefusal("computer file exceeds $maxBytes bytes")

internal fun outsideWorkspace() = HostRefusal("Path escapes the computer workspace")

/** What leaves this computer about a failure. Nothing the system said is in it: that can hold a path or a file's text. */
internal fun textForServer(error: Throwable): String {
    if (error is HostRefusal) return error.message.orEmpty()
    val system = (error as? FileSystemException)?.reason.orEmpty()
    return when {
        error is NoSuchFileException || error is FileNotFoundException || error is NotDirectoryException -> "computer file not found"
        "Not a directory" in system -> "computer file not found"
        "Is a directory" in system -> "That path is a folder, not a file."
        error is AccessDeniedException || "not permitted" in system -> "This computer does not allow that file to be read or written."
        else -> "Local computer operation failed"
    }
}
