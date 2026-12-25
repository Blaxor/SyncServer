# NodeFileSync command manual — updated 2026-11-30

Companion to `2026-11-29-nodefilesync-v1-design.md`. All output is illustrative.
Naming: `admin ...` is management, run on the server only. Shared folders are always `folder`. `<x>` is required, `[x]` optional.

Every error message ends with a code such as `[SYNC-201]`; `docs/TROUBLESHOOTING.md` says what each one means and what to do.

## admin (server only)

Run inside the container: `docker compose exec nodefilesync nodefilesync admin <command>`.

| Command | What it does |
|---|---|
| `admin start --files <root> --state <dir> --listen <address:port>` | starts the server; normally run by the container |
| `admin token create` | one-time enrollment token with an expiry |
| `... --allow <folder>[:write]` | grants folder access at enrollment, read-only unless `:write`; repeatable |
| `... --can-create` | the device may create shared folders |
| `... --quota <size>` | limit on the current file sizes of the folders the device creates, e.g. `10GB`; a warning is printed if `--can-create` is given without it |
| `... --retention <days>` | removes the device after this many days unseen (default 30, minimum 1) |
| `... --replaces <device>` | the new device takes this name and the old entry is retired; fails if the device does not exist |
| `admin token list` / `admin token revoke <id>` | shows (with any `--replaces` target) or cancels unused tokens |
| `admin device list` | devices, trust, folders, last seen, retention, clock offset; flags upcoming removal, trusted devices on default retention, and a clock more than `NODEFILESYNC_CLOCK_WARNING_MINUTES` (server setting, default 5) off |
| `admin device trust <device>` / `untrust <device>` | all folders, and may approve access requests |
| `admin device remove <device>` | retires a device; its files are untouched |
| `admin device retention <device> <days>` | changes retention (1 day = 86,400 s unseen); 999999 is effectively never |
| `admin device quota <device> <size\|none>` | changes the limit |
| `admin device allow-create <device> <on\|off>` | changes the create privilege |
| `admin folder location <name> [path]` | shows, or sets and moves, where the server stores a folder; destination empty, with enough free space, under the files mount or a mountpoint, and not inside or containing the current path |
| `admin folder pause <name>` / `resume <name>` | stops, or restarts, looking for edits made directly in a share's folder on the server (kept across restarts); resume starts with a scan; every share is watched from `admin start` on, with the 5 s send delay, a 60 s hold on deletes, and `NODEFILESYNC_VERSION_CHECK_SECONDS` / `NODEFILESYNC_RESCAN_SECONDS` as on a device |
| `admin status` | per share: `watching` state (`idle`, `changing`, `syncing`, `retrying`, `paused`), last look, files not ready, files changing for 5 minutes or more and the last problem; says `watcher: not running` when no server runs |
| `admin folder unshare <name>` | ends sharing on all devices; **all files stay**; asks first |
| `admin webhook set <url>` / `off` / `test` | where alerts are posted (nice to have, built last) |
| `admin recover` | on a new server with empty volumes: prints a recovery code and the node name |
| `recover accept <server:port> --code <code>` | run on the chosen trusted device (not on the server): shows the folders, asks to confirm, rebuilds the server from it |

## Device setup

| Command | What it does |
|---|---|
| `enroll <server:port> --token <token> --name <device>` | registers this device; names are unique ignoring case, 1-63 characters; a taken name fails without spending the token; on a device that is already enrolled it refuses and changes nothing unless `--yes` confirms replacing the stored credentials |
| `install` / `uninstall` | adds or removes automatic start and starts or stops the agent now: a Task Scheduler task that runs at logon on Windows, a systemd user service (`nodefilesync.service`) on Linux; run it from the packaged jar; on Linux `loginctl enable-linger` once makes the service start at boot without a login |
| `run` / `stop` | runs the agent in the foreground (Ctrl+C stops it), or stops it; the agent watches every folder, sends a change after the send delay, checks the server version every minute (`NODEFILESYNC_VERSION_CHECK_SECONDS`) and rescans hourly (`NODEFILESYNC_RESCAN_SECONDS`); it gives the chunks of its folders to other devices of the share on port 7444 (`NODEFILESYNC_PEER_PORT`, 1 to 65535), and when that port is taken it says so and syncs without giving; a locked or still-changing file is retried and never deleted; `stop` asks the running agent to stop and waits until it has, or prints "not running"; while an agent runs, every command that changes or reads the state (`folder ...`, `sync`, `status`) is sent to it over the control channel, so `folder remove` needs `--yes` then (the agent cannot ask); `enroll` and a second `run` are refused; `check`, `logs`, `install`, `uninstall` run on their own; with no agent a command takes the state lock, waits up to 30 s if it is busy, and fails changing nothing if the holder does not answer |

## folder

| Command | What it does |
|---|---|
| `folder add <path> --name <name>` | shares a folder for the first time; may contain files |
| `folder join <name> <path>` | joins a shared folder by the name `folder list --available` shows; the path must be empty or new; downloads it with progress in percent and bytes |
| `... --exclude <pattern>` / `--exclude-file <file>` | on `add` and `join`: excluded from the first sync |
| `folder list` / `folder list --available` | folders here, or folders you can see on the server, grouped by name (`project/in-sky` under `project`) with size; folder names may contain `/` at any depth, and one folder may not sit inside another |
| `folder exclude <name> list` / `add <pattern>` / `remove <pattern>` | manages this device's excludes (gitignore rules; `\` is stored as `/`); refused on the server, as are `--exclude` options there |
| `folder delay <name> <seconds>` | quiet time before a changed file is sent (default 5; 1 to 3600); a running agent applies it at once |
| `folder pause <name>` / `folder resume <name>` | the agent stops syncing the folder for now (`sync` still works), or catches up; resume is refused while the folder is being removed |
| `folder remove <name>` | this device leaves; **deletes its copy**, excluded files included, when folder and marker are present, otherwise only leaves; asks first; changed files are kept and listed, rerun to finish |
| `... --keep-files` / `--yes` / `--force` | keeps files / no question / works with the server unreachable (skips the "all changes sent" and "server has every file" checks), may lose unsent changes |

`folder remove` marks the folder `removing` and `folder list` shows that state (`partial` when files were kept). `sync <name>` refuses a folder in that state; `status` lists the kept files, and rerunning `folder remove <name>` finishes the work, also after an interruption. A leave that could not reach the server is sent on the next `sync`. `admin folder unshare <name>` asks first; `--yes` skips the question and is required when the admin command is forwarded to a running server.

## access (trusted devices and server; `request` for others)

| Command | What it does |
|---|---|
| `access request <folder> --reason <text>` | asks for access (reason up to 200 characters; requests do not expire) |
| `access list` | pending requests (count per device) and current access |
| `access approve <request> [--write]` / `access deny <request>` | answers; read-only unless `--write` |
| `access grant <device> <folder> [--write]` | access without a request |
| `access revoke <device> <folder>` | ends access; copied files remain |

## Daily use

| Command | What it does |
|---|---|
| `sync [name]` | syncs now both ways, with progress; reports entries received and sent, deletions sent (a deletion is held for 60 seconds with no further deletion before it is sent; `sync` waits and says so), entries removed because another device deleted them, folders kept because they hold only excluded content, and when deletions are stopped because the folder or its marker is missing or wrong, entries not taken (and why), files not ready (locked or changing), files waiting for an open file, a pause for lack of free space, how much leftover download data was removed, and a warning when the clock is off by more than the server allows |
| `status [name]` | whether the agent runs; per folder its state (`syncing`, `changing` while a change waits out the send delay, `retrying`, `idle`, `paused`), last sync, files not ready, files changing for 5 minutes or more, downloads waiting for an open file, devices the last sync stopped downloading from (`not downloading from: <device>`) and why the last sync failed; the last 5 errors of the log; this device's clock against the server (offset, with a warning beyond the limit); with a name, only that folder and a local scan of it. Server alerts come in later deliverables |
| `status --deleted [name]` | deletion notes still waiting per share (or only the named folder's share), and for each device how many it has not applied |
| `check <path>` | whether a file syncs, which rule excludes it, and the case mode used |
| `logs [-n <lines>]` | the last lines (default 50) of the activity log in the state folder: syncs, errors, and one line per deletion (`Docs: deleted old.sav (by device <name>)`, or `by this device`; the id is shown only when the server gave no name), and removed leftover downloads (`Docs: removed 2 leftover download files (1.5 MiB)`); the log is `agent.log`, replaced at 1 MiB with 4 older files kept as `agent.log.1` to `.4` |
| `--help` / `version` | help and version |

For tests of clock differences, the environment variable `NODEFILESYNC_TEST_CLOCK_OFFSET_SECONDS` (whole seconds, negative for behind) shifts the clock the client reports; it is not meant for normal use.

Every command and subcommand accepts `--help` and shows its own usage. Commands exit with 0 on success and non-zero on failure. A command waits up to 30 seconds if another one holds the state; `enroll`, `run` and `admin start` are refused while an agent is running.

## Walkthrough

```
server$ nodefilesync admin token create

pc$     nodefilesync enroll <server:port> --token <token> --name pc
pc$     nodefilesync install
server$ nodefilesync admin device trust pc
server$ nodefilesync admin device retention pc 999999
pc$     nodefilesync folder add "D:\Saves\game" --name game-saves

server$ nodefilesync admin token create
laptop$ nodefilesync enroll <server:port> --token <token> --name laptop
laptop$ nodefilesync install
server$ nodefilesync admin device trust laptop
laptop$ nodefilesync folder join game-saves ~/saves/game
```

## Not available in v1

History, trash, restoring files, approval of deletions.
