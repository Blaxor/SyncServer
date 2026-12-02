# NodeFileSync

A generalized multi-device file sync tool (game saves, agent work folders, workspace copies) across a PC,
a laptop and an always-on home server over Tailscale. See `docs/ARCHITECTURE.md` and the v1 design doc.

> Being rewritten under the NodeFileSync brand. Nothing beyond the Maven layout below is built yet.

## Build

Maven multi-module project, Java 25, groupId `ro.deiutzentertainment.nodefilesync`:

- `nodefilesync-parent` — root `pom.xml`; manages the Java version, JUnit 5 and plugin versions.
- `nodefilesync-core` — shared file/storage/network code (renamed from the old pre-rewrite module).
- `nodefilesync-proto` — protobuf schema definitions (renamed from the old pre-rewrite schema folder);
  codegen wiring lands in a later task.

`nodefilesync-server-core` (server) and `nodefilesync-client-cli` (client) modules are added in later deliverables.

Jira project: `NFILESYNC` (one epic per deliverable: `NFILESYNC-1`, `NFILESYNC-18` to `-25`). Design: `docs/superpowers/specs/2026-11-29-nodefilesync-v1-design.md`.
