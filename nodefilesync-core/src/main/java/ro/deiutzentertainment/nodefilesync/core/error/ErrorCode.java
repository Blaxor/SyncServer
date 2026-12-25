package ro.deiutzentertainment.nodefilesync.core.error;

import java.util.Arrays;
import java.util.Optional;

/**
 * Every error a user can see, each with its own code. The code never changes, so it can be searched for in
 * docs/TROUBLESHOOTING.md, and the client decides what to do by the code instead of by the message text.
 *
 * <p>The number tells the area: 1xx setup, 2xx syncing, 3xx shares and folders, 4xx the background agent,
 * 5xx the server. Give a new error the next free number of its area and never reuse a number.
 */
public enum ErrorCode {

    // 1xx: setting up a device, its options and its state folder

    NOT_ENROLLED("SETUP-101", "This device is not enrolled with a server.",
            "Run `nodefilesync enroll <host:port> --token <token> --name <device-name>`. The server owner creates the token."),
    ALREADY_ENROLLED("SETUP-102", "This device is already enrolled with a server.",
            "Nothing is needed to keep using that server. To enroll again, run the command with `--yes`; it replaces the stored credentials."),
    ENROLLMENT_UNREADABLE("SETUP-103", "The file that says which server this device uses cannot be read.",
            "Check that your user can read the state folder named in the message and that the disk is healthy."),
    BAD_ADDRESS("SETUP-104", "The address is not in the form `host:port`.",
            "Write the host, a colon and a port from 0 to 65535, for example `100.64.0.1:7443`."),
    TOKEN_REFUSED("SETUP-105", "The enrollment token is unknown, expired or already used.",
            "Ask the server owner for a new token (`admin token create`); each token works once."),
    DEVICE_NAME_INVALID("SETUP-106", "The device name is empty, too long or has characters that are not allowed.",
            "Enroll again with another `--name`, following the rule in the message."),
    DEVICE_NAME_TAKEN("SETUP-107", "Another device already uses this name.",
            "Enroll again with another `--name`."),
    STATE_LOCKED("SETUP-108", "Another NodeFileSync process is using the state folder and did not finish in time.",
            "Wait for the other command to end and try again. If none is running, look for a hung NodeFileSync process and end it."),
    STATE_FILE_UNREADABLE("SETUP-109", "A file in the state folder cannot be read or is damaged.",
            "Check that your user can read the file named in the message. If it is damaged, restore it from a backup."),
    STATE_NOT_WRITABLE("SETUP-110", "NodeFileSync cannot write to its state folder.",
            "Check that the disk is not full and that your user may write to the path in the message."),
    NO_HOME_FOLDER("SETUP-111", "The user's home folder is unknown, so there is no place for the state folder.",
            "Set the environment variable `XDG_DATA_HOME`, or give the user a home folder."),
    BAD_SETTING("SETUP-112", "An environment variable has a value that cannot be used.",
            "Correct or remove the variable named in the message and start again."),
    BAD_OPTION("SETUP-113", "A command option is missing or has a value that cannot be used.",
            "Correct the option named in the message; `--help` shows how the command is used."),
    NEEDS_YES("SETUP-114", "The command asks for confirmation, but it cannot ask here.",
            "Run the command again with `--yes`."),
    COMMAND_FAILED("SETUP-115", "The command failed for a reason that has no code of its own.",
            "Read the rest of the message and try again. If it stays, report it with the whole message."),
    STATE_PATH_TOO_LONG("SETUP-116", "The path of the state folder is too long.",
            "Use a state folder with a shorter path; the message says how long it may be."),

    // 2xx: syncing files between a device and the server

    SERVER_UNREACHABLE("SYNC-201", "The device cannot reach the server.",
            "Check that the server is running, that Tailscale or the network is up, and that the address is right (`nodefilesync status`). Then try again; a running agent tries again by itself."),
    DEVICE_REFUSED("SYNC-202", "The server does not accept this device's identity.",
            "Check on the server with `admin device list` that the device is enrolled there."),
    DEVICE_REMOVED("SYNC-203", "The server owner removed this device.",
            "Ask the server owner. Your files are untouched, but nothing syncs any more."),
    PROTOCOL_VERSION("SYNC-204", "The device and the server run versions that do not work together.",
            "Update NodeFileSync on the device and on the server to the same version."),
    CHUNKER_VERSION("SYNC-205", "The device and the server cut files into pieces in different ways.",
            "Update NodeFileSync on the device and on the server to the same version."),
    SERVER_DISK_FULL("SYNC-206", "The server has no space left for the files.",
            "Free space on the server's disk. The agent then continues by itself."),
    SYNC_ALREADY_RUNNING("SYNC-207", "Another sync of this folder is still running.",
            "Wait for it to end and try again."),
    LOCAL_FOLDER_MISSING("SYNC-208", "The folder on this device is missing or cannot be read.",
            "Connect the drive again or put the folder back, and check that your user can read it. Nothing is deleted on the server meanwhile."),
    SERVER_KEPT_CHANGING("SYNC-209", "Other devices kept changing the share during this sync.",
            "Try again in a moment. The agent tries again by itself."),
    CHUNK_NOT_ON_SERVER("SYNC-210", "The server no longer has a piece of a file it listed.",
            "Sync again. If it stays, touch the file on a device that still has it, so it is sent again."),
    SERVER_KEPT_ASKING("SYNC-211", "The server kept asking for pieces of files that were already sent.",
            "Sync again. If it stays, check the free space and the log on the server."),
    CHUNK_NOT_HELD("SYNC-212", "The server asked for a piece of a file this device does not have.",
            "Sync again. If it stays, report it with the whole message."),
    FILE_CHANGED_WHILE_SENT("SYNC-213", "A file changed while it was being sent.",
            "Close the program that writes the file and sync again. The agent tries again by itself."),
    SYNC_INTERRUPTED("SYNC-214", "The sync was stopped before it finished.",
            "Sync again; it continues where it stopped."),
    UPLOAD_INVALID("SYNC-215", "The server got an upload that does not follow the protocol.",
            "Update NodeFileSync on the device and on the server to the same version."),
    CHUNK_DAMAGED("SYNC-216", "A piece of a file arrived damaged at the server.",
            "Sync again. If it stays, check the network, the memory and the disk of this device."),
    SERVER_STORE_FAILED("SYNC-217", "The server could not store a piece of a file.",
            "Check on the server that the disk is healthy and that the server may write to the share's folder."),
    DEVICE_STATE_LOST("SYNC-218", "This device lost its notes about the folder: the server holds newer work from it than it remembers.",
            "Copy out work that was not sent yet, remove the folder with `nodefilesync folder remove <name> --keep-files`, and join the share again into an empty folder."),
    DEVICE_DISK_FULL("SYNC-219", "This device has no space left for the files.",
            "Free space on this device's disk and sync again. The agent then continues by itself."),
    SYNC_FAILED("SYNC-220", "The sync failed for a reason that has no code of its own.",
            "Read the rest of the message and sync again. If it stays, report it with the whole message."),
    SERVER_ERROR("SYNC-221", "The server gave an answer the device did not expect.",
            "Look at the server's log and try again. If it stays, report it with the whole message."),
    TICKET_EXPIRED("SYNC-222", "The permission to get files from another device has expired.",
            "Nothing is needed; the device asks the server for a new one."),
    TICKET_REFUSED("SYNC-223", "Another device did not accept the permission to get files from it.",
            "Nothing is needed; the files come from the server instead."),
    TICKET_NOT_ISSUED("SYNC-224", "The server does not let these two devices share the folder's files with each other.",
            "Nothing is needed; the files come from the server. If it stays, check that both devices are enrolled and have joined the share."),

    // 3xx: shares, share names and folders on this device

    NO_SUCH_FOLDER("SHARE-301", "No folder with this name is synced on this device.",
            "Check the name with `nodefilesync folder list`."),
    SHARE_NOT_FOUND("SHARE-302", "The server has no share with this name or id.",
            "Check the name with `nodefilesync folder list --available`, or on the server with `admin status`. If the folder synced before, ask the server owner what happened to it; to stop syncing it, run `nodefilesync folder remove <name> --force`."),
    SHARE_ENDED("SHARE-303", "The server owner ended this share.",
            "Your files stay and no longer sync. To share them again, add the folder as a new share."),
    SHARE_STOPPED("SHARE-304", "The server stopped this share because its folder there is missing or is not the right one.",
            "Ask the server owner to put the share's folder back, for example by connecting its disk."),
    SHARE_BEING_MOVED("SHARE-305", "The server is moving this share to another place.",
            "Wait until the move is done and try again. The agent tries again by itself."),
    SHARE_NAME_EMPTY("SHARE-306", "The share name is empty.",
            "Give a name with `--name`."),
    SHARE_NAME_EDGE_SEPARATOR("SHARE-307", "The share name starts or ends with `/`.",
            "Remove the `/` at the start or end."),
    SHARE_NAME_EMPTY_PART("SHARE-308", "The share name has two `/` with nothing between them.",
            "Write a single `/` between the parts."),
    SHARE_NAME_NOT_FOR_WINDOWS("SHARE-309", "The share name cannot be used as a folder name on Windows.",
            "Choose another name, following the rule in the message."),
    SHARE_NAME_DOT("SHARE-310", "A part of the share name starts with a dot.",
            "Choose a name whose parts do not start with a dot."),
    SHARE_NAME_TOO_LONG("SHARE-311", "A part of the share name is too long.",
            "Use at most 63 characters for each part."),
    SHARE_NAME_TAKEN("SHARE-312", "A share with this name already exists.",
            "Choose another name, or use `nodefilesync folder join` to sync the existing share."),
    SHARE_NAME_INSIDE_OTHER("SHARE-313", "The share name is inside the name of another share.",
            "Choose a name that does not start with the other share's name and `/`."),
    SHARE_NAME_CONTAINS_OTHER("SHARE-314", "Another share's name is inside this share name.",
            "Choose a name that is not the start of the other share's name."),
    SHARE_ID_INVALID("SHARE-315", "The share id sent by the device is not valid.",
            "Remove the folder with `nodefilesync folder remove <name> --keep-files` and add it again."),
    SERVER_FOLDER_IS_FILE("SHARE-316", "The server has a file where the share's folder should be.",
            "Choose another share name, or ask the server owner to move the file away."),
    SERVER_FOLDER_NOT_EMPTY("SHARE-317", "The server's folder for this new share already has files in it.",
            "Choose another share name, or ask the server owner to empty or move that folder."),
    FOLDER_ALREADY_REGISTERED("SHARE-318", "This folder, name or share is already set up on this device.",
            "See `nodefilesync folder list`; use another name or folder, or remove the old one first."),
    FOLDER_PATH_CONFLICT("SHARE-319", "The folder is inside, or contains, another synced folder.",
            "Choose a folder that does not overlap with the one in the message."),
    TARGET_NOT_FOLDER("SHARE-320", "The path is not a folder.",
            "Give the path of a folder."),
    TARGET_NOT_EMPTY("SHARE-321", "The folder to join into already has files in it.",
            "Join into an empty or new folder."),
    EXCLUDE_FILE_UNREADABLE("SHARE-322", "The file with exclude patterns cannot be read.",
            "Check the path given with `--exclude-file` and that your user can read the file."),
    EXCLUDE_PATTERN_INVALID("SHARE-323", "An exclude pattern cannot be used.",
            "Correct the pattern named in the message."),
    EXCLUDE_PATTERN_NOT_FOUND("SHARE-324", "The folder does not have this exclude pattern.",
            "See the folder's patterns with `nodefilesync folder exclude <name> list`."),
    PATH_NOT_FOUND("SHARE-325", "The path does not exist.",
            "Check the spelling of the path."),
    PATH_NOT_IN_FOLDER("SHARE-326", "The path is not inside a synced folder.",
            "See the synced folders with `nodefilesync folder list`."),
    FOLDER_BEING_REMOVED("SHARE-327", "The folder is being removed from this device.",
            "Finish it with `nodefilesync folder remove <name>`."),
    UNSAFE_TO_DELETE("SHARE-328", "The folder's files are not deleted, because the path is not safe to delete.",
            "Remove it with `--keep-files` and delete the files yourself."),
    UNSENT_CHANGES("SHARE-329", "The folder has changes the server does not have yet.",
            "Sync first, or keep the files with `--keep-files`. With `--force` those changes are lost."),
    FILES_NOT_ON_SERVER("SHARE-330", "The server does not have every file of this folder, so deleting would lose files.",
            "Sync first, or keep the files with `--keep-files`. With `--force` those files are lost."),
    LEAVE_NOT_FINISHED("SHARE-331", "The device could not finish leaving a share.",
            "Check that your user may write to the state folder. It is tried again at the next sync."),
    LOCAL_FOLDER_NOT_WRITABLE("SHARE-332", "NodeFileSync may not write to the folder on this device.",
            "Give your user write access to the folder and try again."),

    // 4xx: the background agent and its automatic start

    AGENT_ALREADY_RUNNING("AGENT-401", "The agent is already running on this device.",
            "Nothing is needed. To start it again, run `nodefilesync stop` first."),
    AGENT_NOT_ANSWERING("AGENT-402", "The agent runs but does not answer.",
            "Try again in a moment. If it stays, end the NodeFileSync process and start it again."),
    AGENT_DID_NOT_STOP("AGENT-403", "The agent was asked to stop but still runs.",
            "Wait a moment and look with `nodefilesync status`. If it stays, end the NodeFileSync process."),
    AUTOSTART_NO_JAR("AGENT-404", "NodeFileSync cannot find its own program file, so it cannot start automatically.",
            "Run `nodefilesync install` from the installed program (the jar), not from an IDE."),
    AUTOSTART_REFUSED("AGENT-405", "The system did not accept the automatic start.",
            "Read what the system answered in the message, correct it and run `nodefilesync install` again."),
    AUTOSTART_UNSUPPORTED("AGENT-406", "Automatic start works on Windows and Linux only.",
            "Start `nodefilesync run` yourself."),
    AUTOSTART_FAILED("AGENT-407", "The automatic start could not be set up or removed.",
            "Check that your user may write to the path in the message and try again."),
    PEER_PORT_UNAVAILABLE("AGENT-408", "The port for transfers between devices could not be opened.",
            "Set NODEFILESYNC_PEER_PORT to a free port and start the agent again. Until then this device still syncs, but other devices cannot download from it."),

    // 5xx: running and managing the server

    SERVER_ALREADY_RUNNING("SERVER-501", "A server is already running on this state folder.",
            "Nothing is needed. To start it again, stop the running one first."),
    CANNOT_LISTEN("SERVER-502", "The server cannot listen on the given address.",
            "Check that the address belongs to this machine and that no other program uses the port."),
    NO_OPEN_TOKEN("SERVER-503", "There is no open token with this id.",
            "See the open tokens with `admin token list`."),
    NO_SUCH_DEVICE("SERVER-504", "There is no enrolled device with this name or id.",
            "See the devices with `admin device list`."),
    PATH_NOT_FOLDER("SERVER-505", "The path for the share is not an existing folder.",
            "Create the folder, or correct the path."),
    PATH_IS_FILES_ROOT("SERVER-506", "The path for the share is the files volume itself.",
            "Choose a folder inside the files volume."),
    PATH_RESERVED("SERVER-507", "The path is reserved for NodeFileSync's temporary files.",
            "Choose another folder."),
    PATH_OVERLAPS_STATE("SERVER-508", "The path overlaps with the server's state folder.",
            "Choose a folder outside the state folder."),
    PATH_INSIDE_MOUNT("SERVER-509", "The path is inside another mounted volume.",
            "Use the root of that volume, or choose a folder in the files volume."),
    PATH_CONTAINS_MOUNT("SERVER-510", "The path contains another mounted volume.",
            "Choose a folder with no other volume mounted in it."),
    PATH_NOT_ON_VOLUME("SERVER-511", "The path is not on a mounted volume, so its files would be lost with the container.",
            "Choose a folder in the files volume, or mount a volume at the path."),
    PATH_OVERLAPS_SHARE("SERVER-512", "The path overlaps with the folder of another share.",
            "Choose a folder that is not inside, and does not contain, another share's folder."),
    PATH_NOT_WRITABLE("SERVER-513", "The server may not write to the path.",
            "Give the server's user write access to the folder."),
    MOVE_OVERLAPS_ITSELF("SERVER-514", "The new place of the share overlaps with its current place.",
            "Choose a folder that is not inside, and does not contain, the current one."),
    MOVE_TARGET_NOT_EMPTY("SERVER-515", "The new place of the share already has files in it.",
            "Choose an empty folder."),
    MOVE_NOT_ENOUGH_SPACE("SERVER-516", "The new place does not have enough free space for the share.",
            "Free space there or choose another disk."),
    MOVE_NOT_FINISHED("SERVER-517", "An earlier move of a share is not finished.",
            "Wait for it to end. If no move is running, start the server again so it can finish the earlier one."),
    MOVE_FAILED("SERVER-518", "The share could not be moved; it stays where it was.",
            "Correct what the message says and move it again. If it says an unfinished copy is left, start the server again first."),
    MOVE_KEPT_CHANGING("SERVER-519", "Files in the share kept changing while it was being moved; it stays where it was.",
            "Close the programs that write to the share's folder on the server and move it again."),
    MOVE_OLD_COPY_LEFT("SERVER-520", "The share was moved, but its old copy could not be removed.",
            "Start the server again; it then tries to remove the old copy again."),
    SHARE_LIST_UNREADABLE("SERVER-521", "The server cannot read its list of shares.",
            "Check that the server's user can read the state folder and that the disk is healthy."),
    SHARE_FOLDER_UNREADABLE("SERVER-522", "The server cannot read the share's folder.",
            "Put the folder back or connect its disk, and check that the server's user can read it. Nothing is deleted on devices meanwhile."),
    SHARE_KEPT_CHANGING("SERVER-523", "Devices kept changing the share while the server looked at its folder.",
            "Nothing is needed; the server looks again by itself."),
    SHARE_CHANGES_NOT_TAKEN("SERVER-524", "The server could not take in the changes made directly in the share's folder.",
            "Nothing is needed at first; the server tries again by itself. If it stays, check the free space and the server's log.");

    private final String id;
    private final String meaning;
    private final String whatToDo;

    ErrorCode(String id, String meaning, String whatToDo) {
        this.id = id;
        this.meaning = meaning;
        this.whatToDo = whatToDo;
    }

    /** The code shown to users, for example {@code SYNC-201}. */
    public String id() {
        return id;
    }

    /** What went wrong, in one sentence. */
    public String meaning() {
        return meaning;
    }

    /** What the user can do about it. */
    public String whatToDo() {
        return whatToDo;
    }

    /** The message with this code at its end, for example {@code cannot reach the server [SYNC-201]}. */
    public String in(String message) {
        return message + " [" + id + "]";
    }

    /** The error with this id, or empty when this version does not know it. */
    public static Optional<ErrorCode> of(String id) {
        return Arrays.stream(values()).filter(c -> c.id.equals(id)).findFirst();
    }

    /** The code the exception carries, or {@code fallback} when it carries none. */
    public static ErrorCode of(Throwable error, ErrorCode fallback) {
        return error instanceof CodedError coded ? coded.code() : fallback;
    }
}
