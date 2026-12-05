package net.kikin.nubecita.buildlogic

import com.android.build.api.dsl.CommonExtension
import com.android.build.api.variant.AndroidComponentsExtension
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.specs.AndSpec
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType

/** The AGP screenshot test suite's name — also its `src/<name>/kotlin` source-set dir. */
internal const val SCREENSHOT_SUITE = "screenshotTest"

/**
 * Wires Compose Preview screenshot tests through AGP's test-suite DSL
 * (`testOptions.screenshotTests`), the replacement for the deprecated
 * standalone `com.android.compose.screenshot` plugin. Every
 * `@PreviewTest`-annotated preview in `src/screenshotTest/kotlin` is captured
 * into `src/screenshotTestDefault<Variant>/reference` and diffed on
 * subsequent runs.
 *
 * The suite targets exactly one variant: the canonical debug one —
 * `productionDebug` for modules carrying the `environment` dimension,
 * `debug` otherwise — so the throwaway `bench` flavor and the `release`
 * build type are never captured. `nubecita.android.flavors` is applied
 * after this plugin, so the choice waits for `finalizeDsl`, when the
 * flavors are known and the DSL is still mutable.
 *
 * Engine 0.0.1-alpha17 is the floor: alpha16 under test suites leaves the
 * merged R.jar off the renderer classpath, so every render fails with
 * `NoClassDefFoundError: …/R$id`.
 *
 * [extraDependencies] are catalog aliases added to the suite's
 * `implementation` on top of `ui-tooling` + the validation API.
 */
internal fun Project.configureScreenshotTests(vararg extraDependencies: String) {
    val catalogDeps =
        listOf(*extraDependencies, "androidx-compose-ui-tooling", "screenshot-validation-api")
    extensions.configure<CommonExtension> {
        testOptions.screenshotTests.create(SCREENSHOT_SUITE) {
            engineVersion = libs.findVersion("screenshot").get().requiredVersion
            dependencies {
                catalogDeps.forEach { implementation.add(libs.findLibrary(it).get()) }
            }
        }
    }
    extensions.getByType(AndroidComponentsExtension::class.java).finalizeDsl { extension ->
        val android = extension as CommonExtension
        val flavored = android.productFlavors.any { it.name == "production" }
        android.testOptions.screenshotTests
            .getByName(SCREENSHOT_SUITE)
            .targetVariants
            .add(if (flavored) "productionDebug" else "debug")
    }

    // Gradle's Test task defaults to failing when no tests are discovered.
    // Compose-using modules that don't (yet) ship a @PreviewTest legitimately
    // have an empty screenshotTest source set; let those pass for both the
    // test and update tasks so the aggregate aliases stay usable across the
    // whole build.
    tasks.withType<Test>().configureEach {
        if (name in CANONICAL_SCREENSHOT_TASKS) {
            failOnNoDiscoveredTests.set(false)
        }
    }
    // Let the validation renders come from the build cache. AGP 9.5 marks every
    // test-suite task `outputs.upToDateWhen { false }`, which Gradle treats as a
    // forced re-run that skips loading from the cache, so CI re-rendered every
    // preview on every run even with nothing changed (nubecita-3va9). The task's
    // cache key already covers what a render depends on (compiled previews and
    // their classpath, resources, reference images, layoutlib and fonts), so a
    // change to any of them still re-renders, and a failing render is never
    // cached. Registered in afterEvaluate so it runs after AGP's own
    // configuration has added the spec. Only the `test…` (validate) tasks: the
    // `update…` tasks write reference images and must always run.
    afterEvaluate {
        tasks.withType<Test>().configureEach {
            if (name in CANONICAL_SCREENSHOT_TASKS && name.startsWith("test")) {
                clearUpToDateSpecs()
            }
        }
    }
}

/**
 * Removes every `outputs.upToDateWhen` spec from this task, restoring Gradle's
 * normal up-to-date and build-cache behaviour. Gradle has no public API to
 * remove a spec, so this resets the internal `upToDateSpec` field; if a Gradle
 * upgrade renames it, the build logs a warning and keeps AGP's behaviour (slower
 * CI, never a wrong result).
 */
private fun Task.clearUpToDateSpecs() {
    val field =
        generateSequence<Class<*>>(outputs.javaClass) { it.superclass }
            .flatMap { it.declaredFields.asSequence() }
            .firstOrNull { it.name == "upToDateSpec" }
    if (field == null) {
        logger.warn("$path: could not clear upToDateWhen specs; screenshot renders will not be cached.")
        return
    }
    field.isAccessible = true
    field.set(outputs, AndSpec.empty<Any>())
}

/**
 * The canonical debug-variant screenshot suite tasks, `<test|update><Variant>`
 * + `ScreenshotTestDefaultTestSuite`. A module is either flavored
 * (`production` / `bench` `environment` dimension → `…ProductionDebug…`) or
 * not (`…Debug…`); the suite only ever targets one of them (see
 * [configureScreenshotTests]), so the two name sets are disjoint per module.
 */
internal val CANONICAL_SCREENSHOT_TASKS =
    setOf(
        "testDebugScreenshotTestDefaultTestSuite",
        "updateDebugScreenshotTestDefaultTestSuite",
        "testProductionDebugScreenshotTestDefaultTestSuite",
        "updateProductionDebugScreenshotTestDefaultTestSuite",
    )

/**
 * Register flavor-agnostic `validateScreenshots` / `updateScreenshots` lifecycle
 * aliases that fan out to whichever canonical debug-variant suite task this
 * module actually has. CI then runs a single `./gradlew validateScreenshots`
 * (and the baseline workflow a single `./gradlew updateScreenshots`) across
 * every Compose library + feature module — flavored or not — instead of
 * hand-listing each flavored module's task.
 *
 * `tasks.matching { … }` is a live collection, so the dependency resolves once
 * AGP has registered the suite tasks; depending on whichever of the disjoint
 * debug names exists selects exactly the right one.
 *
 * Applied by `nubecita.android.library.compose` and
 * `nubecita.android.wear.application` (its baselines are CI-generated).
 * Deliberately NOT applied to `:app`: its screenshot baselines are
 * Mac-generated and its CI validation is a separately-tracked deferred gap —
 * pulling it into the aggregate would surface that drift.
 */
internal fun Project.registerScreenshotAliasTasks() {
    val inShard = isInScreenshotShard(path, providers.gradleProperty(SCREENSHOT_SHARD_PROPERTY).orNull)
    tasks.register("validateScreenshots") {
        group = "verification"
        description = "Validate Compose screenshot baselines for this module's canonical debug variant."
        if (inShard) {
            dependsOn(tasks.matching { it.name in CANONICAL_SCREENSHOT_TASKS && it.name.startsWith("test") })
        }
    }
    tasks.register("updateScreenshots") {
        group = "verification"
        description = "Regenerate Compose screenshot baselines for this module's canonical debug variant."
        dependsOn(tasks.matching { it.name in CANONICAL_SCREENSHOT_TASKS && it.name.startsWith("update") })
    }
}

/**
 * `-PscreenshotShard=<i>/<n>` (1-based) limits `validateScreenshots` to the
 * modules in shard `i` of `n`, so CI can render the suites in parallel jobs.
 * Without the property every module validates, as before. `updateScreenshots`
 * is never sharded.
 */
internal const val SCREENSHOT_SHARD_PROPERTY = "screenshotShard"

/**
 * Whether the module at [projectPath] belongs to [shardSpec] (`"<i>/<n>"`, or
 * null for "every module"). Modules are assigned by a hash of their path, so a
 * new module lands in a shard with no list to maintain, and the assignment is
 * stable from run to run. A malformed spec fails the build rather than quietly
 * validating nothing.
 */
internal fun isInScreenshotShard(
    projectPath: String,
    shardSpec: String?,
): Boolean {
    if (shardSpec.isNullOrBlank()) return true
    val parts = shardSpec.split("/")
    val index = parts.getOrNull(0)?.trim()?.toIntOrNull()
    val count = parts.getOrNull(1)?.trim()?.toIntOrNull()
    if (parts.size != 2 || index == null || count == null || count < 1 || index !in 1..count) {
        throw GradleException("-P$SCREENSHOT_SHARD_PROPERTY must be <index>/<count> with 1 <= index <= count, was '$shardSpec'.")
    }
    return Math.floorMod(projectPath.hashCode(), count) == index - 1
}
