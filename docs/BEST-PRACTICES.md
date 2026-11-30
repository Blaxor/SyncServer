# NodeFileSync best practices

Collected during the v1 design review (started 2026-11-29). NodeFileSync v1 is not built yet: this describes how the design is meant to be used. Add new findings here.

## AI agents and untrusted users

### Access
- Leave agent and untrusted devices **untrusted**. Never run `admin device trust` on them: trust gives every folder and the right to approve requests.
- Approve **read-only** (the default). Use `--write` only for folders the agent must produce files in.
- Ask for a clear `--reason` with each request, and approve one folder at a time.
- Access is per device, not per agent. Use one client container per machine by default, and one more for each different set of permissions; agents sharing a client are separated only by their mounts.
- Review `access list` regularly and `access revoke` what is no longer needed.
- Revoking stops updates only. **Files already copied stay on that device**, so decide before approving.

### Read-only, in layers
1. Approve read-only: the server rejects the device's changes and deletes.
2. Mount the folder `:ro` into the agent container. The NodeFileSync client container keeps a normal mount so it can write updates.
3. Run the agent as a different user from NodeFileSync, with read permission only, so it cannot change file permissions back.

Read-only file permissions alone only prevent accidents, and only files get them: folders stay writable, and Windows folders are never protected. Submounts are only best-effort read-only (full support needs Linux kernel 5.12 or later). Changes that get through on a read-only device are restored, and whatever the agent wrote into those files is lost. New files it creates stay local and are never sent.

```yaml
services:
  nodefilesync-agent:
    volumes:
      - /srv/nfs-agent/files:/files
      - /srv/nfs-agent/state:/state
  reader-agent:
    volumes:
      - /srv/nfs-agent/files/game-saves:/data/game-saves:ro
```

(Illustrative paths; image names and user ids are not defined yet.)

### Containment
- Mount only the share folders an agent needs, never the parent `files/` folder.
- Never mount the NodeFileSync **state** folder (it holds the device secret) or the Docker socket into an agent.
- Do not let an agent run NodeFileSync commands with the client's identity.
- Keep secrets (tokens, keys, login files) out of any folder an agent can read.
- Give writable agent output its own share, such as `agent-work`, apart from your own files.

### Permanent access without repeated approvals
- Approval is needed once per client device and folder; it lasts until revoked.
- Run one long-lived NodeFileSync client container per agent machine. Agent containers only mount its folders, so they can be recreated freely.
- Keep the client's **state** and **files** on persistent volumes. Losing the state means a new device: enroll and approve again, into empty folders.
- When you already know what a machine needs, grant it from the server with `access grant <device> <folder>` instead of waiting for a request.
- On the server's own machine, agents mount the server's folders directly. NodeFileSync permissions do not apply there: the mount (`:ro` or not) is the permission.

### Unattended container setup
Create the token on the server with exactly the access the machine needs:

```
nodefilesync admin token create --allow game-saves --allow agent-work:write --retention 30
```

Give it to the client container as a secret file, not a plain environment variable or a value committed to Git, and set the device name, server and folders in its configuration. It enrolls and joins on first start only. The token works once and expires. Add `:write` only where needed.

### Creating shares
- Give the create privilege only to devices that need it, such as agents producing per-session output. A new share is copied to the server and uses its disk.
- Set a quota (`--quota`) on every agent token that can create shares.
- A device with `:write` on someone else's folder can fill that owner's quota (the owner can still delete). Give `:write` only where needed.
- A quota covers everything one client creates, so agents behind one client share it. A folder whose creator was removed has no quota until you set one.

### Writing agents
- A writing agent's delete or overwrite reaches every device and **cannot be undone**.
- Keep a Git repository inside work folders to see changes and recover them; push it elsewhere.
- Run the agent and NodeFileSync as the same user only on writable shares, to avoid permission errors.

## Deleting and leaving folders
- To take a folder off a device, use `folder remove`, not `rm -rf` or Explorer.
- An interrupted `rm -rf`, or one run while the agent is stopped, can spread as real deletes if the folder and its marker survive.
- Never delete the marker file.
- `folder remove` also deletes excluded files, which exist nowhere else.
- `admin folder unshare` stops syncing and keeps every copy.

## Everyday use
- Keep the agent running (`install`), so changes and deletes reach other devices promptly.
- Check `status` shows "up to date" before continuing a game or a file on another device.
- Newest wins on whole files, so avoid editing one file in two places before it syncs.
- A file edited on one device and deleted on another is kept, so a deleted file can come back; delete it again.
- Keep clocks set automatically: newest wins between edits depends on them. More than 5 minutes off raises a warning.
- Close a game or app before switching devices: a file written in place can be read half-written.
- `.git` syncs like any file: push to a Git host, and avoid working in one repository on two devices at once.
- Never let Syncthing and NodeFileSync manage the same folder.
- NodeFileSync has no history. Keep a separate backup of anything you cannot recreate.

## File names
- Use names valid on Windows everywhere: no `< > : " | ? *` or backslash, no reserved names (`CON`, `NUL.txt`, `COM1`...), no trailing dot or space, no names differing only in case. Such files are not synced until renamed (nothing is deleted meanwhile); tell agents this rule.

## Losing the server
- A new server is rebuilt from one trusted device: pick the most up-to-date one (`recover accept` shows its last sync dates). To change the choice, empty both server volumes and run `admin recover` again.
- Only folders come back. Before re-enrolling any other device, copy out work it had not synced, then grant access again and join with empty folders.
- Keep your own note of agent devices and their permissions.

## Devices
- Use disk encryption on laptops and the server; synced files are stored unencrypted.
- Lost or stolen device: `admin device remove` on the server **and** remove it from Tailscale.
- Remove agent devices you retire, so deletion notes do not wait for them. Devices not seen for their retention period (30 days by default) are removed automatically.
- Set retention per device: keep it short for agent machines, long (365 or 999999) for your own PC and laptop; the default of 30 days applies to them too.
- Before leaving a device off longer than that, `sync` it. After removal it must enroll again and join into empty folders; copy out any unsent work first.
- Protect the server most: whoever controls it controls every folder.

## Code comments
- Never mention Jira, ticket IDs, task names, or any process reference in code or comments.
- Comments should say what the method does, plainly and clearly — not why it was requested or what ticket it came from.
