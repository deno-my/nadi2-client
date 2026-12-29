import org.gradle.api.tasks.testing.logging.TestExceptionFormat

plugins {
    id("nadi2.kmp.library")
    id("nadi2.compose")
}

kotlin {
    // Compose resources (the bundled font) are packed as Android resources on Android.
    android {
        androidResources {
            enable = true
        }
    }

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
            implementation(libs.compose.ui.backhandler)
            implementation(libs.compose.components.resources)
            implementation(libs.kotlinx.datetime)
            api(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.lifecycle.runtime.compose)
        }
        // The Mac share menu (NSSharingServicePicker) is called through JNA.
        jvmMain.dependencies {
            implementation(libs.jna)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
        }
        // Compose UI tests (the split panel's divider) run on the JVM, which draws with Skia here.
        jvmTest.dependencies {
            implementation(libs.compose.ui.test)
            implementation(compose.desktop.currentOs)
            implementation(project(":shared:api"))
            implementation(libs.ktor.client.mock)
        }
    }
}

// The bundled Inter font lives in src/commonMain/composeResources and is read through the generated
// `Res` class in com.nadi2.client.ui.resources.
compose.resources {
    packageOfResClass = "com.nadi2.client.ui.resources"
    publicResClass = false
}

// Compose for the web needs a browser (Skiko loads browser APIs), so the Node.js test run cannot
// start. The same common tests run on the JVM, Android host and iOS simulator targets.
tasks.named("wasmJsNodeTest") {
    enabled = false
}

// BrandNameTest reads every module's sources and app shells, so a change in any of them runs it again.
tasks.named<Test>("jvmTest") {
    inputs.files(
        fileTree(rootDir) {
            include("shared/*/src/**", "apps/**/src/**", "apps/ios/Nadi2/**", "apps/ios/Nadi2.xcodeproj/project.pbxproj", "apps/*/build.gradle.kts")
            exclude("**/build/**")
        },
    ).withPropertyName("brandSources").withPathSensitivity(PathSensitivity.RELATIVE)
    // The build server keeps only the log, which by default has the line of a failure but not its message.
    testLogging { exceptionFormat = TestExceptionFormat.FULL }
    // TEMPORARY, together with tellOfFarClick in PressGuardTest: its line comes in the log also when the test passes.
    addTestOutputListener { _, output -> if (output.message.startsWith("TEMPORARY far click")) print(output.message) }
    // The tests keep chat files apart from the person's own app, and from an earlier run: the same ids come back in every one.
    // Relative to the tests' working folder, this module's, so the task's inputs are the same in every checkout.
    val files = "build/tmp/jvmTest-files"
    systemProperty("nadi2.cacheDir", files)
    val folder = workingDir.resolve(files)
    doFirst { folder.deleteRecursively() }
}
