package com.nadi2.client.core

/**
 * The kind of client this build is, as the server's `x-nadi2-client-build` header names it:
 * `ios-native`, `android-native` or `desktop-native`, or `web` for the browser build.
 */
expect fun currentClientKind(): String

/** What every request says about the client in the `x-nadi2-client-build` header. */
object ClientBuild {
    const val HEADER: String = "x-nadi2-client-build"

    /**
     * `<kind>/<YYYYMMDDHHMMSS>`, such as `ios-native/20261209120000`: the client kind and the UTC
     * time of the build. The server parses this form, so a minimum build can apply to these apps.
     */
    fun headerValue(
        kind: String = currentClientKind(),
        buildId: String = BuildInfo.BUILD_ID,
    ): String = "$kind/$buildId"
}
