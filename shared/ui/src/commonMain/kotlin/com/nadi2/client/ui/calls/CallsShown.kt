package com.nadi2.client.ui.calls

import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.calls.CallAudio
import com.nadi2.client.data.voice.MicrophoneTurn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Whether everybody can call their bots. On in this test build only. While this is false calls are in development builds only: no release and no TestFlight build shows or starts one. */
const val CALLS: Boolean = true

/**
 * The calls of the app; null while they are hidden. [development] is whether this is a build for developers, which
 * only the build itself decides. [audio] makes the sound of one call.
 */
fun callsOf(session: SessionManager, development: Boolean, audio: () -> CallAudio): CallHost? {
    if (!CALLS && !development) return null
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    return CallHost(scope, SessionCalls(session, scope, MicrophoneTurn.device, audio = audio))
}
