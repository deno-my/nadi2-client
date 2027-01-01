package com.nadi2.client.ui.phone

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.Density
import com.nadi2.client.core.Nadi2Error
import com.nadi2.client.core.Nadi2Result
import com.nadi2.client.data.auth.KeychainSecureStore
import com.nadi2.client.data.auth.SessionTokenStore
import com.nadi2.client.data.prefs.UserDefaultsLocalPreferences
import com.nadi2.client.data.siri.SiriSession
import com.nadi2.client.data.watch.WatchNotice
import com.nadi2.client.data.watch.WatchRelay
import com.nadi2.client.ui.SPACE_KEY
import com.nadi2.client.ui.defaultConfig
import com.nadi2.client.ui.photo.BotPhotos
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.posix.memcpy

/**
 * The Apple Watch's way into the app's session, for `WatchLink.swift`. Like Siri, it also works while
 * iOS runs the app in the background with no window.
 */
@OptIn(ExperimentalUuidApi::class, ExperimentalForeignApi::class, BetaInteropApi::class)
object WatchBridge {
    // One request at a time uses the relay's own state; they only wait beside each other.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    private val session by lazy { SiriSession(SessionTokenStore(KeychainSecureStore()), defaultConfig(), { UserDefaultsLocalPreferences().string(SPACE_KEY)?.ifEmpty { null } }) }
    private val photos = BotPhotos { path -> session.transport(null)?.bytes(path) ?: Nadi2Result.Failure(Nadi2Error.Unauthorized()) }
    private val relay by lazy { WatchRelay(session, WatchDrawings(photos, Dispatchers.Main, ::drawn, ::encoded), ::language) }
    private var leave: ((WatchNotice) -> Unit)? = null
    private var telling: Job? = null
    private var roster = Uuid.random().toString()

    /** [leave] is called with what to leave for the Watch, now and after each change. */
    fun start(leave: (WatchNotice) -> Unit) {
        this.leave = leave
        tell()
    }

    /** Answers a request of the Watch's. [done] may be called on any thread. */
    fun handle(message: NSData, done: (NSData) -> Unit) {
        scope.launch { done(relay.handle(message.copied()).data()) }
    }

    /** iOS is about to put the app to sleep: what only waits for news ends. */
    fun endWait() {
        scope.launch { relay.endWait() }
    }

    /** The chats, or the Space that shows, changed. */
    internal fun chatsChanged() {
        roster = Uuid.random().toString()
        tell()
    }

    /** Somebody signed out. A Watch that waits for news of a chat hears it at once. */
    internal fun signedOut() {
        endWait()
        tell()
    }

    private fun tell() {
        // Changes come in bursts, and the Watch reads only the last.
        telling?.cancel()
        telling = scope.launch {
            delay(TOGETHER)
            leave?.invoke(relay.context(roster, Uuid.random().toString()))
        }
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun drawn(pixels: Int, content: @androidx.compose.runtime.Composable () -> Unit): androidx.compose.ui.graphics.ImageBitmap? {
        val scene = ImageComposeScene(pixels, pixels, Density(WatchDrawings.DENSITY)) { content() }
        return try {
            scene.render().toComposeImageBitmap()
        } finally {
            scene.close()
        }
    }

    private fun encoded(image: androidx.compose.ui.graphics.ImageBitmap, png: Boolean): ByteArray? =
        Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(if (png) EncodedImageFormat.PNG else EncodedImageFormat.JPEG, JPEG_QUALITY)?.bytes

    /** The one chosen in the app, which it keeps here, or else the iPhone's. */
    private fun language(): String? = (NSUserDefaults.standardUserDefaults.stringArrayForKey("AppleLanguages")?.firstOrNull() as? String)?.substringBefore('-')

    private fun NSData.copied() = ByteArray(length.toInt()).also { copy -> if (copy.isNotEmpty()) copy.usePinned { memcpy(it.addressOf(0), bytes, length) } }

    private fun ByteArray.data(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

    private const val TOGETHER = 400L
    private const val JPEG_QUALITY = 85
}
