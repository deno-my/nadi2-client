package com.nadi2.client.core

/** The platform this build runs on, such as `ios`, `android`, `macos` or `web`. */
expect fun currentPlatformName(): String

/** What every request says about the client in the `x-nadi2-client-build` header. */
object ClientBuild {
    const val HEADER: String = "x-nadi2-client-build"

    /**
     * `<platform>/<version>+<build>`, such as `ios/0.1.0+20261209120000`. The server logs it with each
     * request; the build id is the UTC time of the build, the same form the other Nadi2 apps send.
     */
    fun headerValue(
        platform: String = currentPlatformName(),
        version: String = AppInfo.VERSION,
        buildId: String = BuildInfo.BUILD_ID,
    ): String = "$platform/$version+$buildId"
}
