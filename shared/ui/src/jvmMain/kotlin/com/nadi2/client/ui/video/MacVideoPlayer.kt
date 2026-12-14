package com.nadi2.client.ui.video

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.nadi2.client.ui.files.MacSharePicker
import com.nadi2.client.ui.files.NSPoint
import com.nadi2.client.ui.files.NSRect
import com.nadi2.client.ui.video.MacVideo.cls
import com.nadi2.client.ui.video.MacVideo.send
import com.nadi2.client.ui.video.MacVideo.sel
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.Structure
import java.awt.EventQueue
import kotlin.concurrent.thread
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode

/**
 * AVPlayer, with its picture drawn by Compose: each frame is read from the player's video output,
 * so the app's own controls can lie over it.
 */
internal class MacVideoPlayer(path: String) : VideoPlayer {
    @Volatile private var player: Pointer? = null

    @Volatile private var item: Pointer? = null

    @Volatile private var output: Pointer? = null

    @Volatile private var closed = false

    @Volatile private var speed = 1f

    // Event thread only.
    private var frame by mutableStateOf<Image?>(null)
    private val drawn = ArrayDeque<Image>()

    init {
        MacSharePicker.runOnMain {
            if (closed) return@runOnMain
            val asset = MacVideo.asset(path)
            val made = send(send(cls("AVPlayerItem"), "alloc"), "initWithAsset:", asset) ?: return@runOnMain
            // Turns a phone's video upright, which its frames alone do not say.
            send(cls("AVMutableVideoComposition"), "videoCompositionWithPropertiesOfAsset:", asset)?.let { send(made, "setVideoComposition:", it) }
            val out = send(send(cls("AVPlayerItemVideoOutput"), "alloc"), "initWithPixelBufferAttributes:", MacVideo.bgraAttributes())
            send(made, "addOutput:", out)
            output = out
            item = made
            player = send(send(cls("AVPlayer"), "alloc"), "initWithPlayerItem:", made)
        }
        thread(isDaemon = true, name = "video frames") {
            while (!closed) {
                MacVideo.pool { readFrame() }
                Thread.sleep(FRAME_MS)
            }
            // After the last read, as this thread uses them.
            MacSharePicker.runOnMain {
                send(player, "pause")
                for (it in listOf(player, output, item)) send(it, "release")
                player = null
                output = null
                item = null
            }
        }
    }

    override val durationMillis: Long get() = item?.let { MacVideo.pool { MacVideo.time(it, "duration").millis } } ?: 0
    override val positionMillis: Long get() = player?.let { MacVideo.pool { MacVideo.time(it, "currentTime").millis } } ?: 0
    override val playing: Boolean get() = player?.let { Pointer.nativeValue(send(it, "timeControlStatus")) != 0L } ?: false
    override val failed: Boolean get() = item?.let { Pointer.nativeValue(send(it, "status")) == STATUS_FAILED } ?: false
    override val aspect: Float get() = frame?.let { it.width.toFloat() / it.height } ?: 0f

    override fun play() = onPlayer { send(it, "play") }

    override fun pause() = onPlayer { send(it, "pause") }

    override fun seek(millis: Long) = onPlayer {
        MacVideo.o.objc_msgSend(it, sel("seekToTime:toleranceBefore:toleranceAfter:"), CMTime.ByValue(millis, 1000), CMTime.ByValue(0, 1), CMTime.ByValue(0, 1))
    }

    override fun setMuted(muted: Boolean) = onPlayer { MacVideo.o.objc_msgSend(it, sel("setMuted:"), if (muted) 1 else 0) }

    override fun setSpeed(speed: Float) {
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
            drawIntoCanvas {
                it.nativeCanvas.drawImageRect(image, Rect.makeWH(image.width.toFloat(), image.height.toFloat()), Rect.makeWH(size.width, size.height), SamplingMode.LINEAR, null, true)
            }
        }
    }

    private fun onPlayer(work: (Pointer) -> Unit) {
        MacSharePicker.runOnMain { player?.takeIf { !closed }?.let(work) }
    }

    private fun readFrame() {
        val out = output ?: return
        val now = MacVideo.timeAt(out, MacVideo.quartz.CACurrentMediaTime())
        if (Pointer.nativeValue(MacVideo.o.objc_msgSend(out, sel("hasNewPixelBufferForItemTime:"), now)) and 0xff == 0L) return
        val buffer = MacVideo.o.objc_msgSend(out, sel("copyPixelBufferForItemTime:itemTimeForDisplay:"), now, null) ?: return
        val image = MacVideo.image(buffer)
        EventQueue.invokeLater {
            if (closed) return@invokeLater image.close()
            frame = image
            // The one before may still be on its way to the screen; those before it are not.
            drawn.addLast(image)
            while (drawn.size > KEPT_FRAMES) drawn.removeFirst().close()
        }
    }

    private companion object {
        const val FRAME_MS = 12L
        const val KEPT_FRAMES = 3
        const val STATUS_FAILED = 2L
    }
}

/** The parts of macOS's video frameworks the app uses, through JNA. */
internal object MacVideo {
    /** On a Mac with Apple silicon, whose calling convention these calls follow. */
    val available: Boolean by lazy {
        MacSharePicker.available && System.getProperty("os.arch") == "aarch64" &&
            runCatching { NativeLibrary.getInstance("AVFoundation"); cls("AVPlayerItemVideoOutput") != null && cls("AVMutableVideoComposition") != null }.getOrDefault(false)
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

    fun asset(path: String): Pointer? = o.objc_msgSend(cls("AVURLAsset"), sel("URLAssetWithURL:options:"), send(cls("NSURL"), "fileURLWithPath:", string(path)), null)

    /** Asks for frames as Skia reads them: `kCVPixelBufferPixelFormatTypeKey` set to BGRA. */
    fun bgraAttributes(): Pointer? = o.objc_msgSend(cls("NSDictionary"), sel("dictionaryWithObject:forKey:"), o.objc_msgSend(cls("NSNumber"), sel("numberWithInt:"), BGRA), string("PixelFormatType"))

    /** [buffer]'s picture. Lets go of [buffer]. */
    fun image(buffer: Pointer): Image {
        video.CVPixelBufferLockBaseAddress(buffer, 1)
        try {
            val width = video.CVPixelBufferGetWidth(buffer).toInt()
            val height = video.CVPixelBufferGetHeight(buffer).toInt()
            val row = video.CVPixelBufferGetBytesPerRow(buffer).toInt()
            return picture(video.CVPixelBufferGetBaseAddress(buffer).getByteArray(0, row * height), width, height, row)
        } finally {
            video.CVPixelBufferUnlockBaseAddress(buffer, 1)
            video.CVPixelBufferRelease(buffer)
        }
    }

    private fun picture(bytes: ByteArray, width: Int, height: Int, row: Int) = Image.makeRaster(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), bytes, row)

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
        VideoPoster(picture.toComposeImageBitmap(), time(asset, "duration").millis)
    }

    /** A CGImage's picture. */
    fun picture(image: Pointer): Image {
        val width = graphics.CGImageGetWidth(image).toInt()
        val height = graphics.CGImageGetHeight(image).toInt()
        val row = width * 4
        val pixels = Memory(row.toLong() * height).apply { clear() }
        val space = graphics.CGColorSpaceCreateDeviceRGB()
        val context = graphics.CGBitmapContextCreate(pixels, width.toLong(), height.toLong(), 8, row.toLong(), space, BGRA_BITMAP)
        graphics.CGContextDrawImage(context, NSRect.ByValue(0.0, 0.0, width.toDouble(), height.toDouble()), image)
        graphics.CGContextRelease(context)
        graphics.CGColorSpaceRelease(space)
        return picture(pixels.getByteArray(0, row * height), width, height, row)
    }

    private fun string(value: String): Pointer? {
        val utf8 = value.encodeToByteArray()
        val chars = Memory(utf8.size + 1L).apply {
            write(0, utf8, 0, utf8.size)
            setByte(utf8.size.toLong(), 0)
        }
        return send(cls("NSString"), "stringWithUTF8String:", chars)
    }

    private const val POSTER_EDGE = 960.0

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
