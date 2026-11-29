# NodeFileSync — Handoff note — 2026-11-29

Branch: `feature/generalized-sync` (off `master`).

## Done so far
- Created `feature/generalized-sync` for a ground-up rewrite: generalize from "sync fixed PC game saves" to "sync any user-selected files/paths across any number of a user's devices," aiming for protobuf/gRPC transport and chunked, torrent-like multi-device sync.
- Deleted `GUIClient` and `SyncGameAngular` (obsolete prototypes, no logic worth keeping).
- Deleted legacy `SyncGameClient` and `SyncGameServer` (whole-folder-zip-over-raw-TCP protocol) — commit `7853007`. Project is pre-production; Syncthing covers real sync in the meantime, so no fallback was kept.
- Rewrote `docs/ARCHITECTURE.md` to match current repo state (now just `FileHandler` + `data-schema-definition`) and to document the target architecture as a roadmap: §4 covers why gRPC, the `Game` → `SyncTarget` data model, CDC chunking + dedup, and a coordinator+relay (v1) / direct P2P (v2) swarm transfer design.

## Not started yet
Per `docs/ARCHITECTURE.md` §4.6 migration path / §5 open issues:
1. Fix `FileHandler/Main.java` (doesn't compile — syntax error + missing import).
2. Wire the `data-schema-definition` generated protobuf classes as an actual Maven dependency of `FileHandler` (currently referenced but not declared).
3. Implement the disk-write TODO in `FileHandler`'s `ReadChunkCallBack`.
4. Remove `FileHandler`'s hand-written `objects.*` records once the generated proto types are wired in (likely dead code).
5. Introduce `SyncTarget`/`SyncTargetRegistry` to replace the game-specific model.
6. Build the CDC-based chunker, gRPC services, and the coordinator (v1, relay-based).

## Where to pick up
Read `docs/ARCHITECTURE.md` in full first — it has the whole design rationale (gRPC vs raw sockets, chunking/dedup, swarm transfer options). Start with item 1–2 above (`FileHandler` compiling end-to-end) before anything else, since everything later depends on it.
