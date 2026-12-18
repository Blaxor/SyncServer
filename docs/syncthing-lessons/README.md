# Lessons from Syncthing bug reports

Syncthing is the closest open-source tool to NodeFileSync. Its bug reports show what goes wrong in real file sync,
so every one was read and turned into a test or a note here. These tests are extra: each deliverable still adds its own 50+ cases.

Source: all GitHub issues labelled `bug` at https://github.com/syncthing/syncthing/issues, open and closed, read on
2026-12-04 (1,978 issues, pull requests left out). The issue numbers live only in these docs, never in the code.

## Result

| Where it goes | Issues | File |
|---|---:|---|
| Tested now (D1 to D5 code) | 686 | [tested-now.md](tested-now.md) |
| D3 join, pull, two-way sync | 0 (84 handled: 72 in tested-now, 9 not applicable, 3 moved to D4) | [tested-now.md](tested-now.md) |
| D4 deletions, renames, unshare | 0 (120 handled: 110 in tested-now, 10 not applicable) | [tested-now.md](tested-now.md) |
| D5 watcher, delay, rescans, status, retries | 0 (142 handled: 121 in tested-now, 20 not applicable, 1 moved to D6) | [tested-now.md](tested-now.md) |
| D6 swarm transfer | 16 | [later-deliverables.md](later-deliverables.md) |
| D7 access | 18 | [later-deliverables.md](later-deliverables.md) |
| D8 tokens, quotas, retention, container | 9 | [later-deliverables.md](later-deliverables.md) |
| D9 server rebuild | 0 | |
| Not applicable (no equivalent feature) | 1,249 | [not-applicable.md](not-applicable.md) |

Of the 686 tested now: 504 tested and passing, 13 where NodeFileSync has the same bug (test disabled), and
169 duplicates of another issue's lesson. In all: **506 new test methods in 57 classes** named `SyncthingLessons*Test`,
1 to 3 per lesson; 504 pass and 3 are `@Disabled` until the bugs below are fixed. The D3 lessons (72 issues) were tested with D3 and live in
`SyncthingLessonsTwoWay*Test`, `SyncthingLessonsJoinTest` and `SyncthingLessonsHashReuseTest`. The D4 lessons (120 issues) live in `SyncthingLessonsDeletionsRootTest`, `SyncthingLessonsDeletionsApplyTest`, `SyncthingLessonsDeletionsRenameTest`, `SyncthingLessonsDeletionsRemoveTest` (client-cli) and `SyncthingLessonsDeletionsChunksTest` (server-core); some are also covered by the D4 test cases in TEST-PLAN. The D5 lessons (121 issues) live in `SyncthingLessonsAgentScheduleTest`, `SyncthingLessonsAgentWatcherTest`, `SyncthingLessonsAgentSyncTest` and `SyncthingLessonsAutostartTest` (client-cli).

Tracking: [by-test.md](by-test.md) lists the Syncthing issues each test covers (check it before changing or removing a test);
[issues.csv](issues.csv) has one row per issue (where it went, status, tests) so the next sync can skip the issues already handled
and pick up only new ones.

Run them alone: `mvn test -Dtest='SyncthingLessons*' -Dsurefire.failIfNoSpecifiedTests=false`.

## Bugs found in NodeFileSync

Each has a disabled test with the reason in `@Disabled("Bug: ...")`. Fix the code, then remove `@Disabled`.

| Jira | Area | Bugs |
|---|---|---|
| NFILESYNC-59 | Server share safety | index cache trusted over the files (may be intended; needs a decision) |
| NFILESYNC-61 | Two-way sync (D3) | open: a name that differs from a local name only by Unicode form is one file under the newest-wins rule, but the test expects it reported as a clash (`namesThatDifferOnlyByUnicodeFormAreReportedAsAClashAndNothingIsOverwritten`, left disabled; needs a decision) |
| NFILESYNC-62 | Scan speed (D3) | every scan rehashes every file (no size and mtime reuse); conflicts with the test that a same-size, same-time change is caught, so it needs a decision first |

Fixed: the five agent bugs listed under NFILESYNC-64 (the own-writes list was never pruned; an excluded file that cannot be read was listed as not ready and kept the folder retrying; the watcher thread ended silently when its listener threw) were fixed by NFILESYNC-64. The other two needed no change: the retry wait is capped at 5 minutes and the status shows `changing` while a change waits for the send delay, both since NFILESYNC-67; their tests are enabled.

Fixed: the two-way name and type clash bugs under NFILESYNC-61 (a file received into a folder whose path is a local file failed the whole sync with a raw I/O error; a received file whose local name differs only by Unicode form was written as a second file) were fixed by NFILESYNC-61, apart from the one open test above. Suggested answer: drop the clash expectation; both names are the same file, so newest wins and nothing is reported.

Fixed: four of the five server share safety bugs listed under NFILESYNC-59 (missing share folder made the writer throw; plain file in place of the share folder made share creation throw; folder marker not checked; unreadable index not rebuilt) were fixed by NFILESYNC-59. Still open from that list, test left disabled: the index cache is trusted over the files (`filesMissingBehindALeftoverIndexCacheAreWrittenAgain`). Fixing it means scanning the share's folder on every write, or watching it for changes; that is a product decision (the cache is meant to be rebuilt only when missing or unreadable). Suggested answer: keep the cache, and let the server's timer rescan of its own share files refresh it.

Fixed: the six file write bugs listed under NFILESYNC-58 (rebuilt or replaced files lost their mode to a 0600 temp file; every move failure reported as "file still open" with the cause dropped; a symlinked state file replaced by a regular file; temp files of an interrupted write never removed; folder registry rewritten in place instead of temp file plus atomic move; chunk store prune ignored partial uploads) were fixed by NFILESYNC-58.

Fixed: the four name and exclude bugs listed under NFILESYNC-57 (escaped `\[` `\]` broken by the normalizer; exclude patterns not NFC-normalised, both directions; sharp s folded to SS instead of 1:1; no 255-byte UTF-8 name length limit) were fixed by NFILESYNC-57.

Fixed: the five folder scan bugs listed under NFILESYNC-56 (stack overflow on a very deep tree; a file deleted mid-scan reported as refused; excluded folders still walked; names not converted to NFC; case-clash sibling folder included) were fixed by NFILESYNC-56.

Fixed: the four deletion bugs listed under NFILESYNC-63 (a delete that could not be applied came back; a path that changes between file, folder and link never synced; a case-only rename never synced; renaming a folder uploaded every file again) were fixed by NFILESYNC-65 and NFILESYNC-66.

Fixed: the six startup and CLI bugs listed under NFILESYNC-60 (a taken server port gave a raw I/O error; an empty user home gave a relative state folder; `enroll` again replaced the stored credentials without asking; `--help` worked only on the top-level command; a registry entry missing `enabled` or the send delay loaded with wrong defaults; a registry entry missing its path gave a NullPointerException) were fixed by NFILESYNC-60.

## How it was done

1. Every bug issue was triaged against the design (`now`, a later deliverable, or not applicable), with the lesson,
   how the bug showed up, and up to 3 test ideas.
2. The `now` issues were rechecked against the real code; duplicates were merged and the ones that need unbuilt code were moved.
3. Tests were written against the real classes with temporary folders, and the full suite was run in Docker.

When a later deliverable starts, take its section of [later-deliverables.md](later-deliverables.md), write the tests
listed there, and move the rows to tested-now.md.
