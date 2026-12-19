# Composer threads: design

Date: 2026-12-18 · Status: approved by Francisco 2026-12-18 · Epic: `nubecita-951m`
OpenSpec change: `openspec/changes/add-composer-threads/` · Plan: `docs/superpowers/plans/2026-12-18-composer-threads.md` · Docs PR: `nubecita-mwb8` · Single-post PR: `nubecita-wq6b`

## Intent

Write a thread in the composer (a second, third… post under the first) and
publish it in one step as a self-reply chain, the way the official Bluesky app
does. Drafts hold a thread too.

Why: posting the 1.398 release gallery and its text-version reply on 2026-12-18
meant posting, finding the post, opening it and replying by hand. The value is
the one-step publish. (The "1/2" badge already follows any self-reply chain; it
does not depend on how the posts were written.)

## Goals

- Add, remove and reorder posts in the composer; each post has its own text,
  counter, images and alt text, video, GIF or link card, and quote.
- Publish the whole thread atomically: every post lands, or none does.
- A failed thread is one entry in the feed with Retry and Discard, like a
  single post today. A retry can never post the thread twice.
- Save a thread as a draft and reopen it, including thread drafts saved by the
  official app.
- Reply, quote, mention-from-profile, share-target, edit, video, GIF and link
  card entry points keep working as they do today.

## Non-goals

- Content warnings (self-labels) in the composer. A draft carrying one on any
  post stays listed but not openable.
- Turning quotes off on a reply. Filed as `nubecita-4v50`.
- Saving video in a draft, and saving a reply as a draft. Both are existing
  limits and stay.
- Surviving process death mid-compose beyond what a saved draft gives.
- Drag-to-reorder. Reordering is by menu.

## Anti-goals (a failure even if it works)

- A half-published thread: posts 1 and 2 public while 3 to 5 are lost.
- A thread whose replies carry a wrong CID in their reply reference.
- A draft save that moves another device's media, or any field Nubecita does
  not own, onto a different post.
- A single post that looks or behaves differently from today, apart from the
  new toolbar button.
- A forced (priority-5) update that introduces the rebuilt composer.

## Decisions made with Francisco

1. **Release order:** threads ship at normal priority and soak in production;
   then a small patch build is promoted at priority 5 (§13). The priority-5
   build introduces nothing new.
2. **Publishing:** one atomic `com.atproto.repo.applyWrites` batch with rkeys
   picked on the device and record CIDs computed on the device. The DAG-CBOR,
   CID and TID code goes in atproto-kotlin, not in the app.
3. **Thread-wide vs per post:** the split in §4.
4. **Reply threads:** a reply can be a thread. No audience control on a reply,
   and both gates are skipped when there is a reply target, exactly as today.
5. **Content warnings** are a non-goal; the draft blocker stays.
6. **Draft saves match posts by origin, not position,** and fail with a
   "changed on another device" error when the server's copy no longer has the
   post count it had when opened (§7).
7. **Text limits:** 300 graphemes and 3,000 UTF-8 bytes, both checked per post.
8. **Edge cases:** focus after deleting the active post, typeahead on switch,
   cancelling a removed post's work, strictly increasing TIDs (§5, §2).
9. **UI:** "add another post" is a button in the floating toolbar with the
   `post_add` glyph; remove and reorder live in a ⋮ menu on the active post
   (Move up, Move down, Delete post); the tablet dialog is as today (§8).
10. **Single posts move to the batch path first, in their own `refactor` PR**
    ahead of the threads stack. Every ordinary post then checks the
    device-computed CID against the server's before thread code depends on it.
    One write path; `nubecita-33bw.8` closes with it.
11. **An early real-network test:** a two-post thread is posted from
    Francisco's own account as soon as the thread-publishing code exists,
    checked and deleted. Go-ahead given 2026-12-18. The same account supplies
    golden records for embed types the project's account has never posted.

## Approaches

**Release.** (A) Threads in the priority-5 build: a forced update would deliver
the rebuilt composer to everyone at once, and the OAuth flip would wait for the
epic. (B) A quiet priority-5 build now and threads afterwards: lowest risk,
earliest flip, but the forced update carries nothing visible. (C) Threads at
normal priority, then a priority-5 patch: people forced to update still land on
threads, and the forced build adds nothing untested; the flip waits for the
epic plus the soak. **Chosen: C.**

**Publishing.** (1) One atomic batch, as the official app does: needs a
DAG-CBOR encoder, CID and TID generation, and removes the partial-thread case
entirely. (2) Post by post with `createRecord`, each response feeding the next:
no SDK work, but a failure at post 3 of 5 leaves two public posts, resume is
lost if the app is killed, and it needs a partial-progress UI. **Chosen: 1.**
A throwaway script recomputed the server's CID for 200 of 200 real posts from
two public accounts (images, video, link cards, quotes, quote-with-media,
replies, facets, languages; no gallery post was in the sample), so the encoder
is small and exact.

## How it works today

- `ComposerViewModel` (1,470 lines) holds one flat `ComposerState` and one
  `TextFieldState` (the editor exception in CLAUDE.md). A `snapshotFlow`
  collector on the field drives the grapheme count, the mention typeahead and
  the quote-link and external-link scanners.
- Post hands a `PostDraft` to the app-scoped `OutgoingPostStore`
  (`core/posts`) and the composer closes. The store calls
  `PostingRepository.createPost`, shows the post in feed, profile and thread
  right away, and on failure offers Retry and Discard there. Entries are in
  memory only.
- `DefaultPostingRepository.createPost` uploads image blobs in parallel,
  extracts facets, builds the embed in one place (`resolveEmbed`), calls
  `createRecord`, then writes the threadgate and postgate best-effort
  afterwards (skipped on replies). It returns only the URI.
  `core/wear-sync`'s `CreatePostActionHandler` also calls `createPost`.
- `core/drafts` maps `app.bsky.draft` to `DraftContent`, one post. A draft
  with more than one post is `DraftBlocker.Thread`. Languages and the reply
  and quote rules are on the draft; text, media, quote, link, labels and
  `topic` are on each draft post. A save starts from the server's copy (cached
  from the list, or fetched) and replaces only what the composer owns.
  `NubecitaAppFunctions` also uses the drafts types.
- The composer checks only graphemes. The post lexicon also caps `text` at
  3,000 bytes.
- atproto-kotlin 10.9.0 has the `ApplyWrites*` models and a `Cid` value type;
  it has no DAG-CBOR, CID computation or TID generation. Its runtime is Kotlin
  Multiplatform (JVM, plus iOS on macOS hosts).

## Design

### 1. SDK: record CIDs and TIDs (atproto-kotlin, its own PR and release)

In the SDK `runtime` module:

- **DAG-CBOR encoding of a record's JSON.** Input is the `JsonObject` that
  `encodeRecord(...)` produces (it includes `$type`). Rules: map keys sorted by
  UTF-8 byte length, then bytewise; integers in the shortest form; a float is
  an error; `{"$link": "<cid>"}` becomes a CID link (tag 42, a `0x00` byte then
  the CID bytes); `{"$bytes": "<base64>"}` becomes a byte string.
- **`computeRecordCid(record): Cid`.** CIDv1, codec `0x71` (dag-cbor), sha2-256,
  base32 lower-case with the `b` prefix. Parsing a base32 CIDv1 string is
  needed for blob links; any other CID form is an error, not a guess.
- **TID generation:** `next(previous)` returns a TID strictly greater than
  `previous` and not behind the clock.
- **Tests:** golden records with the CIDs their server computed, covering every
  embed type the app writes (images, gallery, video, external, record,
  recordWithMedia), a reply, facets, languages and non-ASCII text. Plus unit
  cases for key order, integer width boundaries, negative integers and float
  rejection. The SDK is the only place the app gets this code from.
- **Where the golden records come from:** the protocol's own interop fixtures
  (`bluesky-social/atproto-interop-tests`, `data-model/data-model-fixtures.json`,
  CC0: JSON, CBOR bytes and CID for each) and public posts from the project's
  own account. No other person's posts are committed to the SDK repo. An embed
  type the project's account has never posted is covered by a post made on the
  test account in the real-network check (§12).

Released as a `feat` in atproto-kotlin, following that repo's own workflow; the
app then bumps `atproto` in `gradle/libs.versions.toml`.

### 2. Publishing: one batch

`PostingRepository` gains a thread-publishing function; `createPost` stays for
its existing callers and becomes a one-post call into the same path. There is
one write path, as `resolveEmbed`'s contract already asks.

For a thread of N posts:

1. Resolve the session DID. No session: `Unauthorized`, nothing sent.
2. For each post, do what `createPost` does today before the write: upload
   image blobs, extract facets, prepare the link-card thumbnail best-effort,
   build the embed through `resolveEmbed`. All uploads finish before the batch
   is built. An upload failure fails the thread and names the post and the
   attachment.
3. **Rkeys come in from the caller** (the store picks them once at submit, see
   §3), strictly increasing from post 1 to N. `createdAt` is the send time for
   post 1 and 1 ms later for each next post.
4. Build each record. Post 1's `reply` is the thread's reply target, if any.
   Post i's `reply` is `{root: the target's root, or post 1; parent: post i−1}`,
   where a reference is `at://<did>/app.bsky.feed.post/<rkey>` plus the CID
   computed from the exact JSON that will be sent.
5. Gates, only when there is no reply target: a threadgate at post 1's rkey
   when replies are limited; a postgate at every post's rkey when quotes are
   off.
6. Send one `applyWrites` with `validate: true`.
7. On success, compare each computed CID with the one the response returns for
   that post. A mismatch is reported as a non-fatal error (no post content) and
   the thread still counts as sent. Return the server's references. `results`
   is optional in the lexicon: when it is absent, return the computed
   references and skip the comparison.

The audience gates therefore land with the post instead of best-effort after
it. This changes the post-audience requirement "gate write failure does not
fail the post" and makes `nubecita-33bw.8` unnecessary.

The server refuses more than 200 writes in a batch (checked in its source), so
the hard ceiling is 99 posts with quotes off. The composer's cap is 25.

### 3. The outgoing thread in the store and on screens

- The composer hands the store a thread: the per-post content, plus the reply
  target, languages, audience, owned media copies and source draft id.
- At submit the store picks the rkeys and keeps them with the thread, so every
  retry sends the same rkeys.
- The store holds one `OutgoingPost` entry per post, tied together by a thread
  id. Entry i+1 is a reply to entry i. All entries of a thread change status
  in a single update: Sending, then Sent or Failed together.
- With the existing screen logic this gives: the feed and the profile's Posts
  tab show post 1 (or nothing new, when the thread is itself a reply); the
  profile's Replies tab shows the rest.
- **Post detail needs a change.** Today it shows an outgoing reply only when
  its parent is a post the thread has already loaded
  (`PostDetailViewModel`'s `visibleIn`), so post 3 would wait for post 2's
  server copy. An outgoing entry shown in the thread must itself count as a
  parent, so the whole chain appears under post 1 at once.
- **One failure message per thread.** The shell's "couldn't send" snackbar
  fires once per failed entry today (`MainShell`); a failed thread raises one.
- **Retry** on any entry retries the thread. Before sending again the store
  looks up post 1's rkey with `getRecord`: found means the earlier attempt
  landed and the response was lost, so the thread becomes Sent with no second
  write. **Discard** on any entry discards the thread.
- On Sent, once per thread: delete owned media copies, delete the source
  draft, then fetch each post's server copy as today. This runs on the
  retry-found-it path too. (`create_post` is logged by the repository, §10.)
- The store keeps the newest 20 sent entries (`MAX_SENT`), fewer than one
  25-post thread. Trimming counts a thread as one entry and never cuts one in
  half.

### 4. Composer state

| Thread-wide | Per post |
|---|---|
| Languages | Text and selection (`TextFieldState`) |
| Audience: who can reply, quotes allowed | Grapheme count, byte count, over-limit |
| Reply target and its load status | Images and alt text |
| Source draft, loaded content, draft media location | Video |
| Submit status | GIF or link card, restored link |
| Active post id | Quoted post and its load status |
| Mention typeahead (follows the active post) | Stable id; origin in the opened draft |
| Alt-editor target (post id + item) | |
| Edit-mode fields (edit is always one post) | |

`ComposerState.posts` is a non-empty immutable list of per-post state. Each
post has a stable id for the composer's lifetime; it is the list key, the
focus target and the handle for events. Toolbar events (photo, GIF, video)
act on the active post; events raised from a post's own row carry its id.

The editor exception widens from one text field to one per post: the
ViewModel owns each post's `TextFieldState`, and only text and selection live
outside `UiState`. CLAUDE.md's wording is updated to say so.

### 5. Per-post editor

Everything that today hangs off the single field moves into a per-post editor
object owned by the ViewModel: the `TextFieldState`, its snapshot collector,
the quote-link and external-link scanners and their fetches, the video upload
and its progress flow, and the pasted or shared copies it owns. The ViewModel
keeps thread-wide logic and routes events.

- **Add post:** inserts a new post after the active one, makes it active and
  asks the screen to focus it. Disabled at 25 posts, while submitting, and in
  edit mode.
- **Remove post:** closes that post's editor, which cancels its video upload,
  link and quote fetches and deletes its owned copies. If it was active, the
  previous post becomes active (the new first post when post 1 was removed),
  with the cursor at the end. The last remaining post cannot be removed.
- **Move up / down:** swaps the post with its neighbour; everything it holds
  moves with it. It stays active.
- **Switching the active post** closes the typeahead and cancels its query.

### 6. Validation

Post is enabled only when every post passes today's per-post rules: it has
content (text, images, GIF, video or a loaded quote), is within 300 graphemes
**and 3,000 UTF-8 bytes**, a gallery has alt text on every photo, a quote is
loaded and quotable, a video has finished uploading. Thread-level rules are
unchanged: reply target loaded and replyable, nothing in flight, no draft
media on another device.

The top-bar counter shows the active post. An inactive post that blocks Post
(over a limit) shows its own count in the error colour so the user can find
it. The byte limit applies to single posts too; it is a fix that ships with
this epic.

A draft save checks the draft's own text limit on every post: 1,000 graphemes
(`DraftRepository.MAX_GRAPHEMES`; the lexicon also caps 10,000 bytes).

### 7. Drafts

- `DraftContent` holds a list of post contents plus the thread's languages and
  audience. Each post content carries its **origin**: the index of the post it
  came from in the opened draft, or none for a post added in this session.
- `SavedDraft.postCount` is the real count; the preview is the first post.
- **Blockers:** a draft with more than 25 posts is listed but not openable
  (the existing thread blocker, renamed and reworded). A content warning or an
  unreadable shape on *any* post blocks the draft. The list-reply rule is
  unchanged.
- **Media:** counts are summed across posts. Media saved by another device
  locks the whole thread until removed, because the device id is per draft.
- **Saving an existing draft:** the save is told how many posts the draft had
  when it was opened. The save builds on the same copy it does today: the one
  cached from the last drafts listing, fetched only when that is missing. No
  extra read is added per save. If that copy's post count differs from the
  count at open (the list was reloaded, or the copy had to be fetched, after
  another device changed the draft), the save fails with a typed "changed on
  another device" error and sends nothing. Otherwise each post is written from
  that copy's post at its origin (keeping `topic`, another device's media, and
  any other field Nubecita does not own); a post with no origin starts empty;
  a post no composer post points at is dropped. After a successful save the
  composer's origins are reset to the new positions.
- **After that error** the composer tells the user, lets go of the draft id
  and clears every origin, so the next save creates a new draft and the other
  device's version is left as it is. Nothing the user typed is lost.
- A post's video is left out of a saved draft without a prompt, as today.
- Opening a draft closes every current editor first, then builds one editor
  per draft post.
- The drafts list keeps its "N posts" label, now informational.
- `NubecitaAppFunctions` keeps compiling and behaving as today against the new
  types.

### 8. UI

Agreed from the wireframes (`.superpowers/brainstorm/15161-1797650589/content/thread-composer.html`,
local and git-ignored):

```
 ✕                          [drafts] (213)     top bar: counter = active post
 (N)  Nubecita
  |   Nubecita 1.398 is out: edit a post…      post 1, not active
  |   English · Visible to all                 once, under post 1
  |   [img][img][img]
 (N)  Editing: you get one edit, within…|  ⋮   post 2, active: cursor, ⋮ menu
  |
 (N)  Logged-out browsing: open the app…       post 3, not active

        ( [photo] GIF [lang] [audience] | [post_add] )  [Post]
```

- **Layout:** the body is today's scrolling column, repeated per post: avatar,
  then text and that post's media, quote or card. A line joins the avatars.
  The name shows on the first post. The language and audience summary shows
  once, under the first post. A reply's parent shows above the first post.
- **Active post:** the one with the cursor. Other posts are de-emphasised with
  `onSurfaceVariant` text, not reduced alpha, so text keeps AA contrast.
  Tapping a post makes it active.
- **Add another post:** a button at the end of the floating toolbar pill,
  after a divider, with the Material Symbols `post_add` glyph (added through
  the icon subsetting script). Hidden in edit mode.
- **⋮ menu** on the active post when the thread has two or more posts: Move up
  (disabled on the first), Move down (disabled on the last), Delete post.
  Deleting a post that has content asks first, through the composer's existing
  data-driven dialog.
- **Post button:** same icon; its accessible name says it posts a thread of N
  when N > 1. Each post's field is announced as "Post i of N".
- **Tablet:** unchanged container: full screen below 840dp, the centred 640dp
  dialog card from 840dp. The thread scrolls inside the card and the toolbar
  stays at the card's bottom edge. Pickers and the alt editor are unchanged.
- **Strings** ship with es-419 and pt-BR in the same commit.
- **Screenshots:** every composer baseline that shows the toolbar changes (the
  new button); they are regenerated by the `update-baselines` bot, never from a
  Mac. New fixtures: a three-post thread (light, dark), the ⋮ menu open, a
  blocking inactive post, the tablet dialog with a thread, es-419, and the
  toolbar at 280dp with the extra button.
- The compose-expert skill runs on the cumulative stack diff before the stack
  is called done.

### 9. Entry points and modes

- Reply, quote (`quotePostUri`), mention-from-profile, shared text and shared
  image all seed post 1. A pasted post link becomes the quote of the post it
  was pasted into.
- Edit mode is one post: no add button, no ⋮ menu, no drafts.
- The watch's create-post action stays a single post through `createPost`.

### 10. Analytics

One `create_post` event per thread that is posted. The posting repository logs
it when the batch succeeds, and also when a retry's lookup finds the thread
already there, so a lost response still counts once. The watch's single posts
keep their event the same way. `has_media`, `is_quote` and
`has_external` are true if any post has one, and `is_reply` says whether the
thread replies to someone else's post. One new string param, `thread_posts`,
bucketed `1`, `2-3`, `4-9`, `10+`, answers "do people write threads, and how
long". It is added to `docs/analytics.md` and registered before release.

### 11. Bench build

The bench posting fake implements the thread function and returns made-up
references. The bench drafts fake gains a thread draft fixture (and one over
the cap), so reopening and the blocker can be shown offline.

### 12. Verification

- **Unit:** SDK golden CIDs (§1). Repository: one `applyWrites` request whose
  rkeys, `createdAt` spacing, reply chain, gate placement and per-post CIDs are
  asserted, with each CID recomputed from the sent JSON. Store: a thread's
  statuses move together; retry finds a landed thread and does not resend;
  discard. ViewModel: add, remove, move, focus fallback, typeahead on switch,
  every gate including bytes. Drafts mapper: read and write a thread, origin
  matching after delete, insert and reorder, the changed-elsewhere error, every
  blocker on a later post.
- **Journey:** a new composer-thread journey in `app/src/journeysTest/` on the
  bench build: write three posts with an image on the second, reorder, delete,
  post, see it in feed, profile and thread; save as a draft and reopen. Run on
  a phone and at tablet width.
- **Real-network checks, in three steps.** They run from a build on a device
  already signed in to Francisco's own account; nobody handles that account's
  password. Every post made for a check is announced before it is sent and
  deleted afterwards.
  1. *With the single-post PR (P):* post once from a local production build.
     The computed CID equals the returned one; the threadgate and postgate
     exist at the post's rkey. This is the first proof that the CID of the JSON
     the app sends is the CID the server assigns.
  2. *Right after child 1, before the composer work:* a two-post thread, sent
     through the repository by a debug-only trigger. The reply reference of
     post 2 carries post 1's real CID; the app numbers them 1/2 and 2/2; what
     the server answers to a second create at the same rkey (not verified yet;
     the retry design does not depend on it). Posts of any embed type still
     missing from the SDK's golden set are made here and read back.
  3. *At the top of the stack (child 9):* the full pass through the UI: a
     longer thread with media, a forced failure then Retry sends once, gates at
     the right rkeys, a thread draft saved and reopened.

### 13. Release

1. atproto-kotlin release; then the single-post PR, which as a `refactor` cuts
   no release and rides the next one; then the app stack lands as one release.
2. The threads release is promoted at normal priority.
3. Soak for about a week, judged on crash-free rate, `create_post` volume
   against the weeks before, and posting errors.
4. A patch build with fixes only is promoted at priority 5 and 100%. That
   satisfies `nubecita-fcpo`; its run id and date are recorded there. Not while
   a Play review is pending.
5. The OAuth flip (`nubecita-xg9g`) then waits on `nubecita-fcpo` and
   `nubecita-3ggo` as before.

Note for `nubecita-fcpo`: 1.398.3 went to production at 100% and priority 3 on
2026-12-19 UTC (run 50421145707). It carries the refresh hold-back and
logged-out browsing, so that issue's "not the release that introduces
logged-out browsing" constraint is met by any later build.

### 14. Follow-ups outside the epic

- `nubecita-4v50`: let a reply turn quotes off.
- `scripts/release-slides/stage_post.py --reply` becomes a two-post thread.
  The script is on `chore/nubecita-24xp-release-gallery-slide-template`, not on
  `main`, so this belongs with `nubecita-24xp`.

## The stack

Three things land on their own before the stack: the SDK change (its own PR and
release in atproto-kotlin), the docs PR (this doc and the OpenSpec change), and
the single-post PR. Then one `gh stack`, one release. Each row is a bd child
and a PR.

| # | Child | What it changes |
|---|---|---|
| S | `feat(runtime)` in atproto-kotlin | §1. Released before anything in the app starts. |
| D | `docs(openspec)`: add-composer-threads | This doc and the spec deltas for feature-composer, core-posting, core-drafts and post-audience. Standalone PR to `main`. |
| P | `refactor(posting)`: publish through one `applyWrites` batch | §2 for a single post: SDK bump, gates in the batch, the CID check. No visible change. Standalone PR to `main`, with real-network check 1 (§12). |
| 1 | `feat(posting)`: publish a thread | §2 for N posts: rkeys in, the CID chain. Real-network check 2 runs here. |
| 2 | `feat(posts)`: outgoing threads in the store | §3, including post detail and the single snackbar. |
| 3 | `refactor(composer)`: state as a list of posts | §4, §5 with exactly one post. No visible change; baselines unchanged. |
| 4 | `fix(composer)`: enforce the 3,000-byte text limit | §6. |
| 5 | `feat(composer)`: add, remove and reorder posts, and post a thread | §5, §6, §8, §9. From here the feature is visible. |
| 6 | `feat(drafts)`: drafts hold a thread | §7 in `core/drafts`. |
| 7 | `feat(composer)`: save and open thread drafts | §7 in the composer and the drafts list. |
| 8 | `feat(analytics)`: thread size on create_post | §10. |
| 9 | `test(journeys)`: bench fixtures, journey, device pass | §11, §12 check 3, the CLAUDE.md wording. Full gate runs here. |

## Left to the builder

- Names and shapes of the new types (the thread handed to the store, the
  per-post state, the per-post editor, the repository function).
- How SHA-256 is provided in the SDK's common code.
- How many blob uploads run at once across a long thread.
- Whether the local first post shows a "1/N" position while sending.
- How reply counts are noted for the thread's own replies while local.
- Copy for the new strings, subject to the translation rule.
- Whether the composer body stays a plain scrolling column at 25 posts.
- What the debug-only trigger for real-network check 2 is, as long as it never
  ships in a release build.

## Calls I made (check these while reading)

1. A cap of 25 posts per thread.
2. The single-post PR's real-network check runs from a local build, because a
   `refactor` puts no build on the internal track by itself.
3. Retry checks for post 1 with `getRecord` before resending.
4. A computed-CID mismatch is reported but does not fail an already-sent
   thread.
5. One `create_post` per publish, plus the `thread_posts` bucket.
6. Inactive posts are de-emphasised by colour, not alpha.
7. An inactive post that blocks Post shows its count in the error colour.
8. Deleting a post with content asks first; an empty one goes at once.
9. The soak before the priority-5 patch is about a week.
10. The byte limit ships inside this stack as its own `fix` child.
11. The `post_add` glyph, because the speech bubble already means "reply" and
    "Chats" in this app and the lined document already means "a post".
12. Each real-network post is announced before it is sent, on top of the
    go-ahead already given, and the account's handle stays out of this public
    repo.
13. A draft save adds no extra read; the "changed on another device" check
    compares against the copy the save already builds on.
14. After that error the composer detaches from the draft, so the next save
    makes a new draft.
15. Golden records in the SDK come from the protocol's CC0 fixtures and the
    project's own posts only.
16. Post detail shows the whole outgoing chain at once, and a failed thread
    raises one snackbar.

## Risks

- **The composer rewrite.** Child 3 restructures the most-used write surface.
  It is a no-visible-change refactor guarded by the existing tests and
  unchanged baselines, and the release order keeps it out of the forced update.
- **A wrong CID is not rejected** (believed, not verified). Guarded by the
  golden tests, the check against the response, and the device pass.
- **Single posts change wire path.** Same records, different endpoint; the
  OAuth scope (`transition:generic`) covers it. A problem here affects every
  post, which is why it lands on its own (P) and is checked against the real
  server before threads build on it.
- **App killed after the batch lands but before the response.** The thread is
  posted but a source draft is not deleted, so the draft could be posted again.
  The same exposure exists for a single post today.
- **Two repositories.** Nothing in the app can start until the SDK release is
  on Maven Central.
