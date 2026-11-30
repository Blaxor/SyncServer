package ro.deiutzentertainment.nodefilesync.proto;

import com.google.protobuf.Descriptors;
import com.google.protobuf.GeneratedMessageV3;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression check for NFILESYNC-3 (Protobuf code generation in Maven).
 *
 * Confirms that `mvn test` alone (no buf, no generate.ps1) produces the expected generated
 * classes, in the expected package, one class per message/enum (java_multiple_files), and that
 * the Maven wiring (pom.xml, removed buf codegen files, nodefilesync-core's dependency) matches
 * the Jira scope.
 */
class ProtobufCodegenTest {

    private static final String PROTO_PACKAGE = "ro.deiutzentertainment.nodefilesync.proto";
    private static final Path MODULE_ROOT = Paths.get("").toAbsolutePath();
    private static final Path REPO_ROOT = MODULE_ROOT.getParent();

    // --- generated classes exist, in the right package, with java_multiple_files (no outer wrapper class) ---

    @Test
    void requestResponseDataClassesAreGenerated() {
        TRequestChunkData request = TRequestChunkData.newBuilder()
                .setMetadataId("m1")
                .setFileId("f1")
                .setChunkId("c1")
                .build();
        assertEquals("m1", request.getMetadataId());
        assertEquals("f1", request.getFileId());
        assertEquals("c1", request.getChunkId());

        TResponseChunkData response = TResponseChunkData.newBuilder()
                .setMetadata(request)
                .build();
        assertEquals(request, response.getMetadata());
    }

    @Test
    void enumerationClassIsGenerated() {
        assertEquals(0, EOperationType.E_OPERATION_TYPE_UNSPECIFIED.getNumber());
        assertEquals(1, EOperationType.E_OPERATION_TYPE_READ_CHUNK.getNumber());
        assertEquals(2, EOperationType.E_OPERATION_TYPE_WRITE_CHUNK.getNumber());
        assertEquals(3, EOperationType.E_OPERATION_TYPE_GET_AVAILABLE_DATA.getNumber());
    }

    @Test
    void fileMetadataClassesAreGenerated() {
        TFileChunkMetadata chunk = TFileChunkMetadata.newBuilder()
                .setId("chunk-1")
                .build();
        TFileMetadata file = TFileMetadata.newBuilder()
                .setId("file-1")
                .setFolderPath("test/")
                .setNameWithExtension("file.txt")
                .addChunks(chunk)
                .build();
        TMetadata metadata = TMetadata.newBuilder()
                .setId("meta-1")
                .setVersion(7L)
                .addFiles(file)
                .build();

        assertEquals("meta-1", metadata.getId());
        assertEquals(7L, metadata.getVersion());
        assertEquals(1, metadata.getFilesCount());
        assertEquals("file-1", metadata.getFiles(0).getId());
        assertEquals(1, metadata.getFiles(0).getChunksCount());
        assertEquals("chunk-1", metadata.getFiles(0).getChunks(0).getId());

        assertEquals(0, ELocalStatus.E_LOCAL_STATUS_UNSPECIFIED.getNumber());
        assertEquals(1, ELocalStatus.E_LOCAL_STATUS_UP_TO_DATE.getNumber());
        assertEquals(2, ELocalStatus.E_LOCAL_STATUS_SYNC_FAILURE.getNumber());
    }

    @Test
    void modelStorageClassResolvesCrossFileImport() {
        TMetadata metadata = TMetadata.newBuilder().setId("meta-1").build();
        TLocalStatus status = TLocalStatus.newBuilder()
                .setPath("/tmp/game/test/file.txt")
                .setMetadata(metadata)
                .setLastKnownStatus(ELocalStatus.E_LOCAL_STATUS_UP_TO_DATE)
                .build();
        assertEquals("/tmp/game/test/file.txt", status.getPath());
        assertEquals(metadata, status.getMetadata());
        assertEquals(ELocalStatus.E_LOCAL_STATUS_UP_TO_DATE, status.getLastKnownStatus());
    }

    @Test
    void generatedMessagesLiveDirectlyInTheConfiguredPackageNotAnOuterWrapperClass() {
        // java_multiple_files=true means each type is its own top-level class in java_package,
        // not nested inside an Outer class named after the .proto file.
        for (Class<? extends GeneratedMessageV3> type : new Class[] {
                TRequestChunkData.class, TResponseChunkData.class,
                TMetadata.class, TFileMetadata.class, TFileChunkMetadata.class,
                TLocalStatus.class
        }) {
            assertEquals(PROTO_PACKAGE, type.getPackageName(),
                    type.getSimpleName() + " must live in " + PROTO_PACKAGE);
            assertEquals(type.getSimpleName(), type.getCanonicalName().substring(PROTO_PACKAGE.length() + 1),
                    type.getSimpleName() + " must be a top-level class, not nested in an outer wrapper");
        }
    }

    @Test
    void protoDescriptorsReportTheConfiguredJavaPackageOption() {
        Descriptors.FileDescriptor descriptor = TMetadata.getDescriptor().getFile();
        assertEquals(PROTO_PACKAGE, descriptor.getOptions().getJavaPackage());
        assertTrue(descriptor.getOptions().getJavaMultipleFiles());
    }

    // --- Maven-only codegen wiring: no buf codegen left, protoc wired to protobuf-java's version ---

    @Test
    void bufCodegenFilesAreRemovedButLintConfigStays() {
        assertFalse(Files.exists(MODULE_ROOT.resolve("generate.ps1")),
                "generate.ps1 must be removed (Maven generates the classes now)");
        assertFalse(Files.exists(MODULE_ROOT.resolve("schema/buf.gen.yaml")),
                "buf.gen.yaml must be removed (Maven generates the classes now)");
        assertTrue(Files.exists(MODULE_ROOT.resolve("schema/buf.yaml")),
                "buf.yaml must stay for linting");
    }

    @Test
    void protoPomWiresProtobufMavenPluginWithMatchingProtocVersion() throws IOException {
        String protoPom = Files.readString(MODULE_ROOT.resolve("pom.xml"));
        assertTrue(protoPom.contains("<artifactId>protobuf-maven-plugin</artifactId>"),
                "nodefilesync-proto must use protobuf-maven-plugin");
        assertTrue(protoPom.contains("com.google.protobuf:protoc:${protobuf.version}"),
                "protoc artifact must track the protobuf-java version property");

        String rootPom = Files.readString(REPO_ROOT.resolve("pom.xml"));
        assertTrue(rootPom.contains("<protobuf.version>"),
                "protobuf.version must be managed in the root pom");
    }

    @Test
    void coreModuleDependsOnProtoModule() throws IOException {
        String corePom = Files.readString(REPO_ROOT.resolve("nodefilesync-core/pom.xml"));
        int depIndex = corePom.indexOf("<artifactId>nodefilesync-proto</artifactId>");
        assertTrue(depIndex >= 0, "nodefilesync-core must depend on nodefilesync-proto");
    }
}
