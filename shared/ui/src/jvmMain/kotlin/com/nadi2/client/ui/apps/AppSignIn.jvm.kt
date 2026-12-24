package com.nadi2.client.ui.apps

import com.nadi2.client.data.apps.AppSignInMode
import com.nadi2.client.data.apps.LoopbackReturn
import com.nadi2.client.data.auth.LoopbackInstallReturn

/** The system browser; the server finishes the sign-in and the app reads the account again. */
internal actual fun appSignInMode(openUri: (String) -> Boolean): AppSignInMode = AppSignInMode.Browser(openUri)

/** A port of this computer the browser comes back to. */
internal actual fun loopbackReturn(openUri: (String) -> Boolean): LoopbackReturn? = LoopbackInstallReturn(openUrl = openUri)
