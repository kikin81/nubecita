#!/usr/bin/env python3
"""Generates the bench flavor's wire-format XRPC fixtures.

The bench build runs the production repositories for the feed, post threads and
profiles against a Ktor `MockEngine` (`BenchXrpcMockHandler` in `:core:auth`),
which answers each request with a file from
`core/auth/src/bench/assets/xrpc/`. This script writes those files.

Sources:

- `core/feed-cache/src/bench/assets/{timeline,discover}.json` and
  `feature/profile/impl/src/bench/assets/profile.json`. They mirror the
  `:data:models` property names, which the production repositories cannot read
  (they decode atproto lexicon types), so each post is converted to a
  `postView` / `feedViewPost`.
- The threads, profiles and records defined in this file: the gallery thread,
  the numbered author thread, the foreign-language thread, and the
  conversation generated under every other post.

Rich text is derived from the post text: `#tags`, `@handles` of fixture authors
and `https://` links become facets with UTF-8 byte offsets.

Usage, from anywhere in the repository:

    python3 scripts/benchmark/bench_fixtures_to_wire.py           # regenerate
    python3 scripts/benchmark/bench_fixtures_to_wire.py --check   # fail on drift

Regenerate after editing a source fixture or this script, and commit the
output. `--check` is what the `bench-wire-fixtures` pre-commit hook runs.

Two sets are written. The default set, above, is what benchmarks and journeys
run against. The marketing set (`core/auth/src/bench/assets/xrpc-marketing/`)
is what the Play Store captures show; its content is defined in
`bench_marketing_content.py`, next to this script, and shares nothing with the
default set, so editing it never changes a benchmark's input.

A third, partial set (`core/auth/src/bench/assets/xrpc-guest/`) is what the
bench `guest` scenario reads while signed out: the public responses that differ
for a reader with no session. It holds only those files; every other request
falls back to the default set.
"""

import argparse
import filecmp
import fractions
import json
import pathlib
import re
import shutil
import sys
import tempfile
import types

ROOT = pathlib.Path(__file__).resolve().parents[2]
TIMELINE = ROOT / "core/feed-cache/src/bench/assets/timeline.json"
DISCOVER = ROOT / "core/feed-cache/src/bench/assets/discover.json"
PROFILE = ROOT / "feature/profile/impl/src/bench/assets/profile.json"
OUT = ROOT / "core/auth/src/bench/assets/xrpc"
GUEST_OUT = ROOT / "core/auth/src/bench/assets/xrpc-guest"

VIEWER_DID = "did:plc:benchnubecita0000000000000"
DISCOVER_RKEY = "whats-hot"
START_CURSOR = "bench-start-cursor-0001"
ASSET = "file:///android_asset/img"

CONTENT_WARNING_LABELS = {
    "ADULT_CONTENT": "porn",
    "SEXUALLY_SUGGESTIVE": "sexual",
    "GRAPHIC_MEDIA": "graphic-media",
    "NON_SEXUAL_NUDITY": "nudity",
}

# ---------------------------------------------------------------------------
# Rich text
# ---------------------------------------------------------------------------

# Same pattern as the bench `BenchTimelineMapper`, so both readers of a fixture
# post agree on its hashtags.
TAG_RE = re.compile(r"(?:^|\s)#(\w+)")
MENTION_RE = re.compile(r"(?:^|\s)@([A-Za-z0-9][A-Za-z0-9.-]*\.[A-Za-z]{2,})")
LINK_RE = re.compile(r"https?://[^\s]+")

HANDLE_TO_DID = {}


def byte_len(text):
    return len(text.encode("utf-8"))


def facets_for(text):
    """Facets for the tags, known mentions and links in `text`, in text order."""
    found = []
    for match in TAG_RE.finditer(text):
        start, end = match.start(1) - 1, match.end(1)
        found.append((start, end, {"$type": "app.bsky.richtext.facet#tag", "tag": match.group(1)}))
    for match in MENTION_RE.finditer(text):
        did = HANDLE_TO_DID.get(match.group(1).lower())
        if did:
            found.append((match.start(1) - 1, match.end(1), {"$type": "app.bsky.richtext.facet#mention", "did": did}))
    for match in LINK_RE.finditer(text):
        uri = match.group(0).rstrip(".,;:!?)")
        found.append((match.start(), match.start() + len(uri), {"$type": "app.bsky.richtext.facet#link", "uri": uri}))
    return [
        {"index": {"byteStart": byte_len(text[:start]), "byteEnd": byte_len(text[:end])}, "features": [feature]}
        for start, end, feature in sorted(found, key=lambda f: f[0])
    ]


# ---------------------------------------------------------------------------
# Views
# ---------------------------------------------------------------------------


def aspect(ratio, required=False):
    """A float aspect ratio as the smallest width/height pair that reproduces it."""
    if not ratio or ratio <= 0:
        return {"width": 1, "height": 1} if required else None
    exact = fractions.Fraction(ratio).limit_denominator(100)
    return {"width": exact.numerator, "height": exact.denominator}


def drop_none(obj):
    return {k: v for k, v in obj.items() if v is not None}


def rkey_of(uri):
    return uri.rsplit("/", 1)[1]


def slug(text):
    return re.sub(r"[^a-z0-9]", "", text.lower())


# Accounts with a live status (`app.bsky.actor.status`), by handle. One is live
# and the rest are not, each for a different reason, so a bench build shows the
# live mark and every way the app withholds it:
#
#   carmen.codes       live                              mark, card, Report (it has a CID)
#   nova.astro         live, first in Discover           what a guest sees
#   bob.dev            expired in 2020                   no mark; the avatar opens the profile
#   elena.draws        disabled by moderation            no mark
#   alice.bsky.social  links to a site not on the list   no mark
#
# Bob's still says `isActive`, as a response cached before the stream ended
# does, so it is the app's own clock check that hides it. BenchLiveStatusFixturesTest
# (`:core:feed-cache`) pins this table and the `live_status` journey reads it.
# Only the default set has them: the store captures show no live mark.
LIVE_STATUSES = {
    "carmen.codes": {
        "link": "https://stream.place/carmen.codes",
        "title": "Shape morphing in Compose, from scratch",
        "description": "Building an eight-lobe burst and morphing it, live.",
        "thumb": f"{ASSET}/posts/video-poster-1.jpg",
        "expiresAt": "2099-01-01T00:00:00.000Z",
        "cid": "bafyreibenchlivestatuscarmen000000000000000000000000000001",
    },
    "nova.astro": {
        "link": "https://www.twitch.tv/novaastro",
        "title": "Tracking the Geminids from the back yard",
        "description": "Meteor watch, all night.",
        "thumb": f"{ASSET}/posts/video-poster-2.jpg",
        "expiresAt": "2099-01-01T00:00:00.000Z",
        "cid": "bafyreibenchlivestatusnova00000000000000000000000000000001",
    },
    "bob.dev": {
        "link": "https://www.twitch.tv/bobdev",
        "title": "Friday refactoring stream",
        "expiresAt": "2020-01-01T00:00:00.000Z",
    },
    "elena.draws": {
        "link": "https://www.youtube.com/watch?v=bench",
        "title": "Inking a harbour, start to finish",
        "expiresAt": "2099-01-01T00:00:00.000Z",
        "isDisabled": True,
    },
    "alice.bsky.social": {
        "link": "https://example.com/live",
        "title": "Office hours",
        "expiresAt": "2099-01-01T00:00:00.000Z",
    },
}

# The statuses of the set being generated: `generate` fills it from the content.
ACTIVE_LIVE_STATUSES = {}


def status_view(author):
    """`app.bsky.actor.defs#statusView` for an author with a live status, else None."""
    spec = ACTIVE_LIVE_STATUSES.get(author["handle"])
    if spec is None:
        return None
    external = {"uri": spec["link"], "title": spec["title"], "description": spec.get("description") or ""}
    return drop_none(
        {
            "uri": f"at://{author['did']}/app.bsky.actor.status/self",
            "cid": spec.get("cid"),
            "status": "app.bsky.actor.status#live",
            "record": {
                "$type": "app.bsky.actor.status",
                "status": "app.bsky.actor.status#live",
                "embed": {"$type": "app.bsky.embed.external", "external": external},
                "durationMinutes": 120,
                "createdAt": "2019-12-31T22:00:00.000Z",
            },
            "embed": {"$type": "app.bsky.embed.external#view", "external": drop_none({**external, "thumb": spec.get("thumb")})},
            "expiresAt": spec["expiresAt"],
            "isActive": True,
            "isDisabled": spec.get("isDisabled"),
        }
    )


def author_view(author, viewer=None):
    viewer = viewer or {}
    return drop_none(
        {
            "did": author["did"],
            "handle": author["handle"],
            "displayName": author.get("displayName"),
            "avatar": author.get("avatarUrl"),
            "viewer": drop_none(
                {
                    "muted": viewer.get("isAuthorMutedByViewer", False),
                    "blockedBy": viewer.get("isAuthorBlockingViewer", False),
                    "blocking": f"at://{VIEWER_DID}/app.bsky.graph.block/benchblock" if viewer.get("isAuthorBlockedByViewer") else None,
                    "following": f"at://{VIEWER_DID}/app.bsky.graph.follow/benchfollow" if viewer.get("isFollowingAuthor") else None,
                }
            ),
            "labels": [],
            "createdAt": "2024-01-01T00:00:00.000Z",
            "status": status_view(author),
        }
    )


def images_view(items):
    return {
        "$type": "app.bsky.embed.images#view",
        "images": [
            drop_none(
                {
                    "thumb": item.get("thumbUrl") or item["fullsizeUrl"],
                    "fullsize": item["fullsizeUrl"],
                    "alt": item.get("altText") or "",
                    "aspectRatio": aspect(item.get("aspectRatio")),
                }
            )
            for item in items
        ],
    }


def record_view(quoted):
    """`app.bsky.embed.record#view` for a quoted post (a full fixture post)."""
    media = embed_view(quoted.get("embed"))
    stats = quoted.get("stats") or {}
    return {
        "$type": "app.bsky.embed.record#view",
        "record": drop_none(
            {
                "$type": "app.bsky.embed.record#viewRecord",
                "uri": quoted["id"],
                "cid": quoted["cid"],
                "author": author_view(quoted["author"]),
                "value": post_record(quoted),
                "labels": [],
                "replyCount": stats.get("replyCount", 0),
                "repostCount": stats.get("repostCount", 0),
                "likeCount": stats.get("likeCount", 0),
                "quoteCount": stats.get("quoteCount", 0),
                "embeds": [media] if media else None,
                "indexedAt": quoted["createdAt"],
            }
        ),
    }


def record_card_view(embed):
    """`app.bsky.embed.record#view` for a record that is not a post: a list, a feed or a starter pack."""
    kind = embed["kind"]
    common = {
        "uri": embed["uri"],
        "cid": "bafyreibenchcard" + slug(embed["uri"])[-24:],
        "creator": author_view(embed["creator"]),
        "indexedAt": "2026-05-01T00:00:00.000Z",
        "labels": [],
    }
    described = {"avatar": embed.get("avatarUrl"), "description": embed.get("description")}
    if kind in ("List", "ModerationList"):
        purpose = "modlist" if kind == "ModerationList" else "curatelist"
        record = {"$type": "app.bsky.graph.defs#listView", "name": embed["name"], "purpose": f"app.bsky.graph.defs#{purpose}", **described}
    elif kind == "Feed":
        record = {"$type": "app.bsky.feed.defs#generatorView", "did": "did:web:feeds.bench", "displayName": embed["name"], **described}
    elif kind == "StarterPack":
        # The basic view carries the name and description only in the pack's record.
        pack = {"$type": "app.bsky.graph.starterpack", "name": embed["name"], "description": embed.get("description")}
        record = {"$type": "app.bsky.graph.defs#starterPackViewBasic", "record": drop_none(pack)}
    else:
        raise ValueError(f"unknown record card kind: {kind}")
    return {"$type": "app.bsky.embed.record#view", "record": drop_none({**record, **common})}


def standard_site_view(embed):
    """The `data` of `app.bsky.embed.external#view`: a standard.site article, or a publication."""
    site = embed["standardSite"]

    def publication_view(publication):
        # The viewer and the publication's record are what a card needs to offer Subscribe.
        subscription = publication.get("subscription")
        return drop_none(
            {
                "$type": "app.bsky.embed.external#viewArticlePublication",
                "uri": publication["uri"],
                "title": publication["name"],
                "description": publication.get("description") or "",
                "logo": publication.get("iconUrl"),
                "subscriptionCount": publication.get("subscriberCount"),
                "subscribers": [author_view(subscriber) for subscriber in publication.get("subscribers", [])] or None,
                "providerId": publication.get("platform"),
                "associatedRefs": [{"uri": subscription["publicationUri"], "cid": "bafyreibenchpublication"}] if subscription else None,
                "viewer": drop_none({"subscription": subscription.get("recordUri")}) if subscription else None,
            }
        )

    if site["type"] == "Publication":
        return publication_view(site["publication"])
    if site["type"] == "Article":
        return drop_none(
            {
                "$type": "app.bsky.embed.external#viewArticle",
                "uri": embed["uri"],
                "title": embed.get("title") or "",
                "description": embed.get("description") or "",
                "createdAt": site.get("publishedAt"),
                "readingTime": site.get("readingMinutes"),
                "publisher": publication_view(site["publication"]) if site.get("publication") else None,
            }
        )
    raise ValueError(f"unknown standard.site kind: {site['type']}")


def embed_view(embed):
    kind = (embed or {}).get("type", "Empty")
    if kind == "Images":
        return images_view(embed.get("items") or [])
    if kind == "Gallery":
        return {
            "$type": "app.bsky.embed.gallery#view",
            "items": [
                {
                    "$type": "app.bsky.embed.gallery#viewImage",
                    "thumbnail": item.get("thumbUrl") or item["fullsizeUrl"],
                    "fullsize": item["fullsizeUrl"],
                    "alt": item.get("altText") or "",
                    "aspectRatio": aspect(item.get("aspectRatio"), required=True),
                }
                for item in embed.get("items") or []
            ],
        }
    if kind == "Video":
        return drop_none(
            {
                "$type": "app.bsky.embed.video#view",
                "cid": "bafkreibenchvideo" + slug(embed["playlistUrl"])[-24:],
                "playlist": embed["playlistUrl"],
                "thumbnail": embed.get("posterUrl"),
                "alt": embed.get("altText"),
                "aspectRatio": aspect(embed.get("aspectRatio")),
            }
        )
    if kind == "External":
        view = {
            "$type": "app.bsky.embed.external#view",
            "external": drop_none(
                {
                    "uri": embed["uri"],
                    "title": embed.get("title") or "",
                    "description": embed.get("description") or "",
                    "thumb": embed.get("thumbUrl"),
                }
            ),
        }
        if embed.get("standardSite"):
            view["data"] = standard_site_view(embed)
        return view
    if kind == "Gif":
        # Production recognises a GIF by its external URI (a `.gif` suffix
        # qualifies), so this still maps to a GIF embed. The fixture's explicit
        # aspect ratio has no wire field.
        return {
            "$type": "app.bsky.embed.external#view",
            "external": drop_none(
                {
                    "uri": embed["gifUrl"],
                    "title": embed.get("altText") or embed.get("title") or "",
                    "description": embed.get("description") or "",
                    "thumb": embed.get("thumbUrl"),
                }
            ),
        }
    if kind == "Record":
        return record_view(embed["quoted"])
    if kind == "RecordCard":
        return record_card_view(embed)
    if kind == "RecordWithMedia":
        return {
            "$type": "app.bsky.embed.recordWithMedia#view",
            "record": {k: v for k, v in record_view(embed["quoted"]).items() if k != "$type"},
            "media": images_view(embed.get("items") or []),
        }
    return None


def strong_ref(post):
    return {"uri": post["id"], "cid": post["cid"]}


def post_record(post, reply=None):
    text = post["text"]
    return drop_none(
        {
            "$type": "app.bsky.feed.post",
            "text": text,
            "createdAt": post["createdAt"],
            "langs": post.get("langs") or None,
            "facets": facets_for(text) or None,
            "reply": reply,
        }
    )


def post_view(post, reply=None):
    """reply: {"root": strongRef, "parent": strongRef} for the record, or None."""
    viewer = post.get("viewer") or {}
    stats = post.get("stats") or {}
    embed = post.get("embed") or {}
    labels = []
    label = CONTENT_WARNING_LABELS.get(embed.get("contentWarning"))
    if label:
        labels.append({"src": post["author"]["did"], "uri": post["id"], "cid": post["cid"], "val": label, "cts": post["createdAt"]})
    return drop_none(
        {
            "uri": post["id"],
            "cid": post["cid"],
            "author": author_view(post["author"], viewer),
            "record": post_record(post, reply),
            "embed": embed_view(embed),
            "replyCount": stats.get("replyCount", 0),
            "repostCount": stats.get("repostCount", 0),
            "likeCount": stats.get("likeCount", 0),
            "quoteCount": stats.get("quoteCount", 0),
            "indexedAt": post["createdAt"],
            "viewer": drop_none(
                {
                    "like": viewer.get("likeUri") or (f"at://{VIEWER_DID}/app.bsky.feed.like/benchlike" if viewer.get("isLikedByViewer") else None),
                    "repost": viewer.get("repostUri") or (f"at://{VIEWER_DID}/app.bsky.feed.repost/benchrepost" if viewer.get("isRepostedByViewer") else None),
                    "bookmarked": True if viewer.get("isBookmarkedByViewer") else None,
                    "threadMuted": viewer.get("isThreadMuted", False),
                    "pinned": True if viewer.get("isPinned") else None,
                }
            ),
            "labels": labels,
        }
    )


# ---------------------------------------------------------------------------
# Feeds
# ---------------------------------------------------------------------------

POSTS_BY_URI = {}


def reply_refs(post, root=None, parent=None):
    """The record's reply refs: from the cluster the post sits in, else from its thread root."""
    if root and parent:
        return {"root": strong_ref(root), "parent": strong_ref(parent)}
    root_uri = post.get("threadRootUri")
    if not root_uri:
        return None
    known_root = POSTS_BY_URI.get(root_uri)
    root_ref = strong_ref(known_root) if known_root else {"uri": root_uri, "cid": "bafyreibenchthreadroot"}
    # In an author thread, post n replies to post n - 1.
    index = post.get("threadIndex")
    previous = POSTS_BY_URI.get(re.sub(r"\d+$", str(index - 1), post["id"])) if index and index > 2 else None
    return {"root": root_ref, "parent": strong_ref(previous) if previous else root_ref}


def feed_view_post(item):
    post = item["post"]
    root, parent = item.get("root"), item.get("parent")
    is_cluster = item.get("type") == "ReplyCluster" and root and parent
    out = {"post": post_view(post, reply_refs(post, root, parent) if is_cluster else reply_refs(post))}
    if is_cluster:
        typed = {"$type": "app.bsky.feed.defs#postView"}
        parent_refs = reply_refs(parent, root, root) if parent["id"] != root["id"] else reply_refs(parent)
        reply = {"root": {**typed, **post_view(root, reply_refs(root))}, "parent": {**typed, **post_view(parent, parent_refs)}}
        if item.get("hasEllipsis"):
            # hasEllipsis = the parent is itself a reply to someone further up.
            reply["grandparentAuthor"] = author_view(root["author"])
        out["reply"] = reply
    if post.get("repostedBy"):
        name = post["repostedBy"]
        out["reason"] = {
            "$type": "app.bsky.feed.defs#reasonRepost",
            "by": {"did": f"did:plc:benchreposter{slug(name)}"[:32], "handle": f"{slug(name)}.bsky.social", "displayName": name, "labels": []},
            "indexedAt": post["createdAt"],
        }
    # "Post n of m" in an author thread is the server's count, never derived.
    if post.get("threadIndex") and post.get("threadCount"):
        out["opThreadPostIndex"] = post["threadIndex"]
        out["opThreadPostCount"] = post["threadCount"]
    return out


def all_posts(items):
    for item in items:
        for key in ("post", "root", "parent"):
            if item.get(key):
                yield item[key]


# ---------------------------------------------------------------------------
# Fixture posts that only exist here (they used to be Kotlin fakes)
# ---------------------------------------------------------------------------


def person(did_suffix, handle, display_name, avatar):
    return {"did": f"did:plc:{did_suffix}", "handle": handle, "displayName": display_name, "avatarUrl": f"{ASSET}/avatars/{avatar}"}


JESS = person("benchjess", "jess.trails", "Jessica Elena", "elena.jpg")
GABE = person("benchgabe", "gabe.climbs", "Gabe", "gabe.jpg")
CARMEN = person("benchcarmen", "carmen.alpine", "Carmen", "carmen.jpg")
DANA = person("benchdana", "dana.peaks", "Dana", "carmen.jpg")
THREAD_AUTHOR = person("carmen0000000000000000000", "carmen.codes", "Carmen Ortiz", "carmen.jpg")
DIEGO = person("benchdiego", "diego.outdoors", "Diego Ramos", "diego.jpg")
BOB = person("bob0000000000000000000000", "bob.dev", "Bob Iglesias", "bob.jpg")
ALICE = person("alice000000000000000000", "alice.bsky.social", "Alice Chen", "alice.jpg")


# Older timeline pages, past the first. The first page is the source fixture
# and stays as it is, so the benchmarks and journeys that read it don't move;
# these give the bench build something to append, so a feed reload, an append
# and the place a reader returns to can be exercised offline. Each post says
# its number, so a journey can tell exactly which row is on screen.
OLDER_PAGE_SIZE = 25
OLDER_PAGE_COUNT = 3
OLDER_AUTHORS = (ALICE, BOB, DIEGO, CARMEN, GABE, JESS, DANA)
OLDER_TOPICS = (
    "Coffee first, then the trail.",
    "Rain all morning, so the shelf finally got built.",
    "Swapped the bike tyres for something with more grip.",
    "Reading on the train again, which is the whole point of the train.",
    "Tried the new bakery. The sourdough is worth the queue.",
)


def older_timeline_pages():
    """The pages after the first, oldest last, each numbered on from the first page's 49 posts."""
    pages = []
    for page in range(OLDER_PAGE_COUNT):
        items = []
        for index in range(OLDER_PAGE_SIZE):
            n = 50 + page * OLDER_PAGE_SIZE + index
            # Below the first page's oldest post (2026-05-26T08:03Z), ten minutes apart.
            minutes = 7 * 60 + 50 - (n - 50) * 10
            day, minutes = (26, minutes) if minutes >= 0 else (25, minutes + 24 * 60)
            created = f"2026-05-{day:02d}T{minutes // 60:02d}:{minutes % 60:02d}:00Z"
            post = text_post(
                OLDER_AUTHORS[n % len(OLDER_AUTHORS)],
                f"3kolder{n:04d}",
                f"bafyreibencholder{n:04d}".ljust(59, "0"),
                created,
                f"Timeline post #{n}. {OLDER_TOPICS[n % len(OLDER_TOPICS)]}",
                stats=(0, n % 3, n % 7),
            )
            items.append({"type": "Single", "post": post})
        pages.append(items)
    return pages


def image(name, alt, ratio):
    return {"fullsizeUrl": f"{ASSET}/posts/{name}", "thumbUrl": f"{ASSET}/posts/{name}", "altText": alt, "aspectRatio": ratio}


def text_post(author, rkey, cid, created_at, text, stats=(0, 0, 0), embed=None, langs=None, viewer=None):
    return drop_none(
        {
            "id": f"at://{author['did']}/app.bsky.feed.post/{rkey}",
            "cid": cid,
            "author": author,
            "createdAt": created_at,
            "text": text,
            "embed": embed or {"type": "Empty"},
            "stats": {"replyCount": stats[0], "repostCount": stats[1], "likeCount": stats[2]},
            "viewer": viewer or {},
            "langs": langs,
        }
    )


def bench_cid(author):
    return "bafyreibench" + author["did"].removeprefix("did:plc:") + "0" * 38


# The post-detail thread most surfaces open: the marketing capture deep-links
# to it, and its replies carry their own media and a quoted post with media.
GALLERY_POST = text_post(
    JESS,
    "ridgewalk2357",
    "bafyreijess00000000000000000000000000000000000000000001",
    "2026-06-02T09:30:00Z",
    "three days on the ridge — first light on the crux pitch, the long walk in, and the topo that got us there.",
    stats=(2, 12, 88),
    embed={
        "type": "Images",
        "items": [
            image("ridge-overlook.jpg", "Sunrise over the ridge crest.", 1.5),
            image("ridge-trail.jpg", "The trail switchbacking up to the crux.", 0.75),
            image("ridge-flower.jpg", "Alpine flowers at the saddle.", 1.0),
            image("topo-map.jpg", "Topographic map with the route traced in red.", 4 / 3),
        ],
    },
)
QUOTED_IMAGE_POST = text_post(
    DANA,
    "quotedshot",
    "bafyreidana00000000000000000000000000000000000000000001",
    "2026-06-02T08:00:00Z",
    "reposting last spring's traverse — same saddle, different light.",
    stats=(0, 3, 20),
    embed={"type": "Images", "items": [image("ridge-flower.jpg", "Alpine flowers at the saddle.", 1.0)]},
)
GALLERY_REPLIES = [
    text_post(
        GABE,
        "reply1",
        bench_cid(GABE),
        "2026-06-02T10:05:00Z",
        "that second frame is unreal. what time did you start the approach? here's mine:",
        stats=(0, 0, 6),
        embed={"type": "Images", "items": [image("ridge-trail.jpg", "My approach shot at first light.", 0.75)]},
    ),
    text_post(
        CARMEN,
        "reply2",
        bench_cid(CARMEN),
        "2026-06-02T10:40:00Z",
        "saving the topo. been eyeing this line all season — reminds me of this:",
        stats=(0, 1, 14),
        embed={"type": "Record", "quoted": QUOTED_IMAGE_POST},
    ),
]
# Below the fold at scroll 0, so the thread is tall enough to scroll the focus
# card under the app bar. The mentions, link and tags are in these rather than
# in the replies above so the top of the thread reads as it always has.
GALLERY_FILLERS = [
    text_post(author, f"filler{index + 1}", bench_cid(author), f"2026-06-02T11:{(index + 1) * 5:02d}:00Z", body, stats=(0, 0, index + 1))
    for index, (body, author) in enumerate(
        [
            ("the topo is the real gift here, thank you", DANA),
            ("how long was the approach in total? @jess.trails", GABE),
            ("adding this to the list for september #alpine #ridgewalk", CARMEN),
            ("that alpine flower shot though", DANA),
            ("did you bivvy at the saddle or push through? route notes: https://nubecita.app/routes/ridge", GABE),
            ("saving all four of these", CARMEN),
        ]
    )
]

AUTHOR_THREAD_LENGTH = 5
AUTHOR_THREAD_BELOW_FOCUS = 2
_THREAD_BODIES = [
    "a thread on what a week of profiling on a five-year-old phone taught me. short version: the slow parts were never where I guessed.",
    "first surprise: startup. I was sure it was the database. it was a font being read from disk on the main thread, every single launch.",
    "second: scrolling. the list itself was fine. one card measured its text twice per frame, and that alone cost us the frame budget.",
    "third: images. decoding at full size and letting the view scale them down is free on a new phone and ruinous on an old one.",
    "so the habit I'm keeping: one slow device on the desk, used every day. it finds in ten seconds what a trace takes an hour to show.",
]
_THREAD_STATS = list(zip([4, 1, 3, 1, 2], [9, 2, 3, 1, 4], [88, 31, 40, 27, 52]))
AUTHOR_THREAD = [
    {
        **text_post(THREAD_AUTHOR, f"benchthread{i + 1}", f"bafyreibenchthread{i + 1}", f"2026-05-26T08:0{i + 1}:00Z", body, stats=_THREAD_STATS[i], viewer={"isFollowingAuthor": True}),
        "threadIndex": i + 1,
        "threadCount": AUTHOR_THREAD_LENGTH,
    }
    for i, body in enumerate(_THREAD_BODIES)
]


def _thread_reply(author, rkey, body):
    return text_post(author, rkey, f"bafyreibench{rkey}", "2026-05-26T08:30:00Z", body, stats=(0, 0, 3))


AUTHOR_THREAD_REPLIES = [
    _thread_reply(DIEGO, "benchthreadreply1", "the font one gets everyone. we shipped that exact bug twice."),
    _thread_reply(person("benchgabe", "gabe.climbs", "Gabe Moreno", "gabe.jpg"), "benchthreadreply2", "which phone? asking for a drawer full of old ones."),
]
AUTHOR_THREAD_OTHER_REPLIES = [
    _thread_reply(BOB, "benchthreadother1", "counterpoint: a trace never lies about where the time went."),
    _thread_reply(ALICE, "benchthreadother2", "bookmarking this for the next perf week."),
]

TOKYO_RKEY = "3klang0002"
# "No aspect ratio in the record" in `FakeVideoFeedSource` (`:core:video-feed`).
SECOND_VIDEO_RKEY = "vid-4-lyra"


def _foreign_reply(did_suffix, handle, display_name, avatar, rkey, text, lang):
    author = person(did_suffix, handle, display_name, avatar)
    return text_post(author, rkey, "bafyrei" + did_suffix[-8:] + "0" * 41, "2026-05-26T13:00:00Z", text, stats=(0, 1, 4), langs=[lang])


# Replies in a language the reader can put on the auto-translate list
# (Japanese), one they have not (German) and their own (English).
TOKYO_REPLIES = [
    _foreign_reply("lang00000000000000000010", "kaito.bsky.social", "カイト", "diego.jpg", "3ktokyo0001", "大阪も同じです。今日は一日中エアコンの前から動けませんでした。", "ja"),
    _foreign_reply("lang00000000000000000011", "lena.bsky.social", "Lena", "bob.jpg", "3ktokyo0002", "In Berlin regnet es seit drei Tagen. Ich würde gerne tauschen!", "de"),
    _foreign_reply("lang00000000000000000012", "sam.bsky.social", "Sam", "alice.jpg", "3ktokyo0003", "Stay cool out there! It's been a mild week here.", "en"),
    _foreign_reply("lang00000000000000000013", "yui.bsky.social", "ユイ", "carmen.jpg", "3ktokyo0004", "麦茶を冷やしておくのがおすすめです。\n塩分も少し取ってくださいね。", "ja"),
]

# ---------------------------------------------------------------------------
# Threads
# ---------------------------------------------------------------------------


def thread_item(post, depth, reply=None, more_replies=0, op_thread=False):
    value = {
        "$type": "app.bsky.unspecced.defs#threadItemPost",
        "post": post_view(post, reply),
        "moreParents": False,
        "moreReplies": more_replies,
        "opThread": op_thread,
        "hiddenByThreadgate": False,
        "mutedByViewer": False,
    }
    if post.get("threadIndex") and post.get("threadCount"):
        value["opThreadPostIndex"] = post["threadIndex"]
        value["opThreadPostCount"] = post["threadCount"]
    return {"uri": post["id"], "depth": depth, "value": value}


def flat_thread(focus, replies, focus_reply=None, has_other_replies=False):
    """The focus and `replies` directly under it."""
    refs = {"root": focus_reply["root"] if focus_reply else strong_ref(focus), "parent": strong_ref(focus)}
    items = [thread_item(focus, 0, focus_reply)] + [thread_item(reply, 1, refs) for reply in replies]
    return {"thread": items, "hasOtherReplies": has_other_replies}


def author_thread(content, focus_index):
    """The numbered author thread opened at one of its posts, as the server orders it.

    The earlier thread posts sit above the opened one and the later ones
    directly below. At most AUTHOR_THREAD_BELOW_FOCUS of those are returned, the
    cut the server makes on a long thread, so the "more replies" row is
    reachable with five posts; other people's replies follow.
    """
    thread = content.author_thread
    root = strong_ref(thread[0])

    def refs(index):
        return {"root": root, "parent": strong_ref(thread[index - 1])} if index > 0 else None

    items = [thread_item(thread[i], i - focus_index, refs(i), op_thread=True) for i in range(focus_index + 1)]
    below = list(range(focus_index + 1, min(focus_index + 1 + AUTHOR_THREAD_BELOW_FOCUS, len(thread))))
    unshown = len(thread) - (focus_index + 1) - len(below)
    for depth, index in enumerate(below, start=1):
        items.append(thread_item(thread[index], depth, refs(index), more_replies=unshown if index == below[-1] else 0, op_thread=True))
    focus_refs = {"root": root, "parent": strong_ref(thread[focus_index])}
    items += [thread_item(reply, 1, focus_refs) for reply in content.author_thread_replies]
    return {"thread": items, "hasOtherReplies": True}


def author_thread_other_replies(content, focus_index):
    refs = {"root": strong_ref(content.author_thread[0]), "parent": strong_ref(content.author_thread[focus_index])}
    return {"thread": [thread_item(reply, 1, refs) for reply in content.author_thread_other_replies]}


def conversation_thread(content, anchor, ancestors, pool):
    """A generated conversation under `anchor`.

    Replies reuse other fixture posts' authors and text, re-addressed to this
    thread, and between them cover what a real thread does: a mention of the
    anchor's author, the author answering back two levels down, tags, a link, a
    quoted post and a quoted post with media.
    """
    rkey = rkey_of(anchor["id"])
    root_ref = strong_ref(ancestors[0]) if ancestors else strong_ref(anchor)
    items = []
    for index, ancestor in enumerate(ancestors):
        refs = {"root": root_ref, "parent": strong_ref(ancestors[index - 1])} if index > 0 else None
        items.append(thread_item(ancestor, index - len(ancestors), refs))
    items.append(thread_item(anchor, 0, {"root": root_ref, "parent": strong_ref(ancestors[-1])} if ancestors else reply_refs(anchor)))

    sources = [p for p in pool if p["id"] != anchor["id"]]

    def reply(index, parent, text=None, author=None, embed=None):
        source = sources[index % len(sources)]
        author = author or source["author"]
        return {
            "id": f"at://{author['did']}/app.bsky.feed.post/{rkey}-reply{index}",
            "cid": f"bafyreibenchreply{index:02d}{slug(rkey)}",
            "author": author,
            "createdAt": source["createdAt"],
            "text": text if text is not None else source["text"],
            "embed": embed or {"type": "Empty"},
            "stats": source.get("stats") or {},
            "viewer": {},
            "_refs": {"root": root_ref, "parent": strong_ref(parent)},
        }

    def add(post, depth):
        items.append(thread_item(post, depth, post["_refs"]))
        return post

    first = add(reply(0, anchor, text=f"@{anchor['author']['handle']} {sources[0]['text']}"), 1)
    answer = add(reply(1, first, author=anchor["author"]), 2)
    add(reply(2, answer, text=f"{sources[2 % len(sources)]['text']} {content.conversation_tags}"), 3)
    add(reply(3, anchor, text=f"{sources[3 % len(sources)]['text']} {content.conversation_link}"), 1)
    add(reply(4, anchor, embed={"type": "Record", "quoted": content.gallery_post}), 1)
    add(reply(5, anchor, embed={"type": "RecordWithMedia", "quoted": content.quoted_image_post, "items": [image("ridge-trail.jpg", "The trail up to the crux.", 0.75)]}), 1)
    for index in (6, 7, 8):
        add(reply(index, anchor), 1)
    return {"thread": items, "hasOtherReplies": False}


def thread_view_v1(v2):
    """The older `getPostThread` shape for a flat v2 thread: the focus and its direct replies."""
    typed = {"$type": "app.bsky.feed.defs#threadViewPost"}
    focus = next(item for item in v2["thread"] if item["depth"] == 0)
    replies = [item for item in v2["thread"] if item["depth"] == 1]
    return {"thread": {**typed, "post": focus["value"]["post"], "replies": [{**typed, "post": item["value"]["post"], "replies": []} for item in replies]}}


# ---------------------------------------------------------------------------
# Profiles and records
# ---------------------------------------------------------------------------

PINNED_POST = {"uri": f"at://{VIEWER_DID}/app.bsky.feed.post/pinned0000001", "cid": "bafyreibenchpinned00000000000000000000000000000000000001"}
VERIFIER = {"did": "did:plc:benchverifier00000000000000", "handle": "verifier.bsky.social", "displayName": "Bluesky"}
PROFILE_RECORD_CID = "bafyreibenchprofilerecord00000000000000000000000000000001"
LINK_CID = "bafyreibenchlink0000000000000000000000000000000000000000"


def own_profile(header):
    return drop_none(
        {
            "did": header["did"],
            "handle": header["handle"],
            "displayName": header.get("displayName"),
            "description": header.get("bio"),
            "avatar": header.get("avatarUrl"),
            "banner": header.get("bannerUrl"),
            "website": header.get("website"),
            "followersCount": header.get("followersCount", 0),
            "followsCount": header.get("followsCount", 0),
            "postsCount": header.get("postsCount", 0),
            "indexedAt": "2026-06-01T00:00:00.000Z",
            "createdAt": "2026-06-01T00:00:00.000Z",
            "viewer": {"muted": False, "blockedBy": False},
            "labels": [],
            "pinnedPost": PINNED_POST,
            "links": [
                drop_none({"uri": link["uri"], "cid": LINK_CID, "url": link["url"], "title": link.get("title"), "icon": link.get("iconUrl"), "labels": []})
                for link in header.get("links") or []
            ],
            "verification": {
                "verifications": (
                    [{"issuer": VERIFIER["did"], "uri": f"at://{VERIFIER['did']}/app.bsky.graph.verification/benchverify1", "isValid": True, "createdAt": "2026-06-02T00:00:00.000Z"}]
                    if header.get("verifiedBadge") == "verified"
                    else []
                ),
                "verifiedStatus": "valid" if header.get("verifiedBadge") == "verified" else "none",
                "trustedVerifierStatus": "none",
            },
        }
    )


def other_profile(content, author, following):
    """A profile for a fixture author: enough for the header, and a relationship Follow can act on."""
    seed = sum(author["did"].encode("utf-8"))
    return drop_none(
        {
            "did": author["did"],
            "handle": author["handle"],
            "displayName": author.get("displayName"),
            "description": content.bio(author),
            "avatar": author.get("avatarUrl"),
            "followersCount": 120 + seed % 900,
            "followsCount": 40 + seed % 300,
            "postsCount": 12 + seed % 500,
            "indexedAt": "2026-06-01T00:00:00.000Z",
            "createdAt": "2025-03-01T00:00:00.000Z",
            "viewer": drop_none(
                {"muted": False, "blockedBy": False, "following": f"at://{VIEWER_DID}/app.bsky.graph.follow/benchfollow" if following else None}
            ),
            "labels": [],
            "status": status_view(author),
        }
    )


def actor_key(actor):
    """Mirrors BenchXrpcMockHandler's variant key: anything outside [A-Za-z0-9._-] becomes '_'."""
    return re.sub(r"[^A-Za-z0-9._-]", "_", actor)


# ---------------------------------------------------------------------------
# Output
# ---------------------------------------------------------------------------


# The fields of a response a person reads on screen. Identifiers (DIDs, CIDs,
# record keys) are not among them and may say whatever they like.
VISIBLE_KEYS = {"text", "displayName", "description", "handle", "title", "name", "alt"}


def visible_strings(payload):
    """Every (key, string) under a VISIBLE_KEYS key, at any depth."""
    if isinstance(payload, dict):
        for key, value in payload.items():
            if key in VISIBLE_KEYS and isinstance(value, str):
                yield key, value
            else:
                yield from visible_strings(value)
    elif isinstance(payload, list):
        for item in payload:
            yield from visible_strings(item)


# Where a set's canned translations go, inside its own directory. The name is
# not an NSID, so no request can be routed to it.
TRANSLATIONS_FILE = "_translations.json"
# The languages the store listing is captured in.
TRANSLATION_TARGETS = ("en", "es", "pt")


def canned_translations(content, posts):
    """The translation the bench build shows for each foreign-language post.

    The captures must not depend on a downloaded language pack, so the bench
    translator answers from this table instead of running a model. Every post
    that declares a language other than English needs all of
    TRANSLATION_TARGETS, and every entry has to belong to a post: a table that
    drifts from the posts would leave a capture showing the offer instead of
    the translation, which nothing else would notice.
    """
    foreign = {p["text"] for p in posts if p.get("langs") and "en" not in p["langs"]}
    table = content.translations
    problems = [f"no translations for {text!r}" for text in sorted(foreign - table.keys())]
    problems += [f"translations for a text no post has: {text!r}" for text in sorted(table.keys() - foreign)]
    for text, targets in table.items():
        missing = [t for t in TRANSLATION_TARGETS if not targets.get(t)]
        if missing:
            problems.append(f"{text!r} lacks {', '.join(missing)}")
    if problems:
        sys.exit(f"{content.name}: " + "; ".join(problems))
    return {text: {t: table[text][t] for t in TRANSLATION_TARGETS} for text in sorted(table)}


def default_content():
    """The set benchmarks and journeys run against: the source fixtures plus the threads defined above."""

    def bio(author):
        return f"{author.get('displayName') or author['handle']} on the Nubecita bench timeline. #bench https://nubecita.app"

    return types.SimpleNamespace(
        name="default",
        out=OUT,
        timeline=json.loads(TIMELINE.read_text(encoding="utf-8"))["items"],
        discover=json.loads(DISCOVER.read_text(encoding="utf-8"))["items"],
        profile=json.loads(PROFILE.read_text(encoding="utf-8")),
        gallery_post=GALLERY_POST,
        quoted_image_post=QUOTED_IMAGE_POST,
        gallery_replies=GALLERY_REPLIES + GALLERY_FILLERS,
        author_thread=AUTHOR_THREAD,
        author_thread_replies=AUTHOR_THREAD_REPLIES,
        author_thread_other_replies=AUTHOR_THREAD_OTHER_REPLIES,
        foreign_rkey=TOKYO_RKEY,
        foreign_replies=TOKYO_REPLIES,
        # None: replies are drawn from the feed's own text-only posts.
        reply_pool=None,
        conversation_tags="#nubecita #bench",
        conversation_link="https://nubecita.app/changelog",
        bio=bio,
        fallback_person=person("benchfriend00000000000000", "friend.nubecita.app", "Bench Friend", "alice.jpg"),
        # Nothing is off limits here: this set is about the build on purpose.
        forbidden=None,
        # This set translates on the device, as production does.
        translations=None,
        timeline_older=older_timeline_pages(),
        live_statuses=LIVE_STATUSES,
    )


def marketing_content():
    """The set the Play Store captures show. Defined in bench_marketing_content.py."""
    import bench_marketing_content

    return bench_marketing_content.build(sys.modules[__name__])


def generate(out, content):
    POSTS_BY_URI.clear()
    HANDLE_TO_DID.clear()
    ACTIVE_LIVE_STATUSES.clear()
    # A set that declares none (the store captures) gets none.
    ACTIVE_LIVE_STATUSES.update(getattr(content, "live_statuses", None) or {})
    timeline, discover, profile = content.timeline, content.discover, content.profile

    def write(relative, payload):
        if content.forbidden:
            shown = [("translation", t) for per_text in payload.values() for t in per_text.values()] if relative == TRANSLATIONS_FILE else visible_strings(payload)
            for key, value in shown:
                if content.forbidden.search(value):
                    sys.exit(f"{content.name}: {relative} shows {key}={value!r}, which matches {content.forbidden.pattern!r}")
        path = out / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(payload, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")

    older_pages = content.timeline_older
    feed_posts = list(all_posts(timeline)) + [p for page in older_pages for p in all_posts(page)] + list(all_posts(discover))
    profile_posts = profile["posts"] + profile["replies"] + profile["media"]
    local_posts = [
        content.gallery_post,
        content.quoted_image_post,
        *content.gallery_replies,
        *content.author_thread,
        *content.author_thread_replies,
        *content.author_thread_other_replies,
        *content.foreign_replies,
    ]
    every_post = feed_posts + profile_posts + local_posts
    for post in every_post:
        POSTS_BY_URI.setdefault(post["id"], post)
        HANDLE_TO_DID.setdefault(post["author"]["handle"].lower(), post["author"]["did"])
    HANDLE_TO_DID.setdefault(profile["header"]["handle"].lower(), profile["header"]["did"])

    if content.translations is not None:
        write(TRANSLATIONS_FILE, canned_translations(content, every_post))

    # -- feeds ---------------------------------------------------------------
    # startCursor is what production records as the partition's catch-up
    # boundary. Without it a warm-cache cold start has no bounded range to ask
    # for and makes no request at all, which is not what a real launch does.
    timeline_body = {"feed": [feed_view_post(i) for i in timeline], "startCursor": START_CURSOR}
    # Older pages chain by cursor: `getTimeline?cursor=older-<n>` answers from
    # `app.bsky.feed.getTimeline/older-<n>.json`, and the last page has none.
    for number, page in enumerate(older_pages, start=2):
        body = {"feed": [feed_view_post(i) for i in page]}
        if number <= len(older_pages):
            body["cursor"] = f"older-{number + 1}"
        write(f"app.bsky.feed.getTimeline/older-{number}.json", body)
    write("app.bsky.feed.getTimeline.json", {**timeline_body, **({"cursor": "older-2"} if older_pages else {})})
    # The catch-up itself (`getTimeline?since=<startCursor>`): nothing newer.
    write("app.bsky.feed.getTimeline/since.json", {"feed": []})
    write(f"app.bsky.feed.getFeed/{DISCOVER_RKEY}.json", {"feed": [feed_view_post(i) for i in discover]})
    # Any other generator or list shows the timeline rather than an empty feed.
    write("app.bsky.feed.getFeed.json", {"feed": timeline_body["feed"]})
    write("app.bsky.feed.getListFeed.json", {"feed": timeline_body["feed"]})

    # -- threads -------------------------------------------------------------
    gallery = flat_thread(content.gallery_post, content.gallery_replies)
    threads = {rkey_of(content.gallery_post["id"]): gallery}
    for index, post in enumerate(content.author_thread):
        threads[rkey_of(post["id"])] = author_thread(content, index)
        write(f"app.bsky.unspecced.getPostThreadOtherV2/{rkey_of(post['id'])}.json", author_thread_other_replies(content, index))
    foreign = next(p for p in feed_posts if rkey_of(p["id"]) == content.foreign_rkey)
    threads[content.foreign_rkey] = flat_thread(foreign, content.foreign_replies)

    ancestors_of = {}
    for item in timeline + discover:
        if item.get("type") == "ReplyCluster" and item.get("root") and item.get("parent"):
            root, parent = item["root"], item["parent"]
            ancestors_of.setdefault(item["post"]["id"], [root] if parent["id"] == root["id"] else [root, parent])
            if parent["id"] != root["id"]:
                ancestors_of.setdefault(parent["id"], [root])
    # A lone reply in the feed still opens under the post it answers.
    for post in feed_posts:
        root = POSTS_BY_URI.get(post.get("threadRootUri") or "")
        if root and root["id"] != post["id"]:
            ancestors_of.setdefault(post["id"], [root])
    pool = content.reply_pool or [p for p in feed_posts if (p.get("embed") or {}).get("type", "Empty") == "Empty" and not p.get("langs")]
    for post in feed_posts + profile_posts:
        threads.setdefault(rkey_of(post["id"]), conversation_thread(content, post, ancestors_of.get(post["id"], []), pool))
    for rkey, body in threads.items():
        write(f"app.bsky.unspecced.getPostThreadV2/{rkey}.json", body)
    # A post with no thread of its own (search results, the trending video
    # feed) opens the gallery thread.
    write("app.bsky.unspecced.getPostThreadV2.json", gallery)
    write("app.bsky.unspecced.getPostThreadOtherV2.json", {"thread": []})
    # The older thread read: the video comments sheet, and the fallback when
    # the ordered read cannot be used.
    write("app.bsky.feed.getPostThread.json", thread_view_v1(gallery))
    write(f"app.bsky.feed.getPostThread/{content.foreign_rkey}.json", thread_view_v1(threads[content.foreign_rkey]))
    # The trending videos are a bench fake (`FakeVideoFeedSource`), not posts of
    # this set. The default set's second one gets other comments than the first,
    # so a journey can tell whose comments are open after a swipe.
    if content.name == "default":
        write(f"app.bsky.feed.getPostThread/{SECOND_VIDEO_RKEY}.json", thread_view_v1(threads[content.foreign_rkey]))

    # -- profiles ------------------------------------------------------------
    header = profile["header"]
    own = own_profile(header)
    for key in (header["did"], header["handle"]):
        write(f"app.bsky.actor.getProfile/{actor_key(key)}.json", own)
    authors, following = {}, set()
    for post in every_post:
        author = post["author"]
        if author["did"] == header["did"]:
            continue
        authors.setdefault(author["did"], author)
        if (post.get("viewer") or {}).get("isFollowingAuthor"):
            following.add(author["did"])
    for did, author in authors.items():
        body = other_profile(content, author, did in following)
        for key in (did, author["handle"]):
            write(f"app.bsky.actor.getProfile/{actor_key(key)}.json", body)
    # An actor with no fixture (a search result, a chat member) is someone the
    # viewer does not follow yet.
    write("app.bsky.actor.getProfile.json", other_profile(content, content.fallback_person, False))
    write("app.bsky.actor.getProfiles.json", {"profiles": [other_profile(content, VERIFIER, False)]})

    for bench_key, wire_filter in (("posts", "posts_no_replies"), ("replies", "posts_with_replies"), ("media", "posts_with_media")):
        write(f"app.bsky.feed.getAuthorFeed/{wire_filter}.json", {"feed": [{"post": post_view(p)} for p in profile[bench_key]]})
    write("app.bsky.feed.getAuthorFeed.json", {"feed": [{"post": post_view(p)} for p in profile["posts"]]})
    liked = [i for i in timeline if i.get("type") != "ReplyCluster" and not i["post"].get("repostedBy")][6:14]
    write("app.bsky.feed.getActorLikes.json", {"feed": [{"post": post_view(i["post"])} for i in liked]})

    # -- records (the profile editor) ----------------------------------------
    links = header.get("links") or []
    write(
        "com.atproto.repo.getRecord/self.json",
        {
            "uri": f"at://{header['did']}/app.bsky.actor.profile/self",
            "cid": PROFILE_RECORD_CID,
            "value": drop_none(
                {
                    "$type": "app.bsky.actor.profile",
                    "displayName": header.get("displayName"),
                    "description": header.get("bio"),
                    "pinnedPost": PINNED_POST,
                    "links": [{"uri": link["uri"], "cid": LINK_CID} for link in links],
                    "createdAt": "2026-06-01T00:00:00.000Z",
                }
            ),
        },
    )
    for link in links:
        value = drop_none({"$type": "app.bsky.actor.link", "url": link["url"], "title": link.get("title"), "createdAt": "2026-06-01T00:00:00.000Z"})
        write(f"com.atproto.repo.getRecord/{rkey_of(link['uri'])}.json", {"uri": link["uri"], "cid": LINK_CID, "value": value})
    written = {"uri": f"at://{header['did']}/app.bsky.actor.link/benchwrite0001", "cid": LINK_CID, "validationStatus": "valid"}
    write("com.atproto.repo.createRecord.json", written)
    write("com.atproto.repo.putRecord.json", written)
    write("com.atproto.repo.deleteRecord.json", {})
    write(
        "com.atproto.repo.uploadBlob.json",
        {"blob": {"$type": "blob", "ref": {"$link": "bafkreibenchblob000000000000000000000000000000000000000001"}, "mimeType": "image/png", "size": 1024}},
    )
    return {"timeline": len(timeline), "discover": len(discover), "threads": len(threads), "profiles": len(authors) + 1}


# An account that asked not to be shown to signed-out readers (the
# `!no-unauthenticated` label). The public AppView still returns its posts, so
# the guest Discover feed carries one, and a guest must never see it.
QUIET_AUTHOR = person("benchquietharbor00000000", "quiet.harbor", "Quiet Harbor", "bob.jpg")
QUIET_POST = text_post(
    QUIET_AUTHOR,
    "quietharbor0001",
    "bafyreibenchquietharbor000000000000000000000000000000001",
    "2026-06-02T08:15:00Z",
    "Tide tables for the harbour this week, for the people who follow along.",
    stats=(1, 0, 4),
)
GUEST_DISCOVER_INDEX = 1


def without_viewer(value):
    """A response as the public AppView gives it to a caller with no session: no viewer state anywhere."""
    if isinstance(value, dict):
        return {k: without_viewer(v) for k, v in value.items() if k != "viewer"}
    if isinstance(value, list):
        return [without_viewer(v) for v in value]
    return value


def guest_content():
    return types.SimpleNamespace(name="guest", out=GUEST_OUT)


def generate_guest(out, content):
    """The guest overlay: the default Discover feed with no viewer state and the labelled author's post."""
    default = default_content()
    with tempfile.TemporaryDirectory() as tmp:
        # Fills the shared lookups (POSTS_BY_URI, HANDLE_TO_DID) the default set's posts are built from.
        generate(pathlib.Path(tmp), default)
    feed = [feed_view_post(i) for i in default.discover]
    quiet = feed_view_post({"post": QUIET_POST})
    quiet["post"]["author"]["labels"] = [
        {
            "src": QUIET_AUTHOR["did"],
            "uri": f"at://{QUIET_AUTHOR['did']}/app.bsky.actor.profile/self",
            "cid": "bafyreibenchquietharborprofile0000000000000000000000001",
            "val": "!no-unauthenticated",
            "cts": "2024-01-01T00:00:00.000Z",
        }
    ]
    feed.insert(GUEST_DISCOVER_INDEX, quiet)
    path = out / f"app.bsky.feed.getFeed/{DISCOVER_RKEY}.json"
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(without_viewer({"feed": feed}), ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    return {"discover": len(feed)}


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--check", action="store_true", help="fail if the committed fixtures differ from what would be generated")
    args = parser.parse_args()
    contents = [(default_content(), generate), (marketing_content(), generate), (guest_content(), generate_guest)]

    if args.check:
        failed = False
        for content, write in contents:
            out = content.out
            with tempfile.TemporaryDirectory() as tmp:
                fresh = pathlib.Path(tmp) / out.name
                write(fresh, content)
                want = {p.relative_to(fresh) for p in fresh.rglob("*.json")}
                have = {p.relative_to(out) for p in out.rglob("*.json")} if out.exists() else set()
                changed = sorted(p for p in want & have if not filecmp.cmp(fresh / p, out / p, shallow=False))
                drift = [f"missing: {p}" for p in sorted(want - have)] + [f"stale: {p}" for p in sorted(have - want)] + [f"differs: {p}" for p in changed]
            if drift:
                failed = True
                print(f"{out.relative_to(ROOT)} is out of date ({len(drift)} files):", file=sys.stderr)
                print("\n".join("  " + line for line in drift[:20]), file=sys.stderr)
        if failed:
            print("Run: python3 scripts/benchmark/bench_fixtures_to_wire.py", file=sys.stderr)
            return 1
        return 0

    for content, write in contents:
        out = content.out
        if out.exists():
            shutil.rmtree(out)
        counts = write(out, content)
        files = sorted(out.rglob("*.json"))
        print(f"wrote {len(files)} files, {sum(f.stat().st_size for f in files)} bytes, under {out.relative_to(ROOT)}")
        print(", ".join(f"{name}={count}" for name, count in counts.items()))
    return 0


if __name__ == "__main__":
    sys.exit(main())
