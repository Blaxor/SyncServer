package ro.deiutzentertainment.nodefilesync.proto;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Structural regression check for NFILESYNC-2 (Maven multi-module layout and rename).
 * This runs from {@code nodefilesync-core}'s sibling module, which has no production
 * sources yet, so it stays runnable via {@code mvn test} even while nodefilesync-core
 * does not fully compile (compilation is fixed in NFILESYNC-3/-4). It only checks the
 * module layout, naming and pom structure described in the Jira scope, not behaviour.
 */
class ModuleLayoutStructureTest {

    // This module lives at <repoRoot>/nodefilesync-proto, so its pom's parent dir is the repo root.
    private static final Path REPO_ROOT = Paths.get("").toAbsolutePath().getParent();

    @Test
    void rootPomDeclaresParentCoordinatesAndModules() throws IOException {
        String rootPom = readFile(REPO_ROOT.resolve("pom.xml"));
        assertTrue(rootPom.contains("<artifactId>nodefilesync-parent</artifactId>"),
                "root pom must have artifactId nodefilesync-parent");
        assertTrue(rootPom.contains("<groupId>ro.deiutzentertainment.nodefilesync</groupId>"),
                "root pom must have groupId ro.deiutzentertainment.nodefilesync");
        assertTrue(rootPom.contains("<module>nodefilesync-core</module>"),
                "root pom must declare the nodefilesync-core module");
        assertTrue(rootPom.contains("<module>nodefilesync-proto</module>"),
                "root pom must declare the nodefilesync-proto module");
        assertTrue(rootPom.contains("<maven.compiler.release>25</maven.compiler.release>"),
                "root pom must build on Java 25");
    }

    @Test
    void coreModuleExistsRenamedAndFileHandlerDoesNot() {
        assertTrue(Files.isDirectory(REPO_ROOT.resolve("nodefilesync-core")),
                "nodefilesync-core module directory must exist");
        assertFalse(Files.exists(REPO_ROOT.resolve("FileHandler")),
                "the old FileHandler module directory must be gone");
    }

    @Test
    void protoModuleExistsRenamedAndDataSchemaDefinitionDoesNot() {
        assertTrue(Files.isDirectory(REPO_ROOT.resolve("nodefilesync-proto")),
                "nodefilesync-proto module directory must exist");
        assertFalse(Files.exists(REPO_ROOT.resolve("data-schema-definition")),
                "the old data-schema-definition directory must be gone");
    }

    @Test
    void coreModulePomHasExpectedArtifactIdAndParent() throws IOException {
        String corePom = readFile(REPO_ROOT.resolve("nodefilesync-core/pom.xml"));
        assertTrue(corePom.contains("<artifactId>nodefilesync-core</artifactId>"));
        assertTrue(corePom.contains("<artifactId>nodefilesync-parent</artifactId>"));
    }

    @Test
    void protoModulePomHasExpectedArtifactIdAndParent() throws IOException {
        String protoPom = readFile(REPO_ROOT.resolve("nodefilesync-proto/pom.xml"));
        assertTrue(protoPom.contains("<artifactId>nodefilesync-proto</artifactId>"));
        assertTrue(protoPom.contains("<artifactId>nodefilesync-parent</artifactId>"));
    }

    @Test
    void coreSourcesUseTheNewPackage() throws IOException {
        Path corePackageRoot = REPO_ROOT.resolve(
                "nodefilesync-core/src/main/java/ro/deiutzentertainment/nodefilesync/core");
        assertTrue(Files.isDirectory(corePackageRoot),
                "moved sources must live under the ro.deiutzentertainment.nodefilesync.core package");
    }

    @Test
    void ideaHasNoStaleLegacyModuleEntries() throws IOException {
        Path ideaDir = REPO_ROOT.resolve(".idea");
        List<String> staleNames = List.of("SyncGameClient", "SyncGameServer", "GUIClient");
        try (Stream<Path> files = Files.walk(ideaDir)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String fileName = file.getFileName().toString();
                if (fileName.equals("workspace.xml") || fileName.equals(".gitignore")) {
                    // workspace.xml is a local, gitignored IDE file; not part of this task's scope.
                    continue;
                }
                String content = readFile(file);
                for (String stale : staleNames) {
                    assertFalse(content.contains(stale),
                            fileName + " must not reference stale module " + stale);
                }
            }
        }
        assertFalse(Files.exists(REPO_ROOT.resolve("SyncServer.iml")),
                "SyncServer.iml must be renamed");
    }

    @Test
    void noFileHandlerOrSyncGameReferencesOutsideDocs() throws IOException {
        List<String> staleTerms = List.of("FileHandler", "SyncGame");
        try (Stream<Path> files = Files.walk(REPO_ROOT)) {
            for (Path file : files
                    .filter(Files::isRegularFile)
                    .filter(ModuleLayoutStructureTest::isScannable)
                    .toList()) {
                String content;
                try {
                    content = readFile(file);
                } catch (IOException e) {
                    continue; // binary/unreadable file, skip
                }
                for (String stale : staleTerms) {
                    assertFalse(content.contains(stale),
                            REPO_ROOT.relativize(file) + " must not reference " + stale);
                }
            }
        }
    }

    private static boolean isScannable(Path file) {
        String path = file.toString().replace('\\', '/');
        if (path.contains("/.git/")) return false;
        if (path.contains("/docs/")) return false;
        if (path.contains("/target/")) return false;
        if (path.contains("/.idea/workspace.xml")) return false;
        // This test file itself must name the stale terms it checks for.
        if (path.endsWith("ModuleLayoutStructureTest.java")) return false;
        return true;
    }

    private static String readFile(Path path) throws IOException {
        assertEquals(true, Files.exists(path), path + " must exist");
        return Files.readString(path);
    }
}
