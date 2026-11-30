# NodeFileSync — Handoff note — 2026-11-30

Branch: `feature/generalized-sync` (off `master`). Remote: `Blaxor/SyncServer`.

## State
- **D1 (clean build, local folder scan) is done. In Review By Human.** D2-D9 not started.
- Modules: `nodefilesync-parent` (root), `nodefilesync-proto`, `nodefilesync-core`, `nodefilesync-client-cli` (CLI: `folder add/list/exclude`, `check`, `status`).
- 166 automated tests, 0 failures. Cumulative regression suite catalogued in `docs/TEST-PLAN.md` as D1-001..D1-137, plus manual checklist D1-M1..D1-M8 (command + expected result per step).
- Commits on `feature/generalized-sync`: `b473b72`(-3) `b95a69c`(-4) `6592005`(-5) `c8fa24d`(-6) `11ac5e0`(-7) `c537dc5`+`24703bb`(-26) `c6700b8`(-27), on top of `-2`'s module-layout commits. Not pushed.
- Documents (this is the order to read them):
  1. `docs/superpowers/specs/2026-11-29-nodefilesync-v1-design.md` (wins over everything else)
  2. `docs/superpowers/specs/2026-11-29-nodefilesync-cli-manual.md`
  3. `docs/TEST-PLAN.md`
  4. `docs/BEST-PRACTICES.md`
  5. `docs/ARCHITECTURE.md` (background; superseded where it differs)
- Proposal review: `docs/reviews/2026-11-29-nodefilesync-v1/report.md` and `user-decisions.md`. The review folder is meant to stay uncommitted.

## Open
- Jira (`NFILESYNC`) was updated to match the design on 2026-11-30 (descriptions, plus a comment on each of the nine epics). All issues are still To Do.
- Decided 2026-11-30: D2 gets a minimal control channel for the server `admin` commands; D5 (`-37`) extends it to the client agent.
- Webhook alerts (`-48`) moved out of D8 on 2026-11-30: nice to have, built after D9; message format open.
- Manual Jira step: remove the old link "-48 blocks -49" (no tool for removing links).
- **Known gaps (review of 2026-11-30). The user chose to leave them; raise one only when the task in hand hits it.** Suggested fix in brackets:
  1. D9: `admin recover` needs empty volumes, but the running service already writes to the state volume. [empty = no devices, no folders, empty files volume; recover goes through the control channel]
  2. D4/D7: deletion notes ignore read-only members, so a lagging read-only device keeps a deleted file for good. [read-only members count too; retention bounds the wait]
  3. D4: the 60 s deletion hold is undefined for manual `sync` before the agent exists (D5). [`sync` waits out the hold and shows it]
  4. D2-D7: nothing says how the server notices edits to its own files (watcher/rescan is D5). [server rescans on admin start and on a timer from D3; watcher in D5]
  5. D2/D7: server `status`, `access`, `sync` are not covered by the D2 admin-only channel. [channel carries every server command]
  6. D6: peer address and port, and containers or firewalls that block direct connections, are not specified. [configurable port; fall back to server; D6 open question]
  7. Small: no `folder remove` before D4; D3 does not say whether a locally deleted file returns; `recover accept` missing from the command table; `-13` lacks a blocker link on `-12`; "every enrolled device has full access until D7" only implied.
- Commit and push: only when the user asks.
- Build questions: design doc section 11.
- Build switched from Java 17 to Java 25 at the user's request (2026-11-30); design doc and ARCHITECTURE.md updated. Actual image used: `maven:3.9.11-eclipse-temurin-25` (3.9.9 has no Java 25 variant — `eclipse-temurin:25-jre` as originally approved).
- 7 known gaps listed below: none hit during D1 except "no `folder remove` before D4", which was resolved by dropping `folder remove`/`pause`/`resume` entirely from NFILESYNC-26 (not in its actual ticket scope).

## Next
D2 (control channel for server `admin` commands) is the next deliverable, blocked by D1 (now In Review By Human — needs human review before starting D2, per workflow: AI does not start work blocked on human review).

## Environment notes
- No JDK or Maven here; builds run in containers (rules in `/data/CLAUDE.md`).
- Push with `GIT_CONFIG_GLOBAL=/data/env/main-server/claude-config/gitconfig git push ...`.
- During the review, several sub-agents made stray calls to session-control and messaging tools with placeholder IDs. All were rejected or cancelled. Restrict those tools if the review skill is run again.

## Code today
D1 landed: `FileHandler`/`data-schema-definition` renamed and repackaged into `nodefilesync-core`/`nodefilesync-proto`; the non-compiling legacy `Main.java` and other dead classes are deleted; new `nodefilesync-client-cli` module added for the CLI. Full reactor builds and tests clean (166 tests).
