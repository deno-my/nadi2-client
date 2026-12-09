// Generates BuildInfo.BUILD_ID in shared/core. The id is -Pnadi2.buildId when given, otherwise the UTC
// time of the last commit, so a build of the same commit always gets the same id.
import com.nadi2.client.buildlogic.GenerateBuildInfoTask
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val commitTime = providers.exec {
    commandLine("git", "log", "-1", "--format=%cd", "--date=format-local:%Y%m%d%H%M%S")
    environment("TZ", "UTC")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().ifEmpty { "00000000000000" } }

val generateBuildInfo = tasks.register<GenerateBuildInfoTask>("generateBuildInfo") {
    description = "Generates BuildInfo.kt with the build id."
    group = "build"
    buildId.set(providers.gradleProperty("nadi2.buildId").orElse(commitTime))
    packageName.set("com.nadi2.client.core")
    outputDir.set(layout.buildDirectory.dir("generated/buildInfo/kotlin"))
}

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.named("commonMain") {
        kotlin.srcDir(generateBuildInfo.flatMap { it.outputDir })
    }
}
