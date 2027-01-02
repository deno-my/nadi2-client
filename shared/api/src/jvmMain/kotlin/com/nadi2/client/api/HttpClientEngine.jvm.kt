package com.nadi2.client.api

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import java.util.concurrent.ExecutorService
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import okhttp3.Dispatcher

/**
 * The threads every engine sends its requests on. An engine is made for nearly each call, and one
 * with threads of its own leaves them waiting for a minute, a hundred and more while chats open.
 * They are as OkHttp's own otherwise: as many as there are requests, and none that keeps the app open.
 */
internal val requestThreads: ExecutorService by lazy {
    ThreadPoolExecutor(0, Int.MAX_VALUE, 20, TimeUnit.SECONDS, SynchronousQueue()) { work -> Thread(work, "http request").apply { isDaemon = true } }
}

// Each engine keeps its own Dispatcher, which counts how many requests may run at once.
internal actual fun defaultHttpClientEngine(): HttpClientEngine = OkHttp.create { config { dispatcher(Dispatcher(requestThreads)) } }
