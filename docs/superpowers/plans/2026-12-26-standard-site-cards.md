# standard.site Cards Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A shared standard.site article shows its date, reading time and publication, and a shared publication shows as a publication.

**Architecture:** `ExternalView.data` from the SDK maps to a new optional `standardSite` field on the two `External` embeds. `PostCardExternalEmbed` gets the same optional parameter: null draws today's card unchanged, an article adds a date line and a publication row, a publication draws its own small card. No repository, database or ViewModel change.

**Tech Stack:** Kotlin, Compose Material 3, atproto-kotlin 11.0.0, JUnit 5, Compose UI test, AGP screenshot tests.

**Spec:** `docs/superpowers/specs/2026-12-26-standard-site-cards-design.md`. OpenSpec change: `add-standard-site-cards`. Issue: `nubecita-xm0r.1`.

## Global Constraints

- Plain link cards must not change: existing `PostCardExternalEmbed` baselines stay byte-identical.
- Card colour `surfaceContainerLow`; missing icon on `surfaceContainerHighest`; never the publication's theme.
- Icon 32dp in the article card, 40dp in the publication card. The publication row is at least 48dp tall.
- When the address and the count don't both fit, the whole ` · 630 subscribers` part is dropped. It is never ellipsized.
- A publication address is a link only when it is `http` or `https`.
- No Subscribe button, no analytics event, no SDK change, no migration.
- New strings in `values`, `values-b+es+419` and `values-pt-rBR` in the same commit.
- One standalone PR to `main`, titled `feat(…)`, body `Closes: nubecita-xm0r.1`. Commits carry `Refs: nubecita-xm0r.1`.

## Review Focus

1. A date near midnight: the day is the reader's own time zone's, like post timestamps (Task 2).
2. A publication with a blank name: show its address as the name, and not twice (Tasks 1 and 3).
3. Reading time or subscriber count of zero or less: left out, not "0 min read" (Task 1).
4. An article whose address has no web host, or a publication at `at://` or `javascript:`: shown, not tappable (Tasks 1 and 3).
5. Large font on a narrow phone: the count goes, the address stays, nothing overlaps (Task 3).

## Files

| File | Change |
|---|---|
| `data/models/.../StandardSiteUi.kt` | New: `StandardSiteUi`, `PublicationUi` |
| `data/models/.../EmbedUi.kt`, `QuotedEmbedUi.kt` | `External.standardSite` |
| `core/feed-mapping/.../StandardSiteMapping.kt` | New: `ExternalView.toStandardSiteUi()` |
| `core/feed-mapping/.../FeedMapping.kt` | Call it for both `External`s; `displayDomainOf` becomes `internal` |
| `designsystem/.../component/PublishedDate.kt` | New: the date text |
| `designsystem/.../component/PostCardStandardSite.kt` | New: article footer, publication row, publication card |
| `designsystem/.../component/PostCardExternalEmbed.kt` | `standardSite` parameter |
| `PostCard.kt`, `PostCardQuotedPost.kt`, `PostCardRecordWithMediaEmbed.kt` | Pass it through |
| `designsystem/src/main/res/values*/strings.xml` | Three strings, three languages |
| `core/feed-cache/src/bench/assets/discover.json`, `scripts/benchmark/bench_fixtures_to_wire.py` | Two posts, and the generated wire files |

---

### Task 1: Data and mapping

**Files:** the first four rows above. Tests: `core/feed-mapping/src/test/.../StandardSiteMappingTest.kt` (new), `core/feed-cache/src/test/.../WirePostSerializationSpikeTest.kt`.

**Interfaces — produces:**

```kotlin
public sealed interface StandardSiteUi {
    public data class Article(val publishedAt: Instant?, val readingMinutes: Int?, val publication: PublicationUi?) : StandardSiteUi
    public data class Publication(val publication: PublicationUi) : StandardSiteUi
}
public data class PublicationUi(val uri: String, val domain: String, val name: String, val iconUrl: String?, val subscriberCount: Long?) {
    public val isWebLink: Boolean   // scheme is http or https, ignoring case
}
// EmbedUi.External and QuotedEmbedUi.External: last parameter
val standardSite: StandardSiteUi? = null
```

- [ ] **Step 1: Write the failing tests** in `StandardSiteMappingTest`, each decoding a wire `PostView` and calling `toPostUiCore()`:
  - `an article carries its date, reading time and publication` → `Article(Instant.parse("2026-12-21T15:00:00Z"), 5, PublicationUi("https://fieldnotes.example", "fieldnotes.example", "Field Notes", "https://cdn.example/logo.jpg", 630))`; `uri`, `title`, `description` and `thumbUrl` are those of `external`
  - `an article with nothing but its required fields` → `Article(null, null, null)`
  - `zero reading time and zero subscribers are left out` → both null
  - `a malformed date is left out` → `publishedAt == null`, the post still maps
  - `the article's picture is used only when the post has none` → both directions
  - `a publication maps to Publication`
  - `a blank publication name falls back to its address` → `name == "fieldnotes.example"`
  - `no data, a gallery, a livestream and an unknown type stay a plain link card` → `standardSite == null`
  - `a GIF link stays a GIF whatever data says` → `EmbedUi.Gif`
  - `a publication that is not on the web is not a link` → `at://…` and `javascript:…` give `isWebLink == false`, `HTTPS://…` gives true
  - `an article in a quoted post` and `an article beside a quote` carry `standardSite`
- [ ] **Step 2:** `./gradlew :core:feed-mapping:testDebugUnitTest --tests '*StandardSiteMappingTest'` → fails to compile.
- [ ] **Step 3:** Implement `internal fun ExternalView.toStandardSiteUi(): StandardSiteUi?` and `internal fun ExternalView.pictureUrl(): String?` in `StandardSiteMapping.kt`; use both in `toEmbedUiExternalOrGif` and `toQuotedExternalOrGif`.
- [ ] **Step 4:** Add the cache test `an article PostView keeps its data through encode then decode` → decoded `embed` equals the original.
- [ ] **Step 5:** Both modules' unit tests pass. Commit `feat(feed): read the article and publication behind a link card`.

### Task 2: The date text

**Files:** `PublishedDate.kt`; test `designsystem/src/test/.../component/PublishedDateTest.kt`.

**Interfaces — produces:**

```kotlin
internal fun formatPublishedDate(publishedAt: Instant, now: Instant, zone: ZoneId, locale: Locale, patternFor: (skeleton: String) -> String): String
@Composable internal fun rememberPublishedDate(publishedAt: Instant): String
```

`patternFor` is `DateFormat.getBestDateTimePattern(locale, skeleton)` in the composable. Skeletons: `MMMd` in the current year, `yMMMd` otherwise.

- [ ] **Step 1: Failing tests**, with `patternFor` returning `"MMM d"` and `"MMM d, y"`:
  - `this year has no year` → `Dec 21`
  - `another year is spelled out` → `Dec 21, 2024`
  - `the day is the reader's own` → `2026-12-21T02:00:00Z` is `Dec 20` in `America/Los_Angeles` and `Dec 21` in `UTC`
  - `the year is the reader's own too` → `2027-01-01T02:00:00Z` seen from Los Angeles on 2026-12-31 has no year
- [ ] **Step 2:** `./gradlew :designsystem:testDebugUnitTest --tests '*PublishedDateTest'` → fails to compile. Implement, then passes.

### Task 3: The cards

**Files:** `PostCardStandardSite.kt`, `PostCardExternalEmbed.kt`, the three callers, strings. Tests: `designsystem/src/androidTest/.../PostCardStandardSiteTest.kt` (new), `designsystem/src/screenshotTest/.../PostCardStandardSiteScreenshotTest.kt` (new).

**Interfaces:** consumes Tasks 1 and 2. `PostCardExternalEmbed` gains `standardSite: StandardSiteUi? = null` as its last parameter; every caller but the composer passes `embed.standardSite`.

**Strings:**

| Name | en | es-419 | pt-BR |
|---|---|---|---|
| `postcard_article_reading_time` | `%1$d min read` | `%1$d min de lectura` | `%1$d min de leitura` |
| `postcard_publication_subscribers` (plural, `%1$s` is the compact number) | subscriber / subscribers | suscriptor / suscriptores | assinante / assinantes |
| `postcard_publication_open` (what TalkBack reads after "double tap to") | `open the publication` | `abrir la publicación` | `abrir a publicação` |

**Layout decisions:**
- Address and count: a one-line `FlowRow(maxLines = 1)` with two texts, the address (ellipsizes at the full width) and ` · 630 subscribers` (no wrap). A second item that doesn't fit wraps to a line that is not drawn, so it goes whole.
- With a tappable publication row, the card itself has no `clickable`. The article part and the row each have one, with `keyboardFocusRing` in the shape of their own corners.
- The globe row is drawn when there is no publication, or when the two addresses differ ignoring case.

- [ ] **Step 1: Failing touch tests** in `PostCardStandardSiteTest`, through `PostCard`:
  - `article_opensTheArticle`, `publicationRow_opensThePublication`, `publicationCard_opensThePublication`: the recorded address, and the post is not opened
  - `publicationThatIsNotOnTheWeb_isNotALink`: a tap on the row records no address
  - `inAQuotedPost_neitherPartOpensAnything`: a tap on each opens the quoted post
  - `article_andPublication_areTwoStops`: two nodes with a click action inside the card
  - `publicationRow_isAtLeast48dpTall`
  - `count_isDroppedWhole_whenItDoesNotFit`: at 200dp wide with a long address, the address is displayed and no displayed text contains `·`; at 400dp both show
  - `globeRow_showsOnlyForAnotherHost`
- [ ] **Step 2:** Implement and make them pass on a `Nubecita_Bench_*` emulator: `./gradlew :designsystem:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.designsystem.component.PostCardStandardSiteTest`.
- [ ] **Step 3:** Screenshot previews, light and dark: full article, minimal article, article on another host, publication, long names, count dropped at 260dp, article in a quoted post. Dates use 2024, noon UTC: a date in the current year would change every baseline on 1 January. Add `@Preview`s next to the composables.
- [ ] **Step 4:** Render locally and look at every image. `git status` shows no changed existing link card baseline that differs by more than antialiasing. New baselines come from the `update-baselines` label.
- [ ] **Step 5:** Commit `feat(designsystem): show standard.site articles and publications as cards`.

### Task 4: Bench posts

**Files:** `discover.json`, `bench_fixtures_to_wire.py`, generated `core/auth/src/bench/assets/xrpc*/`, `BenchWireFixturesTest.kt`.

- [ ] **Step 1:** In `discover, author feeds and profile decode`, expect 10 posts, and one `Article` with publication "Field Notes" and one `Publication` among the `External` embeds. It fails.
- [ ] **Step 2:** Add two posts to the end of `discover.json`, an `External` embed with a `standardSite` object, and emit `data` for it in `embed_view`. Regenerate with the script; `--check` passes; the test passes.
- [ ] **Step 3:** Commit `test(bench): add an article and a publication post`.

### Task 5: Verify and open the PR

- [ ] **Step 1:** `spotlessApply checkSortDependencies`; `lint lintProductionDebug`; `jacocoTestReportAggregated`; `compileProductionDebugAndroidTestSources compileDebugAndroidTestSources`; `:app:assembleBenchDebug`.
- [ ] **Step 2:** Compose review of the branch with the `compose-expert` skill; fix what is critical.
- [ ] **Step 3:** Device: Discover on the bench build, on a phone and an unfolded foldable, light and dark, largest font. Tap both parts. One real article post on a production build.
- [ ] **Step 4:** Push, open the PR, add `update-baselines`, look at the generated images.
- [ ] **Step 5:** After the merge: `bd close nubecita-xm0r.1`, archive the OpenSpec change.
