package net.kikin.nubecita.buildlogic

import org.gradle.api.Project

/**
 * Takes the release version off a module that is not an app.
 *
 * `version` in `gradle.properties` is the app's release version, and Gradle
 * hands it to every project as `project.version`. Only `:app` and `:wear:app`
 * put it in what they build, but AGP reads `project.version` into every lint
 * task as the input `projectInputs.mavenVersion`. So each release's one-line
 * version bump gave every module's lint tasks new inputs, and none of them was
 * up to date or came from the build cache on the release commit
 * (nubecita-218k).
 *
 * Call this from the convention plugin of any module that does not ship under
 * the release version, before applying the Android plugin. It changes this
 * project only; the root project keeps the version from `gradle.properties`.
 */
internal fun Project.clearReleaseVersion() {
    version = Project.DEFAULT_VERSION
}
