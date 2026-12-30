package com.nadi2.client.ui

/**
 * The voices of a made-up server, which answers for the copy it is asked for, as the real one does: a space that
 * follows the account has nothing in a copy of its own. What a call or a recording uses is the copy that applies.
 */
internal class FakeVoices {
    /** What the account has. */
    var account = NONE

    /** What a space has instead, by its id, also when that is [NONE]. */
    val ofSpaces = mutableMapOf<String, String>()

    /** Whether something speaks in [space]. */
    fun speaks(space: String?): Boolean = (ofSpaces[space] ?: account) != NONE

    fun settings(space: String?, scope: String?): String = if (scope == "space") ofSpaces[space] ?: NONE else account

    fun ownSettings(space: String?): String = if (space in ofSpaces) """["voice"]""" else "[]"

    companion object {
        /** No voice, not even the server's own. */
        const val NONE = """{"included":false,"transcribe":false,"realtime":false,"provider":null,"voiceId":"","providers":[]}"""

        /** The server's own voice, which goes turn by turn. */
        const val INCLUDED = """{"included":true,"transcribe":true,"realtime":false,"provider":null,"voiceId":"","providers":[]}"""

        /** A connected voice of the person's own. */
        fun own(provider: String, realtime: Boolean = true, transcribe: Boolean = true) =
            """{"included":false,"transcribe":$transcribe,"realtime":$realtime,"provider":"$provider","voiceId":"","providers":[]}"""
    }
}
