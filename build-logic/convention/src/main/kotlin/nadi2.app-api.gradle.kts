// Generates the App API client in shared/api from the pinned OpenAPI description in openapi/app-api.json.
import com.nadi2.client.buildlogic.openapi.GenerateAppApiTask
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val generateAppApi = tasks.register<GenerateAppApiTask>("generateAppApi") {
    description = "Generates the Nadi2 App API client from openapi/app-api.json."
    group = "build"
    spec.set(layout.projectDirectory.file("openapi/app-api.json"))
    packageName.set("com.nadi2.client.api.app")
    outputDir.set(layout.buildDirectory.dir("generated/appApi/kotlin"))
}

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.named("commonMain") {
        kotlin.srcDir(generateAppApi.flatMap { it.outputDir })
    }
}
