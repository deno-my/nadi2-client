plugins {
    id("nadi2.android.app")
}

android {
    namespace = "com.nadi2.client"
    defaultConfig {
        applicationId = "com.nadi2.app"
        versionCode = 1
        versionName = "0.1.0"
    }
    buildTypes {
        debug {
            // Debug builds install next to the release app on the same device.
            applicationIdSuffix = ".dev"
        }
        release {
            // Release signing is configured only in the maintainer release workflow. See docs/releasing.md.
            isMinifyEnabled = false
        }
    }
}

dependencies {
    implementation(project(":shared:ui"))
    implementation(libs.androidx.activity.compose)
}
