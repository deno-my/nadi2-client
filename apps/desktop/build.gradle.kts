import groovy.json.JsonSlurper
import java.util.zip.ZipFile
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask

plugins {
    id("nadi2.kotlin.jvm")
    id("nadi2.compose")
}

// Try-out screens for developers, in src/devTools. They are in a development build for a Mac and in nothing that is handed
// out: the release has another bundle id, and every build that takes updates has their address.
fun devTools(bundle: String, updateFeed: String?) = bundle == "com.nadi2.desktop.dev" && updateFeed == null
val macBundleId = providers.gradleProperty("nadi2.macBundleId").getOrElse("com.nadi2.desktop.dev")
val hasDevTools = System.getProperty("os.name").startsWith("Mac") && devTools(macBundleId, providers.gradleProperty("nadi2.updateFeed").orNull)

// Not named "dev", which Compose adds its hot reload to.
val tools: SourceSet = sourceSets.create("devTools")
configurations["devToolsImplementation"].extendsFrom(configurations.implementation.get())
configurations["devToolsRuntimeOnly"].extendsFrom(configurations.runtimeOnly.get())
kotlin.target.compilations.apply {
    getByName("devTools").associateWith(getByName("main"))
    getByName("test").associateWith(getByName("devTools"))
}
tasks.register<Jar>(tools.jarTaskName) {
    from(tools.output)
    archiveClassifier = "dev-tools"
}

dependencies {
    "devToolsRuntimeOnly"(files(tasks.jar))
    implementation(project(":shared:ui"))
    implementation(project(":shared:computer"))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.kotlinx.coroutines.swing)

    // The screenshot harness and the demo run in src/test. They are not part of the app.
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.jna)
    testImplementation(libs.compose.material3)
    testImplementation(libs.kotlinx.datetime)
}

// The app uses 28 to 43 MB of Java heap, but with no options the JVM picks G1 with a heap limit of a
// quarter of the machine's memory, and G1's own bookkeeping takes about 50 MB. The serial collector,
// a small code cache, the C1 compiler only and smaller thread stacks save about 80 MB. The 512 MB heap
// limit is headroom for long sessions with large images and costs nothing until it is used. Skia keeps
// decoded pixels outside the Java heap, so the limit does not cover them.
val desktopJvmArgs = listOf(
    "-XX:+UseSerialGC",
    "-Xms16m",
    "-Xmx512m",
    // Java gives memory back after a busy moment. By default it keeps up to 70% of its heap empty.
    "-XX:MinHeapFreeRatio=10",
    "-XX:MaxHeapFreeRatio=25",
    "-XX:ReservedCodeCacheSize=64m",
    "-XX:TieredStopAtLevel=1",
    "-Xss512k",
    // Another program of the same user could otherwise load code into the running app and press its buttons.
    "-XX:+DisableAttachMechanism",
) + if (System.getProperty("os.name").startsWith("Mac")) {
    // The trackpad pinch, for the picture viewer; Java keeps it in a package it does not export.
    listOf("--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED")
} else {
    emptyList()
}

// src/test holds the screenshot harness and the demo run (renderScreenshots, runDemo), and a few tests of the shell.
tasks.test {
    failOnNoDiscoveredTests = false
    // For DevToolsTest: what is in every build, and which builds get src/devTools too.
    systemProperty("nadi2.mainClasses", sourceSets.main.get().output.classesDirs.asPath)
    systemProperty("nadi2.devTools", listOf(devTools("com.nadi2.desktop", null), devTools("com.nadi2.desktop.dev", "https://example.com"), devTools("com.nadi2.desktop.dev", null)).joinToString())
    systemProperty("nadi2.cacheDir", layout.buildDirectory.dir("tmp/files").get().asFile.path)
}

// Renders the shared screens and the design-system components offscreen with made-up data, at the
// mockups' iPhone and Mac sizes in light and dark, and writes PNGs to build/screenshots/. Needs no
// window or display. Run: ./gradlew :apps:desktop:renderScreenshots
// -Pnadi2.mockups=<folder of mockup PNGs> also writes side-by-side comparisons to build/screenshots/compare/.
// -Pnadi2.only=<name prefix> renders only the matching shots; several prefixes are separated by commas.
tasks.register<JavaExec>("renderScreenshots") {
    group = "verification"
    description = "Renders the screens and components offscreen to build/screenshots/ (not part of check)."
    val output = layout.buildDirectory.dir("screenshots")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.nadi2.client.desktop.screenshots.RenderScreenshotsKt")
    args(output.get().asFile.path)
    systemProperty("java.awt.headless", "true")
    systemProperty("nadi2.mockups", providers.gradleProperty("nadi2.mockups").getOrElse(""))
    // Apart from the person's own app.
    systemProperty("nadi2.cacheDir", layout.buildDirectory.dir("tmp/files").get().asFile.path)
    systemProperty("nadi2.only", providers.gradleProperty("nadi2.only").getOrElse(""))
    outputs.dir(output)
    outputs.upToDateWhen { false }
}

// Opens the real desktop app with the screenshot harness's made-up data and in-memory server: no
// network, no real account. Dev only: the entry point is in src/test, which no package includes.
// Run: ./gradlew :apps:desktop:runDemo
tasks.register<JavaExec>("runDemo") {
    group = "application"
    description = "Runs the desktop app on made-up data from an in-memory fake server (dev only)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.nadi2.client.desktop.demo.DemoMainKt")
    jvmArgs(desktopJvmArgs)
    // Apart from the person's own app.
    systemProperty("nadi2.cacheDir", layout.buildDirectory.dir("demo/files").get().asFile.path)
    systemProperty("nadi2.offlineDir", layout.buildDirectory.dir("demo/offline").get().asFile.path)
}

// The same made-up data on a port of this computer, for the app in the iPhone simulator.
// Run: ./gradlew :apps:desktop:runDemoServer
tasks.register<JavaExec>("runDemoServer") {
    group = "application"
    description = "Serves the demo's made-up data on 127.0.0.1 (dev only)."
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.nadi2.client.desktop.demo.DemoServerKt")
}

// What a build given a provisioning profile is signed with: the profile under the one name macOS reads,
// and entitlements.plist with the profile's app and team ids added. macOS refuses passkeys to an app
// without the app id. Sign in with Apple is left out for a profile that does not allow it, as macOS
// would not open the app.
providers.gradleProperty("nadi2.macProvisioningProfile").orNull?.let { path ->
    val signingFiles = tasks.register("macSigningFiles") {
        val profile = rootProject.file(path)
        val template = layout.projectDirectory.file("entitlements.plist").asFile
        val output = layout.buildDirectory.dir("macSigning")
        inputs.files(profile, template)
        outputs.dir(output)
        doLast {
            val decode = ProcessBuilder("security", "cms", "-D", "-i", profile.path).redirectError(ProcessBuilder.Redirect.INHERIT).start()
            val allowed = decode.inputStream.bufferedReader().readText()
            check(decode.waitFor() == 0) { "Cannot read the provisioning profile $profile" }
            fun id(key: String) = checkNotNull(Regex("<key>$key</key>\\s*<string>([^<]+)</string>").find(allowed)) { "$profile has no $key" }.groupValues[1]
            val ids = listOf("com.apple.application-identifier", "com.apple.developer.team-identifier")
                .joinToString("") { "\t<key>$it</key>\n\t<string>${id(it)}</string>\n" }
            var entitlements = template.readText().replace("</dict>", "$ids</dict>")
            if ("com.apple.developer.applesignin" !in allowed) {
                entitlements = entitlements.replace(Regex("\\s*<key>com\\.apple\\.developer\\.applesignin</key>\\s*<array>[\\s\\S]*?</array>"), "")
                logger.warn("The provisioning profile does not allow Sign in with Apple; this app is signed without it.")
            }
            val directory = output.get().asFile
            directory.resolve("entitlements.plist").writeText(entitlements)
            profile.copyTo(directory.resolve("embedded.provisionprofile"), overwrite = true)
        }
    }
    tasks.withType<AbstractJPackageTask>().configureEach { dependsOn(signingFiles) }
}

// Why the Mac app asks for something of the person's, in English and Malay. macOS shows the app's own words,
// also when one of its helpers asks, so what is asked here is also in the helpers' Info.plist, in English.
val macReasons = run {
    val calendars = "Allow Nadi Bot to read and add events in calendars you choose for your bots." to "Benarkan Nadi Bot membaca dan menambah acara dalam kalendar yang anda pilih untuk bot anda."
    val reminders = "Allow Nadi Bot to read, add and complete reminders in lists you choose for your bots." to "Benarkan Nadi Bot membaca, menambah dan menyelesaikan peringatan dalam senarai yang anda pilih untuk bot anda."
    val location = "Allow Nadi Bot to share your location with your bots when you approve it." to "Benarkan Nadi Bot berkongsi lokasi anda dengan bot anda apabila anda meluluskannya."
    mapOf(
        "NSSpeechRecognitionUsageDescription" to ("Write down what you say when you dictate a message." to "Menulis apa yang anda sebut semasa anda menaip mesej dengan suara."),
        "NSCalendarsFullAccessUsageDescription" to calendars,
        "NSCalendarsUsageDescription" to calendars,
        "NSRemindersFullAccessUsageDescription" to reminders,
        "NSRemindersUsageDescription" to reminders,
        "NSContactsUsageDescription" to ("Allow Nadi Bot to look up people in your contacts for your bots." to "Benarkan Nadi Bot mencari orang dalam kenalan anda untuk bot anda."),
        "NSAppleEventsUsageDescription" to ("Allow Nadi Bot to use your Mac’s apps for your bots when you confirm each request." to "Benarkan Nadi Bot menggunakan aplikasi Mac anda untuk bot anda apabila anda mengesahkan setiap permintaan."),
        "NSLocationUsageDescription" to location,
        "NSLocationWhenInUseUsageDescription" to location,
    )
}

// The Malay ones, with the iPhone app's words for the microphone. The English are in Info.plist below, which
// macOS uses for every other language. The folder is called Resources because it is added to the app's own,
// before the app is signed.
if (System.getProperty("os.name").startsWith("Mac")) {
    val macLanguages = tasks.register("macLanguages") {
        val words = rootProject.file("apps/ios/Nadi2/InfoPlist.xcstrings")
        val output = layout.buildDirectory.dir("macLanguages/Resources")
        val malay = macReasons.mapValues { it.value.second }
        inputs.file(words)
        inputs.property("malay", malay)
        outputs.dir(output)
        doLast {
            fun Any?.at(key: String) = checkNotNull((this as? Map<*, *>)?.get(key)) { "$words has no $key" }
            val microphone = "NSMicrophoneUsageDescription"
            val said = JsonSlurper().parse(words).at("strings").at(microphone).at("localizations").at("ms").at("stringUnit").at("value").toString()
            val file = output.get().file("ms.lproj/InfoPlist.strings").asFile
            file.parentFile.mkdirs()
            file.writeText((mapOf(microphone to said) + malay).entries.joinToString("") { (key, text) -> "\"$key\" = \"${text.replace("\\", "\\\\").replace("\"", "\\\"")}\";\n" })
        }
    }
    tasks.withType<AbstractJPackageTask>().configureEach {
        if (targetFormat == TargetFormat.AppImage) {
            inputs.files(macLanguages)
            freeArgs.addAll("--app-content", layout.buildDirectory.dir("macLanguages/Resources").get().asFile.path)
        }
    }
}

// The programs in Contents/Helpers: the one that sees and controls the screen, with the licences of what it is
// made of, and those that reach the Mac's own apps and its speech recognition and do the sound of a call. All are copied in before the app is signed. The packager signs what is in the Java runtime and then the app,
// so nothing would sign the helpers with the app's own certificate: they are signed here, with whatever the app was,
// each with only what it needs of macOS, and then the app again, as its signature covers what is inside it.
if (System.getProperty("os.name").startsWith("Mac")) {
    val macHelper = tasks.register<Sync>("macHelper") {
        dependsOn(":shared:computer:helperNotices", ":shared:computer:buildMacPrograms")
        val made = project(":shared:computer").layout.projectDirectory
        val target = if (System.getProperty("os.arch") == "aarch64") "aarch64-apple-darwin" else "x86_64-apple-darwin"
        from(made.file("helper/target/$target/release/nadi2-computer-helper")) { into("Helpers") }
        from(made.dir("build/mac")) { into("Helpers") }
        from(made.file("build/helper/computer-helper-notices.txt")) { into("Resources") }
        into(layout.buildDirectory.dir("macHelper"))
    }
    val keychain = providers.gradleProperty("compose.desktop.mac.signing.keychain")
    tasks.withType<AbstractJPackageTask>().configureEach {
        if (targetFormat == TargetFormat.AppImage) {
            inputs.files(macHelper)
            for (folder in listOf("Helpers", "Resources")) freeArgs.addAll("--app-content", layout.buildDirectory.dir("macHelper/$folder").get().asFile.path)
            val app = destinationDir.map { it.dir("${packageName.get()}.app").asFile }
            val signingKeychain = keychain.orNull
            val allowances = layout.projectDirectory.dir("helpers").asFile
            inputs.dir(allowances)
            val mayHaveDevTools = hasDevTools
            doLast {
                val devTools = app.get().walk().filter { it.extension == "jar" }.filter { jar -> ZipFile(jar).use { zip -> zip.entries().asSequence().any { it.name.startsWith("com/nadi2/client/desktop/dev/") } } }.toList()
                check(mayHaveDevTools == devTools.isNotEmpty()) { "Tools for developers belong in a development build and in no other. Found: $devTools" }
                fun run(vararg command: String): String {
                    val process = ProcessBuilder(*command).redirectErrorStream(true).start()
                    val said = process.inputStream.bufferedReader().readText()
                    check(process.waitFor() == 0) { "${command.take(2).joinToString(" ")} failed: $said" }
                    return said
                }
                val bundle = app.get().path
                val signedBy = Regex("^Authority=(.+)$", RegexOption.MULTILINE).find(run("codesign", "--display", "--verbose=2", bundle))?.groupValues?.get(1)
                // Without a certificate, as in a development build, the signature names nobody.
                val how = if (signedBy == null) listOf("--sign", "-") else listOf("--sign", signedBy, "--timestamp", "--options", "runtime") + signingKeychain?.let { listOf("--keychain", it) }.orEmpty()
                val sign = listOf("codesign", "--force") + how
                for ((program, name) in listOf("nadi2-computer-helper" to "computer-helper", "nadi2-mac-apps" to "mac-apps", "nadi2-speech" to "speech", "nadi2-call-sound" to "call-sound")) {
                    val needs = allowances.resolve("$name.plist").takeIf { it.exists() }?.let { listOf("--entitlements", it.path) }.orEmpty()
                    run(*(sign + listOf("--identifier", "com.nadi2.desktop.$name") + needs + "$bundle/Contents/Helpers/$program").toTypedArray())
                }
                run(*(sign + listOf("--preserve-metadata=identifier,entitlements", bundle)).toTypedArray())
                run("codesign", "--verify", "--strict", "--deep", bundle)
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = if (hasDevTools) "com.nadi2.client.desktop.dev.DevMainKt" else "com.nadi2.client.desktop.MainKt"
        if (hasDevTools) {
            // Without this the packager goes back to the main source set.
            disableDefaultConfiguration()
            from(tools)
        }
        jvmArgs += desktopJvmArgs
        // Where the packaged Mac app finds its updates: the address of a folder with beta-mac.json. Without
        // it, as in every local and CI build, the app never looks for any. See docs/releasing.md.
        providers.gradleProperty("nadi2.updateFeed").orNull?.let { feed ->
            check(!Regex("https?://downloads\\.(nadi2\\.com|nadi\\.bot)/+mac(/.*)?", RegexOption.IGNORE_CASE).matches(feed)) { "$feed is the Stable release line's feed, which this app never reads" }
            jvmArgs += "-Dnadi2.updates.feed=$feed"
        }

        nativeDistributions {
            // How each language and region writes dates; without it the packaged app knows only American English.
            modules("jdk.localedata")
            // The line to the server over which bots use this computer.
            modules("java.net.http")
            // macOS is the primary desktop target. Windows and Linux packages build from the same code.
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "Nadi Bot"
            packageVersion = "2.0.0"
            description = "Nadi Bot desktop client"
            vendor = "Denomy"
            copyright = "Copyright 2026 Denomy"
            licenseFile.set(rootProject.file("LICENSE"))

            macOS {
                // The Compose desktop plugin has one bundle id per build, not one per build type.
                // Local and CI builds default to the dev id so they sit beside the installed app.
                // A release build passes -Pnadi2.macBundleId=com.nadi2.desktop. See docs/releasing.md.
                iconFile.set(layout.projectDirectory.file("icons/icon.icns"))
                val bundle = macBundleId
                bundleID = bundle
                // Links that open a screen of the app. A dev build has a scheme of its own, so it takes no links from the installed app.
                val linkScheme = if (bundle == "com.nadi2.desktop") "nadi2" else "nadi2dev"
                // What macOS says when it asks for the microphone, the first time someone uses it.
                infoPlist {
                    extraKeysRawXml = "<key>NSMicrophoneUsageDescription</key><string>Hear what you say when you call a bot, dictate a message or record a meeting.</string>" +
                        // Why it asks for the rest, for its bots and for dictation.
                        macReasons.entries.joinToString("") { (key, words) -> "<key>$key</key><string>${words.first}</string>" } +
                        // The app takes updates of its own release line only (MacUpdateSource).
                        "<key>NadiReleaseLine</key><string>beta</string>" +
                        "<key>CFBundleURLTypes</key><array><dict><key>CFBundleURLName</key><string>$bundle</string>" +
                        "<key>CFBundleTypeRole</key><string>Editor</string>" +
                        "<key>CFBundleURLSchemes</key><array><string>$linkScheme</string></array></dict></array>"
                }
                // Passkeys and Sign in with Apple are entitlements, and macOS refuses to open an app that has
                // one without the profile that allows it. So only a build given a profile gets them.
                if (providers.gradleProperty("nadi2.macProvisioningProfile").isPresent) {
                    provisioningProfile.set(layout.buildDirectory.file("macSigning/embedded.provisionprofile"))
                    entitlementsFile.set(layout.buildDirectory.file("macSigning/entitlements.plist"))
                }
            }
            windows { iconFile.set(layout.projectDirectory.file("icons/icon.ico")) }
            linux {
                // A Debian package name has no spaces or capitals.
                packageName = "nadi-bot"
                iconFile.set(layout.projectDirectory.file("icons/icon.png"))
            }
            // Signing and notarization are not configured here. See docs/releasing.md.
        }
    }
}
