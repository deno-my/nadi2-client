package com.nadi2.client.ui

/** What the app in `ContentView.swift` tells the shared app of links. */
object IosLinks {
    /** iOS opened the app with [url]. One that names no screen here is left alone. */
    fun open(url: String) {
        IosPush.commands.openLink(url)
    }
}
