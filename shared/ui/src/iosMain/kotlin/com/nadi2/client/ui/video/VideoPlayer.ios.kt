@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import com.nadi2.client.ui.files.namedCopy
import com.nadi2.client.ui.photo.decodePhoto
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFoundation.AVAssetImageGenerator
import platform.AVFoundation.AVLayerVideoGravityResizeAspect
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItemStatusFailed
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.AVPlayerTimeControlStatusPaused
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.currentItem
import platform.AVFoundation.currentTime
import platform.AVFoundation.defaultRate
import platform.AVFoundation.duration
import platform.AVFoundation.muted
import platform.AVFoundation.pause
import platform.AVFoundation.play
import platform.AVFoundation.presentationSize
import platform.AVFoundation.rate
import platform.AVFoundation.seekToTime
import platform.AVFoundation.timeControlStatus
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectZero
import platform.CoreMedia.CMTime
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreMedia.CMTimeMake
import platform.CoreMedia.kCMTimeZero
import platform.Foundation.NSURL
import platform.QuartzCore.CATransaction
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIInterfaceOrientationMaskLandscapeRight
import platform.UIKit.UIInterfaceOrientationMaskPortrait
import platform.UIKit.UIView
import platform.UIKit.UIWindowScene
import platform.UIKit.UIWindowSceneGeometryPreferencesIOS
import platform.posix.memcpy

actual val videoPlaybackAvailable: Boolean = true

private fun millis(time: kotlinx.cinterop.CValue<CMTime>): Long = CMTimeGetSeconds(time).takeIf { it.isFinite() && it > 0 }?.let { (it * 1000).toLong() } ?: 0

actual suspend fun videoPoster(path: String, name: String): VideoPoster? = withContext(Dispatchers.IO) {
    // The stored file is named by its id alone, and the system tells a video by its file name.
    val url = namedCopy(path, name) ?: return@withContext null
    val asset = AVURLAsset(uRL = url, options = null)
    val generator = AVAssetImageGenerator(asset).apply {
        appliesPreferredTrackTransform = true
        setMaximumSize(platform.CoreGraphics.CGSizeMake(960.0, 960.0))
    }
    val image = generator.copyCGImageAtTime(kCMTimeZero.readValue(), null, null) ?: return@withContext null
    val jpeg = UIImageJPEGRepresentation(UIImage.imageWithCGImage(image), 0.85)
    CGImageRelease(image)
    jpeg ?: return@withContext null
    val bytes = ByteArray(jpeg.length.toInt())
    if (bytes.isEmpty()) return@withContext null
    bytes.usePinned { memcpy(it.addressOf(0), jpeg.bytes, jpeg.length) }
    decodePhoto(bytes)?.let { VideoPoster(it, millis(asset.duration)) }
}

actual fun videoPlayer(path: String, name: String): VideoPlayer = IosVideoPlayer(namedCopy(path, name) ?: NSURL.fileURLWithPath(path))

private class IosVideoPlayer(url: NSURL) : VideoPlayer {
    private val player = AVPlayer(uRL = url)
    private val view = PlayerView(player)

    init {
        // Sound plays with the phone's switch on silent, as in other video players.
        AVAudioSession.sharedInstance().setCategory(AVAudioSessionCategoryPlayback, null)
    }

    override val durationMillis: Long get() = player.currentItem?.duration?.let(::millis) ?: 0
    override val positionMillis: Long get() = millis(player.currentTime())
    override val playing: Boolean get() = player.timeControlStatus != AVPlayerTimeControlStatusPaused
    override val failed: Boolean get() = player.currentItem?.status == AVPlayerItemStatusFailed
    override val aspect: Float get() = player.currentItem?.presentationSize?.useContents { if (height > 0) (width / height).toFloat() else 0f } ?: 0f

    override fun play() = player.play()

    override fun pause() = player.pause()

    override fun seek(millis: Long) = player.seekToTime(CMTimeMake(millis, 1000), kCMTimeZero.readValue(), kCMTimeZero.readValue())

    override fun setMuted(muted: Boolean) {
        player.muted = muted
    }

    override fun setSpeed(speed: Float) {
        player.defaultRate = speed
        if (playing) player.rate = speed
    }

    override fun close() = player.pause()

    @Composable
    override fun Picture(modifier: Modifier) {
        // Compose hears the taps: the picture itself has nothing to press.
        UIKitView(factory = { view }, modifier = modifier, properties = UIKitInteropProperties(interactionMode = null, isNativeAccessibilityEnabled = false))
    }
}

/** A view whose one layer plays [player]'s picture, kept at the view's size. */
private class PlayerView(player: AVPlayer) : UIView(CGRectZero.readValue()) {
    private val picture = AVPlayerLayer.playerLayerWithPlayer(player).apply { videoGravity = AVLayerVideoGravityResizeAspect }

    init {
        backgroundColor = UIColor.blackColor
        layer.addSublayer(picture)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        picture.frame = bounds
        CATransaction.commit()
    }
}

@Composable
actual fun WholeScreen(wide: Boolean) {
    DisposableEffect(wide) {
        if (wide) turn(UIInterfaceOrientationMaskLandscapeRight)
        onDispose { if (wide) turn(UIInterfaceOrientationMaskPortrait) }
    }
}

private fun turn(to: ULong) {
    val scene = UIApplication.sharedApplication.keyWindow?.windowScene as? UIWindowScene ?: return
    scene.requestGeometryUpdateWithPreferences(UIWindowSceneGeometryPreferencesIOS(interfaceOrientations = to), errorHandler = null)
}
