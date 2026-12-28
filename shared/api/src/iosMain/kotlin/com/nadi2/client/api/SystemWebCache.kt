package com.nadi2.client.api

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

/** The folder where the system keeps this app's web cache, or null when there is none. */
private fun systemWebCache(): String? {
    val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String
    return caches?.let { folder -> NSBundle.mainBundle.bundleIdentifier?.let { "$folder/$it" } }
}

/**
 * Deletes the system's web cache. Builds before [keepNothing] could have left in it what was typed in the
 * app and the sign-in token. The files are deleted, as emptying the cache leaves deleted rows readable in
 * them. Call it as the app starts, before anything opens the cache.
 */
@OptIn(ExperimentalForeignApi::class)
fun clearSystemWebCache(folder: String? = systemWebCache()) {
    if (folder == null) return
    for (name in listOf("Cache.db", "Cache.db-wal", "Cache.db-shm", "fsCachedData")) NSFileManager.defaultManager.removeItemAtPath("$folder/$name", null)
}
