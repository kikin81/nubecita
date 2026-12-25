# Agent Instructions

The project guide is [`CLAUDE.md`](CLAUDE.md). Read it first: build and test commands, workflow, branch and commit rules, architecture and conventions.

Rules for one area are in `.claude/rules/*.md`, and the index at the end of `CLAUDE.md` says what each covers. Claude Code loads them by itself; other agents don't, so before editing files, read each rule whose `paths:` header matches them. Longer procedures are in `.claude/skills/<name>/SKILL.md`; `bd-workflow` covers starting, finishing and landing work.

Claude Code does not read this file, because `CLAUDE.md` exists. Put project rules there, not here.

## Shell commands

Use non-interactive forms. `cp`, `mv` and `rm` may be aliased to `-i`, which hangs waiting for an answer: use `cp -f`, `mv -f`, `rm -f`. Use `ssh` and `scp` with `-o BatchMode=yes`, `apt-get` with `-y`, and `brew` with `HOMEBREW_NO_AUTO_UPDATE=1`.

<!-- BEGIN BEADS INTEGRATION v:1 profile:minimal hash:ca08a54f -->
## Beads Issue Tracker

This project uses **bd (beads)** for issue tracking. Run `bd prime` to see full workflow context and commands.

### Quick Reference

```bash
bd ready              # Find available work
bd show <id>          # View issue details
bd update <id> --claim  # Claim work
bd close <id>         # Complete work
```

### Rules

- Use `bd` for ALL task tracking — do NOT use TodoWrite, TaskCreate, or markdown TODO lists
- Run `bd prime` for detailed command reference and session close protocol
- Use `bd remember` for persistent knowledge — do NOT use MEMORY.md files

## Session Completion

**When ending a work session**, you MUST complete ALL steps below. Work is NOT complete until changes are pushed to a remote feature branch and a pull request is open.

**MANDATORY WORKFLOW:**

1. **File issues for remaining work** - Create issues for anything that needs follow-up
2. **Run quality gates** (if code changed) - Tests, linters, builds
3. **Update issue status** - Close finished work, update in-progress items
4. **PUSH BRANCH & OPEN PR** - This is MANDATORY:
   ```bash
   bd dolt push
   git push -u origin <branch-name>
   gh pr create --title "<title>" --body "<body>"  # if not already created
   ```
5. **Clean up** - Clear stashes, verify working tree is clean
6. **Verify** - All changes committed, pushed to feature branch, and PR opened
7. **Hand off** - Provide PR link and context for next session

**CRITICAL RULES:**
- **NEVER push directly to `main`** — all code changes MUST go through a feature branch and a pull request.
- Work is NOT complete until `git push -u origin <branch-name>` succeeds AND the pull request is opened (or updated).
- NEVER stop before pushing the branch and opening the PR - that leaves work stranded locally
- NEVER say "ready to push when you are" or "ready to create a PR when you are" - YOU must push the branch and open the PR
- If push or PR creation fails, resolve and retry until it succeeds
<!-- END BEADS INTEGRATION -->
