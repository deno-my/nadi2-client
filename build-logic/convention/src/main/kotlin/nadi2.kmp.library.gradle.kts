// Convention plugin for shared Kotlin Multiplatform library modules under shared/.
// Targets: Android, JVM (desktop and CLI), iOS (device and Apple silicon simulator) and Wasm (experimental).
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

val jvmTargetVersion = JvmTarget.fromTarget(libs.versionString("jvm-target"))

kotlin {
    android {
        namespace = nadi2Namespace()
        compileSdk {
            version = release(libs.versionInt("android-compileSdk")) {
                minorApiLevel = libs.versionInt("android-compileSdkMinor")
            }
        }
        minSdk = libs.versionInt("android-minSdk")
        // Runs commonTest on the JVM against the Android target as well.
        withHostTest {}
        compilerOptions {
            jvmTarget.set(jvmTargetVersion)
        }
    }

    jvm {
        compilerOptions {
            jvmTarget.set(jvmTargetVersion)
        }
    }

    iosArm64()
    iosSimulatorArm64()

    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        nodejs()
    }

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
