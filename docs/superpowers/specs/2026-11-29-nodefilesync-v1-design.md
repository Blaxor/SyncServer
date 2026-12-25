# NodeFileSync v1: design — last updated 2026-12-24

Status: **design approved; delivery plan in Jira; nothing built**. Builds on `docs/ARCHITECTURE.md` §4; where they differ, this document wins.
Jira: one epic per deliverable, `NFILESYNC-1` (D1) and `NFILESYNC-18` to `-25` (D2 to D9); see section 10.

Every rule here is approved by the user (2026-11-30). Review trail: `docs/reviews/2026-11-29-nodefilesync-v1/report.md`. The settings values are in section 11; they have no external source and can be tuned.
Usage guidance: `docs/BEST-PRACTICES.md`. Commands: `2026-11-29-nodefilesync-cli-manual.md`. Tests: `docs/TEST-PLAN.md`.

## 1. Goal and use cases

Keep a workspace with any kind of file copied and up to date across a PC, a laptop and an always-on home server, so a lost or dead machine costs nothing already synced.

1. Game saves continued on another device. One share per game; only one game session runs at a time.
2. AI agent sessions on several machines write files that the user reviews and edits on the PC: a shared `agent-work` folder with one subfolder per session.
3. Workspace copy.
4. Working away on a slow or metered link (café Wi-Fi, phone hotspot): the device downloads only the shares needed today. Real case (2026-12-04): a laptop offline for a month had downloaded 7 GB of a 10 GB Syncthing folder after 2 hours and still had not finished when the user had to leave, when the day's work needed only the NodeFileSync project (300 MB).

| Goal | Done when |
|---|---|
| G1 Automatic sync | a change reaches other devices without a command, at home or away; manual `sync` also works |
| G2 Swarm | two receivers fetch from the sender and from each other |
| G3 Safe rules | the conflict and deletion rules below hold |
| G4 Empty join | joining with any file present is refused |
| G5 Real files | the server copy opens normally and serves devices while the sender is off |
| G6 Agents | agents on several machines share a folder |
| G7 Pick what to sync | a device sees the server's shares with their sizes, joins only some, and after any time offline transfers only data of the shares it joined |

Non-goals: version history, trash or restore, conflict copies, graphical UI, NAT traversal, separate TLS, multiple users, mobile.

Accepted risks: a mistaken delete or overwrite reaches every device and cannot be undone. A file that every client excludes exists nowhere else.

## 2. Devices and network

- Two-way sync. All traffic over Tailscale; no port forwarding. No separate TLS; the server listens only on the Tailscale address.
- Only enrolled devices are accepted.
- The server runs in Docker (compose): one mounted folder for files (`files/<share>/`), one for state, running as a chosen user. It is a full device that also runs the coordinator, and edits made on it sync out.
- Clients: Java; `nodefilesync install` sets autostart (Task Scheduler on Windows, systemd user service on Linux).
- One folder is never managed by both Syncthing and NodeFileSync.

### Server joins new shares

- The server joins every new share automatically, so the server copy exists from the first sync (G5). "New share" means one created by an enrolled device; from D8 the device needs the create privilege.
- The server joins with an empty folder at `<root>/<name>` (a name with `/` makes nested folders, see "Server folder locations"). If that folder is not empty (for example files kept by `admin folder unshare`), the join is refused and no share is created; the admin removes or moves the folder, or the creator picks another name.
- The usual limits apply: name rules, Windows-name rules and free space (from D2), permissions (D7), create privilege and quota (D8). A refusal is told to the creating device and raised as an alert.
- A disk filling up during the first upload pauses the folder and keeps verified chunks; the creator's copy stays complete and the server copy is incomplete until space is freed.
- Joining automatically grants no other device access.

### Agent machines

- By default one NodeFileSync client container per machine holds the files and state on host paths. A second client is added for each distinct permission set; with only one client, isolation between agents rests on mounts alone.
- Agent containers mount only the share subfolders they need, never the state folder.
- A read-only share is mounted `:ro` and the agent runs as a different user from the client, with read permission only. A writable share (such as `agent-work`) is mounted writable and the agent uses the same user as the client, to avoid permission errors. User ids are not yet defined.
- `:ro` is enforced by the container runtime; making submounts read-only is best effort and needs Linux kernel 5.12 or later.
- The client's state is its identity: a machine whose state is lost is a new device that enrolls and is approved again, into empty folders. Machines recreated often keep the client's state and files on persistent host paths.

### Enrollment and device names

- Enrollment: a one-time expiring token created on the server is exchanged for a device id and a random secret. The server stores only a hash; the device stores the secret readable by its own user only. Every call to the coordinator is authenticated.
- The name is chosen at enrollment (`--name`, or configuration in containers) and is unique ignoring case. Identity is the server-generated id plus the secret, never the name.
- Name rules: ASCII letters, digits, `-`, `_`, `.`; starts with a letter or digit; `.` and `..` refused; 1 to 63 characters.
- A taken name makes `enroll` fail before the token is spent, with a message naming the options; nothing changes.
- `admin token create --replaces <device>` makes a token that takes over a name. Creation fails if the device does not exist; `admin token list` shows the target. At enrollment the old entry is retired as by `admin device remove`. Permissions and retention are not inherited unless the token states them. If the target is removed first, enrollment fails and the token stays unspent.
- History (`deleted_by`, `logs`) stores device ids, shown as the current or last known name.
- Renaming a device is not in v1: remove it and enroll again.

### Permissions and access

- Per-device folder permissions. A new device can access nothing until allowed. Devices can be trusted for all folders; only the server marks a device trusted.
- An untrusted device (such as an AI agent machine) sees folder names only and requests access; a trusted device or the server approves before it gets any content.
- Each approval is read-only (default) or read-write, chosen by the approver. Access is persistent until revoked. A device that creates a folder gets read-write access (it needs the create privilege). Permissions are per device, so all agents behind one client share them.
- Requests are stored on the server with reason, time, and the answer (mode and approver). They survive restarts and never expire. `access list` shows pending requests per device.
- The reason is untrusted text, at most 200 characters: shown as plain text with control characters stripped, beside the server-known device name and folder, and sent to the webhook as a data field.
- `access revoke` (trusted devices and server) stops new tickets at once; an issued ticket works until it expires. Copied files stay.
- `admin device untrust` removes approval rights and the access that came from trust; explicit approvals and grants stay.
- Removing a device or unsharing a folder closes its pending requests. If approve and revoke arrive together, revoke wins. A server rebuild drops pending requests.
- `admin device remove` and `admin folder unshare` run only on the server.

### Read-only devices

- A read-only device receives files; none of its changes or deletes are sent. The server rejects its pushes: this is the security boundary.
- Edited or deleted files are restored to match the others. New local files are left alone and never sent.
- Read-only data is read-only on disk, as an accident guard only: the client removes write permission from the share's **files**. Folders stay writable, so new local files can be created.
  - Linux: write bits removed (root ignores them; use the `:ro` mount). Windows: read-only attribute on files; folders are not protected.
  - The client clears the bit just before its own replace and sets it again after; if it stops in between, the next scan re-applies it.
  - These bits are local, never synced and not seen as edits.
  - On upgrade to read-write, or after revoke, the client removes them (repeatable).

### Tokens, privileges and unattended setup

- `admin token create --allow <folder>[:write] --can-create --quota <size> --retention <days>`, run on the server, grants access at enrollment (read-only unless `:write`).
- A client container reads server, token, device name and folders from configuration, and enrolls and joins on first start only.
- Creating a share is a privilege in the token's scope; without it creation is refused.
- The token only seeds privileges; afterwards the server's device record holds them. Later changes apply to future operations only:
  - server only: retention, quota, create privilege, device removal, folder unshare;
  - trusted device or server: folder access and read-write (`access grant` / `revoke`).
- A downgrade to read-only stops unsent edits from being sent; they are restored over. Turning create off or lowering a quota does not change access to folders already created.

### Quota

- Optional per device, none unless set. `admin token create` warns (without blocking) when the create privilege is given without a quota.
- It counts the current file sizes of the server copies of the folders the device **created**, whoever writes into them. Writes into other devices' folders are not counted. Temporary chunks and deletion notes are not counted.
- A push is refused only if it increases the owner's total and ends over the quota; deletes and shrinking edits always pass. The previous version stays intact. `status` shows the refusal to the pusher and the owner, and names the device that wrote the most.
- A folder whose creator was removed, is the server itself, or was lost in a rebuild has no quota until one is set again.
- Accepted: concurrent pushes into different folders of one owner may overshoot slightly; the next growing push is refused.

### Last seen and retention

- Last seen is the server's own clock at the last authenticated contact. The server's own device is exempt.
- Each device has a retention in whole days, minimum 1, default 30, set only on the server; "unlimited" is a very large number such as 999999. Trusted devices follow the same rule.
- A device is removed when `now - last seen >= retention x 86,400 s`; checked at server start and hourly.
- Server downtime does not count: the server writes a heartbeat every 5 minutes; on start, each last seen becomes `min(last seen + downtime, start time)`.
- A warning appears 7 days before removal in `admin device list`, server `status` and the webhook. A trusted device left on the default retention is flagged, with advice to raise it.
- Removal never deletes files. The server keeps a small record (id, name, date, reason, secret hash) until the device enrolls again, and frees the name.
- A returning device with a valid secret is told why it was removed; an unknown secret gets a generic authentication error. Either way it stops every folder, deletes nothing, and must enroll again and join into empty folders (copy out unsent work first).
- Accepted: a server clock jump forward longer than a retention removes devices at once; no files are lost.

### Peer transfer and security

- The coordinator issues signed tickets, valid 15 minutes, naming requester, serving device and folder; the serving device verifies them with the server's public key. Device secrets are never sent to peers. A peer serves only chunks of that folder.
- `admin device remove` rejects the device at once; peers stop honouring it when its tickets expire. Files already on it cannot be erased; also remove it from Tailscale.
- Paths from the network are validated, chunks are verified by hash, message sizes are limited.
- The local CLI control channel accepts only the user running the agent.
- No encryption at rest: use disk encryption on devices and server. Whoever controls the server controls every share.

### Free space, versions, alerts

- Free space is checked before a join or download (including the scratch copy needed to assemble a file), which is refused with the space needed. A disk filling up later pauses that folder, keeps verified chunks, shows it in `status` and resumes when space is free.
- Each connection states its protocol version. Compatible versions keep syncing and `status` suggests updating; incompatible ones are refused with a clear message and change nothing.
- Alerts (access requests, stopped folders, upcoming device removal, join refusals, wrong clocks, lagging devices) show in `status`, and the server can optionally post each to a webhook. The webhook is a nice to have, built last (after D9); until then alerts show in `status` only, and other mentions of the webhook apply from then.

### Windows names

Applies to every path component, files and folders, in every share, including Linux-only ones.

- Refused: case-only clashes; `< > : " | ? *`, backslash, NUL and characters 1-31; reserved names `CON PRN AUX NUL COM1-9 LPT1-9` and `COM¹ COM² COM³ LPT¹ LPT² LPT³`, with or without extension, any case; names ending in a space or period; `.` and `..`. Leading periods (`.git`) are fine.
- The sending device checks and the server checks again (the authority), with one shared rule in `nodefilesync-core`. Excluded files are not checked.
- Only the offending entry is not synced (a refused folder includes its content). `status` shows the reason and a rename hint; everything else syncs.
- **Nothing is deleted because of a refused name.** If a synced path is renamed to a refused name, no delete is sent: other devices keep the old file until the name is fixed, then the rename syncs normally.
- Case clash, compared per component with Unicode simple case folding: the name already synced wins. If both are new in one scan, the first in byte order of the full path wins.
- Names are stored in Unicode NFC (composed) form; two siblings whose names differ only in case or Unicode form are a clash and are handled by the rule above. A folder excluded by the exclude list is listed but its contents are not read. A name longer than 255 bytes in UTF-8 is refused like any other name that breaks the Windows rules; case clashes compare names letter by letter (the sharp s stays one letter).
- Refused entries are checked again on every scan. A received entry that breaks the rule is skipped, neither written nor deleted, and listed in `status`.

### Server folder locations

- The server has a default root for all shares; a share's location can be chosen and changed, only by commands run on the server. Without a choice, a new share lands in `<root>/<name>`.
- **Name:** one or more parts joined by `/`, any depth (for example `project/in-sky`, `saves/rimworld`, `project/clients/acme`); `\` is accepted and stored as `/`. Each part is checked before the folder is created: not empty, not `.` or `..`; Windows name rules; no leading dot; at most 63 characters. No leading or trailing `/`. The whole name is normalised to NFC and is unique ignoring case. A non-empty `<root>/<name>` refuses the share.
- **No nesting:** a share's name may not start with another share's name plus `/`, nor be the start of one (compared ignoring case). With `saves/rimworld` shared, `saves/rimworld/save1` and `saves` are refused. The upper parts (`project`, `saves`) are only groups: plain folders on the server, never shares, holding nothing but other shares' folders. A large set (game saves) is split by giving each part its own name side by side (`saves/rimworld`, `saves/minecraft`); there is no partial join of one share.
- **Browsing:** `folder list --available` shows the shares the device may see, grouped by their upper parts, with size; a device joins only the shares it picks. A missing share is created either from a client (`folder add`, the server joins it) or on the server; both appear in the list for other devices with access.
- **Path:** accepted only if it is under the files mount (`files/<share>/`) or is itself a mountpoint, exists and is writable by the server user. A path in the container's writable layer is refused with an error naming the mount. It must not lie inside, or contain, another share, the state folder or another mount root of the server. A dedicated disk's mount root is allowed (`lost+found` is ignored by the emptiness check).
- **Own-path rule:** the new path may not be inside the old path, and the old path may not be inside the new path.
- **Move:** destination empty, not overlapping, with free space at least the source size, all checked before copying. The move is journaled: pushes get a retry-later answer and local edits are held; the copy keeps mtime, symlinks and mode and is hash-verified; changed files are re-copied; then the destination marker is written, the state switched, and the old marker and then the old copy removed. A crash before the switch rolls back; after it, removal resumes.
- A later write failure shows as a `status` alert. Peers are not told the path.

### Server rebuild

A lost server is rebuilt from one trusted device's records; no server backup is required. Only folders come back.

1. `admin recover` on the new server is refused unless both the state and files volumes are empty. It prints a one-time recovery code (15 minutes, void after 5 wrong attempts) and the server's Tailscale node name.
2. On the chosen device: `recover accept <server:port> --code <code>`. It shows the node name to compare, and per folder: name, last synced version and date, file count, size and excludes. The user confirms; the device enrolls anew and is trusted and read-write for this recovery only (run the normal trust command afterwards). A read-only device needs an explicit flag and is warned its local files are not sent by default.
3. Folder ids and manifest versions are restored from the device (the only case where other state is accepted). The device uploads its last synced manifest and files; later local changes go out as normal edits and deletes. A pending delete is sent only if the file is in the recovered manifest at the same version, otherwise it is dropped and reported. Deletion notes are not recovered.
4. Exactly one device is accepted. If it was stale, empty both server volumes and run again.
5. Before confirming, the device warns about folders with excludes or partial downloads (the server copy will be incomplete) and that other devices' unsynced edits are lost.
6. An interrupted recovery is not resumed: empty the volumes and rerun.

Other devices enroll again, are granted access again and join into empty folders (copy out unsent work first). Device list, permissions, quotas and retention are not restored.

## 3. Storage

- Each device holds only real files, a chunk index (hash → file, offset, length) and temporary space for incoming data. No chunk store.
- Files are split by content-defined chunking; chunks are named by SHA-256. Chunk size limits and a chunker version are fixed in D1 (measured on real game saves) and recorded in each manifest; a different chunker version is refused, and changing it re-transfers everything.
- A file is replaced only when complete and verified. Hashes are checked on send and receive.
- The server keeps an index too; it is a cache rebuilt by rescan, and files plus manifest win.
- Before serving a chunk, size and modified time are checked and the bytes re-hashed. On mismatch the file is rescanned (one rescan at a time per file), the answer is "not available", and the chunk is withdrawn from the held-chunk report.
- **Temporary space** is outside synced folders and on the same filesystem as the folder, so the replace is a rename. On the server it is a reserved directory on the files mount that no share may use. Where a same-filesystem location is impossible (for example a folder on another Windows drive), a hidden temporary name inside the folder is used; it is never scanned or synced. Assembling a file can need a full-size scratch copy.
- Verified chunks survive restarts, a full disk and a wait for an open file. Each sync removes the chunks that the server's current version of a file no longer uses, before it checks the free space, and tells how much it removed (`sync` and the activity log). Abandoned chunks have no age or size limit (decided 2026-12-24, replacing the planned limit that would pause the folder).
- Subfolders are manifest entries, so empty folders sync and folder deletes and renames propagate.
- State, outside synced folders:
  - Server: `folders/<id>/manifest.pb`, `index.pb`, `devices.pb` (applied version per device, heartbeat, removal records)
  - Client: `targets.pb`, `folders/<id>/last_synced.pb` (per synced file: path, size, mtime, hash), `pending.pb`, `index.pb`, under `%LOCALAPPDATA%\NodeFileSync\` or `~/.local/share/nodefilesync/`
- Each shared folder root holds a marker file whose content is the folder id. It is never synced.

## 4. Transfer

- gRPC. The coordinator numbers manifest versions; a push with a stale base is rejected, then pulled and merged.
- Swarm is in v1. Receivers request missing chunks in random order from the sender and each other; the server is the fallback. There is no rarest-first.
  1. Devices serve each other **directly** over the tailnet with a signed ticket; peer traffic is not relayed through the coordinator.
  2. Every online device holding a verified chunk and having access is a source, the server included.
  3. Each chunk is requested from one source; a source gets its next request as it finishes one, so faster sources serve more. A failed, slow or "not found" request moves to another source.
  4. A source with nothing else to do repeats a request that has been running elsewhere for 2 seconds or more; a chunk is requested at most twice at a time, and the slower request is cancelled when one arrives.
  5. A chunk failing its hash is discarded and re-requested. A source failing repeatedly is skipped for that sync and shown in `status`.
  6. A device still downloading serves the verified chunks it has. It does not report them to the server: the downloading device asks each source which of the missing chunks it holds, at the start and every 5 seconds. Temporary chunks are released only after serves in flight finish. Before a chunk of a finished file is served, the file's size and modification time are checked and the chunk is hashed again; on a mismatch the answer is "not available", the file is no longer offered and the folder is scanned.
  7. Values (starting values chosen in D6, not measured yet): 4 requests at a time per source; a source is skipped for the rest of the sync after 3 failures in a row, or at once when it cannot be asked at the start; 5 seconds for a question, 30 seconds for a chunk; files are downloaded in groups of about 256 MiB. When no source delivers a chunk, it is requested from the server once more and the sync reports that error.
  8. Devices reach each other over one fixed port, 7444 by default and changeable in the settings (decided 2026-12-24). When a device cannot be reached there, for example behind a firewall, its chunks come from the server.
  9. A running agent tells the server its port every minute; the server takes the address from the connection and lists the device to the other members for 3 minutes. A server that sees another address than the devices use among themselves (for example behind NAT) lists addresses that do not answer; those devices are skipped and the server is used. A port already taken is reported (`AGENT-408`), and the agent goes on without serving.
  10. Only the agent serves. A manual `sync` without an agent downloads from other devices but gives nothing. A paused folder is not served.
- Compression is always on, no setting: every chunk and file list is zstd-compressed in transit (`zstd-jni`). Hashes, index and files on disk stay uncompressed.
- Triggers: file watcher, scheduled metadata version check (every minute), hourly rescan (both configurable), manual CLI.
- **The server is also a device (decided 2026-12-13, replacing the earlier position that the server does not notice edits made directly in its share files):** as in Syncthing, edits made directly in a share's folder on the server spread like any device's. `admin start` runs one watcher per share with the agent's rules: a change is looked at after the 5 s send delay without further changes, a file that is locked or keeps changing is "not ready" and retried with growing waits, the watch is repaired at every check interval, the whole folder is looked at again every rescan interval (hourly) and on start, so edits made while the server was down are found. A look compares the folder with the share index, which is what the server last wrote there, and sends the difference as a push by the device id `server` through the coordinator, so version, conflict, refusal and deletion-note rules are the ones devices follow. Because the comparison is against what the server wrote itself and runs while no device push is being written, a file written for a device push is never taken for a server edit. A file changed both here and by a device (not yet written) goes to the newer one, as on devices. A file that is gone is held back 60 s and sent as a deletion by `server` only if the same deletions are still gone after the hold; a file a device edited meanwhile is kept. Nothing is deleted while the folder or its marker (holding the share's id) is missing, and an entry that cannot be read, or lies under one that cannot, is neither sent nor deleted. `server` is no member of a share, so it never holds a deletion note back. `admin folder pause <name>` and `resume <name>` stop and restart the watch per share (kept across restarts; resume starts with a look), and `admin status` shows each share's watcher state, the last look, files not ready and the last problem. Not covered: a file renamed on the server to a name the share refuses is reported, but its old name is still deleted after the hold.
- Agent decisions (`run`): the version check is a manifest request that returns only the folder id and version, compared with the version last sent; a difference starts a sync. A change starts a sync after the send delay without further changes; files that were locked or kept changing make the sync retry after the send delay, then after twice as long each time up to 5 minutes (the rescan interval when that is shorter), and a file not ready for 5 minutes is reported as changing. An unreachable server is retried the same way and reported once. `status` shows `changing` while a change waits out the send delay. The manifest answer carries an id-to-name map of the devices that deleted entries in it; the client shows names in logs and falls back to the id when a name is missing. Files the agent itself writes (received, removed) are not taken for changes. The 60 s deletion hold runs inside the folder worker and ends at once when the agent stops, the folder is paused or removed; changes made during the hold are sent after it. The agent holds the state lock, so `run` is refused while another command or agent holds it. `NODEFILESYNC_VERSION_CHECK_SECONDS` and `NODEFILESYNC_RESCAN_SECONDS` change the two intervals. The server runs the same watcher and schedule for its own shares (the paragraph above).
- Client control channel and autostart (D5): the agent serves the same Unix-socket channel as the server in the state folder, also on Windows, where Java uses the same Unix-domain sockets and the state folder `%LOCALAPPDATA%\NodeFileSync\` is private to the user by its default permissions; this settles the former open point on the Windows pipe restriction (a named pipe is not needed). A command line is sent as typed, with the typed-in folder first (`--cwd=`), so relative paths mean the same inside the agent; output and exit code come back. Commands run inside the agent print through a thread-routed `System.out`, so the agent's own output is not mixed in. `folder remove` is not asked inside the agent and needs `--yes`. `stop` closes the agent and waits until the socket stops answering; closing the channel gives a reply in progress up to 2 s to be sent. `install` registers a logon task (Windows) or a systemd user unit with `Restart=on-failure` (Linux) and starts the agent now; a user unit starts at boot without a login only after `loginctl enable-linger`, which `install` prints as a hint and does not run.
- Logs (D5): the agent and `sync` write one line per event (`<time> info|error <text>`) to `agent.log` in the state folder, replaced at 1 MiB, 5 files kept (about 5 MiB at most); `logs` and `status` read it. A deletion line names the entry and the device id that deleted it, or `by this device`; the client does not know other devices' names yet, so the id is shown.

## 5. Sync rules

- **Send delay:** a changed file is sent after 5 seconds without further writes, configurable per folder.
- **Excludes:** one list per folder per client, `.gitignore` style, applying to send and receive. An excluded file is never touched by sync. Excludes can be given when adding or joining (`--exclude`, `--exclude-file`), so they apply before the first transfer.
  - The last matching pattern wins; `!` re-includes; a file cannot be re-included if a parent folder is excluded (use `dir/*` then `!dir/keep`). A trailing `/` matches folders only. Symlinks are matched as links.
  - `\` typed in a pattern is stored as `/`; a gitignore escape such as `\#`, `\!`, `\[` or `\]` is kept. Patterns and paths are compared in NFC form, so a pattern typed in either Unicode form matches either form of a name.
  - Stored per device, never synced. Case-insensitive on Windows, case-sensitive on Linux; `check <path>` prints the case mode and the winning rule.
  - The server has no excludes in v1.
  - Excluding a synced file changes nothing on other devices. On un-exclude, a missing file is downloaded; a differing local copy is settled by newest wins, with no conflict copy.
- **Join:** only the device that creates a share may start with files. Every later join needs an empty folder, hidden files included. An interrupted first download resumes. Files copied in afterwards are normal changes.
- **Conflicts:** newest wins, whole file. Change detection by hash, ordering by time. No conflict copy. (Deletes: section 6.)
- **Time and clocks:**
  - All timestamps are UTC.
  - Every authenticated call carries the device's time; the server measures the offset against its own clock. Ordering of changes uses the corrected time (device time minus offset), at any offset. Times recorded at a scan are stored already corrected.
  - Any offset shows in `status`. Beyond **5 minutes** (configurable on the server) the device is flagged in `status`, `sync` output, `admin device list` and the webhook. This is a warning only: its edits and deletes sync normally.
- `.git` syncs like any file. A repository can break if two devices change it or it syncs mid-operation.
- Symlinks sync as links, the executable bit is kept. Windows keeps the bit in the manifest and lists links it cannot create in `status`. Links pointing outside the share are skipped.
- **Open files:** sent once they stop changing.
  - Stopped means: after the send delay, size and modified time are the same before and after hashing and no change event arrived meanwhile; otherwise wait again. This reduces, but cannot rule out, a half-written read.
  - A locked file is "not ready", never deleted; it is retried and listed in `status`. A file unstable for 5 minutes is listed as "changing".
  - A delayed write is an ordinary write: if a file cannot be replaced, the verified new version waits in temporary space, and before every retry the local file and manifest version are checked again. If either changed, the waiting version is dropped and the normal conflict rule applies.
  - Retries start after the send delay, double each time, up to the hourly rescan.
- **One writer:** one process owns a device's state (on the server, the one started by `admin start`). It holds an exclusive lock on the state folder and serves a local control channel there (Unix socket mode 0600; Windows named pipe restricted to the user). With no agent running, a command takes the same lock, works directly and releases it. If the lock is held and the channel does not answer, the command changes nothing and fails. A command or `run` waits up to 30 seconds for a busy lock. Details in the table below.

| Commands | Agent running | No agent |
|---|---|---|
| Changes and `sync`: `folder add/join/remove/exclude/delay/pause/resume`, `access request/approve/deny/grant/revoke`, `admin token/device/folder/webhook` changes, `admin recover` | via channel | direct, under the lock |
| Reading: `status`, lists | via channel | direct, under the lock |
| `enroll`, `admin start`, `run` | refused | `run` / `admin start` become the agent; `enroll` runs direct |
| `stop` | via channel | prints "not running" |
| `install`, `uninstall`, `check`, `logs`, `--help`, `version` | direct | direct |

- **Hash reuse (decided 2026-12-20):** a scan reuses the stored hash of a file when its size and modification time, to the full precision the file system gives, are unchanged, and then does not read the file; Syncthing does the same. A change that keeps both size and time is therefore not seen; it is caught as soon as either differs. The memory is kept while the agent or the server runs and holds only the files the latest scan of a folder saw (deleted, renamed and excluded files are forgotten); a file rewritten in the same coarse time tick with the same size (FAT 2 s, older file systems 1 s) is not seen either; the first scan after a start reads every file.
- **Names that differ only by Unicode form (decided 2026-12-20):** they are one file; the newest wins and nothing is reported as a clash or not taken.
- **Server index cache (decided 2026-12-20):** kept. The server's timer rescan of its own shares refreshes it; the writer does not scan the share folder on every write.

## 6. Deletion

Every valid delete spreads, with no approval step.

### Delay
Deletions are held until 60 seconds pass with no further deletion; each new one restarts the timer. Then root and marker are checked; if either is gone, the held deletions are discarded. Edits and new files are not delayed. This applies to all deletions.

Accepted risk: an interrupted `rm -rf`, or one run while the agent is off, that leaves root and marker spreads as real deletes.

### Delete against edit
- **A delete removes only the version that was deleted.** A file that differs from it, such as an offline edit made before the delete, is kept and synced as an edit. A resurrected file is preferred over lost work.
- Times play no part: a deletion note records the deleted file's hash, not when it was deleted. (Delete time windows were dropped on 2026-11-30.)

### Deletion notes
- Manifest entries with `deleted`, `deleted_by`, `deleted_in_version` and the last `check_sum`.
- A note is removed once every member of the folder has applied that version. Members are devices that joined and have write access. Excludes do not block removal.
- Device removal (by command or retention) releases its notes.
- A device presenting a version older than the one recorded for it has lost state: it must rejoin into an empty folder before any push. The same applies to a device upgraded from read-only that fails this check.
- A device that lags behind is alerted; `status --deleted` shows which devices notes are waiting for.
- Members count read-only devices too; the retention period bounds how long the server waits for a lagging device.
- A device tells the server, with each manifest request, the version its own state holds. A report older than the one it made before means lost state (refused); a device whose folder is empty and has no state rejoins and starts afresh. The server records both what a device reported and what it applied; a push counts as applied for the pusher.
- Pruning a note does not change the folder version. A member that is behind and silent for 5 minutes (the heartbeat) while a note waits for it is alerted once; it is cleared when it catches up or is removed.
- A device sends a delete as an entry with `deleted` set; the server turns it into a note only if its current entry is the version the device deleted (kind and checksum; link target). Otherwise the delete is dropped and the edit stays. The server also removes that version from the share's files, a folder only when empty.
- A missing path next to a refused name in the same folder (or whose missing parent was) is not sent as deleted, since it may have been renamed to the refused name; its delete waits until the name is fixed.
- **A delete that cannot be applied stays pending (decided 2026-12-13):** when the file matches a note but cannot be removed (locked, I/O error, folder not writable, marker missing), the device keeps the file, lists it as not ready (`status` shows it and the agent retries on its next cycle) and reports the version it held before this sync, so the server keeps the note. The device reports the newer version only on a sync where every matching delete was applied; until then the file cannot come back as new on other devices. A file edited meanwhile no longer matches the note and wins as an edit.
- **Type changes (decided 2026-12-13):** a path that becomes another kind (file, folder or link) is sent as a delete of the last synced entry followed by the new entry, in one push, when the server still holds that last synced version; the server applies every delete of a push before it checks and adds the new entries. If the server entry changed too, the usual rules apply: the path is reported as not taken and nothing is lost. A device whose copy still equals the last synced version takes the new kind: a file or link is removed and replaced, a folder only once the files deleted from it are gone (otherwise it is listed as not ready and tried again next sync). The push waits out the deletion hold when it carries deletions of the folder's files. The server writes the new entries first, then removes what the notes name, and removes a different kind standing on a path just before writing there; a folder that is not empty is retried after the notes were applied.
- **Case-only renames (decided 2026-12-13):** the new name wins on every device. A device that finds a synced path missing and its case variant present sends the delete of the old name and the new name in one push; the server accepts a name that differs only in case from a live entry when that entry is deleted in the same push, and still refuses it otherwise. A device that receives the new name while its old name is unchanged removes the old name first and writes the new one after, so a case-insensitive disk never holds both as one file; the old name is kept, and the new one reported as not taken, when it was edited here. The steps do not depend on whether the disk is case-sensitive; there is no per-disk setting. A server whose share disk is case-insensitive is not supported for renames that differ only in case.
- **Folder renames (decided 2026-12-13):** no rename message. A renamed folder is a set of new paths with unchanged chunks; the server already offers any chunk its share files hold, so nothing is uploaded for unchanged files. The server removes the old paths only after the new files are written, so the old files are still there to copy from when the delete and the new names arrive in one push.
- A file on a device that matches a note is removed there (safeguards below) and not sent back; a differing file is sent as an edit. A path already gone counts as done.
- **How the hold and replay work in a sync:** a sync that finds deletions to send first sends edits and new files, then waits out the hold (the manual `sync` waits and prints it), scans again and sends the deletions only if no new deletion appeared meanwhile; a new one restarts the wait. After the wait the root and marker are checked again, and the deletions that are gone or sit in an unknown subtree are dropped. Applying incoming deletions needs no journal of its own: the notes stay on the server until the device reports the version it applied, a sync that stops half way reports the older version, and the next sync repeats the rules (hash check, marker, unknown subtree) on whatever is left.
- A folder that still holds files to keep after its children were removed is sent as live. A folder holding only excluded content stays, is not pushed as new, and each sync lists it as "kept, excluded content".
- `status --deleted` asks the server for each share's waiting notes: per device, how many it has not applied.
- A rebuild carries no notes, so deletes not yet applied by the source device may return.
- Accepted: a device with a very long retention that stays offline keeps notes waiting.

### Safeguards
1. **Send** a delete only for a path with a verified `index.pb` entry on this device that a scan, or the watcher, now finds absent. A file known only from the manifest is never sent as deleted.
2. **Apply** a delete only if the local file's hash equals the note's hash; otherwise keep it and sync it as an edit.
3. Missing root, or a marker missing or holding another folder id: stop the folder, delete nothing. Checked after the 60-second hold, before applying an incoming delete, and during journal replay.
4. A subtree with a scan error is "unknown" and listed in `status`: no deletes are sent from it or applied into it, and held deletes inside it are discarded. It clears after one clean scan.
5. Excluded is not deleted; a missing file that is re-included is downloaded.
6. Lost local state: rejoin with an empty folder. The server refuses a wrong folder id or older state (except a rebuild).
7. Folders are removed only when empty; new, newer or excluded files keep their folder. A folder holding only excluded content is not pushed as new and shows as "kept, excluded content". No force-delete in v1.
8. Renames create before deleting. Deletes are journaled and repeatable; replay re-runs rules 2 and 3. Links are removed, never followed.
9. A refused file name never causes a delete (section 2).

## 7. Leaving and ending a share

| Command | Scope | Files |
|---|---|---|
| `folder remove <name>` | this device | deleted here, excluded files included |
| `folder remove <name> --keep-files` | this device | kept |
| `admin folder unshare <name>` | all devices | kept everywhere |

**`folder remove`, normal** (folder present, marker matches):
1. Check marker and safe path (never a drive root, home, or a folder holding another share); require all local changes sent and the server holding every synced file.
2. Confirm (`--yes` for scripts), showing file count and size, and separately the number of excluded files, which exist nowhere else.
3. Mark `removing`, stop the watcher, run a final scan, tell the server the device left (no deletion notes).
4. Delete file by file: a synced file only if unchanged since the last sync and re-checked just before deleting; excluded files are deleted; links are removed, folders only when empty.
5. If any file is kept, the share stays in a `partial` state: `status` lists the files, and running the command again finishes. Otherwise state is dropped. An interrupted removal is finished by rerunning.

**Leave only** (folder missing, or marker missing or different): nothing is deleted; the device stops the folder, tells the server and drops state, saying which case applied. A manually deleted folder shows "folder missing" and the device stays a member (it may be an unplugged drive) until this is run.

- Server unreachable: refused unless `--force`, which skips the "all sent" and "server holds every file" checks (showing the unsent count). The leave is recorded and sent on next contact; until then retention is the fallback.
- On the server, refused while other devices use the share.
- The server drops the device from the folder's members.

Decisions taken while building this:
- **What "unsent" means:** a file that is new, or differs from the version recorded at the last sync. Synced files the server does not hold in that version (another device changed them) also refuse the removal. `--keep-files` skips both checks, as no file is deleted.
- **Kept files with `--force`:** unsent files are never deleted; they are kept and listed, so a forced removal usually ends `partial`.
- **Leave on the next contact:** a leave that could not be sent is stored on the device and sent with the next `sync` or `folder remove`; the server treats a leave from a non-member as done.
- **Ended share found during `folder remove`:** the files are kept whatever was asked, since the share no longer exists to hold them.
- **A retired id** is answered with a precondition failure carrying a fixed text; the client reads it as "share ended" and drops marker, index and state, keeping files. Joining a retired id is refused the same way.
- **Refusal while other devices use the share:** the server has no per-device folder use before the device list (D7); `folder remove` on any device is allowed, so only the server host removing its own share needs the admin command. Not built yet.
- **Stopping the watcher:** `folder remove` records the removal state and disables the folder in the registry; the running agent sees either within a second, ends a deletion hold in progress and stops watching, and `folder remove` then waits for the folder lock before its final scan, so the agent and the removal never work on the folder together.

**`admin folder unshare`:** confirm; the server retires the folder id, never reused and never read as empty; each device, offline ones on reconnect, removes marker, index and state, keeping files. Sharing again creates a new share from one copy.

## 8. Command line

Server-only management commands are under `admin`; shared folders are called `folder` in every command. Full manual: `2026-11-29-nodefilesync-cli-manual.md`. `sync` shows progress in percent and bytes.

### Errors
Everything that makes a command or a sync fail, or stops a share, has its own code: `cannot reach the server [SYNC-201]`. Progress messages and plain warnings have none. The server sends the code with a failed call (gRPC trailer `error-code`) and devices decide by the code, never by the text. A code never changes its meaning and is never used again after removal. The codes, their meaning and what to do are in `docs/TROUBLESHOOTING.md`.

## 9. Build

- Java 25, Maven, JUnit 5, grpc-java, picocli. groupId `ro.deiutzentertainment.nodefilesync`; the user renames the GitHub repository.
- Modules: `nodefilesync-proto`, `nodefilesync-core`, `nodefilesync-server-core` (planned), `nodefilesync-client-cli`; root `nodefilesync-parent`.
  Naming: `nodefilesync-<side>-<kind>` (`<side>` = `client`/`server`, omitted for shared modules like `nodefilesync-core`/`nodefilesync-proto`; `<kind>` = `core`/`cli`/`gui`/...; `nodefilesync-parent` is the root aggregator, outside this scheme). A child module's directory name matches its `artifactId`. No module is reserved speculatively (e.g. no `nodefilesync-server-cli` until a server CLI is actually planned). See the module naming review (`docs/reviews/2026-11-30-module-naming/report.md`) for the full rationale; this paragraph is the convention's durable record if that review folder is later pruned.
- `com.github.Blaxor:Cloud` and the broken legacy code are removed.
- No JDK in the agent environment: tests run in `maven:3.9.9-eclipse-temurin-25` (pull awaits approval).
- V2/V3 (after the core sync logic and CLI are done): add a GUI, likely a web page, on top of the same core/coordinator logic. Module naming must account for this from V1 onward — see the module naming convention review.

## 10. Delivery plan

Safest order, in small deliverables the user can react to. The first usable goal is game saves between PC and laptop. The user is the only tester and will test little between versions, so every deliverable carries automated tests plus a manual checklist (each step with its command and expected result). A failed manual check blocks acceptance.

| # | Deliverable | You can check | Jira |
|---|---|---|---|
| D1 | Clean build under the new names, local folder scan without network, state lock | build and tests pass; add a folder, see its files and excludes | epic -1: -2 to -7, -26, -27 |
| D2 | PC to server: server container, enrollment, compression, adds and edits, control channel for `admin` commands | files appear on the server | epic -18: -8 to -13, -28 to -30 |
| D3 | Laptop joins empty; two-way adds and edits, newest wins, clock warning; **deletes not sent** | first game-save trial, on copies, with manual sync | epic -19: -31, -14, -32 |
| D4 | Deletions: notes, safeguards, delay, folder remove, unshare | the deletion scenarios on a test folder | epic -20: -33 to -36 |
| D5 | Automatic: watcher, schedule, autostart, control channel for the client agent, status | **acceptance for real saves:** play on PC, continue on laptop | epic -21: -15, -37, -38, -17 |
| D6 | Swarm transfer, partial download cleanup | large join fed by server and PC | epic -22: -40, -39, -16, -41 |
| D7 | Agent access: requests, permissions, read-only | an agent reads only what you approve | epic -23: -42 to -44 |
| D8 | Agent automation: token privileges, quotas, retention, client container | a container sets itself up | epic -24: -45 to -49 |
| D9 | Server rebuild from a trusted device | rebuild on an empty server | epic -25: -50, -51 |
| Last | Nice to have: webhook alerts (message format still open) | an alert reaches your receiver | -48 |

- In D3 deletes are not sent, so copies can drift until D4.
- Use copies of real saves until D5 is accepted: there is no history to recover from.
- Until D7 only the user's own devices are enrolled.
- The protocol and chunk index are designed in D2 so any device can serve chunks in D6.
- Git: `feature/generalized-sync`, commits per task, push when asked, no pull request.

Testing: multi-container Docker environment allowed by the user; see `docs/TEST-PLAN.md`. Every deliverable adds at least 50 new automated test cases to a cumulative regression suite; a failing old case is first checked for whether it is still required, then rewritten or the code fixed.

## 11. Settings and open points

| Setting | Value |
|---|---|
| Send delay / version check / rescan | 5 s / 1 min / 1 h |
| Deletion delay | 60 s |
| Clock offset that raises a warning | 5 min |
| File listed as "changing" | 5 min |
| Ticket lifetime | 15 min |
| Port between devices | 7444 (`NODEFILESYNC_PEER_PORT`) |
| Access request expiry / reason length | never / 200 characters |
| Recovery code | 15 min, 5 attempts |
| Device name length / folder name part length | 63 characters (folder names have no depth limit) |
| Retention default / removal warning / heartbeat | 30 days / 7 days / 5 min |
| Wait for a busy lock | 30 s |

Open, to be settled while building:
- D1: chunk size limits (measured).
- D2: Unix socket path length, socket and lock on Docker Desktop mounts.
- D6: measure the swarm values of section 4, rule 7, on real devices.
- Telling a rename to a refused name apart from a delete (D2/D4); detecting a mountpoint inside the container.
- Not in v1: device rename, per-device opt-out from serving chunks, `device list --removed` / `forget`.
