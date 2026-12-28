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
| 2026-12-02 | D1-009 | Rewritten: `requestResponseDataClassesAreGenerated` became `syncServiceRequestHeaderClassIsGenerated` | The design replaced the request/response DTO messages with the gRPC SyncService; the case now checks the service request header class is generated |
| 2026-12-02 | D1-010 | Rewritten: `enumerationClassIsGenerated` became `replacedDtoMessagesAreRemoved` | The design replaced the DTO messages (and their enumeration) with the gRPC SyncService; the case now checks the replaced messages are gone |
| 2026-12-04 | D2-200 | Rewritten: `nameWithSeparatorIsRefused` became `nameWithLeadingTrailingOrDoubledSeparatorIsRefused` | The design now allows `/` inside a share name (`project/in-sky`); the case checks the separator forms that are still refused |
| 2026-12-12 | D3-052 | Rewritten: `localDeleteIsNotUndoneUntilTheServerCopyChanges` became `localDeleteIsSentAndNotRestoredBySyncingAgain` | From D4 on a local deletion is a real deletion and is sent (design section 6); the case checks it is sent and not restored |
| 2026-12-12 | D3-088 | Rewritten: `deletesAreNeverSentToTheServerOrOtherDevices` became `aDeleteIsSentToTheServerAndTheServerCopyIsRemoved` | Same decision: the "drift" rule ended with D3; the case checks the delete reaches the server and removes the share copy |
| 2026-12-12 | D4-026 | Rewritten: `anotherDeviceKeepsItsUnchangedFileAndDoesNotSendItBack` became `anotherDeviceRemovesItsUnchangedFileAndDoesNotSendItBack` | Applying deletions is built: the unchanged file is removed on the other device and still not sent back |
| 2026-12-04 | Lesson test `shareNamesWithSeparatorsOrDotDotAreRefusedBeforeAnyPathIsBuilt` | Renamed `shareNamesWithDotPartsOrAbsolutePathsAreRefusedBeforeAnyPathIsBuilt`; `a/b` and `a\\b` removed from its list | Same design decision: those are now valid names; the path-escape names stay refused |
| 2026-12-20 | Lesson test `sameSizeAndMtimeWithDifferentContentGetsADifferentChecksum` | Rewritten as `aChangeIsCaughtOnceTheSizeOrTheModificationTimeDiffers` | Decision 2026-12-20: a scan reuses the stored hash when size and modification time are unchanged, so a change is caught once either differs |
| 2026-12-20 | Lesson test `namesThatDifferOnlyByUnicodeFormAreReportedAsAClashAndNothingIsOverwritten` | Rewritten as `aNewerLocalFileWhoseNameDiffersOnlyByUnicodeFormIsKeptAndNothingIsReportedAsAClash` | Decision 2026-12-20: names that differ only by Unicode form are one file and the newest wins |
| 2026-12-20 | Lesson test `filesMissingBehindALeftoverIndexCacheAreWrittenAgain` | Rewritten as `filesMissingBehindALeftoverIndexCacheAreWrittenAgainAfterTheShareIsRescanned` | Decision 2026-12-20: the index cache is kept and refreshed by the server's rescan of its share |
| 2026-12-20 | `DeletionDetectionTest#aLockedFileThatCannotBeReadIsNotSentAsDeleted`, `AgentSyncTest#anUnreadableFileIsNotReadyNeverDeletedAndSentOnceItCanBeRead`, lesson test `aLockedFileKeepsTheFolderRetryingNotIdleAndLeavesWhenItIsFixedOrRemoved` | The file's modification time is changed when it is locked | A file whose size and time are unchanged is not read again, so a lock that changes neither is not noticed; a real lock comes with a write
| 2026-12-25 | Lesson test `failedRenameKeepsTheVerifiedAssembledFileOnDisk` | Rewritten as `afterAFailedRenameTheFileIsPutInPlaceWithoutDownloadingAgain` | The assembled copy has a random name and was never used again, so it only took space; the good data is kept as chunks, and the case checks that a retry uses them without a download |
| 2026-12-25 | System case D2-308 | Expects "sent 3 entries" instead of "sent 2 entries" | The case changes two files and adds one, so 3 was always right; the old check of the system test did not notice the wrong number |

## Syncthing lesson tests (2026-12-04)

Extra regression tests drawn from every Syncthing bug report (`SyncthingLessons*Test`, 522 methods in 57 classes). They do not count toward the 50 per deliverable and have no case ids; the map from issue to test is in `docs/syncthing-lessons/`.
42 of them found the same bug in NodeFileSync. They were written `@Disabled("Bug: ...")` until each bug was fixed; as of 2026-12-20 all are fixed and none is disabled.
Later deliverables take their rows from `docs/syncthing-lessons/later-deliverables.md` (D4 is done).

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
| D6 | two sources feed one device directly; source dies; partial devices share; stale availability; duplicate requests at the end; damaged chunk and failing source; large folder; device port blocked; power loss |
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
Build switched to Java 25 (2026-11-30). In use: `maven:3.9.11-eclipse-temurin-25` (`3.9.9` has no Java 25 variant).

## D1 cases (NFILESYNC-27)

137 automated cases, `D1-001` to `D1-137`, all Unit layer (JUnit 5, `mvn test`, no network — D1 has no coordinator yet). Variants of one parameterized test (`WindowsNameValidatorTest#validNamesPass`, `#forbiddenCharactersAreRefused`, `#reservedDeviceNamesAreRefused`) count once each, per the rule above. All pass as of commit `24703bb` plus this task's commit; running `mvn test` from the repo root runs every one of them.

Theme coverage (ticket scope):
- **Clean build** — D1-001 to D1-024 (module rename, protobuf codegen, legacy code removed).
- **Chunking after small edits / chunker version recorded** — D1-060 to D1-070, D1-079.
- **Exclude rules** (last match, `!`, excluded parent, trailing `/`, `\` stored as `/`, case per platform, links) — D1-028 to D1-049, D1-124 to D1-128.
- **Links / executable bit** — D1-077, D1-080, D1-081, D1-041, D1-042.
- **Unreadable folder** — D1-073.
- **Refused names** — D1-082, D1-083, D1-090 to D1-100, D1-118, D1-122.
- **Local state after restart or interrupted write** — D1-084 to D1-089, D1-101 to D1-105, D1-112 to D1-116.
- **State lock** (second process refused, released after kill, busy-lock wait) — D1-106 to D1-111.

| Id | Description | Layer | Test class |
|---|---|---|---|
| D1-001 | Root pom declares parent coordinates and modules | Unit | ModuleLayoutStructureTest |
| D1-002 | Core module exists renamed and file handler does not | Unit | ModuleLayoutStructureTest |
| D1-003 | Proto module exists renamed and data schema definition does not | Unit | ModuleLayoutStructureTest |
| D1-004 | Core module pom has expected artifact id and parent | Unit | ModuleLayoutStructureTest |
| D1-005 | Proto module pom has expected artifact id and parent | Unit | ModuleLayoutStructureTest |
| D1-006 | Core sources use the new package | Unit | ModuleLayoutStructureTest |
| D1-007 | Idea has no stale legacy module entries | Unit | ModuleLayoutStructureTest |
| D1-008 | No file handler or sync game references outside docs | Unit | ModuleLayoutStructureTest |
| D1-009 | Request response data classes are generated | Unit | ProtobufCodegenTest |
| D1-010 | Enumeration class is generated | Unit | ProtobufCodegenTest |
| D1-011 | File metadata classes are generated | Unit | ProtobufCodegenTest |
| D1-012 | Model storage class resolves cross file import | Unit | ProtobufCodegenTest |
| D1-013 | Generated messages live directly in the configured package not an outer wrapper class | Unit | ProtobufCodegenTest |
| D1-014 | Proto descriptors report the configured java package option | Unit | ProtobufCodegenTest |
| D1-015 | Buf codegen files are removed but lint config stays | Unit | ProtobufCodegenTest |
| D1-016 | Proto pom wires protobuf maven plugin with matching protoc version | Unit | ProtobufCodegenTest |
| D1-017 | Core module depends on proto module | Unit | ProtobufCodegenTest |
| D1-018 | Main entry point is gone | Unit | LegacyCleanupTest |
| D1-019 | Hand written metadata records are gone | Unit | LegacyCleanupTest |
| D1-020 | Legacy network peer code is gone | Unit | LegacyCleanupTest |
| D1-021 | Remaining out of scope classes are untouched | Unit | LegacyCleanupTest |
| D1-022 | Core pom has no cloud dependency | Unit | LegacyCleanupTest |
| D1-023 | Root pom has no jit pack repository | Unit | LegacyCleanupTest |
| D1-024 | No source or build file references the cloud library package | Unit | LegacyCleanupTest |
| D1-025 | Write then read round trips | Unit | FolderMarkerFileTest |
| D1-026 | Read of missing marker is empty | Unit | FolderMarkerFileTest |
| D1-027 | Marker path is recognised by name | Unit | FolderMarkerFileTest |
| D1-028 | Typed backslash becomes forward slash | Unit | ExcludePatternNormalizerTest |
| D1-029 | Gitignore hash escape is kept | Unit | ExcludePatternNormalizerTest |
| D1-030 | Gitignore bang escape is kept | Unit | ExcludePatternNormalizerTest |
| D1-031 | Gitignore trailing space escape is kept | Unit | ExcludePatternNormalizerTest |
| D1-032 | Escaped backslash is kept | Unit | ExcludePatternNormalizerTest |
| D1-033 | Trailing lone backslash becomes slash | Unit | ExcludePatternNormalizerTest |
| D1-034 | Mixed separators and escapes in one pattern | Unit | ExcludePatternNormalizerTest |
| D1-035 | Simple pattern excludes matching file | Unit | ExcludeMatcherTest |
| D1-036 | Last matching pattern wins, later include beats earlier exclude | Unit | ExcludeMatcherTest |
| D1-037 | Last matching pattern wins, later exclude beats earlier include | Unit | ExcludeMatcherTest |
| D1-038 | Negation cannot reach inside an excluded parent directory | Unit | ExcludeMatcherTest |
| D1-039 | Negation works when parent directory is not itself excluded | Unit | ExcludeMatcherTest |
| D1-040 | Trailing slash matches directories only | Unit | ExcludeMatcherTest |
| D1-041 | Trailing slash pattern never matches a symlink even to a directory | Unit | ExcludeMatcherTest |
| D1-042 | Symlink can still be excluded by a file pattern | Unit | ExcludeMatcherTest |
| D1-043 | No-slash pattern matches basename at any depth | Unit | ExcludeMatcherTest |
| D1-044 | Leading slash anchors to folder root | Unit | ExcludeMatcherTest |
| D1-045 | Double star matches across directories | Unit | ExcludeMatcherTest |
| D1-046 | Case-insensitive on Windows matches either case | Unit | ExcludeMatcherTest |
| D1-047 | Case-sensitive on Linux requires exact case | Unit | ExcludeMatcherTest |
| D1-048 | Blank and comment lines are ignored | Unit | ExcludeMatcherTest |
| D1-049 | Escaped hash is a literal pattern, not a comment | Unit | ExcludeMatcherTest |
| D1-050 | Add persists and writes marker file | Unit | FolderRegistryTest |
| D1-051 | Rejects exact duplicate path | Unit | FolderRegistryTest |
| D1-052 | Rejects nested path | Unit | FolderRegistryTest |
| D1-053 | Rejects path that contains an existing folder | Unit | FolderRegistryTest |
| D1-054 | Accepts sibling paths | Unit | FolderRegistryTest |
| D1-055 | Blank id is rejected by the record itself | Unit | FolderRegistryTest |
| D1-056 | Persists across registry instances | Unit | JsonFileFolderRegistryTest |
| D1-057 | Update and remove persist | Unit | JsonFileFolderRegistryTest |
| D1-058 | Rejects overlap across instances | Unit | JsonFileFolderRegistryTest |
| D1-059 | Missing store file is treated as empty | Unit | JsonFileFolderRegistryTest |
| D1-060 | Reassembling chunks reproduces the original bytes | Unit | FastCdcChunkerTest |
| D1-061 | Chunk sizes stay within the configured limits | Unit | FastCdcChunkerTest |
| D1-062 | Empty input produces no chunks | Unit | FastCdcChunkerTest |
| D1-063 | Inserting bytes in a large file changes only nearby chunks | Unit | FastCdcChunkerTest |
| D1-064 | Same content always produces the same chunk boundaries | Unit | FastCdcChunkerTest |
| D1-065 | Locates every chunk of a file at its real offset | Unit | ChunkIndexTest |
| D1-066 | Unknown chunker version is refused | Unit | ChunkIndexTest |
| D1-067 | Unknown chunk is not found | Unit | ChunkIndexTest |
| D1-068 | Current version round trips through its id | Unit | ChunkerVersionTest |
| D1-069 | Unknown version id is refused | Unit | ChunkerVersionTest |
| D1-070 | Sizes are ordered min, average, max | Unit | ChunkerVersionTest |
| D1-071 | Missing root is an error, not an empty manifest | Unit | ManifestBuilderTest |
| D1-072 | Root that is a file is an error | Unit | ManifestBuilderTest |
| D1-073 | Unreadable root is an error | Unit | ManifestBuilderTest |
| D1-074 | Empty folder produces an empty manifest, not an error | Unit | ManifestBuilderTest |
| D1-075 | Empty subfolders are included as entries | Unit | ManifestBuilderTest |
| D1-076 | Regular file gets size and modification time | Unit | ManifestBuilderTest |
| D1-077 | Executable bit is captured | Unit | ManifestBuilderTest |
| D1-078 | Manifest checksum changes only when content changes | Unit | ManifestBuilderTest |
| D1-079 | Manifest records the chunker version | Unit | ManifestBuilderTest |
| D1-080 | Symlink inside the folder is recorded | Unit | ManifestBuilderTest |
| D1-081 | Symlink pointing outside the folder is skipped | Unit | ManifestBuilderTest |
| D1-082 | Refused Windows name is excluded but rest of scan succeeds | Unit | ManifestBuilderTest |
| D1-083 | Case-only clash leaves only one winner | Unit | ManifestBuilderTest |
| D1-084 | Entries are keyed by folder and path, not by the whole record | Unit | LocalFileStatusManagerTest |
| D1-085 | Update is actually stored and visible immediately | Unit | LocalFileStatusManagerTest |
| D1-086 | Different folders do not merge even with the same path | Unit | LocalFileStatusManagerTest |
| D1-087 | State survives a restart | Unit | LocalFileStatusManagerTest |
| D1-088 | Removed file is gone after save and restart | Unit | LocalFileStatusManagerTest |
| D1-089 | Unknown folder starts empty rather than throwing | Unit | LocalFileStatusManagerTest |
| D1-090 | Valid names pass | Unit | WindowsNameValidatorTest |
| D1-091 | Dot and dot-dot are refused | Unit | WindowsNameValidatorTest |
| D1-092 | Forbidden characters are refused | Unit | WindowsNameValidatorTest |
| D1-093 | NUL and control characters are refused | Unit | WindowsNameValidatorTest |
| D1-094 | Reserved device names are refused | Unit | WindowsNameValidatorTest |
| D1-095 | Reserved-name lookalikes are allowed | Unit | WindowsNameValidatorTest |
| D1-096 | Trailing space or period is refused | Unit | WindowsNameValidatorTest |
| D1-097 | Leading period is fine | Unit | WindowsNameValidatorTest |
| D1-098 | Case folding is Unicode simple folding | Unit | WindowsNameValidatorTest |
| D1-099 | Case clash picks the already-synced name regardless of byte order | Unit | WindowsNameValidatorTest |
| D1-100 | Case clash between two new names picks first in byte order | Unit | WindowsNameValidatorTest |
| D1-101 | readOrEmpty returns empty array for missing file | Unit | AtomicFilesTest |
| D1-102 | Write then read round trips | Unit | AtomicFilesTest |
| D1-103 | Overwrite replaces content completely | Unit | AtomicFilesTest |
| D1-104 | No temporary file is left behind after a successful write | Unit | AtomicFilesTest |
| D1-105 | An interrupted write never corrupts the existing file | Unit | AtomicFilesTest |
| D1-106 | Second acquire in the same JVM is refused while the first holds it | Unit | StateLockTest |
| D1-107 | Lock is available again after the holder closes | Unit | StateLockTest |
| D1-108 | A busy lock is retried and eventually times out without changing anything | Unit | StateLockTest |
| D1-109 | Default wait is thirty seconds per the design doc | Unit | StateLockTest |
| D1-110 | Two threads in the same JVM contend correctly | Unit | StateLockTest |
| D1-111 | Lock is released when the holding process dies (released after kill) | Unit | StateLockTest |
| D1-112 | State directory is created under the given root | Unit | ApplicationDataHelperTest |
| D1-113 | Targets survive a restart | Unit | ApplicationDataHelperTest |
| D1-114 | last_synced is per folder and survives a restart | Unit | ApplicationDataHelperTest |
| D1-115 | pending and index survive a restart | Unit | ApplicationDataHelperTest |
| D1-116 | A corrupt state file fails loudly instead of silently losing state | Unit | ApplicationDataHelperTest |
| D1-117 | `check` reports syncs=yes when nothing excludes it | Unit | CheckCommandTest |
| D1-118 | `check` reports winning exclude rule when excluded | Unit | CheckCommandTest |
| D1-119 | `check` fails for a path outside any registered folder | Unit | CheckCommandTest |
| D1-120 | `check` fails for a path that does not exist | Unit | CheckCommandTest |
| D1-121 | `status` reports file and chunk counts | Unit | StatusCommandTest |
| D1-122 | `status` reports refused name with rename hint | Unit | StatusCommandTest |
| D1-123 | `status` fails for unknown folder | Unit | StatusCommandTest |
| D1-124 | `folder exclude` add then list round-trips through the exclude matcher | Unit | FolderExcludeCommandTest |
| D1-125 | Windows-style pattern is normalized before storage and matching | Unit | FolderExcludeCommandTest |
| D1-126 | `folder exclude remove` takes a pattern out and the matcher no longer excludes it | Unit | FolderExcludeCommandTest |
| D1-127 | Removing a pattern that is not there fails | Unit | FolderExcludeCommandTest |
| D1-128 | Unknown folder fails for all `folder exclude` subcommands | Unit | FolderExcludeCommandTest |
| D1-129 | `folder list` lists nothing when empty | Unit | FolderListCommandTest |
| D1-130 | `folder list` lists registered folders sorted by name | Unit | FolderListCommandTest |
| D1-131 | `folder list --available` is refused without a server | Unit | FolderListCommandTest |
| D1-132 | `folder add` writes marker and registers it | Unit | FolderAddCommandTest |
| D1-133 | `folder add --exclude` stores normalized patterns | Unit | FolderAddCommandTest |
| D1-134 | Rejects path nested inside an existing folder | Unit | FolderAddCommandTest |
| D1-135 | Rejects path that contains an existing folder | Unit | FolderAddCommandTest |
| D1-136 | Rejects duplicate name ignoring case | Unit | FolderAddCommandTest |
| D1-137 | Rejects blank name | Unit | FolderAddCommandTest |

### D1 manual checklist

Run on the user's own machine (what the Linux test containers cannot show); each step gives the command and the expected result. Does not count toward the 50.

| Id | Command | Expected result |
|---|---|---|
| D1-M1 | `git clone` the repo fresh (or `git clean -fdx`), then `mvn test` from the root | Clean build; all 137+ cases pass, no leftover `target/` reused |
| D1-M2 | On Windows, `nodefilesync folder add <name> <path>` on a folder containing `CON.txt` | Folder is added; `status` lists `CON.txt` as a refused name with a rename hint, rest of the folder syncs |
| D1-M3 | On Windows, create `Report.TXT` and `report.txt` in the same folder, then `nodefilesync check <path>` | Only one survives the case-only clash; `check` on the loser shows the clash and the winner's name |
| D1-M4 | On Windows, mark a file executable-equivalent (not applicable on NTFS) vs. on Linux, `chmod +x` a file then re-scan | Linux: `status`/manifest shows the executable bit captured; Windows: no crash, bit recorded as off |
| D1-M5 | Start `nodefilesync run` (or hold the state lock), then run any state-changing command (e.g. `folder add`) from a second terminal | Second command is refused with a clear "busy" message; state unchanged |
| D1-M6 | Kill the process holding the lock (Ctrl+C or `kill`), then immediately retry the command from D1-M5 | Command succeeds once the lock is released |
| D1-M7 | Remove read permission from a subfolder (`chmod 000`) and run `folder add` on its parent | The unreadable subtree is reported, not silently skipped or crashed on; rest of the scan completes |
| D1-M8 | Interrupt the process mid-write to a state file (e.g. `kill -9` during a large `folder add`), then restart and inspect state | Previous state file is intact (atomic write never left a corrupt file); no state lost |

## D2 cases (NFILESYNC-30)

271 new automated cases: `D2-001` to `D2-246` run with `mvn test` (189 Unit, 57 Integration: in-process gRPC or a local server in one JVM), and `D2-301` to `D2-325` are System cases run by `system-test/run.sh` (Docker Compose: two servers, one with a 24 MiB disk, devices pc, laptop, agent-1, agent-2 and a never-enrolled intruder on an internal network, no published ports). Each parameterized test counts once. Two D1 cases were rewritten (see the change log); the regression suite is now 408 cases (137 D1 + 271 D2), above the 100 required after D2. All pass: `mvn test` 412 test runs (parameterized variants included), 0 failures; `system-test/run.sh` 25 passed, 0 failed.

Bugs found by the D2 system cases, each with a case that failed before the fix:
- The client read a whole file into memory to chunk it and ran out of heap on a 150 MB file (D2-314). Chunking now streams: D2-034.
- After a full disk, the server never finished writing a file: the space check allowed for the file once, but writing needs room for the staged chunk copies and the assembled file, and a failed write left its temporary files behind, filling the disk for good (D2-321). Fixed: D2-221, D2-222.
- The server held all of a file's chunks in memory while writing it, so a file of several GB could run it out of memory. It now stages and assembles one chunk at a time: D2-244 to D2-246, and D2-314 runs the server with a 64 MB heap while it receives a 150 MB file.

Theme coverage (ticket scope):
- **Enroll, tokens, device names, intruder** — DeviceRegistryTest, DeviceNameRulesTest, EnrollCommandTest, AuthInterceptorTest; D2-302 to D2-306, D2-322.
- **Auto-join and non-empty leftover refusal, share name and path rules** — ShareJoinerTest, ShareNameRulesTest, ServerFolderPathRulesTest, FolderMoverTest; D2-316 to D2-318.
- **Add and edit reach the server, nothing sent without changes** — CoordinatorPushTest, ShareWriterTest, FolderSyncTest, SyncCommandTest; D2-307 to D2-309, D2-319.
- **Compression round trip** — TransitCodecTest; D2-310.
- **Version mismatch** — SyncServiceSmokeTest, SyncServiceImplTest.
- **Refused names, rename to a refused name** — D2-311, D2-312.
- **Stale index chunk** — ServerIndexTest, D2-009.
- **Disk full** — ShareWriterTest, ChunkStoreTest; D2-320, D2-321.
- **Network split, crash mid-upload, server restart** — D2-313 to D2-315.
- **`admin` through the control channel, other user refused** — ControlChannelTest, AdminCommandsTest, ServerRuntimeTest; D2-323, D2-324.
- **No partial or temporary files** — FileAssemblerTest, D2-222, D2-325.

| Id | Description | Layer | Test |
|---|---|---|---|
| D2-001 | Enrolling stores the credentials readable by the owner only | Integration | EnrollCommandTest |
| D2-002 | A refused enrollment stores nothing | Integration | EnrollCommandTest |
| D2-003 | An unreachable server is reported | Integration | EnrollCommandTest |
| D2-004 | A server address without a port is rejected | Integration | EnrollCommandTest |
| D2-005 | Sends new files and they are identical on the server | Integration | FolderSyncTest |
| D2-006 | Second sync without changes uploads nothing and keeps the version | Integration | FolderSyncTest |
| D2-007 | Changed file is sent again with only its new chunks | Integration | FolderSyncTest |
| D2-008 | Resumes after an interrupted upload without resending stored chunks | Integration | FolderSyncTest |
| D2-009 | Chunk the server index places in a file edited on the server is uploaded again | Integration | FolderSyncTest |
| D2-010 | Excluded entries and the marker are not sent | Integration | FolderSyncTest |
| D2-011 | Refused names are listed and not sent | Integration | FolderSyncTest |
| D2-012 | Second sync of the same folder at the same time is refused | Integration | FolderSyncTest |
| D2-013 | Syncs one folder and prints progress | Unit | SyncCommandTest |
| D2-014 | Without a name syncs every folder | Unit | SyncCommandTest |
| D2-015 | Second sync reports nothing to send | Unit | SyncCommandTest |
| D2-016 | Unknown folder name | Unit | SyncCommandTest |
| D2-017 | Not enrolled | Unit | SyncCommandTest |
| D2-018 | Unreachable server | Unit | SyncCommandTest |
| D2-019 | Full server disk says so and the next sync finishes | Unit | SyncCommandTest |
| D2-020 | Refused names are reported | Unit | SyncCommandTest |
| D2-021 | Folder add uploads when enrolled | Unit | SyncCommandTest |
| D2-022 | Folder add without enrollment only registers | Unit | SyncCommandTest |
| D2-023 | Assembles new file from chunks | Unit | FileAssemblerTest |
| D2-024 | Replaces existing file when previous state matches | Unit | FileAssemblerTest |
| D2-025 | Refuses to overwrite file changed since scan | Unit | FileAssemblerTest |
| D2-026 | Refuses to create file that already exists unexpectedly | Unit | FileAssemblerTest |
| D2-027 | Rejects path traversal above folder root | Unit | FileAssemblerTest |
| D2-028 | Rejects absolute path | Unit | FileAssemblerTest |
| D2-029 | Rejects path that escapes through a symlinked directory | Unit | FileAssemblerTest |
| D2-030 | Rejects chunk whose bytes do not match its claimed hash | Unit | FileAssemblerTest |
| D2-031 | Rejects assembled file that does not match expected file hash | Unit | FileAssemblerTest |
| D2-032 | Staged chunks survive a failed assembly for reuse | Unit | FileAssemblerTest |
| D2-033 | Does not leave a partial file on target when assembly fails | Unit | FileAssemblerTest |
| D2-034 | Reading from a stream gives the same chunks as reading from memory | Unit | FastCdcChunkerTest |
| D2-035 | A request reaches the handler and its reply comes back | Integration | ControlChannelTest |
| D2-036 | The socket is readable and writable by its owner only | Integration | ControlChannelTest |
| D2-037 | Nothing answers when there is no socket | Integration | ControlChannelTest |
| D2-038 | A socket file left by a stopped process does not answer | Integration | ControlChannelTest |
| D2-039 | Starting replaces a left over socket file | Integration | ControlChannelTest |
| D2-040 | Closing removes the socket | Integration | ControlChannelTest |
| D2-041 | A handler failure is reported as a failed command | Integration | ControlChannelTest |
| D2-042 | A socket path too long for the system is refused with a clear message | Integration | ControlChannelTest |
| D2-043 | With no agent the command runs directly under the lock | Unit | OneWriterTest |
| D2-044 | With a running agent the command goes through the channel | Unit | OneWriterTest |
| D2-045 | A lock held without an answering channel fails and changes nothing | Unit | OneWriterTest |
| D2-046 | A busy lock is waited for and the command then runs directly | Unit | OneWriterTest |
| D2-047 | An agent is seen as running only while its channel answers | Unit | OneWriterTest |
| D2-048 | Writes and reads back | Unit | DeviceCredentialsFileTest |
| D2-049 | A missing file means not enrolled | Unit | DeviceCredentialsFileTest |
| D2-050 | The file is readable by its owner only | Unit | DeviceCredentialsFileTest |
| D2-051 | Rewriting keeps the file owner only | Unit | DeviceCredentialsFileTest |
| D2-052 | Both sides already match with no prior sync is none | Unit | ChangeDetectorTest |
| D2-053 | Unchanged file on both sides is none | Unit | ChangeDetectorTest |
| D2-054 | Only local changed is upload | Unit | ChangeDetectorTest |
| D2-055 | Only remote changed is download | Unit | ChangeDetectorTest |
| D2-056 | Local change with old timestamp still counts as change | Unit | ChangeDetectorTest |
| D2-057 | Both changed to same content is none | Unit | ChangeDetectorTest |
| D2-058 | Both changed newest local wins | Unit | ChangeDetectorTest |
| D2-059 | Both changed newest remote wins | Unit | ChangeDetectorTest |
| D2-060 | Both changed tie keeps local | Unit | ChangeDetectorTest |
| D2-061 | Round trips arbitrary bytes and the hash taken before compression still matches after decompression | Unit | TransitCodecTest |
| D2-062 | Compressed form is smaller for compressible data | Unit | TransitCodecTest |
| D2-063 | Round trips empty data | Unit | TransitCodecTest |
| D2-064 | Decompressing damaged data is rejected | Unit | TransitCodecTest |
| D2-065 | Decompressing data that exceeds the declared limit is rejected without allocating it | Unit | TransitCodecTest |
| D2-066 | Decompressing data at exactly the limit succeeds | Unit | TransitCodecTest |
| D2-067 | Sync service grpc stub class is generated | Unit | ProtobufCodegenTest |
| D2-068 | Enroll is a unary call | Integration | SyncServiceSmokeTest |
| D2-069 | List folders carries the request header through | Integration | SyncServiceSmokeTest |
| D2-070 | Get manifest returns a manifest | Integration | SyncServiceSmokeTest |
| D2-071 | Push with a stale base version is rejected with the current manifest | Integration | SyncServiceSmokeTest |
| D2-072 | Push with the current base version is accepted | Integration | SyncServiceSmokeTest |
| D2-073 | Query missing chunks returns only the ones the server does not have | Integration | SyncServiceSmokeTest |
| D2-074 | Upload chunk is client streaming | Integration | SyncServiceSmokeTest |
| D2-075 | Download chunk is server streaming | Integration | SyncServiceSmokeTest |
| D2-076 | An unsupported protocol version is refused and changes nothing | Integration | SyncServiceSmokeTest |
| D2-077 | A created token is listed and can be revoked | Unit | AdminCommandsTest |
| D2-078 | Revoking an unknown token fails | Unit | AdminCommandsTest |
| D2-079 | A token must be valid for at least one hour | Unit | AdminCommandsTest |
| D2-080 | Devices are listed and removed by name | Unit | AdminCommandsTest |
| D2-081 | Removing an unknown device fails | Unit | AdminCommandsTest |
| D2-082 | Folder location prints and moves a share | Unit | AdminCommandsTest |
| D2-083 | Folder location of an unknown share fails | Unit | AdminCommandsTest |
| D2-084 | A command fails without changes when the lock is held and nothing answers | Unit | AdminCommandsTest |
| D2-085 | A token created through the channel enrolls a device | Integration | ServerRuntimeTest |
| D2-086 | A second start on the same state is refused | Integration | ServerRuntimeTest |
| D2-087 | Start forwarded to a running server is refused | Integration | ServerRuntimeTest |
| D2-088 | Closing releases the state folder | Integration | ServerRuntimeTest |
| D2-089 | An enrolled device is let through | Integration | AuthInterceptorTest |
| D2-090 | An unknown device is refused with a generic error | Integration | AuthInterceptorTest |
| D2-091 | A wrong secret is refused | Integration | AuthInterceptorTest |
| D2-092 | A call without credentials is refused | Integration | AuthInterceptorTest |
| D2-093 | A removed device is refused and told why | Integration | AuthInterceptorTest |
| D2-094 | Enroll needs no credentials | Integration | AuthInterceptorTest |
| D2-095 | Every message of a stream is checked | Integration | AuthInterceptorTest |
| D2-096 | A valid stream completes | Integration | AuthInterceptorTest |
| D2-097 | Stored chunk is returned and survives a new store | Unit | ChunkStoreTest |
| D2-098 | Chunks live in the reserved temporary folder | Unit | ChunkStoreTest |
| D2-099 | Bytes that do not match the id are refused and not stored | Unit | ChunkStoreTest |
| D2-100 | Malformed id is refused | Unit | ChunkStoreTest |
| D2-101 | Chunks are kept per share | Unit | ChunkStoreTest |
| D2-102 | Removed chunk is gone | Unit | ChunkStoreTest |
| D2-103 | Corrupted chunk on disk is not returned | Unit | ChunkStoreTest |
| D2-104 | Full disk throws and stores nothing | Unit | ChunkStoreTest |
| D2-105 | Chunks not kept are removed by prune | Unit | ChunkStoreTest |
| D2-106 | New folder starts at version zero | Unit | CoordinatorPushTest |
| D2-107 | Push from the current version is accepted and bumps the version | Unit | CoordinatorPushTest |
| D2-108 | Of two pushes from one base only the first is accepted | Unit | CoordinatorPushTest |
| D2-109 | Of two concurrent pushes from one base exactly one is accepted | Unit | CoordinatorPushTest |
| D2-110 | Push referencing missing chunks is rejected listing them | Unit | CoordinatorPushTest |
| D2-111 | Unchanged files are not checked for chunks again | Unit | CoordinatorPushTest |
| D2-112 | Refused windows name drops only that entry | Unit | CoordinatorPushTest |
| D2-113 | Refused folder name also refuses its content | Unit | CoordinatorPushTest |
| D2-114 | Refused entries need no chunks | Unit | CoordinatorPushTest |
| D2-115 | Case clash keeps the name already synced | Unit | CoordinatorPushTest |
| D2-116 | Case clash between two new names keeps the first in byte order | Unit | CoordinatorPushTest |
| D2-117 | Entries missing from a push are kept because deletes are not synced yet | Unit | CoordinatorPushTest |
| D2-118 | Rename to a refused name deletes nothing | Unit | CoordinatorPushTest |
| D2-119 | An edit replaces the entry | Unit | CoordinatorPushTest |
| D2-120 | Push that changes nothing keeps the version | Unit | CoordinatorPushTest |
| D2-121 | Unknown folder is rejected | Unit | CoordinatorPushTest |
| D2-122 | Different chunker version is rejected | Unit | CoordinatorPushTest |
| D2-123 | Push while the folder is moving gets retry later | Unit | CoordinatorPushTest |
| D2-124 | A second move of the same folder is refused while one runs | Unit | CoordinatorPushTest |
| D2-125 | Accepted push records the devices applied version | Unit | CoordinatorPushTest |
| D2-126 | Version and manifest survive a restart | Unit | CoordinatorPushTest |
| D2-127 | Stored manifest carries the folder id and version | Unit | CoordinatorPushTest |
| D2-128 | Accepts letters digits dash underscore and dot | Unit | DeviceNameRulesTest |
| D2-129 | Refuses an empty name | Unit | DeviceNameRulesTest |
| D2-130 | Refuses a name starting with punctuation | Unit | DeviceNameRulesTest |
| D2-131 | Refuses characters outside the allowed set | Unit | DeviceNameRulesTest |
| D2-132 | Allows sixty three characters but not sixty four | Unit | DeviceNameRulesTest |
| D2-133 | Refuses a name taken ignoring case | Unit | DeviceNameRulesTest |
| D2-134 | A token is exchanged for an id and a secret | Unit | DeviceRegistryTest |
| D2-135 | The server stores neither the secret nor the token | Unit | DeviceRegistryTest |
| D2-136 | A token works only once | Unit | DeviceRegistryTest |
| D2-137 | An expired token is refused | Unit | DeviceRegistryTest |
| D2-138 | An unknown token is refused | Unit | DeviceRegistryTest |
| D2-139 | A taken name fails before the token is spent | Unit | DeviceRegistryTest |
| D2-140 | An invalid name fails before the token is spent | Unit | DeviceRegistryTest |
| D2-141 | Each enrollment gets its own id and secret | Unit | DeviceRegistryTest |
| D2-142 | An unknown device or a wrong secret is refused without a reason | Unit | DeviceRegistryTest |
| D2-143 | A removed device with its secret is told why | Unit | DeviceRegistryTest |
| D2-144 | Removal frees the name | Unit | DeviceRegistryTest |
| D2-145 | Removing an unknown device returns false | Unit | DeviceRegistryTest |
| D2-146 | Last seen is the server clock at the last authenticated call | Unit | DeviceRegistryTest |
| D2-147 | Last seen survives a restart to the minute | Unit | DeviceRegistryTest |
| D2-148 | Devices tokens and removals survive a restart | Unit | DeviceRegistryTest |
| D2-149 | Open tokens are listed by id with their expiry | Unit | DeviceRegistryTest |
| D2-150 | Spent and expired tokens are not listed | Unit | DeviceRegistryTest |
| D2-151 | A revoked token can no longer be used | Unit | DeviceRegistryTest |
| D2-152 | Revoking an unknown token changes nothing | Unit | DeviceRegistryTest |
| D2-153 | Move copies everything switches the state and removes the old copy | Unit | FolderMoverTest |
| D2-154 | Move keeps modified time mode and symlinks | Unit | FolderMoverTest |
| D2-155 | Move to a mount root is allowed | Unit | FolderMoverTest |
| D2-156 | Non empty destination is refused before copying | Unit | FolderMoverTest |
| D2-157 | Destination inside the current path is refused | Unit | FolderMoverTest |
| D2-158 | Destination containing the current path is refused | Unit | FolderMoverTest |
| D2-159 | Destination overlapping another share is refused | Unit | FolderMoverTest |
| D2-160 | Not enough free space is refused before copying | Unit | FolderMoverTest |
| D2-161 | Unknown folder is refused | Unit | FolderMoverTest |
| D2-162 | Pushes get retry later and local edits are held while copying | Unit | FolderMoverTest |
| D2-163 | File changed during the copy is copied again | Unit | FolderMoverTest |
| D2-164 | Crash while copying rolls back on recovery | Unit | FolderMoverTest |
| D2-165 | Crash after the destination marker but before the switch rolls back | Unit | FolderMoverTest |
| D2-166 | Crash after the switch resumes removing the old copy | Unit | FolderMoverTest |
| D2-167 | Crash after the old marker is removed resumes removal | Unit | FolderMoverTest |
| D2-168 | Recover with no journal changes nothing | Unit | FolderMoverTest |
| D2-169 | Folder can be moved again after a rolled back move | Unit | FolderMoverTest |
| D2-170 | Moved folder still accepts pushes afterwards | Unit | FolderMoverTest |
| D2-171 | Existing folder under the files mount is accepted | Unit | ServerFolderPathRulesTest |
| D2-172 | Missing folder is refused | Unit | ServerFolderPathRulesTest |
| D2-173 | The files mount itself is refused | Unit | ServerFolderPathRulesTest |
| D2-174 | Path outside any mount is refused naming the files mount | Unit | ServerFolderPathRulesTest |
| D2-175 | A mount root is accepted | Unit | ServerFolderPathRulesTest |
| D2-176 | Path inside another mount root is refused | Unit | ServerFolderPathRulesTest |
| D2-177 | Path containing another mount root is refused | Unit | ServerFolderPathRulesTest |
| D2-178 | Path inside another share is refused | Unit | ServerFolderPathRulesTest |
| D2-179 | Path containing another share is refused | Unit | ServerFolderPathRulesTest |
| D2-180 | Path inside the state folder is refused | Unit | ServerFolderPathRulesTest |
| D2-181 | Path containing the state folder is refused | Unit | ServerFolderPathRulesTest |
| D2-182 | The reserved temporary folder is refused | Unit | ServerFolderPathRulesTest |
| D2-183 | Emptiness ignores lost and found | Unit | ServerFolderPathRulesTest |
| D2-184 | Hidden file makes a folder non empty | Unit | ServerFolderPathRulesTest |
| D2-185 | Missing index is rebuilt from the files without the marker | Unit | ServerIndexTest |
| D2-186 | Corrupt index is rebuilt | Unit | ServerIndexTest |
| D2-187 | Stored index is used until a rescan | Unit | ServerIndexTest |
| D2-188 | Unknown folder is refused | Unit | ServerIndexTest |
| D2-189 | New share is joined into an empty folder under the root | Unit | ShareJoinerTest |
| D2-190 | Existing empty folder is joined | Unit | ShareJoinerTest |
| D2-191 | Non empty folder refuses the share tells the device and raises an alert | Unit | ShareJoinerTest |
| D2-192 | Invalid name is refused with an alert and creates nothing | Unit | ShareJoinerTest |
| D2-193 | Name taken ignoring case is refused | Unit | ShareJoinerTest |
| D2-194 | Name is stored in nfc form | Unit | ShareJoinerTest |
| D2-195 | Share is created under the id the device chose | Unit | ShareJoinerTest |
| D2-196 | Asking again for an existing id succeeds and changes nothing | Unit | ShareJoinerTest |
| D2-197 | Id that is not a uuid is refused | Unit | ShareJoinerTest |
| D2-198 | Each share gets its own id | Unit | ShareJoinerTest |
| D2-199 | Plain name is accepted | Unit | ShareNameRulesTest |
| D2-200 | Name with separator is refused | Unit | ShareNameRulesTest |
| D2-201 | Dot dot is refused | Unit | ShareNameRulesTest |
| D2-202 | Empty name is refused | Unit | ShareNameRulesTest |
| D2-203 | Windows reserved name is refused | Unit | ShareNameRulesTest |
| D2-204 | Leading dot is refused | Unit | ShareNameRulesTest |
| D2-205 | Sixty three characters are accepted and sixty four refused | Unit | ShareNameRulesTest |
| D2-206 | Length is counted after nfc normalisation | Unit | ShareNameRulesTest |
| D2-207 | Name differing only in case from an existing share is refused | Unit | ShareNameRulesTest |
| D2-208 | Name equal after nfc to an existing share is refused | Unit | ShareNameRulesTest |
| D2-209 | Different name is accepted next to existing shares | Unit | ShareNameRulesTest |
| D2-210 | Normalise returns nfc form | Unit | ShareNameRulesTest |
| D2-211 | Files folders and contents match the manifest | Unit | ShareWriterTest |
| D2-212 | Executable bit is kept | Unit | ShareWriterTest |
| D2-213 | Symlink inside the folder is recreated | Unit | ShareWriterTest |
| D2-214 | Marker file is never touched | Unit | ShareWriterTest |
| D2-215 | Index is saved and used chunks are removed | Unit | ShareWriterTest |
| D2-216 | Unchanged file is not rewritten | Unit | ShareWriterTest |
| D2-217 | Changed file is rebuilt from unchanged chunks already on the server | Unit | ShareWriterTest |
| D2-218 | Missing chunk leaves that file out lists the chunk and writes the rest | Unit | ShareWriterTest |
| D2-219 | Full disk pauses the share keeps chunks and raises an alert | Unit | ShareWriterTest |
| D2-220 | Paused share resumes once there is space | Unit | ShareWriterTest |
| D2-221 | Writing a file needs room for its staged chunks and the assembled copy | Unit | ShareWriterTest |
| D2-222 | Incomplete write leaves no temporary files behind | Unit | ShareWriterTest |
| D2-223 | Share being moved is not written | Unit | ShareWriterTest |
| D2-224 | Entry escaping the share is skipped | Unit | ShareWriterTest |
| D2-225 | File whose chunk list does not match its checksum is not written | Unit | ShareWriterTest |
| D2-226 | Empty file is written | Unit | ShareWriterTest |
| D2-227 | File time is set even when only the time changed | Unit | ShareWriterTest |
| D2-228 | Create folder makes the share and asking again is safe | Integration | SyncServiceFilesTest |
| D2-229 | Refused share name tells the device why | Integration | SyncServiceFilesTest |
| D2-230 | Manifest of an unknown share is not found | Integration | SyncServiceFilesTest |
| D2-231 | An unsupported protocol version is refused on every call | Integration | SyncServiceFilesTest |
| D2-232 | Query lists only the chunks the server lacks | Integration | SyncServiceFilesTest |
| D2-233 | Uploaded chunk is stored only when it matches its id | Integration | SyncServiceFilesTest |
| D2-234 | Upload to a full disk is refused as out of space | Integration | SyncServiceFilesTest |
| D2-235 | Push with every chunk uploaded writes the files on the server | Integration | SyncServiceFilesTest |
| D2-236 | Pushing the same folder again does not bump the version | Integration | SyncServiceFilesTest |
| D2-237 | Push without the chunks lists what is missing | Integration | SyncServiceFilesTest |
| D2-238 | Push on an old base gets the current manifest back | Integration | SyncServiceFilesTest |
| D2-239 | Push to an unknown share is not found | Integration | SyncServiceFilesTest |
| D2-240 | Enrolling returns credentials that authenticate | Integration | SyncServiceImplTest |
| D2-241 | An unknown token is refused | Integration | SyncServiceImplTest |
| D2-242 | A taken name is refused and the token stays unspent | Integration | SyncServiceImplTest |
| D2-243 | An unsupported protocol version is refused and the token stays unspent | Integration | SyncServiceImplTest |
| D2-244 | Chunks are read one at a time and each stream is closed after use | Unit | FileAssemblerTest |
| D2-245 | Assembles without a file hash when the caller checked the chunk list | Unit | FileAssemblerTest |
| D2-246 | Still checks each chunk against its id without a file hash | Unit | FileAssemblerTest |
| D2-301 | Server and a second server start on the private network | System | system-test/run.sh |
| D2-302 | Device enrolls over the network with a fresh token | System | system-test/run.sh |
| D2-303 | Intruder that never enrolled cannot sync | System | system-test/run.sh |
| D2-304 | Intruder with a made-up token is refused and not listed | System | system-test/run.sh |
| D2-305 | A spent token is refused on a second device | System | system-test/run.sh |
| D2-306 | Taken and invalid names are refused without spending the token | System | system-test/run.sh |
| D2-307 | Folder add uploads; server copy identical by hash, executable bit kept | System | system-test/run.sh |
| D2-308 | Edits and a new file reach the server | System | system-test/run.sh |
| D2-309 | Sync without changes sends nothing | System | system-test/run.sh |
| D2-310 | Compressible files round trip through compression | System | system-test/run.sh |
| D2-311 | Refused name is reported and not sent | System | system-test/run.sh |
| D2-312 | Rename to a refused name deletes nothing on the server | System | system-test/run.sh |
| D2-313 | Network split: sync says unreachable, then completes after reconnect | System | system-test/run.sh |
| D2-314 | Device killed mid-upload resumes and the copies match (150 MB file, server heap 64 MB) | System | system-test/run.sh |
| D2-315 | Server restart keeps files and version | System | system-test/run.sh |
| D2-316 | Share joins an existing empty folder on the server | System | system-test/run.sh |
| D2-317 | Non-empty leftover folder is refused and left untouched | System | system-test/run.sh |
| D2-318 | Reserved Windows share name is refused | System | system-test/run.sh |
| D2-319 | Two devices fill two shares on one server | System | system-test/run.sh |
| D2-320 | Full server disk is reported and no partial file is written | System | system-test/run.sh |
| D2-321 | After space is available the next sync finishes | System | system-test/run.sh |
| D2-322 | Removed device is refused and told why | System | system-test/run.sh |
| D2-323 | Admin command from another user is refused | System | system-test/run.sh |
| D2-324 | Admin token commands go through the running server | System | system-test/run.sh |
| D2-325 | No partial or temporary file in any share | System | system-test/run.sh |

### D2 manual checklist

Run on the user's own machines; does not count toward the totals.

| Id | Command | Expected result |
|---|---|---|
| D2-M1 | On the server machine: `nodefilesync-server admin token create`, then on the Windows PC over Tailscale: `nodefilesync enroll <server>:7443 --token <token> --name pc` | `enrolled as pc`; `nodefilesync-server admin device list` shows `pc` |
| D2-M2 | On the PC: `nodefilesync folder add <folder> --name <share>`, then `nodefilesync sync <share>` | Progress lines, then `sent N entries`; the server folder matches the PC folder by hash |
| D2-M3 | Edit one file on the PC, then `nodefilesync sync <share>` | Only that file's changed chunks are sent; the server copy matches |
| D2-M4 | On the PC, create `CON.txt` in the folder, then sync | `CON.txt` is reported as a refused name and not sent; the rest syncs |
| D2-M5 | On the server, run `nodefilesync-server admin device list` as a different OS user | Refused: only the user who runs the server may use `admin` |
| D2-M6 | Pause the server process (`kill -STOP <pid>`), run `nodefilesync-server admin device list`, then `kill -CONT <pid>` | The command reports the server is not answering instead of hanging; works again after resume |
| D2-M7 | Sync a folder holding one very large file (several GB) | It finishes; client and server memory stay bounded (both read one chunk at a time) |
| D2-M8 | Disconnect Tailscale on the PC mid-sync, reconnect, sync again | First sync says the server is unreachable; the second completes and the copies match |

## D3 cases (NFILESYNC-19)

### Folder names with groups (NFILESYNC-54)

31 automated Unit cases, `D3-001` to `D3-031`. The grouped `folder list --available` layout (`AvailableShares`) is built and tested; wiring it to the server list over the network belongs to the join/list tasks, so the system case (create `project/a` from one client, second client sees it grouped and joins it) is added there. `mvn test`: 792 runs, 0 failures, 32 skipped.

| Id | Case | Layer | Test |
|---|---|---|---|
| D3-001 | Deep names are accepted | Unit | FolderNameRulesTest |
| D3-002 | Backslash is stored as slash | Unit | FolderNameRulesTest |
| D3-003 | Leading or trailing separator is refused | Unit | FolderNameRulesTest |
| D3-004 | Empty part is refused | Unit | FolderNameRulesTest |
| D3-005 | Dot and dot dot parts are refused | Unit | FolderNameRulesTest |
| D3-006 | Windows rules apply to every part | Unit | FolderNameRulesTest |
| D3-007 | Leading dot is refused in any part | Unit | FolderNameRulesTest |
| D3-008 | Length limit applies per part not to the whole name | Unit | FolderNameRulesTest |
| D3-009 | Name inside an existing share is refused | Unit | FolderNameRulesTest |
| D3-010 | Name containing an existing share is refused | Unit | FolderNameRulesTest |
| D3-011 | Nesting is detected ignoring case | Unit | FolderNameRulesTest |
| D3-012 | Nesting is detected after normalisation | Unit | FolderNameRulesTest |
| D3-013 | Siblings sharing only a prefix are accepted | Unit | FolderNameRulesTest |
| D3-014 | Deep name differing only in case is refused | Unit | FolderNameRulesTest |
| D3-015 | Deep name equal after nfc is refused | Unit | FolderNameRulesTest |
| D3-016 | Deep name is joined into nested folders under the root | Unit | ShareJoinerTest |
| D3-017 | Backslash name is stored with slash | Unit | ShareJoinerTest |
| D3-018 | Two shares can sit side by side in one group | Unit | ShareJoinerTest |
| D3-019 | Name inside an existing share is refused and creates nothing | Unit | ShareJoinerTest |
| D3-020 | Name containing an existing share is refused | Unit | ShareJoinerTest |
| D3-021 | Non empty deep folder refuses the share | Unit | ShareJoinerTest |
| D3-022 | Folder add accepts a deep name | Unit | FolderAddCommandTest |
| D3-023 | Folder add stores backslash as slash | Unit | FolderAddCommandTest |
| D3-024 | Folder add refuses a name inside or containing another folder | Unit | FolderAddCommandTest |
| D3-025 | Folder add refuses an invalid part and a too long part | Unit | FolderAddCommandTest |
| D3-026 | Shares are grouped under their upper parts | Unit | AvailableSharesTest |
| D3-027 | A group shows the total of everything under it | Unit | AvailableSharesTest |
| D3-028 | A share without a group stands at the top level | Unit | AvailableSharesTest |
| D3-029 | Entries are ordered ignoring case | Unit | AvailableSharesTest |
| D3-030 | No shares gives no lines | Unit | AvailableSharesTest |
| D3-031 | Size of an empty share is shown | Unit | AvailableSharesTest |

### Two-way sync and empty-folder join (NFILESYNC-31)

32 automated cases, `D3-032` to `D3-063` (12 Unit, 20 Integration: in-process gRPC against a local server, two devices with their own folders). The CLI wiring of `folder join` and `status` comes with the next task, so the system case for join is added there; the D2 system cases still pass with two-way sync in place. `mvn test`: 824 runs, 0 failures, 32 skipped; `system-test/run.sh` 25 passed, 0 failed.

| Id | Case | Layer | Test |
|---|---|---|---|
| D3-032 | Clock offset is the device time minus the server time | Unit | DeviceRegistryTest |
| D3-033 | A call without device time or with a wrong secret keeps the last offset | Unit | DeviceRegistryTest |
| D3-034 | Clock offset survives a restart | Unit | DeviceRegistryTest |
| D3-035 | Offset is described in minutes and seconds ahead or behind | Unit | ClockOffsetTest |
| D3-036 | Only an offset beyond the limit, either way, is a warning | Unit | ClockOffsetTest |
| D3-037 | Download serves a chunk from the share files once written | Integration | SyncServiceFilesTest |
| D3-038 | Download serves a chunk still waiting in the store | Integration | SyncServiceFilesTest |
| D3-039 | Download of a chunk the server does not hold is not found | Integration | SyncServiceFilesTest |
| D3-040 | Download of a chunk whose server file was edited is not found | Integration | SyncServiceFilesTest |
| D3-041 | Download from an unknown share is not found | Integration | SyncServiceFilesTest |
| D3-042 | Manifest tells the device its clock offset and the warning limit | Integration | SyncServiceFilesTest |
| D3-043 | `admin device list` shows each clock offset and flags one beyond the limit | Unit | AdminCommandsTest |
| D3-044 | Clock warning limit comes from `NODEFILESYNC_CLOCK_WARNING_MINUTES`, 5 minutes by default | Unit | AdminCommandsTest |
| D3-045 | PC and laptop converge on adds and edits through the server | Integration | TwoWaySyncTest |
| D3-046 | A downloaded file's time is shifted into the receiving device's clock; offset and warning reported | Integration | TwoWaySyncTest |
| D3-047 | Newest wins using times corrected for the clock offset | Integration | TwoWaySyncTest |
| D3-048 | Stale push: pull, merge, push again | Integration | TwoWaySyncTest |
| D3-049 | Received entry whose name clashes by case is skipped; nothing deleted | Integration | TwoWaySyncTest |
| D3-050 | Locked file is "not ready" and left alone | Integration | TwoWaySyncTest |
| D3-051 | Un-exclude: missing file downloaded, differing local copy settled by newest wins | Integration | TwoWaySyncTest |
| D3-052 | Local delete is not undone until the server copy changes | Integration | TwoWaySyncTest |
| D3-053 | Full disk pauses the download; the next sync finishes it | Integration | TwoWaySyncTest |
| D3-054 | Replace blocked by an open file waits and is done on the next sync | Integration | TwoWaySyncTest |
| D3-055 | Waiting replace is dropped when the local file changed | Integration | TwoWaySyncTest |
| D3-056 | Join creates a missing folder and fills it, hidden files included | Integration | FolderJoinTest |
| D3-057 | Join into an empty folder works | Integration | FolderJoinTest |
| D3-058 | Join refuses a folder with files | Unit | FolderJoinTest |
| D3-059 | Join refuses a folder holding only a hidden file | Unit | FolderJoinTest |
| D3-060 | Join refuses when the disk cannot hold the folder | Unit | FolderJoinTest |
| D3-061 | Joining again resumes an interrupted first download | Integration | FolderJoinTest |
| D3-062 | Join of an unknown folder says the server has none | Unit | FolderJoinTest |
| D3-063 | `sync` reports entries received from another device | Unit | SyncCommandTest |

### Join, sync and status commands (NFILESYNC-14)

24 automated cases: `D3-064` to `D3-082` run with `mvn test` (19 Unit/Integration: the real command line against a local server on a free port) and `D3-301` to `D3-305` are System cases run by `system-test/run.sh`. `folder list --available` now asks the server, `folder join` and `status` are wired, and downloads report percent and bytes like uploads. `mvn test`: 843 runs, 0 failures, 32 skipped; `system-test/run.sh` 30 passed, 0 failed.

| Id | Case | Layer | Test |
|---|---|---|---|
| D3-064 | The share list tells each share's size and the device's clock offset and limit | Integration | SyncServiceFilesTest |
| D3-065 | `folder list --available` groups shares under their upper parts with sizes | Integration | ShareCommandsTest |
| D3-066 | `folder list --available` on a server with no shares says so | Integration | ShareCommandsTest |
| D3-067 | `folder list --available` needs enrollment | Unit | ShareCommandsTest |
| D3-068 | `folder list --available` says when the server cannot be reached | Integration | ShareCommandsTest |
| D3-069 | `folder join` fills an empty folder, registers it and shows percent and bytes | Integration | ShareCommandsTest |
| D3-070 | A joined folder syncs back to the server | Integration | ShareCommandsTest |
| D3-071 | `folder join` leaves out `--exclude` and `--exclude-file` patterns and stores them | Integration | ShareCommandsTest |
| D3-072 | `folder join` of a name the server does not share is refused | Integration | ShareCommandsTest |
| D3-073 | `folder join` into a folder with files is refused and registers nothing | Integration | ShareCommandsTest |
| D3-074 | `folder join` needs enrollment | Unit | ShareCommandsTest |
| D3-075 | Joining a second folder under the same name is refused | Integration | ShareCommandsTest |
| D3-076 | A device joined to one share gets no data of another share, in its folders or its state | Integration | ShareCommandsTest |
| D3-077 | `status` shows the server and a clock in step | Integration | ShareCommandsTest |
| D3-078 | `status` shows a clock offset and warns beyond the limit | Integration | ShareCommandsTest |
| D3-079 | `sync` warns about a clock beyond the limit | Integration | ShareCommandsTest |
| D3-080 | `status` says when the server cannot be reached and exits non-zero | Integration | ShareCommandsTest |
| D3-081 | `status <name>` shows the folder scan and the clock | Integration | ShareCommandsTest |
| D3-082 | `status` without enrollment says so | Unit | ShareCommandsTest |
| D3-301 | Second client sees shares grouped under their upper name | System | run.sh |
| D3-302 | Join into an empty folder; files flow both ways with `sync`, copies match by hash | System | run.sh |
| D3-303 | Join into a folder with files is refused and nothing is written | System | run.sh |
| D3-304 | A device joined only to `project/a` receives no data of `project/b` | System | run.sh |
| D3-305 | `status` shows the server and the clock offset | System | run.sh |

### Test cases and regression run (NFILESYNC-32)

9 automated cases `D3-083` to `D3-091` (Unit and Integration) and 2 System cases `D3-306` and `D3-307`. D3 now has 98 cases (91 + 7 System); with D1 (145) and D2 (279) the plan holds 522, above the 150 the deliverable needs. The test-mode clock setting `NODEFILESYNC_TEST_CLOCK_OFFSET_SECONDS` (seconds, negative for behind) shifts the clock a device reports; the system cases use it. Behaviours the plan names for D3 and where they are tested: empty join D3-056/057 and D3-069, non-empty join refused D3-058/059/073, both edit and newest wins D3-045/047, offline edit D3-045 and the offline lesson tests, interrupted join D3-061, stale push D3-048, deletes not sent D3-052 and D3-088, clock ahead and behind D3-046/047/D3-307, warning beyond 5 minutes D3-036/078/079/306, append during hashing D3-089 (and the D1 scan case), blocked replace then local edit D3-054/055. The 46 Syncthing lesson tests for D3 (`SyncthingLessons*Test`, no case ids) are listed in `docs/syncthing-lessons/by-test.md`; 3 of them are disabled for bugs. `mvn test`: 898 runs, 0 failures, 35 skipped.

| Id | Case | Layer | Test |
|---|---|---|---|
| D3-083 | An unset or empty clock setting is the real clock | Unit | ClientClockTest |
| D3-084 | A positive number of seconds runs the clock ahead | Unit | ClientClockTest |
| D3-085 | A negative number of seconds runs the clock behind | Unit | ClientClockTest |
| D3-086 | A setting that is not a number leaves the real clock | Unit | ClientClockTest |
| D3-087 | A file copied in with an old timestamp is still sent and received | Integration | TwoWaySyncScenariosTest |
| D3-088 | Deletes are never sent to the server or other devices | Integration | TwoWaySyncScenariosTest |
| D3-089 | A file appended to while it is hashed is never sent half recorded and the rest syncs | Integration | TwoWaySyncScenariosTest |
| D3-090 | An old dated file copied over a synced one is sent when only this side changed | Integration | TwoWaySyncScenariosTest |
| D3-091 | An old dated file copied over a synced one loses to a newer edit made elsewhere | Integration | TwoWaySyncScenariosTest |
| D3-306 | `status` warns when the device clock is 15 minutes ahead | System | run.sh |
| D3-307 | `sync` warns about a clock 15 minutes behind and still completes | System | run.sh |

### D3 manual checklist

Run on the user's own machines (Windows PC and laptop over Tailscale); does not count toward the totals.

| Id | Command | Expected result |
|---|---|---|
| D3-M1 | On the PC create a share with files; on the laptop run `nodefilesync folder list --available`, then `nodefilesync folder join <name> <empty folder>` | The list groups shares under their upper name with sizes; the join shows percent and bytes and the laptop folder matches the PC by hash |
| D3-M2 | On the laptop run `folder join` into a folder that already holds files | Refused with "not empty"; nothing is written or registered |
| D3-M3 | Edit the same file on both devices while one is offline, then run `sync` on both | The newer edit wins on both; no conflict copy appears |
| D3-M4 | Set the laptop clock 10 minutes ahead, run `status` and `sync` | A clock warning is shown, the sync completes and file times stay in step |
| D3-M5 | Open a synced file in an app that locks it (Word, Excel) on the laptop, edit and sync it on the PC, run `sync` on the laptop, close the file, run `sync` again | The first sync lists the file as waiting and keeps the laptop copy; the second replaces it |
| D3-M6 | Delete a synced file on the laptop and run `sync` on the laptop | From D4 on the delete is sent: the server copy is removed and the laptop does not get the file back; after the PC syncs the file is removed there too (the sync waits 60 seconds first and says so) |
| D3-M7 | Disconnect Tailscale during `folder join` of a large share, reconnect, run `folder join` again | The second run resumes and ends with the folder matching the server |
| D3-M8 | Copy a file with an old modified date into a synced folder with Explorer, run `sync` | The file reaches the other device with its date |
| D3-M9 | On the PC create `Readme.txt`, on the laptop `README.txt`, run `sync` on both | The clash is reported as an entry not taken; both files stay as they are |

## D4 cases (NFILESYNC-20)

### Deletion detection and deletion notes (NFILESYNC-33)

44 automated cases `D4-001` to `D4-044` (17 Unit server, 5 Unit share writer, 22 Integration: in-process gRPC server, two devices with their own folders). Two D3 cases were rewritten (see the change log): D3-052 and D3-088. D4 so far: 44 cases; with D1 (145), D2 (279) and D3 (98) the plan holds 566. `mvn test`: 942 runs, 0 failures, 35 skipped.

| Id | Case | Layer | Test |
|---|---|---|---|
| D4-001 | Deleting the current version leaves a note with deleted_by, version and last checksum, no chunks or time | Unit | CoordinatorDeletionTest |
| D4-002 | A delete of a differing version is ignored and the edit is kept | Unit | CoordinatorDeletionTest |
| D4-003 | A delete of an unknown path changes nothing | Unit | CoordinatorDeletionTest |
| D4-004 | A delete of an already deleted path changes nothing | Unit | CoordinatorDeletionTest |
| D4-005 | A folder delete leaves a note for the folder and its files | Unit | CoordinatorDeletionTest |
| D4-006 | A link is deleted only while its target is the one deleted | Unit | CoordinatorDeletionTest |
| D4-007 | A new file at a noted path replaces the note | Unit | CoordinatorDeletionTest |
| D4-008 | A noted name does not refuse a name that differs only in case | Unit | CoordinatorDeletionTest |
| D4-009 | A note stays until every member applied its version | Unit | CoordinatorDeletionTest |
| D4-010 | A device that only reads counts as a member | Unit | CoordinatorDeletionTest |
| D4-011 | Removing the lagging device releases the note | Unit | CoordinatorDeletionTest |
| D4-012 | Dropping a note does not change the folder version | Unit | CoordinatorDeletionTest |
| D4-013 | A device reporting an older version than before has lost its state | Unit | CoordinatorDeletionTest |
| D4-014 | A device rejoining into an empty folder starts afresh | Unit | CoordinatorDeletionTest |
| D4-015 | A device that never reported is not refused | Unit | CoordinatorDeletionTest |
| D4-016 | A lagging member not heard from recently is alerted once | Unit | CoordinatorDeletionTest |
| D4-017 | A lagging member seen just now is not alerted | Unit | CoordinatorDeletionTest |
| D4-018 | A deletion note removes the file from the share | Unit | ShareWriterDeletionTest |
| D4-019 | A file that differs from the noted version stays in the share | Unit | ShareWriterDeletionTest |
| D4-020 | A folder is removed from the share only once it is empty | Unit | ShareWriterDeletionTest |
| D4-021 | A deleted file no longer counts as held by the share | Unit | ShareWriterDeletionTest |
| D4-022 | A note for a file the share never had changes nothing | Unit | ShareWriterDeletionTest |
| D4-023 | A synced file that is gone is sent as deleted and leaves a note | Integration | DeletionDetectionTest |
| D4-024 | A file known only from the manifest is never sent as deleted | Integration | DeletionDetectionTest |
| D4-025 | The deleting device does not get the file back | Integration | DeletionDetectionTest |
| D4-026 | Another device keeps its unchanged file and does not send it back | Integration | DeletionDetectionTest |
| D4-027 | A file edited offline before the delete is kept and synced as an edit | Integration | DeletionDetectionTest |
| D4-028 | A delete of a version already edited elsewhere sends nothing and the edit comes back | Integration | DeletionDetectionTest |
| D4-029 | A file recreated after the delete is sent and replaces the note | Integration | DeletionDetectionTest |
| D4-030 | A folder and its files are sent as deleted | Integration | DeletionDetectionTest |
| D4-031 | An empty folder that is removed is sent as deleted | Integration | DeletionDetectionTest |
| D4-032 | An excluded file that is missing is never sent as deleted | Integration | DeletionDetectionTest |
| D4-033 | A folder that cannot be listed sends no deletes from it | Integration | DeletionDetectionTest |
| D4-034 | A missing marker stops deletions and says so | Integration | DeletionDetectionTest |
| D4-035 | A marker holding another folder id stops deletions | Integration | DeletionDetectionTest |
| D4-036 | A missing folder root sends nothing | Integration | DeletionDetectionTest |
| D4-037 | A file renamed to a refused name is not deleted elsewhere | Integration | DeletionDetectionTest |
| D4-038 | A delete next to a refused name in another folder is still sent | Integration | DeletionDetectionTest |
| D4-039 | A locked file that cannot be read is not sent as deleted | Integration | DeletionDetectionTest |
| D4-040 | A note is gone once every device has synced | Integration | DeletionDetectionTest |
| D4-041 | A note stays while a device has not synced since the delete | Integration | DeletionDetectionTest |
| D4-042 | A device that lost its state with files in place is refused before any push | Integration | DeletionDetectionTest |
| D4-043 | A device that lost its state rejoins into an empty folder | Integration | DeletionDetectionTest |
| D4-044 | A delete never reaches the server for a file that was never synced | Integration | DeletionDetectionTest |

### Applying deletions safely, with a delay (NFILESYNC-34)

26 automated cases `D4-045` to `D4-070` (26 Integration: in-process gRPC server, devices with their own folders). D4-026 was rewritten (see the change log). D4 so far: 70 cases; with D1 (145), D2 (279) and D3 (98) the plan holds 592. `mvn test`: 968 runs, 0 failures, 35 skipped.

| Id | Case | Layer | Test |
|---|---|---|---|
| D4-045 | A deletion is held for the hold time, then sent | Integration | DeletionHoldTest |
| D4-046 | Edits and new files are sent while deletions are held | Integration | DeletionHoldTest |
| D4-047 | A further deletion during the hold restarts it | Integration | DeletionHoldTest |
| D4-048 | A file that comes back during the hold is not deleted | Integration | DeletionHoldTest |
| D4-049 | A folder root that vanishes during the hold deletes nothing | Integration | DeletionHoldTest |
| D4-050 | A marker that vanishes during the hold discards the held deletions | Integration | DeletionHoldTest |
| D4-051 | The hold is shown to the person running the sync | Integration | DeletionHoldTest |
| D4-052 | A sync with nothing deleted does not wait | Integration | DeletionHoldTest |
| D4-053 | An unchanged file deleted on another device is removed and not sent back | Integration | DeletionApplyTest |
| D4-054 | A file with other bytes of the same size is kept and synced as an edit | Integration | DeletionApplyTest |
| D4-055 | A deleted folder with its files is removed, children first | Integration | DeletionApplyTest |
| D4-056 | A folder that gained a file here is kept and the file is sent | Integration | DeletionApplyTest |
| D4-057 | A folder holding only excluded content is kept, reported and not pushed as new | Integration | DeletionApplyTest |
| D4-058 | A link is removed without following it | Integration | DeletionApplyTest |
| D4-059 | A missing marker stops incoming deletes | Integration | DeletionApplyTest |
| D4-060 | A folder that cannot be listed gets no incoming deletes | Integration | DeletionApplyTest |
| D4-061 | An excluded file is not removed by an incoming delete | Integration | DeletionApplyTest |
| D4-062 | A file already gone here counts as done and the note is released | Integration | DeletionApplyTest |
| D4-063 | Applied deletions are repeatable and do nothing the second time | Integration | DeletionApplyTest |
| D4-064 | A rename is created before the old name is deleted | Integration | DeletionApplyTest |
| D4-065 | A file replaced by a folder of the same name is not removed by the delete | Integration | DeletionApplyTest |
| D4-066 | status --deleted lists the devices a note is waiting for | Integration | StatusDeletedTest |
| D4-067 | status --deleted says so when no note is waiting | Integration | StatusDeletedTest |
| D4-068 | status --deleted with a folder name limits the list to that share | Integration | StatusDeletedTest |
| D4-069 | status --deleted with an unknown folder name fails | Integration | StatusDeletedTest |
| D4-070 | status --deleted on a device that is not enrolled says so | Integration | StatusDeletedTest |

### Removing and unsharing folders (NFILESYNC-35)

49 automated cases `D4-071` to `D4-119` (49 Integration: in-process gRPC server and devices, the admin command, the client commands). D4 so far: 119 cases; with D1 (145), D2 (279) and D3 (98) the plan holds 641. `mvn test`: 1017 runs, 0 failures, 35 skipped.

| Id | Case | Layer | Test |
|---|---|---|---|
| D4-071 | Leaving drops the device from the members | Integration | ShareLeaveAndRetireTest |
| D4-072 | Leaving releases a note only the leaving device was holding back | Integration | ShareLeaveAndRetireTest |
| D4-073 | Leaving adds no deletion note and keeps the version | Integration | ShareLeaveAndRetireTest |
| D4-074 | Leaving an unknown share changes nothing | Integration | ShareLeaveAndRetireTest |
| D4-075 | Ending a share removes it from the list keeps its files and remembers the id | Integration | ShareLeaveAndRetireTest |
| D4-076 | A retired id is never used again | Integration | ShareLeaveAndRetireTest |
| D4-077 | The name is shared again as a new share once the kept files are moved away | Integration | ShareLeaveAndRetireTest |
| D4-078 | Ending a share is refused while it is being moved | Integration | ShareLeaveAndRetireTest |
| D4-079 | Ending a share removes its waiting chunks | Integration | ShareLeaveAndRetireTest |
| D4-080 | Ending an unknown share does nothing | Integration | ShareLeaveAndRetireTest |
| D4-081 | Unsharing with yes ends the share and keeps the files | Integration | AdminUnshareTest |
| D4-082 | Unsharing asks first and a yes goes ahead | Integration | AdminUnshareTest |
| D4-083 | Anything but yes cancels and changes nothing | Integration | AdminUnshareTest |
| D4-084 | Unsharing an unknown share fails | Integration | AdminUnshareTest |
| D4-085 | Removing deletes the local copy its state and its registry entry | Integration | FolderRemoveTest |
| D4-086 | Removing changes nothing on the server or on other devices | Integration | FolderRemoveTest |
| D4-087 | The question shows the file count and size and the excluded files separately | Integration | FolderRemoveTest |
| D4-088 | Answering no cancels and deletes nothing | Integration | FolderRemoveTest |
| D4-089 | An unsent new file refuses the removal | Integration | FolderRemoveTest |
| D4-090 | An edited synced file counts as unsent | Integration | FolderRemoveTest |
| D4-091 | A synced file the server no longer holds in that version refuses the removal | Integration | FolderRemoveTest |
| D4-092 | Force skips the checks shows the unsent count and keeps the unsent file | Integration | FolderRemoveTest |
| D4-093 | Leaving tells the server and drops the device from the members | Integration | FolderRemoveTest |
| D4-094 | A device that leaves no longer holds back a deletion note | Integration | FolderRemoveTest |
| D4-095 | A device that left can join again into an empty folder | Integration | FolderRemoveTest |
| D4-096 | An unreachable server refuses the removal without force | Integration | FolderRemoveTest |
| D4-097 | A forced leave with the server unreachable is sent on the next contact | Integration | FolderRemoveTest |
| D4-098 | Keep files keeps every file and only stops syncing | Integration | FolderRemoveTest |
| D4-099 | A missing folder only leaves and says so | Integration | FolderRemoveTest |
| D4-100 | A missing marker only leaves and deletes nothing | Integration | FolderRemoveTest |
| D4-101 | A marker with another folder id only leaves and deletes nothing | Integration | FolderRemoveTest |
| D4-102 | An unsynced link is kept and the file it points to is untouched | Integration | FolderRemoveTest |
| D4-103 | A synced link is removed without following it | Integration | FolderRemoveTest |
| D4-104 | A folder holding a kept file stays with its parents | Integration | FolderRemoveTest |
| D4-105 | A file changed just before it is deleted is kept | Integration | FolderRemoveTest |
| D4-106 | A kept file leaves the share in a partial state that keeps the marker and lists | Integration | FolderRemoveTest |
| D4-107 | Running it again finishes a partial removal | Integration | FolderRemoveTest |
| D4-108 | Running it again finishes a removal that was interrupted | Integration | FolderRemoveTest |
| D4-109 | A folder being removed is not synced | Integration | FolderRemoveTest |
| D4-110 | The home folder is never deleted | Integration | FolderRemoveTest |
| D4-111 | A folder holding another share is never deleted | Integration | FolderRemoveTest |
| D4-112 | A share ended on the server keeps the files whatever was asked | Integration | FolderRemoveTest |
| D4-113 | Remove with yes deletes the copy and leaves the server alone | Integration | FolderRemoveCommandTest |
| D4-114 | Remove of an unknown folder fails | Integration | FolderRemoveCommandTest |
| D4-115 | Keep files keeps the files and says so | Integration | FolderRemoveCommandTest |
| D4-116 | A partial removal is listed by status and folder list | Integration | FolderRemoveCommandTest |
| D4-117 | Sync refuses a folder that is being removed | Integration | FolderRemoveCommandTest |
| D4-118 | Sync after the administrator unshared drops the folder and keeps the files | Integration | FolderRemoveCommandTest |
| D4-119 | An unshared id cannot be joined again | Integration | FolderRemoveCommandTest |

### Test cases, randomized run and checklist (NFILESYNC-36)

24 automated cases `D4-120` to `D4-143` (Integration: in-process gRPC server and devices; the safeguard rules end to end and the randomized run). `mvn test`: 1096 runs, 0 failures, 42 skipped (the `@Disabled` lesson tests). With these, D4 holds 143 automated cases and 1 System case (D4-301, `system-test/run.sh`); with D1 (145), D2 (279) and D3 (98) the plan holds 665, above the 200 cumulative cases the epic asks for and the 50 new ones the deliverable needs. Every behaviour the plan names for D4 and where it is tested: offline edit against a later delete (kept) D4-027 and D4-002; delete of an unchanged file D4-053; note removal after all members D4-040 and D4-009; lost-state device D4-013 and D4-042/043; 60 second hold D4-045 to D4-052; complete `rm -rf` D4-120; interrupted `rm -rf` (spreads) D4-121 to D4-123; empty mount D4-124/125 and D4-036; missing and wrong-id marker D4-034/035/059/100/101; scan-error subtree D4-033 and D4-060; never-indexed file not sent as deleted D4-024 and D4-044; journal replay with a re-created file D4-048, D4-128 and D4-129; delete from a device with a wrong clock D4-126/127; `folder remove` D4-085 to D4-117 (changed file kept D4-089/090/105, excluded counted D4-087, leave only D4-099 to D4-101, `--force` D4-092/097) and unshare D4-075 to D4-084; randomized run D4-141 to D4-143. The obsolete D3 "deletes not sent" cases D3-052 and D3-088 were rewritten with their reason in the change log above.

The randomized run (`DeletionRandomRunTest`) has three devices make random edits, file and folder deletes, restarts and (in the second case) network cuts, some of them in the middle of a sync, for four fixed seeds; then every device syncs until nothing moves and the three folders and the server share must be identical, with no temporary file left. The seed is printed at the start of each run and named in a failure together with the list of steps. Replay one seed with `mvn test -Dtest=DeletionRandomRunTest -Dnodefilesync.randomSeed=<seed>`. Checked by hand over seeds 1000 to 1060 for both cases: all converge.

| Id | Case | Layer | Test |
|---|---|---|---|
| D4-120 | A complete `rm -rf` of the folder deletes nothing on the server or another device | Integration | DeletionSafeguardsTest |
| D4-121 | An `rm -rf` of all files that leaves the folder and marker spreads | Integration | DeletionSafeguardsTest |
| D4-122 | An interrupted `rm -rf` spreads what was removed and keeps the rest | Integration | DeletionSafeguardsTest |
| D4-123 | An interrupted `rm -rf` inside a subfolder spreads and keeps the folder | Integration | DeletionSafeguardsTest |
| D4-124 | An empty mount without the marker sends nothing and says so | Integration | DeletionSafeguardsTest |
| D4-125 | A folder mounted empty and filled again loses nothing | Integration | DeletionSafeguardsTest |
| D4-126 | A delete from a device with a clock an hour ahead syncs normally | Integration | DeletionSafeguardsTest |
| D4-127 | A delete from a device with a clock an hour behind syncs normally | Integration | DeletionSafeguardsTest |
| D4-128 | A held deletion whose file is created again with other bytes is kept and synced as an edit | Integration | DeletionSafeguardsTest |
| D4-129 | A folder created again during the hold keeps its new file | Integration | DeletionSafeguardsTest |
| D4-130 | A deletion made while the server is unreachable is sent on the next sync | Integration | DeletionSafeguardsTest |
| D4-131 | A program restart between the delete and the sync still sends the delete | Integration | DeletionSafeguardsTest |
| D4-132 | A program restart after applying a delete does not bring the file back | Integration | DeletionSafeguardsTest |
| D4-133 | Two devices deleting the same file leave one note and no error | Integration | DeletionSafeguardsTest |
| D4-134 | A device that joins after the delete never receives the file | Integration | DeletionSafeguardsTest |
| D4-135 | A device that was offline applies the delete when it syncs later | Integration | DeletionSafeguardsTest |
| D4-136 | Deleting the last file leaves the folder and marker on every device | Integration | DeletionSafeguardsTest |
| D4-137 | A read-only file is removed by an incoming delete | Integration | DeletionSafeguardsTest |
| D4-138 | A link removed locally is sent as deleted and its target stays | Integration | DeletionSafeguardsTest |
| D4-139 | A hundred deletes are sent and applied in one sync | Integration | DeletionSafeguardsTest |
| D4-140 | A file created by another device at the deleted path replaces the note and reaches the deleter | Integration | DeletionSafeguardsTest |
| D4-141 | The same seed gives the same plan and another seed another plan | Unit | DeletionRandomRunTest |
| D4-142 | Devices converge after random edits, deletes and restarts | Integration | DeletionRandomRunTest |
| D4-143 | Devices converge after random edits, deletes, restarts and network cuts | Integration | DeletionRandomRunTest |

### Failed deletes stay pending (NFILESYNC-65)

5 automated cases `D4-144` to `D4-147` and `D4-170` (Integration). A delete that cannot be applied stays pending: the file is listed as not ready, the device keeps reporting the older version so the server keeps the note, and the delete is applied on a later sync. The two lesson tests that covered this (missing marker, unwritable folder) are no longer `@Disabled` and are cases D4-144 and D4-145. D4 in all: 148 cases; the plan holds 827. `mvn test`: 1322 runs, 0 failures, 45 skipped.

| Id | Case | Layer | Test |
|---|---|---|---|
| D4-144 | A delete stopped by a missing marker is applied once the marker is back | Integration | SyncthingLessonsDeletionsApplyTest |
| D4-145 | A delete stopped by an unwritable folder is applied on the next sync and the file does not return | Integration | SyncthingLessonsDeletionsApplyTest |
| D4-146 | A failed delete shows as not ready on every sync and the server keeps the note until it is applied | Integration | DeletionSafeguardsTest |
| D4-147 | A file edited while its delete is pending wins as an edit | Integration | DeletionSafeguardsTest |
| D4-170 | A delete under a folder that cannot be listed stays pending, the server keeps the note, and it is applied once the folder can be listed | Integration | DeletionSafeguardsTest |

### Type changes, case-only renames and folder renames (NFILESYNC-66)

22 automated cases `D4-148` to `D4-169` (Integration, and Unit for the four server cases). A path that changes between file, folder and link is sent as a delete and a create in one push and applied on the other devices; a case-only rename makes the new name win on every device; a renamed folder uploads no data the server already holds (the server now removes deleted paths only after writing the new ones). The five lesson tests that covered this are no longer `@Disabled` and are cases D4-148 to D4-152; four lesson tests that asserted the old refusal were replaced by them. D4 in all: 169 cases; the plan holds 848. `mvn test`: 1334 runs, 0 failures, 40 skipped.

| Id | Case | Layer | Test |
|---|---|---|---|
| D4-148 | A case-only rename reaches every device as one file | Integration | SyncthingLessonsDeletionsRenameTest |
| D4-149 | A file replaced by a folder of the same name reaches every device | Integration | SyncthingLessonsDeletionsRenameTest |
| D4-150 | A folder replaced by a file of the same name reaches every device | Integration | SyncthingLessonsDeletionsRenameTest |
| D4-151 | A file replaced by a link reaches every device | Integration | SyncthingLessonsDeletionsRenameTest |
| D4-152 | Renaming a folder does not upload its files again | Integration | SyncthingLessonsDeletionsRenameTest |
| D4-153 | An entry deleted and created again at the same path in one push ends as the new entry | Unit | CoordinatorDeletionTest |
| D4-154 | The new entry is kept when it is listed before the delete of the same path | Unit | CoordinatorDeletionTest |
| D4-155 | A name that differs only in case is accepted when the old name is deleted in the same push | Unit | CoordinatorDeletionTest |
| D4-156 | A name that differs only in case is still refused while the old name is live | Unit | CoordinatorDeletionTest |
| D4-157 | A link replaced by a folder reaches every device | Integration | TypeChangeAndRenameSyncTest |
| D4-158 | A folder with several files replaced by a file leaves nothing behind on any device | Integration | TypeChangeAndRenameSyncTest |
| D4-159 | A type change is kept on the sending device when another device edited the file first | Integration | TypeChangeAndRenameSyncTest |
| D4-160 | A file edited here is kept when another device replaced it with a link | Integration | TypeChangeAndRenameSyncTest |
| D4-161 | A type change is held back with its deletes and sent once the hold is over | Integration | TypeChangeAndRenameSyncTest |
| D4-162 | A case-only rename of a folder moves every file under it | Integration | TypeChangeAndRenameSyncTest |
| D4-163 | A case-only rename removes the old name before the new name is written (case-insensitive target) | Integration | TypeChangeAndRenameSyncTest |
| D4-164 | Devices that renamed a file in different letter case end with one name each | Integration | TypeChangeAndRenameSyncTest |
| D4-165 | A case-only rename is not applied over a local edit of the old name | Integration | TypeChangeAndRenameSyncTest |
| D4-166 | A case-only rename stays a rename while the deletion is held back | Integration | TypeChangeAndRenameSyncTest |
| D4-167 | Renaming a folder of 40 files uploads no file data | Integration | TypeChangeAndRenameSyncTest |
| D4-168 | Renaming a folder with one edited file uploads only that file | Integration | TypeChangeAndRenameSyncTest |
| D4-169 | A file moved to another folder uploads no file data | Integration | TypeChangeAndRenameSyncTest |

System case:

| Id | Case | Layer | Test |
|---|---|---|---|
| D4-301 | A deleted file waits out the 60 second hold, then disappears on the server and the other device | System | run.sh |

### D4 manual checklist

| Id | Steps | Expected |
|---|---|---|
| D4-M1 | On the laptop delete a synced file in Explorer (Recycle Bin), then run `nodefilesync sync <share>` | The sync says it holds the deletion for 60 seconds, then reports `1 deleted`; the server copy is gone |
| D4-M2 | Run `nodefilesync sync <share>` on the PC | The file is removed on the PC and not sent back; `status --deleted` shows nothing waiting after every device synced |
| D4-M3 | Delete a synced file on the PC while the laptop edits the same file offline, then sync both | The edit survives on both devices; the file is not deleted |
| D4-M4 | Delete a whole synced subfolder on the laptop and sync both devices | The files and then the folder disappear on the PC; a new file the PC added in that folder keeps the folder and comes back to the laptop |
| D4-M5 | While the laptop is switched off, delete a file on the PC and sync; run `nodefilesync status --deleted` | The laptop is listed as the device the note waits for; after it syncs the list is empty |
| D4-M6 | Rename the share folder, run `sync`; rename it back | The sync says the folder is missing and deletes nothing anywhere; after renaming back the sync is normal |
| D4-M7 | Delete the marker `.nodefilesync-folder-id` and a file, run `sync` | The sync says the marker is missing and nothing is deleted on the server or other devices; after restoring the marker (same id) the delete goes through |
| D4-M8 | Set the laptop clock 10 minutes ahead, delete a file, run `sync` on both | A clock warning shows; the delete still spreads normally |
| D4-M9 | In PowerShell run `Remove-Item -Recurse` on a big synced folder and stop it with Ctrl+C part way, then `sync` | Accepted risk: the files already removed are deleted on the other devices, the rest stays; nothing else is touched |
| D4-M10 | Run `nodefilesync folder remove <share>` on the laptop after editing a synced file without syncing | The removal is refused with the unsent file listed; after `sync` it asks, then deletes the copy, its state and registry entry; the server and PC are unchanged |
| D4-M11 | Run `nodefilesync folder remove <share> --keep-files` and then `folder list` | The files stay, the share is no longer listed for this device, and the server drops the laptop from the share's members |
| D4-M12 | With the server stopped run `folder remove <share>`, then with `--force` | Refused without `--force`; with it the copy is removed (unsent changes are counted and the changed file kept) and the leave is sent on the next `sync` |
| D4-M13 | On the server run `nodefilesync-server admin folder unshare <share>`, answer `yes`, then run `sync` on a device | The share is gone from the list, the server and device files stay, the device says the share ended and stops syncing it |
| D4-M14 | On Windows make a file and a folder read-only, delete them on another device, then run `sync` | The read-only file and folder are removed, or the failure is reported by name and applied on the next sync; nothing stays half deleted |

## D5 cases (NFILESYNC-21)

### File watcher and scheduled checks (NFILESYNC-15)

99 automated cases `D5-001` to `D5-099` (Unit: schedule, backoff, own-write filter, not-ready list, settings and the `folder delay/pause/resume` commands; Integration: a real watcher on a folder and the sync agent with a real in-process server and two devices). `mvn test`: 1195 runs, 0 failures, 42 skipped (the `@Disabled` lesson tests); `system-test/run.sh`: 33 passed, no D5 system case yet (the test task adds it). D5 so far: 99 cases; with D1 (145), D2 (279), D3 (98) and D4 (143) the plan holds 764. No earlier case was rewritten. What is covered: send after the send delay and not while a file keeps changing; a copied-in tree and new subfolders; excluded files starting nothing; own writes and own removals not syncing again; the version check picking up another device's change; the deletion hold inside the agent (held, sent after the hold, an edit sent meanwhile, ended at once by stop and by `folder remove`); pause, resume, new delay and new excludes on a running folder; a folder added while running; an unreachable server retried with growing waits and reported once; a locked file listed as not ready, never deleted and sent once readable; `folder remove` stopping the watch and waiting for a running sync; an ended share dropping the folder and keeping the files. Not built here: the server's timer rescan of its own share files, and the control channel, autostart, status and logs.

| Id | Case | Layer | Test |
|---|---|---|---|
| D5-001 | The first wait is the start value and each next one doubles | Unit | BackoffTest |
| D5-002 | Waits stop growing at the longest wait | Unit | BackoffTest |
| D5-003 | Reset starts again from the first wait | Unit | BackoffTest |
| D5-004 | A start value above the longest wait uses the longest | Unit | BackoffTest |
| D5-005 | A zero start value still grows | Unit | BackoffTest |
| D5-006 | The first sync is due at once | Unit | FolderScheduleTest |
| D5-007 | A change is not sent before the send delay has passed | Unit | FolderScheduleTest |
| D5-008 | A change is sent once the send delay has passed without further changes | Unit | FolderScheduleTest |
| D5-009 | A further change restarts the quiet time | Unit | FolderScheduleTest |
| D5-010 | The version is checked every check interval | Unit | FolderScheduleTest |
| D5-011 | A check that finds the same version schedules the next check only | Unit | FolderScheduleTest |
| D5-012 | A check that finds another version makes a sync due at once | Unit | FolderScheduleTest |
| D5-013 | The whole folder is synced every rescan interval | Unit | FolderScheduleTest |
| D5-014 | A sync delays the next check and rescan | Unit | FolderScheduleTest |
| D5-015 | An unfinished sync is retried after the send delay then after twice as long each time | Unit | FolderScheduleTest |
| D5-016 | Retry waits never grow beyond the rescan interval when that is shorter than five minutes | Unit | FolderScheduleTest |
| D5-017 | A sync that finishes clean stops the retries and starts over | Unit | FolderScheduleTest |
| D5-018 | While the server cannot be reached only retries run and they back off | Unit | FolderScheduleTest |
| D5-019 | Changes and checks do not wake a failing folder before its retry | Unit | FolderScheduleTest |
| D5-020 | A sync after failures resumes normal checks and starts the retry waits over | Unit | FolderScheduleTest |
| D5-021 | A change during a sync is kept for the next one | Unit | FolderScheduleTest |
| D5-022 | A change seen before a sync started is done with once it runs | Unit | FolderScheduleTest |
| D5-023 | A new send delay applies to a pending change | Unit | FolderScheduleTest |
| D5-024 | The next wake is the earliest of the due times | Unit | FolderScheduleTest |
| D5-025 | A sync asked for is due at once | Unit | FolderScheduleTest |
| D5-026 | Setting the same send delay again keeps the growing retry waits | Unit | FolderScheduleTest |
| D5-027 | A file the sync wrote counts as own while it is unchanged | Unit | OwnWritesTest |
| D5-028 | A file edited after the sync wrote it is not own | Unit | OwnWritesTest |
| D5-029 | A file rewritten with the same size but another time is not own | Unit | OwnWritesTest |
| D5-030 | A path the sync never wrote is not own | Unit | OwnWritesTest |
| D5-031 | A removal by the sync counts as own until the path is created again | Unit | OwnWritesTest |
| D5-032 | The folders above a file the sync wrote count as own too | Unit | OwnWritesTest |
| D5-033 | A folder the sync created is still own after files are added to it | Unit | OwnWritesTest |
| D5-034 | A file not ready is listed but not changing at first | Unit | NotReadyFilesTest |
| D5-035 | A file not ready for five minutes is changing | Unit | NotReadyFilesTest |
| D5-036 | A file that is ready again leaves the list and starts over if it returns | Unit | NotReadyFilesTest |
| D5-037 | Lists are sorted | Unit | NotReadyFilesTest |
| D5-038 | The defaults are a minute for checks an hour for rescans and five minutes for changing | Unit | AgentSettingsTest |
| D5-039 | The environment sets the check and rescan intervals | Unit | AgentSettingsTest |
| D5-040 | A blank value keeps the default | Unit | AgentSettingsTest |
| D5-041 | A value that is not a number is refused by name | Unit | AgentSettingsTest |
| D5-042 | Zero and negative intervals are refused | Unit | AgentSettingsTest |
| D5-043 | An absurdly large interval is refused instead of breaking startup | Unit | AgentSettingsTest |
| D5-044 | A new file is reported | Integration | FolderWatcherTest |
| D5-045 | A changed file is reported | Integration | FolderWatcherTest |
| D5-046 | A removed file is reported | Integration | FolderWatcherTest |
| D5-047 | A file in an existing subfolder is reported with its relative path | Integration | FolderWatcherTest |
| D5-048 | A subfolder created later is watched and its files are reported | Integration | FolderWatcherTest |
| D5-049 | Files put into a folder before it is watched are reported when it is found | Integration | FolderWatcherTest |
| D5-050 | A whole folder copied in is reported file by file | Integration | FolderWatcherTest |
| D5-051 | Many files with a common prefix are all reported | Integration | FolderWatcherTest |
| D5-052 | The marker file and the temporary space are never reported | Integration | FolderWatcherTest |
| D5-053 | Nothing is reported after the watcher is closed | Integration | FolderWatcherTest |
| D5-054 | When the folder itself is removed the watcher is broken and reports the whole folder | Integration | FolderWatcherTest |
| D5-055 | A missing folder cannot be watched | Integration | FolderWatcherTest |
| D5-056 | A folder with many subfolders is watched throughout | Integration | FolderWatcherTest |
| D5-057 | Delay sets the send delay in seconds | Unit | FolderRunSettingsCommandTest |
| D5-058 | Delay refuses zero negative text and too long values | Unit | FolderRunSettingsCommandTest |
| D5-059 | Delay refuses an unknown folder | Unit | FolderRunSettingsCommandTest |
| D5-060 | Delay keeps the excludes and the enabled state | Unit | FolderRunSettingsCommandTest |
| D5-061 | Pause stops the folder and list shows it paused | Unit | FolderRunSettingsCommandTest |
| D5-062 | Pausing a paused folder says so and changes nothing | Unit | FolderRunSettingsCommandTest |
| D5-063 | Resume syncs the folder again | Unit | FolderRunSettingsCommandTest |
| D5-064 | Resuming a folder that is not paused says so | Unit | FolderRunSettingsCommandTest |
| D5-065 | Pause and resume refuse an unknown folder | Unit | FolderRunSettingsCommandTest |
| D5-066 | A folder being removed cannot be resumed | Unit | FolderRunSettingsCommandTest |
| D5-067 | Run refuses a device that is not enrolled | Unit | FolderRunSettingsCommandTest |
| D5-068 | Run refuses while another process holds the state folder | Unit | FolderRunSettingsCommandTest |
| D5-069 | A change on one device reaches the other without a command | Integration | AgentSyncTest |
| D5-070 | An edit on the second device comes back to the first | Integration | AgentSyncTest |
| D5-071 | A changed file is not sent before the send delay has passed | Integration | AgentSyncTest |
| D5-072 | A file that keeps changing is not sent until it stops | Integration | AgentSyncTest |
| D5-073 | Files in a subfolder created while running are sent | Integration | AgentSyncTest |
| D5-074 | A folder copied in with many files is sent whole | Integration | AgentSyncTest |
| D5-075 | Files the agent receives are not taken for changes and not synced again | Integration | AgentSyncTest |
| D5-076 | A file the agent removed because another device deleted it is not taken for a change | Integration | AgentSyncTest |
| D5-077 | A change to an excluded file does not start a sync | Integration | AgentSyncTest |
| D5-078 | A deletion is sent after the hold and removed on the other device | Integration | AgentSyncTest |
| D5-079 | An edit is sent while a deletion is held | Integration | AgentSyncTest |
| D5-080 | A change made by another device is picked up by the version check | Integration | AgentSyncTest |
| D5-081 | Changes made while no agent ran are sent when it starts | Integration | AgentSyncTest |
| D5-082 | A folder added while the agent runs starts syncing | Integration | AgentSyncTest |
| D5-083 | A paused folder is not synced and resume catches up | Integration | AgentSyncTest |
| D5-084 | A new send delay applies to the running folder | Integration | AgentSyncTest |
| D5-085 | New excludes apply to the running folder at once | Integration | AgentSyncTest |
| D5-086 | An unreachable server is retried with growing waits and reported once | Integration | AgentSyncTest |
| D5-087 | An unreadable file is not ready never deleted and sent once it can be read | Integration | AgentSyncTest |
| D5-088 | A file not ready for the changing time is listed as changing | Integration | AgentSyncTest |
| D5-089 | Removing the folder stops watching at once | Integration | AgentSyncTest |
| D5-090 | A folder being removed is not started by the agent | Integration | AgentSyncTest |
| D5-091 | Folder remove ends a running deletion hold instead of waiting it out | Integration | AgentSyncTest |
| D5-092 | Folder remove waits for a sync that is still running | Integration | AgentSyncTest |
| D5-093 | Folder remove gives up when a sync stays running and finishes on the next run | Integration | AgentSyncTest |
| D5-094 | A sync started after the removal was recorded is refused | Integration | AgentSyncTest |
| D5-095 | An ended share stops the folder and keeps the files | Integration | AgentSyncTest |
| D5-096 | Stopping the agent stops syncing | Integration | AgentSyncTest |
| D5-097 | Stopping the agent ends a deletion hold at once | Integration | AgentSyncTest |
| D5-098 | The status shows the folder as idle once it is synced | Integration | AgentSyncTest |
| D5-099 | Two devices editing different files both end with both | Integration | AgentSyncTest |

### D5 manual checklist

| Id | Steps | Expected |
|---|---|---|
| D5-M1 | Run `nodefilesync run` on the PC and the laptop, save a game on the PC | The save reaches the laptop about the send delay (5 s) plus transfer time after the last write, with no command typed |
| D5-M2 | While `run` is going, keep a large file being written (a long copy) | Nothing of that file is sent until it stops changing |
| D5-M3 | Open a synced file exclusively in another program (Windows) and edit the rest | The rest syncs; the open file is reported as not ready, is not deleted, and is sent once it is closed |
| D5-M4 | Run `folder delay <share> 20`, edit a file, watch the other device | The change arrives about 20 s after the last write, without restarting `run` |
| D5-M5 | `folder pause <share>`, change a file, wait, then `folder resume <share>` | Nothing is sent while paused; the change is sent after resume |
| D5-M6 | Stop the server, change a file, restart the server | `run` reports once that the server cannot be reached, retries with growing waits and syncs when the server is back |
| D5-M7 | Delete a file while `run` is going | The sync says it holds the deletion for 60 s; the file disappears on the other device after that |
| D5-M8 | Run `folder remove <share>` while `run` is going | The agent stops watching that folder at once; the removal completes and `run` keeps the other folders |
| D5-M9 | Start `run` while another `run` or command holds the state | The second one waits up to 30 s, then is refused |

### Client autostart, status and logs (NFILESYNC-37)

50 automated cases `D5-100` to `D5-149` (Unit: activity log and rotation, autostart commands and unit text, thread-routed output; Integration: the agent's control channel with real commands, `status`, `stop`, `logs`, the log of deletions with a real server and two devices). Windows commands are unit-tested as text only; systemd and Task Scheduler are not run here. `mvn test`: 1245 runs, 0 failures, 42 skipped (the `@Disabled` lesson tests); `system-test/run.sh`: 33 passed. D5 so far: 149 cases; with D1 (145), D2 (279), D3 (98) and D4 (143) the plan holds 814. No earlier case was rewritten. What is covered: commands going through the running agent and failing without change when the lock is held and nothing answers; `stop`; `status` with agent state, folders, problems, paused folders and recent errors; `logs`; the log's rotation and the deletion lines with the deleting device's id; Task Scheduler and systemd text and the order of the commands. Not built here: the system case for autostart, and names instead of ids for deleting devices.

| D5-100 | A log line has the time, the level and the text | Unit | ActivityLogTest |
| D5-101 | The tail is the last lines, oldest first | Unit | ActivityLogTest |
| D5-102 | A log never written has no lines | Unit | ActivityLogTest |
| D5-103 | A full file is replaced and the old one kept numbered | Unit | ActivityLogTest |
| D5-104 | Only the given number of files is kept | Unit | ActivityLogTest |
| D5-105 | The tail reads on into the rotated files | Unit | ActivityLogTest |
| D5-106 | The oldest file is deleted, not the newest | Unit | ActivityLogTest |
| D5-107 | Recent errors are only the error lines | Unit | ActivityLogTest |
| D5-108 | A text with newlines stays one line | Unit | ActivityLogTest |
| D5-109 | A tee stream prints and logs each line | Unit | ActivityLogTest |
| D5-110 | A log in a folder that cannot be written does not throw | Unit | ActivityLogTest |
| D5-111 | The Windows task runs the agent when the user logs on | Unit | AutostartTest |
| D5-112 | The Windows commands to start, end and delete the task | Unit | AutostartTest |
| D5-113 | Install on Windows creates the task, then starts it | Unit | AutostartTest |
| D5-114 | Install on Windows fails when the task is refused and does not start it | Unit | AutostartTest |
| D5-115 | Uninstall on Windows ends and deletes the task | Unit | AutostartTest |
| D5-116 | The systemd unit runs the agent and restarts it on failure | Unit | AutostartTest |
| D5-117 | A path with a space stays one argument in the unit | Unit | AutostartTest |
| D5-118 | Install on Linux writes the unit, then enables and starts it | Unit | AutostartTest |
| D5-119 | Install on Linux fails when systemctl refuses the unit | Unit | AutostartTest |
| D5-120 | Install on Linux without systemctl reports it and exits non-zero | Unit | AutostartTest |
| D5-121 | Installing twice replaces the unit | Unit | AutostartTest |
| D5-122 | Uninstall on Linux disables the unit and deletes the file | Unit | AutostartTest |
| D5-123 | Uninstall when nothing was installed changes nothing | Unit | AutostartTest |
| D5-124 | A system without support is refused | Unit | AutostartTest |
| D5-125 | The system is told from its name | Unit | AutostartTest |
| D5-126 | Install refuses to run from classes instead of a jar | Unit | AutostartTest |
| D5-127 | A change goes to the running agent while it holds the state | Integration | AgentControlTest |
| D5-128 | A reading command answers from the running agent | Integration | AgentControlTest |
| D5-129 | A lock held with no answer fails the command and changes nothing | Integration | AgentControlTest |
| D5-130 | With no agent a command runs directly and releases the lock | Integration | AgentControlTest |
| D5-131 | A relative path is relative to the folder the command was typed in | Integration | AgentControlTest |
| D5-132 | `stop` asks the agent to stop and waits until it has | Integration | AgentControlTest |
| D5-133 | `stop` with no agent says not running | Integration | AgentControlTest |
| D5-134 | `status` through the agent says it runs and shows each folder | Integration | AgentControlTest |
| D5-135 | `status` shows why a folder cannot sync | Integration | AgentControlTest |
| D5-136 | `status` with no agent says so and lists paused folders | Integration | AgentControlTest |
| D5-137 | `status` lists the recent errors from the log | Integration | AgentControlTest |
| D5-138 | `status` with a folder name shows only that folder | Integration | AgentControlTest |
| D5-139 | `enroll` is refused while an agent runs | Integration | AgentControlTest |
| D5-140 | `folder remove` without `--yes` is refused while an agent runs | Integration | AgentControlTest |
| D5-141 | `logs` runs directly while another process holds the state | Integration | AgentControlTest |
| D5-142 | `logs -n` shows the last lines asked for | Integration | AgentControlTest |
| D5-143 | `logs` with nothing logged says so | Integration | AgentControlTest |
| D5-144 | The control socket is open to its owner only | Integration | AgentControlTest |
| D5-145 | A captured command returns what it printed and its exit code | Unit | ThreadOutputTest |
| D5-146 | Another thread keeps printing to the real stream | Unit | ThreadOutputTest |
| D5-147 | Uninstall puts the original streams back | Unit | ThreadOutputTest |
| D5-148 | Closing the control channel waits for a reply still being made | Integration | ControlChannelTest |
| D5-149 | The log names what was deleted and by which device, by the device's name and not its id | Integration | AgentSyncTest |

### Hung server, game-save runs and Syncthing lessons (NFILESYNC-38)

8 automated cases `D5-150` to `D5-157` (Integration: the control channel against a server that accepts and never replies; the game-save run with two devices, a real server and the agent, no manual `sync`). The 66 D5 lesson tests (`SyncthingLessonsAgentScheduleTest`, `SyncthingLessonsAgentWatcherTest`, `SyncthingLessonsAgentSyncTest`, `SyncthingLessonsAutostartTest`) are extra and have no case id; 5 of them are `@Disabled` for open bugs. `mvn test`: 1319 runs, 0 failures, 47 skipped (the `@Disabled` lesson tests); `system-test/run.sh`: 34 passed (new case D5-301: the agent syncs a changed file to the other device with no manual `sync`). D5 in all: 157 cases; with D1 (145), D2 (279), D3 (98) and D4 (143) the plan holds 822. No earlier case was rewritten. The game-saves acceptance task follows below.

| Id | Case | Type | Class |
|---|---|---|---|
| D5-150 | A command still answers while a sync is stuck on a server that never replies | Integration | AgentControlTest |
| D5-151 | A save made on the PC reaches the laptop with no command | Integration | AgentGameSavesTest |
| D5-152 | A session played on the laptop comes back to the PC | Integration | AgentGameSavesTest |
| D5-153 | A game that saves again and again leaves the laptop with the last save | Integration | AgentGameSavesTest |
| D5-154 | Screenshots in a subfolder sync; temporary and backup files do not | Integration | AgentGameSavesTest |
| D5-155 | A save slot deleted on the PC is removed from the laptop after the hold | Integration | AgentGameSavesTest |
| D5-156 | A laptop that was off gets the latest save when its agent starts, and nothing else | Integration | AgentGameSavesTest |
| D5-157 | A save written while the agent was stopped is sent when it starts again | Integration | AgentGameSavesTest |

### Retry cap, "changing" status and device names (NFILESYNC-67)

5 automated cases `D5-158` to `D5-162`. The wait after a failed or unfinished sync is capped at 5 minutes (or the rescan interval when that is shorter) instead of the rescan interval; `status` shows `changing` while a change waits out the send delay; the server's manifest answer carries the names of the devices that deleted entries, and the log shows the name, or the id when the server gave none. D5-016 and D5-149 were rewritten for these rules and keep their ids. D5 in all: 162 cases; the plan holds 853. `mvn test`: 1339 runs, 0 failures, 40 skipped.

| Id | Case | Layer | Test |
|---|---|---|---|
| D5-158 | Retry waits after failures never grow beyond five minutes | Unit | FolderScheduleTest |
| D5-159 | A send delay longer than five minutes still retries after five | Unit | FolderScheduleTest |
| D5-160 | A change waiting out the send delay shows as `changing`, then `idle` | Integration | AgentSyncTest |
| D5-161 | The server's answer names the devices that deleted entries | Integration | AgentSyncTest |
| D5-162 | The log shows the device id when the server gave no name | Integration | AgentSyncTest |

### The server watches its own shares like a device (NFILESYNC-68)

30 automated cases `D5-163` to `D5-192` (`ServerDeviceTest`, `ShareWatchersTest`) and 1 System case (`D5-304`, `system-test/run.sh`: 37 passed, 0 failed; not counted in the totals). The server compares each share's folder with the share index and sends the difference as a push by the device id `server`; `FolderWatcher`, `FolderSchedule`, `NotReadyFiles`, `Backoff`, `AgentSettings` and `FolderStatus` moved from the client module to `core` (package `core.watch`) so the server runs the same code; no earlier case changed. D5 in all: 192 cases; the plan holds 883. `mvn test`: 1369 runs, 0 failures, 40 skipped.

| Id | Case | Type | Class |
|---|---|---|---|
| D5-163 | A file edited in the share folder on the server is sent to the devices, and its chunks can be downloaded | Integration | ServerDeviceTest |
| D5-164 | A new file made in the share folder is sent | Integration | ServerDeviceTest |
| D5-165 | A new folder with a file in it is sent with both entries | Integration | ServerDeviceTest |
| D5-166 | A file deleted in the share folder is held back, then sent as a deletion by `server` | Integration | ServerDeviceTest |
| D5-167 | The server's deletion note waits for every device that has not applied it | Integration | ServerDeviceTest |
| D5-168 | A deletion that appears during the hold restarts the hold | Integration | ServerDeviceTest |
| D5-169 | A file that is back after the hold is not deleted | Integration | ServerDeviceTest |
| D5-170 | What the server wrote for a device push is not taken for a server edit | Integration | ServerDeviceTest |
| D5-171 | A device deletion the server applied is not sent back as a new file | Integration | ServerDeviceTest |
| D5-172 | A device edit is not reverted by the server looking | Integration | ServerDeviceTest |
| D5-173 | A file edited on the server after a device deleted it is kept as an edit | Integration | ServerDeviceTest |
| D5-174 | A file edited on both sides goes to the server's copy when it is newer | Integration | ServerDeviceTest |
| D5-175 | A file edited on both sides goes to the device's copy when it is newer | Integration | ServerDeviceTest |
| D5-176 | A file a device edited is not deleted by the server's deletion of its older copy | Integration | ServerDeviceTest |
| D5-177 | A missing share folder changes nothing and is reported | Integration | ServerDeviceTest |
| D5-178 | Without the folder marker nothing is deleted but new files are sent | Integration | ServerDeviceTest |
| D5-179 | A marker holding another share id stops deletions too | Integration | ServerDeviceTest |
| D5-180 | An emptied share folder without its marker deletes nothing | Integration | ServerDeviceTest |
| D5-181 | A folder that cannot be read is not taken for deleted | Integration | ServerDeviceTest |
| D5-182 | A name the share does not take is reported and not sent | Integration | ServerDeviceTest |
| D5-183 | A second look with nothing changed sends nothing | Integration | ServerDeviceTest |
| D5-184 | A share that is being moved is left alone | Integration | ServerDeviceTest |
| D5-185 | Pausing a share is kept across restarts | Integration | ServerDeviceTest |
| D5-186 | A new file made in the share folder is sent with no command | Integration | ShareWatchersTest |
| D5-187 | An edit made in the share folder is sent with no command | Integration | ShareWatchersTest |
| D5-188 | A delete made in the share folder is sent after the hold with no command | Integration | ShareWatchersTest |
| D5-189 | An edit made while the server was not watching is found when it starts | Integration | ShareWatchersTest |
| D5-190 | A paused share is not watched until it is resumed, then it is scanned | Integration | ShareWatchersTest |
| D5-191 | Pausing an unknown share is refused | Integration | ShareWatchersTest |
| D5-192 | `admin status` shows each share and its watcher, running or not | Integration | ShareWatchersTest |
| D5-304 | A file made, edited and deleted in the share folder on the server reaches the devices with no command typed | System | run.sh |

### A code for every error (NFILESYNC-70)

36 automated cases `D5-201` to `D5-236` (Unit, Integration). Every error has its own code, shown at the end of its message (`[SYNC-201]`) and listed in `docs/TROUBLESHOOTING.md`. The server sends the code with a failed call and the device decides by the code, never by the text. The existing cases that check a refusal now read it as a code with a reason; what they check did not change. The lesson test `SyncthingLessonsAgentSyncTest` that failed now and then waits for the idle state instead of reading it once. D5 in all: 236 cases; the plan holds 927. `mvn test`: 1430 runs, 0 failures, 0 skipped.

| Id | Case | Type | Class |
|---|---|---|---|
| D5-201 | No two errors share a code | Unit | ErrorCodeTest |
| D5-202 | The number of a code fits its area | Unit | ErrorCodeTest |
| D5-203 | The troubleshooting page lists every code with its meaning and advice, and no other code | Unit | ErrorCodeTest |
| D5-204 | Every reason to refuse a share name has its own code | Unit | ErrorCodeTest |
| D5-205 | A code sent with a server error arrives at the caller | Unit | ErrorCodeTest |
| D5-206 | A server error without a code, or with an unknown one, has none | Unit | ErrorCodeTest |
| D5-207 | A message ends with its code in brackets | Unit | ErrorCodeTest |
| D5-208 | An exception that carries a code gives it; any other gets the fallback | Unit | ErrorCodeTest |
| D5-209 | Every reason to refuse a server path has its own code | Unit | ServerFolderPathRulesTest |
| D5-210 | A server path that cannot be written to has its own code | Unit | ServerFolderPathRulesTest |
| D5-211 | Every reason to refuse a new share has its own code | Integration | ShareJoinerTest |
| D5-212 | A removed device gets another code than an unknown one | Integration | AuthInterceptorTest |
| D5-213 | Every reason to refuse an enrollment has its own code | Integration | SyncServiceImplTest |
| D5-214 | A refused call carries the code of its reason | Integration | SyncServiceFilesTest |
| D5-215 | A refused upload carries the code of its reason | Integration | SyncServiceFilesTest |
| D5-216 | The code of the server wins over the status | Unit | ServerErrorCodesTest |
| D5-217 | A server error without a code gets one by its status | Unit | ServerErrorCodesTest |
| D5-218 | Every server error is shown with exactly its own code | Unit | ServerErrorCodesTest |
| D5-219 | An ended share is recognized whatever text the server writes | Integration | ServerErrorCodesTest |
| D5-220 | A stopped share is recognized whatever text the server writes | Integration | ServerErrorCodesTest |
| D5-221 | The text alone does not end a share | Integration | ServerErrorCodesTest |
| D5-222 | A refused token is shown with its code | Integration | EnrollCommandTest |
| D5-223 | An unreachable server is shown with its code | Integration | EnrollCommandTest |
| D5-224 | Wrong arguments are shown with their code and the usage | Integration | EnrollCommandTest |
| D5-225 | A state folder that cannot be used is shown with its code | Integration | EnrollCommandTest |
| D5-226 | A damaged device file is reported with its name and code | Unit | DeviceRegistryTest |
| D5-227 | A damaged share list is reported with its name and code | Unit | SyncthingLessonsServerStateTest |
| D5-228 | A state file that cannot be written is reported with its name and code | Unit | SyncthingLessonsServerStateTest |
| D5-229 | Moving a share that is already being moved is refused with its own code | Integration | FolderMoverTest |
| D5-230 | A state folder path too long for the control socket has its own code | Integration | ControlChannelTest |
| D5-231 | A code the server sends with a refused enrollment is shown | Integration | EnrollCommandTest |
| D5-232 | A refused enrollment without a reason shows the meaning of its code | Integration | EnrollCommandTest |
| D5-233 | A piece missing on the server leaves the file for a later sync | Integration | ServerErrorCodesTest |
| D5-234 | A share that disappears during a download stops the sync | Integration | ServerErrorCodesTest |
| D5-235 | A share the server does not know is reported with its code | Integration | ServerErrorCodesTest |
| D5-236 | Adding a folder with an unusable exclude pattern is refused with its code | Integration | FolderAddCommandTest |

### Clearer messages for permission errors and stopped shares (NFILESYNC-69)

2 automated cases `D5-199` and `D5-200` (Unit, Integration). A refused file write that is a plain access-denied error now says "permission denied"; only a sharing violation keeps "still held open" (the waiting and retry logic did not change; the existing permission case also checks the new wording). A device that asks for a chunk of a share the server stopped (folder or marker missing) is told "the server stopped this share, ask the server owner" instead of "the server copy is incomplete". D5 in all: 200 cases; the plan holds 891. `mvn test`: 1394 runs, 0 failures, 0 skipped.

| Id | Case | Type | Class |
|---|---|---|---|
| D5-199 | A sharing violation on a file write still says the file is held open | Unit | SyncthingLessonsNamesAssembleTest |
| D5-200 | Download from a stopped share tells the device to ask the server owner | Integration | SyncServiceFilesTest |

### Review fixes: the server ignores its own writes and checks versions cheaply

6 automated cases `D5-193` to `D5-198` (Unit). The server no longer looks at a whole share again after its own write for a device's push: the share writer remembers what it wrote or removed and the share worker skips a look whose only cause is changes to those paths. A version check reads the version from memory on both sides instead of parsing the whole manifest. The worker and supervisor code the client and the server shared is now one set of classes in `core.watch` (no case changed). D5 in all: 198 cases; the plan holds 889. `mvn test`: 1375 runs, 0 failures, 40 skipped.

| Id | Case | Layer | Test |
|---|---|---|---|
| D5-193 | What the share writer wrote is its own write until someone changes it | Unit | ShareWriterTest |
| D5-194 | A removal the share writer made is its own write while the path stays absent | Unit | ShareWriterTest |
| D5-195 | After a look every path counts as foreign again | Unit | ShareWriterTest |
| D5-196 | The manifest version follows the stored manifest without reading it | Unit | ShareWriterTest |
| D5-197 | A waited-out change is the only reason for a sync when nothing else is due | Unit | FolderScheduleTest |
| D5-198 | A change is not the only reason when a rescan or a requested sync is due | Unit | FolderScheduleTest |

### Startup and CLI fixes

1 automated case `D2-280` (Integration). `enroll` on a device that already holds credentials now refuses unless `--yes` confirms; `--yes` replaces them. A taken server port, an empty user home, `--help` on every `admin` command and registry entries missing fields are covered by the seven lesson tests that are no longer `@Disabled`. The plan holds 890. `mvn test`: 1386 runs, 0 failures, 7 skipped; `system-test/run.sh`: 37 passed.

| Id | Case | Type | Class |
|---|---|---|---|
| D2-280 | `enroll --yes` on an already enrolled device replaces the stored credentials | Integration | SyncthingLessonsEnrollTest |

### Manual checks (autostart, status and logs)

Run on the user's own machines; does not count toward the totals.

| Id | Check | Expected |
|---|---|---|
| D5-M10 | On Windows run `nodefilesync install`, restart the PC, log on, run `nodefilesync status` | `agent: running`; the task `NodeFileSync` is in Task Scheduler |
| D5-M11 | On Linux run `nodefilesync install` and `loginctl enable-linger`, reboot without logging in, then log in and run `nodefilesync status` | `agent: running` |
| D5-M12 | Run `nodefilesync stop` with the agent running, then again | `stopped`, then `not running` |
| D5-M13 | Run `nodefilesync uninstall`, restart | The agent does not start by itself; `uninstall` stopped the running one |
| D5-M14 | While the agent runs, `nodefilesync folder add ..\saves --name saves` from another folder, and `nodefilesync folder remove saves --yes` | Both go through the agent; the relative path means the folder you typed it in |
| D5-M15 | Delete a file on the laptop, then on the PC run `nodefilesync logs` | A line `deleted <file> (by device <id>)` |
| D5-M16 | On Windows, as another user, run `nodefilesync status` and `nodefilesync stop` against the first user's running agent | Both are refused (the named pipe is the owner's only) and the agent keeps running |
| D5-M17 | Add a share at a drive root (`D:\`) and save a file | The share syncs; the marker file is created at the root and nothing outside the share is touched |
| D5-M18 | With `run` going on the laptop, suspend it for 10 minutes, wake it, change a file on the PC | The laptop catches up within the check interval without restarting `run` |
| D5-M19 | On Windows, put a junction inside a synced folder pointing outside it | The junction is not followed and nothing outside the share is sent |

### Game saves end-to-end acceptance (NFILESYNC-17)

2 new System cases (`system-test/run.sh`: 36 passed, 0 failed with them; `mvn test` unchanged at 1319 runs, 0 failures, 47 skipped; not counted in the totals, like D2-301 and following): `D5-302` a game save written on the PC while both agents run reaches the second device with no command, then a session on the second device (changed save, new slot) comes back to the PC, and both copies equal the server's by hash; `D5-303` the release jars run alone (the install folders hold only `nodefilesync.jar`) and answer `--help` and an admin command. The system test now runs the release jars, so every system case runs against them. No new unit or integration case: the in-process version of the game-save run is D5-151 to D5-157. The release jars are `nodefilesync-client-cli/target/release/nodefilesync-client.jar` and `nodefilesync-server-cli/target/release/nodefilesync-server.jar` (`mvn -DskipTests package`).

No new case. Five agent lesson tests are no longer `@Disabled` (no case ids; the plan count is unchanged): the retry wait capped at 5 minutes and the `changing` status while a change waits for the send delay already held; the own-writes list now forgets a path as soon as it no longer looks as the sync left it, an excluded file that cannot be read is no longer listed as not ready, and a listener that throws makes the watcher report a full rescan instead of ending. 3 lesson tests stay `@Disabled`.

| Id | Case | Type | Class |
|---|---|---|---|
| D5-302 | A game saved on one device continues on the other and comes back, with no command typed | System | run.sh |
| D5-303 | The release jars run alone, without a lib folder | System | run.sh |

### Manual check: continue a game between Windows and Linux

Run on the user's own machines, with copies of real saves (never the only copy); follow the setup in `README.md` ("Set up game saves on two devices"). Does not count toward the totals.

| Id | Check | Expected |
|---|---|---|
| D5-M20 | Build the jars (`mvn -DskipTests package`), copy each to its machine, run `java -jar nodefilesync-client.jar --help` on Windows and Linux | Help shows on both with no extra Java option |
| D5-M21 | Set up the server, the Windows PC and the Linux laptop as in the README; on each device `nodefilesync status` | `agent: running` on both, the folder `game-saves` listed on both |
| D5-M22 | On the PC play a short session in the real game, quit it, wait 15 seconds | `nodefilesync status` on the PC shows `idle`; the save files on the server equal the PC's |
| D5-M23 | On the laptop (no command typed) start the game | The game loads the save from the PC session; the file sizes and times match the PC |
| D5-M24 | Play on the laptop, quit, wait 15 seconds, then start the game on the PC | The PC continues from the laptop's session; `nodefilesync logs` on the PC shows the received files |
| D5-M25 | Shut the laptop down, play on the PC, start the laptop | The laptop's agent catches up on its own and the game continues from the PC's last save |

## D6 cases (NFILESYNC-22)

### Tickets between devices (NFILESYNC-40)

24 automated cases `D6-001` to `D6-024`. The server signs a ticket for two devices that both joined the share; the serving device checks the signature, the devices, the folder and the 15 minutes. `mvn test`: 1454 runs, 0 failures, 0 skipped.

| Id | Case | Type | Class |
|---|---|---|---|
| D6-001 | A ticket for this device and folder is accepted | Unit | TicketVerifierTest |
| D6-002 | A missing ticket is refused | Unit | TicketVerifierTest |
| D6-003 | A ticket stops working at its expiry time | Unit | TicketVerifierTest |
| D6-004 | A ticket for another folder is refused | Unit | TicketVerifierTest |
| D6-005 | A ticket for another serving device is refused | Unit | TicketVerifierTest |
| D6-006 | A ticket signed with another key is refused | Unit | TicketVerifierTest |
| D6-007 | A ticket changed after signing is refused | Unit | TicketVerifierTest |
| D6-008 | A signature of the wrong length is refused | Unit | TicketVerifierTest |
| D6-009 | Signed bytes that are not a ticket are refused | Unit | TicketVerifierTest |
| D6-010 | A ticket larger than any real one is refused | Unit | TicketVerifierTest |
| D6-011 | A server key that is not a key is reported | Unit | TicketVerifierTest |
| D6-012 | An issued ticket names both devices and the folder and lasts fifteen minutes | Unit | TicketSignerTest |
| D6-013 | The serving device accepts an issued ticket until it expires | Unit | TicketSignerTest |
| D6-014 | The key stays the same after a restart | Unit | TicketSignerTest |
| D6-015 | The key file is readable by its owner only | Unit | TicketSignerTest |
| D6-016 | A damaged key file is reported and not replaced | Unit | TicketSignerTest |
| D6-017 | A member gets a ticket that the serving device accepts | Integration | PeerTicketCallsTest |
| D6-018 | A device that did not join the share gets no ticket | Integration | PeerTicketCallsTest |
| D6-019 | No ticket is issued for a serving device outside the share | Integration | PeerTicketCallsTest |
| D6-020 | A device that left the share gets no ticket | Integration | PeerTicketCallsTest |
| D6-021 | No ticket is issued for a removed serving device | Integration | PeerTicketCallsTest |
| D6-022 | An unknown share is named as the reason | Integration | PeerTicketCallsTest |
| D6-023 | A device without valid credentials gets neither ticket nor key | Integration | PeerTicketCallsTest |
| D6-024 | An unsupported protocol version is refused | Integration | PeerTicketCallsTest |

### Swarm (NFILESYNC-39)

89 automated cases `D6-025` to `D6-113`. A device downloads a file's chunks from the server and from other devices at the same time; a slow, lying or unreachable device is replaced by the server. `mvn test`: 1547 runs, 0 failures, 0 skipped.

| Id | Case | Type | Class |
|---|---|---|---|
| D6-025 | Chunks spread over several sources are all fetched | Unit | SwarmDownloadTest |
| D6-026 | Each chunk is requested once when every source answers | Unit | SwarmDownloadTest |
| D6-027 | Chunks are requested in another order each time | Unit | SwarmDownloadTest |
| D6-028 | A source never gets more requests at once than allowed | Unit | SwarmDownloadTest |
| D6-029 | A faster source serves more chunks | Unit | SwarmDownloadTest |
| D6-030 | A failed request moves to another source | Unit | SwarmDownloadTest |
| D6-031 | A source that keeps failing is skipped also in the next run | Unit | SwarmDownloadTest |
| D6-032 | Failures between good answers do not skip a source | Unit | SwarmDownloadTest |
| D6-033 | A chunk with wrong content is not stored and comes from another source | Unit | SwarmDownloadTest |
| D6-034 | A chunk a source no longer holds moves on without blaming the source | Unit | SwarmDownloadTest |
| D6-035 | A stuck last request is repeated elsewhere and cancelled | Unit | SwarmDownloadTest |
| D6-036 | A chunk is never requested from more than two sources at once | Unit | SwarmDownloadTest |
| D6-037 | An unreachable source is skipped and the others finish | Unit | SwarmDownloadTest |
| D6-038 | A source that does not answer does not delay the end | Unit | SwarmDownloadTest |
| D6-039 | Chunks a source gains during the download are taken from it | Unit | SwarmDownloadTest |
| D6-040 | Chunks nobody holds are returned as missing | Unit | SwarmDownloadTest |
| D6-041 | Without sources everything is missing | Unit | SwarmDownloadTest |
| D6-042 | A failure to store stops the download | Unit | SwarmDownloadTest |
| D6-043 | Interrupting the caller ends the download and keeps the interrupt | Unit | SwarmDownloadTest |
| D6-044 | Every chunk of a scanned file is served | Unit | HeldChunksTest |
| D6-045 | Only the chunks held are named | Unit | HeldChunksTest |
| D6-046 | A new scan replaces the files of the last one | Unit | HeldChunksTest |
| D6-047 | A file added after the scan is served | Unit | HeldChunksTest |
| D6-048 | A downloaded chunk is served before its file is complete | Unit | HeldChunksTest |
| D6-049 | A new scan keeps the downloaded chunks | Unit | HeldChunksTest |
| D6-050 | A file with another time is withdrawn and scanned again | Unit | HeldChunksTest |
| D6-051 | A changed file is scanned again only once | Unit | HeldChunksTest |
| D6-052 | Content that changed without a new time is not served | Unit | HeldChunksTest |
| D6-053 | A deleted file is not served | Unit | HeldChunksTest |
| D6-054 | A damaged downloaded chunk is withdrawn without a scan | Unit | HeldChunksTest |
| D6-055 | Released chunks are not served any more | Unit | HeldChunksTest |
| D6-056 | A chunk moved into its file stays served after the release | Unit | HeldChunksTest |
| D6-057 | The release waits for a read in progress | Unit | HeldChunksTest |
| D6-058 | A staged chunk is not asked for again | Unit | FileAssemblerTest |
| D6-059 | A damaged staged chunk is no longer listed when its source fails | Unit | FileAssemblerTest |
| D6-060 | Staged chunks lists only finished chunks | Unit | FileAssemblerTest |
| D6-061 | An announced device is online at its address | Unit | PeerDirectoryTest |
| D6-062 | A device that stops announcing goes offline | Unit | PeerDirectoryTest |
| D6-063 | A repeated announcement keeps the device online | Unit | PeerDirectoryTest |
| D6-064 | The latest address replaces the earlier one | Unit | PeerDirectoryTest |
| D6-065 | A withdrawn device is offline | Unit | PeerDirectoryTest |
| D6-066 | A device fetches a chunk another device holds | Integration | PeerTransferTest |
| D6-067 | A chunk the device does not hold is not available | Integration | PeerTransferTest |
| D6-068 | Asking for very many chunks works | Integration | PeerTransferTest |
| D6-069 | Stopping with old chunks keeps the folder that is served anew | Integration | PeerTransferTest |
| D6-070 | A folder that is no longer served gives nothing | Integration | PeerTransferTest |
| D6-071 | A call without a ticket is refused | Integration | PeerTransferTest |
| D6-072 | A ticket for another folder is refused | Integration | PeerTransferTest |
| D6-073 | An old ticket is refused as expired | Integration | PeerTransferTest |
| D6-074 | A serving device with a wrong clock still accepts fresh tickets | Integration | PeerTransferTest |
| D6-075 | A ticket is reused and renewed before it expires | Integration | PeerTransferTest |
| D6-076 | An oversized request is rejected | Integration | PeerTransferTest |
| D6-077 | A stopped device is no longer found | Integration | PeerTransferTest |
| D6-078 | A device stopped while it announces itself is not listed afterwards | Integration | PeerTransferTest |
| D6-079 | A device that cannot be reached fails the call | Integration | PeerTransferTest |
| D6-080 | Without the server no devices are found | Integration | PeerTransferTest |
| D6-081 | A port in use is reported and nothing is announced | Integration | PeerTransferTest |
| D6-082 | The port is 7444 when none is set | Unit | PeerPortSettingTest |
| D6-083 | The environment sets the port | Unit | PeerPortSettingTest |
| D6-084 | A value that is not a port is refused by name | Unit | PeerPortSettingTest |
| D6-085 | A member sees the other serving member at its connection address | Integration | PeerListCallsTest |
| D6-086 | A device that stopped serving is not listed | Integration | PeerListCallsTest |
| D6-087 | A serving device outside the share is not listed | Integration | PeerListCallsTest |
| D6-088 | A device outside the share sees no devices | Integration | PeerListCallsTest |
| D6-089 | An unknown share is named as the reason | Integration | PeerListCallsTest |
| D6-090 | The ticket key comes with how far the device's clock is off | Integration | PeerListCallsTest |
| D6-091 | A file comes from another device when the server cannot send it | Integration | SwarmSyncTest |
| D6-092 | A downloaded file can be fetched from this device at once | Integration | SwarmSyncTest |
| D6-093 | An unsent local file can be fetched after the scan | Integration | SwarmSyncTest |
| D6-094 | Two receivers exchange what each of them has after the sender left | Integration | SwarmSyncTest |
| D6-095 | A device that cannot be reached is reported and the server is used | Integration | SwarmSyncTest |
| D6-096 | A failing server is not reported as a skipped device | Integration | SwarmSyncTest |
| D6-097 | Content this device has in another file is not downloaded | Integration | SwarmSyncTest |
| D6-098 | Two new files with the same content are downloaded once | Integration | SwarmSyncTest |
| D6-099 | A download cut off by a lost connection continues where it stopped | Integration | SwarmSyncTest |
| D6-100 | Only the missing chunks count against the free space | Integration | SwarmSyncTest |
| D6-101 | An unfinished download survives a pause for space | Integration | SwarmSyncTest |
| D6-102 | The chunks of a file the server cannot complete are kept | Integration | SwarmSyncTest |
| D6-103 | The chunks of an unfinished download can be fetched from this device | Integration | SwarmSyncTest |
| D6-104 | The chunks of an unfinished download are removed when the file is no longer wanted | Integration | SwarmSyncTest |
| D6-105 | Progress is told only from the syncing thread | Integration | SwarmSyncTest |
| D6-106 | A running agent gives its files to another device | Integration | AgentServingTest |
| D6-107 | A paused folder is no longer given away | Integration | AgentServingTest |
| D6-108 | A resumed folder is given away again | Integration | AgentServingTest |
| D6-109 | A stopped agent is no longer listed | Integration | AgentServingTest |
| D6-110 | Asking for a changed file makes the agent look at the folder again | Integration | AgentServingTest |
| D6-111 | An agent whose port is taken says so and still syncs | Integration | AgentServingTest |
| D6-112 | Status shows a device that failed until a sync does without the failure | Integration | AgentServingTest |
| D6-113 | A folder leaves the list only after its worker stopped | Unit | FolderSupervisorTest |

### Leftover downloads (NFILESYNC-16)

14 automated cases `D6-114` to `D6-127`. Downloaded chunks are kept while the file is still wanted and removed when it is not. `mvn test`: 1561 runs, 0 failures, 0 skipped.

| Id | Case | Type | Class |
|---|---|---|---|
| D6-114 | The chunks of a replaced version are removed even when the disk is full | Integration | LeftoverDownloadsTest |
| D6-115 | The chunks that a new version still uses are kept | Integration | LeftoverDownloadsTest |
| D6-116 | Downloaded chunks are kept when the disk fills up during the download | Integration | LeftoverDownloadsTest |
| D6-117 | Downloaded chunks are kept when the disk fills up while the file is put together | Integration | LeftoverDownloadsTest |
| D6-118 | A waiting download is not repeated when another file changes | Integration | LeftoverDownloadsTest |
| D6-119 | A waiting download keeps only its chunks | Integration | LeftoverDownloadsTest |
| D6-120 | Files left by a crash are removed and the chunks are used | Integration | LeftoverDownloadsTest |
| D6-121 | An unfinished download is kept however old it is | Integration | LeftoverDownloadsTest |
| D6-122 | Nothing is left when the file here changed during the download | Integration | LeftoverDownloadsTest |
| D6-123 | Removed leftovers are reported once with their size | Integration | LeftoverDownloadsTest |
| D6-124 | A finished download reports no leftovers | Integration | LeftoverDownloadsTest |
| D6-125 | The log tells that leftover downloads were removed | Integration | AgentSyncTest |
| D6-126 | Tells that leftover downloads were removed | Integration | SyncCommandTest |
| D6-127 | Leaves only the chunks when the target cannot be replaced | Unit | FileAssemblerTest |

### Full disk told apart from other file errors (NFILESYNC-71)

3 automated cases `D6-128` to `D6-130`. The word "space" in a path no longer counts as a full disk. `mvn test`: 1564 runs, 0 failures, 0 skipped.

| Id | Case | Type | Class |
|---|---|---|---|
| D6-128 | A file error in a folder named workspace is not a full disk (client) | Unit | FileAssemblerTest |
| D6-129 | A file error whose reason is no space is a full disk | Unit | FileAssemblerTest |
| D6-130 | A file error in a folder named workspace is not a full disk (server) | Unit | ChunkStoreTest |

### Swarm scenarios and regression run (NFILESYNC-41)

6 automated cases `D6-131` to `D6-136`, and 4 System cases `D6-301` to `D6-304` (`system-test/run.sh`, not counted in the totals). `mvn test`: 1570 runs, 0 failures, 0 skipped. `system-test/run.sh`: 41 passed, 0 failed, three runs in a row.

Until now `check` in `system-test/run.sh` looked only at the last command of a case, so a case could pass although an earlier step had failed. It now fails at the first failing step. The earlier "37 passed" results in this document were made with the old check. The first strict run showed one hidden mistake, in the test: D2-308 changes three files but expected "sent 2 entries". The second run failed in D6-303 and D6-304 because the test started a killed device before it had stopped, which does nothing; the test now waits for the stop (`kill_and_start`, also used by D2-314).

| Id | Case | Type | Class |
|---|---|---|---|
| D6-131 | Two devices that each hold one file feed a third one | Integration | SwarmScenariosTest |
| D6-132 | A file comes only from a device that does not exclude it | Integration | SwarmScenariosTest |
| D6-133 | A file damaged on a device comes from the server | Integration | SwarmScenariosTest |
| D6-134 | A device that stops during the download is replaced by the server | Integration | SwarmScenariosTest |
| D6-135 | A folder with many files comes completely from another device | Integration | SwarmScenariosTest |
| D6-136 | A saved chunk cut short by a power loss is found and downloaded again | Integration | SwarmScenariosTest |
| D6-301 | A large join is fed by the server and the other device | System | run.sh |
| D6-302 | A device that uses another port is still a source | System | run.sh |
| D6-303 | A device killed during a download finishes with the next sync, nothing left over | System | run.sh |
| D6-304 | A listed device that cannot be reached does not stop the download | System | run.sh |

### D6 manual checklist

Run on real devices, with copies of real files. The PC runs `nodefilesync run` and holds the share; the laptop joins it. To see where data comes from, watch the network use of the PC and of the server (Task Manager on Windows, `docker stats` on the server).

| Id | Steps | Expected |
|---|---|---|
| D6-M1 | Join a share of several GB on the laptop while `run` is going on the PC | Both the PC and the server send data; the files on the laptop are complete |
| D6-M2 | Stop `run` on the PC in the middle of such a join | The join goes on from the server and completes |
| D6-M3 | Block port 7444 in the PC's firewall, then join or sync a large file on the laptop | The sync completes from the server; at most a few seconds are lost |
| D6-M4 | Set `NODEFILESYNC_PEER_PORT` to another free port on the PC, restart `run`, sync a large new file on the laptop | The PC sends data again, over the new port |
| D6-M5 | Start `run` on the PC while another program uses its port | `run` reports `AGENT-408` and keeps syncing |
| D6-M6 | Switch the laptop off in the middle of a large download, switch it on and sync again | The download goes on from the chunks already there; no leftover files stay after it finishes |
| D6-M7 | Fill the laptop's disk during a large download, free the space and sync again | The full disk is reported; the next sync finishes without downloading everything again |
| D6-M8 | Time the join of D6-M1 with the PC's `run` on, and again into an empty folder with it off | With the PC it is not slower. Write both times down: they decide whether the starting values in the design (section 4, swarm rule 7) stay |
