@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import com.nadi2.client.ui.photo.decodePhoto
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSNumber
import platform.Foundation.numberWithDouble
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior
import platform.UIKit.UIWindow
import platform.UIKit.accessibilityElementsHidden
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKSnapshotConfiguration
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject
import platform.posix.memcpy

@Composable
internal actual fun rememberPlatformHiddenWebs(): HiddenWebs? = remember { IosHiddenWebs }

private object IosHiddenWebs : HiddenWebs {
    override suspend fun <T> open(html: String, width: Float, height: Float, density: Float, talk: WebTalk?, work: suspend (PreviewWeb) -> T): T? {
        val window = UIApplication.sharedApplication.keyWindow ?: return null
        val web = IosPreviewWeb(window, html, width, height, talk)
        try {
            return work(web)
        } finally {
            web.close()
        }
    }
}

/**
 * A web view behind the app's own view, as one outside a window does not draw. It starts under the
 * status bar: iOS blurs the top of what scrolls behind that, and the blur would be in the picture.
 */
private class IosPreviewWeb(window: UIWindow, html: String, private var width: Float, height: Float, talk: WebTalk?) : PreviewWeb {
    private val top = window.safeAreaInsets.useContents { top }

    // The web view holds its delegate weakly.
    private val stay = StaysOnPage()
    private val ears = talk?.let { PageEars() }
    private val web = WKWebView(
        CGRectMake(0.0, top, width.toDouble(), height.toDouble()),
        WKWebViewConfiguration().apply {
            websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
            ears?.let { userContentController.addScriptMessageHandler(it, name = WebTalk.NAME) }
        },
    ).apply {
        navigationDelegate = stay
        userInteractionEnabled = false
        accessibilityElementsHidden = true
        scrollView.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
        scrollView.showsVerticalScrollIndicator = false
    }

    init {
        ears?.showing = talk?.showing { saying -> web.evaluateJavaScript(saying.script, completionHandler = null) }
        window.insertSubview(web, atIndex = 0)
        web.loadHTMLString(html, baseURL = null)
    }

    override suspend fun title(): String? = web.title

    override fun resize(width: Float, height: Float) {
        this.width = width
        web.setFrame(CGRectMake(0.0, top, width.toDouble(), height.toDouble()))
    }

    override suspend fun picture(scale: Float): ImageBitmap? {
        val image = suspendCancellableCoroutine<UIImage?> { waiting ->
            val configuration = WKSnapshotConfiguration().apply { snapshotWidth = NSNumber.numberWithDouble((width * scale).toDouble()) }
            web.takeSnapshotWithConfiguration(configuration) { image, _ -> waiting.resume(image) }
        } ?: return null
        return withContext(Dispatchers.Default) {
            val png = UIImagePNGRepresentation(image) ?: return@withContext null
            val bytes = ByteArray(png.length.toInt())
            if (bytes.isEmpty()) return@withContext null
            bytes.usePinned { memcpy(it.addressOf(0), png.bytes, png.length) }
            decodePhoto(bytes)
        }
    }

    fun close() {
        ears?.showing?.gone()
        // The controller holds its handler, which would keep the page.
        if (ears != null) web.configuration.userContentController.removeScriptMessageHandlerForName(WebTalk.NAME)
        web.navigationDelegate = null
        web.stopLoading()
        web.removeFromSuperview()
    }
}

/** Nobody presses a link in a hidden view, so nothing leaves the page. */
private class StaysOnPage : NSObject(), WKNavigationDelegateProtocol {
    override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
        val inFrame = decidePolicyForNavigationAction.targetFrame?.mainFrame == false
        val allowed = inFrame || decidePolicyForNavigationAction.request.URL?.scheme?.lowercase() == "about"
        decisionHandler(if (allowed) WKNavigationActionPolicy.WKNavigationActionPolicyAllow else WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
    }
}
