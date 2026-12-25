package com.nadi2.client.ui.apps

import com.nadi2.client.data.apps.AppSignInMode
import com.nadi2.client.data.apps.LoopbackReturn

/**
 * How this platform signs in to an app: the iPhone's system sign-in sheet, which comes back to the
 * app; elsewhere the system browser, where the server finishes the sign-in. [openUri] opens a page
 * in the browser and answers whether it could.
 */
internal expect fun appSignInMode(openUri: (String) -> Boolean): AppSignInMode

/** How a page in the computer's browser that adds a chat workspace comes back to the app; null where it cannot. */
internal expect fun loopbackReturn(openUri: (String) -> Boolean): LoopbackReturn?
