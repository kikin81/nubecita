#!/usr/bin/env python3
"""Stage a rendered release gallery as a post on the @nubecita.app emulator.

    python3 scripts/release-slides/stage_post.py <rendered-dir> [--serial emulator-5560]
    python3 scripts/release-slides/stage_post.py <rendered-dir> --clean [--serial ...]
    python3 scripts/release-slides/stage_post.py <rendered-dir> --reply [--serial ...]

Copies the slides to the emulator, opens Nubecita's composer with the caption
through the share intent, attaches the slides in order and fills in each image's alt text from
alt-text.txt. Then it adds a second post to the thread and types reply.txt, the
text version, into it. It stops there: a person reads the thread and taps Post.
The script never taps Post, and it refuses to run on any emulator other than
Nubecita_Social, the one signed in as @nubecita.app.

--reply is for a gallery that went out alone (an app build whose composer has
no "Add another post", or --no-thread): it finds that post on @nubecita.app
(the newest one whose text is the caption), opens it in the app, opens the
reply composer and types reply.txt. Again it stops before Post.

--clean removes the slide copies from the emulator once the thread is posted
(--reply does that itself).

Needs the production app installed from Play and signed in.
"""

import argparse
import html
import json
import re
import subprocess
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

AVD = "Nubecita_Social"
PACKAGE = "net.kikin.nubecita"
DEVICE_DIR = "/sdcard/Pictures/NubecitaRelease"
HANDLE = "nubecita.app"
APPVIEW = "https://public.api.bsky.app/xrpc"


def adb(serial, *args, capture=False):
    result = subprocess.run(["adb", "-s", serial, *args], check=True, capture_output=True, text=True)
    return result.stdout if capture else None


def nodes(serial):
    adb(serial, "shell", "uiautomator", "dump", "/data/local/tmp/stage.xml")
    xml = adb(serial, "exec-out", "cat", "/data/local/tmp/stage.xml", capture=True)
    found = []
    for node in re.findall(r"<node [^>]*>", xml):
        # The dump is XML: an apostrophe or a line break in a label arrives escaped.
        text = html.unescape(re.search(r' text="([^"]*)"', node).group(1))
        desc = html.unescape(re.search(r'content-desc="([^"]*)"', node).group(1))
        l, t, r, b = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node).groups())
        # The dump carries no "editable" attribute: a text field is known by its class.
        found.append({"text": text, "desc": desc, "center": ((l + r) // 2, (t + b) // 2), "left": l, "top": t,
                      "editable": 'class="android.widget.EditText"' in node})
    return found


def find(serial, *, text=None, desc=None, timeout=10.0):
    deadline = time.time() + timeout
    while time.time() < deadline:
        hits = [n for n in nodes(serial) if (text is None or n["text"] == text) and (desc is None or n["desc"] == desc)]
        if hits:
            return hits
        time.sleep(0.5)
    sys.exit(f"not on screen: text={text!r} desc={desc!r}")


def sends(node):
    """The composer's send button: "Post", or "Post thread of N" once the thread has two posts."""
    return any(label == "Post" or label.startswith("Post thread") for label in (node["desc"], node["text"]))


def tap(serial, node):
    if sends(node):
        sys.exit("refusing to tap Post")
    adb(serial, "shell", "input", "tap", *map(str, node["center"]))
    time.sleep(1.2)


def type_text(serial, text):
    """Types one line. `input text` takes %s for a space (a quoted space ends the
    argument inside `input` itself), and the device shell needs its own quoting.
    Line breaks are Enter key presses: `input text` cannot type them."""
    for i in range(0, len(text), 80):
        chunk = text[i:i + 80].replace("%", "\\%").replace(" ", "%s").replace("'", "'\\''")
        adb(serial, "shell", f"input text '{chunk}'")


def type_lines(serial, text):
    for n, line in enumerate(text.split("\n")):
        if n:
            adb(serial, "shell", "input", "keyevent", "66")
        if line:
            type_text(serial, line)


def scan(serial, path):
    # Indexes a new file, and drops a deleted one from the index.
    adb(serial, "shell", "content", "call", "--uri", "content://media", "--method", "scan_file", "--arg", path)


def remove_copies(serial):
    copies = adb(serial, "shell", f"ls {DEVICE_DIR} 2>/dev/null || true", capture=True).split()
    adb(serial, "shell", "rm", "-rf", DEVICE_DIR)
    for name in copies:
        scan(serial, f"{DEVICE_DIR}/{name}")
    return len(copies)


def screen_width(serial):
    return int(re.search(r"(\d+)x\d+", adb(serial, "shell", "wm", "size", capture=True)).group(1))


def gallery_post(caption):
    query = urllib.parse.urlencode({"actor": HANDLE, "limit": 10, "filter": "posts_no_replies"})
    with urllib.request.urlopen(f"{APPVIEW}/app.bsky.feed.getAuthorFeed?{query}", timeout=20) as r:
        feed = json.load(r)["feed"]
    for item in feed:
        post = item["post"]
        if post["author"]["handle"] == HANDLE and post["record"]["text"].strip() == caption:
            return post
    sys.exit(f"no recent @{HANDLE} post has caption.txt as its text: post the gallery first")


def stage_second_post(serial, caption, reply):
    """Adds a second post to the staged gallery and types the text version into
    it. Returns False, changing nothing, when the composer cannot add a post."""
    add = [n for n in nodes(serial) if n["desc"] == "Add another post"]
    if not add:
        return False
    tap(serial, add[0])
    deadline = time.time() + 10
    while len([n for n in nodes(serial) if n["editable"]]) < 2:
        if time.time() > deadline:
            sys.exit("the composer did not add a second post: stopping")
        time.sleep(0.5)
    # The new post takes the focus, so the text goes into it.
    type_lines(serial, reply)
    adb(serial, "shell", "input", "keyevent", "4")  # close the keyboard
    time.sleep(0.8)
    on_screen = nodes(serial)
    fields = sorted((n for n in on_screen if n["editable"]), key=lambda n: n["top"])
    if len(fields) != 2 or fields[0]["text"].strip() != caption or fields[1]["text"].strip() != reply:
        sys.exit("the two posts do not read as caption.txt and reply.txt: read the composer before posting anything")
    if not any("Post thread of 2" in (n["desc"], n["text"]) for n in on_screen):
        sys.exit("the composer does not offer to post a thread of 2: read it before posting anything")
    return True


def stage_reply(serial, out):
    caption = (out / "caption.txt").read_text().strip()
    reply = (out / "reply.txt").read_text().strip()
    if not reply:
        sys.exit("reply.txt is empty")
    post = gallery_post(caption)
    if post.get("replyCount", 0):
        print(f"note: the gallery already has {post['replyCount']} repl(ies); check you are not posting it twice")
    rkey = post["uri"].rsplit("/", 1)[1]
    adb(serial, "shell", "am", "start", "-a", "android.intent.action.VIEW", "-n", f"{PACKAGE}/.MainActivity",
        "-d", f"https://bsky.app/profile/{HANDLE}/post/{rkey}")
    tap(serial, find(serial, desc="Reply to post", timeout=20)[0])
    deadline = time.time() + 10
    replying = []
    while not replying and time.time() < deadline:
        time.sleep(0.5)
        replying = [n for n in nodes(serial) if n["desc"].startswith("Replying to")]
    if not replying or caption[:40] not in replying[0]["desc"]:
        sys.exit("the composer is not replying to the gallery post: stopping")
    type_lines(serial, reply)
    # The gallery is posted, so the copies on the emulator can go.
    remove_copies(serial)
    print(f"Staged the reply to https://bsky.app/profile/{HANDLE}/post/{rkey}. Read it and tap Post.")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("rendered", type=Path)
    ap.add_argument("--serial", default="emulator-5560")
    ap.add_argument("--reply", action="store_true", help="stage the text-version reply to a gallery already posted alone")
    ap.add_argument("--clean", action="store_true", help="after the thread is posted: remove the slide copies from the emulator")
    ap.add_argument("--no-thread", action="store_true", help="stage the gallery alone; the text version follows with --reply")
    args = ap.parse_args()
    serial, out = args.serial, args.rendered

    name = adb(serial, "emu", "avd", "name", capture=True).splitlines()[0].strip()
    if name != AVD:
        sys.exit(f"{serial} is {name}, not {AVD}: refusing to stage a post anywhere else")
    if args.reply:
        stage_reply(serial, out)
        return
    if args.clean:
        print(f"Removed {remove_copies(serial)} slide copies from {AVD}.")
        return

    slides = sorted(out.glob("[0-9][0-9].png"))
    alts = re.findall(r"^--- \d\d\.png ---\n(.*)$", (out / "alt-text.txt").read_text(), re.M)
    caption = (out / "caption.txt").read_text().strip()
    reply = (out / "reply.txt").read_text().strip()
    if not slides or len(alts) != len(slides):
        sys.exit("expected NN.png slides and one alt-text block per slide")

    # The photo picker lists the newest photo first. Copy the last slide first, a
    # second apart, so the picker shows them in slide order from left to right.
    adb(serial, "shell", "rm", "-rf", DEVICE_DIR)
    adb(serial, "shell", "mkdir", "-p", DEVICE_DIR)
    for slide in reversed(slides):
        target = f"{DEVICE_DIR}/release-{slide.name}"
        adb(serial, "push", str(slide), target)
        # adb push keeps the file's time from this computer, where every slide was
        # rendered in the same second: stamp the copy now so the spacing counts.
        adb(serial, "shell", "touch", target)
        scan(serial, target)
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
            # Start well inside the screen: an edge swipe is the system back gesture.
            w = screen_width(serial)
            adb(serial, "shell", "input", "swipe", str(int(w * 0.7)), "1000", str(int(w * 0.2)), "1000", "300")
            time.sleep(1.2)
    tap(serial, find(serial, text="Done")[0])

    print(f"Staged {len(slides)} slides with alt text and the caption on {AVD}.")
    if reply and not args.no_thread and stage_second_post(serial, caption, reply):
        print("Added the text version as the second post of the thread.")
        print("Read both posts on the emulator and tap Post thread of 2.")
        print(f"Once it is posted: stage_post.py {out} --clean")
    else:
        print(f"Read it on the emulator and tap Post. Then: stage_post.py {out} --reply")


if __name__ == "__main__":
    main()
