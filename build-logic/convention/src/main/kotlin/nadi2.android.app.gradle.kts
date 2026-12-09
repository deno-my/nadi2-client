// Convention plugin for the Android application shell in apps/android.
// AGP 9 compiles Kotlin itself (built-in Kotlin), so no separate Kotlin Android plugin is applied.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    compileSdk {
        version = release(libs.versionInt("android-compileSdk")) {
            minorApiLevel = libs.versionInt("android-compileSdkMinor")
        }
    }
    defaultConfig {
        minSdk = libs.versionInt("android-minSdk")
        targetSdk = libs.versionInt("android-targetSdk")
    }
    compileOptions {
        val javaVersion = JavaVersion.toVersion(libs.versionString("jvm-target"))
        sourceCompatibility = javaVersion
        targetCompatibility = javaVersion
    }
}

extensions.configure<KotlinAndroidProjectExtension> {
    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(libs.versionString("jvm-target")))
    }
}
