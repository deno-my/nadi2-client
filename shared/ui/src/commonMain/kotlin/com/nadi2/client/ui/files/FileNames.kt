package com.nadi2.client.ui.files

/** What Apple's systems call the types of pictures. */
internal val APPLE_PICTURE_TYPES: Map<String, String> = mapOf(
    "image/png" to "public.png",
    "image/jpeg" to "public.jpeg",
    "image/gif" to "com.compuserve.gif",
    "image/webp" to "org.webmproject.webp",
    "image/heic" to "public.heic",
)

/** The endings of the kinds of files the app names, by type, the usual one first. */
private val ENDINGS: Map<String, List<String>> = mapOf(
    "application/pdf" to listOf("pdf"),
    "application/epub+zip" to listOf("epub"),
    "application/json" to listOf("json"),
    "application/zip" to listOf("zip"),
    "application/vnd.rar" to listOf("rar"),
    "application/x-7z-compressed" to listOf("7z"),
    "application/msword" to listOf("doc"),
    "application/vnd.ms-excel" to listOf("xls"),
    "application/vnd.ms-powerpoint" to listOf("ppt"),
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to listOf("docx"),
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to listOf("xlsx"),
    "application/vnd.openxmlformats-officedocument.presentationml.presentation" to listOf("pptx"),
    "text/plain" to listOf("txt", "log"),
    "text/markdown" to listOf("md", "markdown"),
    "text/csv" to listOf("csv"),
    "text/tab-separated-values" to listOf("tsv"),
    "text/html" to listOf("html", "htm"),
    "image/jpeg" to listOf("jpg", "jpeg"),
    "image/png" to listOf("png"),
    "image/gif" to listOf("gif"),
    "image/webp" to listOf("webp"),
    "image/heic" to listOf("heic", "heif"),
    "audio/mpeg" to listOf("mp3"),
    "audio/wav" to listOf("wav"),
    "audio/ogg" to listOf("ogg"),
    "audio/mp4" to listOf("m4a"),
    "video/mp4" to listOf("mp4", "m4v"),
    "video/quicktime" to listOf("mov", "qt"),
    "video/3gpp" to listOf("3gp", "3gpp", "3g2"),
    "video/webm" to listOf("webm"),
    "video/x-matroska" to listOf("mkv"),
    "video/x-m4v" to listOf("m4v"),
    "video/x-msvideo" to listOf("avi"),
    "video/mpeg" to listOf("mpg", "mpeg", "ts"),
)

private val KNOWN_ENDINGS: Set<String> = ENDINGS.values.flatten().toSet()

private val VIDEO_ENDINGS: Set<String> = ENDINGS.filterKeys { it.startsWith("video/") }.values.flatten().toSet()

private val OTHER_ENDINGS: Set<String> = ENDINGS.filterKeys { !it.startsWith("text/") }.values.flatten().toSet()

/** Whether the ending of [name] is that of a kind of file the app knows, and not one of text. */
internal fun namesOtherThanText(name: String): Boolean = endingOf(name) in OTHER_ENDINGS

/** How much of a file's start [typeOfBytes] looks at. */
internal const val FILE_HEAD_BYTES: Int = 16

private fun endingOf(name: String): String = name.substringAfterLast('.', "").lowercase()

private fun plainType(mimeType: String): String = mimeType.substringBefore(';').trim().lowercase()

/** Whether a file is a video, by its type or, where the type says nothing, by its name. */
internal fun isVideoFile(name: String, mimeType: String): Boolean =
    plainType(mimeType).let { it.startsWith("video/") || (it == GENERIC_TYPE && endingOf(name) in VIDEO_ENDINGS) }

/** Whether tabs part the cells of a file that is a table, which they do in a TSV and not in a CSV. Null for any other file. Its name says more than its type. */
internal fun tableTabs(name: String, mimeType: String): Boolean? = when (endingOf(name)) {
    "tsv" -> true
    "csv" -> false
    else -> when (plainType(mimeType)) {
        "text/tab-separated-values" -> true
        "text/csv", "application/csv" -> false
        else -> null
    }
}

private const val GENERIC_TYPE = "application/octet-stream"

/** Whether only the file's bytes can say what [name] is: no ending the app knows, and a type that says nothing. */
internal fun needsBytesToName(name: String, mimeType: String): Boolean =
    endingOf(safeFileName(name)) !in KNOWN_ENDINGS && plainType(mimeType) !in ENDINGS

/** The type of a file that starts with [head], for the kinds a chat's viewers open. */
internal fun typeOfBytes(head: ByteArray): String? {
    fun at(from: Int, text: String) = head.size >= from + text.length && text.indices.all { head[from + it] == text[it].code.toByte() }
    return when {
        at(0, "%PDF-") -> "application/pdf"
        at(4, "ftypqt") -> "video/quicktime"
        listOf("heic", "heix", "mif1", "msf1").any { at(4, "ftyp$it") } -> "image/heic"
        at(4, "ftypM4A") -> "audio/mp4"
        at(4, "ftyp") -> "video/mp4"
        at(1, "PNG") -> "image/png"
        at(0, "GIF8") -> "image/gif"
        at(0, "RIFF") && at(8, "WEBP") -> "image/webp"
        head.size >= 3 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte() -> "image/jpeg"
        else -> null
    }
}

/**
 * The name to keep a file under on this device. A bot may name a PDF "Ferry tickets" or
 * "Ferry tickets v1.2", and the systems' viewers and players tell a file by its ending alone, so
 * it gets the one its [mimeType] says. The server gives such a file no type of its own: then
 * [head], the file's first bytes, tells (see [needsBytesToName]).
 */
internal fun openFileName(name: String, mimeType: String, head: ByteArray? = null, fallback: String = "file"): String {
    val safe = safeFileName(name, fallback)
    val ending = endingOf(safe)
    if (ending in KNOWN_ENDINGS) return safe
    val declared = plainType(mimeType)
    val type = declared.takeIf { it in ENDINGS } ?: head?.let(::typeOfBytes) ?: if (declared.startsWith("video/")) "video/mp4" else return safe
    // Text comes with many endings of its own, such as "main.py".
    if (type.startsWith("text/") && ending.length in 1..5 && ending.all { it.isLetterOrDigit() }) return safe
    return "$safe.${ENDINGS.getValue(type).first()}"
}
