# NodeFileSync — Handoff note — 2026-12-25

Remote: `Blaxor/SyncServer`. `develop` is the default branch and the PR target; `master` is production (release only when asked).
Current work: D6 swarm transfer, epic branch `feature/epic/NFILESYNC-22-swarm-transfer`, tasks in the order -40, -39, -16, -41. The tickets between devices (-40), the swarm (-39), the cleanup of leftover downloads (-16), the full-disk fix (-71) and the tests and regression run (-41) are built. Nothing of D6 is pushed yet.

## State
- **D1 to D5, their bug fixes and the error codes (-70) are merged into `develop`** and in Internal Testing.
  - D4 commits: `a3d5cb2` deletion notes (-33), `2536222` apply deletions with 60 s hold, `status --deleted` (-34),
    `66b3e07` `folder remove` and `admin folder unshare` (-35), `00a6be9` D4 tests and lessons (-36).
  - D5 commits: `cde705a` `run` agent with watcher and checks (-15), `87cf493` control channel, stop, install,
    status, logs (-37), `fd3b403` D5 tests and lessons (-38), `17aac2f` release jars, README setup guide, game-save run (-17).
- Full suite: 1570 runs, 0 failures, 0 skipped (2026-12-25, with all of D6).
  One client test failed once in a full run on 2026-12-24 and its name was lost; it was not seen again in repeated runs.
  Two races found while looking for it are fixed. `/data/projects/NodeFileSync/tools/mvnt.sh` now keeps the reports of a failed run.
  System test `system-test/run.sh`: 41 passed, 0 failed, three runs in a row (2026-12-25, with all of D6). Its check now fails at the first failing step; before, it looked only at the last one.
- Release jars: `mvn -B -DskipTests package` → `nodefilesync-client-cli/target/release/nodefilesync-client.jar`,
  `nodefilesync-server-cli/target/release/nodefilesync-server.jar`.
- Test plan: `docs/TEST-PLAN.md`, total 960 cases; manual checklists D1-M*, D2-M1..M8, D3-M1..M9, D4-M1..M14, D5-M1..M25, D6-M1..M8 (not run;
  D5-M20..M25 is the real Windows/Linux game-save check).
- Modules: proto, core, server-core, client-cli, server-cli. Java 25, image `maven:3.9.11-eclipse-temurin-25`.
- Documents (read in this order):
  1. `docs/superpowers/specs/2026-11-29-nodefilesync-v1-design.md` (wins over everything else)
  2. `docs/superpowers/specs/2026-11-29-nodefilesync-cli-manual.md`
  3. `docs/TEST-PLAN.md`
  4. `docs/BEST-PRACTICES.md`
  5. `docs/syncthing-lessons/README.md` (lessons per deliverable; take the next deliverable's section when it starts)
  6. `docs/TROUBLESHOOTING.md` (every error code; a new error needs a new `ErrorCode` and a row here)
  7. `docs/ARCHITECTURE.md` (background; superseded where it differs)
- `docs/reviews/` stays uncommitted.

## Open
- Bug fixes 2026-12-18..20 (merged): -56 `e6fea56`, -57 `6b29598`,
  -58 `bb6ab6d`, -59 `9f5ecf6`, -60 `7ac2d95`, -61 `4dcdbb3`, -64 `f673ffd`, -62 `ce7c067`; -63 was already fixed by -65/-66.
  Suite 1391 runs, 0 failures, 0 skipped; system test 37 passed. No `@Disabled` tests left.
  User decisions 2026-12-20 (design doc): scan reuses the hash when size and mtime are unchanged; server index cache kept,
  refreshed by its rescan; names differing only by Unicode form are one file, newest wins.
  Side effect: a change that keeps size and mtime (for example a file made unreadable) is not noticed until the file changes; the executable flag is still read on every scan. The hash memory is pruned to the files each scan saw.
  NFILESYNC-52 (server holds a whole file in memory) is in Internal Testing: humans own it.
- D3 "drift" rule ended in D4: a local delete is now sent (after a 60 s hold).
- D4/D5 choices made by default (recorded in design doc sections 6, 7 and the agent section): lagging member alerted after 5 min;
  lost state checked against what the device last reported; no journal, deletion notes stay until the device reports the applied version;
  Windows client uses a Unix-domain socket, not a named pipe; `folder remove` needs `--yes` while the agent runs;
  Linux autostart without login needs `loginctl enable-linger` (printed only).
- User decisions of 2026-12-13, built as follow-ups (merged): failed delete stays pending (-65); type changes,
  case-only and folder renames (-66); retry cap 5 min, "changing" status, device names (-67); server watches its own shares (-68).
- Open points: a server-side rename to a refused name still deletes the old name after the hold (documented);
  a lost index.pb with a populated manifest makes earlier server edits count as written (not in the design doc yet).
  `folder list --available` shows every share to every enrolled device until D7 adds per-device access;
  a device still receives only the shares it joined.
- Test-mode setting `NODEFILESYNC_TEST_CLOCK_OFFSET_SECONDS` fakes a client clock offset (CLI manual).
- Manual Jira step: remove the old link "-48 blocks -49".
- **Known gaps (review of 2026-11-30). The user chose to leave them; raise one only when the task in hand hits it.** Suggested fix in brackets:
  1. D9: `admin recover` needs empty volumes, but the running service already writes to the state volume. [empty = no devices, no folders, empty files volume; recover goes through the control channel]
  2. D4/D7: deletion notes ignore read-only members, so a lagging read-only device keeps a deleted file for good. [read-only members count too; retention bounds the wait]
  3. D4: the 60 s deletion hold is undefined for manual `sync` before the agent exists (D5). [`sync` waits out the hold and shows it]
  4. ~~D3-D7: the server does not notice edits made directly in its own share files.~~ RESOLVED 2026-12-13: the server watches its shares like a device (design doc section 4, "The server is also a device").
  5. D2/D7: server `status`, `access`, `sync` are not covered by the D2 admin-only channel. [channel carries every server command]
  6. ~~D6: peer address and port.~~ DECIDED 2026-12-24: one fixed port, 7444, changeable; an unreachable device is replaced by the server (design doc section 4).
  7. Small: no `folder remove` before D4; `recover accept` missing from the command table; `-13` lacks a blocker link on `-12`.
- Commit and push: only when the user asks.

## Next
The user reviews D6 (epic -22, all tasks In Review By Human); push and open the pull request to `develop` when the user asks. User decisions 2026-12-24: the port above; no limit on abandoned download data. Syncthing lessons: `docs/syncthing-lessons/later-deliverables.md`, D6 section. Then D7 (agent access).

## Environment notes
- No JDK or Maven here; builds run in containers (rules in `/data/CLAUDE.md`; command in TEST-PLAN or the D3 worker brief:
  copy the repo with `git ls-files -co --exclude-standard -z | xargs -0 cp --parents -t <dir>`, no rsync).
- Push with the credential store file in `/data/env/main-server/claude-config/` (never print the token).
