// EXPERIMENTAL: the web client runs on Kotlin/Wasm and Compose for Web, both still maturing.
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("nadi2.web.app")
}

kotlin {
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("nadi2-web")
        browser {
            commonWebpackConfig {
                outputFileName = "nadi2-web.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        wasmJsMain.dependencies {
            implementation(project(":shared:ui"))
            implementation(libs.compose.ui)
        }
    }
}
