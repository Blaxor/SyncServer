# NodeFileSync — Architecture Overview

> Generated from a full read of the repository on 2026-11-29, updated the same day after `SyncGameClient`/`SyncGameServer` were deleted on branch `feature/generalized-sync`. This document describes the codebase **as it currently exists**, including unfinished/broken pieces, plus the target architecture (§4) it is being rebuilt toward.

## 1. Repository layout

```
SyncServer/
├── FileHandler/              new, in-progress chunked/protobuf sync engine (WIP, not functional)
└── data-schema-definition/   protobuf schema for the new engine (built with buf)
```

> `GUIClient` (early Swing UI prototype) and `SyncGameAngular` (unstarted Angular web scaffold) were removed on 2026-11-29 as obsolete — neither had any logic worth preserving, and the project's UI will be redesigned around the generalized multi-device sync model in §4 instead.
>
> `SyncGameClient` and `SyncGameServer` — the legacy whole-folder-zip-over-raw-TCP game-save sync (4-byte opcode handshake, freshness/size negotiation, `games.txt` registry) — were removed on 2026-11-29 on branch `feature/generalized-sync`. The project is pre-production and the user currently relies on Syncthing for real syncing in the meantime, so rather than keep the legacy modules as a fallback, the rewrite builds straight on `FileHandler` + `data-schema-definition` per the roadmap in §4.

The repo is now a single, in-progress sync mechanism: `FileHandler` + `data-schema-definition`, meant to replace "zip the whole folder" with chunk-level, checksum-verified sync and eventually the generalized, multi-device design described in §4.

---

## 2. `FileHandler` + `data-schema-definition`

This path is **not functional yet** — it exists to replace the legacy "zip the whole folder" transfer with a protobuf-defined, chunk-granular, checksum-verified protocol.

### 2.1 Protocol schema (`data-schema-definition`)

Managed with [`buf`](https://buf.build) (v2 config, lint `STANDARD`, breaking-change check at `FILE` level, module `buf.build/deiutz-entertainment/sync-server`). Generates Java sources into `ro.deiutzentertainment.generated.proto` via the remote `protocolbuffers/java` plugin in managed mode.

| Proto file | Types defined |
|---|---|
| `dto/v1/enumeration.proto` | `EOperationType`: `READ_CHUNK`, `WRITE_CHUNK`, `GET_AVAILABLE_DATA` |
| `dto/v1/request_response_data.proto` | `TRequestChunkData { metadata_id, file_id, chunk_id }`<br>`TResponseChunkData { TRequestChunkData metadata, bytes data }` |
| `metadata/v1/file_metadata.proto` | `TMetadata { id, version(int64), check_sum, repeated TFileMetadata files }`<br>`TFileMetadata { id, folder_path, name_with_extension, check_sum, repeated TFileChunkMetadata chunks }`<br>`TFileChunkMetadata { id, check_sum }`<br>`ELocalStatus`: `UNSPECIFIED` / `UP_TO_DATE` / `SYNC_FAILURE` |
| `storage/v1/model_storage.proto` | `TLocalStatus { path, metadata.v1.TMetadata metadata, ELocalStatus last_known_status }` |

This models **chunked file transfer with checksums at folder/file/chunk granularity**, plus a per-path local sync-status cache.

⚠️ **Build gap**: the generated classes are referenced by `FileHandler` as if already on the classpath, but no Maven dependency or generated-source directory is declared in `FileHandler/pom.xml` — they are presumably generated out-of-band and copied in, or this wiring is simply missing.

### 2.2 `FileHandler` (groupId `ro.deiutzentertainment`, v1.0-SNAPSHOT)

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

## 3. Build / tooling notes

- **Java 17** across all Maven modules.
- `FileHandler` and `data-schema-definition` use groupId `ro.deiutzentertainment` (the `deiutzentartainment` → `deiutzentertainment` rename has been completed as part of the `feature/generalized-sync` checkpoint).
- **Shared private dependency**: `com.github.Blaxor:Cloud` (via JitPack) provides the `CloudClient`/gateway abstraction, YAML config helpers, and zip/file-transfer utilities, used by `FileHandler` at `1.3.2.6`.
- The proto schema is managed with `buf` and generates Java sources remotely; it is **not currently wired as a Maven module/dependency** into any Java module's `pom.xml` — see the build-gap note in §2.1.

---

## 4. Target architecture: generalized, multi-device file sync (roadmap)

> This section is a **design proposal**, not yet implemented. It describes where the project is headed: from "sync a fixed list of PC games' save/install folders" to "sync any user-selected files/folders across any number of a user's devices, fast, torrent-style." Decided after discussion on 2026-11-29; `SyncGameClient`/`SyncGameServer` were deleted the same day on branch `feature/generalized-sync` so the rewrite builds directly on `FileHandler`.

### 4.1 Why the legacy protocol couldn't get there

The retired `SyncGameClient`/`SyncGameServer` protocol was fundamentally **whole-folder zip, one blocking socket, one direction at a time**: a save changes by one byte and the entire zipped folder is re-sent; only one chunk transfer happens at a time over one connection; there is no notion of a third device already holding the data. None of "fast resync," "multiple files in flight," or "sync from whichever device already has it" can be retrofitted onto that shape without rewriting the transport anyway — so the generalization is built on `FileHandler` + `data-schema-definition` from scratch instead.

### 4.2 Why gRPC over the existing protobuf schema

- The `data-schema-definition` protos (`TMetadata`, `TFileMetadata`, `TFileChunkMetadata`, `TRequestChunkData`/`TResponseChunkData`, `EOperationType`) already model chunked, checksummed data. gRPC lets the **same `.proto` files** also define the **RPCs**, giving generated, typed client/server stubs instead of hand-rolled opcode + raw stream framing (the shape the old legacy protocol used).
- **HTTP/2 multiplexing**: many chunk requests/transfers share one TCP connection without hand-rolled socket pooling — this is what makes many-chunks-in-flight practical.
- **Bidirectional streaming** maps directly onto "peer announces which chunks it has, requests the chunks it's missing, sends/receives a continuous stream of chunk payloads."
- Built-in flow control (won't buffer unbounded chunk data in memory), TLS, optional compression, deadlines/cancellation — all things a raw-socket implementation would otherwise need to build by hand.
- **Caveat**: gRPC is still client → server by design; it does not give peer-to-peer for free. See §4.5 for how that's handled.

### 4.3 Generalizing the data model: from `Game` to `SyncTarget`

Replace the game-specific model (`Game`/`GameImpl`/`GameManager`, the `games.txt` registry, `#GAME_NAME#`/`#OS_USER_NAME#` placeholders) with a generic, user-managed list of sync paths:

| New concept | Replaces | Shape |
|---|---|---|
| `SyncTarget` | `Game` | `{ id, displayName, localPath, includePatterns[], excludePatterns[], enabled }` — any file or folder the user opts into, not just "a game's save/install dir." |
| `SyncTargetRegistry` | `GameManager` | Per-device list of `SyncTarget`s, user-editable (replaces the flat `games.txt`; could be the same JSON approach `FileHandler.datastorage.ApplicationDataHelper` already uses). |
| `TMetadata` (existing proto) | ad-hoc zip | One `TMetadata` manifest per `SyncTarget`: `version`, overall `check_sum`, and `repeated TFileMetadata files` — already modeled, just needs to be generated from an arbitrary folder walk instead of a game's fixed paths. |
| Device identity | per-device config value | Each installation gets a stable device ID used to identify "who has this chunk" in the coordinator. |

There is no more `GUIClient`; a new UI (built around `SyncTarget`s rather than games) is still to be designed.

### 4.4 Chunking and dedup strategy

- **Content-defined chunking (CDC)**, not fixed-size blocks: use a rolling hash (e.g. FastCDC/Buzhash, rsync-style) to pick chunk boundaries based on content, not byte offset. This means a one-line edit in the middle of a large file only invalidates the chunks touching that edit — everything before and after re-aligns to the same boundaries and re-uses existing chunks. Fixed-size chunking (what a naive "split every 1 MiB" would do) loses this property: a single inserted byte shifts every subsequent chunk boundary and invalidates the whole rest of the file.
- Each chunk gets a **content hash** (already modeled as `check_sum` on `TFileChunkMetadata`) — this becomes the chunk's address. Two files (or two versions of the same file, on two devices) that share a chunk share its hash, so it's only ever transferred once per device that doesn't already have it. This is the actual "dedup" half of the torrent analogy.
- `TMetadata`/`TFileMetadata`/`TFileChunkMetadata` already have the right shape for this — the work is in the **chunker** (walk a `SyncTarget`'s files, produce the manifest) and in **wiring `FileHandler`'s broken `Main.java` and TODO'd `ReadChunkCallBack`** into something that actually writes received chunks to disk (see open issues §5, items 1 and 4).

### 4.5 Swarm transfer: coordinator + relay (not full BitTorrent)

> **Superseded for v1 (2026-11-30):** devices transfer directly to each other over Tailscale with signed tickets; there is no relay stage. See the v1 design, section 4.

Real BitTorrent's tracker/DHT/rarest-first/tit-for-tat machinery solves problems (anonymous swarms of strangers, NAT traversal at internet scale) this project doesn't have — it's one user's own devices. So the design borrows BitTorrent's *speed* ideas without its *swarm-of-strangers* complexity:

1. **Coordinator** (a new service, built from scratch): for each `SyncTarget`'s manifest, tracks **which of the user's devices currently has which chunks** (a chunk-availability map keyed by content hash). Devices report their manifest (what they have) when they connect or after a local change.
2. **Chunk transfer**: when a device needs chunks it's missing, the coordinator tells it which other device(s) already have them. Two deployment options, in order of how much they're worth building first:
   - **v1 — relay through the coordinator**: devices never talk directly; the coordinator streams chunk bytes between them over gRPC. Simple, no NAT-traversal work, works immediately wherever the coordinator is reachable (e.g. a home server or small cloud box).
   - **v2 — direct device-to-device**: the coordinator just hands out addresses; devices open a gRPC stream directly to each other and exchange chunks peer-to-peer, falling back to relay (v1) when a direct connection fails (NAT/firewall). This is the real torrent-like step, but only worth it once v1's relay becomes an actual bottleneck.
3. **Parallelism**: multiple chunk-transfer streams run concurrently (several chunks in flight at once, potentially from multiple source devices for the same `SyncTarget`), instead of one chunk at a time over one blocking socket.
4. **Resumability**: because transfer is chunk-addressed by hash, an interrupted sync simply resumes by re-requesting whatever chunks are still missing — no re-zipping, no re-sending the whole file.

### 4.6 Suggested migration path

1. Fix `FileHandler`'s immediate blockers (compile error in `Main.java`, missing `data-schema-definition` dependency wiring, `ReadChunkCallBack`'s unimplemented disk-write) so the chunk read/write path actually runs end-to-end for one file.
2. Introduce `SyncTarget`/`SyncTargetRegistry`; design a UI for managing arbitrary paths.
3. Implement the CDC-based chunker that turns a `SyncTarget` into a `TMetadata` manifest.
4. Define gRPC services over the existing `.proto` schema (manifest exchange, chunk-availability query, chunk streaming) and implement the coordinator (v1, relay-based).
5. Once v1 works end-to-end for arbitrary files across 2+ devices, evaluate whether direct device-to-device transfer (v2) is worth the added complexity.

---

## 5. Summary of open issues worth tracking

1. `FileHandler/Main.java` does not compile (syntax error + missing import).
2. `FileHandler` has no declared dependency/path to the `data-schema-definition`-generated protobuf classes it references.
3. `FileHandler`'s hand-written `objects.*` records duplicate the generated proto types — likely dead code once the migration completes.
4. `ReadChunkCallBack` has a TODO: it never actually writes the received chunk to disk.
