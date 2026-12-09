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
