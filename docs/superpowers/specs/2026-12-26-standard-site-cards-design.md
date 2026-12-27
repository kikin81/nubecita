# standard.site cards

- **Issue:** `nubecita-xm0r.1` (epic `nubecita-xm0r`)
- **Status:** approved 2026-12-26
- **Plan:** `docs/superpowers/plans/2026-12-26-standard-site-cards.md`
- **OpenSpec:** `add-standard-site-cards`
- **Date:** 2026-12-26

![Mockup: article and publication cards, light and dark](2026-12-26-standard-site-cards.png)

## Why

Blogs and newsletters published with standard.site (Leaflet, pckt, Offprint and
self-hosted sites) appear on Bluesky with their publication, date and reading
time. Nubecita receives the same data and drops it, so the post shows a plain
link card. The card is also where the Subscribe button will go (`nubecita-xm0r.3`).

These posts are still rare: 6 of 407 link cards in one sample of popular feeds,
0 of 516 in another. The change should stay small.

## Goals

- An article shows its date, reading time and publication under the link card
  people already know.
- A publication shared on its own shows as a publication.
- The Subscribe button can be added later without a new layout.

## Not in this change

- The Subscribe button, likes, and "people you follow subscribe".
- Making these cards from our composer (`nubecita-kpqb`).
- Gallery and livestream link cards. They stay plain link cards.
- Cards for links sent in a chat message. Chats show no link cards today. A post
  shared in a chat does show its card, and gets the new one.

It must not cost scroll performance, hide where a link goes, or make a plain
link card look different.

## Approaches

**Layout.** Picked: **A, publication footer**.

| | For | Against |
|---|---|---|
| **A. Publication footer** | Matches our link cards; the article comes first | Tallest, level with B |
| B. Publication first | Clear who published it | Subscribe comes before the article; two bylines in a row |
| C. Compact | About half the height | Small picture; unlike our other link cards |

**Data model.** Proposed: **add an optional field to `EmbedUi.External`**.

| | For | Against |
|---|---|---|
| **Optional `standardSite` on `External`** | It is still a link card, so the widgets, the watch, Explore thumbnails, content warnings and quote posts with media keep working untouched | One more nullable field |
| New `EmbedUi` variants | Separate types | Every `when` over embeds changes, for the same result in most of them |

## Design

### Data

```kotlin
data class External(
    …,                                    // unchanged
    val standardSite: StandardSiteUi? = null,
)

sealed interface StandardSiteUi {
    data class Article(
        val publishedAt: Instant?,
        val readingMinutes: Int?,
        val publication: PublicationUi?,
    ) : StandardSiteUi

    data class Publication(val publication: PublicationUi) : StandardSiteUi
}

data class PublicationUi(
    val uri: String,                      // the site, https://…
    val domain: String,
    val name: String,
    val iconUrl: String?,
    val subscriberCount: Long?,
)
```

`QuotedEmbedUi.External` gets the same field. `nubecita-xm0r.3` adds the record
address and the viewer's subscription when it needs them.

The mapper reads `ExternalView.data`, which is already in atproto-kotlin 11.0.0:

| `data` | Result |
|---|---|
| `viewArticle` | `Article` |
| `viewArticlePublication` | `Publication` |
| absent, gallery, livestream, unknown | `null`: the plain link card |

A GIF link stays a GIF whatever `data` says.

The link, title, summary and picture keep coming from the post itself, as today.
The article's own picture is used only when the post has none. The post's link
matters because someone can share a link to a quoted passage of an article.

No SDK change and no database migration: the feed cache stores the post as the
server sent it.

### What real cards contain

Measured on 53 article cards from 14 accounts that write about or publish with
standard.site. That is not a random sample.

| Detail | Present | When missing |
|---|---|---|
| Publication, date | 53 | Leave that part out |
| Publication icon | 36 | The first letter of its name, on `surfaceContainerHighest` |
| Picture on the article record | 27 | Not needed: the post's own picture comes first (24 cards had only that) |
| Reading time | 22 | Leave it out |
| Subscriber count above zero | 51 | Leave it out |

Another 6 posts linked to standard.site records but had no `data`. They keep the
plain link card.

### Article card

- Picture, title and summary as in `PostCardExternalEmbed` today.
- Then "Dec 21 · 5 min read". The year is added when it isn't the current one.
- A divider, then the publication row: icon (32dp), name, and
  "address · 630 subscribers".
- The globe row is dropped, because the publication row shows the address. If the
  article is on a different host from the publication, the globe row stays, so the
  card always shows where the link goes.
- With no publication, the card is a plain link card plus the date line.

### Publication card

The same row with a 40dp icon, then up to two lines of description. No cover
picture. The whole card opens the publication.

### Both

- **Colours:** ours, not the publication's theme. The card is `surfaceContainerLow`,
  the recessed-inset role.
- **Taps:** the article part opens the article and the row opens the publication,
  both through `onExternalEmbedTap`, so in the in-app browser tab. The row is at
  least 48dp tall. It is not a link if its address isn't `http` or `https`.
- **In a quoted post:** no taps of its own. A tap opens the quoted post, as today.
- **Accessibility:** two stops for a screen reader and the keyboard, each with a
  focus ring: the article, then the publication.
- **Content warnings:** a covered post covers the picture only, as today.
- **Long text:** name and address are one line each. If the address and the count
  don't both fit, the whole ` · 630 subscribers` part is dropped, separator
  included. It is never cut short: no `fieldnotes.example ·…`, as the Subscribe
  mockup shows. Only an address too long on its own ends in an ellipsis. This will
  be common once the Subscribe button takes its space.

## Known limit

A publication can put its own content labels on an article. Nubecita ignores
labels on links today and will after this change. Labels on the post still apply.

## Testing

- **Mapper:** article, publication, each missing detail, no `data`, gallery and
  livestream, GIF, different host, a non-web address, quoted post, quote with media.
- **Cache:** an article post survives being stored and read back.
- **Screenshots, light and dark:** full article, minimal article, publication,
  long names, count dropped for space, article in a quoted post. Existing link card
  baselines must not change.
- **Touch:** each part opens its own address; neither does in a quoted post.
- **Bench fixtures:** one article post and one publication post in Discover.
- **Device:** bench build on a phone and an unfolded foldable, plus one real
  article post on a production build.

New strings, in English, Spanish and Portuguese: reading time, subscriber count,
and the screen reader label for the publication row.

No new analytics event.

## Shipping

The repo rule is that an epic's PRs land together, so a feature cuts one release.
Proposed exception: **ship these cards in their own PR**. They are useful without
the button, and the button waits for an atproto-kotlin release
(`nubecita-xm0r.2`). The epic then cuts two releases, or three with the composer work.
