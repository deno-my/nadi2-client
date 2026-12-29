package com.nadi2.client.api

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSHTTPCookieAcceptPolicy
import platform.Foundation.NSMakeRange
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.Foundation.NSURLCache
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.Foundation.dataTaskWithRequest
import platform.Foundation.dataUsingEncoding
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.rangeOfData
import platform.Foundation.setHTTPBody
import platform.Foundation.setHTTPMethod
import platform.Foundation.setValue
import platform.Foundation.writeToFile
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_SEC
import platform.darwin.dispatch_semaphore_create
import platform.darwin.dispatch_semaphore_signal
import platform.darwin.dispatch_semaphore_wait
import platform.darwin.dispatch_time
import platform.posix.AF_INET
import platform.posix.SOCK_STREAM
import platform.posix.accept
import platform.posix.bind
import platform.posix.close
import platform.posix.getsockname
import platform.posix.listen
import platform.posix.recv
import platform.posix.send
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar

/** What the system keeps of what the app sends. Every value is made up. */
@OptIn(ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)
class HttpClientEngineIosTest {
    private val folder = "${NSTemporaryDirectory()}web-cache-${NSUUID().UUIDString}"
    private val files = NSFileManager.defaultManager

    @AfterTest
    fun remove() {
        files.removeItemAtPath(folder, null)
    }

    @Test
    fun theSystemIsToldToKeepNothing() {
        val session = NSURLSessionConfiguration.defaultSessionConfiguration
        assertNotNull(session.URLCache, "the system's default")
        session.keepNothing()
        assertNull(session.URLCache)
        assertFalse(session.HTTPShouldSetCookies)
        assertEquals(NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever, session.HTTPCookieAcceptPolicy)
    }

    /** Sent the usual way, a value does land in the cache's files. That proves the test looks in the right place, and waits long enough. */
    @Test
    fun whatIsSentIsNotWrittenToAFile() {
        val cache = NSURLCache(memoryCapacity = 1_000_000u, diskCapacity = 10_000_000u, directoryURL = NSURL.fileURLWithPath(folder))
        val server = OneAnswerServer()
        try {
            server.post("made-up-ours", NSURLSessionConfiguration.defaultSessionConfiguration.apply { setURLCache(cache); keepNothing() })
            server.post("made-up-usual", NSURLSessionConfiguration.defaultSessionConfiguration.apply { setURLCache(cache) })
        } finally {
            server.stop()
        }
        // The system writes its cache a little later.
        var tries = 100
        while (!kept("made-up-usual") && tries-- > 0) NSThread.sleepForTimeInterval(0.2)
        assertTrue(kept("made-up-usual"), "the system's usual way keeps it")
        assertFalse(kept("made-up-ours"))
    }

    /** An app updated from a build that let the system keep it. */
    @Test
    fun whatAnEarlierBuildLeftIsDeletedAndNothingElse() {
        files.createDirectoryAtPath("$folder/fsCachedData", true, null, null)
        for (name in listOf("Cache.db", "Cache.db-wal", "Cache.db-shm", "fsCachedData/1", "other.txt")) write(name, "made-up-old")
        assertTrue(kept("made-up-old"))
        clearSystemWebCache(folder)
        assertEquals(listOf<Any?>("other.txt"), files.contentsOfDirectoryAtPath(folder, null))
        // The next start finds none, and a new phone has not even the folder.
        clearSystemWebCache(folder)
        clearSystemWebCache("$folder/none")
        assertEquals("made-up-old", NSString.create(NSData.dataWithContentsOfFile("$folder/other.txt")!!, NSUTF8StringEncoding).toString())
    }

    private fun bytes(text: String): NSData = NSString.create(string = text).dataUsingEncoding(NSUTF8StringEncoding)!!

    private fun write(name: String, text: String) = assertTrue(bytes(text).writeToFile("$folder/$name", true))

    /** Whether a file of the cache has [text] in it. */
    private fun kept(text: String): Boolean = files.subpathsAtPath(folder).orEmpty().any { name ->
        val data = NSData.dataWithContentsOfFile("$folder/$name") ?: return@any false
        data.rangeOfData(bytes(text), 0u, NSMakeRange(0u, data.length)).useContents { length > 0u }
    }

    /** A server on this device that says yes to everything, with no word about caching. */
    private inner class OneAnswerServer {
        private val socket = socket(AF_INET, SOCK_STREAM, 0)
        private val port: Int

        init {
            port = memScoped {
                val address = alloc<sockaddr_in>().apply {
                    sin_family = AF_INET.convert()
                    sin_addr.s_addr = 0x0100007fu // 127.0.0.1
                }
                check(bind(socket, address.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) == 0 && listen(socket, 4) == 0)
                val size = alloc<socklen_tVar>().apply { value = sizeOf<sockaddr_in>().convert() }
                getsockname(socket, address.ptr.reinterpret(), size.ptr)
                (address.sin_port.toInt() and 0xff shl 8) or (address.sin_port.toInt() shr 8)
            }
            NSThread.detachNewThreadWithBlock {
                while (true) {
                    val client = accept(socket, null, null)
                    if (client < 0) break
                    val request = ByteArray(16_384)
                    var read = 0
                    // The body can come after the headers.
                    while ("made-up" !in request.decodeToString(0, read)) {
                        val more = request.usePinned { recv(client, it.addressOf(read), (request.size - read).convert(), 0) }.toInt()
                        if (more <= 0) break
                        read += more
                    }
                    val answer = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 11\r\nConnection: close\r\n\r\n{\"ok\":true}".encodeToByteArray()
                    answer.usePinned { send(client, it.addressOf(0), answer.size.convert(), 0) }
                    close(client)
                }
            }
        }

        fun post(body: String, configuration: NSURLSessionConfiguration) {
            val done = dispatch_semaphore_create(0)
            var failed: String? = "no answer"
            val request = NSMutableURLRequest(uRL = NSURL(string = "http://127.0.0.1:$port/answer/${body.length}")).apply {
                setHTTPMethod("POST")
                setValue("application/json", "Content-Type")
                setHTTPBody(bytes("""{"answer":"$body"}"""))
            }
            NSURLSession.sessionWithConfiguration(configuration).dataTaskWithRequest(request) { _, _, error ->
                failed = error?.localizedDescription
                dispatch_semaphore_signal(done)
            }.resume()
            dispatch_semaphore_wait(done, dispatch_time(DISPATCH_TIME_NOW, 20 * NSEC_PER_SEC.toLong()))
            assertNull(failed)
        }

        fun stop() {
            close(socket)
        }
    }
}
