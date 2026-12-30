package com.nadi2.client.desktop.dev

import com.nadi2.client.desktop.main as app

/**
 * Where a development build starts. With `sound-check` it opens that window alone, and otherwise the app as every
 * build does. A release holds nothing of this folder (`devTools` in build.gradle.kts).
 */
fun main(arguments: Array<String>) = if ("sound-check" in arguments) soundCheckWindow() else app()
