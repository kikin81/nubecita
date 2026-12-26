#!/usr/bin/env python3
"""Claude Code PreToolUse hook: block edits to Room schemas already on `main`.

Room exports one `schemas/<database class>/<version>.json` per database version.
Once a version is on `main` it can ship, and `@AutoMigration` and the migration
tests read that file as the record of what is on users' devices. Editing it makes
them pass against a database nobody has.

Registered for `Edit|Write` in `.claude/settings.json`. Exit 2 blocks the call and
shows stderr to Claude; exit 0 allows it. A schema for a new version is allowed.
"""

import json
import re
import subprocess
import sys
from pathlib import Path

SCHEMA = re.compile(r"(?:^|/)schemas/[^/]+/\d+\.json$")
# Remote first: a local `main` is often behind, or missing in a fresh clone.
MAIN_REFS = ("refs/remotes/origin/main", "refs/heads/main")


def git(cwd, *args):
    return subprocess.run(["git", "-C", str(cwd), *args], capture_output=True, text=True)


def block(message):
    print(message, file=sys.stderr)
    sys.exit(2)


def main():
    event = json.load(sys.stdin)
    file_path = event.get("tool_input", {}).get("file_path")
    if not file_path:
        return
    # Resolve first, so `..` and symlinks can't hide a schema path.
    path = (Path(event.get("cwd") or ".") / file_path).resolve()
    if not SCHEMA.search(path.as_posix()):
        return

    # Ask the checkout that holds the file, which in a worktree is not
    # necessarily CLAUDE_PROJECT_DIR.
    folder = next(parent for parent in path.parents if parent.is_dir())
    top = git(folder, "rev-parse", "--show-toplevel")
    if top.returncode != 0:
        return
    root = Path(top.stdout.strip()).resolve()
    schema = path.relative_to(root).as_posix()

    refs = [ref for ref in MAIN_REFS if git(root, "rev-parse", "--verify", "--quiet", ref).returncode == 0]
    if not refs:
        block(
            f"Blocked: can't tell whether {schema} is already on main, because this clone has no main branch. "
            "Run `git fetch origin main:refs/remotes/origin/main`, then try again."
        )
    if any(git(root, "cat-file", "-e", f"{ref}:{schema}").returncode == 0 for ref in refs):
        block(
            f"Blocked: {schema} is already on main, so that database version may be on users' devices. "
            "Room's migrations and migration tests rely on this file matching what shipped. "
            "To change the schema, leave this file alone: change the entities, raise the @Database version, "
            "add an @AutoMigration (or a manual Migration), and build so Room exports the new version's JSON. "
            "See .claude/rules/database.md."
        )


if __name__ == "__main__":
    main()
