# SyncServer — Architecture Overview

> Generated from a full read of the repository on 2026-11-29. This document describes the codebase **as it currently exists**, including unfinished/broken pieces, naming inconsistencies, and two parallel (not-yet-merged) sync designs.

## 1. Repository layout

```
SyncServer/
├── FileHandler/              new, in-progress chunked/protobuf sync engine (WIP, not functional)
├── data-schema-definition/   protobuf schema for the new engine (built with buf)
├── SyncGameClient/           legacy CLI client — working raw-TCP save/game sync
├── SyncGameServer/           legacy server counterpart to SyncGameClient
├── GUIClient/                early Swing UI prototype over SyncGameClient's model
└── SyncGameAngular/          Angular 17 web app scaffold (SSR-enabled, no backend wiring yet)
```

Two independent sync mechanisms coexist at different maturity levels:

1. **Legacy / working path** — `SyncGameClient` ⇄ `SyncGameServer`, viewed (read-only so far) by `GUIClient`.
2. **New / in-progress path** — `FileHandler` + `data-schema-definition`, meant to eventually replace (1) with chunk-level, checksum-verified sync instead of whole-folder zip transfer.

`SyncGameAngular` is a disconnected web UI shell tied to neither backend yet.

---

## 2. Legacy path: `SyncGameClient` ⇄ `SyncGameServer`

This is the only **end-to-end working** sync mechanism in the repo today. It moves whole game installs and save-game folders between a client and a server as zip archives over a raw TCP socket, with a small hand-rolled wire protocol.

### 2.1 Wire protocol

1. Client opens a new `Socket(host, port)` **per operation** (no persistent connection/session).
2. Client sends a 4-byte **operation-type integer**:
   - `0` → put save
   - `1` → get save
   - `2` → put game data
   - `3` → get game data
3. Server's accept loop reads that int and dispatches (via `switch`) to the matching handler.
4. Client then sends the game name as a UTF string.
5. For **save** operations only, client and server negotiate freshness/size before transferring:
   - Client sends its save folder's last-modification epoch; server replies whether its own copy is newer, in which case the transfer aborts.
   - If `CHECK_SIZE` is enabled, both sides also exchange file sizes so the larger/newer side isn't overwritten by a smaller/stale one.
6. The actual payload — a zip of either the save-game folder or the game-install folder — is streamed using the shared `Cloud` library's `Files.sendFile` / `Files.receiveFile`, chunked by a configurable batch size (`BATCH_SIZE`, default 1 MiB).

State is flat-file based: the client keeps a `games.txt` registry; the server stores received archives as `<name>.zip` under `saveGames/` / `dataGames/`.

### 2.2 `SyncGameClient` (groupId `ro.deiutzentartainment`, v1.2.1)

Packaged as a `jar-with-dependencies` (maven-assembly-plugin), main class `ro.deiutzentertainment.Main`.

| Class | Responsibility |
|---|---|
| `Main` | Interactive console loop (`save` / `load` / `game` commands — add/list/info games; save/load "game data", "save data", or "all") driving a `GameHandler`. |
| `config.Config` | Enum of settings: `PORT`, `IP_ADDRESS`, `ID_CLIENT`, `TEMP_FOLDER`, `BATCH_SIZE` (1 MiB default), `CHECK_SIZE` — each tied to a `ConfigFiles` entry + default value. |
| `config.ConfigConnection` | Singleton; loads `connection-config.yaml` via the Cloud library's `YAMLFile`; copies the bundled resource as a default if missing. Exposes `getConfig`, `getBoolean`, `getTempFolder()`. |
| `config.ConfigFiles` | Enum mapping config keys to `connection-config.yaml`. |
| `connection.RequestHandler` | Opens the socket, sends the 4-byte init packet, delegates to the matching `*Handler`. Methods: `putGameSave`, `getGameSave`, `putGameData`, `getGameData`. |
| `connection.handler.Handler` (interface) | Shared contract: `Start()` / `Stop()`; constants `SIZE_PACKET` (from `BATCH_SIZE`), `FILE_EXTENSION = ".zip"`; default `getTempFile()` helper. |
| `connection.handler.game.GetGameDataHandler` / `PutGameDataHandler` | Send game name, then receive/send the zipped install directory; pack/unpack via `GameHelper`; delete temp file on `Stop()`. |
| `connection.handler.save.GetGameSaveHandler` / `PutGameSaveHandler` | Same transfer pattern plus the freshness/size negotiation described above. |
| `exceptions.gamefile.InvalidDataException` / `InvalidNameException` / `InvalidSavePathException` | Checked exceptions for malformed game file data/paths. |
| `games.GameHandler` (interface) / `GameHandlerImpl` | Orchestrates `RequestHandler` calls for a given `Game`; carries a random `UUID` per handler instance. |
| `games.GameManager` | Singleton; loads/stores the flat `games.txt` registry (`name;savePath;gamePath` lines, `#` = comment) in the program directory. `getGame`, `getAllGames`, `addGame`, `getGameList`, `getInfo`. |
| `games.data.Game` (interface) | `getName` / `getSavePath` / `getGamePath` / `existsGamePath`; default `getExportInfo()` and `getPrettyWritten()`. |
| `games.data.GameImpl` | Implementation with **placeholder substitution** in paths: `#GAME_NAME#` → game name, `#OS_USER_NAME#` → `System.getenv("USERNAME")`. |
| `games.data.GameHelper` | Static zip/unzip helpers (`org.zeroturnaround:zt-zip`) for packing/unpacking game data and saves, deleting the destination first if present. |
| `interfaces.AppInterface` (`ro.deiutzblaxo.cloud.interfaces`) | Generic `prepare/start/stop` lifecycle contract — appears to belong to the external Cloud library's namespace, vendored here; not otherwise used visibly. |

Bundled resource `config_connection.yaml` ships port 8020, a placeholder IP, client ID, batch size, and `check_size: true` (note: the committed root-level `connection-config.yaml` instead defaults `check_size: false`).

### 2.3 `SyncGameServer` (groupId `ro.deiutzentartainment`, v1.2.1)

Same packaging style as the client; server-side counterpart.

| Class | Responsibility |
|---|---|
| `Main` | Reads `PORT` from config, starts `ConnectionManager`. |
| `config.Config` | `PORT` (8020), `SAVE_GAME_FOLDER`, `DATA_GAME_FOLDER`, `TEMP_FOLDER`, `CHECK_SIZE`, `PACKET_SIZE`. |
| `config.ConfigFile` | Singleton analogous to the client's `ConfigConnection`; loads `config.yaml`; also exposes `getSaveGameFolder()` / `getDataGameFolder()` (auto-creating the directories). |
| `config.ConfigFiles` | Maps config keys to `config.yaml`. |
| `connection.ConnectionManager` | Spawns a daemon `Listener-Thread` running an infinite `ServerSocket.accept()` loop; each accepted socket becomes a new `Connection` with a random `UUID`. |
| `connection.Connection` | Reads the 4-byte init-type int and dispatches by `switch` to one of `PutGameSaveHandler` / `GetGameSaveHandler` / `PutGameDataHandler` / `GetGameDataHandler` (mirroring the client protocol), then calls `Start()`. |
| `connection.handler.ConnectionHandler` (interface) | Like the client's `Handler`; `getFile(name, createFolders, type)` (`type` 0 = save folder, 1 = data folder) returns `<folder>/<name>.zip`. |
| `connection.handler.game.GetGameDataHandler` / `PutGameDataHandler` | Read game name; check/send or receive the data `.zip` via `Files.sendFile`/`receiveFile`. |
| `connection.handler.save.GetGameSaveHandler` / `PutGameSaveHandler` | Mirrors the client's freshness/size negotiation before any zip exchange; a code comment documents the intended wire order (`INITIALIZATION(int), GameName(UTF), data...`). |

Bundled resource `config.yaml` defaults: port 8020, `server/temp|saveGames|dataGames/` folders, `check_size: false`, 1 MiB batches, plus an unused `threshold_check_size` key. The checked-in root-level `connection-config.yaml` mirrors the client defaults with `check_size: false`.

### 2.4 `GUIClient` (groupId `ro.deiutzblaxo`)

Minimal Swing desktop prototype, default package (no package declaration). **Read-only so far** — it displays the game registry but does not yet trigger save/load actions.

| Class | Responsibility |
|---|---|
| `InitialPage extends JFrame` | Builds a 1000×500 window; fetches `GameManager.getInstance().getGame("test")` on construction (result currently unused besides the call); `createMenuLabelAllGames()` builds a scrollable panel with one button per registered game; `generateGamePanel` wires each button to `TabTopButtonHandler.showInfo`. |
| `TabTopButtonHandler` | Static `ActionListener` factory `showInfo(game, parent, jScrollPane)`: toggles an expandable detail panel under the clicked game showing `game.getPrettyWritten()`, collapsing any previously-open panel first. |

⚠️ **Known pom issue**: `GUIClient`'s `pom.xml` declares **two conflicting `SyncGameClient` dependency entries** — one unversioned `1.0-SNAPSHOT` and one `1.2.1` — likely a leftover from an incomplete version bump.

---

## 3. New path (in progress): `FileHandler` + `data-schema-definition`

This path is **not functional yet** — it exists to replace the legacy "zip the whole folder" transfer with a protobuf-defined, chunk-granular, checksum-verified protocol.

### 3.1 Protocol schema (`data-schema-definition`)

Managed with [`buf`](https://buf.build) (v2 config, lint `STANDARD`, breaking-change check at `FILE` level, module `buf.build/deiutz-entertainment/sync-server`). Generates Java sources into `ro.deiutzentertainment.generated.proto` via the remote `protocolbuffers/java` plugin in managed mode.

| Proto file | Types defined |
|---|---|
| `dto/v1/enumeration.proto` | `EOperationType`: `READ_CHUNK`, `WRITE_CHUNK`, `GET_AVAILABLE_DATA` |
| `dto/v1/request_response_data.proto` | `TRequestChunkData { metadata_id, file_id, chunk_id }`<br>`TResponseChunkData { TRequestChunkData metadata, bytes data }` |
| `metadata/v1/file_metadata.proto` | `TMetadata { id, version(int64), check_sum, repeated TFileMetadata files }`<br>`TFileMetadata { id, folder_path, name_with_extension, check_sum, repeated TFileChunkMetadata chunks }`<br>`TFileChunkMetadata { id, check_sum }`<br>`ELocalStatus`: `UNSPECIFIED` / `UP_TO_DATE` / `SYNC_FAILURE` |
| `storage/v1/model_storage.proto` | `TLocalStatus { path, metadata.v1.TMetadata metadata, ELocalStatus last_known_status }` |

This models **chunked file transfer with checksums at folder/file/chunk granularity**, plus a per-path local sync-status cache.

⚠️ **Build gap**: the generated classes are referenced by `FileHandler` as if already on the classpath, but no Maven dependency or generated-source directory is declared in `FileHandler/pom.xml` — they are presumably generated out-of-band and copied in, or this wiring is simply missing.

### 3.2 `FileHandler` (groupId `ro.deiutzentertainment`, v1.0-SNAPSHOT)

Built on the shared `com.github.Blaxor:Cloud:1.3.2.6` library (via JitPack) plus `protobuf-java` 4.36.2, Gson, and Lombok.

| Class | Responsibility |
|---|---|
| `Main` | **Broken / non-compiling** demo entry point (unterminated statement `List<TFileMetadata> cc` at EOF; references undefined `ELocalStatus` without import). Clearly scratch/WIP code. |
| `datastorage.ApplicationDataHelper` | Singleton; stores local app data as JSON (Gson) under `%LOCALAPPDATA%/SyncDataApp`. `getDataFile(DataFileType)`, `getLocalData()`, `updateLocalData(LocalDataModel)`. |
| `datastorage.DataFileType` | Enum of known data files (`LOCAL_FILE_PATHS` → `local_data.dat`). |
| `datastorage.model.LocalDataModel` | Gson-serializable wrapper holding `List<TLocalStatus>` (generated proto type). |
| `file.LocalFileStatusManager` | Singleton in-memory cache (`HashMap<TMetadata, TLocalStatus>`) tracking each file's last known sync status/path; `updateStatus`, `updatePath`, `save()` (persists via `ApplicationDataHelper`); loads cache from disk on construction. |
| `network.callbacks.ReadChunkCallBack` | Implements the Cloud library's `CallBack<PacketData>`; validates the response's operation type equals `READ_CHUNK`, else throws `InvalidCallBackOperationNetworkException`; logs the result. **Chunk-write-to-disk is a TODO** — unimplemented. |
| `network.exception.NetworkException` (RuntimeException) / `InvalidCallBackOperationNetworkException` | Network error hierarchy. |
| `network.peer.Connection` (implements `ConnectionInterface`) | Wraps a `CloudClient` opened on `(hostname, port)`. `readChunk(TRequestChunkData, ReadChunkCallBack)` sends an async request via the Cloud gateway with a callback; `writeChunk(TRequestChunkData, byte[])` builds a `TResponseChunkData` (metadata + data) and sends it fire-and-forget. |
| `network.peer.ConnectionInterface` | The `readChunk` / `writeChunk` contract. |
| `objects.TFileChunkMetadata` / `TFileMetadata` / `TMetadata` | **Hand-written Java records** duplicating the shape of the generated protobuf types. These look like an earlier, now-superseded design being replaced by the protobuf-generated equivalents. |

---

## 4. `SyncGameAngular` (Angular 17, SSR via Angular Universal/Express, Angular Material)

A very early-stage web front-end scaffold — **no API calls, services, or data models yet**; purely layout scaffolding, disconnected from both backends.

| File/Component | Responsibility |
|---|---|
| `AppComponent` | Root shell, title "Sync Game", hosts `GridComponent`. |
| `GridComponent` (`app-grid`) | Wraps `MatGridListModule` + `GameListComponent`. |
| `GameListComponent` (`app-game-list`) | Empty shell using `MatGridListModule`; no logic yet. |
| `app.routes.ts` | Empty route table. |
| `app.config.ts` / `app.config.server.ts` | Standard Angular standalone bootstrap config + SSR config merge. |
| `main.ts` / `main.server.ts`, `server.ts` | Standard Angular Universal bootstrap / Express server (serves the static browser bundle and SSR-renders all other routes). |

---

## 5. Build / tooling notes

- **Java 17** across all Maven modules.
- ⚠️ **Inconsistent groupIds / package naming**: `FileHandler` uses `ro.deiutzentertainment`, while `SyncGameClient`, `SyncGameServer`, and `GUIClient` use `ro.deiutzentartainment` / `ro.deiutzblaxo` (note the differing spelling — this matches the `deiutzentartainment` → `deiutzentertainment` rename visible in the current git status, which has not yet been propagated to every module).
- **Shared private dependency**: `com.github.Blaxor:Cloud` (via JitPack) provides the `CloudClient`/gateway abstraction, YAML config helpers, zip/file-transfer utilities, and `AppInterface`. The version **drifts across modules**: `1.3.2.6` (FileHandler, SyncGameClient) vs `1.3.2.7` (SyncGameServer).
- `SyncGameClient` and `SyncGameServer` both package as a `jar-with-dependencies` via `maven-assembly-plugin` with an explicit `mainClass`.
- `SyncGameAngular` uses its own npm/Angular CLI 17.3 toolchain (Material, SSR/Express), entirely separate from the Maven builds.
- The proto schema is managed with `buf` and generates Java sources remotely; it is **not currently wired as a Maven module/dependency** into any Java module's `pom.xml` — see the build-gap note in §3.1.

---

## 6. Summary of open issues worth tracking

1. `FileHandler/Main.java` does not compile (syntax error + missing import).
2. `FileHandler` has no declared dependency/path to the `data-schema-definition`-generated protobuf classes it references.
3. `FileHandler`'s hand-written `objects.*` records duplicate the generated proto types — likely dead code once the migration completes.
4. `ReadChunkCallBack` has a TODO: it never actually writes the received chunk to disk.
5. `GUIClient/pom.xml` has two conflicting `SyncGameClient` dependency declarations (`1.0-SNAPSHOT` and `1.2.1`).
6. GroupId/package naming is inconsistent between modules (`deiutzentartainment` vs `deiutzentertainment`), mid-rename per the current git status.
7. The `Cloud` library version drifts between `1.3.2.6` and `1.3.2.7` across modules.
8. `SyncGameAngular` has no backend integration yet — it's a bare layout scaffold.
