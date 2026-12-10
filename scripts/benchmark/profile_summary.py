#!/usr/bin/env python3
"""Summarise how a regenerated baseline profile differs from the one it replaces.

    profile_summary.py <before-dir> <after-dir>

Each directory holds `baseline-prof.txt` and `startup-prof.txt` (either may be
missing in <before-dir>). Prints Markdown: rule counts per file, and the
packages that gained or lost the most rules. The bench baseline-profile
workflow uses it as the body of its pull request.

A rule is compared by its target, without its `H`/`S`/`P` flags, so a method
that only changed flags counts as neither added nor removed.
"""

import collections
import pathlib
import re
import sys

FILES = ("startup-prof.txt", "baseline-prof.txt")
APP_PREFIX = "net/kikin/nubecita/"
FLAGS = re.compile(r"^[HSP]+(?=L)")
TOP = 8


def load(path):
    """The file's rule targets, or None when the file does not exist."""
    if not path.is_file():
        return None
    return {FLAGS.sub("", line.strip()) for line in path.read_text().splitlines() if line.strip()}


def package(target):
    """A rule's package: down to the module inside the app, three segments elsewhere."""
    segments = target[1:].split(";")[0].split("/")[:-1]
    depth = 5 if target[1:].startswith(APP_PREFIX) else 3
    return ".".join(segments[:depth]) or "(default)"


def app_rules(rules):
    return sum(1 for rule in rules if APP_PREFIX in rule)


def largest(rules):
    counts = collections.Counter(package(rule) for rule in rules)
    return ", ".join(f"`{name}` {count:,}" for name, count in counts.most_common(TOP)) or "none"


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    before_dir, after_dir = (pathlib.Path(arg) for arg in sys.argv[1:])

    rows, details = [], []
    for name in FILES:
        after = load(after_dir / name)
        if after is None:
            sys.exit(f"{after_dir / name} is missing: nothing was generated")
        before = load(before_dir / name)
        if before is None:
            rows.append(f"| `{name}` | (none) | {len(after):,} | | | {app_rules(after):,} |")
            continue
        added, removed = after - before, before - after
        rows.append(
            f"| `{name}` | {len(before):,} | {len(after):,} | {len(added):,} | {len(removed):,} "
            f"| {app_rules(before):,} → {app_rules(after):,} |"
        )
        details.append(f"**`{name}`**\n\n- Added most: {largest(added)}\n- Removed most: {largest(removed)}")

    print("| File | Rules before | Rules after | Added | Removed | App rules |")
    print("|---|---:|---:|---:|---:|---:|")
    print("\n".join(rows))
    if details:
        print()
        print("\n\n".join(details))


if __name__ == "__main__":
    main()
