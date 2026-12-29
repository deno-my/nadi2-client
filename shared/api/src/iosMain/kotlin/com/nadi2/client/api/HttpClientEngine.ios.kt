package com.nadi2.client.api

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSHTTPCookieAcceptPolicy
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSessionConfiguration

internal actual fun defaultHttpClientEngine(): HttpClientEngine = Darwin.create {
    configureSession { keepNothing() }
}

/**
 * NSURLSession keeps and sends cookies by default. The apps authenticate with a bearer token only,
 * so a session cookie from a sign-in response must never be stored or sent.
 *
 * It also keeps answers in a file, together with what was sent for them: the token, and a password or a
 * card number typed in the app. What may be read offline is kept by the app itself.
 */
internal fun NSURLSessionConfiguration.keepNothing() {
    setHTTPShouldSetCookies(false)
    setHTTPCookieAcceptPolicy(NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever)
    setURLCache(null)
    setRequestCachePolicy(NSURLRequestReloadIgnoringLocalCacheData)
}
