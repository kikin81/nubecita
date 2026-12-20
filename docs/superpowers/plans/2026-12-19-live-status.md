# Live Status Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Show a static live mark on the avatar of anyone with a trusted Bluesky live status, and open a live card (sheet on phones, dialog on tablets) with "Watch now" when that avatar is tapped.

**Architecture:** The status rides on the author: a pure mapper in `:core:feed-mapping` turns the wire `StatusView` into `AuthorUi.liveStatus` only when the trust rule passes, and expiry is checked at display time. The mark is one cached-path draw modifier in `:designsystem`. The card is a new `:feature:livenow` route presented by a new reusable `adaptiveSheet()` Navigation 3 scene strategy in `:app`.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3 1.5.0), Navigation 3 scene strategies, Hilt, atproto-kotlin 10.10.0, `androidx.browser` Custom Tabs, JUnit Jupiter + MockK + Turbine, AGP screenshot tests.

**Spec:** `docs/superpowers/specs/2026-12-19-live-status-design.md` (read it first; this plan argues from it). Epic `nubecita-zwoc`; OpenSpec change `openspec/changes/add-live-status/`.

## Global Constraints

- **No motion.** Nothing in this epic animates the mark, and a live row does no per-frame work: the burst's outline is built once per size by a value-compared modifier node and reused.
- **No layout change.** A live avatar measures and sits exactly where a non-live one does.
- **Only `https://`** links on the allowed list are ever shown as live or launched: `twitch.tv`, `stream.place`, `bluecast.app`, `youtube.com`, `substack.com`, `beehiiv.com` (host equal to an entry or ending in `.` + entry).
- **Expiry is a display-time check.** Mappers never read the clock.
- **Burst geometry, in dp at every avatar size:** gap 1.5; mean radius = avatar radius + 4.6; lobes ±2.1; 8 lobes; a peak at 0° (3 o'clock). Peaks reach 6.7dp past the avatar edge.
- **Live colour:** `Error50` (#DC362E) in dark, `Error40` (#BA1A1A) in light, through a design-system token. Never `colorScheme.error`.
- **Strings:** every new string ships in `values`, `values-b+es+419` and `values-pt-rBR` in the same commit. LIVE = "LIVE" / "EN VIVO" / "AO VIVO".
- **minSdk 28.** `FLAG_ACTIVITY_REQUIRE_NON_BROWSER` only on API 30+.
- **Kotlin:** no `!!`; state lists are `ImmutableList`; `:data:models` types are `@Immutable`/`@Stable`; a defaulted Composable parameter goes after `modifier`.
- **Commits:** Conventional Commits, `Refs: <child-id>` footer, no `--no-verify`, no attribution or session footers. `Closes: <child-id>` goes in the PR body only.
- **Screenshot baselines are never committed from a Mac.** Add the previews, push, add the `update-baselines` label, then `gh stack sync` before the next push.
- **Flavored modules** use `lintProductionDebug` / `testProductionDebugUnitTest`. Flavored here: `:feature:profile:impl`, `:feature:feed:impl`, `:feature:search:impl`, `:core:moderation`, `:core:analytics`, `:core:auth`, `:core:profile`, `:app`. Unflavored: `:data:models`, `:core:feed-mapping`, `:designsystem`, `:core:common`, `:core:post-interactions-ui`, `:feature:moderation:*`, `:feature:postdetail:impl`, `:feature:bookmarks:impl`, the new `:feature:livenow:*`. Confirm with `git grep -l nubecita.android.flavors -- <module-directory>` before running.
- **Devices:** the bench build shares the production application id. Before any install or instrumented run, `adb emu avd name` must not print `Nubecita_Social` (it holds a real session). Use a `Nubecita_Bench_*` AVD or the plugged-in device.
- **Stack:** one branch and one PR per bd child, built with `gh stack`. Per branch, lint the touched modules before `gh stack submit`. Never merge a child from the GitHub UI. `gh stack merge` is Francisco's call.

## Review Focus

Inputs the spec implies but does not list a test for. Each has its test in the named task.

1. **A link built to fool a suffix check** — `https://twitch.tv@evil.example/x`, `https://evil.example/?u=twitch.tv`, `https://TWITCH.TV/x`, `https://twitch.tv./x`. A person expects the first two never to show as live and the third to work. (Task 1)
2. **A status that ended while the post sat in the feed cache.** The mark was drawn at first composition; the tap comes later. A person expects the profile to open, not a card for a dead stream. (Task 4)
3. **Two dismissals at once** — a swipe down while back is pressed, or back pressed during the sheet's exit animation. A person expects to land on the screen underneath, not one screen further back. (Task 7)
4. **A very long stream title at 200% font scale on a short phone.** A person expects to scroll and still reach "Watch now". (Task 10)
5. **A status the SDK half-understands** — unknown `status` value, an embed that is not an external link, `expiresAt` that is not a date. A person expects no mark and no crash. (Task 2)

---

## PR 1 — `feat/nubecita-zwoc.1-live-status-model-and-trust-rule`

PR title: `feat(feed-mapping): map an author's live status and the rule for trusting it` · `Closes: nubecita-zwoc.1`

```bash
gh stack init feat/nubecita-zwoc.1-live-status-model-and-trust-rule
bd update nubecita-zwoc.1 --claim
```

### Task 1: `LiveStatusUi` and the allowed-link policy

**Files:**
- Create: `data/models/src/main/kotlin/net/kikin/nubecita/data/models/LiveStatusUi.kt`
- Create: `data/models/src/main/kotlin/net/kikin/nubecita/data/models/LiveLinkPolicy.kt`
- Create: `data/models/src/main/kotlin/net/kikin/nubecita/data/models/LiveStatusUiFixtures.kt`
- Modify: `data/models/src/main/kotlin/net/kikin/nubecita/data/models/AuthorUi.kt` (add the field last, defaulted)
- Test: `data/models/src/test/kotlin/net/kikin/nubecita/data/models/LiveLinkPolicyTest.kt`, `LiveStatusUiTest.kt`

**Interfaces:**
- Produces:

```kotlin
@Immutable
public data class LiveStatusUi(
    val uri: String,
    val cid: String?,
    val expiresAt: kotlin.time.Instant,
    val link: String,
    val domain: String,
    val title: String,
    val thumbUrl: String?,
) {
    public fun isLiveAt(now: Instant): Boolean = now < expiresAt
}

public object LiveLinkPolicy {
    /** Bluesky's DEFAULT_ALLOWED_DOMAINS, social-app src/features/liveNow/utils.ts, read 2026-12-19. */
    public val allowedDomains: List<String>
    /** The link's display host (lowercase, no leading "www.") when it is https and allowed, else null. */
    public fun displayDomainOf(link: String): String?
}

// AuthorUi.kt
val liveStatus: LiveStatusUi? = null
public fun AuthorUi.isLiveAt(now: Instant): Boolean = liveStatus?.isLiveAt(now) == true

// LiveStatusUiFixtures.kt — far-future expiry so previews and screenshots are deterministic
public object LiveStatusUiFixtures {
    public val FAR_FUTURE: Instant   // 2099-01-01T00:00:00Z
    public fun live(
        expiresAt: Instant = FAR_FUTURE,
        link: String = "https://stream.place/marisol.dev",
        title: String = "Shape morphing in Compose, from scratch",
        thumbUrl: String? = null,
        cid: String? = "bafyreibenchlivestatus",
    ): LiveStatusUi
}
```

- [ ] **Step 1: Write the failing tests**

```kotlin
// LiveLinkPolicyTest
@ParameterizedTest
@CsvSource(
    "https://stream.place/marisol.dev, stream.place",
    "https://www.twitch.tv/x, twitch.tv",
    "https://m.youtube.com/watch?v=1, m.youtube.com",
    "https://TWITCH.TV/x, twitch.tv",
    "https://news.substack.com/p/a, news.substack.com",
)
fun `allowed https links give their display domain`(link: String, expected: String) =
    assertEquals(expected, LiveLinkPolicy.displayDomainOf(link))

@ParameterizedTest
@ValueSource(strings = [
    "http://twitch.tv/x",                  // not https
    "https://nottwitch.tv/x",              // look-alike
    "https://twitch.tv.evil.example/x",    // suffix on the wrong side
    "https://twitch.tv@evil.example/x",    // userinfo
    "https://evil.example/?u=twitch.tv",   // in the query
    "https://twitch.tv./x",                // trailing dot
    "https://example.com/live",            // off the list
    "intent://twitch.tv/#Intent;end",
    "twitch.tv/x", "", "not a url", "https://",
])
fun `everything else is refused`(link: String) = assertNull(LiveLinkPolicy.displayDomainOf(link))

@Test fun `the list is Bluesky's six`() = assertEquals(
    listOf("twitch.tv", "stream.place", "bluecast.app", "youtube.com", "substack.com", "beehiiv.com"),
    LiveLinkPolicy.allowedDomains,
)

// LiveStatusUiTest
@Test fun `live strictly before expiry`() {
    val s = LiveStatusUiFixtures.live(expiresAt = Instant.parse("2026-12-19T12:00:00Z"))
    assertTrue(s.isLiveAt(Instant.parse("2026-12-19T11:59:59Z")))
    assertFalse(s.isLiveAt(Instant.parse("2026-12-19T12:00:00Z")))
}
@Test fun `an author with no status is not live`() = assertFalse(authorFixture().isLiveAt(Instant.DISTANT_PAST))
```

(Use the module's existing `AuthorUi` test fixture; add the JUnit params artifact to this module's test deps only if it is not already there, otherwise write the cases as loops.)

- [ ] **Step 2: Run** `./gradlew :data:models:testDebugUnitTest --tests '*LiveLinkPolicyTest' --tests '*LiveStatusUiTest'` — expected: FAIL, unresolved references.
- [ ] **Step 3: Implement** the three files and the `AuthorUi` field. `displayDomainOf` parses with `java.net.URI` inside a `try`, requires `scheme == "https"` compared case-insensitively, takes `host` (never the raw authority), lowercases it, and matches `host == d || host.endsWith(".$d")`. A URI with no host (`https://`) returns null before any matching.
- [ ] **Step 4: Run** the same command — expected: PASS. Then `./gradlew :data:models:lintDebug`.
- [ ] **Step 5: Commit** `feat(models): add LiveStatusUi and the allowed live-link policy`.

### Task 2: The trust rule and the author mappers

**Files:**
- Create: `core/feed-mapping/src/main/kotlin/net/kikin/nubecita/core/feedmapping/LiveStatusMapping.kt`
- Modify: `core/feed-mapping/src/main/kotlin/net/kikin/nubecita/core/feedmapping/FeedMapping.kt` (`ProfileViewBasic.toAuthorUi()` ~line 204, `ProfileView.toAuthorUi()` ~line 228)
- Modify: `feature/profile/impl/src/main/kotlin/net/kikin/nubecita/feature/profile/impl/ProfileContract.kt` (`ProfileHeaderUi.liveStatus: LiveStatusUi? = null`)
- Modify: `feature/profile/impl/src/main/kotlin/net/kikin/nubecita/feature/profile/impl/data/AuthorProfileMapper.kt` (`toProfileHeaderUi`)
- Test: `core/feed-mapping/src/test/kotlin/net/kikin/nubecita/core/feedmapping/LiveStatusMappingTest.kt`; extend `AuthorUiMappingTest.kt`; extend the profile module's existing `AuthorProfileMapper` test

**Interfaces:**
- Consumes: `LiveStatusUi`, `LiveLinkPolicy.displayDomainOf` (Task 1).
- Produces: `fun StatusView?.toLiveStatusUi(viewer: ViewerState? = null): LiveStatusUi?` (public; the profile module calls it).

- [ ] **Step 1: Write the failing tests.** Decode wire JSON the way `AuthorUiMappingTest` does (`ignoreUnknownKeys = true`). Base status:

```kotlin
private fun status(
    status: String = "app.bsky.actor.status#live",
    expiresAt: String? = "2099-01-01T00:00:00Z",
    uri: String? = "at://did:plc:a/app.bsky.actor.status/self",
    link: String = "https://stream.place/a.test",
    title: String = "Title",
    extra: String = "",
    embed: String? = """{"${'$'}type":"app.bsky.embed.external#view","external":{"uri":"$link","title":"$title","description":"","thumb":"https://cdn.test/t.jpg"}}""",
): StatusView
```

One test per line, each asserting on `status(...).toLiveStatusUi()`:

| Test | Input | Expect |
|---|---|---|
| `maps a trusted status` | base | `uri`, `cid == null`, `expiresAt == Instant.parse("2099-01-01T00:00:00Z")`, `link`, `domain == "stream.place"`, `title == "Title"`, `thumbUrl == "https://cdn.test/t.jpg"` |
| `carries the cid` | `extra = ""","cid":"bafyx""""` | `cid == "bafyx"` |
| `blank title falls back to the link` | `title = "  "` | `title == link` |
| `an expired status still maps` | `expiresAt = "2020-01-01T00:00:00Z"` | non-null (the clock is not the mapper's job) |
| `not the live status type` | `status = "app.bsky.actor.status#away"` | null |
| `disabled` | `extra = ""","isDisabled":true"""` | null |
| `inactive` | `extra = ""","isActive":false"""` | null |
| `no record uri` | `uri = null` | null |
| `no expiry` / `unparseable expiry` | `expiresAt = null` / `"soon"` | null |
| `no embed` / `embed is not an external link` | `embed = null` / an `app.bsky.embed.images#view` | null |
| `http link` / `off-list link` | `link = "http://twitch.tv/x"` / `"https://example.com/live"` | null |
| `viewer blocks`, `is blocked by`, `has muted`, `blocks by list`, `muted by list` | base + the `ViewerState` with `blocking` set (it is the block record's URI, not a flag) / `blockedBy = true` / `muted = true` / `blockingByList` set / `mutedByList` set (both are list views; "set" means non-null) | null |
| `null receiver` | `(null as StatusView?).toLiveStatusUi()` | null |

In `AuthorUiMappingTest`: `basic(""","status":{…base…}""").toAuthorUi().liveStatus?.domain == "stream.place"`, the same for `full(...)`, and with `"viewer":{"muted":true}` → `liveStatus == null`. In the profile mapper test: a `ProfileViewDetailed` with the base status → `toProfileHeaderUi().liveStatus?.link` equals the link; with `viewer.blocking` set → null.

- [ ] **Step 2: Run** `./gradlew :core:feed-mapping:testDebugUnitTest --tests '*LiveStatusMappingTest' --tests '*AuthorUiMappingTest' :feature:profile:impl:testProductionDebugUnitTest --tests '*AuthorProfileMapper*'` — expected: FAIL.
- [ ] **Step 3: Implement** `toLiveStatusUi` (the checks in the spec's section 1 order; `expiresAt` parsed with `Instant.parseOrNull`; the embed matched with `as? ExternalView`) and call it from the three mappers, passing each view's own `viewer`.
- [ ] **Step 4: Run** the same command — expected: PASS. Then grep for other author mappers that build `AuthorUi` from a wire profile (`git grep -n "AuthorUi(" -- '*/src/main/*'`); every one outside previews, fixtures and bench either calls a mapper above or is listed in the PR body as deliberately unchanged (spec non-goals).
- [ ] **Step 5:** `./gradlew :core:feed-mapping:lintDebug :feature:profile:impl:lintProductionDebug`, then commit `feat(feed-mapping): map a trusted live status onto authors and the profile header`, then `gh stack submit`.

---

## PR 2 — `feat/nubecita-zwoc.2-live-mark-on-avatars`

PR title: `feat(designsystem): draw the live mark on avatars, post cards and the profile` · `Closes: nubecita-zwoc.2`

```bash
gh stack add feat/nubecita-zwoc.2-live-mark-on-avatars
```

### Task 3: The live colour and the burst

**Files:**
- Modify: `designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/Tokens.kt` and where the light/dark token sets are built
- Create: `designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/LiveBurst.kt`
- Modify: `designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/NubecitaAvatar.kt`
- Test: `designsystem/src/test/kotlin/net/kikin/nubecita/designsystem/component/LiveBurstTest.kt`; extend `ColorSchemeTest.kt`
- Screenshot: `designsystem/src/screenshotTest/kotlin/…/component/LiveAvatarScreenshotTest.kt`

**Interfaces:**
- Produces:

```kotlin
// Tokens: beside likeAccent / repostAccent
val liveAccent: Color      // dark Error50, light Error40
val onLiveAccent: Color    // white in both

// LiveBurst.kt
val LiveBurstGap = 1.5.dp
val LiveBurstMeanOutset = 4.6.dp
val LiveBurstLobeDepth = 2.1.dp
val LiveBurstPeakOutset = 6.7.dp
const val LIVE_BURST_LOBES = 8

/** Distance from the centre to the burst's edge at [theta] radians (0 = 3 o'clock). */
internal fun liveBurstRadius(avatarRadiusPx: Float, meanOutsetPx: Float, lobeDepthPx: Float, theta: Float): Float

/**
 * Draws the live burst behind a circular avatar, outside its bounds, without changing its size.
 * [gapColor] is the colour of the surface the avatar sits on. [seatColor], when specified,
 * first draws the same outline [seatOutset] larger (the profile's ring).
 */
fun Modifier.liveBurst(
    color: Color,
    gapColor: Color,
    seatColor: Color = Color.Unspecified,
    seatOutset: Dp = 3.dp,
): Modifier

// NubecitaAvatar: two new parameters, after the existing defaulted ones
live: Boolean = false,
liveGapColor: Color = Color.Unspecified,   // Unspecified → colorScheme.surface (every post list paints its cards on `surface`, the feed included)
```

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun `peaks and valleys sit where the spec puts them`() {
    val r = 20f; val mean = 4.6f; val lobe = 2.1f
    assertEquals(26.7f, liveBurstRadius(r, mean, lobe, 0f), 0.001f)                        // peak
    assertEquals(22.5f, liveBurstRadius(r, mean, lobe, (PI / 8).toFloat()), 0.001f)        // valley
    assertEquals(26.7f, liveBurstRadius(r, mean, lobe, (PI / 4).toFloat()), 0.001f)        // next peak
    assertEquals(26.7f, liveBurstRadius(r, mean, lobe, (PI / 2).toFloat()), 0.001f)        // 12 o'clock is a peak
}
@Test fun `the valley clears the gap`() = assertTrue(4.6f - 2.1f > 1.5f)

// ColorSchemeTest
@Test fun `white on the live colour passes AA for text in both themes`() {
    assertTrue(contrast(Color.White, darkTokens.liveAccent) >= 4.5)    // 4.56
    assertTrue(contrast(Color.White, lightTokens.liveAccent) >= 4.5)   // 6.46
}
@Test fun `the live colour is not the error role`() = assertNotEquals(darkColorScheme.error, darkTokens.liveAccent)
```

- [ ] **Step 2: Run** `./gradlew :designsystem:testDebugUnitTest --tests '*LiveBurstTest' --tests '*ColorSchemeTest'` — expected: FAIL.
- [ ] **Step 3: Implement.** `liveBurstRadius = avatarRadius + meanOutset + lobeDepth * cos(8 * theta)`. `liveBurst` is a `ModifierNodeElement` data class with a `DrawModifierNode` (not `drawWithCache`: its cache is dropped whenever the modifier is created with a new lambda, which is every recomposition of the avatar). The node builds one closed `Path` from the polar formula (256 samples) for the burst and, if `seatColor` is specified, one more with every radius `seatOutset` larger, and rebuilds them only for a new size, density or seat; it draws seat, burst, then a `gapColor` circle of radius avatar radius + `LiveBurstGap`, then the content. No clip on this modifier's node. `NubecitaAvatar` applies it before its own circle clip when `live`.
- [ ] **Step 4: Add previews** in `LiveAvatarScreenshotTest.kt` with `@PreviewWrapper(NubecitaComponentPreview::class)`, light and dark: a 40dp live avatar; a live avatar whose picture is solid `#B3261E` (the hard case); a live and a non-live avatar side by side in a `Row` with a 1dp guide line through both centres (pins "no layout change"); a 40dp live avatar on `surface` with `liveGapColor = surface`.
- [ ] **Step 5: Run** the unit tests (PASS), `./gradlew :designsystem:compileDebugScreenshotTestKotlin :designsystem:lintDebug`, render the previews once locally and look at them against `docs/superpowers/specs/2026-12-19-live-status-mark.png`. Do not commit the rendered images.
- [ ] **Step 6: Commit** `feat(designsystem): add the live colour token and the avatar burst`.

### Task 4: Post cards

**Files:**
- Modify: `designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/PostCallbacks.kt`
- Modify: `designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/PostCard.kt` (connector ~lines 163–183, avatar ~line 221)
- Modify: `designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/FocusPostCard.kt` (`FocusHeader`, ~lines 172–200)
- Create: `designsystem/src/main/kotlin/net/kikin/nubecita/designsystem/component/LiveAvatarTap.kt`
- Modify: `designsystem/src/main/res/values/strings.xml`, `values-b+es+419/strings.xml`, `values-pt-rBR/strings.xml`
- Test: `designsystem/src/test/kotlin/…/component/LiveAvatarTapTest.kt`; `designsystem/src/androidTest/…/component/PostCardLiveAvatarTest.kt`
- Screenshot: extend the existing `PostCard` and `FocusPostCard` screenshot files with live fixtures

**Interfaces:**
- Consumes: `AuthorUi.isLiveAt`, `LiveStatusUiFixtures.live` (Task 1); `NubecitaAvatar(live, liveGapColor)` (Task 3).
- Produces:

```kotlin
// PostCallbacks: new last field
val onLiveAvatarTap: ((AuthorUi) -> Unit)? = null

// LiveAvatarTap.kt
/** What an avatar tap does: the live card when the author is still live and a screen wired it, else the profile. */
internal fun avatarTapOpensLiveCard(author: AuthorUi, now: Instant, callbacks: PostCallbacks): Boolean

// PostCard and FocusPostCard: new parameter after the existing defaulted ones
avatarGapColor: Color = Color.Unspecified   // Unspecified → colorScheme.surface
```

Strings (designsystem):

| Name | en | es-419 | pt-BR |
|---|---|---|---|
| `postcard_live_avatar_description` | `%1$s, live` | `%1$s, en vivo` | `%1$s, ao vivo` |
| `postcard_live_avatar_click_label` | `View live stream details` | `Ver detalles de la transmisión en vivo` | `Ver detalhes da transmissão ao vivo` |

- [ ] **Step 1: Write the failing unit tests**

```kotlin
private val live = authorFixture(liveStatus = LiveStatusUiFixtures.live(expiresAt = Instant.parse("2026-12-19T12:00:00Z")))
private val before = Instant.parse("2026-12-19T11:00:00Z"); private val after = Instant.parse("2026-12-19T13:00:00Z")
private val wired = PostCallbacks(onLiveAvatarTap = {})

@Test fun `live and wired opens the card`() = assertTrue(avatarTapOpensLiveCard(live, before, wired))
@Test fun `ended while cached opens the profile`() = assertFalse(avatarTapOpensLiveCard(live, after, wired))
@Test fun `a screen that did not wire it opens the profile`() = assertFalse(avatarTapOpensLiveCard(live, before, PostCallbacks()))
@Test fun `not live opens the profile`() = assertFalse(avatarTapOpensLiveCard(authorFixture(), before, wired))
```

- [ ] **Step 2: Write the failing Compose test** (`createComposeRule`, a `PostCard` with the live fixture author, far-future expiry, both callbacks recording):
  - the avatar node has content description `"<displayName>, live"` and click label `"View live stream details"`; tapping it calls `onLiveAvatarTap` once and `onAuthorTap` zero times;
  - tapping the display name calls `onAuthorTap` once and `onLiveAvatarTap` zero times;
  - a touch 3dp outside the avatar's left edge still calls `onLiveAvatarTap` (Compose extends a 40dp clickable's hit area to 48dp when nothing else is under the finger; this pins it), and a touch on the first pixel of the name column calls `onAuthorTap`;
  - the avatar's bounds and the name column's left edge are identical for a live and a non-live author;
  - for `FocusPostCard`: non-live → one clickable node for the header row, avatar has no content description (unchanged); live → the avatar is its own clickable node with the description above, and the name still calls `onAuthorTap`.
- [ ] **Step 3: Run** `./gradlew :designsystem:testDebugUnitTest --tests '*LiveAvatarTapTest'` — FAIL. (The Compose test runs on a device in step 6.)
- [ ] **Step 4: Implement.**
  - `PostCard`: `val isLive = remember(post.author.liveStatus) { post.author.isLiveAt(Clock.System.now()) }`. Pass `live = isLive` and the gap colour to `NubecitaAvatar`. The avatar's `clickable` gets `onClickLabel` and calls `onLiveAvatarTap` when `avatarTapOpensLiveCard(post.author, Clock.System.now(), callbacks)`, else `onAuthorTap`. Content description is the live string when `isLive`, else the display name as today.
  - Connector: on a live row use `avatarTop = 4.dp`, `avatarBottom = 64.dp` (peaks at y = 7.3 and 60.7, so 3.3dp clear each side); otherwise the existing `8.dp` / `60.dp`. `FocusPostCard`'s stub above a live avatar is `4.dp` (not its usual `6.dp`).
  - Focus ring on a live avatar: `LiveAvatarFocusRingOutset = LiveBurstPeakOutset + 3.dp` (public; the profile's avatar uses it too). One dp of clear space past the lobe tips and 2.3dp short of the author's name; the usual 2dp of clear space would leave 1.3dp.
  - `FocusPostCard.FocusHeader`: when live, move the `clickable` off the outer row onto (a) the avatar, with the live description and click label and the same tap rule, and (b) the name column, which keeps `onAuthorTap` and the existing focus ring. When not live, leave the code path exactly as it is.
- [ ] **Step 5: Add screenshot previews:** a live `PostCard`; a live `PostCard` with `connectAbove = true, connectBelow = true` between two non-live rows; a live `FocusPostCard`. Light and dark.
- [ ] **Step 6: Run** the unit tests (PASS), `./gradlew :designsystem:lintDebug :designsystem:compileDebugScreenshotTestKotlin`, and `./gradlew :designsystem:connectedDebugAndroidTest --tests '*PostCardLiveAvatarTest'` on a bench AVD (PASS).
- [ ] **Step 7: Commit** `feat(designsystem): show the live mark on post cards and route a live avatar tap`.

### Task 5: The profile hero

**Files:**
- Modify: `feature/profile/impl/src/main/kotlin/net/kikin/nubecita/feature/profile/impl/ui/ProfileHero.kt` (avatar block ~lines 167–191; the skeleton copy ~426–442 is not live and stays)
- Modify: `feature/profile/impl/src/main/res/values*/strings.xml` (three files)
- Screenshot: extend the profile hero screenshot file

**Interfaces:**
- Consumes: `ProfileHeaderUi.liveStatus` (Task 2); `Modifier.liveBurst(..., seatColor, seatOutset)`, `liveAccent`, `onLiveAccent` (Task 3); the two `postcard_live_avatar_*` strings (Task 4).
- Produces: `ProfileHero(..., onLiveAvatarClick: (() -> Unit)? = null)` — new defaulted parameter, passed down to `ProfileHeroLoaded`. PR 4 wires it.

String: `live_badge` = `LIVE` / `EN VIVO` / `AO VIVO`, in `:designsystem` with the `LiveBadge` composable (as built; the profile and the card share it).

- [ ] **Step 1: Implement the live branch** of the avatar. Not live: unchanged (104dp `surface` disc, clipped, 96dp image). Live (`remember(header.liveStatus) { … isLiveAt(Clock.System.now()) }`): no clipped disc; the 96dp circular image carries `Modifier.liveBurst(color = liveAccent, gapColor = surface, seatColor = surface, seatOutset = 3.dp)`; the avatar's layout box stays 104dp so nothing below it moves. Over the avatar's bottom edge, centred: the pill — 20dp tall, `liveAccent` fill, `onLiveAccent` text, 11sp bold, letter spacing 0.8sp, 9dp horizontal padding, fully rounded, 2.5dp `surface` outline. The pill is drawn in an overlay box and does not change the avatar's measured size. When `onLiveAvatarClick != null` and live, the avatar is `clickable` with role `Button`, the live description and click label; the pill has no semantics of its own.
- [ ] **Step 2: Add screenshot previews:** the hero with a live header in English, es-419 and pt-BR (set the locale the way the module's existing localized previews do; if none exist, wrap in `CompositionLocalProvider(LocalConfiguration …)`/`LocalContext` with the locale applied) with the placeholder banner, light and dark for the English one, one at 1.5x font size, and one with the avatar holding keyboard focus. Plus one non-live hero to show it is unchanged. The red and pale banner cases are a `:designsystem` fixture (the burst and its seat over two colour blocks): this module's previews cannot load a banner image.
- [ ] **Step 3: Run** `./gradlew :feature:profile:impl:compileProductionDebugScreenshotTestKotlin :feature:profile:impl:lintProductionDebug :feature:profile:impl:testProductionDebugUnitTest`. Render locally and compare with `docs/superpowers/specs/2026-12-19-live-status-profile.png` (option H3). Do not commit the images.
- [ ] **Step 4: Commit** `feat(profile): show the live mark and LIVE pill on the profile avatar`, `gh stack submit`, add `update-baselines` to this PR, wait for the bot commit, `gh stack sync`.

**If Francisco picks a hero option other than H3,** only step 1's seat changes: H1 keeps the clipped disc and draws the burst outside it; H2 grows the disc to cover the burst; H4 drops the seat (`seatColor` unspecified).

---

## PR 3 — `feat/nubecita-zwoc.3-adaptive-sheet-scene-strategy`

PR title: `feat(shell): add the adaptiveSheet() sheet-or-dialog scene strategy` · `Closes: nubecita-zwoc.3`

```bash
gh stack add feat/nubecita-zwoc.3-adaptive-sheet-scene-strategy
```

### Task 6: Metadata and the strategy's decision

**Files:**
- Create: `core/common/src/main/kotlin/net/kikin/nubecita/core/common/navigation/AdaptiveSheetMetadata.kt`
- Create: `app/src/main/java/net/kikin/nubecita/shell/adaptive/AdaptiveSheetSceneStrategy.kt`
- Test: `app/src/test/java/net/kikin/nubecita/shell/adaptive/AdaptiveSheetSceneStrategyTest.kt` (mirror `AdaptiveDialogSceneStrategyTest.kt`)

**Interfaces:**
- Produces:

```kotlin
// :core:common:navigation
fun adaptiveSheet(): Map<String, Any> = metadata { put(AdaptiveSheetKey, true) }
object AdaptiveSheetKey : NavMetadataKey<Boolean>

// :app
internal class AdaptiveSheetSceneStrategy<T : Any>(private val windowSizeClass: () -> WindowSizeClass) : SceneStrategy<T>
internal class AdaptiveSheetScene<T : Any>(
    override val key: Any,
    private val entry: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
    override val overlaidEntries: List<NavEntry<T>>,
    internal val asDialog: () -> Boolean,   // read when the scene draws, see below
    private val onBack: () -> Unit,
) : OverlayScene<T> { internal fun dismiss() }
@Composable internal fun <T : Any> rememberAdaptiveSheetSceneStrategy(): SceneStrategy<T>
internal val AdaptiveSheetDialogMaxWidth = 560.dp
internal fun WindowSizeClass.presentsAdaptiveOverlayAsDialog(): Boolean   // the one 840dp gate, used by the dialog strategy too
```

`asDialog` and the size class are functions because `NavDisplay` keeps the first scene object it receives for a key and ignores later ones with the same key: a value fixed at construction would never change on an unfold. Equality is the key plus the covered entries, not the width. A tagged entry with nothing under it is declined.

- [ ] **Step 1: Write the failing tests**
  - top entry not tagged → `calculateScene` returns null;
  - tagged top entry at Compact and at Medium → an `AdaptiveSheetScene` whose `asDialog()` is false;
  - at Expanded → `asDialog()` is true; one scene object follows the size class when it changes;
  - `dismiss()` three times calls `onBack` once; `dismiss()` after `onRemove()` calls it never;
  - the width at which `asDialog` flips is the width at which `AdaptiveDialogSceneStrategy` stops declining (drive both with the same size classes either side of `WIDTH_DP_EXPANDED_LOWER_BOUND`);
  - `key == entries.last().contentKey` at both widths (so a resize keeps one scene);
  - `overlaidEntries == entries.dropLast(1)` and `previousEntries == entries.dropLast(1)`;
  - a tagged entry that is **not** the top entry → null;
  - two scenes for the same stack are `equals` at any width (value equality, as the dialog scene has).
- [ ] **Step 2: Run** `./gradlew :app:testProductionDebugUnitTest --tests '*AdaptiveSheetSceneStrategyTest'` (check the task path with `--dry-run` first) — FAIL.
- [ ] **Step 3: Implement** the metadata, the strategy's `calculateScene`, and the scene class with an empty `content` for now. One entry per scene; no coalescing of consecutive sheet entries.
- [ ] **Step 4: Run** — PASS. Commit `feat(shell): add adaptiveSheet() metadata and its scene decision`.

### Task 7: Presentation, dismissal, wiring

**Files:**
- Modify: `app/src/main/java/net/kikin/nubecita/shell/adaptive/AdaptiveSheetSceneStrategy.kt` (the scene's `content`)
- Modify: `app/src/main/java/net/kikin/nubecita/shell/MainShell.kt` (~line 372 and the `sceneStrategies` list ~line 616)
- Test: `app/src/androidTest/java/net/kikin/nubecita/shell/adaptive/AdaptiveSheetSceneDismissTest.kt`, `AdaptiveSheetSceneResizeTest.kt`

**Interfaces:**
- Consumes: Task 6.
- Produces: any `@MainShell` entry registered with `metadata = adaptiveSheet()` is presented as a sheet or dialog. Its content is placed in a `Column` that wraps its height; the content must not draw its own sheet, scrim or dialog. `LocalNavHostWidth` consumers inside see the card's own width as today.

Behaviour to build:
- **Sheet** (`asDialog == false`): `NubecitaModalBottomSheet` with `skipPartiallyExpanded = true` (no half-open state), default drag handle, content = `entry.Content()`.
- **Dialog** (`asDialog == true`): follow `AdaptiveDialogScene`'s body (the `Dialog` window, scrim, inset and lookahead handling) with two differences: the card wraps its content's height and scrolls when taller than the window, and is at most `AdaptiveSheetDialogMaxWidth` wide. A scrim tap and Esc dismiss.
- **Same container colour** for the sheet and the card (the sheet default, per `docs/design-system/surface-roles.md` windowed surfaces).
- **Exactly-once dismissal:** every dismissal path ends in the scene's `dismiss()`, guarded by a flag on the scene object (the object `NavDisplay` composes is the one it later removes); it calls `onBack()` the first time and nothing after. The sheet's `onDismissRequest` (which Material calls after its hide animation for back, predictive back, scrim tap and swipe) and the dialog's `onDismissRequest` both go through it. The two real double reports: a Compose `Dialog` reports every Back until it is recomposed away, and a hidden sheet reports a scrim tap again until it has left composition. The scene never calls `onBack` on its own account.
- **Removed by someone else:** `onRemove()` (which `NavDisplay` calls after the pop, before the scene leaves composition) sets the flag first, then slides the sheet out with `sheetState.hide()`. A scrim tap or a drag during that slide-out cancels it (a sheet runs one animation at a time); `onRemove` must catch that `CancellationException` and return unless its own coroutine was cancelled, or `NavDisplay` never removes the scene and an invisible window stays over the app.
- **Scrolling:** the sheet and the card each wrap the entry in a `verticalScroll` column, so the entry's content has no vertical scroll of its own.
- **Wiring:** `sceneStrategies = listOf(dialogStrategy, sheetStrategy, ActiveTabScopedSceneStrategy(…))` — both overlay strategies before the list-detail one.

- [ ] **Step 1: Write the failing instrumented tests.** A test `NavDisplay` over a two-entry back stack `[Home, Sheet]`, `Sheet` tagged `adaptiveSheet()`, its content a `Text("card")` plus a `rememberSaveable` counter button; `onBack` removes the last entry and increments `backCalls`. For **both** widths (force the size class through the strategy's constructor):
  - system back → `backStack == [Home]`, `backCalls == 1`, no node with text "card";
  - scrim tap → same;
  - (sheet) swipe the sheet down past its threshold → same;
  - (dialog) Esc key → same;
  - back pressed twice in the same frame, and back pressed while a swipe-down is in flight → `backCalls == 1`, `backStack == [Home]` (Review Focus 3);
  - the test removes `Sheet` from the back stack itself (what "Open profile" does) → no "card" node, `backCalls == 0`, and a later system back pops `Home`'s predecessor normally, not twice;
  - `Home`'s content stays composed while the sheet is open (a `DisposableEffect` flag on it never flips);
  - push the same route again after a dismissal → it opens, and one back closes it (the latch does not leak across occurrences).
  `AdaptiveSheetSceneResizeTest`: open at Compact, tap the counter to 3, rebuild the strategy at Expanded → "card" is shown in a dialog and the counter still reads 3; back to Compact → still 3; one back → closed once.
- [ ] **Step 2: Run** them on a bench AVD (`adb emu avd name` first): the `:app` connected-test task for the debug variant, filtered to the two classes; take the exact task path from `./gradlew :app:tasks --all | grep -i connected.*AndroidTest`. Expected: FAIL (empty content).
- [ ] **Step 3: Implement** the content and the shell wiring.
- [ ] **Step 4: Run** — PASS. Also run `AdaptiveDialogSceneMoveTest`, `AdaptiveDialogSceneInsetsTest` and `./gradlew :app:testProductionDebugUnitTest --tests '*shell*'` — still PASS.
- [ ] **Step 5:** `./gradlew :app:lintProductionDebug :core:common:lintDebug` (lint in its own invocation), install the bench build on a foldable bench AVD and run the `tab_state_retention` and `pane_boundary_state_retention` journeys. Record the result in the PR body.
- [ ] **Step 6: Commit** `feat(shell): present adaptiveSheet() routes as a sheet or a dialog`, `gh stack submit`.

---

## PR 4 — `feat/nubecita-zwoc.4-live-card`

PR title: `feat(livenow): add the live card and open it from a live avatar` · `Closes: nubecita-zwoc.4`

```bash
gh stack add feat/nubecita-zwoc.4-live-card
```

### Task 8: Reporting a live status

**Files:**
- Modify: `feature/moderation/api/src/main/kotlin/net/kikin/nubecita/feature/moderation/api/ReportSubject.kt`, `Report.kt`
- Modify: `feature/moderation/impl/src/main/kotlin/net/kikin/nubecita/feature/moderation/impl/ReportDialogViewModel.kt` (~lines 187, 230, 314), `ReportDialogScreen.kt` (~lines 260, 314), `ReportDialogPreviews.kt`
- Modify: `feature/moderation/impl/src/main/res/values*/strings.xml` (three files)
- Test: extend the module's `ReportDialogViewModelTest`

**Interfaces:**
- Produces:

```kotlin
@Serializable data class LiveStatus(val uri: String, val cid: String) : ReportSubject
fun Report.Companion.forLiveStatus(uri: String, cid: String): Report   // member of the companion, like forPost
```

String: `report_dialog_subject_fallback_live_status` = `Live status` / `Estado en vivo` / `Status ao vivo`.

- [ ] **Step 1: Write the failing tests:** submitting with `ReportSubject.LiveStatus("at://did:plc:a/app.bsky.actor.status/self", "bafyx")` calls `moderationRepository.reportPost(uri, cid, reasonToken, details)` with those values (the repository call builds a strong ref and is not post-specific; if reading it shows otherwise, add `reportRecord(uri, cid, …)` beside it and call that); it is valid only when both are non-blank; it offers the same reason list as a post; it never calls the subject preview resolver.
- [ ] **Step 2: Run** `./gradlew :feature:moderation:impl:testDebugUnitTest --tests '*ReportDialogViewModelTest'` — FAIL (and the `when`s no longer compile, which is the point).
- [ ] **Step 3: Implement** every `when (subject)` branch; the subject line shows the fallback string.
- [ ] **Step 4: Run** — PASS. `git grep -n "ReportSubject\." -- '*.kt'` to confirm no other `when` (bench source sets included); `./gradlew :feature:moderation:impl:lintDebug :app:compileBenchDebugKotlin`.
- [ ] **Step 5: Commit** `feat(moderation): report a live status`.

### Task 9: The `:feature:livenow` module, its route, launcher and ViewModel

**Files:**
- Create: `feature/livenow/api/{build.gradle.kts,consumer-rules.pro}`, `feature/livenow/api/src/main/kotlin/net/kikin/nubecita/feature/livenow/api/LiveNow.kt` (copy `feature/paywall/api`'s build file; add `:data:models` and `:core:common`)
- Create: `feature/livenow/impl/{build.gradle.kts,consumer-rules.pro}` (copy `feature/paywall/impl`'s; deps: `:feature:livenow:api`, `:feature:moderation:api`, `:feature:profile:api`, `:core:analytics`, `:data:models`, `androidx.browser`, the usual test deps)
- Create in `feature/livenow/impl/src/main/kotlin/net/kikin/nubecita/feature/livenow/impl/`: `LiveNowContract.kt`, `LiveNowViewModel.kt`, `StreamLauncher.kt`
- Modify: `settings.gradle.kts`, `app/build.gradle.kts` (both modules, alphabetical)
- Modify: `core/analytics/src/main/kotlin/net/kikin/nubecita/core/analytics/AnalyticsEvent.kt`, `docs/analytics.md`
- Test: `feature/livenow/impl/src/test/kotlin/…/StreamLauncherTest.kt`, `LiveNowViewModelTest.kt`; `feature/livenow/api/src/test/kotlin/…/LiveNowTest.kt`; extend `core/analytics`'s `AnalyticsModelTest`

**Interfaces:**
- Produces:

```kotlin
// :feature:livenow:api
@Serializable
data class LiveNow(
    val did: String, val handle: String, val displayName: String, val avatarUrl: String?,
    val verifiedBadge: VerifiedBadge,
    val statusUri: String, val statusCid: String?,
    val link: String, val domain: String, val title: String, val thumbUrl: String?,
    val openedFromProfile: Boolean = false,
) : NavKey, GuestAccessible {
    companion object { fun from(author: AuthorUi, status: LiveStatusUi, openedFromProfile: Boolean = false): LiveNow }
}

// :core:analytics
enum class LiveCardActionType(val wire: String) { Open("open"), Watch("watch"), Profile("profile"), Report("report") }
data class LiveCardAction(val action: LiveCardActionType) : AnalyticsEvent   // name "live_card_action", params: action_type

// :feature:livenow:impl
internal interface StreamOpener {
    /** A non-browser app that has verified the link's domain. False when there is none. */
    fun openInApp(link: String): Boolean
    fun openInCustomTab(link: String): Boolean
}
internal enum class WatchResult { OpenedApp, OpenedBrowser, Refused, Failed }
internal fun launchStream(link: String, sdkInt: Int, opener: StreamOpener): WatchResult
internal class ContextStreamOpener(context: Context) : StreamOpener

internal data class LiveNowState(
    val displayName: String, val handle: String, val avatarUrl: String?, val verifiedBadge: VerifiedBadge,
    val title: String, val domain: String, val link: String, val thumbUrl: String?, val canReport: Boolean,
) : UiState
internal sealed interface LiveNowEvent : UiEvent {
    data class WatchFinished(val result: WatchResult) : LiveNowEvent
    data object OpenProfileTapped : LiveNowEvent
    data object ReportTapped : LiveNowEvent
}
internal sealed interface LiveNowEffect : UiEffect {
    data object ShowCouldNotOpen : LiveNowEffect
    /** Pop the card, then push [target] if there is one. */
    data class CloseThen(val target: NavKey?) : LiveNowEffect
}
```

- [ ] **Step 1: Write the failing tests**

```kotlin
// StreamLauncherTest — opener is a recording fake
@Test fun `http is refused without touching the opener`()        // Refused, no calls
@Test fun `an off-list https link is refused`()                 // "https://example.com/live" → Refused, no calls
@Test fun `api 30 opens the app when one takes the link`()      // openInApp=true → OpenedApp; custom tab not called
@Test fun `api 30 falls back to a custom tab`()                 // openInApp=false, tab=true → OpenedBrowser
@Test fun `api 29 never asks for an app`()                      // sdkInt=29 → openInApp not called → OpenedBrowser
@Test fun `nothing can open it`()                               // both false → Failed
```

`LiveNowViewModelTest` (`MainDispatcherExtension`, `runTest(ext.dispatcher)`, Turbine on `effects`, MockK `AnalyticsClient`):
  - init logs `LiveCardAction(Open)` exactly once and state mirrors the route; `canReport == (statusCid != null)`;
  - `WatchFinished(OpenedApp)` and `(OpenedBrowser)` each log `Watch` and emit nothing;
  - `WatchFinished(Failed)` and `(Refused)` emit `ShowCouldNotOpen` and log nothing;
  - `OpenProfileTapped` → `CloseThen(Profile(handle = route.did))` (by DID; as built) and logs `Profile`; only the first close action of a card is acted on; with `openedFromProfile = true` → `CloseThen(null)`;
  - `ReportTapped` → `CloseThen(Report.forLiveStatus(statusUri, statusCid))` and logs `Report`; with `statusCid == null` → no effect.

`LiveNowTest`: `LiveNow.from(author, status)` copies every field; it round-trips through `Json`; `guestAccessible == true`. `AnalyticsModelTest`: `LiveCardAction(Watch)` has name `live_card_action` and params `{action_type=watch}`.

- [ ] **Step 2: Run** `./gradlew :feature:livenow:impl:testDebugUnitTest :feature:livenow:api:testDebugUnitTest :core:analytics:testProductionDebugUnitTest --tests '*AnalyticsModelTest'` — FAIL.
- [ ] **Step 3: Implement.** `launchStream`: `LiveLinkPolicy.displayDomainOf(link) ?: return Refused`; `sdkInt >= 30 && opener.openInApp(link)` → `OpenedApp`; `opener.openInCustomTab(link)` → `OpenedBrowser`; else `Failed`. `ContextStreamOpener.openInApp`: `Intent(ACTION_VIEW, uri)` + `CATEGORY_BROWSABLE` + `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_REQUIRE_NON_BROWSER`, `ActivityNotFoundException` → false. `openInCustomTab`: `CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(...)`, same catch. The ViewModel takes its route by assisted injection, the way `ReportDialogViewModel` takes `Report`. Add the `live_card_action` row to `docs/analytics.md` (no new GA4 dimension: `action_type` is registered) and the `livenow/{api,impl}` line to the module map in `CLAUDE.md`.
- [ ] **Step 4: Run** — PASS. Commit `feat(livenow): add the LiveNow route, stream launcher and view model`.

### Task 10: The card

**Files:**
- Create in `feature/livenow/impl/src/main/kotlin/…/impl/`: `LiveNowScreen.kt` (stateful), `LiveNowContent.kt` (stateless), `di/LiveNowNavigationModule.kt`
- Create: `feature/livenow/impl/src/main/res/values*/strings.xml` (three files)
- Screenshot: `feature/livenow/impl/src/screenshotTest/kotlin/…/LiveNowContentScreenshotTest.kt`

**Interfaces:**
- Consumes: Task 9's contract; `adaptiveSheet()` (Task 6); `liveAccent` / `onLiveAccent` (Task 3). The LIVE pill on the thumbnail uses the same measurements as the profile's (Task 5) but is its own small composable in this module.
- Produces: `@Provides @IntoSet @MainShell` installer registering `entry<LiveNow>(metadata = adaptiveSheet()) { route -> LiveNowScreen(route) }`.

Strings:

| Name | en | es-419 | pt-BR |
|---|---|---|---|
| `livenow_watch` | `Watch now` | `Ver ahora` | `Assistir agora` |
| `livenow_watch_description` | `Watch now on %1$s, opens another app` | `Ver ahora en %1$s, abre otra app` | `Assistir agora em %1$s, abre outro app` |
| `livenow_open_profile` | `Open profile` | `Abrir perfil` | `Abrir perfil` |
| `livenow_report` | `Report` | `Denunciar` | `Denunciar` |
| `livenow_could_not_open` | `Couldn't open the stream` | `No se pudo abrir la transmisión` | `Não foi possível abrir a transmissão` |
| `livenow_thumbnail_description` | `Stream preview` | `Vista previa de la transmisión` | `Prévia da transmissão` |

- [ ] **Step 1: Build `LiveNowContent`** to the spec's sketch (section 4), top to bottom in one column with 24dp horizontal padding that wraps its height and has no vertical scroll of its own (the scene scrolls it): 16:9 thumbnail with 16dp corners (`surfaceContainerHighest` block when `thumbUrl` is null or fails to load) and the LIVE pill at its top-left; title (`titleLarge`, at most 3 lines); site row (`bodyMedium`, `onSurfaceVariant`); full-width filled "Watch now" button with a trailing open-in-new icon and `contentDescription = livenow_watch_description`; a divider; author row (40dp non-live `NubecitaAvatar`, name + verification badge, `@handle`, a tonal "Open profile" button); a right-aligned "Report" text button, absent when `!canReport`. A `SnackbarHost` sits inside the content, above the bottom inset. No `Scaffold`, no sheet, no dialog: the scene provides the surface.
- [ ] **Step 2: Build `LiveNowScreen`:** `hiltViewModel` with the assisted route; `val opener = remember(context) { ContextStreamOpener(context) }`; Watch → `viewModel.handleEvent(WatchFinished(launchStream(state.link, Build.VERSION.SDK_INT, opener)))`; one `LaunchedEffect` collects effects: a failed launch sets `watchFailed`, which shows a note under the button (as built; no snackbar); `CloseThen(target)` → `navState.removeLast()` then `target?.let(navState::add)` (a guest's `Report` push is turned into a sign-in request by the shell's push guard; nothing extra here).
- [ ] **Step 3: Add screenshot previews** with `NubecitaCanvasPreviewTheme`, the content placed on the sheet container colour: phone width (light, dark); 560dp width; no thumbnail; no report link; and Review Focus 4 — a 180-character title at `fontScale = 2f` in a 360×520dp box, which must show a scrollable column with nothing clipped at the top.
- [ ] **Step 4: Run** `./gradlew :feature:livenow:impl:compileDebugScreenshotTestKotlin :feature:livenow:impl:lintDebug :feature:livenow:impl:testDebugUnitTest :app:assembleBenchDebug`. Commit `feat(livenow): add the live card`.

### Task 11: Open the card from a live avatar

**Files:**
- Modify: `core/post-interactions-ui/build.gradle.kts` (add `:feature:livenow:api`), `…/ui/PostInteractions.kt` (the `PostCallbacks(…)` block ~line 176)
- Modify: `feature/profile/impl/build.gradle.kts` (add `:feature:livenow:api`), `ProfileContract.kt`, `ProfileViewModel.kt`, the profile screen that calls `ProfileHero` and collects `ProfileEffect`
- Test: extend `ProfileViewModelTest`; add `core/post-interactions-ui/src/test/…/LiveAvatarRouteTest.kt` if the module has unit tests, else cover it in the journey

**Interfaces:**
- Consumes: `PostCallbacks.onLiveAvatarTap` (Task 4), `ProfileHero(onLiveAvatarClick)` (Task 5), `LiveNow.from` (Task 9).
- Produces: `ProfileEvent.OnLiveAvatarTapped` (data object); `ProfileEffect.NavigateToLiveNow(val route: LiveNow)`.

- [ ] **Step 1: Write the failing test** in `ProfileViewModelTest`: a loaded header with `liveStatus = LiveStatusUiFixtures.live()` + `OnLiveAvatarTapped` → `NavigateToLiveNow(route)` with `route.openedFromProfile == true`, `route.link == status.link`, `route.did == header.did`; a header without a status → no effect.
- [ ] **Step 2: Run** `./gradlew :feature:profile:impl:testProductionDebugUnitTest --tests '*ProfileViewModelTest'` — FAIL.
- [ ] **Step 3: Implement.** In `rememberPostInteractions`: `onLiveAvatarTap = { author -> author.liveStatus?.let { onNavigate(LiveNow.from(author, it)) } }` — straight to navigation, no handler effect. In the profile: the event, the effect, the screen passing `onLiveAvatarClick = { viewModel.handleEvent(OnLiveAvatarTapped) }` and collecting the effect into `navState.add(route)`.
- [ ] **Step 4: Check coverage.** `git grep -n "PostCallbacks(" -- '*/src/main/*'`: every construction outside `rememberPostInteractions` either `.copy()`s the helper's callbacks (keeps the live tap) or belongs to a surface the spec excludes; list them in the PR body. Expected live surfaces: feed, profile tabs, search posts and hashtag, bookmarks, post detail.
- [ ] **Step 5: Run** the profile tests (PASS), then `./gradlew :core:post-interactions-ui:lintDebug :feature:profile:impl:lintProductionDebug :app:checkSortDependencies`, and CI's androidTest Hilt compile step for `:app` (new `@AssistedInject` + binding).
- [ ] **Step 6: Commit** `feat(livenow): open the live card from post avatars and the profile`, `gh stack submit`, label `update-baselines`, wait, `gh stack sync`.

---

## PR 5 — `chore/nubecita-zwoc.5-bench-live-accounts-journey-docs`

PR title: `chore(bench): add live accounts, the live_status journey and docs` · `Closes: nubecita-zwoc.5`

```bash
gh stack add chore/nubecita-zwoc.5-bench-live-accounts-journey-docs
```

### Task 12: Bench fixtures

**Files:**
- Modify: `scripts/benchmark/bench_fixtures_to_wire.py` (`author_view`, the profile writer, the guest set)
- Regenerated: files under `core/auth/src/bench/assets/xrpc/` and `xrpc-guest/` (never `xrpc-marketing/`)
- Test: `core/auth/src/test/kotlin/net/kikin/nubecita/core/auth/BenchLiveStatusFixturesTest.kt` (in `src/test`, because CI does not run `testBench`)

**Interfaces:**
- Produces, keyed by handle in one `LIVE_STATUSES` dict in the script:

| Handle | Link | `expiresAt` | Extra | Shows as live |
|---|---|---|---|---|
| `carmen.codes` | `https://stream.place/carmen.codes` | `2099-01-01T00:00:00Z` | `cid` set, title "Shape morphing in Compose, from scratch", a thumb | yes |
| `bob.dev` | `https://www.twitch.tv/bobdev` | `2020-01-01T00:00:00Z` | | no (expired) |
| `elena.draws` | `https://www.youtube.com/watch?v=bench` | `2099-01-01T00:00:00Z` | `isDisabled: true` | no (disabled) |
| `alice.bsky.social` | `https://example.com/live` | `2099-01-01T00:00:00Z` | | no (off-list) |

Each is a full `app.bsky.actor.defs#statusView` (`status`, `record`, `uri`, `expiresAt`, `isActive`, external-view `embed`). If a handle above has no post on the first timeline page, pick another fixture author that does and keep the four cases.

- [ ] **Step 1: Write the failing test.** Read `src/bench/assets/xrpc/app.bsky.feed.getTimeline.json` and `…/app.bsky.actor.getProfile/carmen.codes.json` from the module directory as plain JSON and assert: every post by `carmen.codes` carries the live status with the 2099 expiry and a `stream.place` link; the other three handles carry the statuses in the table; no author outside the four has a `status`; the profile fixture carries the same status as the posts; at least one author in `src/bench/assets/xrpc-guest/` has a live status; nothing under `xrpc-marketing/` contains `"app.bsky.actor.status#live"`.
- [ ] **Step 2: Run** `./gradlew :core:feed-cache:testProductionDebugUnitTest --tests '*BenchLiveStatusFixturesTest'` — FAIL. (As built the test is in `:core:feed-cache` `src/test`, decodes with the SDK and the production mapper, and compares per DID; a fifth account, `nova.astro`, is live in Discover.)
- [ ] **Step 3: Implement** in the generator, regenerate (`python3 scripts/benchmark/bench_fixtures_to_wire.py`), confirm `--check` passes and `git status` shows no change under `xrpc-marketing/`.
- [ ] **Step 4: Run** — PASS; also `./gradlew :core:auth:testBenchDebugUnitTest :core:profile:testBenchDebugUnitTest` locally. Commit `chore(bench): add live, expired, disabled and off-list accounts to the bench fixtures`.

### Task 13: Journey, docs, and the top-of-stack gate

**Files:**
- Create: `app/src/journeysTest/live_status.journey.xml` (format: `feed_back_from_post.journey.xml`)
- Modify: `CLAUDE.md` (the "Adaptive layouts" section and the journeys paragraph), `docs/adaptive-layouts.md`, `docs/adaptive-testing.md` if it lists journeys

- [ ] **Step 1: Write the journey.** Bench build, clean install, phone first:
  1. Home feed: every post by Carmen shows the burst; posts by Bob, Elena and Alice do not.
  2. A live row's name, handle and text column line up with the rows above and below.
  3. Tap Carmen's name → her profile opens (not the card). The big avatar shows the burst and the LIVE pill. Back.
  4. Tap Carmen's avatar → a bottom sheet with the thumbnail, title, `stream.place`, Watch now, Open profile, Report.
  5. Swipe the sheet down → the feed, at the same scroll position. System back once more leaves the feed's tab state untouched (no extra pop).
  6. Open it again; press back → closed. Open it again; tap the scrim → closed.
  7. Open it; tap Open profile → the card closes and the profile opens; back returns to the feed, not to the card.
  8. On the profile, tap the big avatar → the card; Open profile only closes it.
  9. Open it; tap Report → the card closes and the report sheet opens titled for a live status; dismiss it → the feed.
  10. Open it; tap Watch now → a browser tab (or the stream's app) at `stream.place`. Back → the card is still there.
  11. Tap Bob's avatar → his profile, no card.
  12. Open a post by Carmen → the focus post's avatar shows the burst; tapping it opens the card; tapping her name opens the profile.
  13. Tablet width (or unfold): the card is a centered dialog no wider than 560dp; Esc and a scrim tap close it; fold with it open → it becomes a sheet and stays open.
  14. Turn on TalkBack: the live avatar reads "Carmen …, live" and "View live stream details".
  15. `pm clear`, relaunch with `--es scenario guest`: a live author in Discover shows the burst; the card opens; Watch now works; Report closes the card and shows the sign-in screen.
- [ ] **Step 2: Docs.** In `CLAUDE.md` after the `adaptiveDialog()` paragraphs: what `adaptiveSheet()` is (sheet below 840dp, dialog from 840dp, same gate as the dialog strategy, content must not draw its own sheet, dismissal pops exactly once, pop the card before pushing anything else), reference impl `LiveNowNavigationModule`. Mirror it in `docs/adaptive-layouts.md`. Add `live_status` to the journeys paragraph with when to run it (after touching `:feature:livenow:impl`, `AdaptiveSheetSceneStrategy` or the avatar burst) and the four bench accounts.
- [ ] **Step 3: Full gate, from this branch.** Each in its own invocation:
  - `./gradlew :app:assembleDebug`
  - lint for every touched module (names per Global Constraints) and `./gradlew spotlessCheck :app:checkSortDependencies`
  - `./gradlew jacocoTestReportAggregated`
  - `pre-commit run --all-files`
  - the compose-expert skill on `git diff origin/main...HEAD`; fix what it finds on the branch that owns the code, then `gh stack sync`
- [ ] **Step 4: Device pass.** Bench build on the plugged-in device or a `Nubecita_Bench_*` AVD (never `Nubecita_Social`): run `live_status`, `tab_state_retention`, `pane_boundary_state_retention` and `feed_back_from_post`. Screenshot the live feed row, the profile, the sheet and the dialog; attach them to the top PR.
- [ ] **Step 5: Commit** `docs(adaptive): document adaptiveSheet() and the live_status journey`, `gh stack submit`. Check every PR's title is its Conventional Commit title, that each PR's newest bot review is newer than its last commit, and that all review threads are resolved. Then stop: `gh stack merge` is Francisco's to run or ask for.
