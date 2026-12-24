// Letting bots use this computer, for the Mac app: the terminal, files, and one window of the desktop at a time.
plugins {
    id("nadi2.kotlin.jvm")
    id("nadi2.kotlin.serialization")
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(project(":shared:data"))
    implementation(libs.kotlinx.serialization.json)
    // The system calls that start a command in a group of its own, and that say what macOS allows the app.
    implementation(libs.jna)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
}

// Most tests wait for a program of their own, so they run side by side.
tasks.test {
    maxParallelForks = 3
}

// The helper program in helper/, for the pilot only. Needs Rust; nothing else in the build does.
val buildHelper = tasks.register<Exec>("buildHelper") {
    group = "build"
    description = "Builds the computer-use helper for this Mac (dev only, unsigned)."
    workingDir = file("helper")
    commandLine("cargo", "build", "--release", "--locked")
}

// Everything the pilot needs to run without Gradle. macOS gives screen permissions to the program that
// started a process, and under Gradle that is whatever started its daemon.
// Run: ./gradlew :shared:computer:installPilot, then see PilotMain.kt.
tasks.register<Sync>("installPilot") {
    group = "verification"
    description = "Copies the computer-use pilot, its libraries and the helper to build/pilot/ (dev only)."
    dependsOn(buildHelper)
    from(sourceSets["test"].runtimeClasspath.filter { it.isFile }) { into("lib") }
    from(sourceSets["main"].output) { into("classes") }
    from(sourceSets["test"].output) { into("classes") }
    from("src/test/pilot")
    from("helper/target/release/nadi2-computer-helper")
    into(layout.buildDirectory.dir("pilot"))
    // Made by the pilot itself.
    preserve { include("pilot-window", "REAL-RUN-HELPER*") }
}
