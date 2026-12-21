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
    testImplementation(libs.kotlinx.datetime)
}

// The app uses 28 to 43 MB of Java heap, but with no options the JVM picks G1 with a heap limit of a
// quarter of the machine's memory, and G1's own bookkeeping takes about 50 MB. The serial collector,
// a small code cache, the C1 compiler only and smaller thread stacks save about 80 MB. The 512 MB heap
// limit is headroom for long sessions with large images and costs nothing until it is used. Skia keeps
// decoded pixels outside the Java heap, so the limit does not cover them.
val desktopJvmArgs = listOf(
    "-XX:+UseSerialGC",
    "-Xms16m",
    "-Xmx512m",
    "-XX:ReservedCodeCacheSize=64m",
    "-XX:TieredStopAtLevel=1",
    "-Xss512k",
) + if (System.getProperty("os.name").startsWith("Mac")) {
    // The trackpad pinch, for the picture viewer; Java keeps it in a package it does not export.
    listOf("--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED")
} else {
    emptyList()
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

// SPIKE: renders and drives the inline quote chips screen. Run: ./gradlew :apps:desktop:renderCiteSpike
// -Pnadi2.citeOut=<folder> writes the PNGs there instead of build/cite-spike/.
tasks.register<JavaExec>("renderCiteSpike") {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.nadi2.client.desktop.screenshots.RenderCiteSpikeKt")
    args(providers.gradleProperty("nadi2.citeOut").getOrElse(layout.buildDirectory.dir("cite-spike").get().asFile.path))
    systemProperty("java.awt.headless", "true")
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
    jvmArgs(desktopJvmArgs)
}

// The same made-up data on a port of this computer, for the app in the iPhone simulator.
// Run: ./gradlew :apps:desktop:runDemoServer
tasks.register<JavaExec>("runDemoServer") {
    group = "application"
    description = "Serves the demo's made-up data on 127.0.0.1 (dev only)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.nadi2.client.desktop.demo.DemoServerKt")
}

compose.desktop {
    application {
        mainClass = "com.nadi2.client.desktop.MainKt"
        jvmArgs += desktopJvmArgs

        nativeDistributions {
            // How each language and region writes dates; without it the packaged app knows only American English.
            modules("jdk.localedata")
            // macOS is the primary desktop target. Windows and Linux packages build from the same code.
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Nadi Bot"
            packageVersion = "2.0.0"
            description = "Nadi Bot desktop client"
            vendor = "Denomy"
            copyright = "Copyright 2026 Denomy"
            licenseFile.set(rootProject.file("LICENSE"))

            macOS {
                // The Compose desktop plugin has one bundle id per build, not one per build type.
                // Local and CI builds default to the dev id so they sit beside the installed app.
                // A release build passes -Pnadi2.macBundleId=com.nadi2.desktop. See docs/releasing.md.
                iconFile.set(layout.projectDirectory.file("icons/icon.icns"))
                bundleID = providers.gradleProperty("nadi2.macBundleId").getOrElse("com.nadi2.desktop.dev")
                // Sign in with Apple needs its entitlement, and macOS refuses to open an app that has
                // the entitlement without the profile that allows it. So only a build given one gets both.
                providers.gradleProperty("nadi2.macProvisioningProfile").orNull?.let { profile ->
                    provisioningProfile.set(rootProject.file(profile))
                    entitlementsFile.set(layout.projectDirectory.file("entitlements.plist"))
                }
            }
            windows { iconFile.set(layout.projectDirectory.file("icons/icon.ico")) }
            linux {
                // A Debian package name has no spaces or capitals.
                packageName = "nadi-bot"
                iconFile.set(layout.projectDirectory.file("icons/icon.png"))
            }
            // Signing and notarization are not configured here. See docs/releasing.md.
        }
    }
}
