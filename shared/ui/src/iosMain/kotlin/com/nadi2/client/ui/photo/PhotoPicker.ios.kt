@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.photo

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsImageRendererFormat
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy
import kotlin.math.max
import kotlin.math.min

/** Pictures are shrunk to this longest edge before the crop view, so a 48-megapixel photo never sits in memory. */
private const val MAX_EDGE = 1600.0

@Composable
actual fun rememberPhotoPicker(title: String, onPicked: (ByteArray) -> Unit, onNothing: () -> Unit): PhotoPicker {
    val picked by rememberUpdatedState(onPicked)
    return remember { IosPhotoPicker { picked(it) } }
}

/** iOS has no drag and drop onto the bot form; pictures come from the picker. */
actual fun Modifier.photoDropTarget(onDrop: (ByteArray) -> Unit): Modifier = this

/**
 * The photo library (PHPicker, which needs no permission), the camera when the device has one,
 * and Files. Each hands back the picture as JPEG, upright and at most [MAX_EDGE] points on its
 * longest edge.
 */
private class IosPhotoPicker(private val deliver: (ByteArray) -> Unit) : PhotoPicker {
    override val sources: List<PhotoSource> = buildList {
        add(PhotoSource.LIBRARY)
        if (UIImagePickerController.isSourceTypeAvailable(UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera)) add(PhotoSource.CAMERA)
        add(PhotoSource.FILE)
    }

    /** UIKit holds delegates weakly, so the open picker's delegate is kept here. */
    private var delegate: NSObject? = null

    override fun pick(source: PhotoSource) {
        when (source) {
            PhotoSource.LIBRARY -> library()
            PhotoSource.CAMERA -> camera()
            PhotoSource.FILE -> files()
            PhotoSource.PASTE -> Unit
        }
    }

    private fun library() {
        val configuration = PHPickerConfiguration().apply {
            setFilter(PHPickerFilter.imagesFilter)
            setSelectionLimit(1)
        }
        val picker = PHPickerViewController(configuration)
        val listener = object : NSObject(), PHPickerViewControllerDelegateProtocol {
            override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                picker.dismissViewControllerAnimated(true, null)
                val result = didFinishPicking.firstOrNull() as? PHPickerResult ?: return done()
                result.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data, _ ->
                    val bytes = data?.let { UIImage.imageWithData(it) }?.let(::uprightJpeg)
                    dispatch_async(dispatch_get_main_queue()) {
                        bytes?.let(deliver)
                        done()
                    }
                }
            }
        }
        picker.delegate = listener
        show(picker, listener)
    }

    private fun camera() {
        val picker = UIImagePickerController().apply {
            sourceType = UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
        }
        val listener = object : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
            override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
                val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
                picker.dismissViewControllerAnimated(true, null)
                image?.let(::uprightJpeg)?.let(deliver)
                done()
            }

            override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
                picker.dismissViewControllerAnimated(true, null)
                done()
            }
        }
        picker.delegate = listener
        show(picker, listener)
    }

    private fun files() {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeImage), asCopy = true)
        val listener = object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
                url?.let { NSData.dataWithContentsOfURL(it) }?.let { UIImage.imageWithData(it) }?.let(::uprightJpeg)?.let(deliver)
                done()
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = done()
        }
        picker.delegate = listener
        show(picker, listener)
    }

    private fun show(controller: UIViewController, listener: NSObject) {
        val top = topController() ?: return
        delegate = listener
        top.presentViewController(controller, animated = true, completion = null)
    }

    private fun done() {
        delegate = null
    }
}

/** The controller on top, which can present another. */
private fun topController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return null
    while (true) top = top.presentedViewController ?: return top
}

/** [image] redrawn upright (camera photos carry a rotation) and no larger than [MAX_EDGE], as JPEG. */
private fun uprightJpeg(image: UIImage): ByteArray? {
    val (width, height) = image.size.useContents { width to height }
    if (width <= 0.0 || height <= 0.0) return null
    val scale = min(1.0, MAX_EDGE / max(width, height))
    val format = UIGraphicsImageRendererFormat.defaultFormat().apply { setScale(1.0) }
    val renderer = UIGraphicsImageRenderer(size = CGSizeMake(width * scale, height * scale), format = format)
    val upright = renderer.imageWithActions { image.drawInRect(CGRectMake(0.0, 0.0, width * scale, height * scale)) }
    return UIImageJPEGRepresentation(upright, 0.9)?.toByteArray()
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val out = ByteArray(size)
    if (size > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}
