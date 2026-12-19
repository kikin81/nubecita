#!/usr/bin/env python3
"""Render a release-announcement gallery for Bluesky from one JSON file.

    python3 scripts/release-slides/render.py <release.json> <out-dir>

Writes 01.png … NN.png (1080x1350, at most ten: the composer's attachment limit)
and alt-text.txt with one block per image. The alt text is built from the
same strings as the slides, so the two cannot drift apart.

The look is Nubecita's own, the one the Play listing images use: a sky
gradient with soft clouds, Fraunces headlines, Roboto Flex body text, and
real app screens in a rounded card.

Slide kinds (the "kind" key):
  cover    title, version, items[] (up to 4 one-line features)
  feature  kicker, headline, body, screen (path to an app capture), screen_alt,
           optional screen_crop [left, top, right, bottom] to cut the screen out of a
           framed listing image
  stat     kicker, value, label, body, before/after {label, value}; each value
           starts with a number ("412 ms", "95%"), which sizes its bar
"""

import json
import re
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 1080, 1350
REPO = Path(__file__).resolve().parents[2]
FONTS = REPO / "designsystem/src/main/res/font"
ICON = REPO / "app/src/bench/assets/img/brand/app-icon.png"

SKY_TOP, SKY_BOTTOM = (16, 104, 214), (82, 160, 240)
WHITE = (255, 255, 255)
SOFT = (226, 238, 255)
INK = (12, 32, 66)
SURFACE = (250, 252, 255)
MARGIN = 84


def font(name, size, weight):
    f = ImageFont.truetype(str(FONTS / name), size)
    f.set_variation_by_name(weight)
    return f


def wrap(draw, text, fnt, width):
    lines, line = [], ""
    for word in text.split():
        trial = f"{line} {word}".strip()
        if draw.textlength(trial, font=fnt) <= width or not line:
            line = trial
        else:
            lines.append(line)
            line = word
    if line:
        lines.append(line)
    return lines


def text_block(draw, xy, text, fnt, fill, width, leading):
    x, y = xy
    for line in wrap(draw, text, fnt, width):
        draw.text((x, y), line, font=fnt, fill=fill)
        y += leading
    return y


def sky():
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    for y in range(H):
        t = y / (H - 1)
        d.line([(0, y), (W, y)], fill=tuple(int(SKY_TOP[i] + (SKY_BOTTOM[i] - SKY_TOP[i]) * t) for i in range(3)))
    clouds = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    c = ImageDraw.Draw(clouds)
    for (cx, cy, rx, ry, a) in [(-60, 1180, 420, 190, 120), (420, 1300, 380, 150, 90), (980, 1150, 360, 200, 110),
                                (1040, 260, 260, 120, 50), (60, 520, 200, 90, 40)]:
        c.ellipse([cx - rx, cy - ry, cx + rx, cy + ry], fill=(255, 255, 255, a))
    clouds = clouds.filter(ImageFilter.GaussianBlur(60))
    # RGB, not RGBA: ImageDraw only blends translucent fills onto an RGB image.
    return Image.alpha_composite(img.convert("RGBA"), clouds).convert("RGB")


def header(img, index, total, version):
    d = ImageDraw.Draw(img)
    icon = Image.open(ICON).convert("RGBA").resize((64, 64), Image.LANCZOS)
    mask = Image.new("L", icon.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, 63, 63], 18, fill=255)
    icon.putalpha(mask)
    img.paste(icon, (MARGIN, 64), icon)
    d.text((MARGIN + 84, 72), "nubecita", font=font("fraunces.ttf", 40, "SemiBold"), fill=WHITE)
    tag = f"{version}  ·  {index}/{total}"
    f = font("roboto_flex.ttf", 30, "Regular")
    d.text((W - MARGIN - d.textlength(tag, font=f), 82), tag, font=f, fill=SOFT)


def kicker(d, y, text):
    f = font("roboto_flex.ttf", 28, "SemiBold")
    label = text.upper()
    w = d.textlength(label, font=f) + 44
    d.rounded_rectangle([MARGIN, y, MARGIN + w, y + 52], 26, fill=(255, 255, 255, 46), outline=(255, 255, 255, 120), width=2)
    d.text((MARGIN + 22, y + 9), label, font=f, fill=WHITE)
    return y + 52


def screen_card(img, path, top, crop=None):
    shot = Image.open(path).convert("RGB")
    if crop:
        shot = shot.crop(tuple(crop))
    cw = W - 2 * MARGIN - 40
    ch = int(shot.height * cw / shot.width)
    shot = shot.resize((cw, ch), Image.LANCZOS)
    # Keep the card inside the slide: show the top of the screen, rounded on all sides.
    ch = min(ch, H - top - 72)
    shot = shot.crop((0, 0, cw, ch))
    x = (W - cw) // 2
    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([x, top + 16, x + cw, top + ch + 16], 56, fill=(4, 30, 80, 120))
    img.paste(Image.alpha_composite(img.convert("RGBA"), shadow.filter(ImageFilter.GaussianBlur(30))).convert("RGB"))
    mask = Image.new("L", (cw, ch), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, cw - 1, ch - 1], 56, fill=255)
    img.paste(shot, (x, top), mask)


def cover(s, version):
    img = sky()
    d = ImageDraw.Draw(img, "RGBA")
    y = 250
    y = text_block(d, (MARGIN, y), s["title"], font("fraunces.ttf", 112, "Bold"), WHITE, W - 2 * MARGIN, 118) + 10
    d.text((MARGIN, y), version, font=font("fraunces.ttf", 60, "Regular"), fill=SOFT)
    y += 140
    num_f, item_f = font("fraunces.ttf", 56, "Bold"), font("roboto_flex.ttf", 42, "Medium")
    for i, item in enumerate(s["items"], 1):
        d.rounded_rectangle([MARGIN, y, W - MARGIN, y + 128], 40, fill=(255, 255, 255, 235))
        d.text((MARGIN + 36, y + 26), str(i), font=num_f, fill=SKY_TOP)
        text_block(d, (MARGIN + 110, y + 38), item, item_f, INK, W - 2 * MARGIN - 150, 50)
        y += 152
    return img


def feature(s):
    img = sky()
    d = ImageDraw.Draw(img, "RGBA")
    y = kicker(d, 190, s["kicker"]) + 34
    y = text_block(d, (MARGIN, y), s["headline"], font("fraunces.ttf", 88, "Bold"), WHITE, W - 2 * MARGIN, 96) + 30
    y = text_block(d, (MARGIN, y), s["body"], font("roboto_flex.ttf", 38, "Regular"), SOFT, W - 2 * MARGIN, 52) + 44
    if s.get("screen"):
        screen_card(img, s["screen"], y, s.get("screen_crop"))
    return img


def stat(s):
    img = sky()
    d = ImageDraw.Draw(img, "RGBA")
    y = kicker(d, 190, s["kicker"]) + 40
    d.text((MARGIN - 8, y), s["value"], font=font("fraunces.ttf", 260, "Bold"), fill=WHITE)
    y += 300
    y = text_block(d, (MARGIN, y), s["label"], font("fraunces.ttf", 72, "SemiBold"), WHITE, W - 2 * MARGIN, 80) + 20
    y = text_block(d, (MARGIN, y), s["body"], font("roboto_flex.ttf", 38, "Regular"), SOFT, W - 2 * MARGIN, 52) + 60
    lab_f, val_f = font("roboto_flex.ttf", 34, "Medium"), font("roboto_flex.ttf", 34, "SemiBold")
    rows = [s["before"], s["after"]]
    numbers = [leading_number(r["value"]) for r in rows]
    longest = max(numbers)
    for i, r in enumerate(rows):
        frac = numbers[i] / longest if longest > 0 else 0.0
        bar_w = int((W - 2 * MARGIN) * frac)
        d.text((MARGIN, y), r["label"], font=lab_f, fill=SOFT)
        y += 50
        d.rounded_rectangle([MARGIN, y, MARGIN + bar_w, y + 64], 32, fill=(255, 255, 255, 120 if i == 0 else 245))
        d.text((MARGIN + 28, y + 12), r["value"], font=val_f, fill=INK if i else WHITE)
        y += 100
    return img


def leading_number(value):
    """The number a before/after value starts with: "412 ms", "95%" and "0" all work."""
    match = re.match(r"\s*(\d+(?:\.\d+)?)", value)
    if not match:
        sys.exit(f"stat value {value!r} must start with a number")
    return float(match.group(1))


def alt_text(s, version):
    if s["kind"] == "cover":
        items = " ".join(f"{i}. {t}." for i, t in enumerate(s["items"], 1))
        return f"{s['title']} {version}. {items}"
    if s["kind"] == "feature":
        tail = f" Screenshot: {s['screen_alt']}" if s.get("screen") else ""
        return f"{s['kicker']}. {s['headline']} {s['body']}{tail}"
    b, a = s["before"], s["after"]
    return f"{s['kicker']}. {s['value']} {s['label']}. {s['body']} {b['label']}: {b['value']}. {a['label']}: {a['value']}."


def main():
    spec = json.loads(Path(sys.argv[1]).read_text())
    out = Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    slides, version = spec["slides"], spec["version"]
    # The composer takes ten images: one to four post as app.bsky.embed.images,
    # five or more as app.bsky.embed.gallery (MAX_ATTACHMENTS in ComposerViewModel).
    if len(slides) > 10:
        sys.exit("the composer attaches at most ten images; split the rest into a reply")
    base = Path(sys.argv[1]).resolve().parent
    blocks = []
    for i, s in enumerate(slides, 1):
        if s.get("screen"):
            s["screen"] = str((base / s["screen"]).resolve())
        img = {"cover": lambda: cover(s, version), "feature": lambda: feature(s), "stat": lambda: stat(s)}[s["kind"]]()
        header(img, i, len(slides), version)
        img.convert("RGB").save(out / f"{i:02d}.png", optimize=True)
        text = alt_text(s, version)
        if len(text) > 2000:
            sys.exit(f"slide {i}: alt text is {len(text)} characters; Bluesky's limit is 2000")
        blocks.append(f"--- {i:02d}.png ---\n{text}\n")
    (out / "alt-text.txt").write_text("\n".join(blocks))
    for key in ("caption", "reply"):
        text = spec.get(key, "")
        if len(text) > 300:
            sys.exit(f"{key} is {len(text)} characters; a Bluesky post holds 300")
        (out / f"{key}.txt").write_text(text + "\n")
    # The reply is typed on the emulator with `adb shell input text`, which takes
    # printable ASCII only: write bullets as "- ", not "•".
    odd = sorted({c for c in spec.get("reply", "") if c != "\n" and not (" " <= c <= "~")})
    if odd:
        sys.exit(f"reply has characters adb cannot type: {''.join(odd)!r}; use plain ASCII")
    print(f"wrote {len(slides)} slides and alt-text.txt to {out}")


if __name__ == "__main__":
    main()
