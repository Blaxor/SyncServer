package ro.deiutzentertainment.nodefilesync.core.device;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Stored device credentials: persistence across restarts and handling of malformed content. */
class SyncthingLessonsDeviceCredentialsTest {

    @TempDir
    Path dir;

    @Test
    void storedCredentialsAreReadBackUnchangedByALaterRead() throws Exception {
        Path file = dir.resolve(DeviceCredentialsFile.FILE_NAME);
        TDeviceCredentials credentials = TDeviceCredentials.newBuilder()
                .setServerAddress("100.64.0.1:7000").setDeviceId("dev-1").setDeviceSecret("secret").build();
        DeviceCredentialsFile.write(file, credentials);
        byte[] before = Files.readAllBytes(file);

        assertEquals(credentials, DeviceCredentialsFile.read(file).orElseThrow());
        assertEquals(credentials, DeviceCredentialsFile.read(file).orElseThrow());
        assertArrayEquals(before, Files.readAllBytes(file));
    }

    @Test
    void aMissingOrEmptyFileMeansNotEnrolled() throws Exception {
        Path file = dir.resolve(DeviceCredentialsFile.FILE_NAME);
        assertTrue(DeviceCredentialsFile.read(file).isEmpty());
        Files.write(file, new byte[0]);
        assertTrue(DeviceCredentialsFile.read(file).isEmpty());
    }

    @Test
    void aMalformedFileIsAnIoErrorAndStaysUntouched() throws Exception {
        Path file = dir.resolve(DeviceCredentialsFile.FILE_NAME);
        byte[] malformed = new byte[]{0x0A, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x7F, 1};
        Files.write(file, malformed);

        assertThrows(IOException.class, () -> DeviceCredentialsFile.read(file));
        assertArrayEquals(malformed, Files.readAllBytes(file));
    }

    @Test
    void aVeryLongOrOddDeviceIdRoundTrips() throws Exception {
        Path file = dir.resolve(DeviceCredentialsFile.FILE_NAME);
        String odd = "x".repeat(5000) + " é#";
        DeviceCredentialsFile.write(file, TDeviceCredentials.newBuilder().setDeviceId(odd).setDeviceSecret("s").build());
        assertEquals(odd, DeviceCredentialsFile.read(file).orElseThrow().getDeviceId());
    }
}
