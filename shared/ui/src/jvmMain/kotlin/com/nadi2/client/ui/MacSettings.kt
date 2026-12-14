package com.nadi2.client.ui

import java.util.concurrent.TimeUnit

internal val onMac: Boolean = System.getProperty("os.name").orEmpty().lowercase().startsWith("mac")

/** One of the person's own Mac settings, such as `AppleLocale`; null when it is not set or this is not a Mac. */
fun macSetting(key: String): String? {
    if (!onMac) return null
    return runCatching {
        val process = ProcessBuilder("/usr/bin/defaults", "read", "-g", key).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val value = process.inputStream.bufferedReader().use { it.readText().trim() }
        if (process.waitFor(2, TimeUnit.SECONDS) && process.exitValue() == 0) value.takeIf { it.isNotEmpty() } else null
    }.getOrNull()
}
