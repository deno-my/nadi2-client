package com.nadi2.client.api

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSHTTPCookieAcceptPolicy

/**
 * NSURLSession keeps and sends cookies by default. The apps authenticate with a bearer token only,
 * so a session cookie from a sign-in response must never be stored or sent.
 */
internal actual fun defaultHttpClientEngine(): HttpClientEngine = Darwin.create {
    configureSession {
        setHTTPShouldSetCookies(false)
        setHTTPCookieAcceptPolicy(NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever)
    }
}
