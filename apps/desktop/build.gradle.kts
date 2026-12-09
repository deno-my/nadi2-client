import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("nadi2.kotlin.jvm")
    id("nadi2.compose")
}

dependencies {
    implementation(project(":shared:ui"))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.kotlinx.coroutines.swing)

    // The screenshot harness and the demo run in src/test. They are not part of the app.
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.compose.material3)
}

// src/test holds only the screenshot harness and the demo run (renderScreenshots, runDemo), no tests.
tasks.test {
    failOnNoDiscoveredTests = false
}

// Renders the shared screens and the design-system components offscreen with made-up data, at the
// mockups' iPhone and Mac sizes in light and dark, and writes PNGs to build/screenshots/. Needs no
// window or display. Run: ./gradlew :apps:desktop:renderScreenshots
// -Pnadi2.mockups=<folder of mockup PNGs> also writes side-by-side comparisons to build/screenshots/compare/.
// -Pnadi2.only=<name prefix> renders only the matching shots, for example -Pnadi2.only=chatlist-mac.
tasks.register<JavaExec>("renderScreenshots") {
    group = "verification"
    description = "Renders the screens and components offscreen to build/screenshots/ (not part of check)."
    val output = layout.buildDirectory.dir("screenshots")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.nadi2.client.desktop.screenshots.RenderScreenshotsKt")
    args(output.get().asFile.path)
    systemProperty("java.awt.headless", "true")
    systemProperty("nadi2.mockups", providers.gradleProperty("nadi2.mockups").getOrElse(""))
    systemProperty("nadi2.only", providers.gradleProperty("nadi2.only").getOrElse(""))
    outputs.dir(output)
    outputs.upToDateWhen { false }
}

// Opens the real desktop app with the screenshot harness's made-up data and in-memory server: no
// network, no real account. Dev only: the entry point is in src/test, which no package includes.
// Run: ./gradlew :apps:desktop:runDemo
tasks.register<JavaExec>("runDemo") {
    group = "application"
    description = "Runs the desktop app on made-up data from an in-memory fake server (dev only)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.nadi2.client.desktop.demo.DemoMainKt")
}

compose.desktop {
    application {
        mainClass = "com.nadi2.client.desktop.MainKt"

        nativeDistributions {
            // macOS is the primary desktop target. Windows and Linux packages build from the same code.
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Nadi2"
            packageVersion = "1.0.0"
            description = "Nadi2 desktop client"
            vendor = "Denomy"
            copyright = "Copyright 2026 Denomy"
            licenseFile.set(rootProject.file("LICENSE"))

            macOS {
                // The Compose desktop plugin has one bundle id per build, not one per build type.
                // Local and CI builds default to the dev id so they sit beside the installed app.
                // A release build passes -Pnadi2.macBundleId=com.nadi2.desktop. See docs/releasing.md.
                bundleID = providers.gradleProperty("nadi2.macBundleId").getOrElse("com.nadi2.desktop.dev")
                // Browser sign-in comes back to the app through nadi2://sign-in. The current Nadi2 Mac
                // app registers the same scheme; with both installed, macOS picks one of them.
                infoPlist {
                    extraKeysRawXml = """
                        <key>CFBundleURLTypes</key>
                        <array>
                            <dict>
                                <key>CFBundleURLName</key>
                                <string>Nadi2 sign-in</string>
                                <key>CFBundleURLSchemes</key>
                                <array>
                                    <string>nadi2</string>
                                </array>
                            </dict>
                        </array>
                    """.trimIndent()
                }
            }
            // Signing and notarization are not configured here. See docs/releasing.md.
        }
    }
}
