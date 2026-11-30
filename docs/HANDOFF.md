# NodeFileSync — Handoff note — 2026-11-30

Branch: `feature/generalized-sync` (off `master`). Remote: `Blaxor/SyncServer`.

## State
- **Design is complete and approved. Nothing is built.** Building starts only when the user says so.
- Documents (this is the order to read them):
  1. `docs/superpowers/specs/2026-11-29-nodefilesync-v1-design.md` (wins over everything else)
  2. `docs/superpowers/specs/2026-11-29-nodefilesync-cli-manual.md`
  3. `docs/TEST-PLAN.md` (at least 50 new automated cases per deliverable)
  4. `docs/BEST-PRACTICES.md`
  5. `docs/ARCHITECTURE.md` (background; superseded where it differs)
- Proposal review: `docs/reviews/2026-11-29-nodefilesync-v1/report.md` and `user-decisions.md`. The review folder is meant to stay uncommitted.
- Last commit `2cc8fa5`. **The documents above are not committed or pushed** (README and ARCHITECTURE modified; the rest untracked).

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
- Images to pull before D1 (approved 2026-11-30): `maven:3.9.9-eclipse-temurin-25`, `eclipse-temurin:25-jre`. Build switched from Java 17 to Java 25 at the user's request (2026-11-30); design doc and ARCHITECTURE.md updated.

## Next
Start prompt for the build session: `docs/START-PROMPT.md`.

## Environment notes
- No JDK or Maven here; builds run in containers (rules in `/data/CLAUDE.md`).
- Push with `GIT_CONFIG_GLOBAL=/data/env/main-server/claude-config/gitconfig git push ...`.
- During the review, several sub-agents made stray calls to session-control and messaging tools with placeholder IDs. All were rejected or cancelled. Restrict those tools if the review skill is run again.

## Code today (unchanged)
Legacy client/server and prototypes are deleted (commit `7853007`). Remaining: `FileHandler` (does not compile: `Main.java`) and `data-schema-definition`. D1 replaces this with the `nodefilesync-*` Maven modules.
