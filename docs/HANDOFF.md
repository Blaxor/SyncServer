# NodeFileSync — Handoff note — 2026-12-04

Remote: `Blaxor/SyncServer`. Long-lived branches: `develop` (PRs target it) and `master`.
Current work: `feature/epic/NFILESYNC-19-two-way-sync-and-join` (D3), local, not pushed.

## State
- **D1 and D2 are merged into `develop`.** The Syncthing lesson tests (NFILESYNC-55, PR #4) are merged too.
- **D3 (two-way sync and empty-folder join, NFILESYNC-19) is done. In Review By Human.** Commits on the epic branch:
  `5eb6a15` design update, `12407de` folder names with groups (-54), `f26fa5b` two-way sync and join (-31),
  `621b15f` join, sync and status commands (-14), `ecdb5dc` D3 test cases and Syncthing lessons (-32), plus a docs commit.
- Full suite: 898 runs, 0 failures, 35 skipped (all skips are `@Disabled("Bug: ...")` Syncthing-lesson tests).
  System test `system-test/run.sh`: 32 passed.
- Test plan: `docs/TEST-PLAN.md`, D1 145 + D2 279 + D3 98 cases; manual checklists D1-M*, D2-M1..M8, D3-M1..M9.
- Modules: proto, core, server-core, client-cli, server-cli. Java 25, image `maven:3.9.11-eclipse-temurin-25`.
- Documents (read in this order):
  1. `docs/superpowers/specs/2026-11-29-nodefilesync-v1-design.md` (wins over everything else)
  2. `docs/superpowers/specs/2026-11-29-nodefilesync-cli-manual.md`
  3. `docs/TEST-PLAN.md`
  4. `docs/BEST-PRACTICES.md`
  5. `docs/syncthing-lessons/README.md` (lessons per deliverable; take the next deliverable's section when it starts)
  6. `docs/ARCHITECTURE.md` (background; superseded where it differs)
- `docs/reviews/` stays uncommitted.

## Open
- Bugs To Do, each with disabled tests: NFILESYNC-56 folder scan, -57 names and excludes, -58 file writes,
  -59 server share safety, -60 startup and CLI, -61 two-way sync name/type clashes, -62 scan rehashes every file
  (needs a decision: speed vs catching same-size, same-time changes).
- D3 choices made: a file deleted locally does not come back unless the server copy changes ("drift" rule).
  `folder list --available` shows every share to every enrolled device until D7 adds per-device access;
  a device still receives only the shares it joined.
- Test-mode setting `NODEFILESYNC_TEST_CLOCK_OFFSET_SECONDS` fakes a client clock offset (CLI manual).
- Manual Jira step: remove the old link "-48 blocks -49".
- **Known gaps (review of 2026-11-30). The user chose to leave them; raise one only when the task in hand hits it.** Suggested fix in brackets:
  1. D9: `admin recover` needs empty volumes, but the running service already writes to the state volume. [empty = no devices, no folders, empty files volume; recover goes through the control channel]
  2. D4/D7: deletion notes ignore read-only members, so a lagging read-only device keeps a deleted file for good. [read-only members count too; retention bounds the wait]
  3. D4: the 60 s deletion hold is undefined for manual `sync` before the agent exists (D5). [`sync` waits out the hold and shows it]
  4. D3-D7: the server does not notice edits made directly in its own share files (not built in D3). [server rescans on admin start and on a timer; watcher in D5] — asked the user 2026-12-04.
  5. D2/D7: server `status`, `access`, `sync` are not covered by the D2 admin-only channel. [channel carries every server command]
  6. D6: peer address and port, and containers or firewalls that block direct connections, are not specified. [configurable port; fall back to server; D6 open question]
  7. Small: no `folder remove` before D4; `recover accept` missing from the command table; `-13` lacks a blocker link on `-12`.
- Commit and push: only when the user asks.

## Next
D4 (deletions, renames, unshare) after the user reviews D3. Its Syncthing lessons: `docs/syncthing-lessons/later-deliverables.md`, D4 section (120 issues).

## Environment notes
- No JDK or Maven here; builds run in containers (rules in `/data/CLAUDE.md`; command in TEST-PLAN or the D3 worker brief:
  copy the repo with `git ls-files -co --exclude-standard -z | xargs -0 cp --parents -t <dir>`, no rsync).
- Push with the credential store file in `/data/env/main-server/claude-config/` (never print the token).
