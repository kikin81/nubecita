# CLAUDE.md

Nubecita is a native Android client for [Bluesky](https://bsky.app) and the AT Protocol: Kotlin, Jetpack Compose with Material 3 Expressive, MVI on `ViewModel` + `StateFlow`, Hilt, Navigation 3. No web views, and 120hz scrolling is a hard requirement.

This file holds what every task needs. Rules for one area live in `.claude/rules/` and load when you open a matching file; see the [index](#area-rules).

## Commands

```bash
./gradlew :app:assembleProductionDebug                                      # build
./gradlew :feature:feed:impl:testProductionDebugUnitTest --tests '*FeedViewModelTest'   # one test class, flavored module
./gradlew :designsystem:testDebugUnitTest --tests '*TheaterModeTest'        # one test class, unflavored module
./gradlew jacocoTestReportAggregated                                        # all unit tests + coverage
./gradlew lint lintProductionDebug                                          # Android Lint; needs both tasks, see below
./gradlew spotlessApply checkSortDependencies
./gradlew :designsystem:validateScreenshots                                 # CI (Linux) is the authority, not macOS
pre-commit run --all-files
```

- **Flavored modules have no `lintDebug` or `testDebugUnitTest`.** A module that applies `nubecita.android.flavors` has the `bench` / `production` dimension, so use `lintProductionDebug` / `testProductionDebugUnitTest`. The plain name fails with `is ambiguous`; the flavored name fails with `not found` in an unflavored module. The path does not tell you which is which, so check: `git grep -l nubecita.android.flavors -- feature/chats/impl` (no output = unflavored). `:app` and `:wear:app` are flavored through their own plugins.
- **Root `testDebugUnitTest` skips every flavored module, and root `lint` analyses their `bench` fakes instead of production code.** That is why the commands above differ from the usual ones.
- CI also compiles every module's `androidTest` sources and runs `:core:auth:testBenchDebugUnitTest`. After changing a constructor or Hilt binding that instrumented tests use, run `./gradlew compileProductionDebugAndroidTestSources compileDebugAndroidTestSources`.
- PR labels: `run-instrumented` runs `:app`'s emulator tests (other modules' run nightly only); `update-baselines` regenerates screenshot baselines on Linux and pushes them to the PR branch.

## Workflow

Work is tracked in [beads](https://github.com/steveyegge/beads) (`bd`); every change starts from an issue. The `bd-workflow` skill runs the whole procedure. On a second machine, read `docs/beads-multi-machine.md` before any `bd` command: a stale `dolt` binary silently forks the database.

- **Standalone issue:** `bd update <id> --claim`, one branch off `main`, one PR to `main`, squash-merge.
- **Epic:** one `gh stack` of PRs, one per child issue, landed together with `gh stack merge --squash --yes` so the feature cuts one release. Never branch off the epic itself, and never merge a child PR on its own (GitHub UI or `gh pr merge`): it would reach `main` alone and cut its own release.
- **Branch:** `<type>/<bd-id>-<slug>`, for example `feat/nubecita-aew-create-mviviewmodel-base-class`. bd `feature` → `feat`, `bug` → `fix`, `task` / `chore` → `chore`, `decision` → `docs`. The slug is the kebab-cased title, at most 50 characters.
- **Commits:** Conventional Commits, with `Refs: <bd-id>` in the footer. `Closes: <bd-id>` goes in the PR body only, or the squash-merge closes the issue twice.
- **PR title:** a Conventional Commit. It becomes the squash subject and decides the release: `feat` is a minor version; `fix`, `perf` and `revert` are a patch; anything else ships nothing.
- **Task tracking:** when `bd` is installed (`command -v bd`), track tasks and follow-ups there, not in a todo tool or a markdown list. When it isn't, skip the `bd` steps and say which issues need filing.
- **Pushing:** push and open a PR when asked, or when code work is ready for review. Ending a session requires neither, whatever `bd prime` says.
- `bd close` only after the merge. If scope grows, open a new bd issue instead of widening the branch.
- `main` takes changes through PRs only.

Design decisions live in `openspec/`: `specs/<capability>/` for current requirements, `changes/<name>/` for work in flight. Use the `openspec-*` skills. `openspec/references/` is inspiration, not built code.

## Architecture

- `:core:*` holds shared, mostly non-UI capabilities. `:feature:<name>:api` holds `NavKey` types only; `:feature:<name>:impl` holds screens, ViewModels and Hilt modules. `:app` is a thin shell: DI graph, `NavDisplay`s, `MainActivity`.
- Names that are easy to mix up: `:core:posts` reads posts, `:core:posting` creates them. `:core:feeds` is pinned feeds and feed generators, `:core:feed-cache` is the Room-backed timeline, `:core:feed-mapping` maps wire types to UI models. `:core:video` is the player, `:core:video-feed` the vertical feed's sources. `:core:wear-sync` runs on the phone, `:wear:data` on the watch.
- A feature that needs a tab or route before its screens exist ships `:api` first, with a placeholder registered in `:app` under `@MainShell`.
- Screens follow the project's MVI pattern (`MviViewModel`): flat UI-ready state, a sealed status for mutually exclusive modes, one-shot effects for errors and navigation. ViewModels never hold navigation state. `.claude/rules/mvi.md` has the rules and the two sanctioned exceptions.
- The app has guests: people browsing without an account. Fetch public reads with `XrpcClientProvider.reader()`; `authenticated()` is for writes and personal reads and throws for a guest. A new route is private until its `NavKey` implements `GuestAccessible`.
- A singleton that caches anything belonging to the account must contribute a `SessionClearable` (`@IntoSet`), or the next account sees the previous one's data.

## Conventions

- Formatting and lint are Spotless, ktlint with the Compose rules, and Android Lint. There is no detekt and no Robolectric.
- Pre-commit rejects these; use the replacement from the start:

  | Not | Use |
  |---|---|
  | `runCatching` in a `suspend fun` | `runCatchingCancellable` (`:core:common`) |
  | `AlertDialog` | `NubecitaAlertDialog` (keeps off a foldable's hinge) |
  | `ModalBottomSheet` | `NubecitaModalBottomSheet` (lets a hardware Esc close it) |
  | `CircularProgressIndicator` | `NubecitaWavyProgressIndicator` |

- A new string needs `values-b+es+419` and `values-pt-rBR` translations in the same PR: `MissingTranslation` is a lint error. Use the `translate-strings` skill.
- A new `CompositionLocal` must be added to `compose_allowed_composition_locals` in `.editorconfig`.
- Before adding an analytics event, a param or a GA4 dimension, read `docs/analytics.md`: params are reused, values are string buckets, and dimensions are capped at 50.
- UI work ships with `@Preview`s, screenshot tests and unit tests in the same PR.
- Never commit a whole baseline regeneration. `updateScreenshots` rewrites every image in the module, and on macOS most differ only by antialiasing noise; keep the ones your change altered.
- Device checks run on the `Nubecita_Bench_*` emulators with the offline `bench` build, installed by serial. The `Nubecita_Social` emulator holds a real signed-in session: never install a bench build on it or clear its data (`docs/adaptive-testing.md`).
- On a real phone, first check the model, the installed version, whether it is signed in, and whether its Play account gets internal builds. Uninstalling or clearing the app signs the user out, so ask first. Read a device setting before you change it, and put it back afterwards.
- Other sessions share this machine. Stop only processes and emulators you started, by id or serial. Never run `./gradlew --stop`: it kills their builds too.

## Area rules

These load on their own when you read or edit a matching file. When planning before you have opened any, read the relevant one first.

| Rule | Covers |
|---|---|
| `.claude/rules/mvi.md` | `MviViewModel`, state shape, effects, editor and post-interaction exceptions |
| `.claude/rules/navigation.md` | the two shells, adaptive dialogs and sheets, list-detail panes, entry state retention, guests |
| `.claude/rules/compose-ui.md` | surface tokens, previews, keyboard and IME insets, hinge, hardware input |
| `.claude/rules/xr.md` | Android XR: spatial UI, what the emulator and screenshot tests can't show |
| `.claude/rules/search.md` | shared search state and the second pane |
| `.claude/rules/testing.md` | JUnit 5, dispatchers, Turbine, instrumented tests |
| `.claude/rules/screenshots.md` | screenshot sources, baselines, regenerating |
| `.claude/rules/journeys.md` | which device journeys to run after touching what; bench scenarios |
| `.claude/rules/database.md` | Room schemas, migrations, entity boundaries |
| `.claude/rules/data-models.md` | what `:data:models` may contain |
| `.claude/rules/billing.md` | Nubecita Pro, `isPro`, the RevenueCat boundary |
| `.claude/rules/gradle.md` | convention plugins, flavors, adding a module |
| `.claude/rules/wear.md` | the watch app, phone relay and `wear-contract` |

Longer references are in `docs/`: `adaptive-layouts.md`, `adaptive-testing.md`, `wear-testing.md`, `design-system/surface-roles.md`, `analytics.md`, `oauth/`, `screenshots.md` (Play Store images).
