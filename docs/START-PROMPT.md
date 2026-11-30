Start building NodeFileSync. This is my go-ahead to build.

Repo: /data/projects/NodeFileSync/SyncServer, branch feature/generalized-sync.
Read first: docs/HANDOFF.md, then the design doc (it wins over everything), the CLI manual, docs/TEST-PLAN.md.

Scope: deliverable D1 only (Jira epic NFILESYNC-1). Take its tasks in blocker order:
-2, -3, -4, then -5, -6, -7, then -26, -27.

For each task:
1. Read the Jira issue. Show me a short plan (a few lines) only if something is unclear or differs from the design; otherwise just start.
2. Move it to In Progress. Write the test first, then the code.
3. Build and run the whole test suite in a container, following the Docker rules in /data/CLAUDE.md.
4. Commit (one or more commits per task). Do not push unless I ask. No pull request.
5. Comment on the Jira issue (first line "🤖 Written by AI"): what was done, test results, commit.
   Move it to "In Review By Human" if that status exists, otherwise leave it In Progress and tell me. Never move it further.
6. Go on to the next task without waiting. My review does not block the next D1 task.

Before the first task:
- Ask me once to approve pulling maven:3.9.9-eclipse-temurin-17 and eclipse-temurin:17-jre.
- Commit the existing uncommitted docs as their own commit, leaving docs/reviews/ out.

Limits:
- No new design reviews, no review loops. docs/HANDOFF.md lists known gaps: ask me only when the task in hand actually hits one.
- No subagents unless I ask.
- Keep answers short and plain.

Stop after D1: give me the test count, the manual checklist (command and expected result per step), and what is left. Then update docs/HANDOFF.md and memory, and run /data/env/main-server/backup.sh.
