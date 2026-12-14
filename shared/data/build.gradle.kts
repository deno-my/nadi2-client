plugins {
    id("nadi2.kmp.library")
    id("nadi2.kotlin.serialization")
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":shared:core"))
            api(project(":shared:api"))
            implementation(libs.kotlinx.datetime)
        }
        jvmMain.dependencies {
            implementation(libs.java.keyring)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}
