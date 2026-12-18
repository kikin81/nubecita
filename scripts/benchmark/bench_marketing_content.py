"""The marketing fixture set: what the Play Store captures show.

`bench_fixtures_to_wire.py` turns this into `core/auth/src/bench/assets/xrpc-marketing/`,
which the bench build serves when it is launched with `--es scenario marketing`.

Rules for this file:

- It reads like a real timeline: people, places, photos, conversations.
  Nothing about the app's own development, the bench build or its fixtures.
- Nothing dated or topical, no claims about ranking, awards or prices, and no
  real people or brands (Play's preview-asset rules).
- Every author has an avatar. Photos come from `app/src/bench/assets/img/`.
- A post in another language declares it (`langs=`) and has an entry in
  `translations` below for every language the listing is captured in. The
  bench build shows that text as the post's translation; nothing is
  translated by a model, so the captures need no language pack and no network.
- The video clips are Blender open movies (CC BY). A post that embeds one
  credits it in its own text, so the credit is in the capture.

The signed-in account here is the same person as `BenchAccountScenario.Marketing`
in `:core:profile` (handle, name, avatar): change both together.
"""

import re
import types


def build(w):
    """`w` is the bench_fixtures_to_wire module: its helpers build the posts."""
    person, text_post, image = w.person, w.text_post, w.image
    asset = w.ASSET

    jess = person("mkjess", "jess.trails", "Jess Moreno", "elena.jpg")
    haruka = person("mkharuka", "haruka.tokyo", "ハルカ", "carmen.jpg")
    amelie = person("mkamelie", "amelie.laurent", "Amélie Laurent", "alice.jpg")
    marcus = person("mkmarcus", "marcus.lee", "Marcus Lee", "bob.jpg")
    daniel = person("mkdaniel", "daniel.costa", "Daniel Costa", "diego.jpg")
    jonas = person("mkjonas", "jonas.weber", "Jonas Weber", "fede.jpg")
    amara = person("mkamara", "amara.okafor", "Amara Okafor", "hugo.jpg")
    roasters = person("mkthirdwave", "thirdwave.coffee", "Third Wave Roasters", "mk-coffee.jpg")
    yui = person("mkyui", "yui.garden", "ユイ", "mk-poppies.jpg")
    maya = {"did": w.VIEWER_DID, "handle": "maya.nubecita.app", "displayName": "Maya Ortega", "avatarUrl": f"{asset}/avatars/gabe.jpg"}

    following = {"isFollowingAuthor": True}
    liked = {"isFollowingAuthor": True, "isLikedByViewer": True}
    counter = iter(range(1, 1000))

    def cid(author):
        return f"bafyreimk{author['handle'].split('.')[0]}{next(counter):04d}" + "0" * 30

    def images(*items):
        return {"type": "Images", "items": list(items)}

    overlook = image("ridge-overlook.jpg", "A wide valley under broken cloud, mountains on both sides.", 1.5)
    trail = image("ridge-trail.jpg", "A path through tall trees in morning light.", 0.75)
    poppies = image("ridge-flower.jpg", "Red poppies against a blue sky.", 1.0)
    pinned_map = image("topo-map.jpg", "A wall map of the world covered in coloured pins.", 1.0)
    lattes = image("coffee-yirgacheffe.jpg", "Three coffees held together over a wooden table.", 4 / 3)
    shelf = image("sketchbook-page.jpg", "A hand pulling a book from a full shelf.", 0.7)
    tomatoes = image("tomato-truss.jpg", "Three ripe tomatoes on the vine.", 4 / 3)

    # -- the timeline --------------------------------------------------------
    # The first post is the hero capture; it is also the thread the post-detail
    # and two-pane captures open, so its rkey is the one the journey deep-links.
    gallery = text_post(
        jess,
        "ridgewalk2357",
        cid(jess),
        "2026-06-14T07:30:00Z",
        "Three days on the ridge: first light at the pass, the long walk in, and the map that got us there.",
        stats=(24, 61, 842),
        embed=images(overlook, trail, poppies, pinned_map),
        viewer=liked,
    )
    tomato_post = text_post(
        jonas,
        "3ktomato0001",
        cid(jonas),
        "2026-06-13T11:10:00Z",
        "First San Marzanos of the season. Three months of patience, one very good lunch.",
        stats=(9, 14, 203),
        embed=images(tomatoes),
        viewer=following,
    )
    quote_post = text_post(
        marcus,
        "3kquote00001",
        cid(marcus),
        "2026-06-13T18:45:00Z",
        "Jonas once told me he would never grow anything he could not eat in one sitting. Look at him now. 🍅",
        stats=(6, 9, 187),
        embed={"type": "Record", "quoted": tomato_post},
        viewer=following,
    )
    yoyogi_post = text_post(
        haruka,
        "3kyoyogi0001",
        cid(haruka),
        "2026-06-13T22:05:00Z",
        "今朝の代々木公園。朝の光がとてもきれいで、つい遠回りして帰りました。",
        stats=(3, 8, 127),
        langs=["ja"],
        viewer=following,
    )
    shelf_post = text_post(
        amelie,
        "3kbiblio0001",
        cid(amelie),
        "2026-06-13T15:20:00Z",
        "Dimanche pluvieux, une théière, et toute la bibliothèque pour moi.",
        stats=(5, 11, 164),
        embed=images(shelf),
        langs=["fr"],
        viewer=liked,
    )
    coffee_post = text_post(
        roasters,
        "3kcoffee0001",
        cid(roasters),
        "2026-06-13T09:00:00Z",
        "New on the bar this week: a washed Yirgacheffe. Jasmine, peach, and not a trace of bitterness. ☕",
        stats=(12, 22, 318),
        embed=images(lattes),
        viewer=following,
    )
    video_post = text_post(
        daniel,
        "3kbridge0001",
        cid(daniel),
        "2026-06-12T20:30:00Z",
        "Rewatched Tears of Steel last night. The bridge scene still holds up. 🎬 (CC BY · Blender Foundation · mango.blender.org)",
        stats=(4, 7, 96),
        embed={
            "type": "Video",
            "posterUrl": f"{asset}/posts/video-poster-3.jpg",
            "playlistUrl": "asset:///video/clip-3.mp4",
            "aspectRatio": 1728 / 720,
            "durationSeconds": 15,
            "altText": "Two people talking on a canal bridge.",
        },
        viewer=following,
    )
    link_post = text_post(
        amara,
        "3kroom000001",
        cid(amara),
        "2026-06-12T16:00:00Z",
        "A really clear guide to why treating the room matters more than buying new speakers.",
        stats=(7, 19, 241),
        embed={
            "type": "External",
            "uri": "https://nubecita.app/journal/treat-the-room-first",
            "title": "Treat the room before you upgrade the speakers",
            "description": "First reflections, bass traps, and where the desk should actually go.",
            "thumbUrl": f"{asset}/external/article-audio.jpg",
        },
        viewer=following,
    )
    run_post = text_post(
        marcus,
        "3klongrun001",
        cid(marcus),
        "2026-06-12T08:15:00Z",
        "Sunday long run. Eighteen kilometres, zero notifications.",
        stats=(8, 5, 276),
        embed=images(trail),
        viewer=liked,
    )
    ferry_post = {
        **text_post(
            daniel,
            "3kferry00001",
            cid(daniel),
            "2026-06-11T19:40:00Z",
            "Booked the ferry. Booked the cabin. Did not book a return. See you all in spring.",
            stats=(31, 48, 902),
            viewer=liked,
        ),
        "repostedBy": "Jess Moreno",
    }
    pins_post = text_post(
        jess,
        "3kpins000001",
        cid(jess),
        "2026-06-11T12:00:00Z",
        "Pinning every place this account has taken me. Running out of pins. 📍",
        stats=(15, 12, 388),
        embed=images(pinned_map),
        viewer=following,
    )
    camera_post = text_post(
        amara,
        "3kcamera0001",
        cid(amara),
        "2026-06-11T09:30:00Z",
        "Unpopular opinion: the best camera is whichever one makes you go outside.",
        stats=(22, 57, 1204),
        viewer=liked,
    )
    poppies_post = text_post(
        yui,
        "3kpoppies001",
        cid(yui),
        "2026-06-10T07:00:00Z",
        "The poppies came back.",
        stats=(2, 6, 149),
        embed=images(poppies),
        viewer=following,
    )

    def single(post):
        return {"type": "Single", "post": post}

    timeline_posts = [gallery, quote_post, yoyogi_post, shelf_post, coffee_post, video_post, link_post, tomato_post, run_post, ferry_post, pins_post, camera_post, poppies_post]
    discover_posts = [camera_post, coffee_post, gallery, link_post, poppies_post, video_post, pins_post, shelf_post]

    # -- the thread under the hero post --------------------------------------
    last_spring = text_post(
        daniel,
        "3ksaddle0001",
        cid(daniel),
        "2026-06-14T08:00:00Z",
        "Same saddle last spring, very different light.",
        stats=(0, 3, 41),
        embed=images(poppies),
    )

    def reply(author, rkey, minute, body, likes, embed=None):
        return text_post(author, rkey, cid(author), f"2026-06-14T09:{minute:02d}:00Z", body, stats=(0, 0, likes), embed=embed)

    gallery_replies = [
        reply(marcus, "ridgereply01", 5, "That second frame is unreal. What time did you start the approach?", 38),
        reply(amara, "ridgereply02", 12, "Saving the map. I have been eyeing this route all season.", 21),
        reply(daniel, "ridgereply03", 20, "This reminds me of the saddle last spring:", 17, embed={"type": "Record", "quoted": last_spring}),
        reply(jonas, "ridgereply04", 26, "How long was the walk in, start to finish? @jess.trails", 9),
        reply(amelie, "ridgereply05", 31, "Adding this one to the list for September. #ridgewalk", 12),
        reply(marcus, "ridgereply06", 40, "The poppies at the pass. Of course there were poppies.", 14),
        reply(amara, "ridgereply07", 47, "Did you camp at the saddle or push through to the lake?", 6),
        reply(jonas, "ridgereply08", 55, "Saving all four of these.", 8),
    ]

    # -- the thread under the Japanese post: replies in three languages -------
    foreign_replies = [
        text_post(yui, "3kyoyogi0002", cid(yui), "2026-06-13T22:20:00Z", "この季節の朝の公園は最高ですね。私も明日行ってみます。", stats=(0, 1, 18), langs=["ja"]),
        text_post(amelie, "3kyoyogi0003", cid(amelie), "2026-06-13T22:40:00Z", "Quelle lumière ! Ici il pleut depuis trois jours, je suis jalouse.", stats=(0, 0, 11), langs=["fr"]),
        text_post(jess, "3kyoyogi0004", cid(jess), "2026-06-13T23:05:00Z", "Adding Yoyogi to the list for next April.", stats=(0, 0, 9), langs=["en"]),
    ]

    # -- replies every other post's generated conversation draws from --------
    pool_lines = [
        (marcus, "This made my morning."),
        (jess, "Tell me everything. Start from the beginning."),
        (amara, "Filing this under things I needed to see today."),
        (daniel, "I was just thinking about this on the way home."),
        (jonas, "Can confirm, and I have the photos to prove it."),
        (amelie, "This is exactly the energy I want for the weekend."),
        (roasters, "Come by on Saturday, first cup is on us."),
        (marcus, "Bookmarking this for the next rainy day."),
        (jess, "Okay, you have convinced me."),
    ]
    reply_pool = [text_post(author, f"pool{index:02d}", cid(author), f"2026-06-12T10:{index * 5:02d}:00Z", body, stats=(0, 0, 3 + index * 2)) for index, (author, body) in enumerate(pool_lines)]

    # -- the signed-in account's own profile ---------------------------------
    own = {**maya}

    def own_post(rkey, when, body, stats, embed=None, viewer=None):
        return text_post(own, rkey, cid(own), when, body, stats=stats, embed=embed, viewer=viewer)

    # Also written out by hand as benchMarketingPinnedPost in :core:posts'
    # BenchPosts.kt, which is what the profile's pinned slot resolves. Change both.
    pinned = own_post(
        "pinned0000001",
        "2026-06-09T08:00:00Z",
        "New here? Start with the Ridge Walk series: three days, forty kilometres, and one very tired pair of shoes. 🥾",
        (18, 44, 731),
        embed=images(overlook),
        viewer={"isPinned": True},
    )
    own_posts = [
        pinned,
        own_post("3kown0000002", "2026-06-13T07:10:00Z", "The poppies are out along the old rail trail. Go this week, they do not wait.", (7, 16, 412), embed=images(poppies)),
        own_post("3kown0000003", "2026-06-12T18:30:00Z", "Sourdough, attempt nine. We do not talk about attempts one through eight.", (26, 12, 588)),
        own_post("3kown0000004", "2026-06-11T08:45:00Z", "Coffee with @jess.trails before the trailhead. Essential kit.", (4, 3, 197), embed=images(lattes)),
        own_post("3kown0000005", "2026-06-10T19:00:00Z", "Mapped next month's route: sixty kilometres of coastline, four days, no plan B.", (11, 9, 305), embed=images(pinned_map)),
    ]
    own_replies = [
        own_post("3kownreply01", "2026-06-13T12:00:00Z", "The walk in took us most of a day. Worth every step.", (1, 0, 24)),
        own_post("3kownreply02", "2026-06-12T09:00:00Z", "Save me a seat at the bar on Saturday.", (0, 0, 13)),
    ]
    own_media = [post for post in own_posts if post["embed"]["type"] == "Images"]
    profile = {
        "header": {
            "did": own["did"],
            "handle": own["handle"],
            "displayName": own["displayName"],
            "avatarUrl": own["avatarUrl"],
            "bannerUrl": f"{asset}/posts/ridge-flower.jpg",
            "bio": "Trail runner, slow baker, collector of paper maps. The photos end up here. 🌄",
            "website": "https://nubecita.app",
            "postsCount": 248,
            "followersCount": 3912,
            "followsCount": 421,
            "verifiedBadge": "verified",
            "links": [
                {"uri": f"at://{own['did']}/app.bsky.actor.link/link0000001", "url": "https://nubecita.app/journal", "title": "Trail journal", "iconUrl": f"{asset}/brand/app-icon.png"},
                {"uri": f"at://{own['did']}/app.bsky.actor.link/link0000002", "url": "https://ko-fi.com/nubecita", "title": "Buy me a coffee"},
                {"uri": f"at://{own['did']}/app.bsky.actor.link/link0000003", "url": "https://nubecita.app/maps", "title": "Route maps"},
            ],
        },
        "posts": own_posts,
        "replies": own_replies,
        "media": own_media,
    }

    bios = {
        "jess.trails": "Long walks, paper maps, bad coffee at good trailheads.",
        "haruka.tokyo": "東京。朝の散歩と写真。",
        "amelie.laurent": "Lectrice. Paris, la pluie, le thé.",
        "marcus.lee": "Photographer. Mostly light, sometimes people.",
        "daniel.costa": "Ferries, films and the long way round.",
        "jonas.weber": "Gardener. Tomatoes are a personality.",
        "amara.okafor": "Sound, science and whatever I am reading this week.",
        "thirdwave.coffee": "A small roastery. Fresh on Tuesdays and Fridays.",
        "yui.garden": "庭と季節の記録。",
    }

    def bio(author):
        return bios.get(author["handle"], "Posting the long way round.")

    return types.SimpleNamespace(
        name="marketing",
        out=w.ROOT / "core/auth/src/bench/assets/xrpc-marketing",
        timeline=[single(post) for post in timeline_posts],
        # One page: the captures never scroll past it.
        timeline_older=[],
        discover=[single(post) for post in discover_posts],
        profile=profile,
        gallery_post=gallery,
        quoted_image_post=last_spring,
        gallery_replies=gallery_replies,
        author_thread=[],
        author_thread_replies=[],
        author_thread_other_replies=[],
        foreign_rkey="3kyoyogi0001",
        foreign_replies=foreign_replies,
        reply_pool=reply_pool,
        conversation_tags="#weekend",
        conversation_link="https://nubecita.app",
        bio=bio,
        fallback_person=person("mksam", "sam.rivera", "Sam Rivera", "mk-poppies.jpg"),
        # Generation fails if any text a person can read matches this: the
        # captures must not mention the build they were taken on.
        # What "Translate" shows for each foreign-language post, per reader language.
        translations={
            "今朝の代々木公園。朝の光がとてもきれいで、つい遠回りして帰りました。": {
                "en": "Yoyogi Park this morning. The light was so beautiful that I took the long way home.",
                "es": "El parque Yoyogi esta mañana. La luz estaba tan bonita que terminé volviendo a casa por el camino largo.",
                "pt": "O Parque Yoyogi hoje de manhã. A luz estava tão bonita que acabei voltando para casa pelo caminho mais longo.",
            },
            "Dimanche pluvieux, une théière, et toute la bibliothèque pour moi.": {
                "en": "A rainy Sunday, a pot of tea, and the whole library to myself.",
                "es": "Domingo lluvioso, una tetera y toda la biblioteca para mí.",
                "pt": "Domingo chuvoso, um bule de chá e a biblioteca inteira só para mim.",
            },
            "この季節の朝の公園は最高ですね。私も明日行ってみます。": {
                "en": "The park in the morning is at its best this time of year. I am going tomorrow too.",
                "es": "El parque por la mañana es lo mejor en esta época del año. Yo también voy a ir mañana.",
                "pt": "O parque de manhã é o máximo nesta época do ano. Eu também vou lá amanhã.",
            },
            "Quelle lumière ! Ici il pleut depuis trois jours, je suis jalouse.": {
                "en": "What light! It has been raining here for three days. I am jealous.",
                "es": "¡Qué luz! Aquí lleva tres días lloviendo, qué envidia.",
                "pt": "Que luz! Aqui chove há três dias, estou com inveja.",
            },
        },
        forbidden=re.compile(r"bench|fixture|deterministic|macrobench|example\.(com|test)", re.IGNORECASE),
    )
