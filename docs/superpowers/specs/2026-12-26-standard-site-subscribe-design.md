# Subscribe to a standard.site publication

- **Issue:** `nubecita-xm0r.3` (epic `nubecita-xm0r`)
- **Status:** approved 2026-12-26
- **Plan:** `docs/superpowers/plans/2026-12-26-standard-site-subscribe.md`
- **OpenSpec:** `add-standard-site-subscribe`
- **Date:** 2026-12-26

## Why

The article and publication cards name a blog or newsletter but give no way to
follow it. Bluesky's own app has a Subscribe button there. A subscription is a
public record in the reader's account, so any standard.site app can use it.

## Not in this change

- A list of the publications an account subscribes to, or a feed of their articles.
- "People you follow subscribe", and liking an article.
- A button in quoted posts and in the composer's preview: those cards take no taps.

## Approaches

Where the "am I subscribed" state lives. Picked: **A, the shared post cache**.

| | For | Against |
|---|---|---|
| **A. `PostInteractionsCache`** | Every screen already reads it; works like thread mute, which also covers several posts | The cache holds one thing that isn't about the post itself |
| B. Its own cache | Clean separation | Every screen that shows posts needs a second subscription and merge |
| C. Inside the button | Smallest | Two posts of one publication disagree, and scrolling away loses it |

## Design

### The button

- In the publication row of both cards: "Subscribe" (filled) or "Subscribed"
  (outlined), the same pair as Follow / Following.
- When the row is too narrow to leave the name room beside it, the button goes on
  its own line below. The room needed grows with the reader's text size.
- A screen reader hears which publication it is for.
- It is its own stop, beside the article and the publication link.

### When there is a button

| Reader | Server says | Button |
|---|---|---|
| Signed in | subscribed or not | Subscribed or Subscribe |
| Signed in | nothing about this account | None: writing could make a second subscription |
| Guest | never says | Subscribe |
| Anyone | no address for the publication's record | None |

### A tap

- The button and the subscriber count change at once, on every loaded post of that
  publication. If the write fails, they change back and the usual error shows.
- A second tap while the first is being written does nothing.
- Tapping Subscribed unsubscribes without asking first. It is easily undone.
- A guest is asked to sign in. Afterwards the app subscribes, unless the account
  already was.
- The change holds over older answers from the server until the server agrees, and
  posts of the same publication loaded meanwhile show it too.
- When the server sent no count, none is made up.

### Data

`PublicationUi` gets `subscription: SubscriptionUi?`, null when there is no button:

```kotlin
data class SubscriptionUi(
    val publicationUri: String,      // the publication's record, at://…
    val isSubscribed: Boolean,
    val recordUri: String? = null,   // the reader's subscription, needed to delete it
)
```

`publicationUri` is the entry of `associatedRefs` in the collection
`site.standard.publication`. All 45 real publication cards checked had exactly one.
The write is a `site.standard.graph.subscription` record: `publication`, `createdAt`.

### Analytics

Two new values, `subscribe` and `unsubscribe`, on `interact_post`. No new event or
param. The sign-in prompt's `trigger` gets `subscribe`.

## Testing

- **Mapper:** subscribed, not subscribed, no `viewer`, guest, no publication record.
- **Repository:** the record that is created, and the one that is deleted.
- **Cache:** all posts of the publication change together; failure, stale answers,
  a repeated tap, sign-out during a write.
- **Guest:** subscribes after sign-in, or leaves an existing subscription alone.
- **Touch and screenshots:** each state, light and dark, narrow, and large text.
- **Device:** bench build on a phone and an unfolded foldable.
- **Real account:** subscribe and unsubscribe once, to check that our sign-in
  permission covers the write. Only with the account owner's go-ahead.
