package com.nadi2.client.ui.apps

import com.nadi2.client.data.apps.AppSignInMode
import com.nadi2.client.data.apps.LoopbackReturn
import com.nadi2.client.data.apps.AppsStore
import com.nadi2.client.data.auth.WebAuthSessionLauncher

/** The system sign-in sheet, which comes back to `nadi2://mcp-oauth` with the code. */
internal actual fun appSignInMode(openUri: (String) -> Boolean): AppSignInMode {
    val launcher = WebAuthSessionLauncher(AppsStore.RETURN_LINK)
    return AppSignInMode.Sheet { url -> launcher.authenticate { url }?.url }
}

/** Workspaces are added from a computer or the web. */
internal actual fun loopbackReturn(openUri: (String) -> Boolean): LoopbackReturn? = null
