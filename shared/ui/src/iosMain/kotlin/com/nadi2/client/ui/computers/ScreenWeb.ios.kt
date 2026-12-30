@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.computers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import com.nadi2.client.data.computers.ScreenPageState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGRectZero
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSError
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSSelectorFromString
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.setValue
import platform.UIKit.UIScrollView
import platform.UIKit.UIScrollViewContentInsetAdjustmentBehavior
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKNavigationResponsePolicy
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKUserScript
import platform.WebKit.WKUserScriptInjectionTime
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.NSEC_PER_MSEC
import platform.darwin.NSObject
import platform.darwin.dispatch_after
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time

actual val screenWebAvailable: Boolean = true

actual val screenWebMagnifies: Boolean = true

@Composable
actual fun ScreenWeb(frame: ScreenFrame, modifier: Modifier) {
    val latest by rememberUpdatedState(frame)
    // A new load is a new page.
    key(frame.load) {
        // The web view holds its delegate weakly.
        val page = remember { ScreenPage(frame.address::holds, { latest.heard(it) }, { latest.onSay(ScreenPageState.FAILED) }) }
        UIKitView(
            factory = {
                val web = screenWebView(page, ownKeys = frame.keys != null)
                frame.keys?.attach { script -> web.evaluateJavaScript(script, completionHandler = null) }
                NSURL.URLWithString(frame.address.open())?.let { web.loadRequest(NSURLRequest.requestWithURL(it)) }
                MagnifiedScreen(web)
            },
            modifier = modifier,
            update = { it.magnify(latest.scale.toDouble()) },
            onRelease = {
                latest.keys?.attach(null)
                it.close()
            },
        )
    }
}

internal fun screenWebView(page: ScreenPage, ownKeys: Boolean): WKWebView {
    val controller = WKUserContentController().apply {
        addUserScript(WKUserScript(screenBootScript(ownKeys), WKUserScriptInjectionTime.WKUserScriptInjectionTimeAtDocumentStart, forMainFrameOnly = true))
        addScriptMessageHandler(page, name = SCREEN_BRIDGE)
    }
    return WKWebView(CGRectZero.readValue(), WKWebViewConfiguration().apply {
        websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
        userContentController = controller
    }).apply {
        navigationDelegate = page
        scrollView.scrollEnabled = false
        scrollView.contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
    }
}

/** The page, wider than its place when it is seen close up. One finger is the computer's mouse, so two move it. */
internal class MagnifiedScreen(private val web: WKWebView) : UIScrollView(CGRectZero.readValue()) {
    private var scale = 1.0
    private var laidOut = Triple(0.0, 0.0, 0.0)

    init {
        addSubview(web)
        panGestureRecognizer.minimumNumberOfTouches = 2u
        delaysContentTouches = false
        bounces = false
        contentInsetAdjustmentBehavior = UIScrollViewContentInsetAdjustmentBehavior.UIScrollViewContentInsetAdjustmentNever
    }

    fun magnify(to: Double) {
        if (scale == to) return
        scale = to
        setNeedsLayout()
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        val (width, height) = bounds.useContents { size.width to size.height }
        val now = Triple(width, height, scale)
        if (now == laidOut) return
        laidOut = now
        scrollEnabled = scale > 1.0
        web.setFrame(CGRectMake(0.0, 0.0, width * scale, height))
        setContentSize(CGSizeMake(width * scale, height))
    }

    /**
     * Takes the page away and ends it at once. An empty document stands in for it, which ends its
     * connection; without that it stayed open until Kotlin cleaned up the view, half a minute later.
     * The view is kept for at least [heldMs]. On a Mac the app ends when one goes just as Screen Time
     * answers WebKit about its address, and the iPhone's WebKit asks the same.
     */
    fun close(heldMs: Long = SCREEN_HELD_MS) {
        web.navigationDelegate = onlyEmpty
        web.configuration.userContentController.removeScriptMessageHandlerForName(SCREEN_BRIDGE)
        web.stopLoading()
        web.removeFromSuperview()
        // A page that keeps trying to leave would keep the empty one from coming. Kotlin does not know this deprecated switch by name.
        val preferences = web.configuration.preferences
        if (preferences.respondsToSelector(NSSelectorFromString("setJavaScriptEnabled:"))) preferences.setValue(false, forKey = "javaScriptEnabled")
        web.loadHTMLString("", baseURL = null)
        val held = web
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, heldMs * NSEC_PER_MSEC.toLong()), dispatch_get_main_queue()) { held.navigationDelegate = null }
    }
}

/** The delegate of every closed screen, kept here as a web view holds its own weakly. */
private val onlyEmpty = OnlyEmpty()

/** Lets a closed screen go nowhere but to its empty document. */
private class OnlyEmpty : NSObject(), WKNavigationDelegateProtocol {
    override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
        val empty = decidePolicyForNavigationAction.request.URL?.absoluteString == "about:blank"
        decisionHandler(if (empty) WKNavigationActionPolicy.WKNavigationActionPolicyAllow else WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
    }
}

/** Hears the page, and keeps the view on the server it came from. */
internal class ScreenPage(private val holds: (url: String) -> Boolean, private val onMessage: (String) -> Unit, private val onFailed: () -> Unit) :
    NSObject(), WKScriptMessageHandlerProtocol, WKNavigationDelegateProtocol {
    override fun userContentController(userContentController: WKUserContentController, didReceiveScriptMessage: WKScriptMessage) {
        (didReceiveScriptMessage.body as? String)?.let(onMessage)
    }

    override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
        val url = decidePolicyForNavigationAction.request.URL?.absoluteString.orEmpty()
        val within = decidePolicyForNavigationAction.targetFrame?.mainFrame == false || holds(url)
        decisionHandler(if (within) WKNavigationActionPolicy.WKNavigationActionPolicyAllow else WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
    }

    override fun webView(webView: WKWebView, decidePolicyForNavigationResponse: WKNavigationResponse, decisionHandler: (WKNavigationResponsePolicy) -> Unit) {
        val refused = decidePolicyForNavigationResponse.forMainFrame && ((decidePolicyForNavigationResponse.response as? NSHTTPURLResponse)?.statusCode ?: 200) >= 400
        decisionHandler(if (refused) WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel else WKNavigationResponsePolicy.WKNavigationResponsePolicyAllow)
        if (refused) onFailed()
    }

    @kotlinx.cinterop.ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) = onFailed()

    @kotlinx.cinterop.ObjCSignatureOverride
    override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) = onFailed()

    override fun webViewWebContentProcessDidTerminate(webView: WKWebView) = onFailed()
}
