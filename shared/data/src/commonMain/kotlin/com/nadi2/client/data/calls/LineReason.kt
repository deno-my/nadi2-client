package com.nadi2.client.data.calls

/**
 * Why the server closed a live line. It says so with an English sentence and nothing else, so the ones the app
 * has its own words for are known by a part of that sentence. Any other is shown as the server wrote it.
 */
enum class LineReason(private vararg val parts: String) {
    TIME_LIMIT("duration limit"),

    /** The voice of the call is not the one in the settings any more. */
    VOICE_CHANGED("voice settings changed"),

    /** The server no longer holds the call that the app came back to. */
    NOT_HELD("while you were disconnected"),
    SERVER_RESTARTS("server is restarting"),
    VOICE_ENDED("voice service ended the call"),

    /** The person's own voice provider has no credit left. */
    OUT_OF_CREDIT("out of credit", "insufficient credit", "insufficient_quota", "exceeded your current quota"),
    ;

    companion object {
        fun of(sentence: String): LineReason? = entries.firstOrNull { reason -> reason.parts.any { sentence.contains(it, ignoreCase = true) } }
    }
}
