package ro.deiutzentertainment.nodefilesync.server.cli;

import picocli.CommandLine.Option;

import java.nio.file.Path;

/** Where the server keeps its state and files. Defaults come from the container's environment. */
public final class StateOptions {

    @Option(names = "--state", paramLabel = "<dir>", defaultValue = "${env:NODEFILESYNC_STATE:-/state}",
            description = "server state folder (default: ${DEFAULT-VALUE})")
    Path state;

    @Option(names = "--files", paramLabel = "<root>", defaultValue = "${env:NODEFILESYNC_FILES:-/files}",
            description = "folder that holds the shares (default: ${DEFAULT-VALUE})")
    Path files;

    public Path state() {
        return state.toAbsolutePath().normalize();
    }

    public Path files() {
        return files.toAbsolutePath().normalize();
    }
}
