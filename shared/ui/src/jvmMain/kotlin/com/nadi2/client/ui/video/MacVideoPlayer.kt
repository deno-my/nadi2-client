package com.nadi2.client.ui.video

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.NSPoint
import com.nadi2.client.ui.files.NSRect
import com.nadi2.client.ui.video.MacVideo.cls
import com.nadi2.client.ui.video.MacVideo.sel
import com.nadi2.client.ui.video.MacVideo.send
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.awt.EventQueue
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.impl.use

/**
 * AVPlayer, with its picture drawn by Compose: each frame is read from the player's video output,
 * so the app's own controls can lie over it.
 *
 * Nothing here may raise an Objective-C exception: one cannot pass back through JNA and the JVM,
 * so it would end the app. The video is looked at first, off the main thread, and the player is
 * made only for one with a picture AVFoundation can read; another is [failed]. Only messages that
 * do not raise for the values given are sent. A phone's video is turned upright as it is drawn,
 * from its track's transform, rather than with a video composition, which raises for a video
 * without a picture it can read.
 */
internal class MacVideoPlayer(path: String) : VideoPlayer {
    @Volatile private var player: Pointer? = null

    @Volatile private var item: Pointer? = null

    @Volatile private var output: Pointer? = null

    @Volatile private var closed = false

    @Volatile private var speed = 1f

    /** No picture AVFoundation can read, so there is no player. */
    @Volatile private var unplayable = false

    /** Quarter turns, clockwise, that stand the frames upright. */
    @Volatile private var turns = 0

    /** What was asked before the player was made, done in order once it is. Main thread only. */
    private val waiting = mutableListOf<(Pointer) -> Unit>()

    /** The longest edge frames are asked for at, in pixels: what shows them, as a 4K frame alone takes 33 MB. */
    @Volatile private var edge = FIRST_EDGE

    /** The edge [output] gives; 0 for the video's own size. */
    private var outputEdge = 0

    /** When [edge] last changed, so that dragging a window's corner does not make an output each time. */
    @Volatile private var edgeChanged = 0L

    @Volatile private var track: VideoTrack? = null

    // Event thread only.
    private var frame by mutableStateOf<Image?>(null)

    init {
        thread(isDaemon = true, name = "video frames") {
            val track = runCatching { MacVideo.pool { MacVideo.videoTrack(path) } }.getOrNull()
            if (track == null) {
                unplayable = true
                MacSharePicker.runOnMain { waiting.clear() }
                return@thread
            }
            this.track = track
            turns = track.turns
            MacSharePicker.runOnMain { make(path) }
            while (!closed) {
                MacVideo.pool { readFrame() }
                fitOutput()
                Thread.sleep(FRAME_MS)
            }
            EventQueue.invokeLater { show(null) }
            // After the last read, as this thread uses them.
            MacSharePicker.runOnMain {
                waiting.clear()
                send(player, "pause")
                for (it in listOf(player, output, item)) send(it, "release")
                player = null
                output = null
                item = null
            }
        }
    }

    /** Main thread. */
    private fun make(path: String) {
        if (closed) return
        val asset = MacVideo.asset(path)
        val playerItem = send(send(cls("AVPlayerItem"), "alloc"), "initWithAsset:", asset) ?: return
        output = addOutput(playerItem)
        item = playerItem
        val made = send(send(cls("AVPlayer"), "alloc"), "initWithPlayerItem:", playerItem) ?: return
        player = made
        for (work in waiting) work(made)
        waiting.clear()
    }

    /** Main thread. */
    private fun addOutput(to: Pointer): Pointer? {
        val size = track?.fitting(edge)
        outputEdge = if (size == null) 0 else edge
        return send(send(cls("AVPlayerItemVideoOutput"), "alloc"), "initWithPixelBufferAttributes:", MacVideo.bgraAttributes(size)).also { send(to, "addOutput:", it) }
    }

    /** Asks for larger or smaller frames once they have been shown at another size for a moment, as in full screen. Frame thread. */
    private fun fitOutput() {
        val old = output ?: return
        val given = if (outputEdge > 0) outputEdge else track?.longest ?: return
        val wanted = edge.coerceAtMost(track?.longest ?: return)
        if (wanted <= given * LARGER && wanted >= given * SMALLER || System.nanoTime() - edgeChanged < EDGE_RESTS_NS) return
        // Waits until it is done, however busy the main thread is, so that no frame is read from the one let go.
        val done = CountDownLatch(1)
        val queued = MacSharePicker.runOnMain {
            try {
                val playing = item
                if (!closed && playing != null) {
                    send(playing, "removeOutput:", old)
                    output = addOutput(playing)
                    send(old, "release")
                    // A new output has no frame of a paused video until it is asked to go to one.
                    if (!this.playing) seek(positionMillis)
                }
            } finally {
                done.countDown()
            }
        }
        if (queued) done.await()
    }

    override val durationMillis: Long get() = item?.let { MacVideo.pool { MacVideo.time(it, "duration").millis } } ?: 0
    override val positionMillis: Long get() = player?.let { MacVideo.pool { MacVideo.time(it, "currentTime").millis } } ?: 0
    override val playing: Boolean get() = player?.let { Pointer.nativeValue(send(it, "timeControlStatus")) != 0L } ?: false
    override val failed: Boolean get() = unplayable || item?.let { Pointer.nativeValue(send(it, "status")) == STATUS_FAILED } ?: false
    // The video's own, as a smaller frame's sides are rounded.
    override val aspect: Float get() = if (frame == null) 0f else track?.let { (if (turns % 2 == 0) it.width / it.height else it.height / it.width).toFloat() } ?: 0f

    override fun play() = onPlayer { send(it, "play") }

    override fun pause() = onPlayer { send(it, "pause") }

    // A valid time and tolerances of zero, as an invalid time raises.
    override fun seek(millis: Long) = onPlayer {
        MacVideo.o.objc_msgSend(it, sel("seekToTime:toleranceBefore:toleranceAfter:"), CMTime.ByValue(millis.coerceAtLeast(0), 1000), CMTime.ByValue(0, 1), CMTime.ByValue(0, 1))
    }

    override fun setMuted(muted: Boolean) = onPlayer { MacVideo.o.objc_msgSend(it, sel("setMuted:"), if (muted) 1 else 0) }

    override fun setSpeed(speed: Float) {
        // Only forwards: a rate the item cannot play at would raise.
        if (!(speed > 0f && speed.isFinite())) return
        this.speed = speed
        onPlayer {
            MacVideo.o.objc_msgSend(it, sel("setDefaultRate:"), speed)
            if (playing) MacVideo.o.objc_msgSend(it, sel("setRate:"), speed)
        }
    }

    override fun close() {
        closed = true
    }

    @Composable
    override fun Picture(modifier: Modifier) {
        Canvas(modifier) {
            val image = frame ?: return@Canvas
            val quarter = turns
            showAt(kotlin.math.ceil(size.maxDimension).toInt())
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                // Turned about the middle; a quarter turn draws the frame into the box's height by its width.
                val (w, h) = if (quarter % 2 == 0) size.width to size.height else size.height to size.width
                canvas.save()
                canvas.translate(size.width / 2, size.height / 2)
                canvas.rotate(90f * quarter)
                canvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeXYWH(-w / 2, -h / 2, w, h), SamplingMode.LINEAR, null, true)
                canvas.restore()
            }
        }
    }

    /** The frame on the screen, for tests. */
    internal val shownFrame: Image? get() = frame

    /** Says the picture's longest edge is [pixels] on the screen, so frames need be no larger. */
    internal fun showAt(pixels: Int) {
        if (pixels <= 0 || pixels == edge) return
        edge = pixels
        edgeChanged = System.nanoTime()
    }

    private fun onPlayer(work: (Pointer) -> Unit) {
        MacSharePicker.runOnMain {
            if (closed || unplayable) return@runOnMain
            val made = player
            if (made != null) work(made) else waiting += work
        }
    }

    private fun readFrame() {
        val out = output ?: return
        val now = MacVideo.timeAt(out, MacVideo.quartz.CACurrentMediaTime())
        if (Pointer.nativeValue(MacVideo.o.objc_msgSend(out, sel("hasNewPixelBufferForItemTime:"), now)) and 0xff == 0L) return
        val buffer = MacVideo.o.objc_msgSend(out, sel("copyPixelBufferForItemTime:itemTimeForDisplay:"), now, null) ?: return
        val image = MacVideo.image(buffer)
        EventQueue.invokeLater {
            if (closed) image.close() else show(image)
        }
    }

    /** Event thread. What was recorded with the frame before keeps its pixels until it is off the screen. */
    private fun show(image: Image?) {
        val before = frame
        frame = image
        before?.close()
    }

    private companion object {
        const val FRAME_MS = 12L

        /** Enough for a video in a window, until it has been drawn. */
        const val FIRST_EDGE = 1280

        /** How much larger or smaller than the frames a video is shown before others are asked for. */
        const val LARGER = 1.05
        const val SMALLER = 0.6
        const val EDGE_RESTS_NS = 300_000_000L
        const val STATUS_FAILED = 2L
    }
}

/** The parts of macOS's video frameworks the app uses, through JNA. */
internal object MacVideo {
    /** On a Mac with Apple silicon, whose calling convention these calls follow. */
    val available: Boolean by lazy {
        MacSharePicker.available && System.getProperty("os.arch") == "aarch64" &&
            runCatching { NativeLibrary.getInstance("AVFoundation"); cls("AVPlayerItemVideoOutput") != null }.getOrDefault(false)
    }

    init {
        // A Pixmap does not load Skia itself, and a frame can be the first of it that is used.
        org.jetbrains.skia.impl.Library.staticLoad()
    }

    val o: VideoObjC by lazy { Native.load("objc", VideoObjC::class.java) }
    val quartz: Quartz by lazy { Native.load("QuartzCore", Quartz::class.java) }
    private val video: CoreVideo by lazy { Native.load("CoreVideo", CoreVideo::class.java) }
    private val graphics: CoreGraphics by lazy { Native.load("CoreGraphics", CoreGraphics::class.java) }
    private val messages by lazy { NativeLibrary.getInstance("objc").getFunction("objc_msgSend") }

    fun sel(name: String): Pointer = o.sel_registerName(name)

    fun cls(name: String): Pointer? = o.objc_getClass(name)

    fun send(receiver: Pointer?, selector: String): Pointer? = o.objc_msgSend(receiver, sel(selector))

    fun send(receiver: Pointer?, selector: String, argument: Pointer?): Pointer? = o.objc_msgSend(receiver, sel(selector), argument)

    /** Messages that answer a time. JNA overloads cannot differ by what they return alone. */
    fun time(receiver: Pointer, selector: String): CMTime.ByValue = messages.invoke(CMTime.ByValue::class.java, arrayOf(receiver, sel(selector))) as CMTime.ByValue

    fun timeAt(output: Pointer, host: Double): CMTime.ByValue = messages.invoke(CMTime.ByValue::class.java, arrayOf(output, sel("itemTimeForHostTime:"), host)) as CMTime.ByValue

    /** Runs [work] and lets go of what it was lent, as this is no thread of AppKit's. */
    fun <T> pool(work: () -> T): T {
        val pool = o.objc_autoreleasePoolPush()
        try {
            return work()
        } finally {
            o.objc_autoreleasePoolPop(pool)
        }
    }

    /**
     * The first video track of the file at [path], or null when AVFoundation cannot play it as a
     * video: it is missing, cut short, not a video, in a format it does not read, or sound alone.
     * Reads the file; call it off the main thread, in a [pool].
     */
    fun videoTrack(path: String): VideoTrack? {
        if (!java.io.File(path).isFile) return null
        val asset = asset(path) ?: return null
        if (Pointer.nativeValue(send(asset, "isPlayable")) and 0xff == 0L) return null
        val tracks = send(asset, "tracksWithMediaType:", string(MEDIA_TYPE_VIDEO)) ?: return null
        val track = send(tracks, "firstObject") ?: return null
        val size = messages.invoke(NSPoint.ByValue::class.java, arrayOf(track, sel("naturalSize"))) as NSPoint.ByValue
        if (!(size.x > 0 && size.y > 0)) return null
        val turn = messages.invoke(AffineTransform.ByValue::class.java, arrayOf(track, sel("preferredTransform"))) as AffineTransform.ByValue
        return VideoTrack(size.x, size.y, quarterTurns(turn.a, turn.b))
    }

    fun asset(path: String): Pointer? = o.objc_msgSend(cls("AVURLAsset"), sel("URLAssetWithURL:options:"), url(path), null)

    /** Asks for frames as Skia reads them, `kCVPixelBufferPixelFormatTypeKey` set to BGRA, and at [size] when given. */
    fun bgraAttributes(size: FrameSize? = null): Pointer? {
        val wanted = send(send(cls("NSMutableDictionary"), "dictionary"), "self")
        fun set(key: String, value: Int) = o.objc_msgSend(wanted, sel("setObject:forKey:"), o.objc_msgSend(cls("NSNumber"), sel("numberWithInt:"), value), string(key))
        set("PixelFormatType", BGRA)
        if (size != null) {
            set("Width", size.width)
            set("Height", size.height)
        }
        return wanted
    }

    /** [buffer]'s picture, copied once, outside Java's memory. Lets go of [buffer]. */
    fun image(buffer: Pointer): Image {
        video.CVPixelBufferLockBaseAddress(buffer, 1)
        try {
            val width = video.CVPixelBufferGetWidth(buffer).toInt()
            val height = video.CVPixelBufferGetHeight(buffer).toInt()
            val row = video.CVPixelBufferGetBytesPerRow(buffer).toInt()
            val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
            return Pixmap.make(info, Pointer.nativeValue(video.CVPixelBufferGetBaseAddress(buffer)), row).use { pixels ->
                // An image of a pixmap only points at its pixels, which go with the buffer, while the screen may still
                // be drawing them: they are copied to a bitmap, which the image made of it shares and keeps.
                Image.makeFromPixmap(pixels).use { lent ->
                    Bitmap().use { own ->
                        own.allocPixels(info)
                        check(lent.readPixels(null, own, 0, 0, false)) { "The frame could not be read." }
                        Image.makeFromBitmap(own.setImmutable())
                    }
                }
            }
        } finally {
            video.CVPixelBufferUnlockBaseAddress(buffer, 1)
            video.CVPixelBufferRelease(buffer)
        }
    }

    fun poster(path: String): VideoPoster? = pool {
        val asset = asset(path) ?: return@pool null
        val generator = send(send(cls("AVAssetImageGenerator"), "alloc"), "initWithAsset:", asset) ?: return@pool null
        o.objc_msgSend(generator, sel("setAppliesPreferredTrackTransform:"), 1)
        o.objc_msgSend(generator, sel("setMaximumSize:"), NSPoint.ByValue(POSTER_EDGE, POSTER_EDGE))
        val image = o.objc_msgSend(generator, sel("copyCGImageAtTime:actualTime:error:"), CMTime.ByValue(0, 1), null, null)
        send(generator, "release")
        image ?: return@pool null
        val picture = picture(image)
        graphics.CGImageRelease(image)
        VideoPoster(picture, time(asset, "duration").millis)
    }

    /** A CGImage's picture. */
    fun picture(image: Pointer): ImageBitmap {
        val width = graphics.CGImageGetWidth(image).toInt()
        val height = graphics.CGImageGetHeight(image).toInt()
        val row = width * 4
        val bitmap = Bitmap().apply {
            allocPixels(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), row)
            erase(0)
        }
        val pixels = bitmap.peekPixels()!!.use { Pointer(it.addr) }
        val space = graphics.CGColorSpaceCreateDeviceRGB()
        val context = graphics.CGBitmapContextCreate(pixels, width.toLong(), height.toLong(), 8, row.toLong(), space, BGRA_BITMAP)
        graphics.CGContextDrawImage(context, NSRect.ByValue(0.0, 0.0, width.toDouble(), height.toDouble()), image)
        graphics.CGContextRelease(context)
        graphics.CGColorSpaceRelease(space)
        return bitmap.setImmutable().asComposeImageBitmap()
    }

    fun number(receiver: Pointer, selector: String): Double = messages.invoke(Double::class.javaObjectType, arrayOf(receiver, sel(selector))) as Double

    fun url(path: String): Pointer? = send(cls("NSURL"), "fileURLWithPath:", string(path))

    internal fun string(value: String): Pointer? {
        val utf8 = value.encodeToByteArray()
        val chars = Memory(utf8.size + 1L).apply {
            write(0, utf8, 0, utf8.size)
            setByte(utf8.size.toLong(), 0)
        }
        return send(cls("NSString"), "stringWithUTF8String:", chars)
    }

    private const val POSTER_EDGE = 960.0

    /** `AVMediaTypeVideo`. */
    private const val MEDIA_TYPE_VIDEO = "vide"

    /** `kCVPixelFormatType_32BGRA`. */
    private const val BGRA = 0x42475241

    /** `kCGImageAlphaPremultipliedFirst | kCGBitmapByteOrder32Little`. */
    private const val BGRA_BITMAP = 0x2002

    /** objc_msgSend, declared once per shape used here: each is a fixed call, as arm64 needs. */
    @Suppress("FunctionName")
    internal interface VideoObjC : Library {
        fun objc_getClass(name: String): Pointer?
        fun sel_registerName(name: String): Pointer
        fun objc_autoreleasePoolPush(): Pointer?
        fun objc_autoreleasePoolPop(pool: Pointer?)
        fun objc_msgSend(receiver: Pointer?, selector: Pointer): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, argument: Pointer?): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, a: Pointer?, b: Pointer?): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, number: Int): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, number: Float): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, size: NSPoint.ByValue): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, time: CMTime.ByValue): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, time: CMTime.ByValue, a: Pointer?): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, time: CMTime.ByValue, a: Pointer?, b: Pointer?): Pointer?
        fun objc_msgSend(receiver: Pointer?, selector: Pointer, time: CMTime.ByValue, before: CMTime.ByValue, after: CMTime.ByValue): Pointer?
    }

    @Suppress("FunctionName")
    internal interface Quartz : Library {
        fun CACurrentMediaTime(): Double
    }

    @Suppress("FunctionName")
    internal interface CoreVideo : Library {
        fun CVPixelBufferLockBaseAddress(buffer: Pointer, flags: Long): Int
        fun CVPixelBufferUnlockBaseAddress(buffer: Pointer, flags: Long): Int
        fun CVPixelBufferGetBaseAddress(buffer: Pointer): Pointer
        fun CVPixelBufferGetWidth(buffer: Pointer): Long
        fun CVPixelBufferGetHeight(buffer: Pointer): Long
        fun CVPixelBufferGetBytesPerRow(buffer: Pointer): Long
        fun CVPixelBufferRelease(buffer: Pointer)
    }

    @Suppress("FunctionName")
    internal interface CoreGraphics : Library {
        fun CGImageGetWidth(image: Pointer): Long
        fun CGImageGetHeight(image: Pointer): Long
        fun CGImageRelease(image: Pointer)
        fun CGColorSpaceCreateDeviceRGB(): Pointer?
        fun CGColorSpaceRelease(space: Pointer?)
        fun CGBitmapContextCreate(data: Pointer, width: Long, height: Long, bits: Long, row: Long, space: Pointer?, info: Int): Pointer?
        fun CGContextDrawImage(context: Pointer?, rect: NSRect.ByValue, image: Pointer)
        fun CGContextRelease(context: Pointer?)
    }
}

/** A video track: its frames' size, and the quarter turns that stand them upright. */
internal data class VideoTrack(val width: Double, val height: Double, val turns: Int) {
    val longest: Int get() = kotlin.math.ceil(maxOf(width, height)).toInt()

    /** The frames' size with their longest edge at most [edge], in even numbers; null when the video is no larger. */
    fun fitting(edge: Int): FrameSize? {
        if (edge <= 0 || longest <= edge) return null
        fun even(side: Double) = (kotlin.math.round(side * edge / longest / 2).toInt() * 2).coerceAtLeast(2)
        return FrameSize(even(width), even(height))
    }
}

internal data class FrameSize(val width: Int, val height: Int)

/**
 * The quarter turns, clockwise on the screen, of a track's preferred transform whose first column
 * is ([a], [b]): 1 for a phone held upright. A turn that is not a quarter is rounded to one.
 */
internal fun quarterTurns(a: Double, b: Double): Int {
    if (a == 0.0 && b == 0.0) return 0
    val quarters = kotlin.math.round(kotlin.math.atan2(b, a) / (kotlin.math.PI / 2)).toInt()
    return ((quarters % 4) + 4) % 4
}

/** CGAffineTransform, six doubles in a row. */
@Structure.FieldOrder("a", "b", "c", "d", "tx", "ty")
internal open class AffineTransform(
    @JvmField var a: Double = 0.0,
    @JvmField var b: Double = 0.0,
    @JvmField var c: Double = 0.0,
    @JvmField var d: Double = 0.0,
    @JvmField var tx: Double = 0.0,
    @JvmField var ty: Double = 0.0,
) : Structure() {
    class ByValue : AffineTransform(), Structure.ByValue
}

/** CMTime: [value] in units of one [timescale]th of a second, valid when [flags] has 1. */
@Structure.FieldOrder("value", "timescale", "flags", "epoch")
internal open class CMTime(@JvmField var value: Long = 0, @JvmField var timescale: Int = 0, @JvmField var flags: Int = 0, @JvmField var epoch: Long = 0) : Structure() {
    class ByValue(value: Long = 0, timescale: Int = 0) : CMTime(value, timescale, 1), Structure.ByValue

    /** In milliseconds; 0 while not known. */
    val millis: Long get() = if (flags and KNOWN == 1 && timescale > 0) (value * 1000.0 / timescale).toLong().coerceAtLeast(0) else 0

    private companion object {
        /** Valid, and none of infinite or indefinite. */
        const val KNOWN = 0b11101
    }
}
