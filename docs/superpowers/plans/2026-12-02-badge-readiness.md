# Badge Readiness (Epic 1, `nubecita-3aa1`) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Meet every Google Play Tier 3 and Tier 2 adaptive guideline, with recorded evidence, repeatable journeys and foldable store screenshots, so Nubecita can apply for the Large Screen Badge.

**Architecture:** One `gh stack`, one branch per bd child. The first two children (test bed, 840dp dialog cutoff) are fixed. The audit child decides which conditional fix children land; a fix child whose audit row passes is closed as not needed, never built speculatively. Journeys and screenshots come last.

**Tech Stack:** Kotlin 2.3, Compose + Material 3 adaptive 1.3.0, Navigation 3 1.2.2, telephoto 0.19.0, JUnit Jupiter, AGP screenshot test suites, Android Studio Canary emulator profiles, fastlane `supply`.

**Spec:** `docs/superpowers/specs/2026-12-02-large-screen-badge-and-foldable-differentiator-design.md` (Epic 1 sections 1.1–1.5)

## Global Constraints

- New AVDs are bench-only and named `Nubecita_Bench_Desktop`, `Nubecita_Bench_Fold_1x1`, `Nubecita_Bench_Fold_4x3`, `Nubecita_Bench_Tablet`. Never install bench on `Pixel_10_Pro` or `Pixel_10_Pro_Fold`; never clear their data.
- Build once, install with `adb -s <serial> install -r <apk>`. No Gradle `install…` task while other devices are attached.
- Dialog cutoff is **840dp** (`WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND`).
- Every new string ships with es-419 and pt-BR in the same commit.
- Every UI change ships with `@Preview` + screenshot test; keyboard/mouse logic gets a JVM test where it is pure.
- No change may alter touch behaviour or recomposition cost on the phone path (120 Hz is a hard requirement). Keyboard/mouse handlers are input-gated, not always-on state.
- No hand-rolled layout path: everything stays in Nav3 scene strategies.
- Store images are never committed to `main` before the promote that ships them.
- Flavored modules use `lintProductionDebug` / `testProductionDebugUnitTest`; check with `git grep -l nubecita.android.flavors -- <dir>`.

## Review Focus

1. **A 600–840dp window after the cutoff change.** Opening the composer from the FAB on a 704dp foldable must be full-screen, and its discard prompt, drafts list and pickers must behave as full-screen (sheets / alert dialog), not as in-card pages. The navigation rail stays visible on sub-routes from 600dp (`MainShell.kt` `layoutType`), so the full-screen composer is about 624dp wide in a 704dp window: the check compares the composer with the width the shell gives a route, never with the window. Pinned in Task 2 by `composerInContainer` tests and the shell-hosted test with the rail visible.
2. **A composer inside the 640dp dialog card at ≥ 840dp.** Container width (640) is below the shell's route width, so the pickers must stay in-card. Pinned in Task 2.
3. **Shift+Enter, Enter with IME composing text, and Enter on key-up.** Only a plain Enter key-down with no active IME composition sends; Shift+Enter, key-up, and an Enter that confirms a composition never send. Pinned in Task 4 tests, and checked on device in both directions (Task 4 Step 5).
4. **Esc while a text field has text.** Esc in the search field clears/collapses search before it navigates back; Esc never pops two levels. Pinned in Task 5.
5. **Right-click on a post when the host wired no overflow handler.** No menu, no crash. Pinned in Task 6.

---

## bd mapping

| Task | bd child | Branch |
|---|---|---|
| 1 Test bed | `nubecita-3aa1.1` | `chore/nubecita-3aa1.1-adaptive-test-bed` |
| 2 840dp cutoff | `nubecita-2awr` | `feat/nubecita-2awr-dialog-cutoff-840dp` |
| 3 Audit | `nubecita-3aa1.2` | `docs/nubecita-3aa1.2-adaptive-quality-audit` |
| 4–7, 9 Fixes | filed by the audit, one per failed row | `fix/<id>-<slug>` |
| 8 Focus into pane | `nubecita-5j0u` | `fix/nubecita-5j0u-focus-into-new-pane` |
| 10 Journeys | `nubecita-3aa1.3` | `test/nubecita-3aa1.3-desktop-and-config-journeys` |
| 11 Screenshots | `nubecita-3aa1.4` | `chore/nubecita-3aa1.4-foldable-store-screenshots` |

---

### Task 1: Test bed AVDs and `docs/adaptive-testing.md`

**Files:**
- Create: `docs/adaptive-testing.md`

**Interfaces:**
- Produces: the four AVD names above and the doc section headings `## AVDs`, `## Keyboard and mouse`, `## Desktop windowing`, `## Audit` (Task 3 fills `## Audit`).

- [ ] **Step 1: Ask the user to install Android Studio Canary** (a download; needs their yes). Record the Canary build number.
- [ ] **Step 2: Create the AVDs** from Canary's Device Manager or `avdmanager create avd` with profiles "Desktop (Preview)", "Foldable (1:1 inner display)", "Foldable (4:3 inner display)", "Medium Tablet". Skip `Nubecita_Bench_Tablet` if an existing bench tablet AVD covers Medium Tablet; say which in the doc.
- [ ] **Step 3: Verify**

Run: `emulator -list-avds | grep Nubecita_Bench_`
Expected: the new names listed beside the existing `Nubecita_Bench_Fold` / `Nubecita_Bench_Phone`.

- [ ] **Step 4: Boot each, install the bench debug APK by serial, launch**

Run: `./gradlew :app:assembleBenchDebug` once, then per AVD `adb -s <serial> install -r app/build/outputs/apk/bench/debug/app-bench-debug.apk && adb -s <serial> shell am start -n net.kikin.nubecita/.MainActivity`
Expected: Feed renders on every AVD. If Desktop (Preview) can't run it, record the failure and use the Resizable emulator in desktop mode for resize rows (spec Open risks).

- [ ] **Step 5: Write `docs/adaptive-testing.md`**: AVD table (name, profile, system image, screen dp), how host keyboard/mouse reach the emulator (Canary: "Enable keyboard input" + mouse passthrough), how to resize a desktop window and enter freeform, and the install-by-serial rule. Leave `## Audit` with the empty table header from Task 3.
- [ ] **Step 6: Commit**

```bash
git add docs/adaptive-testing.md
git commit -m "docs(adaptive): add bench AVD test bed for adaptive quality checks"
```

---

### Task 2: Dialog cutoff to 840dp and composer container checks (`nubecita-2awr`)

**Files:**
- Modify: `app/src/main/java/net/kikin/nubecita/shell/adaptive/AdaptiveDialogSceneStrategy.kt:168` (gate), its KDoc
- Modify: `app/src/test/java/net/kikin/nubecita/shell/adaptive/AdaptiveDialogSceneStrategyTest.kt`
- Create: `feature/composer/impl/src/main/kotlin/net/kikin/nubecita/feature/composer/impl/internal/ComposerContainer.kt`
- Create: `feature/composer/impl/src/test/kotlin/net/kikin/nubecita/feature/composer/impl/internal/ComposerContainerTest.kt`
- Create: `core/common/src/main/kotlin/net/kikin/nubecita/core/common/navigation/LocalNavHostWidth.kt`; add `LocalNavHostWidth` to `compose_allowed_composition_locals` in `.editorconfig`
- Create: `app/src/main/java/net/kikin/nubecita/shell/adaptive/NavHostWidthProvider.kt`; Modify: `app/src/main/java/net/kikin/nubecita/shell/MainShell.kt` (wrap the inner `NavDisplay` in it; no `key(...)`)
- Create: `app/src/androidTest/java/net/kikin/nubecita/shell/NavHostWidthTest.kt`
- Modify: `ComposerScreen.kt` (compute once, pass down), `ComposerDiscardDialog.kt:66-70`, `DraftsPicker.kt:36-39`, `AudiencePicker.kt:57-60`, `LanguagePicker.kt:63-66`, `KlipyPicker.kt:90-93` (all under `feature/composer/impl/.../internal/`)
- Modify: `docs/adaptive-layouts.md`, `CLAUDE.md` § Adaptive layouts ("centered dialog on tablet/foldable (Medium/Expanded)" → "Expanded, ≥ 840dp")
- Test: screenshot fixtures for the composer at 704dp full-screen

**Interfaces:**
- Produces in `:core:common`: `val LocalNavHostWidth = compositionLocalOf { Dp.Unspecified }` — the width the hosting `NavDisplay` gives a full-screen route (the window minus the navigation rail, where one is shown).
- Produces in `:app`: `@Composable internal fun NavHostWidthProvider(modifier: Modifier = Modifier, content: @Composable () -> Unit)` — a `Box` that measures itself with `onSizeChanged` and provides `LocalNavHostWidth` to `content`. `MainShell` wraps its inner `NavDisplay` in it. The outer shell does not, so `LocalNavHostWidth` stays `Unspecified` there.
- Produces: `internal fun composerInContainer(containerWidth: Dp, hostWidth: Dp): Boolean` — true when the composer is narrower than the route area the shell gives it (dialog card, or the extra pane in epic 2). An `Unspecified` host width is never a container: the outer-shell composer and previews are full-screen. Epic 2 relies on this name.
- Produces: every one of the five call sites takes `inContainer: Boolean` instead of reading the window size class. `draftsOpenAsPage()` becomes `draftsOpenAsPage(inContainer: Boolean): Boolean = inContainer`, or is inlined; builder's choice.

- [ ] **Step 1: Write the failing strategy tests**

```kotlin
private val medium = WindowSizeClass(widthDp = 704f, heightDp = 900f)

@Test fun `tagged entry at medium width declines so the route is full screen`() {
    assertNull(sceneForStack(medium, listOf(RouteA to false, RouteB to true)))
}

@Test fun `tagged entry at exactly 840dp becomes a dialog`() {
    assertTrue(sceneForStack(WindowSizeClass(840f, 900f), listOf(RouteA to false, RouteB to true)) is OverlayScene)
}
```

- [ ] **Step 2: Write the failing container tests**

```kotlin
// Host width = window minus the 80dp navigation rail, which stays visible on sub-routes from 600dp.
@Test fun `full screen composer beside the rail on a 704dp window is not in a container`() =
    assertFalse(composerInContainer(containerWidth = 624.dp, hostWidth = 624.dp))
@Test fun `full screen composer on a phone is not in a container`() =
    assertFalse(composerInContainer(containerWidth = 412.dp, hostWidth = 412.dp))
@Test fun `composer in the 640dp card on a 900dp window is in a container`() =
    assertTrue(composerInContainer(containerWidth = 640.dp, hostWidth = 820.dp))
@Test fun `composer in a 420dp pane on an 880dp window is in a container`() =
    assertTrue(composerInContainer(containerWidth = 420.dp, hostWidth = 800.dp))
@Test fun `sub-dp rounding between container and host is still full screen`() =
    assertFalse(composerInContainer(containerWidth = 623.6.dp, hostWidth = 624.dp))
@Test fun `no host width, as on the outer shell, is full screen`() =
    assertFalse(composerInContainer(containerWidth = 700.dp, hostWidth = Dp.Unspecified))
```

Shell-hosted test, `NavHostWidthTest` (instrumented, `:app`): host a `NavigationSuiteScaffold` forced to `NavigationSuiteType.NavigationRail` whose content is `NavHostWidthProvider { NavDisplay(…) }`, at a forced 704dp × 900dp size.
- `full screen entry beside the rail is not in a container`: a probe entry reads `LocalNavHostWidth` and measures its own width with `onSizeChanged` (pixels, converted with `LocalDensity`), as `ComposerScreen` does; both are below 704dp and `isNarrowerThanNavHost(own, host)` is false.
- `entry in a 640dp card is in a container`: same host at 900dp, probe wrapped in `Box(Modifier.width(640.dp))` → true.
- `shrinking host never reads a full-screen entry as contained`: the scaffold sits start-aligned in a `Box` whose width steps from 704dp down to 500dp; after every step the probe's width is below the step and equal to the host's, it took a new width at every step, and no reading on any composition was contained. (`ForcedSize` measures its content with fixed constraints, so the width-limited `Box` needs a full-size `Box` around it.)

- [ ] **Step 3: Run, verify they fail**

Run: `./gradlew :app:testProductionDebugUnitTest --tests '*AdaptiveDialogSceneStrategyTest*' :feature:composer:impl:testProductionDebugUnitTest --tests '*ComposerContainerTest*'`
Expected: medium test FAIL (scene returned), container tests fail to compile.

- [ ] **Step 4: Implement.** Gate on `WIDTH_DP_EXPANDED_LOWER_BOUND`; update the KDoc ("Medium / Expanded" → "Expanded"). `composerInContainer` delegates to `isNarrowerThanNavHost(own, host) = own.isSpecified && host.isSpecified && own < host - 1.dp`, which lives in `:core:common` beside `LocalNavHostWidth`. Add `LocalNavHostWidth` and `NavHostWidthProvider`, and wrap `MainShell`'s inner `NavDisplay` in the provider. `ComposerScreen` measures its root with `onSizeChanged`, keeps the width in pixels and converts it with `LocalDensity` during composition (the provider does the same for the host), reads `LocalNavHostWidth.current`, computes `inContainer` once and passes it to the five call sites. Both widths then come from the same layout pass; `BoxWithConstraints` would see a new width a frame before the host's and, during a resize, read a full-screen composer as contained (it would also subcompose the composer on every keystroke). Remove their `currentWindowAdaptiveInfoV2()` reads. Do not compare with the window (`LocalWindowInfo`): the rail makes a full-screen route narrower than the window from 600dp. The dialog card is drawn in a `Dialog` window but inside `MainShell`'s composition, so it still reads the shell's host width.
- [ ] **Step 5: Run the tests and the module lint**

Run: the Step 3 command, then `./gradlew :feature:composer:impl:lintProductionDebug :app:lintProductionDebug` and `:core:common`'s lint (check flavoring by grep). Then, on a bench AVD by serial, `ANDROID_SERIAL=<serial> ./gradlew :app:connectedProductionDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.shell.NavHostWidthTest` (`--dry-run` the task path first). Add the `run-instrumented` label to this PR so CI runs it too.
Expected: PASS, no new lint.

- [ ] **Step 6: Screenshot fixture** in `feature/composer/impl/src/screenshotTest/` at `widthDp = 704` showing the full-screen composer with the discard alert; regenerate with `:feature:composer:impl:updateScreenshots`, keep only images this change altered (`git checkout --` the rest).
- [ ] **Step 7: Device check** on `Nubecita_Bench_Fold` (inner ≈ 704dp, navigation rail visible): FAB opens the composer full-screen beside the rail; with text typed, Back shows the alert dialog; the drafts list and the audience, language and GIF pickers open as sheets, not as in-card pages; Edit Profile full-screen. On `Nubecita_Bench_Tablet` landscape both are dialogs and the composer's pickers stay inside the card. Run `tab_state_retention` and `pane_boundary_state_retention` (the provider wraps the inner `NavDisplay`).
- [ ] **Step 8: Update docs** (`docs/adaptive-layouts.md`, CLAUDE.md adaptive section) and commit

```bash
git commit -am "feat(adaptive): open adaptive dialogs from 840dp so medium windows get the full-screen route"
```

---

### Task 3: Tier 3 + Tier 2 audit

**Files:**
- Modify: `docs/adaptive-testing.md` § Audit

**Interfaces:**
- Produces: a table `| Test ID | Tier | AVD | Result (pass/fail/n/a) | Evidence | bd fix child |`. Each `fail` row gets a bd child under this epic, blocked by this task. Tasks 4–9 run only for rows marked `fail`.

- [ ] **Step 1: Pull the full test ID list** from the Tier 3 and Tier 2 pages of the quality guidelines (spec "Why" links) into the table, one row per `T-…` ID.
- [ ] **Step 2: Run each row** on the AVD it needs (Desktop for keyboard/mouse/resize, Fold_1x1 / Fold_4x3 for posture and config, Tablet for multi-window). Evidence = screenshot path under `docs/adaptive-testing/` or a one-line logcat excerpt. Check the spec's "may already pass" items first: Esc-as-Back, DM IME send, telephoto Ctrl+scroll, M3 hover.
- [ ] **Step 3: File a bd child per `fail` row** (`bd create --parent <epic> --deps blocks:<audit-id>`), titled after the guideline. Mark Tasks 4–9 whose row passed as not needed in the epic notes (`bd update <epic> --append-notes`).
- [ ] **Step 4: Commit**

```bash
git commit -am "docs(adaptive): record tier 3 and tier 2 adaptive quality audit"
```

---

### Task 4 (if Keyboard_Send fails): Enter sends a DM, Shift+Enter inserts a newline

**Files:**
- Create: `feature/chats/impl/src/main/kotlin/net/kikin/nubecita/feature/chats/impl/ChatComposerKeys.kt`
- Create: `feature/chats/impl/src/test/kotlin/net/kikin/nubecita/feature/chats/impl/ChatComposerKeysTest.kt`
- Modify: `ChatScreenContent.kt:324-363` (`ChatComposerRow`)

**Interfaces:**
- Produces: `internal enum class ChatComposerKeyAction { Send, PassThrough }` and `internal fun chatComposerKeyAction(key: Key, type: KeyEventType, isShiftPressed: Boolean, isSendEnabled: Boolean, isComposing: Boolean): ChatComposerKeyAction`. `isComposing` is `textFieldState.composition != null`: an Enter that reaches the field while the IME holds a composing range confirms the composition and must not send the unfinished message.

- [ ] **Step 1: Failing tests**

```kotlin
// Arguments: key, type, isShiftPressed, isSendEnabled, isComposing
@Test fun `enter down sends`() = assertEquals(Send, chatComposerKeyAction(Key.Enter, KeyDown, false, true, false))
@Test fun `numpad enter down sends`() = assertEquals(Send, chatComposerKeyAction(Key.NumPadEnter, KeyDown, false, true, false))
@Test fun `shift enter passes through as newline`() = assertEquals(PassThrough, chatComposerKeyAction(Key.Enter, KeyDown, true, true, false))
@Test fun `enter up never sends`() = assertEquals(PassThrough, chatComposerKeyAction(Key.Enter, KeyUp, false, true, false))
@Test fun `enter with send disabled is swallowed by nothing`() = assertEquals(PassThrough, chatComposerKeyAction(Key.Enter, KeyDown, false, false, false))
@Test fun `enter that confirms an IME composition does not send`() = assertEquals(PassThrough, chatComposerKeyAction(Key.Enter, KeyDown, false, true, true))
@Test fun `other keys pass through`() = assertEquals(PassThrough, chatComposerKeyAction(Key.A, KeyDown, false, true, false))
```

- [ ] **Step 2: Run, verify fail**: `./gradlew :feature:chats:impl:testProductionDebugUnitTest --tests '*ChatComposerKeysTest*'` → compile failure.
- [ ] **Step 3: Implement** the function, and in `ChatComposerRow` add `Modifier.onPreviewKeyEvent { e -> if (chatComposerKeyAction(e.key, e.type, e.isShiftPressed, isSendEnabled, isComposing = textFieldState.composition != null) == Send) { onSend(); true } else false }` to the text field. An Enter with send disabled, or during a composition, returns `false`, so the field handles it as today.
- [ ] **Step 4: Run tests + `:feature:chats:impl:lintProductionDebug`** → PASS.
- [ ] **Step 5: Device check** on `Nubecita_Bench_Desktop` with the host keyboard: Enter sends, Shift+Enter newline; on the phone AVD the soft keyboard behaves exactly as before. Check the composition guard in both directions: (a) type a Latin word and press Enter straight away → it sends (the hardware keyboard must not leave a composition that blocks Send); (b) with a CJK input method (Gboard Japanese or Pinyin) and text still composing, Enter confirms the composition and nothing is sent. If (a) fails, the guard is too broad for this input method: stop and re-plan, do not ship either behaviour.
- [ ] **Step 6: Commit** `fix(chats): send a DM with Enter on a hardware keyboard`

---

### Task 5 (if Keyboard_Exit fails): Esc exits the current surface

**Files:**
- Create: `core/common/src/main/kotlin/net/kikin/nubecita/core/common/input/ExitKey.kt`
- Create: `core/common/src/test/kotlin/net/kikin/nubecita/core/common/input/ExitKeyTest.kt`
- Modify: only the surfaces the audit failed, from: `MainActivity.kt` (global Esc → back), the search field in `:feature:search:impl`, `MediaViewerScreen.kt`, `:feature:videoplayer:impl` `VideoPlayerScreen.kt`

**Interfaces:**
- Produces: `fun isExitKeyUp(key: Key, type: KeyEventType): Boolean` — true only for `Key.Escape` on `KeyUp`.

- [ ] **Step 1: Failing tests**: Escape+KeyUp → true; Escape+KeyDown → false; Back+KeyUp → false (the system already handles Back).
- [ ] **Step 2: Run, verify fail**: `./gradlew :core:common:testDebugUnitTest --tests '*ExitKeyTest*'` (check flavoring with `git grep -l nubecita.android.flavors -- core/common` first).
- [ ] **Step 3: Implement.** Global: in `MainActivity.dispatchKeyEvent`, after `super` returns `false`, call `onBackPressedDispatcher.onBackPressed()` when `isExitKeyUp`. Search field: `onPreviewKeyEvent` that clears the query and collapses on Esc and returns `true`, so Esc never also pops the route.
- [ ] **Step 4: Tests + lint of each touched module** → PASS.
- [ ] **Step 5: Device check** on Desktop: Esc clears search, then a second Esc leaves search; Esc closes the media viewer; Esc exits fullscreen video. One level per press.
- [ ] **Step 6: Commit** `fix(adaptive): let Esc exit search, the media viewer and fullscreen video`

---

### Task 6 (if Context_Menus fails): right-click opens the post overflow menu

**Files:**
- Modify: `designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/PostCard.kt` (card root, and the overflow menu state near line 984)
- Create: `designsystem/src/androidTest/kotlin/net/kikin/nubecita/designsystem/component/PostCardContextMenuTest.kt`

**Interfaces:**
- Consumes: `PostCallbacks.onOverflowAction` (`PostCallbacks.kt:91`).
- Produces: hoisted `var overflowExpanded` in `PostCard`, opened by the existing overflow button and by a secondary-button press on the card.

- [ ] **Step 1: Failing instrumented tests**: `rightClickOnCardOpensOverflowMenu` (`onNodeWithTag(POST_CARD_TAG).performMouseInput { rightClick() }`, then the first overflow item is displayed); `rightClickWithoutOverflowHandlerShowsNothing` (callbacks without `onOverflowAction`, assert no menu node).
- [ ] **Step 2: Run, verify fail**: `./gradlew :designsystem:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.designsystem.component.PostCardContextMenuTest` on a bench AVD by serial (`ANDROID_SERIAL=<serial>`).
- [ ] **Step 3: Implement** with `Modifier.pointerInput(Unit) { awaitEachGesture { val e = awaitPointerEvent(PointerEventPass.Initial); if (e.buttons.isSecondaryPressed) { overflowExpanded = true; e.changes.forEach { it.consume() } } } }`, applied only when `callbacks.onOverflowAction != null`. The menu anchors to the overflow button, as today.
- [ ] **Step 4: Tests + `:designsystem:lintDebug` + `:designsystem:validateScreenshots`** (baselines unchanged) → PASS.
- [ ] **Step 5: Commit** `feat(designsystem): open the post overflow menu on right-click`

DM message rows: builder's call per spec; if done, same pattern in `:feature:chats:impl`, its own commit.

---

### Task 7 (if Content_Zoom fails): Ctrl+scroll zooms the media viewer

**Files:**
- Modify: `feature/mediaviewer/impl/src/main/kotlin/net/kikin/nubecita/feature/mediaviewer/impl/MediaViewerScreen.kt:464`
- Create: `feature/mediaviewer/impl/src/main/kotlin/.../impl/ScrollZoom.kt`, test `ScrollZoomTest.kt`

**Interfaces:**
- Produces: `internal fun scrollZoomFactor(scrollDeltaY: Float, isCtrlPressed: Boolean): Float?` — `null` without Ctrl; `1.1f` per notch zooming in (negative delta), `1/1.1f` per notch out.

- [ ] **Step 1: Failing tests**: no Ctrl → null; delta −1 → 1.1f; delta +1 → 1/1.1f (tolerance 1e-4); delta 0 → null.
- [ ] **Step 2: Run, verify fail** (`:feature:mediaviewer:impl:testDebugUnitTest`; it is unflavored today — confirm by grep).
- [ ] **Step 3: Implement**: `Modifier.onPointerEvent(PointerEventType.Scroll)` on the page; when the factor is non-null, `scope.launch { zoomableState.zoomBy(factor, centroid = pointer position) }` and consume. Use telephoto's API for the zoom call.
- [ ] **Step 4: Tests + lint** → PASS. **Step 5: Device check** on Desktop. **Step 6: Commit** `feat(mediaviewer): zoom images with Ctrl and the mouse wheel`

---

### Task 8 (Keyboard_Navigation; `nubecita-5j0u` regardless of audit): focus moves into a newly shown pane

**Files:**
- Modify: `app/src/main/java/net/kikin/nubecita/shell/MainShell.kt` (`calculateListDetailDirective` KDoc; detail-entry focus hook)
- Create: `app/src/main/java/net/kikin/nubecita/shell/adaptive/PaneFocus.kt`, test `PaneFocusTest.kt`

**Interfaces:**
- Produces: `internal fun shouldMoveFocusIntoNewPane(inputMode: InputMode, paneWasJustShown: Boolean): Boolean` — true only for `InputMode.Keyboard` and a newly shown pane. Epic 2's composer pane uses the same rule.

- [ ] **Step 1: Failing tests**: Keyboard+shown → true; Touch+shown → false; Keyboard+not shown → false.
- [ ] **Step 2: Run, verify fail**: `./gradlew :app:testProductionDebugUnitTest --tests '*PaneFocusTest*'`.
- [ ] **Step 3: Implement**: wrap each detail-pane entry's content (shell-level entry decorator, not per feature) in a `Box` with a `FocusRequester`; in a `LaunchedEffect(entry.contentKey)` call `requestFocus()` when `shouldMoveFocusIntoNewPane(LocalInputModeManager.current.inputMode, true)`. Touch mode does nothing, so the uapw Search-pill fix holds. Document the trade-off in the directive KDoc.
- [ ] **Step 4: Tests + `:app:lintProductionDebug`** → PASS.
- [ ] **Step 5: Device check**: Desktop, Tab/arrow to a post, Enter → focus lands in the thread pane. Phone/fold touch: fold/unfold on Search does not open the IME (uapw regression check).
- [ ] **Step 6: Commit** `fix(shell): move keyboard focus into a newly shown detail pane`

---

### Task 9 (if Hover_States, Drawable_Focus or Touch_Targets fail): designsystem indication pass

**Files:**
- Modify: only the `designsystem/src/main/kotlin/.../component/` files the audit names.
- Test: their screenshot tests gain a focused-state fixture.

- [ ] **Step 1:** For each flagged component, add a screenshot fixture with keyboard focus (`FocusRequester` + `LaunchedEffect { requestFocus() }` in the preview) and, for touch targets, a fixture whose bounds show the 48dp minimum.
- [ ] **Step 2:** Fix: replace bare `pointerInput`/`clickable(indication = null)` with `clickable` + ripple indication (gives hover and focus), add `Modifier.minimumInteractiveComponentSize()` where under 48dp.
- [ ] **Step 3:** `:designsystem:updateScreenshots`, keep only changed images; `:designsystem:lintDebug`.
- [ ] **Step 4:** `FeedScrollBenchmark` on a real device or skip with a note; no frame regression allowed.
- [ ] **Step 5: Commit** `fix(designsystem): add hover, focus and touch-target indication to <components>`

---

### Task 10: Journeys `desktop_keyboard_mouse` and `config_combinations`

**Files:**
- Create: `app/src/journeysTest/desktop_keyboard_mouse.journey.xml`
- Create: `app/src/journeysTest/config_combinations.journey.xml`

Format: copy the `<journey name><description><actions><action>` shape of `pane_boundary_state_retention.journey.xml`. Descriptions name the AVDs and the install-by-serial rule.

- [ ] **Step 1: `desktop_keyboard_mouse`** actions, in order: Tab/arrows through the feed and into a thread (focus visible); Enter sends a DM, Shift+Enter adds a line; Esc in search, media viewer, fullscreen video; right-click a post opens the overflow menu; Ctrl+scroll zooms an image; hover over like/repost shows a state layer; freeform-resize the window narrow→wide with a draft open and a scrolled feed, verify text and scroll kept.
- [ ] **Step 2: `config_combinations`** on `Nubecita_Bench_Fold_1x1` then `_4x3`: open composer with text, scroll feed, start a video; resize (split screen) → rotate → fold → unfold; after each, verify draft text + cursor, feed scroll position and video position kept.
- [ ] **Step 3: Run both**, plus unchanged `tab_state_retention`, `pane_boundary_state_retention`, `search_second_pane` on the new fold AVDs. Record results in `docs/adaptive-testing.md`.
- [ ] **Step 4: Commit** `test(journeys): add desktop keyboard and mouse and config-combination journeys`

---

### Task 11: Foldable store screenshots

**Files:**
- Modify (uncommitted until promote): `fastlane/metadata/android/<locale>/images/…`
- Modify: `docs/adaptive-testing.md` § Store screenshots

- [ ] **Step 1: Check the image type**: read the installed `supply` gem's image-type list (`gem contents fastlane | grep supply/lib/supply.rb`) and the Play Developer API `AppImageType` enum for a foldable entry. Record the answer.
- [ ] **Step 2: Capture** on bench: 1:1 unfolded, 4:3 unfolded, 10:16 folded portrait, through the existing `screenshots_tablet` lane pattern (add a `screenshots_foldable` lane if the API accepts the type). Physical display id via `dumpsys SurfaceFlinger --display-id`, `screencap -d <id>`.
- [ ] **Step 3: Frame + localize** with `frame_marketing_screenshots` and `localize_marketing_screenshots`.
- [ ] **Step 4:** Commit only the lane (if added) and the doc. Leave images on an unmerged branch `chore/<id>-foldable-store-images` and note in the epic that `promote-to-production` publishes them. If the API has no foldable type, document the manual Play Console upload.

---

### Exit (spec 1.5)

- [ ] Every audit row pass or n/a; new journeys pass; screenshots ready.
- [ ] Top of stack: `./gradlew :app:assembleDebug`, touched modules' lint, `compose-expert` review on `git diff origin/main...HEAD`, bench smoke on `Nubecita_Bench_Phone` and `Nubecita_Bench_Fold`.
- [ ] `gh stack merge --squash --yes`; close children + epic.
