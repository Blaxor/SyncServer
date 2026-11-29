# SyncServer — Architecture Overview

> Generated from a full read of the repository on 2026-11-29. This document describes the codebase **as it currently exists**, including unfinished/broken pieces, naming inconsistencies, and two parallel (not-yet-merged) sync designs.

## 1. Repository layout

```
SyncServer/
├── FileHandler/              new, in-progress chunked/protobuf sync engine (WIP, not functional)
├── data-schema-definition/   protobuf schema for the new engine (built with buf)
├── SyncGameClient/           legacy CLI client — working raw-TCP save/game sync
└── SyncGameServer/           legacy server counterpart to SyncGameClient
```

> `GUIClient` (early Swing UI prototype) and `SyncGameAngular` (unstarted Angular web scaffold) were removed on 2026-11-29 as obsolete — neither had any logic worth preserving, and the project's UI will be redesigned around the generalized multi-device sync model in §5 instead.

Two independent sync mechanisms coexist at different maturity levels:

1. **Legacy / working path** — `SyncGameClient` ⇄ `SyncGameServer`.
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
   - **Freshness check (always runs, not config-gated):** the client sends its save folder's last-modified epoch (ms); the server compares it to its own stored copy's `lastModified()` and replies with a boolean. If the server's copy is newer, the client aborts the whole put — nothing is transferred.
   - **Size check (only if `Config.CHECK_SIZE` is `true` in `connection-config.yaml` / `config.yaml`):** both sides additionally exchange file sizes, and the transfer proceeds only if the client's file is the larger one — otherwise the server keeps what it has.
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

## 4. Build / tooling notes

- **Java 17** across all Maven modules.
- ⚠️ **Inconsistent groupIds / package naming**: `FileHandler` uses `ro.deiutzentertainment`, while `SyncGameClient` and `SyncGameServer` use `ro.deiutzentartainment` (note the differing spelling — this matches the `deiutzentartainment` → `deiutzentertainment` rename visible in the current git status, which has not yet been propagated to every module).
- **Shared private dependency**: `com.github.Blaxor:Cloud` (via JitPack) provides the `CloudClient`/gateway abstraction, YAML config helpers, zip/file-transfer utilities, and `AppInterface`. The version **drifts across modules**: `1.3.2.6` (FileHandler, SyncGameClient) vs `1.3.2.7` (SyncGameServer).
- `SyncGameClient` and `SyncGameServer` both package as a `jar-with-dependencies` via `maven-assembly-plugin` with an explicit `mainClass`.
- The proto schema is managed with `buf` and generates Java sources remotely; it is **not currently wired as a Maven module/dependency** into any Java module's `pom.xml` — see the build-gap note in §3.1.

---

## 5. Target architecture: generalized, multi-device file sync (roadmap)

> This section is a **design proposal**, not yet implemented. It describes where the project is headed: from "sync a fixed list of PC games' save/install folders" to "sync any user-selected files/folders across any number of a user's devices, fast, torrent-style." Decided after discussion on 2026-11-29.

### 5.1 Why the legacy protocol can't get there

The current `SyncGameClient`/`SyncGameServer` protocol (§2) is fundamentally **whole-folder zip, one blocking socket, one direction at a time**: a save changes by one byte and the entire zipped folder is re-sent; only one chunk transfer happens at a time over one connection; there is no notion of a third device already holding the data. None of "fast resync," "multiple files in flight," or "sync from whichever device already has it" can be retrofitted onto that shape without rewriting the transport anyway — so the generalization is built on the **new path** (`FileHandler` + `data-schema-definition`), not the legacy one. The legacy modules stay as reference/fallback until the new path reaches parity, then get retired.

### 5.2 Why gRPC over the existing protobuf schema

- The `data-schema-definition` protos (`TMetadata`, `TFileMetadata`, `TFileChunkMetadata`, `TRequestChunkData`/`TResponseChunkData`, `EOperationType`) already model chunked, checksummed data. gRPC lets the **same `.proto` files** also define the **RPCs**, replacing the hand-rolled 4-byte-opcode + raw `DataInputStream`/`DataOutputStream` framing in `SyncGameClient`/`Server` (including the two open `//TODO ORDER PACKETS` comments) with generated, typed client/server stubs.
- **HTTP/2 multiplexing**: many chunk requests/transfers share one TCP connection without hand-rolled socket pooling — this is what makes many-chunks-in-flight practical.
- **Bidirectional streaming** maps directly onto "peer announces which chunks it has, requests the chunks it's missing, sends/receives a continuous stream of chunk payloads."
- Built-in flow control (won't buffer unbounded chunk data in memory), TLS, optional compression, deadlines/cancellation — all things the current raw-socket code does manually or not at all.
- **Caveat**: gRPC is still client → server by design; it does not give peer-to-peer for free. See §5.5 for how that's handled.

### 5.3 Generalizing the data model: from `Game` to `SyncTarget`

Replace the game-specific model (`Game`/`GameImpl`/`GameManager`, the `games.txt` registry, `#GAME_NAME#`/`#OS_USER_NAME#` placeholders) with a generic, user-managed list of sync paths:

| New concept | Replaces | Shape |
|---|---|---|
| `SyncTarget` | `Game` | `{ id, displayName, localPath, includePatterns[], excludePatterns[], enabled }` — any file or folder the user opts into, not just "a game's save/install dir." |
| `SyncTargetRegistry` | `GameManager` | Per-device list of `SyncTarget`s, user-editable (replaces the flat `games.txt`; could be the same JSON approach `FileHandler.datastorage.ApplicationDataHelper` already uses). |
| `TMetadata` (existing proto) | ad-hoc zip | One `TMetadata` manifest per `SyncTarget`: `version`, overall `check_sum`, and `repeated TFileMetadata files` — already modeled, just needs to be generated from an arbitrary folder walk instead of a game's fixed paths. |
| Device identity | `ID_CLIENT` config value | Each installation gets a stable device ID (already present as `Config.ID_CLIENT` in `SyncGameClient`) used to identify "who has this chunk" in the coordinator. |

GUIClient's file-picker becomes: list `SyncTarget`s, let the user add/remove/enable a path (folder or file) instead of registering "a game." No code there needs the word "game" anywhere once this lands.

### 5.4 Chunking and dedup strategy

- **Content-defined chunking (CDC)**, not fixed-size blocks: use a rolling hash (e.g. FastCDC/Buzhash, rsync-style) to pick chunk boundaries based on content, not byte offset. This means a one-line edit in the middle of a large file only invalidates the chunks touching that edit — everything before and after re-aligns to the same boundaries and re-uses existing chunks. Fixed-size chunking (what a naive "split every 1 MiB" would do) loses this property: a single inserted byte shifts every subsequent chunk boundary and invalidates the whole rest of the file.
- Each chunk gets a **content hash** (already modeled as `check_sum` on `TFileChunkMetadata`) — this becomes the chunk's address. Two files (or two versions of the same file, on two devices) that share a chunk share its hash, so it's only ever transferred once per device that doesn't already have it. This is the actual "dedup" half of the torrent analogy.
- `TMetadata`/`TFileMetadata`/`TFileChunkMetadata` already have the right shape for this — the work is in the **chunker** (walk a `SyncTarget`'s files, produce the manifest) and in **wiring `FileHandler`'s broken `Main.java` and TODO'd `ReadChunkCallBack`** into something that actually writes received chunks to disk (see open issues §6, items 1 and 4).

### 5.5 Swarm transfer: coordinator + relay (not full BitTorrent)

Real BitTorrent's tracker/DHT/rarest-first/tit-for-tat machinery solves problems (anonymous swarms of strangers, NAT traversal at internet scale) this project doesn't have — it's one user's own devices. So the design borrows BitTorrent's *speed* ideas without its *swarm-of-strangers* complexity:

1. **Coordinator** (evolution of `SyncGameServer`): for each `SyncTarget`'s manifest, tracks **which of the user's devices currently has which chunks** (a chunk-availability map keyed by content hash). Devices report their manifest (what they have) when they connect or after a local change.
2. **Chunk transfer**: when a device needs chunks it's missing, the coordinator tells it which other device(s) already have them. Two deployment options, in order of how much they're worth building first:
   - **v1 — relay through the coordinator**: devices never talk directly; the coordinator streams chunk bytes between them over gRPC. Simple, no NAT-traversal work, works immediately wherever the coordinator is reachable (e.g. a home server or small cloud box). This is the direct generalization of today's client/server shape.
   - **v2 — direct device-to-device**: the coordinator just hands out addresses; devices open a gRPC stream directly to each other and exchange chunks peer-to-peer, falling back to relay (v1) when a direct connection fails (NAT/firewall). This is the real torrent-like step, but only worth it once v1's relay becomes an actual bottleneck.
3. **Parallelism**: multiple chunk-transfer streams run concurrently (several chunks in flight at once, potentially from multiple source devices for the same `SyncTarget`), instead of today's one chunk at a time over one blocking socket.
4. **Resumability**: because transfer is chunk-addressed by hash, an interrupted sync simply resumes by re-requesting whatever chunks are still missing — no re-zipping, no re-sending the whole file.

### 5.6 Suggested migration path

1. Fix `FileHandler`'s immediate blockers (compile error in `Main.java`, missing `data-schema-definition` dependency wiring, `ReadChunkCallBack`'s unimplemented disk-write) so the chunk read/write path actually runs end-to-end for one file.
2. Introduce `SyncTarget`/`SyncTargetRegistry` to replace `Game`/`GameManager`; update `GUIClient` to manage arbitrary paths instead of games.
3. Implement the CDC-based chunker that turns a `SyncTarget` into a `TMetadata` manifest.
4. Define gRPC services over the existing `.proto` schema (manifest exchange, chunk-availability query, chunk streaming) and implement the coordinator (v1, relay-based) as the next generation of `SyncGameServer`.
5. Once v1 works end-to-end for arbitrary files across 2+ devices, evaluate whether direct device-to-device transfer (v2) is worth the added complexity.
6. Retire `SyncGameClient`/`SyncGameServer`'s legacy protocol once the new path has feature parity (including the freshness/size-aware put logic described in §2.1, reimplemented at chunk granularity instead of whole-file granularity).

---

## 6. Summary of open issues worth tracking

1. `FileHandler/Main.java` does not compile (syntax error + missing import).
2. `FileHandler` has no declared dependency/path to the `data-schema-definition`-generated protobuf classes it references.
3. `FileHandler`'s hand-written `objects.*` records duplicate the generated proto types — likely dead code once the migration completes.
4. `ReadChunkCallBack` has a TODO: it never actually writes the received chunk to disk.
5. GroupId/package naming is inconsistent between modules (`deiutzentartainment` vs `deiutzentertainment`), mid-rename per the current git status.
6. The `Cloud` library version drifts between `1.3.2.6` and `1.3.2.7` across modules.
