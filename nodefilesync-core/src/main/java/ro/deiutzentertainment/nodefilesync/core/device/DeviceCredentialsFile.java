package ro.deiutzentertainment.nodefilesync.core.device;

import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;

/** This device's id and secret on the server, kept in a file readable by its own user only. */
public final class DeviceCredentialsFile {

    /** Name of the credentials file in the client state folder. */
    public static final String FILE_NAME = "device-credentials.pb";

    private DeviceCredentialsFile() {
    }

    /** Writes the credentials atomically and limits the file to its owner (rw-------) where the filesystem allows. */
    public static void write(Path file, TDeviceCredentials credentials) throws IOException {
        AtomicFiles.writeAtomic(file, credentials.toByteArray());
        if (file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        }
    }

    /** The stored credentials, or empty if this device has not enrolled. */
    public static Optional<TDeviceCredentials> read(Path file) throws IOException {
        byte[] bytes = AtomicFiles.readOrEmpty(file);
        if (bytes.length == 0) {
            return Optional.empty();
        }
        return Optional.of(TDeviceCredentials.parseFrom(bytes));
    }
}
