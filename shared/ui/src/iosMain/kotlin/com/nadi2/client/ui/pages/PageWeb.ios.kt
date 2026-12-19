@file:OptIn(ExperimentalForeignApi::class)

package com.nadi2.client.ui.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import com.nadi2.client.ui.artifacts.htmlPreviewAllows
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGRectZero
import platform.UIKit.UIApplication
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationTypeLinkActivated
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject

actual val pageWebAvailable: Boolean = true

@Composable
actual fun PageWeb(html: String, modifier: Modifier, locked: Boolean) {
    // The web view holds its delegate weakly.
    val links = remember { LinksOutside(locked) }
    UIKitView(
        factory = {
            WKWebView(CGRectZero.readValue(), WKWebViewConfiguration().apply { websiteDataStore = WKWebsiteDataStore.nonPersistentDataStore() }).apply {
                navigationDelegate = links
            }
        },
        modifier = modifier,
        update = { web ->
            if (links.shown != html) {
                links.shown = html
                web.loadHTMLString(html, baseURL = null)
            }
        },
    )
}

private val OUTSIDE = setOf("http", "https", "mailto", "tel")

/**
 * Keeps the web view on its page: a tapped link opens in the browser, any other way off it is
 * refused. A [locked] view opens nothing and loads only its own document.
 */
private class LinksOutside(private val locked: Boolean) : NSObject(), WKNavigationDelegateProtocol {
    var shown: String? = null

    override fun webView(webView: WKWebView, decidePolicyForNavigationAction: WKNavigationAction, decisionHandler: (WKNavigationActionPolicy) -> Unit) {
        val url = decidePolicyForNavigationAction.request.URL
        val scheme = url?.scheme?.lowercase()
        val inFrame = decidePolicyForNavigationAction.targetFrame?.mainFrame == false
        if (locked) {
            val allowed = htmlPreviewAllows(url?.absoluteString, mainFrame = !inFrame)
            return decisionHandler(if (allowed) WKNavigationActionPolicy.WKNavigationActionPolicyAllow else WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
        }
        if (scheme == "about" || inFrame) return decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
        if (url != null && decidePolicyForNavigationAction.navigationType == WKNavigationTypeLinkActivated && scheme in OUTSIDE) {
            UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
        }
        decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
    }
}
