#!/bin/bash
# Runs the D2, D3, D4, D5 and D6 system cases: builds both release jars (java -jar, no lib folder), starts system-test/compose.yaml on a private
# network, drives the devices through their command line and compares folders by hash.
# Usage: system-test/run.sh            (KEEP=1 keeps the run folder and containers for inspection)
# Prints one PASS/FAIL line per case and exits non-zero when any case fails.
set -u
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(dirname "$HERE")
IMAGE=maven:3.9.11-eclipse-temurin-25
BASE=/data/cache/containers/nodefilesync
BUILD=$BASE/build
export RUN=$BASE/run-$(date +%Y%m%d-%H%M%S)
PROJECT=nfs-systest
PASSED=0
FAILED=0
FAILED_IDS=()

dc() { docker compose -p "$PROJECT" -f "$HERE/compose.yaml" "$@"; }
ex() { local svc=$1; shift; dc exec -T "$svc" "$@" </dev/null; }
# Runs a command as a device whose clock is shifted by the given seconds (test mode).
nfs_clock() { local dev=$1 secs=$2; shift 2; dc exec -T -e NODEFILESYNC_TEST_CLOCK_OFFSET_SECONDS="$secs" "$dev" /opt/nfs/bin/nodefilesync "$@" </dev/null; }
nfs() { local dev=$1; shift; ex "$dev" /opt/nfs/bin/nodefilesync "$@"; }
admin() { local srv=$1; shift; ex "$srv" /opt/nfs/bin/nodefilesync-server admin "$@"; }
sh_in() { local svc=$1; shift; ex "$svc" sh -c "$*"; }
# Kills a device like a power loss and starts it again. "docker kill" returns before the container has stopped, and
# starting a container that still counts as running does nothing, so the end is waited for.
kill_and_start() {
    local id
    id=$(dc ps -q "$1")
    docker kill "$id" >/dev/null
    docker wait "$id" >/dev/null
    dc start "$1"
}
token() { admin "$1" token create | awk '/^token:/{print $2}'; }

cleanup() {
    if [ "${KEEP:-0}" = 1 ]; then
        echo "kept: $RUN (remove with: docker compose -p $PROJECT -f $HERE/compose.yaml down -v)"
        return
    fi
    dc down -v --remove-orphans >/dev/null 2>&1
    rm -rf "$RUN"
}
trap cleanup EXIT

# Lists a folder's entries with a content hash for files and the executable files, skipping the marker
# and the server's reserved temporary folder, so two copies can be compared as text.
tree_of() {
    sh_in "$1" "cd '$2' && find . -name .nodefilesync-tmp -prune -o ! -name .nodefilesync-folder-id -print | sort \
        && find . -name .nodefilesync-tmp -prune -o -type f ! -name .nodefilesync-folder-id -print0 | sort -z | xargs -0 -r sha256sum \
        && echo executable: && find . -name .nodefilesync-tmp -prune -o -type f -perm -u+x -print | sort"
}

same_tree() { # <device> <device folder> <server> <server folder>
    local a b
    a=$(tree_of "$1" "$2") || return 1
    b=$(tree_of "$3" "$4") || return 1
    if [ "$a" != "$b" ]; then
        diff <(echo "$a") <(echo "$b") | head -20
        return 1
    fi
}

wait_listening() {
    for _ in $(seq 1 60); do
        dc logs "$1" 2>/dev/null | grep -q "listening on" && return 0
        sleep 1
    done
    dc logs "$1" | tail -20
    return 1
}

# Runs one case function; its output goes to the run's log folder and is shown only when it fails.
# The case must not run inside an "if": bash ignores "set -e" there, and only the last command would count.
check() {
    local id=$1 desc=$2 fn=$3 log="$RUN/logs/$1.log" rc
    ( set -e; $fn ) >"$log" 2>&1
    rc=$?
    if [ "$rc" = 0 ]; then
        PASSED=$((PASSED + 1))
        echo "PASS $id $desc"
    else
        FAILED=$((FAILED + 1))
        FAILED_IDS+=("$id")
        echo "FAIL $id $desc"
        sed 's/^/     /' "$log" | tail -25
    fi
}

contains() { # <text> <expected part>
    case "$1" in *"$2"*) return 0 ;; esac
    echo "expected to contain: $2"
    echo "got: $1"
    return 1
}

build() {
    mkdir -p "$BUILD/repo" "$BUILD/m2" "$RUN"/{bin/bin,bin/server,bin/client,logs,server/state,server/files,smallserver/state}
    mkdir -p "$RUN"/{pc,laptop,agent-1,agent-2,intruder}
    rm -rf "$BUILD/repo"/*
    (cd "$REPO" && tar --exclude=.git --exclude=target --exclude=docs/reviews -cf - .) | tar -xf - -C "$BUILD/repo"
    timeout 900 docker run --rm --user 995:983 --memory 3g --cpus 2 -v "$BUILD/repo:/work" -v "$BUILD/m2:/tmp/.m2" \
        -w /work -e HOME=/tmp "$IMAGE" mvn -B -q -Dmaven.repo.local=/tmp/.m2/repository -DskipTests \
        -pl nodefilesync-server-cli,nodefilesync-client-cli -am package </dev/null || return 1
    cp "$BUILD/repo/nodefilesync-server-cli/target/release/nodefilesync-server.jar" "$RUN/bin/server/nodefilesync.jar"
    cp "$BUILD/repo/nodefilesync-client-cli/target/release/nodefilesync-client.jar" "$RUN/bin/client/nodefilesync.jar"
    printf '#!/bin/sh\nexec java $NFS_JAVA_OPTS --enable-native-access=ALL-UNNAMED -jar /opt/nfs/server/nodefilesync.jar "$@"\n' \
        >"$RUN/bin/bin/nodefilesync-server"
    printf '#!/bin/sh\nexec java --enable-native-access=ALL-UNNAMED -jar /opt/nfs/client/nodefilesync.jar "$@"\n' \
        >"$RUN/bin/bin/nodefilesync"
    chmod 755 "$RUN"/bin/bin/*
}

# ---- cases --------------------------------------------------------------------------------------

c_server_starts() {
    wait_listening server
    wait_listening smallserver
}

c_enroll_over_network() {
    local t out
    t=$(token server)
    out=$(nfs pc enroll server:7443 --token "$t" --name pc)
    contains "$out" "enrolled as pc"
    contains "$(admin server device list)" "pc  id "
}

c_intruder_without_enrollment() {
    local out
    sh_in intruder "mkdir -p /home/dev/Loot && echo x > /home/dev/Loot/a.txt"
    nfs intruder folder add /home/dev/Loot --name Loot
    if out=$(nfs intruder sync Loot 2>&1); then echo "sync succeeded: $out"; return 1; fi
    contains "$out" "not enrolled"
    sh_in server "test ! -e /files/Loot"
}

c_intruder_unknown_token() {
    local out
    if out=$(nfs intruder enroll server:7443 --token made-up-token --name intruder 2>&1); then return 1; fi
    contains "$out" "enrollment refused"
    if contains "$(admin server device list)" "intruder"; then return 1; fi
}

c_reused_token_refused() {
    local t out
    t=$(token server)
    nfs agent-2 enroll server:7443 --token "$t" --name agent-2
    if out=$(nfs laptop enroll server:7443 --token "$t" --name laptop 2>&1); then return 1; fi
    contains "$out" "enrollment refused"
}

c_taken_name_keeps_token() {
    local t out
    t=$(token server)
    if out=$(nfs laptop enroll server:7443 --token "$t" --name PC 2>&1); then return 1; fi
    contains "$out" "enrollment refused"
    if out=$(nfs laptop enroll server:7443 --token "$t" --name -laptop 2>&1); then return 1; fi
    contains "$out" "enrollment refused"
    out=$(nfs laptop enroll server:7443 --token "$t" --name laptop)
    contains "$out" "enrolled as laptop"
}

c_add_reaches_server() {
    sh_in pc "mkdir -p /home/dev/Saves/slot1 /home/dev/Saves/empty \
        && head -c 3000000 /dev/urandom > /home/dev/Saves/slot1/save.dat \
        && echo hello > /home/dev/Saves/notes.txt \
        && printf '#!/bin/sh\necho run\n' > /home/dev/Saves/run.sh && chmod +x /home/dev/Saves/run.sh"
    nfs pc folder add /home/dev/Saves --name Saves
    same_tree pc /home/dev/Saves server /files/Saves
}

c_edit_reaches_server() {
    local out
    sh_in pc "head -c 100000 /dev/urandom >> /home/dev/Saves/slot1/save.dat && echo more >> /home/dev/Saves/notes.txt \
        && echo new > /home/dev/Saves/slot1/new.txt"
    out=$(nfs pc sync Saves)
    contains "$out" "Saves: sent 3 entries"
    same_tree pc /home/dev/Saves server /files/Saves
}

c_no_change_sends_nothing() {
    local out
    out=$(nfs pc sync Saves)
    contains "$out" "Saves: up to date"
    if contains "$out" "%"; then return 1; fi
}

c_compressible_file_round_trips() {
    sh_in pc "head -c 20000000 /dev/zero > /home/dev/Saves/zeros.bin && yes line | head -c 5000000 > /home/dev/Saves/text.log"
    nfs pc sync Saves
    same_tree pc /home/dev/Saves server /files/Saves
}

c_refused_name_reported() {
    local out
    sh_in pc "echo no > '/home/dev/Saves/bad:name.txt'"
    out=$(nfs pc sync Saves)
    contains "$out" "not sent: bad:name.txt"
    sh_in server "test ! -e '/files/Saves/bad:name.txt'"
    sh_in pc "rm '/home/dev/Saves/bad:name.txt'"
}

c_rename_to_refused_name_deletes_nothing() {
    local out
    sh_in pc "mv /home/dev/Saves/notes.txt '/home/dev/Saves/notes?.txt'"
    out=$(nfs pc sync Saves)
    contains "$out" "not sent: notes?.txt"
    sh_in server "test -s /files/Saves/notes.txt && test ! -e '/files/Saves/notes?.txt'"
    sh_in pc "mv '/home/dev/Saves/notes?.txt' /home/dev/Saves/notes.txt"
}

c_network_split_then_sync() {
    local out net
    net="${PROJECT}_sync"
    sh_in pc "echo offline-edit >> /home/dev/Saves/notes.txt"
    docker network disconnect "$net" "$(dc ps -q pc)"
    if out=$(nfs pc sync Saves 2>&1); then docker network connect "$net" "$(dc ps -q pc)"; return 1; fi
    docker network connect --alias pc "$net" "$(dc ps -q pc)"
    contains "$out" "cannot reach the server at server:7443"
    nfs pc sync Saves
    same_tree pc /home/dev/Saves server /files/Saves
}

c_crash_mid_upload_then_resume() {
    sh_in pc "head -c 150000000 /dev/urandom > /home/dev/Saves/big.bin"
    dc exec -d -T pc /opt/nfs/bin/nodefilesync sync Saves </dev/null
    sleep 3
    kill_and_start pc
    nfs pc sync Saves
    same_tree pc /home/dev/Saves server /files/Saves
}

c_server_restart_keeps_everything() {
    local out
    dc restart server >/dev/null
    sleep 2
    wait_listening server
    out=$(nfs pc sync Saves)
    contains "$out" "Saves: up to date"
    same_tree pc /home/dev/Saves server /files/Saves
}

c_join_existing_empty_folder() {
    sh_in server "mkdir -p /files/Music"
    sh_in laptop "mkdir -p /home/dev/Music && echo song > /home/dev/Music/a.txt"
    nfs laptop folder add /home/dev/Music --name Music
    same_tree laptop /home/dev/Music server /files/Music
}

c_non_empty_leftover_refused() {
    local out
    sh_in server "mkdir -p /files/Old && echo keep > /files/Old/kept.txt"
    sh_in laptop "mkdir -p /home/dev/Old && echo mine > /home/dev/Old/kept.txt"
    nfs laptop folder add /home/dev/Old --name Old || true
    if out=$(nfs laptop sync Old 2>&1); then echo "$out"; return 1; fi
    contains "$out" "Old"
    test "$(sh_in server 'cat /files/Old/kept.txt')" = keep
}

c_invalid_share_name_refused() {
    local out
    sh_in laptop "mkdir -p /home/dev/Con && echo x > /home/dev/Con/a.txt"
    nfs laptop folder add /home/dev/Con --name CON || true
    if out=$(nfs laptop sync CON 2>&1); then echo "$out"; return 1; fi
    sh_in server "test ! -e /files/CON"
}

c_two_devices_two_shares() {
    sh_in agent-2 "mkdir -p /home/dev/Mods && head -c 500000 /dev/urandom > /home/dev/Mods/mod.jar"
    nfs agent-2 folder add /home/dev/Mods --name Mods
    same_tree agent-2 /home/dev/Mods server /files/Mods
    same_tree pc /home/dev/Saves server /files/Saves
}

c_disk_full_reported() {
    local t out
    t=$(token smallserver)
    nfs agent-1 enroll smallserver:7443 --token "$t" --name agent-1
    sh_in smallserver "head -c 20000000 /dev/zero > /files/filler.bin"
    sh_in agent-1 "mkdir -p /home/dev/Big && head -c 6000000 /dev/urandom > /home/dev/Big/big.bin"
    nfs agent-1 folder add /home/dev/Big --name Big || true
    if out=$(nfs agent-1 sync Big 2>&1); then echo "$out"; return 1; fi
    contains "$out" "the server disk is full"
    sh_in smallserver "test ! -e /files/Big/big.bin"
}

c_disk_full_then_space_finishes() {
    sh_in smallserver "rm /files/filler.bin"
    nfs agent-1 sync Big
    same_tree agent-1 /home/dev/Big smallserver /files/Big
}

c_removed_device_refused() {
    local out
    admin server device remove laptop
    if out=$(nfs laptop sync Music 2>&1); then return 1; fi
    contains "$out" "the server refused this device"
}

c_admin_other_user_refused() {
    if dc exec -T --user 1000:1000 server /opt/nfs/bin/nodefilesync-server admin token list </dev/null; then
        return 1
    fi
}

c_admin_through_running_server() {
    local out id
    out=$(admin server token create)
    id=$(echo "$out" | awk '/^id:/{print $2}')
    contains "$(admin server token list)" "$id"
    admin server token revoke "$id"
    if contains "$(admin server token list)" "$id"; then return 1; fi
}

c_no_partial_files_in_shares() {
    if sh_in server "find /files -path /files/.nodefilesync-tmp -prune -o -name '*.part' -print -o -name '*.tmp' -print" \
        | grep .; then
        return 1
    fi
}

c_grouped_shares_listed() {
    local out
    sh_in pc "mkdir -p /home/dev/proj-a /home/dev/proj-b && echo alpha > /home/dev/proj-a/a.txt \
        && echo SECRET-OF-B > /home/dev/proj-b/b.txt"
    nfs pc folder add /home/dev/proj-a --name project/a
    nfs pc folder add /home/dev/proj-b --name project/b
    out=$(nfs agent-2 folder list --available)
    contains "$out" "project/  "
    contains "$out" "  a  "
    contains "$out" "  b  "
    contains "$out" "Saves  "
}

c_join_empty_folder_and_sync_both_ways() {
    local out
    out=$(nfs agent-2 folder join project/a /home/dev/joined-a)
    contains "$out" "Joined folder 'project/a'"
    contains "$out" "100%"
    same_tree agent-2 /home/dev/joined-a pc /home/dev/proj-a
    sh_in agent-2 "echo from-agent > /home/dev/joined-a/agent.txt"
    out=$(nfs agent-2 sync project/a)
    contains "$out" "project/a: sent 1 entries"
    out=$(nfs pc sync project/a)
    contains "$out" "project/a: received 1 entries"
    sh_in pc "echo from-pc >> /home/dev/proj-a/a.txt"
    nfs pc sync project/a
    out=$(nfs agent-2 sync project/a)
    contains "$out" "project/a: received 1 entries"
    same_tree agent-2 /home/dev/joined-a pc /home/dev/proj-a
    same_tree agent-2 /home/dev/joined-a server /files/project/a
}

c_join_into_folder_with_files_refused() {
    local out
    sh_in agent-2 "mkdir -p /home/dev/full && echo x > /home/dev/full/x.txt"
    if out=$(nfs agent-2 folder join Saves /home/dev/full 2>&1); then echo "$out"; return 1; fi
    contains "$out" "not empty"
    sh_in agent-2 "test ! -e /home/dev/full/notes.txt"
}

c_joined_device_gets_no_other_share() {
    nfs agent-2 sync
    sh_in agent-2 "test ! -e /home/dev/joined-a/b.txt"
    if sh_in agent-2 "grep -rl SECRET-OF-B /home/dev"; then return 1; fi
    contains "$(nfs agent-2 folder list)" "project/a"
    if contains "$(nfs agent-2 folder list)" "project/b"; then return 1; fi
}

c_status_shows_clock() {
    local out
    out=$(nfs agent-2 status)
    contains "$out" "server: server:7443"
    contains "$out" "clock: "
}

c_status_warns_for_a_clock_ahead() {
    local out
    out=$(nfs_clock agent-2 900 status)
    contains "$out" "warning"
    contains "$out" "ahead"
}

c_sync_completes_with_a_clock_behind() {
    sh_in pc "echo clock-test > /home/dev/proj-a/clock.txt"
    nfs pc sync project/a >/dev/null
    local out
    out=$(nfs_clock agent-2 -900 sync project/a)
    contains "$out" "warning"
    sh_in agent-2 "test -f /home/dev/joined-a/clock.txt"
}

c_delete_spreads_after_the_hold() {
    local out
    sh_in pc "echo gone > /home/dev/proj-a/gone.txt"
    nfs pc sync project/a
    nfs agent-2 sync project/a
    sh_in agent-2 "test -f /home/dev/joined-a/gone.txt"
    sh_in pc "rm /home/dev/proj-a/gone.txt"
    out=$(nfs pc sync project/a)
    contains "$out" "holding 1 deletions for 60"
    sh_in server "test ! -e /files/project/a/gone.txt"
    nfs agent-2 sync project/a
    sh_in agent-2 "test ! -e /home/dev/joined-a/gone.txt"
    same_tree agent-2 /home/dev/joined-a server /files/project/a
}

c_agent_syncs_without_a_command() {
    local i
    dc exec -d -T pc /opt/nfs/bin/nodefilesync run
    dc exec -d -T agent-2 /opt/nfs/bin/nodefilesync run
    for i in $(seq 1 30); do
        contains "$(nfs pc status 2>&1 || true)" "agent: running" >/dev/null 2>&1 && break
        sleep 1
    done
    sh_in pc "echo saved-by-the-agent > /home/dev/proj-a/agent-save.txt"
    for i in $(seq 1 60); do
        sh_in agent-2 "test -f /home/dev/joined-a/agent-save.txt" 2>/dev/null && break
        sleep 5
    done
    sh_in agent-2 "test -f /home/dev/joined-a/agent-save.txt"
    contains "$(sh_in agent-2 "cat /home/dev/joined-a/agent-save.txt")" "saved-by-the-agent"
    nfs pc stop
    nfs agent-2 stop
    same_tree agent-2 /home/dev/joined-a server /files/project/a
}
# Waits until a file on a device has the given content hash.
wait_for_hash() { # <device> <file> <sha256> [tries of 5 s]
    local i
    for i in $(seq 1 "${4:-40}"); do
        [ "$(sh_in "$1" "sha256sum '$2' 2>/dev/null | cut -d' ' -f1" 2>/dev/null)" = "$3" ] && return 0
        sleep 5
    done
    echo "$2 on $1 never got hash $3"
    return 1
}

c_release_jars_run_alone() {
    local out
    [ "$(sh_in pc "ls /opt/nfs/client")" = "nodefilesync.jar" ]
    [ "$(sh_in server "ls /opt/nfs/server")" = "nodefilesync.jar" ]
    out=$(nfs pc --help)
    contains "$out" "enroll"
    out=$(admin server token list)
    contains "$out" "token"
}

c_game_continues_on_the_other_device() {
    local h out
    sh_in pc "mkdir -p /home/dev/game/slot1 && head -c 400000 /dev/urandom > /home/dev/game/slot1/save.dat && echo v1 > /home/dev/game/profile.txt"
    nfs pc folder add /home/dev/game --name Game/Saves >/dev/null
    out=$(nfs agent-2 folder join Game/Saves /home/dev/game-b)
    contains "$out" "Joined folder 'Game/Saves'"
    same_tree agent-2 /home/dev/game-b pc /home/dev/game
    dc exec -d -T -e NODEFILESYNC_VERSION_CHECK_SECONDS=10 pc /opt/nfs/bin/nodefilesync run
    dc exec -d -T -e NODEFILESYNC_VERSION_CHECK_SECONDS=10 agent-2 /opt/nfs/bin/nodefilesync run
    for _ in $(seq 1 30); do
        contains "$(nfs pc status 2>&1 || true)" "agent: running" >/dev/null 2>&1 \
            && contains "$(nfs agent-2 status 2>&1 || true)" "agent: running" >/dev/null 2>&1 && break
        sleep 1
    done
    # Session on the PC: the game saves while both agents run and no command is typed.
    sh_in pc "head -c 500000 /dev/urandom > /home/dev/game/slot1/save.dat.new && mv /home/dev/game/slot1/save.dat.new /home/dev/game/slot1/save.dat \
        && echo v2 > /home/dev/game/profile.txt && mkdir -p /home/dev/game/shots && echo png > /home/dev/game/shots/a.png"
    h=$(sh_in pc "sha256sum /home/dev/game/slot1/save.dat | cut -d' ' -f1")
    wait_for_hash agent-2 /home/dev/game-b/slot1/save.dat "$h"
    contains "$(sh_in agent-2 "cat /home/dev/game-b/profile.txt")" "v2"
    sh_in agent-2 "test -f /home/dev/game-b/shots/a.png"
    # Session on the second device: the game is continued there and played on.
    sh_in agent-2 "head -c 600000 /dev/urandom > /home/dev/game-b/slot1/save.dat && echo v3 > /home/dev/game-b/profile.txt \
        && echo slot2 > /home/dev/game-b/slot2.dat"
    h=$(sh_in agent-2 "sha256sum /home/dev/game-b/slot1/save.dat | cut -d' ' -f1")
    wait_for_hash pc /home/dev/game/slot1/save.dat "$h"
    contains "$(sh_in pc "cat /home/dev/game/profile.txt")" "v3"
    wait_for_hash pc /home/dev/game/slot2.dat "$(sh_in agent-2 "sha256sum /home/dev/game-b/slot2.dat | cut -d' ' -f1")" 12
    nfs pc stop
    nfs agent-2 stop
    same_tree agent-2 /home/dev/game-b server /files/Game/Saves
    same_tree pc /home/dev/game server /files/Game/Saves
}

c_server_edits_reach_the_devices() {
    local i
    dc exec -d -T -e NODEFILESYNC_VERSION_CHECK_SECONDS=10 pc /opt/nfs/bin/nodefilesync run
    dc exec -d -T -e NODEFILESYNC_VERSION_CHECK_SECONDS=10 agent-2 /opt/nfs/bin/nodefilesync run
    for i in $(seq 1 30); do
        contains "$(nfs pc status 2>&1 || true)" "agent: running" >/dev/null 2>&1 \
            && contains "$(nfs agent-2 status 2>&1 || true)" "agent: running" >/dev/null 2>&1 && break
        sleep 1
    done
    # A file made directly in the share folder on the server reaches both devices with no command.
    sh_in server "echo made-on-the-server > /files/project/a/server-made.txt"
    for i in $(seq 1 40); do
        sh_in agent-2 "test -f /home/dev/joined-a/server-made.txt" 2>/dev/null \
            && sh_in pc "test -f /home/dev/proj-a/server-made.txt" 2>/dev/null && break
        sleep 5
    done
    contains "$(sh_in agent-2 "cat /home/dev/joined-a/server-made.txt")" "made-on-the-server"
    contains "$(sh_in pc "cat /home/dev/proj-a/server-made.txt")" "made-on-the-server"
    # An edit made there follows.
    sh_in server "echo edited-on-the-server > /files/project/a/server-made.txt"
    for i in $(seq 1 40); do
        contains "$(sh_in agent-2 "cat /home/dev/joined-a/server-made.txt" 2>/dev/null)" "edited-on-the-server" >/dev/null 2>&1 && break
        sleep 5
    done
    contains "$(sh_in agent-2 "cat /home/dev/joined-a/server-made.txt")" "edited-on-the-server"
    # A delete made there waits out the hold on the server, then removes the file on both devices.
    sh_in server "rm /files/project/a/server-made.txt"
    for i in $(seq 1 60); do
        sh_in agent-2 "test ! -e /home/dev/joined-a/server-made.txt" 2>/dev/null \
            && sh_in pc "test ! -e /home/dev/proj-a/server-made.txt" 2>/dev/null && break
        sleep 5
    done
    sh_in agent-2 "test ! -e /home/dev/joined-a/server-made.txt"
    sh_in pc "test ! -e /home/dev/proj-a/server-made.txt"
    nfs pc stop
    nfs agent-2 stop
    same_tree agent-2 /home/dev/joined-a server /files/project/a
}

# ---- D6: chunks from other devices ----

# Bytes a device or server has sent over the network since its container started.
sent_bytes() { sh_in "$1" "cat /sys/class/net/eth*/statistics/tx_bytes | awk '{n += \$1} END {printf \"%.0f\", n}'"; }

# Fails unless the container has sent at least this many MB since the given sent_bytes value.
sent_at_least() { # <container> <sent_bytes before> <MB>
    local mb=$(( ($(sent_bytes "$1") - $2) / 1000000 ))
    echo "$1 sent $mb MB"
    [ "$mb" -ge "$3" ]
}

# Starts the agent on the PC, with the given extra settings, and waits until its port for other devices is open.
start_pc_agent() { # <port> [NAME=value...]
    local i port="$1" extra=()
    shift
    for i in "$@"; do extra+=(-e "$i"); done
    dc exec -d -T -e NODEFILESYNC_VERSION_CHECK_SECONDS=10 "${extra[@]}" pc /opt/nfs/bin/nodefilesync run
    for i in $(seq 1 60); do
        sh_in pc "cat /proc/net/tcp /proc/net/tcp6 | grep -qi ':$(printf %04X "$port") .* 0A '" 2>/dev/null && break
        sleep 1
    done
    sh_in pc "cat /proc/net/tcp /proc/net/tcp6 | grep -qi ':$(printf %04X "$port") .* 0A '"
    sleep 5 # the port is announced to the server right after it opens
}

# Makes a random file in the PC's swarm folder and waits until the running agent has sent it to the server.
new_swarm_file() { # <name> <MB>
    sh_in pc "head -c $2000000 /dev/urandom > /home/dev/.new && mv /home/dev/.new /home/dev/swarm/$1"
    wait_for_hash server "/files/Game/Swarm/$1" "$(sh_in pc "sha256sum /home/dev/swarm/$1 | cut -d' ' -f1")"
    sleep 5
}

c_large_join_fed_by_server_and_device() {
    local from_pc from_server
    sh_in pc "mkdir -p /home/dev/swarm && echo first > /home/dev/swarm/first.txt"
    nfs pc folder add /home/dev/swarm --name Game/Swarm >/dev/null
    start_pc_agent 7444
    new_swarm_file large.bin 200
    from_pc=$(sent_bytes pc)
    from_server=$(sent_bytes server)
    nfs agent-2 folder join Game/Swarm /home/dev/swarm-b
    same_tree agent-2 /home/dev/swarm-b server /files/Game/Swarm
    sent_at_least pc "$from_pc" 10
    sent_at_least server "$from_server" 10
}

c_changed_device_port() {
    local from_pc
    nfs pc stop
    start_pc_agent 7555 NODEFILESYNC_PEER_PORT=7555
    new_swarm_file port.bin 100
    from_pc=$(sent_bytes pc)
    nfs agent-2 sync Game/Swarm
    same_tree agent-2 /home/dev/swarm-b server /files/Game/Swarm
    sent_at_least pc "$from_pc" 5
}

c_killed_during_a_download() {
    local i
    new_swarm_file killed.bin 300
    dc exec -d -T agent-2 /opt/nfs/bin/nodefilesync sync Game/Swarm
    for i in $(seq 1 200); do
        [ "$(sh_in agent-2 "find /home/dev -name 'chunk-*' | wc -l")" -gt 5 ] && break
        sleep 0.1
    done
    kill_and_start agent-2
    sh_in agent-2 "test ! -e /home/dev/swarm-b/killed.bin"
    [ "$(sh_in agent-2 "find /home/dev -name 'chunk-*' | wc -l")" -gt 0 ]
    nfs agent-2 sync Game/Swarm
    same_tree agent-2 /home/dev/swarm-b server /files/Game/Swarm
    [ "$(sh_in agent-2 "find /home/dev -name 'chunk-*' | wc -l")" = 0 ]
}

c_device_that_cannot_be_reached() {
    local net="${PROJECT}_sync" pc rc=0
    pc=$(dc ps -q pc)
    new_swarm_file blocked.bin 100
    # The server still lists the PC, but nothing sent to it arrives, like behind a firewall that drops packets.
    docker network disconnect "$net" "$pc"
    timeout 180 docker exec "$(dc ps -q agent-2)" /opt/nfs/bin/nodefilesync sync Game/Swarm || rc=$?
    docker network connect --alias pc "$net" "$pc"
    [ "$rc" = 0 ]
    same_tree agent-2 /home/dev/swarm-b server /files/Game/Swarm
    nfs pc stop
}

# ---- run ----------------------------------------------------------------------------------------

echo "run folder: $RUN"
build || { echo "build failed"; exit 1; }
dc up -d >/dev/null 2>&1 || { dc up -d; exit 1; }

check D2-301 "server and a second server start on the private network" c_server_starts
check D2-302 "device enrolls over the network with a fresh token" c_enroll_over_network
check D2-303 "intruder that never enrolled cannot sync" c_intruder_without_enrollment
check D2-304 "intruder with a made-up token is refused and not listed" c_intruder_unknown_token
check D2-305 "a spent token is refused on a second device" c_reused_token_refused
check D2-306 "taken and invalid names are refused without spending the token" c_taken_name_keeps_token
check D2-307 "folder add uploads; server copy identical by hash, executable bit kept" c_add_reaches_server
check D2-308 "edits and a new file reach the server" c_edit_reaches_server
check D2-309 "sync without changes sends nothing" c_no_change_sends_nothing
check D2-310 "compressible files round trip through compression" c_compressible_file_round_trips
check D2-311 "refused name is reported and not sent" c_refused_name_reported
check D2-312 "rename to a refused name deletes nothing on the server" c_rename_to_refused_name_deletes_nothing
check D2-313 "network split: sync says unreachable, then completes after reconnect" c_network_split_then_sync
check D2-314 "device killed mid-upload resumes and the copies match" c_crash_mid_upload_then_resume
check D2-315 "server restart keeps files and version" c_server_restart_keeps_everything
check D2-316 "share joins an existing empty folder on the server" c_join_existing_empty_folder
check D2-317 "non-empty leftover folder is refused and left untouched" c_non_empty_leftover_refused
check D2-318 "reserved Windows share name is refused" c_invalid_share_name_refused
check D2-319 "two devices fill two shares on one server" c_two_devices_two_shares
check D2-320 "full server disk is reported and no partial file is written" c_disk_full_reported
check D2-321 "after space is available the next sync finishes" c_disk_full_then_space_finishes
check D2-322 "removed device is refused and told why" c_removed_device_refused
check D2-323 "admin command from another user is refused" c_admin_other_user_refused
check D2-324 "admin token commands go through the running server" c_admin_through_running_server
check D2-325 "no partial or temporary file in any share" c_no_partial_files_in_shares
check D3-301 "second client sees shares grouped under their upper name" c_grouped_shares_listed
check D3-302 "join into an empty folder; files flow both ways with sync" c_join_empty_folder_and_sync_both_ways
check D3-303 "join into a folder with files is refused and nothing is written" c_join_into_folder_with_files_refused
check D3-304 "a device joined only to project/a receives no data of project/b" c_joined_device_gets_no_other_share
check D3-305 "status shows the server and the clock offset" c_status_shows_clock
check D3-306 "status warns when the device clock is 15 minutes ahead" c_status_warns_for_a_clock_ahead
check D3-307 "sync warns about a clock 15 minutes behind and still completes" c_sync_completes_with_a_clock_behind
check D4-301 "a deleted file waits out the hold, then disappears on the server and the other device" c_delete_spreads_after_the_hold
check D5-301 "a file changed while the agent runs reaches the other device without a manual sync" c_agent_syncs_without_a_command
check D5-302 "a game saved on one device continues on the other and comes back, with no command typed" c_game_continues_on_the_other_device
check D5-303 "the release jars run alone, without a lib folder" c_release_jars_run_alone
check D5-304 "a file made, edited and deleted in the share folder on the server reaches the devices with no command" c_server_edits_reach_the_devices
check D6-301 "a large join is fed by the server and the other device" c_large_join_fed_by_server_and_device
check D6-302 "a device that uses another port is still a source" c_changed_device_port
check D6-303 "device killed during a download finishes with the next sync, nothing left over" c_killed_during_a_download
check D6-304 "a listed device that cannot be reached does not stop the download" c_device_that_cannot_be_reached

echo
echo "system cases: $PASSED passed, $FAILED failed${FAILED_IDS[*]:+ (${FAILED_IDS[*]})}"
[ "$FAILED" = 0 ]
