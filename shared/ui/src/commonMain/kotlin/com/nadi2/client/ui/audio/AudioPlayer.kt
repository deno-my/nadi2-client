package com.nadi2.client.ui.audio

/** The kinds of sound files a chat plays in place, with what the card calls them and what Apple's systems call them. */
enum class AudioKind(val label: String, val appleType: String?) {
    MP3("MP3", "public.mp3"),
    WAV("WAV", "com.microsoft.waveform-audio"),
    M4A("M4A", "com.apple.m4a-audio"),

    /**
     * Known so that it is not taken for another kind. Apple's player reads how long an Ogg file is
     * and then refuses to play it, with Vorbis or Opus in it, so it stays a file to download.
     */
    OGG("OGG", null),
}

private val KINDS_BY_TYPE = mapOf(
    "audio/mpeg" to AudioKind.MP3,
    "audio/mp3" to AudioKind.MP3,
    "audio/mpeg3" to AudioKind.MP3,
    "audio/x-mpeg" to AudioKind.MP3,
    "audio/x-mp3" to AudioKind.MP3,
    "audio/wav" to AudioKind.WAV,
    "audio/wave" to AudioKind.WAV,
    "audio/x-wav" to AudioKind.WAV,
    "audio/vnd.wave" to AudioKind.WAV,
    "audio/mp4" to AudioKind.M4A,
    "audio/m4a" to AudioKind.M4A,
    "audio/x-m4a" to AudioKind.M4A,
    "audio/ogg" to AudioKind.OGG,
    "application/ogg" to AudioKind.OGG,
)

private val KINDS_BY_ENDING = mapOf("mp3" to AudioKind.MP3, "wav" to AudioKind.WAV, "m4a" to AudioKind.M4A, "ogg" to AudioKind.OGG, "oga" to AudioKind.OGG)

/** Types that say nothing of what a file is. */
private val GENERIC_TYPES = setOf("", "application/octet-stream", "binary/octet-stream", "application/unknown")

/**
 * Which sound a file is, by its type, or by its ending where the type says nothing. Null for any
 * other file, also for a sound of another kind, such as FLAC.
 */
fun audioKindOf(name: String, mimeType: String): AudioKind? {
    val type = mimeType.substringBefore(';').trim().lowercase()
    KINDS_BY_TYPE[type]?.let { return it }
    if (type !in GENERIC_TYPES) return null
    return KINDS_BY_ENDING[name.substringAfterLast('.', "").lowercase()]
}

/** Whether sound files play in the chat here. Elsewhere they are files like any other. */
expect val audioPlaybackAvailable: Boolean

/** Whether a file of [kind] gets a play button here. */
fun playsHere(kind: AudioKind): Boolean = audioPlaybackAvailable && kind != AudioKind.OGG

/**
 * The system's player for one sound file on disk, which it reads as it plays. Call it from the
 * main thread. [close] lets go of it for good.
 */
interface AudioPlayer {
    /** How long it runs; more than 0 for a file it can play. */
    val durationMillis: Long
    val positionMillis: Long
    val playing: Boolean

    /** False when it did not start. */
    fun play(): Boolean

    fun pause()

    fun seek(millis: Long)

    fun setSpeed(speed: Float)

    fun close()
}

/**
 * Opens the sound file at [path] for playing, without reading it all. Null when the system cannot
 * play it. Cancelling the caller never leaves a player open.
 */
expect suspend fun openAudio(path: String, kind: AudioKind): AudioPlayer?
