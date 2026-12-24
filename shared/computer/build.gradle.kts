// Controlling this computer's desktop, for the desktop app. A pilot: no app depends on this module yet.
plugins {
    id("nadi2.kotlin.jvm")
    id("nadi2.kotlin.serialization")
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)

    testImplementation(libs.kotlinx.coroutines.test)
}

// Everything the pilot needs to run without Gradle. macOS gives screen permissions to the program that
// started a process, and under Gradle that is whatever started its daemon.
// Run: ./gradlew :shared:computer:installPilot, then see PilotMain.kt.
tasks.register<Sync>("installPilot") {
    group = "verification"
    description = "Copies the computer-use pilot and its libraries to build/pilot/ (dev only)."
    from(sourceSets["test"].runtimeClasspath.filter { it.isFile }) { into("lib") }
    from(sourceSets["main"].output) { into("classes") }
    from(sourceSets["test"].output) { into("classes") }
    from("src/test/pilot")
    into(layout.buildDirectory.dir("pilot"))
    // Made by the pilot itself.
    preserve { include("pilot-window", "state/**") }
}
