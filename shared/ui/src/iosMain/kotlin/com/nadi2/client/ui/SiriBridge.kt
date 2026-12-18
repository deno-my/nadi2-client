package com.nadi2.client.ui

import com.nadi2.client.data.auth.KeychainSecureStore
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.UserDefaultsLocalPreferences
import com.nadi2.client.data.routines.SiriOutcome
import com.nadi2.client.data.routines.SiriRoutine
import com.nadi2.client.data.routines.SiriRoutines
import com.nadi2.client.ui.resources.Res
import com.nadi2.client.ui.resources.siri_gone
import com.nadi2.client.ui.resources.siri_offline
import com.nadi2.client.ui.resources.siri_signed_out
import com.nadi2.client.ui.resources.siri_started
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

/**
 * Siri and Shortcuts' way into the app's session, for the App Intents in the app's
 * `RoutineIntents.swift`. They run in the app's own process, so this reads the same Keychain
 * token and the Space the app showed last. Each answer may come on any thread.
 */
object SiriBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val siri by lazy {
        SiriRoutines(SessionTokenStore(KeychainSecureStore()), defaultConfig(), { UserDefaultsLocalPreferences().string(SPACE_KEY) })
    }

    /** The routines Siri can offer, or only those with [ids] when given. Empty when signed out or offline. */
    fun routines(ids: List<String>?, done: (List<SiriRoutine>) -> Unit) {
        scope.launch {
            done(runCatching { if (ids == null) siri.routines() else siri.routines(ids) }.getOrDefault(emptyList()))
        }
    }

    /** Runs the routine [id] now and answers the sentence Siri says. */
    fun run(id: String, done: (String) -> Unit) {
        scope.launch {
            val reply = when (val outcome = runCatching { siri.run(id) }.getOrDefault(SiriOutcome.Offline)) {
                SiriOutcome.Started -> getString(Res.string.siri_started)
                SiriOutcome.SignedOut -> getString(Res.string.siri_signed_out)
                SiriOutcome.Offline -> getString(Res.string.siri_offline)
                SiriOutcome.Gone -> getString(Res.string.siri_gone)
                is SiriOutcome.Refused -> outcome.message
            }
            done(reply)
        }
    }
}
