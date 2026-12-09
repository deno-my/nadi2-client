plugins {
    id("nadi2.kmp.library")
    id("nadi2.kotlin.serialization")
    id("nadi2.build-info")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.serialization.json)
        }
    }
}
