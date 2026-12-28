package com.nadi2.client.ui.offline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.nadi2.client.core.getOrNull
import com.nadi2.client.data.auth.SessionManager
import com.nadi2.client.data.auth.SessionState
import com.nadi2.client.data.offline.OfflineDisk
import com.nadi2.client.data.offline.OfflineFill
import com.nadi2.client.data.offline.OfflineStore
import com.nadi2.client.data.prefs.LocalPreferences
import com.nadi2.client.ui.files.platformFileCacheDisk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** This device's folder for what is read without a connection; null where nothing is kept, as on the web. */
@Composable
internal expect fun rememberOfflineDisk(): OfflineDisk?

/**
 * What this device keeps of the account that is signed in, for as long as its home is on screen.
 * Signing out deletes it before the session is forgotten.
 */
@Composable
internal fun rememberOfflineStore(session: SessionManager, signedIn: SessionState.SignedIn, preferences: LocalPreferences, disk: OfflineDisk?): OfflineStore? {
    val life = remember(signedIn) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    val store = remember(signedIn) {
        if (disk == null) return@remember null
        // The files of the last run. Those worth keeping have a copy in the store.
        platformFileCacheDisk()?.clear()
        OfflineStore(disk, preferences, signedIn.config.baseUrl, signedIn.token, life, readUser = { session.appApi().me().getOrNull()?.userId }).also {
            session.onForgetting = it::forget
            it.start()
        }
    }
    DisposableEffect(store) {
        onDispose {
            store?.close()
            life.cancel()
        }
    }
    return store
}

/** What the device keeps of the signed-in account; null where nothing is kept. */
internal val LocalOfflineStore = staticCompositionLocalOf<OfflineStore?> { null }

/** Reads the chats with news into the store; null where nothing is kept. */
internal val LocalOfflineFill = staticCompositionLocalOf<OfflineFill?> { null }
