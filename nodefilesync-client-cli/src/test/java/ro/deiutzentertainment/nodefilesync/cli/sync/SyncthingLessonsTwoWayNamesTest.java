package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;

import java.nio.file.Files;
import java.text.Normalizer;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsTwoWayNamesTest extends SyncDevicesTestBase {

    @Test
    void aNameClashByCaseNamesBothNamesAndOtherFilesStillSync() throws Exception {
        write(pc.file("DSC03540.JPG"), "pc photo", now() - 60_000);
        write(pc.file("other.txt"), "other", now() - 60_000);
        pc.sync();
        write(laptop.file("DSC03540.jpg"), "laptop photo", now() - 60_000);

        FolderSync.Outcome o = laptop.sync();

        RefusedEntry r = o.notTaken().getFirst();
        assertEquals("DSC03540.JPG", r.relativePath());
        assertTrue(r.reason().contains("DSC03540.jpg"), r.reason());
        assertEquals("other", laptop.read("other.txt"));
        assertEquals("laptop photo", laptop.read("DSC03540.jpg"));
    }

    @Test
    void aNameClashByExtensionCaseLeavesBothFilesAloneAndSyncStaysQuiet() throws Exception {
        write(pc.file("report.PDF"), "pc", now() - 60_000);
        pc.sync();
        write(laptop.file("report.pdf"), "laptop", now() - 60_000);

        FolderSync.Outcome first = laptop.sync();
        FolderSync.Outcome second = laptop.sync();

        assertEquals(1, first.notTaken().size());
        assertEquals(1, second.notTaken().size());
        assertEquals("laptop", laptop.read("report.pdf"));
        assertEquals("pc", Files.readString(onServer("report.PDF")));
    }

    @Test
    void aNewerLocalFileWhoseNameDiffersOnlyByUnicodeFormIsKeptAndNothingIsReportedAsAClash() throws Exception {
        String composed = Normalizer.normalize("café.txt", Normalizer.Form.NFC);
        String decomposed = Normalizer.normalize("café.txt", Normalizer.Form.NFD);
        write(pc.file(composed), "pc", now() - 120_000);
        pc.sync();
        write(laptop.file(decomposed), "laptop", now() - 60_000);

        FolderSync.Outcome o = laptop.sync();

        assertEquals("laptop", laptop.read(decomposed));
        assertEquals(1, laptop.names().size(), laptop.names().toString());
        assertEquals(0, o.notTaken().size(), o.toString());
    }

    @Test
    void receivingAFileWhoseLocalNameDiffersOnlyByUnicodeFormReplacesThatFile() throws Exception {
        String composed = Normalizer.normalize("café.txt", Normalizer.Form.NFC);
        String decomposed = Normalizer.normalize("café.txt", Normalizer.Form.NFD);
        write(laptop.file(decomposed), "laptop", now() - 120_000);
        write(pc.file(composed), "pc", now() - 60_000);
        pc.sync();

        laptop.sync();

        assertEquals(1, laptop.names().size(), laptop.names().toString());
        assertEquals("pc", laptop.read(decomposed));
    }

    @Test
    void aDeletionReachesAFileStoredUnderTheDecomposedForm() throws Exception {
        String composed = Normalizer.normalize("café.txt", Normalizer.Form.NFC);
        String decomposed = Normalizer.normalize("café.txt", Normalizer.Form.NFD);
        Files.writeString(pc.file(".nodefilesync-folder-id"), FOLDER_ID);
        Files.writeString(laptop.file(".nodefilesync-folder-id"), FOLDER_ID);
        write(pc.file(composed), "same", now() - 60_000);
        pc.sync();
        laptop.sync();
        Files.move(laptop.file(composed), laptop.file(decomposed));
        Files.delete(pc.file(composed));
        pc.sync();

        laptop.sync();

        assertTrue(laptop.names().stream().noneMatch(n -> n.startsWith("caf")), laptop.names().toString());
    }

    @Test
    void aReceivedFileGoesIntoAFolderStoredUnderTheDecomposedForm() throws Exception {
        String composed = Normalizer.normalize("café", Normalizer.Form.NFC);
        String decomposed = Normalizer.normalize("café", Normalizer.Form.NFD);
        Files.createDirectories(laptop.file(decomposed));
        write(laptop.file(decomposed + "/old.txt"), "old", now() - 120_000);
        write(pc.file(composed + "/new.txt"), "new", now() - 60_000);
        pc.sync();

        laptop.sync();

        assertEquals("new", laptop.read(decomposed + "/new.txt"));
        assertEquals(3, laptop.names().size(), laptop.names().toString());
    }

    @Test
    void aFolderFromTheServerReplacesAFileStoredUnderTheDecomposedForm() throws Exception {
        String composed = Normalizer.normalize("café", Normalizer.Form.NFC);
        String decomposed = Normalizer.normalize("café", Normalizer.Form.NFD);
        Files.writeString(pc.file(".nodefilesync-folder-id"), FOLDER_ID);
        Files.writeString(laptop.file(".nodefilesync-folder-id"), FOLDER_ID);
        write(pc.file(composed), "file", now() - 120_000);
        pc.sync();
        laptop.sync();
        Files.move(laptop.file(composed), laptop.file(decomposed));
        Files.delete(pc.file(composed));
        write(pc.file(composed + "/inside.txt"), "inside", now() - 60_000);
        pc.sync();

        laptop.sync();
        laptop.sync();

        assertEquals("inside", laptop.read(composed + "/inside.txt"));
        assertEquals(2, laptop.names().stream().filter(n -> n.startsWith("caf")).count(), laptop.names().toString());
    }
}
