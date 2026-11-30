package ro.deiutzentertainment.nodefilesync.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression check for NFILESYNC-4 (Remove broken and legacy core code).
 * Verifies the broken/legacy classes named in scope are actually gone, that nothing in the
 * repo still references the Cloud library, its package or the JitPack repository, and that
 * the deleted classes' actual compilation is exercised by the reactor build itself: this
 * module only builds, and this test only runs, once nodefilesync-core compiles cleanly.
 */
class LegacyCleanupTest {

    // This module lives at <repoRoot>/nodefilesync-core, so its pom's parent dir is the repo root.
    private static final Path REPO_ROOT = Paths.get("").toAbsolutePath().getParent();
    private static final Path CORE_MAIN = REPO_ROOT.resolve(
            "nodefilesync-core/src/main/java/ro/deiutzentertainment/nodefilesync/core");

    @Test
    void mainEntryPointIsGone() {
        assertFalse(Files.exists(CORE_MAIN.resolve("Main.java")),
                "Main.java (the broken scratch entry point) must be deleted");
    }

    @Test
    void handWrittenMetadataRecordsAreGone() {
        assertFalse(Files.exists(CORE_MAIN.resolve("objects")),
                "the objects package (TMetadata/TFileMetadata/TFileChunkMetadata) must be deleted; "
                        + "the generated protobuf types replace it");
    }

    @Test
    void legacyNetworkPeerCodeIsGone() {
        assertFalse(Files.exists(CORE_MAIN.resolve("network")),
                "the network package (Connection, ConnectionInterface, ReadChunkCallBack, "
                        + "the network exceptions) must be deleted; gRPC replaces it");
    }

    @Test
    void remainingOutOfScopeClassesAreUntouched() {
        assertTrue(Files.exists(CORE_MAIN.resolve("datastorage/ApplicationDataHelper.java")),
                "ApplicationDataHelper is not in this task's deletion list");
        assertTrue(Files.exists(CORE_MAIN.resolve("datastorage/DataFileType.java")),
                "DataFileType is not in this task's deletion list");
        assertTrue(Files.exists(CORE_MAIN.resolve("datastorage/model/LocalDataModel.java")),
                "LocalDataModel is not in this task's deletion list");
        assertTrue(Files.exists(CORE_MAIN.resolve("file/LocalFileStatusManager.java")),
                "LocalFileStatusManager is not in this task's deletion list");
    }

    @Test
    void corePomHasNoCloudDependency() throws IOException {
        String corePom = readFile(REPO_ROOT.resolve("nodefilesync-core/pom.xml"));
        assertFalse(corePom.contains("com.github.Blaxor"),
                "nodefilesync-core/pom.xml must not depend on com.github.Blaxor:Cloud");
        assertFalse(corePom.contains(">Cloud<"),
                "nodefilesync-core/pom.xml must not declare the Cloud artifact");
    }

    @Test
    void rootPomHasNoJitPackRepository() throws IOException {
        String rootPom = readFile(REPO_ROOT.resolve("pom.xml"));
        assertFalse(rootPom.toLowerCase().contains("jitpack"),
                "root pom.xml must not declare the JitPack repository");
    }

    @Test
    void noSourceOrBuildFileReferencesTheCloudLibraryPackage() throws IOException {
        // The real Cloud library package, as actually imported in the deleted code
        // (ro.deiutzblaxo.cloud) -- verified against the Jira text's ro.deiutzblaxo.cloud.
        String staleTerm = "deiutzblaxo";
        try (Stream<Path> files = Files.walk(REPO_ROOT)) {
            for (Path file : files
                    .filter(Files::isRegularFile)
                    .filter(LegacyCleanupTest::isScannable)
                    .toList()) {
                String content;
                try {
                    content = readFile(file);
                } catch (IOException e) {
                    continue; // binary/unreadable file, skip
                }
                assertFalse(content.contains(staleTerm),
                        REPO_ROOT.relativize(file) + " must not reference " + staleTerm);
            }
        }
    }

    private static boolean isScannable(Path file) {
        String path = file.toString().replace('\\', '/');
        if (path.contains("/.git/")) return false;
        if (path.contains("/target/")) return false;
        if (path.contains("/docs/")) return false;
        if (path.contains("/.idea/")) return false;
        if (path.endsWith("LegacyCleanupTest.java")) return false; // names the stale term itself
        return true;
    }

    private static String readFile(Path path) throws IOException {
        assertTrue(Files.exists(path), path + " must exist");
        return Files.readString(path);
    }
}
