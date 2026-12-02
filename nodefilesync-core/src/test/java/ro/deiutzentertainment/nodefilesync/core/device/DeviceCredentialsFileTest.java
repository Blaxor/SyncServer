package ro.deiutzentertainment.nodefilesync.core.device;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class DeviceCredentialsFileTest {

    @TempDir
    Path dir;

    private static final TDeviceCredentials CREDS = TDeviceCredentials.newBuilder()
            .setServerAddress("server:7443").setDeviceId("id-1").setDeviceSecret("s3cret").build();

    @Test
    void writesAndReadsBack() throws Exception {
        Path file = dir.resolve("credentials.pb");
        DeviceCredentialsFile.write(file, CREDS);
        assertEquals(Optional.of(CREDS), DeviceCredentialsFile.read(file));
    }

    @Test
    void aMissingFileMeansNotEnrolled() throws Exception {
        assertTrue(DeviceCredentialsFile.read(dir.resolve("credentials.pb")).isEmpty());
    }

    @Test
    void theFileIsReadableByItsOwnerOnly() throws Exception {
        assumeTrue(dir.getFileSystem().supportedFileAttributeViews().contains("posix"));
        Path file = dir.resolve("credentials.pb");
        DeviceCredentialsFile.write(file, CREDS);
        Set<PosixFilePermission> perms = Files.getPosixFilePermissions(file);
        assertEquals(PosixFilePermissions.fromString("rw-------"), perms);
    }

    @Test
    void rewritingKeepsTheFileOwnerOnly() throws Exception {
        assumeTrue(dir.getFileSystem().supportedFileAttributeViews().contains("posix"));
        Path file = dir.resolve("credentials.pb");
        Files.writeString(file, "old");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        DeviceCredentialsFile.write(file, CREDS);
        assertEquals(PosixFilePermissions.fromString("rw-------"), Files.getPosixFilePermissions(file));
    }
}
