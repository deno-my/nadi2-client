package com.nadi2.client.data.thread

/** How many files a message may carry and how big each may be; the server's numbers from `GET /me` when it gives them. */
data class AttachmentLimits(val maxBytes: Long = DEFAULT_MAX_BYTES, val maxCount: Int = DEFAULT_MAX_COUNT) {
    companion object {
        /** The server's default, 10 MiB, for servers that do not say. */
        const val DEFAULT_MAX_BYTES: Long = 10L * 1024 * 1024
        const val DEFAULT_MAX_COUNT: Int = 4

        /** The limits `GET /me` names, with the defaults for what it leaves out. */
        fun of(maxUploadSizeBytes: Long?, maxAttachmentsPerMessage: Long?): AttachmentLimits = AttachmentLimits(
            maxBytes = maxUploadSizeBytes?.takeIf { it > 0 } ?: DEFAULT_MAX_BYTES,
            maxCount = maxAttachmentsPerMessage?.takeIf { it > 0 }?.coerceAtMost(100)?.toInt() ?: DEFAULT_MAX_COUNT,
        )
    }
}

/** The picture types a chat shows as images. Other allowed types are sent as files. */
val ATTACHMENT_IMAGE_TYPES: Set<String> = setOf("image/jpeg", "image/png", "image/webp", "image/gif")

/** The types the server accepts as attachments (its `ATTACHMENT_ALLOWED_MIME_TYPES`). */
val ATTACHMENT_ALLOWED_TYPES: Set<String> = ATTACHMENT_IMAGE_TYPES + setOf(
    "audio/mpeg", "audio/wav", "audio/ogg", "audio/mp4",
    "video/mp4", "video/quicktime", "video/3gpp",
    "image/heic", "image/heif",
    "application/pdf",
    "application/epub+zip",
    "text/plain", "text/markdown", "text/csv",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/html",
    "application/json",
    "application/zip", "application/vnd.rar", "application/x-7z-compressed",
)

/** File name endings and their types, as the server reads them. */
private val EXTENSION_TYPES: Map<String, String> = mapOf(
    "mp3" to "audio/mpeg", "wav" to "audio/wav", "ogg" to "audio/ogg", "m4a" to "audio/mp4",
    "mp4" to "video/mp4", "mov" to "video/quicktime", "3gp" to "video/3gpp",
    "heic" to "image/heic", "heif" to "image/heif",
    "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "webp" to "image/webp", "gif" to "image/gif",
    "pdf" to "application/pdf", "epub" to "application/epub+zip",
    "txt" to "text/plain", "log" to "text/plain", "md" to "text/markdown", "markdown" to "text/markdown", "csv" to "text/csv",
    "xls" to "application/vnd.ms-excel",
    "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "html" to "text/html", "htm" to "text/html", "json" to "application/json",
    "zip" to "application/zip", "rar" to "application/vnd.rar", "7z" to "application/x-7z-compressed",
)

/** Other names platforms give the allowed types. */
private val TYPE_ALIASES: Map<String, String> = mapOf(
    "application/x-zip-compressed" to "application/zip",
    "application/x-zip" to "application/zip",
    "multipart/x-zip" to "application/zip",
    "application/x-rar-compressed" to "application/vnd.rar",
    "application/x-rar" to "application/vnd.rar",
    "application/rar" to "application/vnd.rar",
    "application/x-7z" to "application/x-7z-compressed",
    "audio/mp3" to "audio/mpeg",
    "audio/x-wav" to "audio/wav",
    "audio/wave" to "audio/wav",
    "audio/vnd.wave" to "audio/wav",
    "audio/x-m4a" to "audio/mp4",
    "image/jpg" to "image/jpeg",
)

/**
 * The type a file is sent as, from its [name] and the type the platform [reported], as the
 * server's `inferAttachmentMimeType` reads them; null when the server would not take it.
 */
fun attachmentMimeType(name: String, reported: String? = null): String? {
    val type = reported?.lowercase()?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() }
    TYPE_ALIASES[type]?.let { return it }
    val byName = name.substringAfterLast('.', "").lowercase().takeIf { '.' in name }?.let { EXTENSION_TYPES[it] }
    // Some pickers report Markdown as plain text, and Windows reports CSV as Excel.
    if (byName == "text/markdown" && (type == null || type == "text/plain")) return byName
    if (byName == "text/csv" && type == "application/vnd.ms-excel") return byName
    if (type != null && type in ATTACHMENT_ALLOWED_TYPES) return type
    return byName
}

/** True for the types a chat shows as a picture. */
fun isAttachmentImage(mimeType: String): Boolean = mimeType in ATTACHMENT_IMAGE_TYPES

/** Pictures are sent no larger than this on their longest edge, as the web and mobile apps send them. */
const val ATTACHMENT_IMAGE_MAX_EDGE: Int = 1_600

/** The quality, 0 to 1, a picture is saved at when it is made smaller. */
const val ATTACHMENT_IMAGE_QUALITY: Float = 0.7f

/** A picture this large in bytes is saved again even when its size in pixels already fits. */
const val ATTACHMENT_IMAGE_RECOMPRESS_BYTES: Long = 5L * 1024 * 1024

/** The longest edge of the small picture a composer chip shows. */
const val ATTACHMENT_THUMBNAIL_EDGE: Int = 160

/** Whether a picture of [type] is made smaller before it is sent: only JPEG and still PNG, as the web does. */
fun shrinksBeforeSending(type: String?): Boolean = type == "image/jpeg" || type == "image/png"

/**
 * True when [header], the start of a PNG file, holds an animation chunk (`acTL`) before the
 * image data, so the file must be sent as it is.
 */
fun isAnimatedPng(header: ByteArray): Boolean {
    var at = 8
    while (at + 8 <= header.size) {
        val length = ((header[at].toInt() and 0xff) shl 24) or ((header[at + 1].toInt() and 0xff) shl 16) or
            ((header[at + 2].toInt() and 0xff) shl 8) or (header[at + 3].toInt() and 0xff)
        val type = header.decodeToString(at + 4, at + 8)
        if (type == "acTL") return true
        if (type == "IDAT") return false
        at += 12 + length
        if (length < 0) return false
    }
    return false
}
