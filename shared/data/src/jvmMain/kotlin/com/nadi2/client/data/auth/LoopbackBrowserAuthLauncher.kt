package com.nadi2.client.data.auth

import com.nadi2.client.api.Nadi2AuthApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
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
            ServerSocket(0, 8, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
                val redirectUri = Nadi2AuthApi.loopbackRedirectUri(server.localPort)
                if (!openUrl(authorizeUrl(redirectUri))) return@withContext null
                withTimeoutOrNull(timeoutMillis) {
                    // Short accept timeouts let cancellation (Cancel, or the timeout) close the port promptly.
                    server.soTimeout = ACCEPT_POLL_MILLIS
                    var target: String? = null
                    while (target == null) {
                        ensureActive()
                        val socket = try {
                            runInterruptible { server.accept() }
                        } catch (e: SocketTimeoutException) {
                            continue
                        }
                        target = socket.use { answer(it) }
                    }
                    BrowserCallback(redirectUri, "http://127.0.0.1:${server.localPort}$target")
                }
            }
        }

    /**
     * Reads one request. For `GET /callback?...` it answers with the "go back to the app" page and
     * returns the path and query; anything else (a favicon, a stray request) gets 404 and null.
     */
    private fun answer(socket: Socket): String? = try {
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
        val isCallback = parts.firstOrNull() == "GET" && target != null &&
            (target == "/callback" || target.startsWith("/callback?"))
        val (status, body) = if (isCallback) "200 OK" to DONE_PAGE else "404 Not Found" to "Not found"
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\n" +
            "Cache-Control: no-store\r\nConnection: close\r\n\r\n"
        socket.getOutputStream().apply {
            write(head.toByteArray(Charsets.ISO_8859_1))
            write(bytes)
            flush()
        }
        if (isCallback) target else null
    } catch (e: IOException) {
        null
    }

    private companion object {
        const val ACCEPT_POLL_MILLIS = 250
        const val READ_TIMEOUT_MILLIS = 5_000

        val DONE_PAGE = """
            <!DOCTYPE html>
            <html lang="en"><head><meta charset="utf-8"><title>Nadi Bot</title>
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <style>
              body { font: 16px/1.5 -apple-system, system-ui, sans-serif; display: grid; place-items: center;
                     min-height: 90vh; margin: 0; color: #111214; background: #fff; }
              @media (prefers-color-scheme: dark) { body { color: #f2f3f5; background: #141414; } }
              p { color: #7c818a; }
            </style></head>
            <body><main><h1>You can go back to Nadi Bot</h1><p>Sign-in finished. You can close this tab.</p></main></body></html>
        """.trimIndent()
    }
}
