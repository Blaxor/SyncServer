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
