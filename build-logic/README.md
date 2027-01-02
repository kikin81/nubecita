# `build-logic/` — Gradle convention plugins

Composite build pulled into the root via `pluginManagement { includeBuild("build-logic") }` in `settings.gradle.kts`. Hosts ten class-based `Plugin<Project>` implementations that centralize the SDK versions, JVM toolchain, Compose wiring, and Hilt wiring shared across every Android module in the repo.

## The plugins

| Plugin ID | What it applies / configures | Used by |
|-----------|------------------------------|---------|
| `nubecita.android.library` | `com.android.library`, `sort-dependencies`, `compileSdk = 37`, `minSdk = 28`, Java 17 source/target, JVM 17 toolchain, `consumerProguardFiles("consumer-rules.pro")`, default test instrumentation runner, release build type with standard ProGuard files | `:core:auth` |
| `nubecita.android.library.compose` | Above + `org.jetbrains.kotlin.plugin.compose`, `buildFeatures.compose = true`, Compose BOM + base Compose deps (`ui`, `material3`, `ui-tooling-preview`, `ui-tooling` debug-only) | `:designsystem` |
| `nubecita.android.hilt` | `com.google.dagger.hilt.android`, `com.google.devtools.ksp`, `hilt-android` runtime + `hilt-android-compiler` via KSP | `:core:auth` |
| `nubecita.android.jacoco` | `jacoco`, pinned tool version, JaCoCo agent on every Test task, per-module `jacocoTestReport` over the `debug` variant | Applied transitively by `nubecita.android.library` and `nubecita.android.application` — every Android module gets it |
| `nubecita.android.feature` | Meta: `library` + `library.compose` + `hilt`, plus `:designsystem` project dep + `lifecycle-viewmodel-compose` + `lifecycle-runtime-compose` + `hilt-navigation-compose` + `navigation3-runtime` + `navigation3-ui` + `kotlinx-collections-immutable` | every `:feature:*:impl` module |
| `nubecita.android.application` | `com.android.application`, `sort-dependencies`, Compose + Hilt + KSP plugins, `compileSdk/minSdk/targetSdk`, JVM 17 toolchain, `buildFeatures.buildConfig = true; compose = true`, default release build type, base Compose + Hilt + `hilt-navigation-compose` deps | `:app` |
| `nubecita.android.benchmark` | `com.android.test` (AGP 9 brings built-in Kotlin support, so `org.jetbrains.kotlin.android` is intentionally NOT applied), `androidx.baselineprofile` (producer side, auto-generates `benchmarkRelease` + `nonMinifiedRelease` variants on `:app` — no hand-rolled build type), `sort-dependencies`, `compileSdk = 37`, `minSdk = 28`, JVM 17 toolchain, `targetProjectPath = ":app"`, `android.experimental.self-instrumenting` flag, `benchmark-macro-junit4` + `uiautomator` deps | `:benchmark` |
| `nubecita.android.flavors` | The `environment` dimension with `production` and `bench` flavors. Add it only to a module that ships a `src/bench/` source set (a network-free parallel implementation for the offline bench build); every other module resolves `production` through `missingDimensionStrategy`. It changes the module's task names: `lintProductionDebug`, not `lintDebug` | `git grep -l nubecita.android.flavors -- '*/build.gradle.kts'` lists them |
| `nubecita.android.room` | `androidx.room` Gradle plugin + `com.google.devtools.ksp`, `RoomExtension.schemaDirectory("$projectDir/schemas")`, `ksp { arg("room.generateKotlin", "true") }`, Room runtime + ktx + Room KSP compiler | `:core:database`, `:wear:data` |
| `nubecita.android.wear.application` | `com.android.application`, Compose compiler, AGP screenshot plugin (+ `validateScreenshots` / `updateScreenshots` aliases), Hilt + KSP, JaCoCo, `sort-dependencies`, `compileSdk = 37`, **`minSdk = 33`** (Wear OS 4), `targetSdk = 37`, release minify; Compose BOM + Wear Compose M3 / foundation (no phone Material 3); own `environment` dimension (`production` + `bench`, like `:app`) | `:wear:app` |

## The release version

`version` in `gradle.properties` is the app's release version; semantic-release rewrites that line on every release. Gradle gives it to every project as `project.version`, and AGP reads `project.version` into each module's lint tasks, so a module that keeps it re-runs its lint analysis after every release.

Only `:app` and `:wear:app` keep it. `nubecita.android.library` and `nubecita.android.benchmark` call `clearReleaseVersion()` (`ReleaseVersion.kt`) first, which leaves `project.version` as `unspecified`. A new convention for a module that is not an app must call it too, and a library must not read `version`.

To check after changing this: run `./gradlew :core:common:lintAnalyzeDebug`, change the `version` line, and run it again. The task must report `UP-TO-DATE`.

## Adding a new module

Modules apply one or more conventions via `alias(libs.plugins.nubecita.android.*)` and declare only what's genuinely module-specific (namespace, module-specific deps, optional build-type tweaks).

A typical library module:

```kotlin
plugins {
    alias(libs.plugins.nubecita.android.library)
}

android {
    namespace = "net.kikin.nubecita.core.something"
}

dependencies {
    // module-specific deps only
}
```

A typical Compose-using library module:

```kotlin
plugins {
    alias(libs.plugins.nubecita.android.library.compose)
}

android {
    namespace = "net.kikin.nubecita.something"
}
```

A future feature module's `:impl` half:

```kotlin
plugins {
    alias(libs.plugins.nubecita.android.feature)
}

android {
    namespace = "net.kikin.nubecita.feature.something.impl"
}

dependencies {
    api(project(":feature:something:api"))
    // additional module-specific deps
}
```

## Layout

```
build-logic/
├── README.md                                  ← this file
├── settings.gradle.kts                        ← composite root, shares ../gradle/libs.versions.toml
└── convention/
    ├── build.gradle.kts                       ← registers the ten plugin IDs
    └── src/main/kotlin/net/kikin/nubecita/buildlogic/
        ├── ProjectExtensions.kt               ← Project.libs helper
        ├── KotlinAndroid.kt                   ← configureKotlinAndroid(commonExtension)
        ├── AndroidLibraryConventionPlugin.kt
        ├── AndroidLibraryComposeConventionPlugin.kt
        ├── AndroidHiltConventionPlugin.kt
        ├── AndroidJacocoConventionPlugin.kt
        ├── AndroidFeatureConventionPlugin.kt
        ├── AndroidApplicationConventionPlugin.kt
        └── AndroidRoomConventionPlugin.kt
```

## How versions are resolved

Convention plugins look up library versions through the shared `libs` catalog:

```kotlin
val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
dependencies {
    "implementation"(libs.findLibrary("hilt-android").get())
}
```

There is no version hard-coded in the plugin sources beyond the platform-version constants (`compileSdk = 37`, `minSdk = 28`, `targetSdk = 37`, `JavaVersion.VERSION_17`). Bumping a library version in `gradle/libs.versions.toml` propagates through every module without touching `build-logic/`.

## Why composite, not `buildSrc/`

`buildSrc` changes invalidate the entire main-build cache. `includeBuild("build-logic")` keeps cache hygiene scoped to the modules that actually apply the changed plugin. Same pattern Now in Android uses (`android/nowinandroid/build-logic/`).
