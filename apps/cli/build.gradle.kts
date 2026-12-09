plugins {
    id("nadi2.kotlin.jvm")
    application
}

dependencies {
    implementation(project(":shared:core"))
    implementation(libs.clikt)
}

application {
    applicationName = "nadi2"
    mainClass.set("com.nadi2.client.cli.MainKt")
}
