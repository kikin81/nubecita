package net.kikin.nubecita.buildlogic

import org.gradle.api.Project

/**
 * Resolves `kotlin-metadata-jvm`, which Hilt's processor uses to read Kotlin classes, to the
 * project's Kotlin version. The version Hilt depends on only understands metadata up to its own
 * release, so a newer Kotlin fails `hiltJavaCompile*` with "Provided Metadata instance has version
 * x, while maximum supported version is y". Applied by every plugin that applies Hilt.
 */
internal fun Project.alignHiltKotlinMetadata() {
    val kotlinVersion = libs.findVersion("kotlin").get().requiredVersion
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin" && requested.name == "kotlin-metadata-jvm") {
                useVersion(kotlinVersion)
                because("Hilt must read the metadata of the Kotlin version this build compiles with")
            }
        }
    }
}
