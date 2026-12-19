package com.nadi2.client.ui.apps

import com.nadi2.client.data.apps.AppSignInMode

/** The system browser; the server finishes the sign-in and the app reads the account again. */
internal actual fun appSignInMode(openUri: (String) -> Boolean): AppSignInMode = AppSignInMode.Browser(openUri)
