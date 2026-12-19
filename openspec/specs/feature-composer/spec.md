# feature-composer Specification

## Purpose
The unified post composer (`:feature:composer:api` + `:impl`) for new posts and replies: an MVI `ComposerViewModel` over `TextFieldState`, flat UI-ready `ComposerState`, and sealed status sums for the submit / parent-fetch / typeahead / external-link lifecycles. Covers text entry with a 300-grapheme limit, image attachments via the system picker, `@`-mention typeahead, per-post language + audience, quoted posts, **paste-a-link external preview cards** (CardyB), adaptive full-screen/dialog hosting, and parallel blob upload on submit. Renders as an `@MainShell` Nav3 entry.

## Requirements

### Requirement: `:feature:composer:api` exposes exactly one `NavKey`

The system SHALL expose `net.kikin.nubecita.feature.composer.api.ComposerRoute` as the sole `NavKey` for the composer capability: `data class ComposerRoute(val replyToUri: String? = null, val quotePostUri: String? = null, val mentionHandle: String? = null, val sharedText: String? = null, val sharedImageUri: String? = null) : NavKey`. Fields use `String?` rather than `AtUri`. The `:api` module MUST NOT contain UI components, ViewModels, or atproto SDK dependencies.

#### Scenario: Single NavKey for both modes

- **WHEN** the `:feature:composer:api` source tree is searched for types implementing `androidx.navigation3.runtime.NavKey`
- **THEN** the only match SHALL be `ComposerRoute`

#### Scenario: API module has no UI dependencies

- **WHEN** `:feature:composer:api`'s `build.gradle.kts` is inspected
- **THEN** the `dependencies { }` block SHALL declare `androidx.navigation3.runtime` (the module exporting `NavKey`) and `kotlinx.serialization.json` as `api` deps, and SHALL NOT depend on Compose, Hilt, or `:feature:composer:impl`. The module does not need an `AtUri` dependency because every AT-URI-bearing field is typed `String?`, not the SDK's `AtUri`.

#### Scenario: Existing composer entry points unaffected

- **WHEN** the composer is opened from the feed FAB, a reply, a quote, or a mention (no shared params)
- **THEN** behavior is identical to before this change; `sharedText` / `sharedImageUri` are null and ignored.

### Requirement: `ComposerViewModel` is the canonical presenter

The system SHALL expose `net.kikin.nubecita.feature.composer.impl.ComposerViewModel` as the only `ViewModel` for the composer screen. It MUST extend `MviViewModel<ComposerState, ComposerEvent, ComposerEffect>`, be `@HiltViewModel`-annotated with assisted factory `ComposerViewModel.Factory`, and receive `route: ComposerRoute` via assisted injection. It MUST expose `val textFieldState: TextFieldState` as the canonical text input source.

#### Scenario: Screen consumes ComposerViewModel via assisted injection

- **WHEN** `ComposerScreen` composes
- **THEN** it obtains `ComposerViewModel` via `hiltViewModel<ComposerViewModel, ComposerViewModel.Factory>(creationCallback = { factory -> factory.create(route) })` and forwards `ComposerEvent`s through `viewModel::handleEvent`

#### Scenario: replyToUri reaches the VM via the assisted route

- **WHEN** navigation pushes `ComposerRoute(replyToUri = "at://did:plc:abc/app.bsky.feed.post/xyz")`
- **THEN** `ComposerViewModel.Factory.create(route)` constructs the VM with the assisted `route` parameter, and `state.replyToUri == "at://did:plc:abc/app.bsky.feed.post/xyz"` on first emission

#### Scenario: Screen wires textFieldState into the text field

- **WHEN** `ComposerScreen` composes the primary text input
- **THEN** the `BasicTextField` call (inside `ComposerTextField`) SHALL pass `state = viewModel.textFieldState` (no `value` / `onValueChange` parameters)

### Requirement: `ComposerState` carries count, attachments, and submit status as flat UI-ready fields

The system SHALL expose `ComposerState` implementing `UiState` with flat UI-ready fields: `graphemeCount: Int`, `isOverLimit: Boolean` (`graphemeCount > 300`), `attachments: ImmutableList<ComposerAttachment>` (max 4), `replyToUri: String?`, `replyParentLoad: ParentLoadStatus?`, and `submitStatus: ComposerSubmitStatus`. `ComposerState` MUST NOT contain a `text: String` field or remote data wrappers like `Async<T>` or `Result<T>`.

#### Scenario: Default state has zero count and idle submit

- **WHEN** `ComposerViewModel` emits its initial state in new-post mode
- **THEN** `state.graphemeCount == 0`, `state.isOverLimit == false`, `state.attachments.isEmpty()`, `state.replyToUri == null`, `state.replyParentLoad == null`, and `state.submitStatus == ComposerSubmitStatus.Idle`

#### Scenario: Reply mode initializes with parent load in progress

- **WHEN** `ComposerViewModel` emits its initial state with `replyToUri` non-null
- **THEN** `state.replyToUri` matches the route argument, `state.replyParentLoad == ParentLoadStatus.Loading`, and `state.submitStatus == ComposerSubmitStatus.Idle`

#### Scenario: `isOverLimit` mirrors grapheme count

- **WHEN** the user types text whose `graphemeCount` is exactly 301
- **THEN** the next emitted state has `state.isOverLimit == true`

### Requirement: Submission lifecycle is modeled as a sealed status sum

The system SHALL declare `sealed interface ComposerSubmitStatus` with variants `Idle`, `Submitting`, `SavingDraft`, `Success`, and `Error(val cause: ComposerError)`. Reducer MUST NOT set multiple states simultaneously or introduce flat boolean mirrors. Submission transitions `Idle -> Submitting`, then `Success` or `Error(cause)`. Saving a draft transitions `Idle -> SavingDraft -> Idle`; `Submit` and `SaveDraft` MUST be ignored while the status is `SavingDraft` or `Submitting`.

#### Scenario: Submit transitions to Submitting

- **WHEN** `state.submitStatus == Idle`, `textFieldState.text == "hello"`, `state.isOverLimit == false`, and a `Submit` event is dispatched
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.Submitting`

#### Scenario: Successful submission transitions to Success

- **WHEN** `state.submitStatus == Submitting` and the underlying `PostingRepository.createPost` returns `Result.success`
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.Success`

#### Scenario: Failed submission transitions to Error with cause

- **WHEN** `state.submitStatus == Submitting` and `PostingRepository.createPost` returns `Result.failure(IOException(...))`
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.Error(cause)` where `cause` is a typed `ComposerError` mapped from the exception

#### Scenario: Retry from Error replaces the error

- **WHEN** `state.submitStatus == ComposerSubmitStatus.Error(...)` and a `Submit` event is dispatched
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.Submitting` and the prior error is no longer observable in state

#### Scenario: Saving a draft is its own status

- **WHEN** `state.submitStatus == Idle` and a `SaveDraft` event is dispatched for a new post with content
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.SavingDraft`, and a `Submit` event dispatched before the save finishes is ignored

### Requirement: Reply parent fetch lifecycle is modeled as a sealed status sum

The system SHALL declare `sealed interface ParentLoadStatus` with variants `Loading`, `Loaded(val post: ParentPostUi)`, and `Failed(val cause: ComposerError)`. In reply mode, `ComposerViewModel` MUST kick off a parent-post fetch on initialization. The fetch MUST resolve both the immediate parent reference and the thread root reference (required to construct the AT Protocol `reply` field). Submission MUST be blocked unless `replyParentLoad is ParentLoadStatus.Loaded`.

#### Scenario: Reply mode emits Loading then Loaded

- **WHEN** `ComposerRoute(replyToUri = parentUri)` is opened and the parent fetch succeeds
- **THEN** the state transitions through `replyParentLoad == ParentLoadStatus.Loading`, then `replyParentLoad == ParentLoadStatus.Loaded(post)` where `post.parentRef.uri.toString() == parentUri`

#### Scenario: Parent fetch failure blocks submission

- **WHEN** `state.replyParentLoad == ParentLoadStatus.Failed(_)` and the user has typed valid text
- **THEN** dispatching `Submit` SHALL NOT transition `submitStatus` to `Submitting` and SHALL NOT call `PostingRepository`

#### Scenario: Parent fetch retry from Failed

- **WHEN** `state.replyParentLoad == ParentLoadStatus.Failed(_)` and a `RetryParentLoad` event is dispatched
- **THEN** the next state has `replyParentLoad == ParentLoadStatus.Loading` and the parent fetch is reattempted

### Requirement: Character limit is enforced at 300 Unicode extended grapheme clusters

The system SHALL count each post's characters as Unicode extended grapheme clusters (`MAX_GRAPHEMES = 300`) using `java.text.BreakIterator.getCharacterInstance()`, and SHALL also count the text's UTF-8 bytes (`MAX_TEXT_BYTES = 3000`). A post is over the limit when it exceeds either. The Post button MUST be disabled when any post is over the limit or has no content. Submission MUST NOT silently truncate text.

#### Scenario: Counter matches grapheme count for emoji input

- **WHEN** the user enters a string containing a ZWJ-joined emoji sequence whose `String.length` is 11 UTF-16 units but whose grapheme count is 1
- **THEN** that post's grapheme count SHALL equal 1, not 11

#### Scenario: Post button disabled when over limit

- **WHEN** any post is over the limit
- **THEN** the rendered Post button has `enabled == false` and dispatching `Submit` is a no-op

#### Scenario: Post button disabled when empty

- **WHEN** a post's text is blank and it has no attachment, GIF, video or loaded quote, and the submit status is idle
- **THEN** the Post button has `enabled == false`

#### Scenario: Within graphemes but over bytes

- **WHEN** a post holds 300 ZWJ family-emoji sequences (300 graphemes, 7,500 UTF-8 bytes)
- **THEN** the post is over the limit and the Post button has `enabled == false`

#### Scenario: Submission preserves full text

- **WHEN** a post's text is exactly 300 graphemes (boundary, not over) within 3,000 bytes and `Submit` succeeds
- **THEN** the published record has `text` equal to the field's text byte-for-byte with no truncation

### Requirement: Image attachments cap at 4 and use the system photo picker

The system SHALL allow up to 4 image attachments per composition using `PickMultipleVisualMedia` configured with `maxItems = 4 - state.attachments.size` (falling back to `PickVisualMedia` when remaining capacity is 1). The Add Image affordance MUST be disabled when `attachments.size == 4`. The reducer MUST defensively cap attachments at 4.

#### Scenario: Picker invocation respects the cap

- **WHEN** `state.attachments.size == 2` and the user taps "Add image"
- **THEN** the launched picker is configured with `maxItems = 2` (remaining capacity), not the absolute cap of 4

#### Scenario: Reducer enforces the cap defensively

- **WHEN** `state.attachments.size == 3` and an `AddAttachments` event arrives carrying 3 URIs
- **THEN** the next state has `attachments.size == 4` (one new URI accepted, two dropped)

#### Scenario: Add-image affordance disabled at the cap

- **WHEN** `state.attachments.size == 4`
- **THEN** the rendered "Add image" affordance has `enabled == false`

#### Scenario: Attachment removal mutates state

- **WHEN** `state.attachments` contains three items and a `RemoveAttachment(index = 1)` event is dispatched
- **THEN** the next state has `attachments.size == 2` and item at original index 1 is absent

### Requirement: Submission uploads blobs in parallel before creating the record

The system SHALL upload all attached image blobs in parallel (via `coroutineScope { ... awaitAll() }`) before invoking `PostingRepository.createPost`. The record creation call MUST NOT begin until every blob upload has succeeded. Any blob upload failure MUST abort the entire submission and route a `ComposerError.UploadFailed` to `submitStatus`. The record creation call MUST receive the resolved blob CIDs and (in reply mode) both the parent and root references.

#### Scenario: Parallel blob uploads precede record creation

- **WHEN** `state.attachments.size == 3` and `Submit` is dispatched
- **THEN** the test fake's invocation log records 3 `uploadBlob` calls completing before any `createPost` call begins

#### Scenario: Blob upload failure aborts submission

- **WHEN** `state.attachments.size == 2` and one of the two `uploadBlob` calls returns `Result.failure`
- **THEN** `createPost` is never invoked and the next state has `submitStatus == ComposerSubmitStatus.Error(ComposerError.UploadFailed)`

#### Scenario: Reply submission carries parent and root refs

- **WHEN** `state.replyParentLoad == ParentLoadStatus.Loaded(post)` where `post.parentRef` and `post.rootRef` are populated and `Submit` succeeds
- **THEN** the `createPost` call's record has its `reply.parent` set to `post.parentRef` and `reply.root` set to `post.rootRef`

### Requirement: Submitted records carry a `langs` field derived from the device's primary locale

The system SHALL ensure created `app.bsky.feed.post` records carry a non-empty `langs` BCP-47 array, defaulting to the device's primary locale via an injected `LocaleProvider`. When `langs` is explicitly supplied, valid non-empty tags override the default; invalid tags are dropped. When explicitly passed an empty list, the record MUST omit the `langs` field without locale fallback.

#### Scenario: V1 composer's submission carries the device-locale tag

- **WHEN** `ComposerViewModel.handleEvent(Submit)` succeeds with the device's primary locale set to `"ja-JP"` and the composer's `textFieldState.text` is `"こんにちは"`
- **THEN** the `app.bsky.feed.post` record in the published batch has `langs == ["ja-JP"]`

#### Scenario: Caller-supplied langs override the device-locale default

- **WHEN** a caller invokes `PostingRepository.createPost(text, attachments, replyTo, langs = listOf("es-MX"))` while the device's primary locale is `"en-US"`
- **THEN** the record's `langs` array is `["es-MX"]` and the device locale is NOT mixed in

#### Scenario: Invalid BCP-47 tags are dropped silently

- **WHEN** a caller passes `langs = listOf("en-US", "", "!", "es-MX")`
- **THEN** the record's `langs` array is `["en-US", "es-MX"]` (the empty string and bare `"!"` don't round-trip through `Locale.forLanguageTag` and are dropped)

#### Scenario: All-invalid input omits the field rather than emitting an empty array

- **WHEN** every tag in the caller's `langs` list fails BCP-47 validation
- **THEN** the record is created with `langs` omitted entirely (the lexicon does not accept empty `langs` arrays)

#### Scenario: Explicit empty list is honored without device-locale fallback

- **WHEN** a caller passes `langs = emptyList()` explicitly
- **THEN** the record is created with `langs` omitted entirely; the repository MUST NOT substitute the device-locale default

### Requirement: Composer language chip exposes a per-post BCP-47 override

The system SHALL expose the per-post language override through the floating toolbar's Language action and show the current language tags (localized display name or `"+N"` overflow) on the composer's summary line. Tapping the Language action opens a multi-select picker (`ModalBottomSheet` when the composer is a full-screen route, `Popup` when it sits in a dialog card or pane) with up to 3 selections from `BLUESKY_LANGUAGE_TAGS`. Dismissing without confirmation preserves previous state.

#### Scenario: Chip label reflects device-locale fallback when no override is set

- **GIVEN** `ComposerState.selectedLangs == null` and `ComposerViewModel.deviceLocaleTag == "en-US"`
- **WHEN** `ComposerScreen` renders
- **THEN** the summary line's language label is `"English"`

#### Scenario: Chip label reflects single explicit override

- **GIVEN** `ComposerState.selectedLangs == listOf("ja-JP")`
- **WHEN** `ComposerScreen` renders
- **THEN** the summary line's language label is `"Japanese"`

#### Scenario: Chip label shows overflow count for multi-language selection

- **GIVEN** `ComposerState.selectedLangs == listOf("en-US", "ja-JP", "es-MX")`
- **WHEN** `ComposerScreen` renders
- **THEN** the summary line's language label is `"English +2"`

#### Scenario: Cap-of-3 enforced as disabled checkboxes

- **GIVEN** the language picker is open and the user has checked 3 languages
- **WHEN** the user inspects an unchecked language row
- **THEN** that row's checkbox is rendered with `enabled = false`

#### Scenario: Picker dismiss without confirm leaves state unchanged

- **GIVEN** the language picker is open with `state.selectedLangs == null`, the user toggles two checkboxes inside the picker, and then taps `Cancel` (or drags the sheet down)
- **WHEN** the dismiss completes
- **THEN** `ComposerState.selectedLangs` is still `null`

#### Scenario: Submit with non-null selection passes it verbatim to createPost

- **GIVEN** `ComposerState.selectedLangs == listOf("ja-JP", "en-US")` and `Submit` succeeds
- **WHEN** `PostingRepository.createPost` is invoked
- **THEN** the call's `langs` parameter is `listOf("ja-JP", "en-US")`

#### Scenario: Submit with null selection falls back to repo's device-locale default

- **GIVEN** `ComposerState.selectedLangs == null` and `Submit` succeeds
- **WHEN** `PostingRepository.createPost` is invoked
- **THEN** the call's `langs` parameter is `null` (the repository's `LocaleProvider` then derives the device-locale default per `nubecita-wtq.12`'s contract)

#### Scenario: Picker on a medium-width window is a sheet

- **WHEN** the composer is a full-screen route on a 704dp window and the user taps the Language action
- **THEN** the picker opens as a `ModalBottomSheet`, as it does on a phone

### Requirement: Tab-internal navigation flows through `ComposerEffect`, not a Hilt-injected navigator

The system SHALL declare `sealed interface ComposerEffect : UiEffect` with variants `NavigateBack`, `ShowError(val error: ComposerError)`, and `OnSubmitSuccess(val newPostUri: AtUri)`. Effects MUST NOT carry Android resource IDs. The screen Composable collects effects in `LaunchedEffect` and controls `LocalMainShellNavState.current`. `ComposerViewModel` MUST NOT inject navigation controllers.

#### Scenario: VM constructor has no navigation state holder

- **WHEN** `ComposerViewModel`'s constructor is inspected
- **THEN** it SHALL NOT declare a parameter typed `MainShellNavState` or any `Navigator` flavor scoped to the outer shell

#### Scenario: Successful submit emits OnSubmitSuccess and screen pops

- **WHEN** the VM transitions `submitStatus` from `Submitting` to `Success`
- **THEN** the VM emits `ComposerEffect.OnSubmitSuccess(newPostUri)` and the collecting Composable invokes `LocalMainShellNavState.current.removeLast()`

#### Scenario: Back-press while idle pops without confirmation

- **WHEN** `textFieldState.text.isBlank() && state.attachments.isEmpty()` and the system back-press is received
- **THEN** the screen Composable invokes `LocalMainShellNavState.current.removeLast()` without a confirmation dialog

### Requirement: Discard confirmation follows the M3 full-screen-dialog discard pattern

The system SHALL show a confirmation when back is pressed on a non-empty composition, unless it is a draft unchanged since it was loaded or last saved, which closes without asking. The confirmation offers `Cancel` and `Discard`, plus `Save draft` when the composer is not a reply. Back-press MUST be ignored while `submitStatus` is `Submitting` or `SavingDraft`. The card uses `BasicAlertDialog` for a full-screen composer and `Popup` inside a card or pane, so there is one scrim layer.

#### Scenario: Confirmation appears for non-empty draft

- **WHEN** `textFieldState.text == "draft text"` and the system back-press is received
- **THEN** a `ComposerDiscardDialog` is shown overlaid on the composer with `Cancel` and `Discard` actions, plus `Save draft` when the composer is not a reply

#### Scenario: Cancel action dismisses the confirmation, keeps the composer

- **WHEN** the discard confirmation is shown and the user taps `Cancel`
- **THEN** the confirmation is dismissed, the composer remains visible, and `LocalMainShellNavState` is NOT mutated

#### Scenario: Discard action dismisses the composer

- **WHEN** the discard confirmation is shown and the user taps `Discard`
- **THEN** the composer is dismissed and nothing is saved

#### Scenario: Unchanged draft closes without asking

- **WHEN** a composer loaded from a draft is closed with no change to its content
- **THEN** no confirmation is shown and the composer is dismissed

#### Scenario: Compose primitive at Compact is `BasicAlertDialog`

- **WHEN** the composer is a full-screen route (any window narrower than 840dp, such as a 704dp unfolded foldable, where it sits beside the navigation rail)
- **THEN** the rendered confirmation uses `androidx.compose.material3.BasicAlertDialog` wrapping a custom-content card styled with `AlertDialogDefaults` (`shape`, `containerColor`, `tonalElevation`)

#### Scenario: Compose primitive at Medium/Expanded is `Popup`, not `Dialog`

- **WHEN** the composer is shown inside the adaptive dialog card or a pane narrower than the window
- **THEN** the rendered confirmation uses `androidx.compose.ui.window.Popup` wrapping an M3 `Surface`-based dialog card, and does NOT use `androidx.compose.material3.BasicAlertDialog`, `androidx.compose.material3.AlertDialog`, or `androidx.compose.ui.window.Dialog`

#### Scenario: Visible scrim density matches the M3 single-dim spec

- **WHEN** the discard confirmation is shown overlaid on the composer at any width class
- **THEN** the visible scrim covering the area outside the confirmation card is exactly one M3 scrim layer in luminance — equivalent to the composer's solo scrim inside a container, or the `BasicAlertDialog`'s solo scrim when the composer is a full-screen route — and does NOT visibly darken further when the confirmation appears inside a container (which would indicate two stacked Dialog scrims)

#### Scenario: Back-press ignored while submitting

- **WHEN** `state.submitStatus == ComposerSubmitStatus.Submitting` and the system back-press is received
- **THEN** no confirmation is shown and `LocalMainShellNavState` is not mutated

#### Scenario: Back-press ignored while saving a draft

- **WHEN** `state.submitStatus == ComposerSubmitStatus.SavingDraft` and the system back-press is received
- **THEN** no confirmation is shown and the composer stays open

### Requirement: Keyboard auto-focuses the input on screen entry

The system SHALL request focus on the composer text field on first composition such that the IME is visible without user interaction. The screen Composable MUST attach a `FocusRequester` to the text field and call `requestFocus()` from a `LaunchedEffect(Unit)` block. This behavior MUST hold for both new-post and reply modes.

#### Scenario: IME opens on entry

- **WHEN** `ComposerScreen` enters composition for the first time
- **THEN** the text field has focus and `LocalSoftwareKeyboardController.current.show()` has been invoked (or focus alone is sufficient to open the IME on the test device)

### Requirement: Material 3 Expressive treatment for the Post button and counter

The system SHALL render the Post action as the floating toolbar's `StandardFloatingActionButton`: enabled when the draft can be posted, visibly and semantically disabled when it cannot, and showing `NubecitaWavyProgressIndicator` (tap disabled) while `Submitting`. The counter arc tone shifts at 240 (warning) and 290 (error) graphemes; when `graphemeCount > 300` the counter is the over-limit signal (the borderless field has no outline).

#### Scenario: Submitting button shows wavy progress

- **WHEN** `state.submitStatus == ComposerSubmitStatus.Submitting`
- **THEN** the Post FAB renders `NubecitaWavyProgressIndicator` and taps are ignored

#### Scenario: Disabled FAB is announced as disabled

- **GIVEN** an empty draft with no attachments
- **WHEN** a screen reader focuses the Post FAB
- **THEN** it is announced as disabled and tapping it does nothing

#### Scenario: Disabled FAB is inert and keeps its shape

- **GIVEN** the draft cannot be posted
- **WHEN** the user taps the Post FAB
- **THEN** no ripple or click occurs (its pointer input is consumed before the FAB's clickable)
- **AND** it is drawn with M3 disabled colors composited opaque, not an alpha layer, so its shadow is not clipped

#### Scenario: Counter color band at 240

- **WHEN** `state.graphemeCount` transitions from 239 to 240
- **THEN** the counter arc tone changes to the M3 tertiary/warn token

#### Scenario: Counter color band at 290

- **WHEN** `state.graphemeCount` transitions from 289 to 290
- **THEN** the counter arc tone changes to the M3 error token

#### Scenario: Over-limit input border

- **WHEN** `state.isOverLimit == true`
- **THEN** the counter shows the M3 error tone and the Post FAB is disabled

### Requirement: Composer registers as an `@MainShell` Nav3 entry for Compact-width hosting

The system SHALL contribute the `ComposerRoute` entry via `@Provides @IntoSet @MainShell EntryProviderInstaller` in `:feature:composer:impl` without `@OuterShell`. It resolves `ComposerScreen` by passing `route` to `ComposerViewModel.Factory.create(route)` via assisted injection. This one entry hosts the composer inside `MainShell` at every width: full-screen below 840dp and, through its adaptive-dialog metadata, a dialog card from 840dp. There is no separate overlay.

#### Scenario: MainShell qualifier on the entry installer

- **WHEN** `:feature:composer:impl` Hilt modules are inspected
- **THEN** exactly one `EntryProviderInstaller` provider exists, qualified with `@MainShell` and not with `@OuterShell`

#### Scenario: Tab-internal push lands the composer at Compact

- **WHEN** the active `WindowWidthSizeClass` is `COMPACT` and code inside `MainShell` invokes `LocalMainShellNavState.current.add(ComposerRoute())`
- **THEN** the inner `NavDisplay` resolves the entry and renders `ComposerScreen` filling the pane

#### Scenario: The same entry is the dialog from 840dp

- **WHEN** the window is 840dp wide or wider and code inside `MainShell` invokes `LocalMainShellNavState.current.add(ComposerRoute())`
- **THEN** the same entry renders `ComposerScreen` inside the adaptive dialog card

### Requirement: `:feature:composer:impl` follows the standard module conventions

`:feature:composer:impl` SHALL apply `nubecita.android.feature` and declare namespace `net.kikin.nubecita.feature.composer.impl`. It depends on `:feature:composer:api`, `:core:posting`, `:core:common:navigation`, and `:core:designsystem`, but MUST NOT depend on `:app`. `:feature:composer:api` applies `nubecita.android.library`.

#### Scenario: impl applies the feature convention plugin

- **WHEN** `:feature:composer:impl/build.gradle.kts` is inspected
- **THEN** the `plugins { }` block applies `nubecita.android.feature`

#### Scenario: api applies the library convention plugin

- **WHEN** `:feature:composer:api/build.gradle.kts` is inspected
- **THEN** the `plugins { }` block applies `nubecita.android.library` and does NOT apply `nubecita.android.library.compose` or `nubecita.android.hilt`

### Requirement: Screenshot test contract covers five content states plus an adaptive-Dialog baseline

The system SHALL maintain Compose screenshot tests in `:feature:composer:impl` covering six fixtures in Light and Dark themes (12 images): empty composer, near-limit (295 graphemes), submitting, attached images (3 chips), reply mode, and empty composer at Expanded width as Dialog overlay (`widthIn(max = 640.dp)`). All fixtures MUST use deterministic test data.

#### Scenario: Empty fixture pair exists

- **WHEN** the `screenshotTest` source set of `:feature:composer:impl` is enumerated
- **THEN** there exist two screenshot tests rendering an empty `ComposerState`, one in Light theme and one in Dark theme

#### Scenario: Near-limit fixture pins at 295

- **WHEN** the near-limit screenshot test is loaded
- **THEN** the `ComposerState` fixture has `graphemeCount == 295` and `isOverLimit == false`

#### Scenario: Attached-images fixture renders 3 chips

- **WHEN** the attached-images screenshot test is loaded
- **THEN** the `ComposerState` fixture has `attachments.size == 3` and the rendered output shows 3 attachment thumbnails

#### Scenario: Reply fixture renders parent card

- **WHEN** the reply-mode screenshot test is loaded
- **THEN** the `ComposerState` fixture has `replyParentLoad is ParentLoadStatus.Loaded` and the rendered output shows a parent-post card above the input field

#### Scenario: Adaptive Dialog fixture renders with width cap

- **WHEN** the Expanded-width Dialog screenshot test is loaded
- **THEN** the rendered Dialog content is constrained by `Modifier.widthIn(max = 640.dp)`, is centered horizontally, and is overlaid on a scrim against a stub backing surface

#### Scenario: Submitting fixture pins mid-submission state

- **WHEN** the Submitting screenshot test is loaded
- **THEN** the `ComposerState` fixture has `submitStatus == ComposerSubmitStatus.Submitting`

#### Scenario: All fixtures present in both themes

- **WHEN** the screenshot test directory is enumerated
- **THEN** there are exactly 12 fixture images: {empty, near-limit, submitting, with-images, reply, empty-expanded-dialog} × {light, dark}

### Requirement: Unit-test coverage for the composer state machine

The system SHALL maintain unit tests in `:feature:composer:impl` covering: initial states (new post, reply loading/loaded/failed), `snapshotFlow` text tracking and limit derivation, grapheme counter emoji boundary, attachment cap and removal, submission transitions (idle/submitting/success/error), retry, and reply refs. Tests MUST use fakes and run offline.

#### Scenario: Test suite enumerates the canonical state transitions

- **WHEN** the `:feature:composer:impl` test source set is enumerated
- **THEN** at least one `@Test` method exists for each item in the list above (named or annotated such that the mapping is unambiguous)

#### Scenario: Tests run without network

- **WHEN** the composer unit tests are executed under `./gradlew :feature:composer:impl:testDebugUnitTest`
- **THEN** no real `HttpClient` or atproto `XrpcClient` is instantiated and the suite passes offline

### Requirement: Composer text input is owned by Compose `TextFieldState`

`ComposerViewModel` SHALL hold one `TextFieldState` per post and expose it by post id; that state is the canonical text of the post. `ComposerScreen` MUST use the state-based text field overload for every post (`BasicTextField(state = …)` in the borderless `ComposerTextField`). Legacy `value`/`onValueChange` overloads SHALL NOT be used. `ComposerState` and its per-post state MUST NOT contain a `text` field, and `ComposerEvent` MUST NOT contain a `TextChanged` variant.

#### Scenario: Screen wires TextFieldState directly

- **WHEN** `ComposerScreenContent` renders a post's text field
- **THEN** the call SHALL pass that post's `TextFieldState` as `state` and SHALL NOT pass `value` / `onValueChange` parameters

#### Scenario: One text state per post

- **WHEN** a thread has three posts
- **THEN** the ViewModel holds three distinct `TextFieldState` instances, and removing a post releases its instance

#### Scenario: TextChanged event is removed from the contract

- **WHEN** `ComposerEvent` is searched for variants matching the substring "TextChanged"
- **THEN** there SHALL be zero matches

#### Scenario: Composer state does not mirror the text

- **WHEN** `ComposerState` and the per-post state are inspected for fields named `text` of type `String` or `CharSequence`
- **THEN** there SHALL be zero matches

### Requirement: ViewModel observes `TextFieldState` via `snapshotFlow`

`ComposerViewModel` MUST observe `textFieldState` via `snapshotFlow { textFieldState.text.toString() to textFieldState.selection }` collected in `viewModelScope` from `init`. The collector SHALL drive both: (a) the grapheme counter (`state.graphemeCount`, `state.isOverLimit`); and (b) the typeahead pipeline (active `@`-token detection and the downstream query flow). No other path SHALL mutate `state.graphemeCount` or `state.isOverLimit`.

#### Scenario: Grapheme counter updates from the snapshot collector

- **WHEN** the user types a character into the composer
- **THEN** `state.graphemeCount` reflects `GraphemeCounter.count(textFieldState.text.toString())` after the next snapshot frame, with no `ComposerEvent` dispatched

#### Scenario: Submit reads from TextFieldState

- **WHEN** `ComposerViewModel.handleSubmit` constructs the create-post call
- **THEN** the `text` argument SHALL be sourced from `textFieldState.text.toString()` AND NOT from any field on `ComposerState`

### Requirement: Active mention token is detected by a pure helper

The system SHALL expose pure function `net.kikin.nubecita.feature.composer.impl.internal.currentMentionToken(text: CharSequence, cursor: Int): String?` returning the active mention token without leading `@`, or `null`. It returns `null` at position 0, after bare `@`, after word chars (e.g. email context), or across whitespace/second-`@` boundaries.

#### Scenario: Cursor after a single-character token

- **WHEN** `currentMentionToken("@a", 2)` is called
- **THEN** it SHALL return `"a"`

#### Scenario: Cursor after a bare `@`

- **WHEN** `currentMentionToken("@", 1)` is called
- **THEN** it SHALL return `null`

#### Scenario: Cursor inside an email-like context

- **WHEN** `currentMentionToken("hi alice@host.com", 17)` is called
- **THEN** it SHALL return `null`

#### Scenario: Cursor in the middle of an existing token

- **WHEN** `currentMentionToken("@alice.bsky.social trailing", 6)` is called
- **THEN** it SHALL return `"alice"`

#### Scenario: Cursor after a complete handle followed by a space

- **WHEN** `currentMentionToken("@alice.bsky.social ", 19)` is called
- **THEN** it SHALL return `null`

#### Scenario: Multi-byte token characters

- **WHEN** `currentMentionToken("@aliçe", 6)` is called
- **THEN** it SHALL return `"aliçe"` (token detection is character-based, not byte-based)

### Requirement: Typeahead state is a sealed status sum on `ComposerState`

`ComposerState` SHALL contain `typeahead: TypeaheadStatus` (default `Idle`). `TypeaheadStatus` MUST be a sealed interface with variants `Idle`, `Querying(val query: String)`, `Suggestions(val query: String, val results: ImmutableList<ActorTypeaheadUi>)`, and `NoResults(val query: String)`. Transient errors collapse to `Idle`.

#### Scenario: Initial state is Idle

- **WHEN** `ComposerViewModel` is constructed
- **THEN** `state.typeahead` SHALL equal `TypeaheadStatus.Idle`

#### Scenario: Typeahead pipeline transition through Querying → Suggestions

- **WHEN** the user types `@a`, the debounce window expires, the repository returns one or more actors
- **THEN** `state.typeahead` SHALL transition `Idle → Querying("a") → Suggestions("a", [...])` in that order

#### Scenario: Typeahead returns NoResults on empty actor list

- **WHEN** the typeahead repository returns an empty `actors` list for query `"zzz"`
- **THEN** `state.typeahead` SHALL equal `TypeaheadStatus.NoResults("zzz")`

#### Scenario: Typeahead returns Idle on repository failure

- **WHEN** the typeahead repository returns `Result.failure(...)` for any query
- **THEN** `state.typeahead` SHALL equal `TypeaheadStatus.Idle` AND no `ComposerEffect.ShowError` SHALL be emitted

### Requirement: Typeahead pipeline guarantees debounce semantics + distinctUntilChanged + mapLatest

`ComposerViewModel` MUST drive typeahead queries using `.distinctUntilChanged().mapLatest { token -> if (token.isNotEmpty()) delay(150.milliseconds); repo.searchTypeahead(token) }`. The pipeline guarantees 150ms debounce for non-empty tokens, suppression of consecutive duplicate queries, and cancellation of in-flight lookups when newer tokens arrive.

#### Scenario: mapLatest cancels in-flight queries

- **GIVEN** the user has typed `@al` and the typeahead repository is suspended on the resulting query
- **WHEN** the user types `i` (active token becomes `ali`) and the debounce window for `ali` expires
- **THEN** the suspended `searchTypeahead("al")` SHALL be cancelled, and only the result for `"ali"` SHALL be assigned to `state.typeahead`

#### Scenario: distinctUntilChanged drops duplicate consecutive tokens

- **GIVEN** the active token is `"a"` and `state.typeahead = Suggestions("a", [...])`
- **WHEN** the user deletes a character and immediately retypes the same character (active token returns to `"a"`)
- **THEN** the repository SHALL NOT be called a second time for `"a"`

### Requirement: Selecting a suggestion atomically replaces the active token

`ComposerViewModel` SHALL handle `ComposerEvent.TypeaheadResultClicked(actor: ActorTypeaheadUi)` by replacing the active mention substring `[@-position, cursor)` with `@<actor.handle> ` via `textFieldState.edit`. If the `@`-position cannot be found, it no-ops. After replacement, the typeahead state transitions to `Idle`.

#### Scenario: Replacement inserts canonical handle with trailing space

- **GIVEN** the composer text is `"hi @al"` with cursor at position 6
- **WHEN** `TypeaheadResultClicked(ActorTypeaheadUi(handle = "alice.bsky.social", ...))` is dispatched
- **THEN** the field's text SHALL become `"hi @alice.bsky.social "` and the cursor SHALL be at position 22

#### Scenario: Replacement is a no-op when the @-position cannot be re-located

- **GIVEN** between suggestion-arrival and click, the user moved the cursor outside the original `@token`
- **WHEN** `TypeaheadResultClicked(...)` is dispatched
- **THEN** the field's text SHALL be unchanged

#### Scenario: Typeahead returns to Idle after replacement

- **WHEN** a `TypeaheadResultClicked(...)` is processed and the replacement applied
- **THEN** `state.typeahead` SHALL equal `TypeaheadStatus.Idle` after the next snapshot emission

### Requirement: Suggestion list renders inline above the IME

When `state.typeahead` is `Suggestions` or `NoResults`, `ComposerScreenContent` SHALL render suggestions inline in an M3 `OutlinedCard` (`LazyColumn(heightIn(max = 240.dp))`) directly below the text field inside the scrolling body, and bring the list into view when it appears so it is not hidden behind the keyboard or the floating toolbar. Each row shows avatar, display name, and `@handle`, tapping which dispatches `TypeaheadResultClicked`. It does not render in `Idle` or `Querying`.

#### Scenario: Suggestions visible only in Suggestions or NoResults

- **WHEN** `state.typeahead` is `Idle` or `Querying(...)`
- **THEN** the typeahead container SHALL NOT be present in the composition

#### Scenario: Suggestion rows tap dispatches TypeaheadResultClicked

- **WHEN** a suggestion row is tapped
- **THEN** the host MUST dispatch `ComposerEvent.TypeaheadResultClicked(actor)` with the actor backing the tapped row

#### Scenario: Suggestions near the bottom of a long draft are brought into view

- **GIVEN** a long draft scrolled so the cursor is just above the toolbar
- **WHEN** typing `@al` produces `Suggestions`
- **THEN** the body scrolls so the suggestion card is visible above the floating toolbar

### Requirement: Typeahead does not interact with the submit lifecycle

The submit lifecycle (`ComposerSubmitStatus`) SHALL be independent of `TypeaheadStatus`. While `state.submitStatus is Submitting`, the text field's `enabled = false` flag SHALL prevent further IME edits and therefore further snapshot emissions; the typeahead state at the moment submit started SHALL persist until the next user-driven snapshot change. Submit MUST NOT clear `state.typeahead`.

#### Scenario: Typeahead state persists across submit

- **GIVEN** `state.typeahead` is `Suggestions(...)` and the user taps Post
- **WHEN** submit transitions through `Submitting` and resolves to `Success`
- **THEN** the navigation back / `OnSubmitSuccess` effect SHALL fire regardless of the prior typeahead state, and the screen tear-down SHALL not be gated by `typeahead`

### Requirement: Auto-detected external link preview card

When the user types or pastes a URL into the post text that is an `http(s)` URL and is NOT a Bluesky quote-link, the composer SHALL automatically fetch a link preview and display a link card below the text. The preview SHALL be fetched from the CardyB service (`cardyb.bsky.app/v1/extract`), mapping its `title`, `description`, and `image` into the card. Only the first eligible URL SHALL produce a card.

#### Scenario: Pasting a URL shows a preview card

- **WHEN** the user pastes `https://example.com/article` into the composer text
- **THEN** the composer fetches a preview and renders a link card with the title, description, domain, and thumbnail below the text field

#### Scenario: A Bluesky quote-link is not treated as an external card

- **WHEN** the pasted URL is a Bluesky post link (e.g. `https://bsky.app/profile/.../post/...`)
- **THEN** it is handled by quote-link detection and does NOT produce an external link card

#### Scenario: Only the first eligible URL produces a card

- **WHEN** the text contains two eligible URLs
- **THEN** only the first detected URL produces a card

#### Scenario: A page with a title but no description still shows a card

- **WHEN** the fetched preview has a non-empty title and a blank description
- **THEN** a card is shown (title + thumbnail, no description row) and the embed carries `description = ""`

#### Scenario: A shortened link resolves to its final destination

- **WHEN** the user pastes a shortened URL (e.g. `bit.ly/…`) and CardyB returns a redirect-resolved `url`
- **THEN** the `external.uri` of the posted embed is the resolved destination URL, not the shortened string the user typed

### Requirement: Link card is dismissable and does not re-pop

The link card SHALL provide a dismiss affordance. Dismissing it SHALL remove the card and memoize the URL so that the same URL still present in the text does NOT immediately produce a new card.

#### Scenario: Dismissing a card removes it

- **WHEN** the user taps the card's dismiss control
- **THEN** the card is removed and the same URL remaining in the text does not re-create a card

### Requirement: Link card mutual-exclusion with images, coexistence with quote

A link card SHALL be mutually exclusive with image/gallery attachments: while images are attached the composer SHALL NOT fetch or show a card, and adding images SHALL clear any existing card. A link card MAY coexist with a quoted post.

#### Scenario: Images suppress the card

- **WHEN** the composer has image attachments and the user pastes a URL
- **THEN** no link card is fetched or shown

#### Scenario: Adding images clears an existing card

- **WHEN** a link card is shown and the user adds an image attachment
- **THEN** the link card is cleared

#### Scenario: Removing images restores the card

- **WHEN** a card was auto-cleared by adding images, and the user then removes all images while the URL is still in the text
- **THEN** the card is re-detected and restored automatically (the image-induced clear did not memoize the URL)

#### Scenario: Card coexists with a quoted post

- **WHEN** the composer has a quoted post and a link card
- **THEN** both are retained

### Requirement: External embed is built on submit

When a post is submitted with a link card and no image attachments, the composer SHALL build an `app.bsky.embed.external` record from the card's uri/title/description. When a quoted post is also present, the embed SHALL be `app.bsky.embed.recordWithMedia` with the external as its media. When image attachments are present, the link card SHALL be dropped (images take the media slot).

#### Scenario: Card-only post emits an external embed

- **WHEN** a post with a link card and no images is submitted
- **THEN** the wire embed is `app.bsky.embed.external`

#### Scenario: Card plus quote emits recordWithMedia

- **WHEN** a post with a link card and a quoted post is submitted
- **THEN** the wire embed is `app.bsky.embed.recordWithMedia` with the external as media

#### Scenario: Images win over a card

- **WHEN** a post somehow carries both images and a card at submit
- **THEN** the images embed is emitted and the external is dropped

### Requirement: Thumbnail upload is best-effort

The link card's thumbnail SHALL be uploaded as the external embed's `thumb` blob at post time on a best-effort basis. If the thumbnail cannot be fetched or uploaded, the post SHALL still be created with the external embed minus the thumbnail. A thumbnail failure SHALL NOT block or fail the post.

#### Scenario: Thumbnail failure still posts the card

- **WHEN** the thumbnail download or upload fails at submit
- **THEN** the post is created with an external embed carrying uri/title/description and no thumb

### Requirement: Preview-fetch failure is silent

When the preview fetch returns no usable data (CardyB error, blank fields, network failure, or timeout), the composer SHALL NOT show a card and SHALL NOT surface an error to the user, and SHALL memoize the URL so it does not retry-loop.

#### Scenario: Failed fetch shows no card and no error

- **WHEN** the preview fetch fails for a pasted URL
- **THEN** no card is shown, no error message is surfaced, and the URL is not re-fetched while it remains in the text

### Requirement: Attach a KLIPY GIF or sticker
The composer SHALL let a user pick a KLIPY GIF or sticker and attach it to the post as a single previewed embed.

#### Scenario: Pick a GIF or sticker from the picker
- **WHEN** a user opens the KLIPY picker from the composer and selects an item
- **THEN** the picker closes and the composer shows an animated preview of the selected item with a remove affordance

#### Scenario: Remove the attached item
- **WHEN** a user removes the attached KLIPY item from the composer
- **THEN** the post no longer carries the KLIPY embed and the picker can be reopened

### Requirement: One embed per post
A post carries exactly one media embed, so the composer SHALL treat a picked KLIPY item (GIF or sticker) as mutually exclusive with photo attachments, SHALL have it replace an auto-detected link-card embed (they share the single external-embed slot), and MAY combine it with a quote (published as `app.bsky.embed.recordWithMedia`).

#### Scenario: Photos block the KLIPY entry point
- **WHEN** the composer already has photo attachments
- **THEN** the KLIPY picker entry point is disabled

#### Scenario: An attached KLIPY item blocks adding photos
- **WHEN** the composer already has a KLIPY item attached
- **THEN** adding photos is blocked

#### Scenario: A picked KLIPY item replaces an auto-detected link card
- **WHEN** a link-card embed is showing and the user picks a KLIPY item
- **THEN** the link card is cleared and the KLIPY item takes the external-embed slot

#### Scenario: A KLIPY item may coexist with a quote
- **WHEN** the composer has a quote attached and the user picks a KLIPY item
- **THEN** both are kept, and the post is published as record-with-media

### Requirement: Publish a KLIPY item as a recognizable external embed
When a post with an attached KLIPY item (GIF or sticker) is published, the composer SHALL write it as an `app.bsky.embed.external` whose URI is the KLIPY CDN media URL carrying pixel-dimension parameters, with an uploaded thumbnail, so that GIF-aware clients render it inline-animated.

#### Scenario: Posting a KLIPY item produces the recognized embed shape
- **WHEN** a user posts with an attached KLIPY item
- **THEN** the created record's external embed URI has host `static.klipy.com`, a path beginning `/ii/`, and positive `hh`/`ww` parameters, and carries an uploaded thumbnail blob

### Requirement: KLIPY branding and reporting in the picker
The picker SHALL present the KLIPY-required branding and a content-report affordance.

#### Scenario: Branding is visible
- **WHEN** the picker is shown
- **THEN** the search field shows the required "Search KLIPY" prompt and a "Powered by KLIPY" mark is visible

#### Scenario: Report from preview
- **WHEN** a user opens an item's preview and reports it with a reason
- **THEN** the report is submitted for that item

### Requirement: Composer shows the posting account

`ComposerScreenContent` SHALL render the signed-in account from `CurrentAccountRepository` (via `ComposerState.author`) as a 40dp avatar to the left of the text field, with the account's display name on one line above the field in `labelMedium` / `onSurfaceVariant`, ellipsized. When the account has no display name the handle MUST be shown. Content below the field (suggestions, attachments, cards, quote) aligns to the avatar's text column.

#### Scenario: Display name shown beside the avatar

- **GIVEN** `state.author.displayName == "Alice"`
- **WHEN** the composer renders
- **THEN** an avatar for Alice and the text `"Alice"` appear above the text field

#### Scenario: Handle fallback

- **GIVEN** `state.author.displayName` is blank and `handle == "alice.bsky.social"`
- **WHEN** the composer renders
- **THEN** the name line reads `"alice.bsky.social"`

### Requirement: Composer text field is borderless

The text field SHALL render with no outline and no floating label: only the placeholder ("What's on your mind?") and the text, on the screen's `surface`. It MUST remain driven by the VM-owned `TextFieldState` (`BasicTextField(state = …)`), keep `testTag("composer_text_field")`, auto-focus, and accept pasted images.

#### Scenario: No outline or label

- **WHEN** the composer renders with an empty draft
- **THEN** no outline or "Compose post" label is drawn; only the placeholder text is visible

#### Scenario: Image paste still attaches

- **WHEN** an image is pasted into the field
- **THEN** it is added as an attachment, as before

### Requirement: Composer body scrolls and keeps content clear of the keyboard and toolbar

The composer body SHALL scroll vertically. The screen MUST have a single IME owner: `Scaffold(contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime))`, the body consuming the scaffold padding, and the floating toolbar applying `imePadding()`. The scrolling content MUST carry bottom padding at least the toolbar's height plus its margin, so its last element can scroll clear of the toolbar, in both the full-screen and the `adaptiveDialog()` presentations.

#### Scenario: Long post scrolls

- **GIVEN** a draft longer than the visible area with the keyboard open
- **WHEN** the user keeps typing
- **THEN** the body scrolls and the cursor stays above the toolbar

#### Scenario: Last card reachable

- **GIVEN** a reply with a quoted post at the bottom
- **WHEN** the user scrolls to the end
- **THEN** the quoted post is fully visible above the toolbar

#### Scenario: Dialog presentation

- **GIVEN** the composer is shown as the Medium/Expanded `adaptiveDialog()` card with the keyboard open
- **WHEN** it renders
- **THEN** the floating toolbar sits above the keyboard, not behind it

### Requirement: Composer actions live in an M3 floating toolbar with Post as its FAB

The composer SHALL render a `HorizontalFloatingToolbar` with `FloatingToolbarDefaults.standardFloatingToolbarColors()`, anchored bottom-center, holding the Add image, GIF, Language and Audience actions, with Post as the toolbar's `StandardFloatingActionButton`.

#### Scenario: Toolbar actions open the existing pickers

- **WHEN** the Language action is tapped
- **THEN** the existing language picker opens (same for GIF and Audience)

#### Scenario: Audience uses the Settings icon and is hidden in reply mode

- **GIVEN** `state.replyToUri != null`
- **WHEN** the composer renders
- **THEN** the Audience action (Settings icon) is absent from the toolbar

### Requirement: Floating toolbar actions are announced once by name

Each toolbar action SHALL be an icon-only `IconButton` named by its icon's `contentDescription`, which the button merges so the label is announced once with the button role. Actions MUST NOT also set an `onClickLabel`, which would announce the label twice. The GIF action's visible "GIF" text is its name.

#### Scenario: Each action is announced once with its name

- **WHEN** a screen reader focuses the Add image action
- **THEN** it announces "Add image" and the button role once, with no duplicated label

### Requirement: Floating toolbar is always visible and rides the keyboard

The floating toolbar SHALL stay on screen at all times (no scroll-away behaviour): at the bottom of the composer when the keyboard is closed and directly on top of the keyboard when it is open.

#### Scenario: Toolbar stays visible while scrolling

- **WHEN** the user scrolls the body
- **THEN** the toolbar and the Post FAB remain on screen

#### Scenario: Toolbar sits on the keyboard

- **WHEN** the keyboard opens
- **THEN** the toolbar moves up to sit directly above it

### Requirement: Floating toolbar keeps the existing action enablement rules

The toolbar actions SHALL keep today's rules: GIF disabled while photos are attached, Add image unavailable while a GIF is attached, and every action disabled while a post is submitting.

#### Scenario: GIF disabled with photos

- **GIVEN** one or more photos are attached
- **WHEN** the composer renders
- **THEN** the GIF action is disabled

#### Scenario: Actions disabled while submitting

- **GIVEN** `state.submitStatus == ComposerSubmitStatus.Submitting`
- **WHEN** the composer renders
- **THEN** every toolbar action is disabled

### Requirement: Composer shows language and audience on a summary line

Under the text field the composer SHALL render one quiet line (`labelSmall` / `onSurfaceVariant`) with the current language label (same formatting as the former chip, including `"+N"` overflow) and, for top-level posts, the audience label, joined by `" · "`. The line is not interactive.

#### Scenario: Default top-level post

- **GIVEN** `selectedLangs == null`, device locale `en-US`, default audience, `replyToUri == null`
- **WHEN** the composer renders
- **THEN** the summary line reads `"English · Visible to all"` (localized)

#### Scenario: Reply omits audience

- **GIVEN** `replyToUri != null`
- **WHEN** the composer renders
- **THEN** the summary line shows only the language label

### Requirement: Attachment thumbnails are taller

The attachment strip SHALL keep its horizontal scroll, drag-to-reorder, ALT badge, remove button and tap-to-edit-alt behaviour, with thumbnails roughly 120dp tall (about double the previous chip height).

#### Scenario: Reorder still works

- **GIVEN** three attached photos
- **WHEN** the user drags the third thumbnail to the first position
- **THEN** `state.attachments` reflects the new order

### Requirement: A new post or quote can be saved as a draft from the close dialog

When a composer that is not a reply is closed with content, the confirmation SHALL be titled "Save this post as a draft?" and offer `Cancel`, `Discard` and `Save draft`, with `Save draft` last and emphasised. `Save draft` SHALL show the composer as busy, save through `DraftRepository`, and close the composer only when the save succeeds. A failed save MUST leave the composer open with the post intact. Saving is never automatic.

#### Scenario: Save succeeds

- **WHEN** the user closes a new post with text and taps `Save draft`
- **THEN** `DraftRepository.save` is called once with the composer's content, and the composer closes after it succeeds

#### Scenario: Save fails

- **WHEN** the save returns `DraftError.LimitReached`
- **THEN** the composer stays open with its text and attachments, and the draft-limit message is shown

#### Scenario: Video attached

- **WHEN** the composer holds a video and the close dialog is shown
- **THEN** the dialog includes the line that the video won't be saved

#### Scenario: Second tap while saving

- **WHEN** `Save draft` is dispatched while a save is in flight
- **THEN** no second request is made

#### Scenario: Reply

- **WHEN** a reply with text is closed
- **THEN** the dialog offers only `Cancel` and `Discard`

#### Scenario: Post too long

- **WHEN** the text is over 1000 graphemes and `Save draft` is tapped
- **THEN** no request is made and "This post is too long to save as a draft." is shown

#### Scenario: Any other failure

- **WHEN** the save fails for a reason other than the draft limit or the length
- **THEN** "Couldn't save the draft." is shown and the composer stays open

### Requirement: The top bar holds the drafts button

`ComposerScreen`'s top app bar SHALL show a drafts icon button beside the character counter when the composer is not a reply, and MUST NOT show it in reply mode. The button SHALL open the drafts list as a bottom sheet when the composer is a full-screen route and, when it sits in a dialog card or pane, in place of the composer's content inside the same surface, and SHALL be disabled while the composer is submitting or saving.

#### Scenario: New post

- **WHEN** the composer is opened for a new post or a quote
- **THEN** the drafts button is shown next to the counter

#### Scenario: Reply

- **WHEN** the composer is opened with a `replyToUri`
- **THEN** no drafts button is shown

### Requirement: The drafts list shows, pages and deletes drafts

The drafts list SHALL be driven by a `DraftsViewModel` extending `MviViewModel` with a sealed `DraftsLoadStatus`. It SHALL reload each time it is opened, show drafts newest first with up to two lines of text, the last-saved time and what each carries, load further pages at the end of the list, and ask in the row before deleting. A draft that is not openable SHALL show its reason, MUST NOT load when tapped and SHALL stay deletable. The list MUST NOT be a navigation route or use an event bus.

#### Scenario: First open

- **WHEN** the drafts list is opened
- **THEN** the first page is requested and its drafts are shown newest first

#### Scenario: Delete

- **WHEN** the bin on a row is tapped and the confirmation is accepted
- **THEN** the draft is deleted through `DraftRepository` and the row is removed

#### Scenario: Delete cancelled

- **WHEN** the confirmation is dismissed
- **THEN** no request is made and the row stays

#### Scenario: The question is asked in the row

- **WHEN** the bin on a row is tapped
- **THEN** that row shows the question with `Cancel` and `Delete` in place of the draft, and no dialog is opened over the list

#### Scenario: One row asks at a time

- **WHEN** a row is asking and the bin on another row is tapped
- **THEN** the first row shows its draft again and the second row asks

#### Scenario: A question left open

- **WHEN** the list is closed while a row is asking and then opened again
- **THEN** no row is asking

#### Scenario: Wide window

- **WHEN** the drafts button is tapped while the composer sits in a dialog card or pane
- **THEN** the list replaces the composer's content with a top bar and a way back, no second card or dialog is shown, and going back shows the post as it was

#### Scenario: Thread draft

- **WHEN** a draft with four posts is listed
- **THEN** its row shows the first post's text and "Thread · 4 posts", and tapping it opens the thread in the composer

#### Scenario: Thread draft over the cap

- **WHEN** a draft with 26 posts is listed
- **THEN** its row reads "Thread · 26 posts" with the hint line, tapping it does nothing, and its bin works

#### Scenario: No drafts

- **WHEN** the first page comes back empty
- **THEN** the list shows "No drafts yet. Close a post you've started to save it here."

#### Scenario: Load fails

- **WHEN** the first page fails to load
- **THEN** an error with a retry action is shown, and retrying requests the first page again

#### Scenario: More pages

- **WHEN** the end of the list is reached and the last response carried a cursor
- **THEN** the next page is requested and appended

### Requirement: Opening a draft loads it into the open composer

Picking an openable draft SHALL replace the composer's text, languages, audience, quoted post, link, and attachments with the draft's, and remember the draft's id. If the composer holds content that is not an unchanged draft, the composer SHALL first ask "Replace the post you've started?" with `Cancel`, `Discard and open` and `Save and open`; `Save and open` SHALL load the picked draft only after the current content was saved.

#### Scenario: Empty composer

- **WHEN** a draft is picked while the composer is empty
- **THEN** the draft's content is loaded with no dialog

#### Scenario: Composer has content

- **WHEN** a draft is picked while the composer holds unsaved text
- **THEN** the replace dialog is shown, and `Cancel` leaves the composer as it was

#### Scenario: Only a video to lose

- **WHEN** a draft is picked while the composer holds a video and nothing a draft can keep
- **THEN** the replace dialog offers `Cancel` and `Discard and open` only

#### Scenario: Save and open fails

- **WHEN** `Save and open` is chosen and the save fails
- **THEN** the picked draft is not loaded and the composer's content is unchanged

### Requirement: A composer opened from a draft updates and consumes that draft

In a composer that was loaded from a draft, `Save draft` SHALL update that draft, closing with no changes SHALL close without a dialog, and `Post` SHALL pass the draft's id on the outgoing post so the draft is deleted once the post is sent. Deleting the loaded draft from the list SHALL make the composer forget its id while keeping its content.

#### Scenario: Save again

- **WHEN** a loaded draft is edited and saved
- **THEN** `DraftRepository.save` is called with that draft's id

#### Scenario: Close unchanged

- **WHEN** a loaded draft is closed without any change
- **THEN** the composer closes and no dialog is shown

#### Scenario: Video attached to a loaded draft

- **WHEN** a video is attached to a loaded draft and the composer is closed
- **THEN** the close confirmation is shown, although a draft cannot hold the video

#### Scenario: Loaded draft deleted from the list

- **WHEN** the draft the composer was loaded from is deleted from the drafts list
- **THEN** the composer forgets the draft, drops the images that came from it, and keeps its text and anything added since

#### Scenario: Post

- **WHEN** a loaded draft is posted
- **THEN** the `PostDraft` handed to `OutgoingPostStore` carries the draft's id

### Requirement: A restored link is kept exactly as saved

The composer SHALL hold a draft's link URL apart from its preview. A preview fetch that fails, returns nothing or returns a different URL MUST NOT change the held URL, and text scanning MUST NOT replace it. Saving again SHALL send the URL back unchanged unless the user removed the card. A URL recognised as a GIF SHALL be shown as a GIF without a preview fetch.

#### Scenario: Preview unavailable

- **WHEN** a draft with a link is opened while offline and saved again
- **THEN** the saved draft carries the same link URL

#### Scenario: GIF

- **WHEN** a draft whose link is a GIF URL is opened
- **THEN** the GIF is shown and no link-preview request is made

#### Scenario: Card removed

- **WHEN** the user removes the restored card and saves
- **THEN** the saved draft has no link

#### Scenario: Posting without a preview

- **WHEN** a restored link that has no preview is posted
- **THEN** a GIF URL is posted the way a picked GIF is, and any other link is posted as a card titled with its URL

#### Scenario: Preview rewrites the URL

- **WHEN** the preview fetch returns a different URL than the draft's
- **THEN** saving again still sends the draft's original URL

### Requirement: The composer shows where a draft's images are

When a loaded draft has media on another device, the composer SHALL show a notice naming the count and the device with a `Remove them` action, MUST disable adding media and `Post`, and SHALL save the draft with that media untouched until `Remove them` is used. When images saved on this device are missing, the composer SHALL say how many and drop them from the draft on the next save.

#### Scenario: Images on another device

- **WHEN** a draft with two images saved on "Google Pixel 8" is opened
- **THEN** the notice is shown, `Post` and the attach actions are disabled, and saving sends the two image references back unchanged

#### Scenario: Remove them

- **WHEN** `Remove them` is tapped and the draft is saved
- **THEN** the saved draft has no media, and `Post` and the attach actions work

#### Scenario: Images gone

- **WHEN** a draft saved on this device with three images is opened after one file was removed
- **THEN** two images are restored with their alt text and the notice says one image is no longer on this device

### Requirement: Composer confirmation dialogs render a data-driven action list

Composer confirmation dialogs SHALL render their actions from a list parameter (`ImmutableList<ComposerDialogAction>`) rather than hard-coded button slots, and take a title and an optional message. The close confirmation MUST supply `Cancel` and `Discard` in reply mode and `Cancel`, `Discard`, `Save draft` otherwise, identically at Compact and Medium/Expanded. An action MAY be destructive or emphasised.

#### Scenario: Action set is data-driven

- **WHEN** the source of the discard confirmation dialog is inspected
- **THEN** its actions are rendered from an iterable / list parameter (e.g. `actions: ImmutableList<ComposerDialogAction>`) rather than hard-coded `confirmButton` / `dismissButton` slots

#### Scenario: Reply mode has two actions

- **WHEN** the close confirmation is rendered for a reply
- **THEN** the rendered action list contains exactly two items: `Cancel` and `Discard`

#### Scenario: A new post has three actions

- **WHEN** the close confirmation is rendered for a new post or a quote
- **THEN** the rendered action list is `Cancel`, `Discard`, `Save draft`, in that order, with `Save draft` emphasised

#### Scenario: Same action list drives both renderings

- **WHEN** the same `ImmutableList<ComposerDialogAction>` is passed into the discard confirmation at Compact and at Medium/Expanded
- **THEN** the rendered actions, their labels, their order, and their `onClick` lambdas are identical across both width classes — only the wrapping Compose primitive differs (`BasicAlertDialog` vs. `Popup`)

### Requirement: Adaptive container — full-screen route below 840dp, centered Dialog from 840dp

The system SHALL register `ComposerRoute` for a new post with the adaptive-dialog navigation metadata, and every push site SHALL use a plain navigation push with no width check. Below 840dp window width the composer SHALL render full-screen as a normal route; from 840dp it SHALL render as a centered dialog card capped at 640dp wide over a scrim, with the screen beneath it kept composed.

#### Scenario: A 704dp window opens the composer full-screen

- **WHEN** the window is 704dp wide and the Feed FAB is tapped
- **THEN** the composer opens as a full-screen route beside the navigation rail, with no card and no scrim

#### Scenario: An 840dp window opens the composer as a dialog

- **WHEN** the window is 840dp wide or wider and the Feed FAB is tapped
- **THEN** the composer renders inside a centered card no wider than 640dp over a scrim, and the Feed beneath it stays composed

#### Scenario: Compact launches via NavDisplay push

- **WHEN** the window is narrower than 600dp and the Feed FAB is tapped
- **THEN** a `ComposerRoute` is pushed and the composer fills the window

### Requirement: Composer surfaces follow the composer's container

The composer's discard confirmation, drafts list, and audience, language and GIF pickers SHALL choose their presentation by whether the composer is a full-screen route or sits in a dialog card or pane, never by window size class. A full-screen route beside the navigation rail is narrower than the window and SHALL still count as full-screen.

#### Scenario: Pickers follow the composer's container

- **WHEN** the composer is a full-screen route beside the navigation rail on a 704dp window and the user opens the drafts list
- **THEN** the drafts list opens as a sheet over the composer, as it does on a phone

#### Scenario: Pickers inside the dialog card stay in the card

- **WHEN** the composer is in the dialog card on a 900dp window and the user opens the drafts list
- **THEN** the drafts list replaces the composer's content inside the same card and adds no extra layer

### Requirement: The composer writes a thread

The composer SHALL hold an ordered, never-empty list of posts. Each post SHALL have its own text, grapheme and byte counts, images with alt text, video, GIF or link card, and quoted post. Languages, the reply and quote audience, the reply target, the saved-draft link and the submit status SHALL apply to the whole thread.

#### Scenario: Per-post content

- **WHEN** an image is attached to the second post of a thread
- **THEN** the first and third posts have no image

#### Scenario: Thread-wide settings

- **WHEN** the language or the audience is changed while the third post is active
- **THEN** the summary line under the first post shows the change and the published thread carries it for every post

#### Scenario: Entry points seed the first post

- **WHEN** the composer is opened as a reply, a quote, a mention from a profile, or from shared text or a shared image
- **THEN** that content is on the first post

### Requirement: Actions act on the active post

Exactly one post SHALL be active: the one holding the cursor. Toolbar actions (photo, GIF, video), the top-bar counter and mention suggestions SHALL act on the active post. An action raised from a post's own content (remove an image, edit alt text, remove a quote or card, retry an upload) SHALL act on that post. Making another post active SHALL close the mention suggestions and cancel their pending query.

#### Scenario: Toolbar acts on the active post

- **WHEN** a thread has three posts, the second is active and an image is added from the toolbar
- **THEN** the image is attached to the second post only

#### Scenario: Counter follows the active post

- **WHEN** the active post changes from the first to the third
- **THEN** the top-bar counter shows the third post's count

#### Scenario: Switching posts closes suggestions

- **WHEN** mention suggestions are showing for one post and another post is tapped
- **THEN** the suggestions close

### Requirement: Single-post and edit modes are unchanged by threads

A composer with one post SHALL look and behave as it did before threads, apart from the add action. Edit mode SHALL stay a single post with no add action and no post menu.

#### Scenario: Single post is unchanged

- **WHEN** the composer is opened for a new post
- **THEN** it shows one post and no thread controls other than the add action

#### Scenario: Edit mode

- **WHEN** the composer is opened to edit a post
- **THEN** no add action and no post menu are shown

### Requirement: Posts are added from the floating toolbar

The floating toolbar SHALL end with an "Add another post" action, separated from the other actions, using the Material Symbols `post_add` glyph. It SHALL insert an empty post directly after the active post, make it active and move focus to it. It SHALL be disabled at 25 posts and while submitting, and hidden in edit mode.

#### Scenario: Insert after the active post

- **WHEN** a thread has posts A, B, C with A active and the add action is tapped
- **THEN** the thread is A, new, B, C and the new post has focus

#### Scenario: Cap

- **WHEN** the thread has 25 posts
- **THEN** the add action is disabled

### Requirement: The active post has a menu to move or delete it

When the thread has two or more posts, the active post SHALL show a ⋮ menu with Move up, Move down and Delete post. Move up SHALL be disabled on the first post and Move down on the last. A moved post SHALL keep everything it holds and stay active. The last remaining post cannot be deleted.

#### Scenario: Move

- **WHEN** Move up is chosen on the third post of a thread
- **THEN** it becomes the second post with its text, media and quote, and stays active

#### Scenario: Ends

- **WHEN** the menu is opened on the first post
- **THEN** Move up is disabled

### Requirement: Deleting a post asks first and releases what it held

Deleting a post that has content SHALL ask for confirmation through the composer's data-driven dialog; an empty post SHALL be removed at once. Deleting a post SHALL cancel its video upload, link and quote fetches and delete media copies it owns, and nothing that finishes later for that post SHALL change the composer.

#### Scenario: Delete with content

- **WHEN** Delete post is chosen on a post that has text
- **THEN** a confirmation is shown, and the post is removed only when it is accepted

#### Scenario: Delete an empty post

- **WHEN** Delete post is chosen on an empty post
- **THEN** it is removed without a confirmation

#### Scenario: Delete during an upload

- **WHEN** a post whose video is still uploading is deleted
- **THEN** the upload is cancelled and its later result changes nothing

### Requirement: Focus moves to a neighbour when the active post is deleted

When the active post is deleted, the previous post SHALL become active with the cursor at the end of its text, or the new first post when the first was deleted.

#### Scenario: Focus after delete

- **WHEN** the active second post of three is deleted
- **THEN** the first post is active with the cursor at the end of its text

#### Scenario: First post deleted

- **WHEN** the active first post of three is deleted
- **THEN** the post that is now first is active

### Requirement: A thread is posted only when every post is ready

The Post action SHALL be enabled only when every post has content, is within both text limits, has alt text on every photo of a gallery, has any quote loaded and quotable, and has any video fully uploaded, and the thread-level rules hold (reply target loaded and replyable, nothing in flight, no draft media held on another device).

#### Scenario: One empty post blocks the thread

- **WHEN** the second of three posts is empty
- **THEN** the Post action is disabled

#### Scenario: Unfinished upload on any post

- **WHEN** the third post's video is still uploading
- **THEN** the Post action is disabled

### Requirement: A post that blocks posting can be found

A post that is not active and is over a text limit SHALL show its own count in the error colour.

#### Scenario: Blocking post is findable

- **WHEN** the first post is over the limit and the third post is active
- **THEN** the first post shows its count in the error colour

### Requirement: Posting hands the thread over as one unit

Posting SHALL hand the whole thread to the outgoing store as one unit, in order, with the thread's languages, audience and reply target, and close the composer. A thread with a reply target SHALL send no audience.

#### Scenario: Submit

- **WHEN** Post is tapped on a valid three-post thread
- **THEN** the outgoing store receives one thread of three posts in order and the composer closes

#### Scenario: Reply thread

- **WHEN** Post is tapped on a thread that replies to a post
- **THEN** the thread is handed over with its reply target and no audience

### Requirement: A thread's layout shows what is shared and what is active

In a thread, a line SHALL join the posts' avatars, the author name SHALL show on the first post only, and the language and audience summary SHALL show once under the first post. Posts that are not active SHALL be de-emphasised by text colour, not by reduced opacity.

#### Scenario: Summary shown once

- **WHEN** a three-post thread is shown
- **THEN** the language and audience summary appears under the first post only

### Requirement: A thread is announced to assistive technology

Each post's field SHALL be announced as "Post i of N" when the thread has more than one post, and the Post action SHALL be announced as posting a thread of N.

#### Scenario: Field announcement

- **WHEN** the second of three posts takes focus with a screen reader on
- **THEN** it is announced as post 2 of 3

### Requirement: A thread scrolls inside the composer's container

Below 840dp the thread SHALL scroll in the full-screen composer with the toolbar riding the keyboard. From 840dp it SHALL scroll inside the dialog card with the toolbar at the card's bottom edge.

#### Scenario: Tablet

- **WHEN** a thread taller than the dialog card is shown at 840dp or wider
- **THEN** the thread scrolls inside the card and the toolbar stays at the card's bottom edge

### Requirement: The composer saves and opens thread drafts

Saving SHALL send every post of the thread with the thread's languages and audience. Opening a thread draft SHALL replace the composer's posts with one per draft post, cancelling whatever the previous posts had in flight. A post's video SHALL be left out of a saved draft without a prompt, and a thread that replies to a post cannot be saved, as for a single post.

#### Scenario: Save and reopen

- **WHEN** a three-post thread is saved as a draft and opened again
- **THEN** the composer shows the three posts in order with their text, images, quotes and links

#### Scenario: Reply thread

- **WHEN** a thread that replies to a post is closed
- **THEN** saving as a draft is not offered

### Requirement: The composer tracks where each draft post came from

Each post SHALL remember which draft post it was opened from, and after a successful save that link SHALL be reset to the saved order. When a save fails because the draft changed elsewhere, the composer SHALL tell the user, keep everything typed, and let go of the draft so the next save creates a new one.

#### Scenario: Reordered then saved twice

- **WHEN** an opened thread draft is reordered, saved, and saved again unchanged
- **THEN** the second save writes the posts in the same order as the first

#### Scenario: Changed elsewhere

- **WHEN** a save fails with the "changed elsewhere" error and the user saves again
- **THEN** a new draft is created and the other draft is left as it is
