# Release gallery

A Bluesky post for each release: up to ten 1080×1350 slides with alt text, a short caption, and a reply with the text version. The `prepare-release` skill drafts it; this folder renders it and stages it on the emulator signed in as @nubecita.app.

```bash
python3 scripts/release-slides/render.py scripts/release-slides/example.json /tmp/gallery
python3 scripts/release-slides/stage_post.py /tmp/gallery --serial <Nubecita_Social serial>
# after the gallery is posted:
python3 scripts/release-slides/stage_post.py /tmp/gallery --reply --serial <Nubecita_Social serial>
```

## The look

Nubecita's own, the one the Play listing images use: the sky gradient with soft clouds, Fraunces headlines, Roboto Flex body text, and real app screens in a rounded card. Keep it that way. Other clients' release posts are a good idea to borrow; their look is not.

## The spec

One JSON file per release. Paths are relative to the file. `example.json` is the 1.398.3 post, built only from committed listing images.

| Key | What it is |
|---|---|
| `version` | Shown on every slide and in the alt text |
| `caption` | The post text, at most 300 characters |
| `reply` | The text version, posted as a reply to the gallery, at most 300 characters. Printable ASCII and line breaks only, because it is typed with `adb shell input text`: bullets are `- `, not `•` |
| `slides` | At most ten, the composer's limit. One to four post as the classic `app.bsky.embed.images`; five or more as `app.bsky.embed.gallery`. Before using five or more, check that the clients your readers use show a gallery |

Each slide has a `kind`:

- `cover`: `title`, `items` (up to four one-line features).
- `feature`: `kicker`, `headline`, `body`, and optionally `screen` (an app capture), `screen_crop` (`[left, top, right, bottom]`, to cut the screen out of a framed listing image) and `screen_alt` (what the screen shows, for the alt text).
- `stat`: `kicker`, `value` (the big number), `label`, `body`, and `before` / `after` (`{label, value}`, value starting with a number) drawn as two bars.

Screens come from the bench build or the committed listing images, never from a real account: a capture of the @nubecita.app feed shows other people's posts.

## Accessibility

- The alt text for each slide is written from the same strings as the slide (`alt-text.txt`), so it says everything the image says. The renderer stops if one runs past Bluesky's 2,000 characters.
- Essential words never sit on a screenshot. Body text is the pale `SOFT` blue on the sky, not the sky blue on white.
- The reply carries the whole update as plain text, for anyone whose client shows galleries poorly.

## Staging the post

`stage_post.py` runs only on the `Nubecita_Social` AVD (Play Store image, Play-installed production build, signed in as @nubecita.app). It copies the slides to the emulator, opens the composer with the caption through the share intent, attaches the slides in order, fills in each alt text, and stops. It never taps Post: a person reads the post on the emulator and sends it.

`--reply` then finds the gallery on @nubecita.app (the newest post whose text is the caption, read from the public AppView), opens it in the app from its `bsky.app` link, opens the reply composer, checks it is replying to that post, and types `reply.txt` line by line. Staging is tested with three slides; it takes the photos the picker shows without scrolling, and stops with a message if that is fewer than the slides. It warns if the gallery already has a reply, removes the slide copies from the emulator, and again stops before Post.

The reply is a plain self-reply, so the app does not number it as a thread ("1/2"). Composer thread support would post both together.

That AVD holds a real session. Never install the bench build on it or clear its data, and stop it with `adb emu kill`.
