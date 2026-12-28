package com.nadi2.client.data.auth

import com.nadi2.client.api.Nadi2AuthApi
import com.nadi2.client.data.apps.LoopbackPage
import com.nadi2.client.data.apps.LoopbackReturn
import io.ktor.http.Url
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Desktop browser sign-in through a loopback return link (RFC 8252): it listens on a free port
 * of 127.0.0.1 for one sign-in, opens the system browser, and waits for the browser to load
 * `http://127.0.0.1:<port>/callback?...`. The page it answers with tells the person to go back
 * to the app. Nothing outside this computer can reach the port.
 *
 * [openUrl] opens the system browser and returns false when it could not.
 */
class LoopbackBrowserAuthLauncher(
    private val timeoutMillis: Long = 10 * 60_000L,
    private val openUrl: (String) -> Boolean,
) : BrowserAuthLauncher {
    override suspend fun authenticate(authorizeUrl: (redirectUri: String) -> String): BrowserCallback? =
        withContext(Dispatchers.IO) {
            loopbackSocket(0).use { server ->
                val redirectUri = Nadi2AuthApi.loopbackRedirectUri(server.localPort)
                if (!openUrl(authorizeUrl(redirectUri))) return@withContext null
                server.callback("/callback", timeoutMillis, "Sign-in finished. You can close this tab.") { true }?.let { BrowserCallback(redirectUri, it) }
            }
        }
}

/**
 * The computer's return from adding the bot to a Slack workspace, at
 * `http://127.0.0.1:<port>/messaging-install/callback`. A request without the page's own `state`
 * is not that return, and does not end the wait.
 */
class LoopbackInstallReturn(
    private val timeoutMillis: Long = 10 * 60_000L,
    private val openUrl: (String) -> Boolean,
) : LoopbackReturn {
    override suspend fun receive(start: suspend (port: Int) -> LoopbackPage?): String? = withContext(Dispatchers.IO) {
        installSocket().use { server ->
            val page = start(server.localPort) ?: return@withContext null
            if (!openUrl(page.url)) return@withContext null
            server.callback("/messaging-install/callback", timeoutMillis, "You can close this tab.") { link ->
                runCatching { Url(link).parameters["state"] }.getOrNull() == page.state
            }
        }
    }

    // The server takes only ports of the range computers give out for a short use.
    private fun installSocket(): ServerSocket {
        repeat(PORT_TRIES) {
            try {
                return loopbackSocket(PORTS.random())
            } catch (_: BindException) {
                // Taken by another program: try another one.
            }
        }
        return loopbackSocket(PORTS.random())
    }

    private companion object {
        val PORTS = 49_152..65_535
        const val PORT_TRIES = 20
    }
}

private fun loopbackSocket(port: Int) = ServerSocket(port, 8, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))

/** Waits for the browser to load [path] with a link that is [ours], and answers that link. */
private suspend fun ServerSocket.callback(path: String, timeoutMillis: Long, done: String, ours: (String) -> Boolean): String? {
    // Short accept timeouts let cancellation (Cancel, or the timeout) close the port promptly.
    soTimeout = ACCEPT_POLL_MILLIS
    return withTimeoutOrNull(timeoutMillis) {
        var link: String? = null
        while (link == null) {
            ensureActive()
            val socket = try {
                runInterruptible { accept() }
            } catch (e: SocketTimeoutException) {
                continue
            }
            link = socket.use { answer(it, path, done, ours) }
        }
        link
    }
}

/**
 * Reads one request. For a `GET` of [path] that is [ours] it answers with the "go back to the app"
 * page and returns the link; anything else (a favicon, a stray request) gets 404 and null.
 */
private fun ServerSocket.answer(socket: Socket, path: String, done: String, ours: (String) -> Boolean): String? = try {
    socket.soTimeout = READ_TIMEOUT_MILLIS
    val reader = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
    val requestLine = reader.readLine().orEmpty()
    // Drain the headers so the browser sees a clean answer.
    while (true) {
        val line = reader.readLine() ?: break
        if (line.isEmpty()) break
    }
    val parts = requestLine.split(' ')
    val target = parts.getOrNull(1)
    val link = target?.takeIf { parts.first() == "GET" && it.substringBefore('?') == path }?.let { "http://127.0.0.1:$localPort$it" }?.takeIf(ours)
    val (status, body) = if (link != null) "200 OK" to donePage(done) else "404 Not Found" to "Not found"
    val bytes = body.toByteArray(Charsets.UTF_8)
    val head = "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
        "Cache-Control: no-store\r\nConnection: close\r\n\r\n"
    socket.getOutputStream().apply {
        write(head.toByteArray(Charsets.ISO_8859_1))
        write(bytes)
        flush()
    }
    link
} catch (e: IOException) {
    null
}

private const val ACCEPT_POLL_MILLIS = 250
private const val READ_TIMEOUT_MILLIS = 5_000

private fun donePage(done: String) = """
    <!DOCTYPE html>
    <html lang="en"><head><meta charset="utf-8"><title>Nadi Bot</title>
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <style>
      body { font: 16px/1.5 -apple-system, system-ui, sans-serif; display: grid; place-items: center;
             min-height: 90vh; margin: 0; color: #111214; background: #fff; }
      p { color: #676c75; }
      @media (prefers-color-scheme: dark) { body { color: #f2f3f5; background: #141414; } p { color: #8e939d; } }
    </style></head>
    <body><main><h1>You can go back to Nadi Bot</h1><p>$done</p></main></body></html>
""".trimIndent()
