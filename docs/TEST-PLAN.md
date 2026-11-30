# NodeFileSync test plan — 2026-11-29

Nothing here is built yet. The user allowed as many Docker containers as tests need (2026-11-29).

## Requirement: test cases and regression (user, 2026-11-29)

- Every deliverable adds **at least 50 new test cases**; more is better, especially corner cases.
- They then join the regression suite, which only grows: at least 50 after D1, 100 after D2, 450 after D9.
- Cycle: develop, run the regression suite, fix what broke, then add the deliverable's new cases. A deliverable is finished when the whole suite passes and its manual checklist passes.
- When a regression case fails, **first decide whether it is still required** by the application. If it is not, rewrite it to match the new behaviour. If it is, fix the code.

### Rules
- A case is one distinct behaviour or corner case with its own expected result. Variants of one parameterized test count once.
- Each case has a permanent id (`D2-017`), a one-line description and the layer it runs in. All counted cases run automatically; manual checks are listed separately with ids and do not count toward the 50 per deliverable or the totals.
- Changing or removing a case needs a written reason in the change log below, citing the design decision that made it obsolete; the user is told before the deliverable is closed. A case is never skipped or disabled to get a passing run.
- A rewritten case keeps its id. A removed one is replaced, so the total never drops; the change log names the replacement case and the behaviour it covers.
- Every bug found gets a case that fails before the fix.
- An unreliable (flaky) case counts as a failure until fixed or rewritten; it is never quarantined. Diagnostic reruns are allowed, but the first run's result counts.

### Case change log

| Date | Case | Change | Reason |
|---|---|---|---|

## Layers

| Layer | Runs | Covers |
|---|---|---|
| Unit | Maven, JUnit 5 | chunker, merge, delete rules, excludes, names, permissions |
| Integration | one JVM, in-process coordinator, temp folders, controllable clock | protocol, push and pull, retries |
| System | Docker Compose, several containers | real network, restarts, failures, containers as devices |
| Manual | user's Windows PC and laptop | what Linux containers cannot show; a fixed checklist per deliverable, each step with command and expected result |

## System environment

```
                private Docker network (no published ports)
   ┌────────┬────────┬────────┬─────────┬─────────┐
 server     pc     laptop   agent-1   agent-2   intruder (never enrolled)
 
 test runner: drives devices through their CLI, compares folders by hash
```

- Each device is its own container with its own state and files under `/data/cache/containers/nodefilesync/<run>/<device>/`.
- The "pc" and "laptop" are Linux containers. They stand for devices, not for Windows.
- Sandbox rules: no published ports, no privileged mode or added capabilities, no Docker socket, user `995:983`, memory and CPU limits, removed after each run. Containers belonging to other projects are never touched.

## How failures are produced

| Failure | Method |
|---|---|
| Device offline, network split | `docker network disconnect` / `connect` |
| Crash mid-transfer or mid-delete | `docker kill`, then start |
| Disk full | size-limited tmpfs for the files folder |
| Empty or missing mount | start a device without its folder mounted |
| Clock skew | clock offset setting read by the agent in test mode (built in D3) |
| Slow transfer | bandwidth limit setting in test mode (to be built) |
| Damaged chunk or hostile path | test peer that sends bad data |
| Lost server | delete its state and start a new one |

## Scenarios per deliverable

These are the themes; each deliverable's plan lists its 50 or more cases, with a named case for every safeguard rule it builds. A deliverable is finished when its cases, all earlier ones and its manual checklist pass.

| Step | Scenarios |
|---|---|
| D1 | clean checkout builds and tests pass; small edit changes few chunks; chunker version recorded; excludes (last match wins, `!`, excluded parent, trailing `/`, `\` stored as `/`, case per platform, links); links and executable bit; unreadable folder; state lock: second process refused, released after kill, busy-lock wait |
| D2 | enroll; unknown, reused and expired token; taken and invalid device names; intruder refused; auto-join and non-empty leftover refusal; share name and path rules; add and edit reach the server; compression round trip; version mismatch; blocked names including rename to a refused name (nothing deleted) and unblock; stale index chunk; disk full; `admin` commands through the control channel of a running server, other user refused, hung server |
| D3 | empty join, non-empty join refused; both edit, newest wins; edit while offline; interrupted join resumes; stale push retried; deletes not sent; clock behind and ahead ordered by corrected UTC; warning beyond 5 minutes, sync completes; append during hashing; replace blocked then local edit before retry (edit survives) |
| D4 | offline edit against later delete (kept); delete of unchanged file; note removal after all members; lost-state device; 60 s hold; complete `rm -rf`; interrupted `rm -rf` (expected to spread); empty mount; missing and wrong-id marker; scan error subtree; never-indexed file not sent as deleted; journal replay with a re-created file; delete from a device with a wrong clock (syncs normally); folder remove (changed file kept, excluded counted, leave only, `--force`) and unshare |
| D5 | watcher, 5 s delay, 1 min check, hourly rescan; "changing" after 5 minutes; agent control channel, other user refused, hung agent; restart and autostart; game-save run PC to laptop |
| D6 | two sources feed one device directly; source dies; partial devices share; stale availability; duplicate requests at the end; damaged chunk and failing source; large folder; abandoned-chunk limit; power loss |
| D7 | request, approve, deny, revoke; revoke against approve; untrust; hostile reason text; read-only push rejected and file restored; new local file allowed; overlay not seen as edit, cleared on upgrade and revoke; peer ticket refused when expired or for another folder, and after revoke once expired |
| D8 | unattended container setup; create privilege; privilege changes; replacing token; quota refusal, shrink allowed, owner removed, bounded overshoot; retention removal, warning, downtime and restarts, returning device |
| D9 | rebuild from a trusted device; non-empty volumes refused; wrong and expired code; second device refused; read-only flag; pending delete handling; interrupted recovery; other devices rejected until enrolled again |

## Always checked after a scenario
- Folders that should match are identical by hash, links and executable bits included.
- No file disappeared that the scenario did not delete.
- No temporary or partial file appears in a synced folder, except the hidden temporary name used when a same-filesystem temporary area is impossible (never scanned or synced).
- Logs show no unexpected errors.

A randomized run (random edits, deletes, restarts and splits, then convergence) is added from D4. Its seed is printed so a failure can be replayed.

## Not covered by containers
Windows behaviour (locked files, name handling, Task Scheduler, the file watcher), real Tailscale, systemd autostart, real disks and drives. These are manual checks on the user's machines; a Windows CI runner is a possible addition and needs the user's approval.

## Images
Present: `maven:3.9.9-sapmachine-24`. Wanted, awaiting approval to pull: `maven:3.9.9-eclipse-temurin-17`, `eclipse-temurin:17-jre`.
