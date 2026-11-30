## Context

Android AppFunctions are functions an app declares for on-device agents. The system indexes them at install, an agent with the `EXECUTE_APP_FUNCTIONS` permission picks one from its description, and the system binds the app's `AppFunctionService` to run it. The app's own process does the work, with the app's own session.

The Jetpack library generates the service from annotations with KSP: an abstract class annotated `@AppFunctionServiceEntryPoint` declares the functions, and the compiler emits the concrete service, the function inventory and an XML description into assets.

Constraints found during the spike, all confirmed on device:

- Every function must be declared in the one entry-point class. Before Android's next release only one service per app may handle the AppFunction action.
- A function's id is `<declaring class>#<function name>`. Renaming either changes the id.
- Only the summary, `@param` and `@return` of a function's KDoc reach the agent, and only inline property KDoc reaches it for return types.
- A `PendingIntent` in a return value must be explicit and immutable.

## Goals / Non-Goals

**Goals:** a small, safe first set of functions; nothing an agent can do that the user couldn't undo or wouldn't see; logic testable on the JVM; no module refactors.

**Non-Goals:** see the proposal. In particular, no function that publishes.

## Approaches

1. **Keep the spike's shape: everything in `:app`, logic split from the service.** (Chosen.) The service is an Android entry point like `MainActivity`, the compiler wants one entry-point class, and the three functions only need repositories that already live in `:core:*`. The cost is four small files in a module that is meant to stay thin.
2. **A `:feature:appfunctions:impl` module.** Cleaner on paper, but the service must build an explicit intent to `MainActivity` (which lives in `:app`), the KSP output and manifest entries would have to merge from a library, and multi-module aggregation for the AppFunctions compiler is untested here. Revisit when the function count outgrows one package.
3. **Functions that act directly (post without the composer).** Rejected: the quality guidelines limit AppFunctions to safe, non-destructive actions, and a public post can't be taken back.

## Decisions

### 1. Three functions, chosen by what is safe and already in `:core`

`prepareBlueskyPost` ends in the composer, where the user reviews and sends. `bookmarkPost` is private to the user and reversible. `listBookmarkedPosts` reads the user's own saved posts. Each maps to an existing repository call; none needed code moved between modules.

### 2. The service is a shell; behaviour lives in `NubecitaAppFunctions`

`BaseNubecitaAppFunctionService` holds the KDoc agents read and maps results to the library's types. `NubecitaAppFunctions` (a plain injected class) validates arguments, checks the session and calls the repositories, throwing a small `AppFunctionFailure` hierarchy. The service converts that to `AppFunctionInvalidArgumentException`, `AppFunctionElementNotFoundException` or `AppFunctionAppUnknownException`; anything unexpected is logged and reported without its detail. This keeps every decision unit-testable without Robolectric, which `:app` doesn't use.

### 3. Posts are named by `bsky.app` link or AT URI

`PostReference` turns either form into an AT URI. A web link names the author by handle, while the rest of the app knows a post by its canonical, DID-based URI, and `app.bsky.feed.getPosts` only resolves that form. So a handle-based reference is resolved before it goes anywhere:

- A DID-based URI goes through `PostRepository.getPost` when the post itself is needed (`bookmarkPost` needs its `cid`), and needs no request at all when only the URI is needed (`prepareBlueskyPost`).
- A handle-based one goes through `PostThreadRepository.getPostThread`, where the appview resolves the handle server-side. That is one request and no client-side handle resolution, the same route a `bsky.app` deep link already takes. The focus post's id is the canonical URI.

`prepareBlueskyPost` resolves its reply and quote targets this way before building the intent. The first version passed handle-based URIs straight to the composer, whose loaders accept them; the device pass showed why that is wrong. `ComposerRoute.replyToUri` flows into the outgoing-post store and the reply bookkeeping (`noteReplySent`, the comments sheet's pending replies), which match posts by DID-based id, so a handle-based target would post correctly and then silently miss its own optimistic update. A target that doesn't exist now fails the call as not-found, which is also the more useful answer for an agent.

The link grammar matches the composer's paste-a-link detection, anchored to the whole string. It is a third copy of that grammar (with `QuoteLinkDetector` and the deep-link matchers); folding them together is a follow-up, not part of this change.

### 4. The composer hand-off is an explicit, validated intent

`prepareBlueskyPost` returns a `PendingIntent` for `MainActivity` with action `net.kikin.nubecita.action.PREPARE_POST`. `MainActivity.handleIntent` (cold start and `onNewIntent`) reads it through `PreparePostIntents.routeFor`, publishes a `ComposerRoute` on the existing `DeepLinkRouter`, and strips the extras so a rotation can't replay it.

`MainActivity` is exported, so any app can send this action directly. The extras are therefore treated as untrusted: text is bounded (10,000 characters, the share target's guard) and must be non-blank, and a reply or quote target that isn't a post's canonical (DID-based) AT URI is dropped. What another app gains over the existing share target is the choice of which post the composer replies to or quotes; the user still sees that and still has to send.

### 5. Availability follows the session

`AppFunctionAvailabilityGate` (an `AppInitializer`) watches `SessionStateProvider` and enables or disables the three functions with `AppFunctionManager.setAppFunctionEnabled`. It is a courtesy to agents, not the security boundary: each function checks the session itself, reading it first when the service has started the process cold.

The functions are enabled by default in the manifest, so between install and first launch they are listed and answer with a signed-out error. Disabled-by-default would close that gap but would leave a signed-in user's functions off until the next process start after an update; the spike only proved the enabled-by-default path.

### 6. Function ids are pinned by a test

The gate has to spell the ids out, because lint rejects reading constants from the API-36-only generated class. `AppFunctionIdsTest` asserts the generated ids, and that the gate covers each of them, so a rename fails a unit test before it silently breaks agents or the gate.

## Risks / Trade-offs

- **Nobody can call these yet.** Without admission to the Connected Apps preview the only callers are `adb` and privileged system apps. The change is groundwork.
- **`:app` grows a little.** Accepted for now (Approach 1).
- **A real bookmark page was not returned on device.** The offline build's bookmark fake lists nothing, so a non-empty `listBookmarkedPosts` result is covered by unit tests and by `bookmarkPost` returning the same type, not by a device run.
- **Text over 300 characters is accepted.** The composer opens with it and blocks sending; the parameter description says so.

## What's left to the builder

Nothing structural. Follow-ups, each its own issue when wanted: `unbookmarkPost`; one shared post-link grammar; applying to the Connected Apps preview; functions that need search or notification repositories promoted to `:core:*`.
