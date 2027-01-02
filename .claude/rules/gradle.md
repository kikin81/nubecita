---
paths:
  - "**/*.gradle.kts"
  - "gradle/libs.versions.toml"
  - "build-logic/**"
---

# Gradle

- Every Android module applies a convention plugin from `build-logic/`; a module's build file declares only its namespace and its own dependencies. The plugin roster and the steps for a new module are in `build-logic/README.md`.
- `nubecita.android.flavors` goes on a module only when it ships a `src/bench/` source set: a network-free parallel implementation for the offline bench build. Everything else stays single-variant and resolves `production` by itself. `nubecita.android.feature` does not imply it.
- After adding or removing the flavors plugin, the module's task names change (see Commands in `CLAUDE.md`), and so does its baseline folder.
- Only `:app` and `:wear:app` have the release version. Every other module's `project.version` is `unspecified` (`clearReleaseVersion()` in `build-logic/`), so a version bump does not re-run its lint; do not read `version` in a library. `build-logic/README.md` has the check.
- `./gradlew checkSortDependencies` covers every module; CI fails on unsorted dependency blocks. `./gradlew sortDependencies` fixes them.
- Compose stability reports: `./gradlew :app:assembleRelease -PcomposeReports=true -PdebugSignedRelease=true`, written to `<module>/build/compose_compiler/`.
