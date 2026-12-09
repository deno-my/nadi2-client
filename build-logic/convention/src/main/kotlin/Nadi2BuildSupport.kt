import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

/** Access to the shared version catalog from convention plugins. */
internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.versionInt(alias: String): Int =
    findVersion(alias).get().requiredVersion.toInt()

internal fun VersionCatalog.versionString(alias: String): String =
    findVersion(alias).get().requiredVersion

/**
 * Turns a project path such as ":shared:core" into the Kotlin package and
 * Android namespace "com.nadi2.client.core".
 */
internal fun Project.nadi2Namespace(): String =
    "com.nadi2.client." + name.replace('-', '.')
