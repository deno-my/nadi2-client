package com.nadi2.client.ui.apps

import com.nadi2.client.data.apps.AppSignInMode
import com.nadi2.client.data.apps.LoopbackReturn

/** The system browser; the server finishes the sign-in and the app reads the account again. */
internal actual fun appSignInMode(openUri: (String) -> Boolean): AppSignInMode = AppSignInMode.Browser(openUri)

/** Workspaces are added from a computer or the web. */
internal actual fun loopbackReturn(openUri: (String) -> Boolean): LoopbackReturn? = null
