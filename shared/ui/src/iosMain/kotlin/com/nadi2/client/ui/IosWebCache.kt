package com.nadi2.client.ui

import com.nadi2.client.api.clearSystemWebCache

/** The system's web cache, which earlier builds could leave typed secrets in. */
object IosWebCache {
    /** Call it first as the app starts, before anything opens the cache. */
    fun clear() = clearSystemWebCache()
}
