# NodeFileSync

A generalized multi-device file sync tool (game saves, agent work folders, workspace copies) across a PC,
a laptop and an always-on home server over Tailscale. See `docs/ARCHITECTURE.md` and the v1 design doc.

## Build the jars

Needs Java 25 and Maven (or the `maven:3.9.11-eclipse-temurin-25` image). From the repository root:

```
mvn -B -DskipTests package
```

This writes two jars that each run alone (all libraries are inside, no `lib` folder needed):

- `nodefilesync-client-cli/target/release/nodefilesync-client.jar` (the device program)
- `nodefilesync-server-cli/target/release/nodefilesync-server.jar` (the server)

Run either with `java -jar <jar> ...` on Java 25 or newer. The jars carry their own native-access setting, so no extra Java option is needed.
The server Docker image below builds its own copy.

Maven layout: `nodefilesync-proto` (protobuf schemas), `nodefilesync-core` (shared code), `nodefilesync-server-core`, `nodefilesync-client-cli`, `nodefilesync-server-cli`.
Jira project: `NFILESYNC` (one epic per deliverable). Design: `docs/superpowers/specs/2026-11-29-nodefilesync-v1-design.md`; every command: `docs/superpowers/specs/2026-11-29-nodefilesync-cli-manual.md`; what an error code such as `[SYNC-201]` means: `docs/TROUBLESHOOTING.md`.

## Run the server (Docker)

1. `cp .env.example .env` and fill it in (user/group, files folder, state folder, this machine's Tailscale address).
2. `docker compose up -d --build`
3. Create a token: `docker compose exec nodefilesync nodefilesync admin token create`
4. On the new device: `nodefilesync enroll <tailscale-address>:7443 --token <token> --name <device-name>`

Other admin commands: `admin token list|revoke`, `admin device list|remove`, `admin folder location`.
While the server runs they are sent to it over a local control socket; otherwise they run directly on the state folder.

## Set up game saves on two devices

Goal: one game's save folder stays the same on a Windows PC and a Linux laptop, with no command typed after setup.
Play on one device at a time: close the game on the first device, wait a few seconds for the agent to send the save
(`nodefilesync status` shows `idle`), then start the game on the second.

You need: the server (above) reachable from both devices over Tailscale, and Java 25 on each device.
Below, `nodefilesync` stands for `java -jar <path to nodefilesync-client.jar>`. Make that short:

- Linux: `alias nodefilesync='java -jar ~/nodefilesync/nodefilesync-client.jar'` (put it in `~/.bashrc`)
- Windows: save `@java -jar "C:\NodeFileSync\nodefilesync-client.jar" %*` as `C:\NodeFileSync\nodefilesync.cmd` and add `C:\NodeFileSync` to PATH

Replace `<server>:7443` with the server's Tailscale address and port.

### 1. The server

Run it in Docker as described above, or without Docker on the server machine:

```
java -jar nodefilesync-server.jar admin start --files /srv/nodefilesync/files --state /srv/nodefilesync/state --listen <tailscale-address>:7443
```

Check that it is up and create the first token (valid 24 hours, one use):

```
docker compose exec nodefilesync nodefilesync admin token create
```

(without Docker: `java -jar nodefilesync-server.jar admin token create`; admin commands reach the running server on their own).

### 2. The first device (Windows PC)

Copy `nodefilesync-client.jar` to `C:\NodeFileSync\` and open a command prompt there.

```
nodefilesync enroll <server>:7443 --token <token> --name pc
nodefilesync folder add "D:\Saves\game" --name game-saves
nodefilesync install
nodefilesync status
```

`folder add` sends the folder's files to the server. `install` creates a Task Scheduler task `NodeFileSync` that starts the agent
at logon and starts it now; `status` should show `agent: running`. To see what the agent did: `nodefilesync logs`.

### 3. The second device (Linux laptop)

Copy `nodefilesync-client.jar` to `~/nodefilesync/`. On the server create a second token (`admin token create`), then:

```
nodefilesync enroll <server>:7443 --token <token> --name laptop
nodefilesync folder list --available
nodefilesync folder join game-saves ~/saves/game
nodefilesync install
loginctl enable-linger
nodefilesync status
```

`folder join` needs an empty or new folder and downloads the saves with progress. Point your game at `~/saves/game`
(for a Windows game under Proton or Wine, link the game's save folder to it). `install` creates the systemd user service
`nodefilesync.service`; `loginctl enable-linger` (once) makes it start at boot without a login.

### 4. Daily use

Nothing to type. The agent sends a changed file five seconds after the game stops writing it, and a device that was off
catches up when its agent starts. Useful commands:

- `nodefilesync status`: agent state, per-folder state, last errors
- `nodefilesync sync game-saves`: sync now and report what moved
- `nodefilesync logs`: the activity log, with a line for every deletion
- `nodefilesync stop`: stop the agent; `nodefilesync uninstall`: remove the automatic start

Notes: a file deleted on one device is deleted on the others after a 60 second hold; `.tmp` and backup files are not synced
(`nodefilesync check <path>` tells why a file is or is not). Every enrolled device sees every share in `folder list --available`.
On the server, the saves are plain files under `<files folder>/game-saves`.

The manual check on real Windows and Linux machines is in `docs/TEST-PLAN.md` (cases `D5-M20` and following).
