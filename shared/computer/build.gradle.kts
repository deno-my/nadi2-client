import groovy.json.JsonSlurper
import org.gradle.api.tasks.testing.logging.TestExceptionFormat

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
    // The build server keeps only the log, which by default has the line of a failure but not its message.
    testLogging { exceptionFormat = TestExceptionFormat.FULL }
}

// The helper program in helper/, for the kind of Mac this JDK is for, as the app around it is too. The Mac app
// holds it, so packaging that app needs Rust; nothing else in the build does.
val macTarget = if (System.getProperty("os.arch") == "aarch64") "aarch64-apple-darwin" else "x86_64-apple-darwin"
val cargo = File(System.getProperty("user.home"), ".cargo/bin/cargo").takeIf { it.canExecute() }?.path ?: "cargo"
val helperProgram = file("helper/target/$macTarget/release/nadi2-computer-helper")

val buildHelper = tasks.register<Exec>("buildHelper") {
    group = "build"
    description = "Builds the computer-use helper for this kind of Mac (unsigned). Needs Rust."
    workingDir = file("helper")
    // The oldest macOS the app itself runs on.
    environment("MACOSX_DEPLOYMENT_TARGET", "13.0")
    commandLine(cargo, "build", "--release", "--locked", "--target", macTarget)
    inputs.files(fileTree("helper") { exclude("target") })
    outputs.file(helperProgram)
}

// The programs in mac/, which reach the Mac's own apps and its speech recognition, and do the sound of a call.
// Swift, so they need the Command Line Tools or Xcode, and nothing but macOS is in them. macOS asks the person with the words in Info.plist.
val macPrograms = mapOf("apps" to "nadi2-mac-apps", "speech" to "nadi2-speech", "call-sound" to "nadi2-call-sound")
val swiftTarget = (if (macTarget.startsWith("aarch64")) "arm64" else "x86_64") + "-apple-macos13.0"

fun swiftProgram(task: String, folder: String, program: String, vararg more: String) = tasks.register<Exec>(task) {
    group = "build"
    val sources = fileTree("mac/$folder") { include("*.swift") }
    val output = layout.buildDirectory.file(program)
    inputs.files(sources, "mac/$folder/Info.plist")
    outputs.file(output)
    val made = output.get().asFile
    doFirst { made.parentFile.mkdirs() }
    commandLine(
        listOf("xcrun", "swiftc", "-O", "-swift-version", "5", "-warnings-as-errors", "-target", swiftTarget) + more + sources.files.map { it.path }.sorted() +
            listOf("-sectcreate", "__TEXT", "__info_plist", file("mac/$folder/Info.plist").path).flatMap { listOf("-Xlinker", it) } + listOf("-o", made.path),
    )
}

val macProgramTasks = macPrograms.map { (folder, program) ->
    swiftProgram("buildMac${folder.split('-').joinToString("") { it.replaceFirstChar(Char::uppercase) }}", folder, "mac/$program").also { it.configure { description = "Builds $program for this kind of Mac (unsigned). Needs Swift." } }
}
tasks.register("buildMacPrograms") {
    group = "build"
    description = "Builds the programs for the Mac's own apps, its speech recognition and the sound of a call (unsigned). Needs Swift."
    dependsOn(macProgramTasks)
}

// For the tests alone: it reads the made-up Messages that NADI2_DEMO_MESSAGES names and no others, and sends nothing.
swiftProgram("buildMacAppsDemo", "apps", "mac-demo/nadi2-mac-apps", "-D", "DEMO").configure { description = "Builds nadi2-mac-apps for the tests, on made-up Messages (dev only)." }

// For the tests alone as well: its microphone and speaker are made up, so macOS asks nothing and nothing is heard.
swiftProgram("buildCallSoundDemo", "call-sound", "mac-demo/nadi2-call-sound", "-D", "DEMO").configure { description = "Builds nadi2-call-sound for the tests, on a made-up device (dev only)." }

// The licences of every crate the helper is built from, which go with it.
val helperNotices = tasks.register("helperNotices") {
    group = "build"
    description = "Writes the licence notices of the helper's crates to build/helper/. Needs Rust."
    dependsOn(buildHelper)
    val folder = file("helper")
    val apache = rootProject.file("LICENSE")
    val output = layout.buildDirectory.file("helper/computer-helper-notices.txt")
    val (program, target) = cargo to macTarget
    inputs.files("helper/Cargo.lock", "helper/Cargo.toml", apache)
    outputs.file(output)
    doLast {
        fun ask(vararg arguments: String): String {
            val process = ProcessBuilder(program, *arguments).directory(folder).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            val answer = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { "cargo ${arguments.first()} failed" }
            return answer
        }
        // Only what is in the program: not what builds or tests it.
        val shipped = ask("tree", "--locked", "--edges", "normal", "--target", target, "--prefix", "none", "--format", "{p}")
            .lines().map { line -> line.split(' ').take(2).joinToString(" ") }.filterTo(sortedSetOf()) { it.isNotBlank() }
        val packages = (JsonSlurper().parseText(ask("metadata", "--locked", "--format-version", "1", "--filter-platform", target)) as Map<*, *>)["packages"] as List<*>
        val crates = packages.filterIsInstance<Map<*, *>>().associateBy { "${it["name"]} v${it["version"]}" }
        val mit = """
            Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
            documentation files (the "Software"), to deal in the Software without restriction, including without limitation
            the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and
            to permit persons to whom the Software is furnished to do so, subject to the following conditions:

            The above copyright notice and this permission notice shall be included in all copies or substantial portions of
            the Software.

            THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO
            THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
            AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF
            CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
            DEALINGS IN THE SOFTWARE.
        """.trimIndent()
        val licenceFile = Regex("(licen[sc]e|copying|unlicense|notice|copyright).*", RegexOption.IGNORE_CASE)
        val text = StringBuilder("The program Contents/Helpers/nadi2-computer-helper in this app is built from the software below.\n")
        fun entry(title: String, terms: String) {
            text.append("\n").append("=".repeat(80)).append("\n").append(title).append("\n\n").append(terms.trim()).append("\n")
        }
        entry("The Rust standard library\nMIT OR Apache-2.0\nhttps://github.com/rust-lang/rust", "Copyright (c) The Rust Project Contributors\n\n$mit")
        for (name in shipped) {
            val crate = checkNotNull(crates[name]) { "cargo knows no $name" }
            // The helper itself, under this repository's licence.
            if (crate["source"] == null) continue
            val licence = checkNotNull(crate["license"] as? String) { "$name states no licence" }
            val home = File(crate["manifest_path"].toString()).parentFile
            val own = home.listFiles().orEmpty().filter { it.isFile && licenceFile.matches(it.name) }.sortedBy { it.name }
            // Some crates name their licence but hold no copy of it.
            val terms = own.joinToString("\n\n") { it.readText().trim() }.ifEmpty {
                val authors = (crate["authors"] as List<*>).joinToString(", ") { it.toString().substringBefore(" <") }.ifEmpty { "The ${crate["name"]} contributors" }
                val standard = when {
                    "MIT" in licence -> mit
                    "Apache-2.0" in licence -> apache.readText()
                    else -> error("$name has no licence file, and $licence is not known here")
                }
                "Copyright (c) $authors\n\n$standard"
            }
            entry(listOfNotNull(name, licence, crate["repository"]).joinToString("\n"), terms)
        }
        output.get().asFile.writeText(text.toString())
    }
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
    from(helperProgram)
    into(layout.buildDirectory.dir("pilot"))
    // Made by the pilot itself.
    preserve { include("pilot-window", "REAL-RUN-HELPER*") }
}
