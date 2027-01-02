@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import com.nadi2.client.ui.artifacts.htmlPreviewAllows
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.readValue
import kotlinx.cinterop.usePinned
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSMakeRange
import platform.Foundation.NSMutableData
import platform.Foundation.NSValue
import platform.Foundation.setValue
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPage
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIGraphicsGetPDFContextBounds
import platform.UIKit.UIPrintInfo
import platform.UIKit.UIPrintInteractionController
import platform.UIKit.UIPrintPageRenderer
import platform.UIKit.valueWithCGRect
import platform.UIKit.viewPrintFormatter
import platform.WebKit.WKAudiovisualMediaTypeAll
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationTypeLinkActivated
import platform.WebKit.WKScriptMessage
import platform.WebKit.WKScriptMessageHandlerProtocol
import platform.WebKit.WKUserContentController
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject
import platform.posix.memcpy

actual val pageWebAvailable: Boolean = true

@Composable
actual fun PageWeb(html: String, modifier: Modifier, locked: Boolean, bridge: WebTalk?, inChat: Boolean, onPaper: (PagePaper?) -> Unit) {
    val view = remember { PageView(locked, bridge, inChat) }
    UIKitView(
        factory = { view.web.also { onPaper(IosPaper(it)) } },
        modifier = modifier,
        update = { view.show(html) },
        onRelease = {
            onPaper(null)
            view.close()
        },
    )
}

/** The web view of one page, with what it holds only weakly: who hears it and who keeps it on its page. */
internal class PageView(locked: Boolean, bridge: WebTalk?, private val inChat: Boolean = false) {
    private val links = LinksOutside(locked, talks = bridge != null)
    private val ears = bridge?.let { PageEars() }
    private var shown: String? = null

    val web = WKWebView(CGRectZero.readValue(), WKWebViewConfiguration().apply {
        websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore()
        // On paper the page keeps its colours.
        preferences.shouldPrintBackgrounds = true
        ears?.let { userContentController.addScriptMessageHandler(it, name = WebTalk.NAME) }
        if (inChat) {
            allowsInlineMediaPlayback = true
            mediaTypesRequiringUserActionForPlayback = WKAudiovisualMediaTypeAll
        }
    })

    init {
        web.navigationDelegate = links
        ears?.showing = bridge?.showing { saying -> web.evaluateJavaScript(saying.script, completionHandler = null) }
        links.onLoaded = { ears?.showing?.loaded() }
        links.onEnded = { ears?.showing?.ended() }
        if (inChat) {
            web.opaque = false
            web.backgroundColor = UIColor.clearColor
            // The document scrolls inside its own frame. A long press would load a link to preview it.
            web.scrollView.scrollEnabled = false
            web.allowsLinkPreview = false
        }
    }

    fun show(html: String) {
        if (shown == html) return
        shown = html
        web.loadHTMLString(html, baseURL = null)
    }

    fun close() {
        ears?.showing?.gone()
        // The controller holds its handler, which would keep the page.
        if (ears != null) web.configuration.userContentController.removeScriptMessageHandlerForName(WebTalk.NAME)
        // The view itself is there until Kotlin cleans it up. Until then an empty document takes the place of what may still play.
        if (inChat) {
            web.pauseAllMediaPlaybackWithCompletionHandler(null)
            web.loadHTMLString("", baseURL = null)
        }
    }
}

/** Hears what the page's document says, from its own frame and not from the page's inside it. */
internal class PageEars : NSObject(), WKScriptMessageHandlerProtocol {
    var showing: WebTalk.Showing? = null

    override fun userContentController(userContentController: WKUserContentController, didReceiveScriptMessage: WKScriptMessage) {
        if (didReceiveScriptMessage.frameInfo.mainFrame) (didReceiveScriptMessage.body as? String)?.let { showing?.hear(it) }
    }
}

private val OUTSIDE = setOf("http", "https", "mailto", "tel")

/**
 * Keeps the web view on its page: a tapped link opens in the browser, any other way off it is
 * refused. A [locked] view opens nothing and loads only its own document.
 */
private class LinksOutside(private val locked: Boolean, private val talks: Boolean) : NSObject(), WKNavigationDelegateProtocol {
    var onLoaded: () -> Unit = {}
    var onEnded: () -> Unit = {}

    override fun webViewWebContentProcessDidTerminate(webView: WKWebView) = onEnded()

    override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) = onLoaded()

    override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
        val url = decidePolicyForNavigationAction.request.URL
        val scheme = url?.scheme?.lowercase()
        val inFrame = decidePolicyForNavigationAction.targetFrame?.mainFrame == false
        if (locked || talks) {
            val allowed = if (talks) pageShellAllows(url?.absoluteString, mainFrame = !inFrame) else htmlPreviewAllows(url?.absoluteString, mainFrame = !inFrame)
            return decisionHandler(if (allowed) WKNavigationActionPolicy.WKNavigationActionPolicyAllow else WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
        }
        if (scheme == "about" || inFrame) return decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
        if (url != null && decidePolicyForNavigationAction.navigationType == WKNavigationTypeLinkActivated && scheme in OUTSIDE) {
            UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
        }
        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
    }
}

/** The points of an A4 sheet, and the margin left on each side of it. */
private const val SHEET_WIDTH = 595.2
private const val SHEET_HEIGHT = 841.8
private const val SHEET_MARGIN = 28.0

private class IosPaper(private val web: WKWebView) : PagePaper {
    override val makesPdf: Boolean = true

    override suspend fun pdf(): ByteArray? {
        val sheet = CGRectMake(0.0, 0.0, SHEET_WIDTH, SHEET_HEIGHT)
        val renderer = UIPrintPageRenderer()
        renderer.addPrintFormatter(web.viewPrintFormatter(), startingAtPageAtIndex = 0)
        // Only the print screen sets these otherwise, and they can be set by name alone.
        renderer.setValue(NSValue.valueWithCGRect(sheet), forKey = "paperRect")
        renderer.setValue(
            NSValue.valueWithCGRect(CGRectMake(SHEET_MARGIN, SHEET_MARGIN, SHEET_WIDTH - 2 * SHEET_MARGIN, SHEET_HEIGHT - 2 * SHEET_MARGIN)),
            forKey = "printableRect",
        )
        val pages = renderer.numberOfPages
        if (pages <= 0) return null
        val data = NSMutableData()
        UIGraphicsBeginPDFContextToData(data, sheet, null)
        renderer.prepareForDrawingPages(NSMakeRange(0u, pages.toULong()))
        for (page in 0 until pages) {
            UIGraphicsBeginPDFPage()
            renderer.drawPageAtIndex(page, inRect = UIGraphicsGetPDFContextBounds())
        }
        UIGraphicsEndPDFContext()
        val bytes = ByteArray(data.length.toInt())
        if (bytes.isEmpty()) return null
        bytes.usePinned { memcpy(it.addressOf(0), data.bytes, data.length) }
        return bytes
    }

    override fun print(name: String) {
        val screen = UIPrintInteractionController.sharedPrintController
        screen.printInfo = UIPrintInfo.printInfo().apply { jobName = name }
        screen.printFormatter = web.viewPrintFormatter()
        screen.presentAnimated(true, completionHandler = null)
    }
}
