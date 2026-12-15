package com.nadi2.client.core

/** The version the installed app carries, as its bundle says; null where the platform has none to read. */
expect fun installedVersion(): String?

/** The version the app shows: the installed one, or [AppInfo.VERSION] where there is none to read. */
fun appVersion(installed: String? = installedVersion()): String = installed?.takeIf { it.isNotBlank() } ?: AppInfo.VERSION
