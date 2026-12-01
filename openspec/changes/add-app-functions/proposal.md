Tracking: bd `nubecita-r2l6`.

## Why

Android 16 lets on-device agents (Gemini first) call functions an app declares, through Android AppFunctions. An app that declares none is invisible to "save this post" or "draft a reply to this" requests, and the agent falls back to driving the UI or to another client. `androidx.appfunctions` reached 1.0.0 stable on 2026-11-18, so the API is safe to build on.

A three-function spike (2026-11-29) ran end to end over `adb shell cmd app_function` on a physical Android 17 device. This change turns that spike into a shippable first version.

## What Changes

- Nubecita declares one AppFunction service with three functions:
  - `prepareBlueskyPost(text, replyToPostUri?, quotePostUri?)` opens the composer with the text filled in, optionally as a reply or a quote. Nothing is posted until the user sends it.
  - `bookmarkPost(postUri)` saves a post to the signed-in user's bookmarks and returns it.
  - `listBookmarkedPosts(cursor?)` returns one page of the user's bookmarks.
- A post is named by its `bsky.app` link or its AT URI, because an agent usually holds the link.
- The functions are disabled for agents while no account is signed in, and each one also checks the session itself.
- `MainActivity` gains an explicit `PREPARE_POST` intent action, the target of the `PendingIntent` that `prepareBlueskyPost` returns. Its extras are validated as untrusted input.
- An app-level description (`res/xml/app_metadata.xml`) tells agents what the app does and how posts are identified.

## Non-goals

- No function posts, deletes, follows, mutes or blocks on the user's behalf. Publishing always goes through the composer.
- No timeline, notification, search or direct-message reads. Search and notification repositories still live inside feature modules; exposing them needs those promoted to `:core:*` first, and the private-data question (DMs, notifications) answered on its own.
- No `unbookmarkPost` yet. It is safe and reversible, and is the obvious next function, but three is the set the spike proved.
- No application to Gemini's Connected Apps developer preview. Until Nubecita is admitted there, only callers holding the privileged `EXECUTE_APP_FUNCTIONS` permission, and `adb`, can reach the functions.
- No support below Android 16. The service is declared in the manifest but never bound there.

## Capabilities

### New Capabilities
- `app-functions`: the functions Nubecita exposes to on-device agents, what each may and may not do, how posts are identified, when the functions are available, and how the composer hand-off is protected.

### Modified Capabilities
- None. The composer, bookmarks and deep-link routing are used as they are.

## Impact

- **`:app`:** new `appfunctions/` package (service, logic, link parsing, intent helper, sign-in gate, return types), a manifest `<service>` plus two `<property>` entries, `res/xml/app_metadata.xml`, one new branch in `MainActivity.handleIntent`. New dependencies: `androidx.appfunctions:appfunctions` 1.0.0, its KSP compiler, and `:core:bookmarks` + `:core:posts` (previously reached only through feature modules).
- **No other module changes.** No schema, no strings, no UI.
- **Release:** the library ships its own shrinker rules; the minified build was checked on device (see tasks).
- **Exposure:** `MainActivity` is exported, so any app can send `PREPARE_POST`. See design §4.
