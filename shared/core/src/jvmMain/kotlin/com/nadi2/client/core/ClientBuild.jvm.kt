package com.nadi2.client.core

actual fun currentPlatformName(): String {
    val os = System.getProperty("os.name").orEmpty().lowercase()
    return when {
        os.startsWith("mac") -> "macos"
        os.startsWith("windows") -> "windows"
        os.startsWith("linux") -> "linux"
        else -> "desktop"
    }
}
