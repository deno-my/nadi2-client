plugins {
    id("nadi2.kmp.library")
    id("nadi2.compose")
}

kotlin {
    // The iOS app in apps/ios links this module as a static framework named Nadi2UI.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Nadi2UI"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared:core"))
            api(project(":shared:data"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.kotlinx.datetime)
        }
    }
}

// Compose for the web needs a browser (Skiko loads browser APIs), so the Node.js test run cannot
// start. The same common tests run on the JVM, Android host and iOS simulator targets.
tasks.named("wasmJsNodeTest") {
    enabled = false
}
