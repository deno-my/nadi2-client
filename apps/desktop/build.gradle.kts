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
                bundleID = "com.nadi2.client"
            }
            // Signing and notarization are not configured here. See docs/releasing.md.
        }
    }
}
