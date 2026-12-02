package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderMarkerFileTest {

    @TempDir
    Path tempDir;

    @Test
    void writeThenReadRoundTrips() throws IOException {
        FolderMarkerFile.write(tempDir, "folder-id-123");
        Optional<String> read = FolderMarkerFile.read(tempDir);
        assertTrue(read.isPresent());
        assertEquals("folder-id-123", read.get());
    }

    @Test
    void readOfMissingMarkerIsEmpty() throws IOException {
        assertEquals(Optional.empty(), FolderMarkerFile.read(tempDir));
    }

    @Test
    void markerPathIsRecognisedByName() {
        assertTrue(FolderMarkerFile.isMarkerPath(FolderMarkerFile.FILE_NAME));
        assertFalse(FolderMarkerFile.isMarkerPath("not-the-marker.txt"));
    }
}
