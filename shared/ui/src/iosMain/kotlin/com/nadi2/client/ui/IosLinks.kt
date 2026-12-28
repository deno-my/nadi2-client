package com.nadi2.client.ui

import com.nadi2.client.ui.phone.IosPhone

/** What the app in `ContentView.swift` tells the shared app of links. */
object IosLinks {
    /** iOS opened the app with [url]. One that names no screen here is left alone, and a web page the app has not goes back to the browser. */
    fun open(url: String) {
        // The share sheet's own link, which says nothing: what was shared waits in the folder it shares with the app.
        if (url.substringAfter("://") == "share") return IosPhone.takeShared()
        IosPush.commands.openLink(url)
    }
}
