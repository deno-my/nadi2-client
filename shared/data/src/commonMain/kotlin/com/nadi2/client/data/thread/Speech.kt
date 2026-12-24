package com.nadi2.client.data.thread

/** One part of a spoken message, as the server made it. */
class AudioClip(val bytes: ByteArray, contentType: String?) {
    /** What a file of it is called by. */
    val extension: String = when (contentType?.substringBefore(';')?.trim()?.lowercase()) {
        "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
        "audio/mp4", "audio/m4a", "audio/x-m4a" -> "m4a"
        "audio/aac" -> "aac"
        "audio/flac" -> "flac"
        "audio/ogg", "audio/opus" -> "ogg"
        else -> "mp3"
    }
}

/** The longest text the server says in one go. */
internal const val MAX_SPOKEN_CHARS = 20_000

/** The most bytes of sound read for one part. */
internal const val MAX_CLIP_BYTES = 16L * 1024 * 1024

/** What a voice reads from the message, leaving out the tools it used; empty when there is nothing to say. */
val ChatMessage.speech: String
    get() {
        val said = parts.any { it is MessagePart.Text || it is MessagePart.FeedbackReceipt || it is MessagePart.Products }
        if (role == MessageRole.USER || !said) return ""
        return parts.map(::spoken).filter { it.isNotBlank() }.joinToString("\n")
    }

private fun spoken(part: MessagePart): String = when (part) {
    is MessagePart.Text -> part.text
    is MessagePart.Notice -> part.text
    is MessagePart.CreditNotice -> part.text
    is MessagePart.Ask -> part.text
    is MessagePart.Secret -> part.text
    is MessagePart.FeedbackReceipt -> "${part.description}\nReceipt ${part.reportId}"
    is MessagePart.Products -> part.items.joinToString("\n") { item ->
        item.title + item.price?.let { ": $it" }.orEmpty() + item.store?.let { " ($it)" }.orEmpty()
    }
    is MessagePart.CloudAgent -> "${part.title}: ${part.status}" + part.prUrl?.let { " $it" }.orEmpty()
    is MessagePart.Computer -> part.text
    is MessagePart.Helper -> when (part.status) {
        HelperStatus.RUNNING -> "${part.name} is working on ${part.task}"
        HelperStatus.FAILED, HelperStatus.STOPPED -> "${part.name} failed"
        HelperStatus.COMPLETED -> part.body.ifBlank { "${part.name} finished" }
    }
    is MessagePart.Card -> part.lines.joinToString(". ") { (k, v) -> "$k: $v" }
    else -> ""
}
