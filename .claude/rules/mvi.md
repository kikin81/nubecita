---
paths:
  - "feature/*/impl/src/{main,test,bench}/**/*.kt"
  - "core/post-interactions/src/**"
  - "core/post-interactions-ui/src/**"
  - "core/common/src/*/kotlin/**/mvi/**"
---

# MVI

Every screen's presenter extends `MviViewModel<S, E, F>` (`:core:common`, package `core.common.mvi`), with a per-screen `data class FooState : UiState`, `sealed interface FooEvent : UiEvent` and `sealed interface FooEffect : UiEffect`.

## State

- State is flat and UI-ready. Composables read `state.isLoading` / `state.items` directly. No `Async<T>` or `Result<T>` at the ViewModel-to-UI boundary. Lists are `ImmutableList`.
- **Independent flags** (both can be true at once, such as `isLoading` with `errorMessage`) are flat fields.
- **Mutually exclusive modes** (idle / initial loading / refreshing / appending / initial error) are one field holding a per-screen sealed type, such as `FeedLoadStatus`. Variants may carry a payload (`InitialError(val error: FeedError)`). Name it after the screen's lifecycle; it is not a generic `FetchState<T>`.

## Effects

- Errors go out as an effect (typically `ShowError`), collected once in the screen's outermost composable by a single `LaunchedEffect` and shown as a snackbar. A sticky error is an explicit state field.
- Navigation inside `MainShell` is also an effect: the ViewModel emits `NavigateTo(target)` and the screen calls `LocalMainShellNavState.current.add(target)`. ViewModels never inject the nav state holder. The outer `Navigator` (Splash / Login / Main) is injectable.

## Coroutines

- Inline `Flow.onEach { setState }.catch { … }.launchIn(viewModelScope)` for streams and `viewModelScope.launch { try { … } catch { … } }` for one-shot commands. Extract a helper only once three screens use the identical shape.

Out of scope for the base class without a separate proposal: `Async<T>` wrappers, `launchSafe` / `collectSafely`, any MVI framework, `SavedStateHandle` plumbing (inject it per screen), and event debounce or throttle (build a `MutableSharedFlow` in the feature ViewModel).

## Sanctioned exception: editors own a `TextFieldState`

Screens with text input may hold a Compose `TextFieldState` outside `UiState` and observe it with `snapshotFlow`, because the value / onValueChange round-trip makes the cursor jump once the reducer does real work.

- Only text and selection live outside `UiState`. Derived values (`graphemeCount`, `isOverLimit`) stay in state, updated by the `snapshotFlow` collector.
- Tests that change the field call `Snapshot.sendApplyNotifications()` and then `testScheduler.runCurrent()`; there is no recomposer in unit tests.
- Reference: `ComposerViewModel` and `internal/ComposerPostEditor.kt` in `:feature:composer:impl` (one editor per post of a thread, reached with `viewModel.textFieldState(postId)`).

## Sanctioned exception: post cards delegate to `PostInteractionHandler`

A ViewModel for a screen that shows post cards is declared `MviViewModel<…>(…), PostInteractionHandler by handler`, and the screen calls `viewModel.onLike(post)` and friends directly instead of `handleEvent`.

- `init` calls `handler.bind(surface, viewModelScope)`. `bind` is additive; screen-specific collectors stay in the ViewModel.
- The screen collects interaction effects through `rememberPostInteractions(handler, …)` (`:core:post-interactions-ui`). Don't forward `InteractionEffect` into the ViewModel's own effects, which carry only screen-specific ones.
- Take `tapMarkers` from what `rememberPostInteractions` returns. Feed mirrors them into its state only to keep its existing screenshot baselines.
- Override `onOverflowAction` for actions the screen handles itself (mute with optimistic removal), and pass the rest to `handler.onOverflowAction`.
- `onReply` / `onQuote` bypass the handler where the screen has its own composer entry point; wire them in `PostCallbacks`.
- The handler is unscoped in Hilt: each ViewModel gets its own.
- Tests assert on `vm.interactionEffects`, not `vm.effects`. `DefaultPostInteractionHandlerTest` covers the handler itself.
- Reference: `FeedViewModel`.
