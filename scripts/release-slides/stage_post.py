#!/usr/bin/env python3
"""Stage a rendered release gallery as a post on the @nubecita.app emulator.

    python3 scripts/release-slides/stage_post.py <rendered-dir> [--serial emulator-5560]

Copies the slides to the emulator, opens Nubecita's composer with the caption
through the share intent, attaches the slides in order and fills in each image's alt text from
alt-text.txt. It stops there: a person reads the post and taps Post. The
script never taps Post, and it refuses to run on any emulator other than
Nubecita_Social, the one signed in as @nubecita.app.

Needs the production app installed from Play and signed in. The reply with the
text version (reply.txt) is posted by hand after the gallery is up.
"""

import argparse
import re
import subprocess
import sys
import time
from pathlib import Path

AVD = "Nubecita_Social"
PACKAGE = "net.kikin.nubecita"
DEVICE_DIR = "/sdcard/Pictures/NubecitaRelease"


def adb(serial, *args, capture=False):
    result = subprocess.run(["adb", "-s", serial, *args], check=True, capture_output=True, text=True)
    return result.stdout if capture else None


def nodes(serial):
    adb(serial, "shell", "uiautomator", "dump", "/data/local/tmp/stage.xml")
    xml = adb(serial, "exec-out", "cat", "/data/local/tmp/stage.xml", capture=True)
    found = []
    for node in re.findall(r"<node [^>]*>", xml):
        text = re.search(r' text="([^"]*)"', node).group(1)
        desc = re.search(r'content-desc="([^"]*)"', node).group(1)
        l, t, r, b = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        found.append({"text": text, "desc": desc, "center": ((l + r) // 2, (t + b) // 2), "left": l, "top": t})
    return found


def find(serial, *, text=None, desc=None, timeout=10.0):
    deadline = time.time() + timeout
    while time.time() < deadline:
        hits = [n for n in nodes(serial) if (text is None or n["text"] == text) and (desc is None or n["desc"] == desc)]
        if hits:
            return hits
        time.sleep(0.5)
    sys.exit(f"not on screen: text={text!r} desc={desc!r}")


def tap(serial, node):
    if node["desc"] == "Post" or node["text"] == "Post":
        sys.exit("refusing to tap Post")
    adb(serial, "shell", "input", "tap", *map(str, node["center"]))
    time.sleep(1.2)


def type_text(serial, text):
    # `input text` takes %s for a space, and the device shell needs its own quoting.
    for i in range(0, len(text), 80):
        chunk = text[i:i + 80].replace("%", "\\%").replace(" ", "%s").replace("'", "'\\''")
        adb(serial, "shell", f"input text '{chunk}'")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("rendered", type=Path)
    ap.add_argument("--serial", default="emulator-5560")
    args = ap.parse_args()
    serial, out = args.serial, args.rendered

    name = adb(serial, "emu", "avd", "name", capture=True).splitlines()[0].strip()
    if name != AVD:
        sys.exit(f"{serial} is {name}, not {AVD}: refusing to stage a post anywhere else")

    slides = sorted(out.glob("[0-9][0-9].png"))
    alts = re.findall(r"^--- \d\d\.png ---\n(.*)$", (out / "alt-text.txt").read_text(), re.M)
    caption = (out / "caption.txt").read_text().strip()
    if not slides or len(alts) != len(slides):
        sys.exit("expected NN.png slides and one alt-text block per slide")

    # The photo picker lists the newest photo first. Copy the last slide first, a
    # second apart, so the picker shows them in slide order from left to right.
    adb(serial, "shell", "rm", "-rf", DEVICE_DIR)
    adb(serial, "shell", "mkdir", "-p", DEVICE_DIR)
    for slide in reversed(slides):
        target = f"{DEVICE_DIR}/release-{slide.name}"
        adb(serial, "push", str(slide), target)
        adb(serial, "shell", "am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", f"file://{target}")
        time.sleep(1.1)

    # The share intent opens the composer with the caption already in it, from
    # whatever screen the app is on.
    quoted = caption.replace("'", "'\\''")
    adb(serial, "shell", f"am start -a android.intent.action.SEND -t text/plain -n {PACKAGE}/.MainActivity --es android.intent.extra.TEXT '{quoted}'")
    find(serial, desc="Add image", timeout=20)

    tap(serial, find(serial, desc="Add image")[0])
    # The picker shows its Done button only once something is selected: wait for the photos.
    deadline = time.time() + 15
    cells = []
    while len(cells) < len(slides) and time.time() < deadline:
        time.sleep(0.5)
        cells = sorted((n for n in nodes(serial) if n["desc"].startswith("Photo taken on")), key=lambda n: (n["top"], n["left"]))
    if len(cells) < len(slides):
        sys.exit(f"the picker shows {len(cells)} photos, expected {len(slides)}")
    for cell in cells[:len(slides)]:
        tap(serial, cell)
    tap(serial, find(serial, text="Done")[0])

    chips = sorted(find(serial, text="ALT", timeout=15), key=lambda n: n["left"])
    tap(serial, chips[0])
    for i, alt in enumerate(alts, 1):
        find(serial, text=f"{i} of {len(alts)}")
        tap(serial, find(serial, text="Describe this photo")[0])
        type_text(serial, alt)
        adb(serial, "shell", "input", "keyevent", "4")  # close the keyboard
        time.sleep(0.8)
        if i < len(alts):
            adb(serial, "shell", "input", "swipe", "1000", "1000", "200", "1000", "300")
            time.sleep(1.2)
    tap(serial, find(serial, text="Done")[0])

    print(f"Staged {len(slides)} slides with alt text and the caption on {AVD}.")
    print("Read it on the emulator, tap Post, then reply to it with reply.txt.")
    print(f"Afterwards: adb -s {serial} shell rm -r {DEVICE_DIR}")


if __name__ == "__main__":
    main()
