# Lessons from Syncthing bug reports

Syncthing is the closest open-source tool to NodeFileSync. Its bug reports show what goes wrong in real file sync,
so every one was read and turned into a test or a note here. These tests are extra: each deliverable still adds its own 50+ cases.

Source: all GitHub issues labelled `bug` at https://github.com/syncthing/syncthing/issues, open and closed, read on
2026-12-04 (1,978 issues, pull requests left out). The issue numbers live only in these docs, never in the code.

## Result

| Where it goes | Issues | File |
|---|---:|---|
| Tested now (D1 to D4 code) | 565 | [tested-now.md](tested-now.md) |
| D3 join, pull, two-way sync | 0 (84 handled: 72 in tested-now, 9 not applicable, 3 moved to D4) | [tested-now.md](tested-now.md) |
| D4 deletions, renames, unshare | 0 (120 handled: 110 in tested-now, 10 not applicable) | [tested-now.md](tested-now.md) |
| D5 watcher, delay, rescans, status, retries | 142 | [later-deliverables.md](later-deliverables.md) |
| D6 swarm transfer | 15 | [later-deliverables.md](later-deliverables.md) |
| D7 access | 18 | [later-deliverables.md](later-deliverables.md) |
| D8 tokens, quotas, retention, container | 9 | [later-deliverables.md](later-deliverables.md) |
| D9 server rebuild | 0 | |
| Not applicable (no equivalent feature) | 1,229 | [not-applicable.md](not-applicable.md) |

Of the 565 tested now: 351 tested and passing, 50 where NodeFileSync has the same bug (test disabled), and
164 duplicates of another issue's lesson. In all: **444 new test methods in 53 classes** named `SyncthingLessons*Test`,
1 to 3 per lesson; 402 pass and 42 are `@Disabled` until the bugs below are fixed. The D3 lessons (72 issues) were tested with D3 and live in
`SyncthingLessonsTwoWay*Test`, `SyncthingLessonsJoinTest` and `SyncthingLessonsHashReuseTest`. The D4 lessons (120 issues) live in `SyncthingLessonsDeletionsRootTest`, `SyncthingLessonsDeletionsApplyTest`, `SyncthingLessonsDeletionsRenameTest`, `SyncthingLessonsDeletionsRemoveTest` (client-cli) and `SyncthingLessonsDeletionsChunksTest` (server-core); some are also covered by the D4 test cases in TEST-PLAN.

Tracking: [by-test.md](by-test.md) lists the Syncthing issues each test covers (check it before changing or removing a test);
[issues.csv](issues.csv) has one row per issue (where it went, status, tests) so the next sync can skip the issues already handled
and pick up only new ones.

Run them alone: `mvn test -Dtest='SyncthingLessons*' -Dsurefire.failIfNoSpecifiedTests=false`.

## Bugs found in NodeFileSync

Each has a disabled test with the reason in `@Disabled("Bug: ...")`. Fix the code, then remove `@Disabled`.

| Jira | Area | Bugs |
|---|---|---|
| NFILESYNC-56 | Folder scan | stack overflow on very deep trees; file deleted mid-scan reported as refused; excluded folders still walked; names not converted to NFC; case-clash sibling folder included |
| NFILESYNC-57 | Names and excludes | escaped `\[` `\]` broken by the normalizer; exclude patterns not NFC-normalised; sharp s folds to SS; no name length limit |
| NFILESYNC-58 | File writes | rebuilt files lose their mode (0600 temp file); every move failure reported as "file still open", cause dropped; symlinked state file replaced by a regular file; temp files of an interrupted write never removed; folder registry rewritten in place; chunk store prune ignores partial uploads |
| NFILESYNC-59 | Server share safety | missing share folder throws; plain file in place of the share folder throws; missing marker not checked; index cache trusted over the files (may be intended); unreadable index not rebuilt |
| NFILESYNC-61 | Two-way sync (D3) | a file received into a folder whose path is a local file fails the sync with a raw I/O error instead of leaving the entry untaken; a received name that differs from a local name only by Unicode form is written as a second file |
| NFILESYNC-62 | Scan speed (D3) | every scan rehashes every file (no size and mtime reuse); conflicts with the test that a same-size, same-time change is caught, so it needs a decision first |
| NFILESYNC-63 | Deletions (D4) | a delete that could not be applied is forgotten and reported as applied, so the file comes back; a path that changes between file, folder and link never syncs; a case-only rename never syncs; renaming a folder uploads every file again |
| NFILESYNC-60 | Startup and CLI | port already in use gives a raw error; empty user home gives a relative state folder; `enroll` again overwrites credentials; `--help` only on the top-level command; registry entry missing fields gets wrong defaults or a NullPointerException |

## How it was done

1. Every bug issue was triaged against the design (`now`, a later deliverable, or not applicable), with the lesson,
   how the bug showed up, and up to 3 test ideas.
2. The `now` issues were rechecked against the real code; duplicates were merged and the ones that need unbuilt code were moved.
3. Tests were written against the real classes with temporary folders, and the full suite was run in Docker.

When a later deliverable starts, take its section of [later-deliverables.md](later-deliverables.md), write the tests
listed there, and move the rows to tested-now.md.
