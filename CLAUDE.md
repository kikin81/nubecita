# CLAUDE.md

## Project overview

Nubecita — a fast, lightweight, native Android client for [Bluesky](https://bsky.app) and the AT Protocol. Kotlin 2.3 + Jetpack Compose with Material 3 Expressive, MVI on `ViewModel` + `StateFlow`, Hilt for DI. 100% native; 120hz scrolling is a hard requirement.

Stack: Coil 3 (images), Media3 (video), `atproto-kotlin` SDK (networking), DataStore + Tink (encrypted OAuth sessions), Room (offline caches — `:core:database` is wired), Navigation 3. Firebase Analytics + Crashlytics + App Check are integrated.

## Key commands

```bash
./gradlew :app:assembleDebug
./gradlew jacocoTestReportAggregated                   # whole-repo unit tests + coverage (root testDebugUnitTest skips every flavored module)
./gradlew spotlessCheck lint :app:checkSortDependencies
./gradlew :designsystem:validateScreenshots             # validate against committed screenshot baselines
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest  # Macrobenchmark, needs connected device/emulator

# Compose Compiler stability + recomposition reports (perf audits)
./gradlew :app:assembleRelease -PcomposeReports=true -PdebugSignedRelease=true
# reports land at <module>/build/compose_compiler/

pre-commit run --all-files
```

## Workflow

All work is tracked in [beads](https://github.com/steveyegge/beads) (`bd`). Every change starts from a bd issue. There are two landing paths, and the bd issue's shape picks which one:

- **Standalone issue** (bug, chore, task, one-off feature) → one short-lived branch + one PR to `main`. This is the **Loop** below and it is unchanged.
- **Epic** (a parent with children) → a **`gh stack` PR stack**, one PR per child, landed with a single atomic merge so the whole feature reaches `main` in one push and cuts **one** semantic release. See **Epics: stacked PRs**.

When using Claude Code, the `bd-workflow` skill automates both paths; without it, the steps below are the convention.

**Working from a second machine?** Read `docs/beads-multi-machine.md` **first**. The bd database syncs across machines via the DoltHub remote (`bd dolt push`/`pull`), and a stale/shadowed `dolt` binary will silently fork it (the symptom is `table has unknown fields`). That runbook covers the required per-machine `dolt` setup, the pull-first/push-last session loop, and fork recovery — the canonical source of truth is the Dolt remote, never `.beads/issues.jsonl`.

### Loop

For a **standalone** issue — one branch, one PR, one release:

1. `bd ready` — pick an unblocked issue.
2. `bd update <id> --claim`.
3. Create a branch named `<type>/<id>-<slug>` off `main`.
4. Commit with Conventional Commits; reference the bd id in the body footer.
5. Open a PR with `Closes: <id>` in the body.
6. `bd close <id>` after merge.

### Epics: stacked PRs

An epic lands as **one `gh stack` PR stack**, not as N independent PRs to `main`. Each bd child is one branch and one PR; PR 1 targets `main` and each subsequent PR targets the branch below it. Nothing reaches `main` until the whole stack merges in a single atomic operation — so the internal build never sees a half-built feature, and semantic-release cuts exactly one version for the whole epic.

Unchanged from the standalone path: the openspec docs PR still goes to `main` on its own, the bd epic + children are still created up front, branch names still follow `<type>/<bd-id>-<slug>`, and you still never branch off the epic itself — the children are the branches.

| Step | Command |
|---|---|
| First child | `gh stack init <type>/<child-1>-<slug>` (base defaults to `main`) |
| Each next child | `gh stack add <type>/<child-N>-<slug>` |
| Publish / refresh the PRs | `gh stack submit` |
| After feedback on a lower PR | `gh stack sync` → `gh stack submit` |
| Land the whole feature | `gh stack merge --squash --yes` |

One stack per epic, however deep it runs. Each child PR is titled as a Conventional Commit — on the atomic squash-merge that title becomes its commit subject on `main` — and carries `Closes: <child-id>` in its body. After the stack merges, `bd close` every child **and** the epic, then archive the openspec change.

#### Gating a stack

Running the full pre-PR gate on every branch is wasted work when only the top of the stack represents the finished feature. Split it:

- **Each child branch**, before `gh stack submit`: lint the touched modules only. Lint compiles, so this still catches a broken layer at the layer that broke it.
- **The top branch**, before `gh stack merge`: the full gate — `./gradlew :app:assembleDebug`, every touched module's lint, and the compose-expert review run against the **cumulative** stack diff (`git diff origin/main...HEAD` from the top branch), not the top PR's own diff. A stack's Compose surface is the union of its children.

CI still runs on every PR in the stack, unchanged.

**Flavored modules have no `lintDebug` / `testDebugUnitTest` task.** A flavored module carries the `bench` / `production` `environment` dimension, so the unqualified task names fail with `task 'lintDebug' is ambiguous`. Use the flavored names:

| Instead of | Run |
|---|---|
| `:<module>:lintDebug` | `:<module>:lintProductionDebug` |
| `:<module>:testDebugUnitTest` | `:<module>:testProductionDebugUnitTest` |
| `:<module>:updateDebugScreenshotTestDefaultTestSuite` | `:<module>:updateProductionDebugScreenshotTestDefaultTestSuite` |
| `:<module>:testDebugScreenshotTestDefaultTestSuite` | `:<module>:testProductionDebugScreenshotTestDefaultTestSuite` |

**Which modules are flavored is NOT predictable from the module path** — it does not follow the `:core:*` / `:feature:*` split in either direction. A module is flavored **iff its `build.gradle.kts` applies `nubecita.android.flavors`**, which per that plugin's contract is exactly the modules shipping a `src/bench/` source set (a network-free parallel implementation for the offline `:app:benchBenchmarkRelease` build). Everything else stays single-variant and picks up `production` transitively via `missingDimensionStrategy`. `nubecita.android.feature` does **not** imply flavors — all 20 `:feature:*:impl` modules apply it, but only 7 are flavored.

As of 2026-12-10 that is 7 of 20 `:feature:*:impl` modules (`chats`, `composer`, `feed`, `notifications`, `profile`, `search`, `starterpack`) and 20 of 36 `:core:*` modules — so most feature modules take the *plain* names while about half of `:core:*` takes the *flavored* ones, and neither split is a rule you can apply by path. `:designsystem` and `:data:models` are unflavored; `:app` and `:benchmark` declare the dimension through their own convention plugins.

Don't infer it — check:

```bash
git grep -l nubecita.android.flavors -- '*/build.gradle.kts'   # every flavored module
git grep -l nubecita.android.flavors -- <module-directory>     # just this one (no output = unflavored)
```

`<module-directory>` is a slash path (`feature/chats/impl`), not a Gradle path (`:feature:chats:impl`). Use `git grep`, not `grep -r`: it skips `build/` output, which otherwise floods the result with generated copies. Ignore `build-logic/convention` in the repo-wide list — it *registers* the plugin rather than applying it, so it is not itself a flavored module (28 hits, 27 flavored modules). `./gradlew :<module>:tasks --all | grep -i unittest` is the slower confirmation.

The two failure modes read differently: an unflavored module rejects a flavored name with `task 'testProductionDebugUnitTest' not found in project`, while a flavored module rejects the plain name with `is ambiguous`.

#### Stack guardrails

- **Never merge a child PR from the GitHub UI.** A single-PR merge lands on `main` alone and cuts its own release — the exact regression stacks exist to prevent. `gh stack merge` is the only merge path for a stack.
- **Copilot reviews only at PR-open, not every stack child, and cannot be triggered.** The `Copilot review for default branch` ruleset fires ~2 s after a PR targeting `main` is opened. Children that target the branch below them sometimes get a review at open too: in the `nubecita-3aa1` stack Copilot reviewed #1306 and #1314–#1317, all based on stack branches, and not the other children; what decides it is not known, so don't count on it. The REST call (`POST /repos/{owner}/{repo}/pulls/{n}/requested_reviewers` with the literal `Copilot` handle) **returns 200 and registers nothing — on any PR, with either `-f` or `-F`**; verified against both #871 (base = a stack branch) and #869 (base = `main`). Don't put it in a workflow. It also means **no PR regains a Copilot review after a push**, so Copilot's verdict always describes the opening commit. **Gemini reviews every PR in the stack and is re-requestable** via `gh pr comment <n> --body "/gemini review"` — that plus the top-of-stack full gate and human review is the real coverage. Widening the ruleset beyond the default branch is a repo-settings change, not a workflow one.
- **Screenshot-baseline updates restack everything above them.** The `update-baselines` label pushes to a PR's head branch; if that's a lower branch, run `gh stack sync` + `gh stack submit` afterwards. Every restack re-fires CI on all branches above, so batch review fixes rather than pushing one at a time.
- **Never commit the whole output of a baseline regeneration.** `updateProductionDebugScreenshotTestDefaultTestSuite` rewrites *every* baseline in the module, and on macOS most come back with 1/255 antialiasing noise on a handful of pixels. Diff them against `HEAD` and keep only the images your change actually altered; `git checkout --` the rest. Committing the noise churns the diff and can pin a rendering that CI's Linux host disagrees with. Local `test*ScreenshotTestDefaultTestSuite` is **not** a usable gate on macOS — it already fails on a clean `main` checkout — so regenerate and triage locally, and let CI's `screenshot` job be the authority.
- **Zero unresolved threads is not evidence of review.** Neither Gemini nor Copilot re-reviews on push, so a commit no bot has looked at raises no threads and reads identically to one reviewed and found clean. Before landing, compare each PR's last commit timestamp against its newest bot review (`gh api /repos/{owner}/{repo}/pulls/{n}/commits --jq '.[-1].commit.committer.date'` vs. the newest `reviews[].submittedAt`); if the review is older, re-request with `gh pr comment <n> --body "/gemini review"`. A stack multiplies the exposure — one restack silently invalidates the review on every branch above it.
- **The release type is the maximum across the stack.** One `feat:`-titled child PR makes the whole epic a minor release; an all-`chore:`/`refactor:` stack cuts nothing. Relabel one child PR title to `feat` when the epic needs to reach Play.
- **Verify the one-push assumption before trusting it** (see below).

#### Pre-flight: confirm the atomic merge is one push

This model depends on GitHub's atomic stack merge updating `main` in a **single push event**. If it instead lands N sequential ref updates, `Release` fires N times (`concurrency.cancel-in-progress: false` queues them all) and the epic cuts N versions.

Count the `Release` runs immediately after the **first** stack lands:

```bash
gh stack merge --squash --yes
gh run list --workflow=release.yaml --limit 5
```

**1 run** confirms the model. **N runs** means the atomic merge lands sequential ref updates, and the epic cut N versions — fall back to an integration branch: make `feat/<epic-id>-<slug>` the stack trunk (`gh stack init --base feat/<epic-id>-<slug> …`), merge children into it, and land the epic with one rebase-merge PR from the trunk to `main`.

The `nubecita-47cg` "Follows you" stack (PRs #870 → #871) is the live first case. A real 2-PR stack answers this with better fidelity than a synthetic `chore:` probe and leaves no throwaway commits to revert; the only exposure if the answer is wrong is one extra version number.

### Branch names

`<type>/<bd-id>-<slug>` where `<type>` is a Conventional Commit type (`feat`, `fix`, `chore`, `refactor`, `docs`, `test`, `perf`, `ci`, `build`, `style`). Infer from the bd issue type: `feature`→`feat`, `bug`→`fix`, `task`/`chore`→`chore`, `decision`→`docs`. Slug = kebab-cased title, capped at 50 chars. Never branch off an epic — work a child issue.

Example: `feat/nubecita-aew-create-mviviewmodel-base-class-and-mar`

### Commits

Conventional Commits via commitizen/commitlint. One bd issue per branch; reference it in the footer:

```
feat(mvi): add MviViewModel base class and marker interfaces

Introduce UiState/UiEvent/UiEffect markers plus abstract
generic MviViewModel<S,E,F> exposing StateFlow + buffered
effects Channel.

Refs: nubecita-aew
```

Use `Refs:` on work-in-progress commits. `Closes: <bd-id>` goes in the **PR body only**, not in every commit — otherwise a squash-merge double-closes.

### Rules of thumb

- One bd issue per branch. If scope grows, spawn a new bd issue — and if the work is an epic, that new issue becomes another branch in the same stack.
- PR title should be Conventional — on squash-merge it becomes the commit subject, for a standalone PR and for every PR in a stack alike. (Currently enforced only by the local `commit-msg` pre-commit hook, not CI.)
- `bd close` only after the PR merges. For an epic, that means after `gh stack merge` — close every child and the epic together.
- An epic is "done" when its stack merges, not when its last child PR is approved. One epic, one release.

## Conventions

- JDK 17 (`.java-version`), auto-downloaded via Foojay.
- Spotless + ktlint 1.4.1 + Compose rules.
- Conventional Commits enforced by commitlint.
- `main` is protected; feature branches + PRs only.
- Add `run-instrumented` label to a PR to trigger the CI instrumented-test job (off by default).
- Analytics events live in `:core:analytics` (`AnalyticsEvent.kt`). Before adding an event or param, or registering a GA4 custom dimension, read `docs/analytics.md`: the registry of every dimension and the question it answers, and the rules (string buckets, reuse param names, the 50-dimension cap, register before release).

### Module conventions

Non-UI shared capabilities live under `:core:*`. Feature modules follow the Navigation 3 api/impl split: `:feature:<name>:api` holds `NavKey` types only, `:feature:<name>:impl` holds screens, ViewModels, and Hilt modules that contribute `@IntoSet EntryProviderInstaller` multibindings. `:app` stays a thin shell that aggregates the DI graph, wires `NavDisplay`, and hosts `MainActivity`.

Every Android module's `build.gradle.kts` applies one of the convention plugins shipped by the `build-logic/` composite build. The plugins centralize SDK versions, JVM toolchain, Compose wiring, and Hilt wiring. Modules declare only their namespace and module-specific deps. Plugin roster and "how to add a new module" recipe: `build-logic/README.md`.

| Plugin | Module type |
|--------|-------------|
| `nubecita.android.library` | Non-UI library (`:core:*` without Compose) |
| `nubecita.android.library.compose` | Compose-using library (`:designsystem`, `:core:common`) |
| `nubecita.android.hilt` | Add-on for library modules that use Hilt |
| `nubecita.android.feature` | `:feature:*:impl` modules (meta: library + compose + hilt + common feature deps) |
| `nubecita.android.application` | `:app` only |
| `nubecita.android.benchmark` | `:benchmark` only (AGP test variant + baseline profile producer) |
| `nubecita.android.room` | Add-on for modules that own Room entities/DAOs (`:core:database`) |
| `nubecita.android.wear.application` | `:wear:app` only (Wear OS app: minSdk 33, Wear Compose M3, own `production`/`bench` flavors like `:app`) |
| `nubecita.android.flavors` | Add-on for modules shipping a `src/bench/` source set (adds the `bench`/`production` `environment` dimension — see the flavored-module task names above) |
| `nubecita.android.jacoco` | Applied transitively by `library` and `application` (not `benchmark`) — all library and application modules get it automatically |

#### Feature-module sequencing: `:api`-only stubs

When a feature is named in a navigation surface (e.g. a tab in `MainShell`) before its real screens are written, ship the `:feature:<name>:api` module first — `NavKey` types only — and let `:app` register a placeholder Composable for that key under `@MainShell`. The full `:feature:<name>:impl` module lands later in the feature's own epic. This keeps the navigation chrome shippable independently of any feature's content readiness, and the placeholder rendering migrates cleanly when `:impl` arrives (delete the `:app`-side placeholder provider, add the new module's `@MainShell` provider — no bridging artifacts).

#### Two-shell `EntryProviderInstaller` qualifier convention

`:app` hosts two `NavDisplay` instances:

- The **outer** `NavDisplay` in `app/Navigation.kt` (`Splash → Login → Main`).
- The **inner** `NavDisplay` inside `MainShell` (the four top-level tabs and any sub-routes pushed onto a tab's stack).

Each `:feature:*:impl` module that contributes a `@Provides @IntoSet EntryProviderInstaller` MUST annotate the provider with exactly one of `@OuterShell` or `@MainShell` (defined in `:core:common:navigation`). The qualifier decides which `NavDisplay` collects the entry — an unqualified provider is dropped by both. Login goes on `@OuterShell`; everything tab-related (Feed, Search, Chats, Profile, sub-routes like Settings or PostDetail) goes on `@MainShell`.

### Module map

```
app/                     thin shell; aggregates DI, hosts NavDisplay + MainActivity
build-logic/             composite build with ten Gradle convention plugins
core/
  actors/                mute / block / follow relationships (ActorRepository, MuteRepository, BlockRepository)
  analytics/             provider-agnostic AnalyticsClient
  auth/                  OAuth session storage + token refresh (Tink-encrypted DataStore)
  billing/               SDK-agnostic Pro entitlement + purchase boundary (RevenueCat impl, anonymous appUserID)
  bookmarks/             BookmarkRepository
  common/                MVI base, navigation qualifiers, coroutine dispatchers, time utils
  database/              Room database, entities, DAOs, migrations
  drafts/                post and thread drafts on the Bluesky account (`app.bsky.draft.*`): DraftRepository, device-local draft images
  feed-cache/            Room-backed feed cache (FeedRepository, refresher, eviction)
  feed-mapping/          atproto wire types → UI model mappers (PostUi, EmbedUi, AuthorUi)
  feeds/                 feed generators, pinned feeds, feed view preferences
  image/                 image pick / encode / crop (ImagePicker, ImageEncoder)
  klipy/                 GIF provider (Klipy API) repository + paging
  logging/               logging abstraction
  moderation/            content moderation domain
  post-interactions/     like / repost / follow primitives; also the shared follow state (`FollowOverlay`, `FollowToggle`)
  post-interactions-ui/  shared `rememberPostInteractions` Composable helper
  post-translation/      per-post translation coordinator + Room cache
  post-translation-ui/   `rememberPostTranslations`, auto-translate offer
  posting/               post-creation domain (ComposerError, ComposerAttachment)
  posts/                 post fetching repositories
  preferences/           DataStore preferences (non-encrypted, user settings)
  profile/               profile fetching (getProfile XRPC)
  push/                  FCM token registration + notification handling
  review/                Play In-App Review
  suggestions/           Bluesky suggestion endpoints (onboarding accounts, suggested feeds) + interests save
  testing/               JVM test helpers (MainDispatcherExtension)
  testing-android/       androidTest helpers (HiltTestRunner, HiltTestActivity, MockEngineModule)
  translation/           on-device ML Kit translation engine + language identification
  update/                Play In-App Update (InAppUpdateController, UpdatePolicy)
  video/                 Media3 / ExoPlayer coordinator (single-player, HLS)
  video-feed/            vertical video feed sources (trending, author)
  video-upload/          video upload repository + limits
  wear-contract/         phone↔watch Data Layer contract (paths, capabilities, versioned DTOs)
  wear-sync/             phone-side watch publishers / handlers (feed, DMs, session, actions)
  widget-sync/           home-screen widget refresh + image prefetch scheduling
data/
  models/                @Stable UI data classes (PostUi, AuthorUi, EmbedUi, etc.)
designsystem/            M3 Expressive tokens, components, preview wrappers
feature/
  bookmarks/{api,impl}   saved posts list
  chats/{api,impl}       conversation list + DM thread
  composer/{api,impl}    post composer (threads of up to 25 posts, grapheme counter, language picker, mention typeahead)
  feed/{api,impl}        Following timeline with paginated scroll
  feeds/{api,impl}       manage pinned feeds
  livenow/{api,impl}     the card a live avatar opens (stream preview, "Watch now"); an `adaptiveSheet()` route
  login/{api,impl}       OAuth login (outer shell)
  mediaviewer/{api,impl} zoomable image / HLS video lightbox (telephoto)
  moderation/{api,impl}  moderation actions
  notifications/{api,impl} notifications list
  onboarding/{api,impl}  onboarding flow
  paywall/{api,impl}     custom Compose Nubecita Pro paywall (plan picker, purchase/restore)
  postdetail/{api,impl}  thread view (ancestors + focus + replies)
  profile/{api,impl}     user profile with hero + Posts/Replies/Media tabs
  search/{api,impl}      search with typeahead, posts/people/feeds/packs tabs, post filters, Trending + Explore landing, and recent search
  starterpack/{api,impl} starter pack screen (header, feeds, members) opened from search results and the Explore pane
  settings/{api,impl}    settings screen
  videoplayer/{api,impl} inline video player
  videos/{api,impl}      vertical trending video feed
  widgets/{api,impl}     Glance home-screen widgets
benchmark/               Macrobenchmark + BaselineProfile generator
wear/
  app/                   Wear OS companion app (Wear Compose M3 + Nav3; phone-relayed, offline)
openspec/                specs/ and changes/ for design decisions
docs/                    design system docs, OAuth docs
```

### MVI conventions

Every screen's presenter extends `net.kikin.nubecita.core.common.mvi.MviViewModel<S, E, F>`. Declare a per-screen `data class FooState : UiState`, `sealed interface FooEvent : UiEvent`, and `sealed interface FooEffect : UiEffect`.

State is **flat** and UI-ready: concrete fields (`isLoading: Boolean`, `items: ImmutableList<T>`, etc.), never a VM-layer sum type like `Async<T>`. Composables read `state.isLoading` / `state.items` directly — no `when` on a remote-data wrapper at the UI boundary. List-typed fields use `ImmutableList` from `kotlinx.collections.immutable` so Compose can treat them as `@Stable` and skip recomposition.

The flat-fields rule applies to **independent** flags — fields whose values can vary independently (e.g., `isLoading` and `errorMessage` both true mid-error-clear). For **mutually-exclusive view modes** — sets of states where exactly one is active and multiple-true combinations would be invalid (e.g., a feed's `idle / initial-loading / refreshing / appending / initial-error` lifecycle) — declare a per-screen `sealed interface FooStatus` (or `FooLoadStatus`, `FooMode`) and expose it as a single field on `FooState`. The host composable branches via `when (state.status)` and the type system makes invalid combinations unrepresentable. The decision rule: flat boolean when two flags can legitimately coexist; sealed status sum when the flags are mutually exclusive and a "exactly one true at a time" invariant would otherwise need to be enforced by reducer code. This is NOT a license to wrap remote data in `Async<T>` — sealed status sums are per-screen, named after the screen's specific lifecycle (`FeedLoadStatus`, not `FetchState<T>`), and may carry per-variant payloads (e.g., `data class InitialError(val error: FeedError) : FeedLoadStatus`).

Errors route through a `sealed interface FooEffect : UiEffect` (typically `ShowError(val message: String)`), collected once in the screen's outermost composable via a single `LaunchedEffect` and surfaced as a Snackbar/Scaffold. Sticky error state, if needed for a screen, goes into the flat state explicitly (e.g. `errorBanner: String? = null`) — but the default is non-sticky snackbar via effect.

**Tab-internal navigation also flows through `UiEffect`.** When a screen inside `MainShell` needs to push a sub-route (e.g. tapping an author handle in a Feed post → Profile screen), the ViewModel emits `NavigateTo(target: NavKey)` (or a per-screen sealed effect with a similar shape). The screen Composable collects the effect and calls `LocalMainShellNavState.current.add(target)`. **ViewModels never inject the navigation state holder** — `MainShellNavState` is reachable only via `CompositionLocal`, which a ViewModel can't access. This keeps the MVI boundary clean and matches the error-routing pattern. The outer `:core:common:Navigator` (Splash/Login/Main routing) remains Hilt-injectable into ViewModels for that pre-shell lifecycle.

Inline `Flow.onEach { setState }.catch { setState(isLoading = false); sendEffect(ShowError(...)) }.launchIn(viewModelScope)` for remote data; inline `viewModelScope.launch { try { ... } catch { sendEffect(...) } }` for one-shot commands. Don't wrap these in a foundation helper until we have ≥3 screens using the identical shape.

Non-goals of the base class (do not add these without a separate proposal):
- No `Async<T>` / `Result<T>` wrapper types at the VM→UI boundary.
- No `launchSafe` / `collectSafely` helpers on the base — inline the `.catch` / `try { } catch { }` at each call site so the state-recovery shape stays visible.
- No Mavericks / Orbit / MVIKotlin or any MVI framework — stay on Jetpack + coroutines primitives.
- No `SavedStateHandle` plumbing in the base. Screens that need process-death persistence inject `SavedStateHandle` directly via Hilt.
- No inbound event `SharedFlow` / debounce / throttle in the base. Per-screen concerns (search typeahead, autocomplete, draft autosave, firehose sampling) build their own `MutableSharedFlow<E>` inside the feature VM.

#### Sanctioned MVI exception: editor surfaces own a Compose `TextFieldState`

Editor screens (text input where the IME and cursor must stay in lock-step with the field) MAY hold a Compose `androidx.compose.foundation.text.input.TextFieldState` outside `UiState` and observe it via `snapshotFlow`, instead of routing every keystroke through `handleEvent` / `setState`. The screen Composable wires the `OutlinedTextField(state = …)` overload directly. The composer has one field per post of a thread, each held by that post's `ComposerPostEditor` (`:feature:composer:impl`, `internal/ComposerPostEditor.kt`); the screen reaches each post's field with `viewModel.textFieldState(postId)` (`textFieldState` without an id is the active post's). This is the **only** sanctioned departure from "the VM owns canonical state and the UI is a pure projection" — it exists because the value/onValueChange round-trip is the canonical source of cursor-jump bugs once the reducer does any non-trivial work (e.g. cursor-aware token detection, debounced typeahead queries).

The exception is bounded:

- It applies to editor surfaces only — non-editor screens continue to own their state in the VM and project it through `UiState`.
- The text field's text and selection are the only state that lives outside `UiState`. Derived projections like `graphemeCount` / `isOverLimit` stay on `UiState` (per post, on `ComposerPostState`), updated by that post's `snapshotFlow` collector so existing UI gates don't change shape.
- Tests that mutate `textFieldState` programmatically MUST drive the snapshot system manually via `Snapshot.sendApplyNotifications()` + `testScheduler.runCurrent()` — there is no recomposer in unit tests.

Reference implementation: `:feature:composer:impl/ComposerViewModel` and `ComposerPostEditor`. Rationale: `openspec/changes/add-composer-mention-typeahead/design.md` (decisions §1 and §2).

#### Sanctioned MVI exception: post-interaction screens delegate via `PostInteractionHandler by handler`

Screens that host post cards (like, repost, share, overflow menu) MAY have their ViewModel implement `PostInteractionHandler` via Kotlin `by` delegation — `class FooViewModel : MviViewModel<…>(…), PostInteractionHandler by handler` — where `handler: PostInteractionHandler` is an injected constructor parameter backed by `DefaultPostInteractionHandler`. The screen Composable calls `viewModel.onLike(post)` / `viewModel.onRepost(post)` / etc. directly (not via `handleEvent`) since those methods are delegation-forwarded.

The exception is bounded:

- The VM's `init` calls `handler.bind(surface, viewModelScope)` and does NOT forward `InteractionEffect` onto its own effect channel (the helper observes the channel directly — see the next bullet). `bind` is additive: the VM still installs its own screen-specific collectors (e.g. the `cache.state → list` merge).
- The handler's `tapMarkers` (the like/repost count-animation cue) are returned by `rememberPostInteractions`. A surface MAY also mirror `handler.tapMarkers` into its `UiState` when its stateless `*Content` reads the markers from state — the Feed does this to keep its committed screenshot baselines byte-identical during migration; new surfaces can instead consume the helper's returned `tapMarkers` directly and skip the mirror.
- Interaction side-effects are observed DIRECTLY by the shared `rememberPostInteractions(handler, …)` Composable helper in `:core:post-interactions-ui`, which collects `handler.interactionEffects` (share sheet, clipboard, error / coming-soon snackbars, composer / report / block navigation). The VM's own `UiEffect` channel is reserved exclusively for screen-specific concerns (navigation to post detail, author profile, media viewer, etc.).
- The VM MUST override `onOverflowAction` for any actions it handles locally (e.g. `MuteAuthor`/`UnmuteAuthor` with optimistic remove + rollback); all other overflow actions delegate to `handler.onOverflowAction`.
- `onReply` / `onQuote` in screens that handle those natively (e.g. Feed's inline composer entry points) bypass the handler entirely — the screen's `PostCallbacks` routes them directly without calling `viewModel.onReply`/`viewModel.onQuote`.
- `PostInteractionHandler` is unscoped in Hilt — each ViewModel injection gets a fresh `DefaultPostInteractionHandler` instance.
- Tests assert interaction effects on `vm.interactionEffects` (the delegated handler channel) — NOT on `vm.effects` (the VM's own `UiEffect` channel). Integration-level handler behaviour is covered by `DefaultPostInteractionHandlerTest`.

Reference implementation: `:feature:feed:impl/FeedViewModel` (PR1 of epic nubecita-58dy — post-detail and profile migrate in later PRs of the same epic).

### Tab re-tap / scroll-to-top convention

`MainShell` provides `LocalTabReTapSignal` — a `CompositionLocal<SharedFlow<Unit>>`. Any feature screen that wants to respond to a tab re-tap (scroll to top, etc.) reads this local and launches a `collectLatest` in a `LaunchedEffect`. **ViewModels do not observe this signal** — it terminates at the screen Composable only, because scroll state is a Compose runtime concern, not a VM state field.

### Keyboard / IME insets inside `MainShell`

Screens hosted by `MainShell`'s inner `NavDisplay` can be top-level tabs or sub-routes (e.g. Chat thread, PostDetail, Settings):

- **Sub-routes on Compact Width (phones in portrait):** a sub-route (not in `TopLevelDestinations`) gets `NavigationSuiteType.None`: no bottom bar.
- **Width ≥ 600dp, any height (tablets, a phone in landscape, a short desktop window):** the navigation rail, on tab roots and sub-routes alike, so there is no bottom bar to interfere. The exceptions: **tabletop posture** keeps the bottom bar on a tab root and beside a detail pane, and hides it on a sub-route alone; **picture-in-picture** shows no navigation; and **on XR**, wherever the default would be a bottom bar (a compact-width, short or tabletop panel), the panel shows rail-style items on a tab root or beside a list and none on a sub-route alone. `navigationSuiteLayoutType` in `app/…/shell/ShellNavigationLayout.kt` decides all of this.

Because no bottom bar sits under a sub-route outside tabletop posture, the inner sub-routes receive correct system insets directly. They should use the standard Jetpack Compose edge-to-edge pattern:
- **Prerequisite — `MainActivity` must declare `android:windowSoftInputMode="adjustResize"` on the `<activity>` element** (NOT on `<application>`, where the attribute is silently ignored — it's activity-scoped). Without it the window defaults to `ADJUST_PAN`, and opening the IME translates the *entire* window up, shoving the `TopAppBar` off the top of the screen. Verify at runtime with `adb shell dumpsys window windows | grep -A1 MainActivity | grep sim=` → must read `adjust=resize`, not `adjust=pan` (`nubecita-j4i5`).
- A **bottom-pinned input** (like `ChatComposerRow`) goes in the Scaffold **`bottomBar` slot**, not in the content `Column`. Per M3 Scaffold's contract, a present `bottomBar` owns the bottom inset (the body's bottom padding becomes the bar's measured height, not the raw inset), so exactly one layer handles the IME. Give the bar `Modifier.navigationBarsPadding().imePadding()` — chained so each `windowInsetsPadding` consumes the previous: closed → nav-bar height; open → full IME (which subsumes the nav-bar area). Set the screen `Scaffold`'s `contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime)` — i.e. the full safe-drawing area (status bar **and display cutout**) minus only the IME, which the `bottomBar` owns. Do NOT narrow this to `WindowInsets.systemBars`: that silently drops `displayCutout`, so with no orientation lock + `layoutInDisplayCutoutMode=always` a landscape side cutout would occlude the body content.
- The body content block applies `.padding(innerPadding).consumeWindowInsets(innerPadding)` to prevent nested double-padding.
- Do NOT re-add per-element IME correction hacks (e.g. a measure-phase `padding(bottom = min(ime, navBar))`). Those existed to compensate for the IME being applied at the wrong layer; with `adjustResize` + the single-owner `bottomBar` pattern above, the keyboard is a clean inset and no compensation is needed. Reference: `:feature:chats:impl/ChatScreenContent`.

**Minimum top inset.** A window with less than 12dp of room above its content (an Android XR panel, the half of a split screen away from the status bar) reports a 12dp status-bar inset instead: `applyMinimumTopInset()` in `app/…/MinimumTopInset.kt`, called from `MainActivity`, raises it where insets enter the activity's content. On API 30+ it rewrites the status-bar type, for applied insets and for each frame of an inset animation; below 30 it replaces only the top of the legacy system-window insets (keeping their bottom, which carries the IME there), and the compat-emulated animation reads those raised insets. Phones, foldables and desktop windows (whose caption bar the decor keeps above the content) already have more and are untouched. Screens keep using the standard top insets (`statusBars`, `systemBars`, `safeDrawing`); never add a floor of your own.

**Top-level tabs** continue to show the bottom bar (on compact widths and in tabletop posture) or rail (from 600dp wide), and their internal content insets are managed by the `NavigationSuiteScaffold`'s default insets consumption. If a tab-home screen has a text field at the top (like `SearchScreen`), standard `Scaffold` padding handles it correctly.

**Outer-shell** screens (Login, Onboarding — `@OuterShell`, no `NavigationSuiteScaffold`) are unaffected and handle the IME themselves via `Scaffold(contentWindowInsets = WindowInsets.safeDrawing)` / `safeDrawingPadding()`.

### Adaptive layouts (phone full-screen / tablet dialog)

The canonical "two layouts" need — a route that is **full-screen on phone and foldable (Compact/Medium) and a centered dialog on tablet (Expanded, ≥ 840dp)** — is handled by a **Navigation 3 scene strategy**, NOT a hand-rolled per-feature launcher + overlay state + `CompositionLocal` + Dialog host. (That pattern was ~10 files per surface and is an anti-pattern here — don't reintroduce it.)

To make any `@MainShell` sub-route adaptive, tag its `entry` with `adaptiveDialog()` (from `:core:common:navigation`) — that is the **entire** opt-in:

```kotlin
entry<EditProfile>(metadata = adaptiveDialog()) { route -> /* the normal full-screen screen */ }
```

The shared `AdaptiveDialogSceneStrategy` (in `:app` at `app/src/main/java/.../shell/adaptive/AdaptiveDialogSceneStrategy.kt`, wired into `MainShell`'s `NavDisplay(sceneStrategies = …)` **before** the list-detail strategy — overlay strategies must come first) reads that metadata and renders the entry as a centered `Dialog` (scrim + 640dp card) at Expanded (≥ 840dp), and **declines** (`calculateScene` returns `null`) below 840dp so it falls through to the full-screen single-pane scene. Overlays a screen opens itself (pickers, confirmations) choose sheet vs. in-card popup with `isNarrowerThanNavHost(own, LocalNavHostWidth.current)` — `LocalNavHostWidth` is the inner `NavDisplay`'s width, provided by `NavHostWidthProvider` in `MainShell`; measure `own` with `onSizeChanged` like the host (never `BoxWithConstraints`, which runs a frame ahead of the host during a resize); never use the window size class — the rail stays beside sub-routes from 600dp, so a full-screen route is narrower than the window (reference: `composerInContainer` in `:feature:composer:impl`). The push site is a plain `navState.add(route)` at every width — no width check, no launcher. The screen/ViewModel stay feature-`internal`; the previous destination stays composed underneath (`OverlayScene.overlaidEntries`), so a screen behind the dialog keeps its state and observers live (e.g. the profile's `ownProfileUpdates` refresh while the editor is open).

A **short card over the screen it was opened from** (never full-screen) is a different tag: `entry<Foo>(metadata = adaptiveSheet()) { … }`. `AdaptiveSheetSceneStrategy` (same folder, listed after the dialog strategy and before the list-detail one) draws it in a modal bottom sheet below 840dp and a centered 560dp card from 840dp, and pops the route exactly once however it is closed. The entry draws the card's body only (no sheet, scrim or dialog of its own), wraps its height, has no vertical scroll of its own (the scene scrolls it), and keeps state that must survive an unfold in `rememberSaveable` or a ViewModel. A button in the card that goes somewhere else pops the card first, then pushes (`navState.removeLast()`, then `add`), so Back from the new screen does not land on the card. Reference impl: `LiveNowNavigationModule` and `LiveNowScreen` (`:feature:livenow:impl`). After touching it run `AdaptiveSheetSceneDismissTest` and `AdaptiveSheetSceneResizeTest` (`:app` androidTest) on a bench AVD, and the `live_status` journey. Contract: `docs/adaptive-layouts.md` § "A card over the screen".

Reference impls: `EditProfileNavigationModule` and `ComposerNavigationModule` both register their route with one `adaptiveDialog()` metadata tag and are pushed via `navState.add(...)` (the composer was migrated off the old hand-rolled launcher/overlay in `nubecita-11st`). Mirror this scene-strategy approach for any new adaptive surface. Full contract + the Google I/O 2026 "scene strategies over per-form-factor layouts" rationale + the alpha-version note: `docs/adaptive-layouts.md`. Background recipes live in the `/navigation-3` and `/adaptive` Claude CLI skills (nav3 Dialog / BottomSheet / list-detail scene recipes).

**Foldable tabletop posture** is a different tool: one screen, same children, different geometry. Use a single `Grid` with named areas whose config lambda is picked from `mediaQuery { windowPosture.isTabletop }`, never an `if/else` between two layout composables (that recreates the `PlayerSurface`). Read posture in the stateful screen via the flag-guarded `isTabletopPosture()` (`:designsystem` `adaptive/`) and pass a `Boolean` down; `mediaQuery` throws unless `ComposeUiFlags.isMediaQueryIntegrationEnabled` was set at startup, which `HiltTestApplication` does not do. Reference impl: `:feature:videoplayer:impl` `ui/VideoPlayerGrid.kt`; rules in `docs/adaptive-layouts.md` § "Foldable tabletop posture". Every other screen keeps text, fields, buttons and dialogs off the hinge: use `NubecitaAlertDialog` (`:designsystem`), never M3 `AlertDialog`, and `aboveHinge` / `dialogOffHinge` / `OffHingePopupPositionProvider` for forms, `BasicAlertDialog` cards and popups (same doc, "Keeping other screens off the hinge").

### Entry state retention in `MainShell`

A screen inside `MainShell` keeps its ViewModels and `rememberSaveable` state for as long as it is on its tab's stack: across tab switches, across fold / unfold / rotation, and (saved state) across process death. Three rules hold that up — full rationale in `docs/adaptive-layouts.md` § "Entry state retention":

- `MainShell` feeds `NavDisplay(entries = …)` from `MainShellNavState.rememberDecoratedEntries`, which decorates **every** tab's stack. Don't hand `NavDisplay` the flattened `backStack` — entries of off-screen tabs would be treated as popped and cleared.
- Don't wrap the inner `NavDisplay` or its entry decorators in a `key(...)` keyed on window size; the ViewModel decorator clears all stores when it leaves composition.
- Sub-routes get a tab- and occurrence-scoped `contentKey` (`scopedEntries`), so the same route on two tabs is two screens. Tab roots keep their registered key.

After touching `MainShell`, `MainShellNavState` or a scene strategy, run the `tab_state_retention` and `pane_boundary_state_retention` journeys in `app/src/journeysTest/` on a foldable. `search_second_pane` is the journey for the Search tab's second pane.

### The list-detail `detailPlaceholder` slot

A list entry's `ListDetailSceneStrategy.listPane(detailPlaceholder = …)` content is composed **outside** the list entry, so its scoping differs from a normal screen's. `hiltViewModel()` there is scoped to the logged-in shell entry: it survives tab switches, fold / unfold and detail pushes. `rememberSaveable` there is lost whenever the placeholder leaves composition (a detail pushed over it, a fold to one pane). State that must survive — scroll position, expanded flags — lives in the ViewModel, not in `rememberSaveable`. Reference implementation: `:feature:search:impl` `pane/SearchPane.kt`.

### Shared search state

Two `:feature:search:impl` singletons tie the Search screen and its second pane together:
- `SubmittedSearchStore` holds only *what was searched* (query and filters) and is the one way the screen and the pane communicate (no event bus).
- `SearchFirstPages` shares first-page requests between the result tabs and the pane so the same query is fetched once.

### Design system conventions

#### Surface token roles

Every `surface*` token maps to exactly one depth role. Pick by role, never by token name:

| Depth role | M3 token | What lives there |
|---|---|---|
| Screen canvas | `surface` | `Scaffold` root, modal root, full-screen routes |
| Item card | `surfaceContainer` | Post cards, settings section cards, chat convo rows |
| Recessed inset | `surfaceContainerLow` | Quoted posts, external link embeds, unavailable-post placeholders |
| Raised affordance | `surfaceContainerHigh` | Chat message bubbles, day-separator chips, video-poster gradients |
| Strong fill | `surfaceContainerHighest` | Thumbnail placeholders, shimmer base, character-counter track |
| Reserved | `surfaceDim`, `surfaceBright`, `surfaceContainerLowest` | Do not use |

- Every `Scaffold(` call MUST set `containerColor = MaterialTheme.colorScheme.surface` explicitly.
- Use `colorScheme.surface`, not `colorScheme.background` (`background` and `surface` are identical in the brand scheme; `surface` is canonical).
- Tonal elevation lift is allowed **only** on windowed surfaces (`Dialog`, `BottomSheet`, modal `Surface`). For in-layout depth, use the explicit `surfaceContainer*` token and skip the elevation knob.

Full contract: `docs/design-system/surface-roles.md`.

#### Preview / screenshot wrappers

Three wrappers in `designsystem/src/main/kotlin/.../designsystem/preview/`:

| Wrapper | Surface paint | Sizing | When to use |
|---|---|---|---|
| `@PreviewNubecitaScreenPreviews` | (handled by callee) | Phone / Foldable / Tablet × Light / Dark | Full-screen composables needing device-size sweep |
| `NubecitaCanvasPreviewTheme { … }` | `surface` | `fillMaxSize()` | Screen-level, dialog, or pane-level fixtures |
| `@PreviewWrapper(NubecitaComponentPreview::class)` | `surfaceContainer` | Content natural bounds | Component-level fixtures (atoms, rows, isolated cards) |

`NubecitaTheme` directly is the escape hatch for fixtures without a Surface ancestor — rare, add a comment explaining why.

### Database conventions (`:core:database`)

- Reads return `Flow<T>`; writes are `suspend fun`. Multi-statement writes use `@Transaction suspend fun`.
- Entities are never exposed past the repository layer. Each entity has a same-file `fun FooEntity.asExternalModel(): Foo` extension returning a `:data:models` type. Feature modules depend on their per-domain `:core:<domain>` repositories, **not** on `:core:database` directly.
- Schema export is on (`exportSchema = true`). Committed schema JSON lives under `core/database/schemas/`. Every schema bump must commit the new `{N}.json` and add an `@AutoMigration` or register a manual `Migration` in `Migrations.kt`.
- Prefer `@AutoMigration`; hand-write `Migration` only when AutoMigration cannot resolve the diff.

### `:data:models` conventions

- No service abstractions — no `atproto:runtime`, `atproto:oauth`, `atproto:compose` deps.
- `atproto:models` primitives (`Facet`, `FacetByteSlice`, etc.) ARE allowed directly as field types; they're closer to `String` than to `PostView`.
- Every type is `@Stable` or `@Immutable`. Collections use `ImmutableList<T>`.
- The only Compose dependency is `compose-runtime` for stability annotations — never `compose-ui` or `material3`.
- Provide fixture factories alongside model definitions (mirror `PostUiFixtures.kt`) for use in downstream test and preview code.

### Billing conventions (`:core:billing`)

Nubecita Pro is an auto-renewing Google Play subscription mediated by RevenueCat. The provider is swappable by rewriting one module:

- **SDK-agnostic boundary.** No RevenueCat type (`CustomerInfo`, `Offerings`, `Package`, …) leaks past `:core:billing`. The rest of the app sees only `:data:models` types (`SubscriptionOffering`, `SubscriptionPlan`, `ActiveSubscription`) and the two repository interfaces. Wire→model translation lives in `RevenueCatMappers.kt` (pure, unit-tested by mocking only SDK value types).
- **Two repositories.** `EntitlementRepository` exposes entitlement *state* — `isPro: StateFlow<Boolean>` (the on/off gate) and `activeSubscription: StateFlow<ActiveSubscription?>` (plan + store product id, for the Settings manage/label surface). `BillingRepository` *initiates transactions* — `loadPlans` / `purchase` / `restorePurchases`. State is read from the former; the latter never exposes state.
- **Gate through `isPro`, never per-call-site.** Feature code reacts to the `isPro` stream; it must never synchronously one-shot-check entitlement (cold-start latency). The Supporter badge and Settings Pro section read `isPro` directly. (PiP is free since #949: `PipController.isEnabled` folds device support × the user's Settings toggle, not `isPro`.) New Pro-gated surfaces add a flag, not a branch.
- **Identity = anonymous Play `appUserID`, NOT the Bluesky DID** (design D3). No DID is sent to the provider; Pro follows the Google account across devices via Restore.
- **Inert without the key.** `RevenueCatInitializer.initialize(...)` skips `Purchases.configure` when the API key is blank, and the bench flavor never registers the initializer at all (only `:app`'s production-flavor `AppInitializer` calls it) — so keyless/bench builds construct the Hilt bindings but issue zero SDK/network calls and stay `isPro = false`. Never synchronously assume Pro.
- **Custom Compose paywall** (`:feature:paywall`), not RevenueCat's drop-in `purchases-ui` — live prices still come from `Offerings`. The `Activity` that Play's purchase needs is passed from the Composable layer, never injected into a ViewModel.
- **Tests** fake the boundary against the interfaces: `:core:billing`'s own JVM unit tests construct the in-memory `FakeEntitlementRepository` / `FakeBillingRepository` (in its `src/test` — not shared test-fixtures, so other modules can't reference them), while downstream feature tests mock `EntitlementRepository` / `BillingRepository` with MockK (drive `isPro` via a `MutableStateFlow`).

### Testing conventions

Journeys in `app/src/journeysTest/` are plain-language steps run on a device: `desktop_keyboard_mouse` (`Nubecita_Bench_Desktop`: hardware keyboard, mouse, window resizes) and `config_combinations` (the `Nubecita_Bench_Fold_1x1` / `_4x3` foldables: fold, unfold, rotation, split screen) cover the adaptive work; `docs/adaptive-testing.md` has the bench AVDs, the keyboard / mouse / window tooling, the Play audit and the journey results. `search` (leak check, any width), `search_filters` (any width) and `search_second_pane` (wide window only) cover Search; run them after touching `:feature:search:impl`. `composer_thread` (any width, a phone first, then tablet width; bench build) covers writing, posting and saving a thread, and relies on two bench draft seeds in `BenchFakeDraftRemote` (a three-post thread, which opens, and a 26-post draft, which can't); run it after touching `:feature:composer:impl`, `:core:posting` or `:core:drafts`. `live_status` (a phone first, then 840dp or wider) covers the live mark on avatars and the card it opens: every way of closing it, Watch now, Report, the guest path, and the accounts that must show no mark. The bench set has one live handle in Following (`carmen.codes`, which two bench accounts share: Carmen Ortiz, whom the journey uses, and Carmen Ruiz), one in Discover (Nova Reyes, `nova.astro`, also what a guest sees), and three whose status is withheld: `bob.dev` (expired), `elena.draws` (disabled) and `alice.bsky.social` (a site that is not allowed); `LIVE_STATUSES` in `scripts/benchmark/bench_fixtures_to_wire.py` defines them and `BenchLiveStatusFixturesTest` pins them. Run it after touching `:feature:livenow:impl`, `AdaptiveSheetSceneStrategy`, the avatar mark (`LiveBurst`, `LiveBadge`, `LiveAvatarTap`) or the status mapping in `:core:feed-mapping`. `feed_back_from_post` (any width, a phone first) covers going back to a tapped post and paging the bench timeline, which is four pages (49 posts, then 25-post pages numbered `Timeline post #50.` to `#124.`, chained by cursor); run it after touching `:core:feed-cache` or the feed list. New-account onboarding runs offline on the bench build: launch with `adb shell am start -n net.kikin.nubecita/.MainActivity --es scenario new_account` after `pm clear` (the done-set is per install) to sign in as an account that follows nobody; follows made in the welcome feed the account's `followsCount` and the Discover fallback (`BenchAccountGraph` in `:core:profile`'s bench source set). Logged-out browsing runs offline the same way: `--es scenario guest` after `pm clear` starts signed out on the public Discover responses (`core/auth/src/bench/assets/xrpc-guest/`, over the default set), and `adb shell am start -d 'app.nubecita:/oauth-redirect?code=bench'` completes a sign-in started from the app; the journeys are `guest_browse` and `guest_sign_in_return`. `SearchScrollBenchmark` in `:benchmark` measures scrolling of the results list and the Explore and Summary panes; it needs a real device (`./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest`, bench flavor) and its two pane tests skip on a phone. Its numbers are not like-for-like with `FeedScrollBenchmark`'s: the bench search fixture is one page of 10 posts, so the test flings both directions and reverses at the list ends, while the feed test flings one way through a long paged list, so the tails differ.

#### Unit tests (`:core:testing`)

- JUnit Jupiter (`junit.jupiter.api`) is the default test runner for JVM tests.
- `MainDispatcherExtension` (`@ExtendWith(MainDispatcherExtension::class)`) installs a `StandardTestDispatcher` as `Dispatchers.Main` by default — coroutines launched in `init` don't run until `runCurrent()` / `advanceUntilIdle()`; for a different dispatcher (e.g. `UnconfinedTestDispatcher()`), register it with `@RegisterExtension val ext = MainDispatcherExtension(dispatcher)` instead — `@ExtendWith` always uses the no-arg constructor. Use `runTest(ext.dispatcher) { … }` so `advanceUntilIdle()` / `runCurrent()` drive `viewModelScope`; a bare `runTest` gets a disjoint scheduler and hangs or false-passes.
- Turbine (`turbine`) for Flow assertions.
- MockK (`mockk`) for mocking.
- Coroutines test: `kotlinx.coroutines.test` (always present via `:core:testing`).

#### Android / instrumented tests (`:core:testing-android`)

- `HiltTestRunner` replaces the standard `AndroidJUnitRunner`; needed for `@HiltAndroidTest` tests.
- `MockEngineModule` (`@TestInstallIn(replaces = [NetworkEngineModule::class])`) swaps in a Ktor `MockEngine` for all network calls in `androidTest`.
- `FixtureLoader` reads JSON fixtures from `androidTest/assets/`.

#### Screenshot tests

Run as an AGP **test suite** (`testOptions.screenshotTests`, wired once in `build-logic`'s `configureScreenshotTests()` — no per-module setup; the standalone `com.android.compose.screenshot` plugin is gone). The suite targets only the canonical debug variant (`productionDebug` for flavored modules, `debug` otherwise). Screenshot engine `0.0.1-alpha17` is the floor: alpha16 under test suites can't load any library `R` class and fails every render. The `@Preview` **sources** live in `src/screenshotTest/kotlin/`; the committed baseline **images** live in a separate, variant-qualified tree — `src/screenshotTestDefault<Flavor><BuildType>/reference/<package path>/` (e.g. `src/screenshotTestDefaultProductionDebug/reference/` for a flavored `:feature:*:impl` module, `src/screenshotTestDefaultDebug/reference/` for an unflavored one). Per-module `validateScreenshots` / `updateScreenshots` aliases (every Compose library, feature and Wear module — not `:app`, whose baselines CI doesn't validate) pick the right variant task; HTML reports land in `build/reports/tests/<taskName>/`. Update baselines with:
```bash
./gradlew :designsystem:updateScreenshots
./gradlew :feature:profile:impl:updateScreenshots   # same alias for flavored modules
```

Regeneration rewrites **every** baseline in the module, and on macOS most come back with 1/255 antialiasing noise. Keep only the images your change actually altered and `git checkout --` the rest — see `scripts/triage-screenshot-failures.py`. Local `validateScreenshots` currently fails on macOS even on a clean `main`, so treat CI's `screenshot` job as the authority rather than the local task.

Feature modules that ship UI-touching tasks MUST include `@Preview` annotations and screenshot tests alongside unit tests. Add `run-instrumented` label to the PR if the task also needs instrumented tests.

#### Wear OS

Any change under `wear/`, `core/wear-contract/` or `core/wear-sync/` follows `docs/wear-testing.md`: the device pass on a Wear emulator with the `bench` build (install by serial, never a Gradle `install…` task), the bench scenarios that reach every watch state without a phone (`--es scenario <name>`), the journeys in `wear/app/src/journeysTest/`, and the definition of done for a Wear PR. Two traps it covers: `adb shell input text` never reaches the app on a watch (use `scripts/wear-type-keys.py`), and a test launch must be launcher-shaped (`-a android.intent.action.MAIN -c android.intent.category.LAUNCHER`) or reopening from the launcher stacks a second activity.

### CI jobs

| Job | Trigger | What it runs |
|---|---|---|
| `lint` | PR, push to `main` | pre-commit, Spotless, Android Lint, checkSortDependencies, semantic-release dry-run |
| `test` | PR, push to `main` | `jacocoTestReportAggregated` (unit tests incl. flavored modules + JaCoCo coverage), madrapps/jacoco-report comment |
| `build` | PR, push to `main` | `assembleDebug` |
| `screenshot` | PR, push to `main` | `validateScreenshots` against committed baselines, split across two parallel shard jobs (`-PscreenshotShard=i/2`, modules assigned by path hash); the `Screenshot tests` aggregator is the required check and owns the PR diff comment |
| `instrumented` | push to `main`, `workflow_dispatch`, PR with `run-instrumented` label | Connected device tests (runs on `ubuntu-latest` with emulator) |
| Release | push to `main` | semantic-release → GitHub release → Google Play upload |

## OpenSpec workflow

Design decisions and in-flight changes live under `openspec/`:
- `openspec/specs/<capability>/` — canonical requirements for a capability area.
- `openspec/changes/<change-name>/` — per-change design docs, tasks, and archive.
- `openspec/references/` — reference code checked in for inspiration; NOT built or linted.

Use the `openspec-propose`, `openspec-explore`, `openspec-apply-change`, and `openspec-archive-change` skills to interact with this workflow.
