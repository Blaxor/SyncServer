package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.ShareRetired;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;

import java.nio.file.Files;
import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The device decides what a server error means by its code, never by the text or, when there is a code, the status. */
class ServerErrorCodesTest extends SyncDevicesTestBase {

    private static final String ADDRESS = "host:7443";

    /** Makes every call of the device fail with the given error. */
    private static void answerWith(Device d, StatusRuntimeException error) {
        answerWith(d, null, error);
    }

    /** Makes the device's calls of one method fail with the given error; null means every method. */
    private static void answerWith(Device d, MethodDescriptor<?, ?> failingMethod, StatusRuntimeException error) {
        ClientInterceptor failing = new ClientInterceptor() {
            @Override
            public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                         Channel next) {
                if (failingMethod == null || failingMethod.equals(method)) {
                    throw error;
                }
                return next.newCall(method, options);
            }
        };
        d.sync = new FolderSync(ClientInterceptors.intercept(d.channel, failing), d.credentials, d.state,
                Clock.systemUTC(), p -> Long.MAX_VALUE);
    }

    @Test
    void theCodeOfTheServerWinsOverTheStatus() {
        StatusRuntimeException moving = RemoteError.of(Status.UNAVAILABLE, ErrorCode.SHARE_BEING_MOVED, "please wait");

        assertEquals(ErrorCode.SHARE_BEING_MOVED, SyncRunner.code(moving));
        String message = SyncRunner.describe(moving, ADDRESS);
        assertFalse(message.contains("cannot reach"), message);
        assertTrue(message.contains("please wait"), message);
        assertTrue(message.endsWith(" [SHARE-305]"), message);
    }

    @Test
    void anErrorWithoutACodeGetsOneByItsStatus() {
        assertEquals(ErrorCode.SERVER_UNREACHABLE, SyncRunner.code(Status.UNAVAILABLE.asRuntimeException()));
        assertEquals(ErrorCode.SERVER_UNREACHABLE, SyncRunner.code(Status.DEADLINE_EXCEEDED.asRuntimeException()));
        assertEquals(ErrorCode.SERVER_DISK_FULL, SyncRunner.code(Status.RESOURCE_EXHAUSTED.asRuntimeException()));
        assertEquals(ErrorCode.DEVICE_REFUSED, SyncRunner.code(Status.UNAUTHENTICATED.asRuntimeException()));
        assertEquals(ErrorCode.SERVER_ERROR, SyncRunner.code(Status.INTERNAL.asRuntimeException()));
    }

    @Test
    void everyServerErrorIsShownWithExactlyItsOwnCode() {
        for (ErrorCode code : ErrorCode.values()) {
            String message = SyncRunner.describe(RemoteError.of(Status.FAILED_PRECONDITION, code, "why"), ADDRESS);
            assertTrue(message.endsWith(" [" + code.id() + "]"), message);
            assertEquals(message.indexOf('['), message.lastIndexOf('['), message);
        }
    }

    @Test
    void anEndedShareIsRecognizedWhateverTheServerWrites() {
        answerWith(pc, RemoteError.of(Status.FAILED_PRECONDITION, ErrorCode.SHARE_ENDED, "other words"));

        assertThrows(FolderSync.ShareEndedException.class, () -> pc.sync());
        assertThrows(FolderSync.ShareEndedException.class, () -> pc.sync.serverVersion(FOLDER_ID));
        assertThrows(FolderSync.ShareEndedException.class, () -> pc.sync.manifest(FOLDER_ID));
    }

    @Test
    void aStoppedShareIsRecognizedWhateverTheServerWrites() {
        answerWith(pc, RemoteError.of(Status.FAILED_PRECONDITION, ErrorCode.SHARE_STOPPED, "other words"));

        FolderSync.SyncException e = assertThrows(FolderSync.SyncException.class, () -> pc.sync());
        assertEquals(ErrorCode.SHARE_STOPPED, e.code());
    }

    @Test
    void aPieceMissingOnTheServerLeavesTheFileForALaterSync() throws Exception {
        write(pc.file("a.txt"), "hello", now());
        pc.sync();
        answerWith(laptop, SyncServiceGrpc.getDownloadChunkMethod(),
                RemoteError.of(Status.NOT_FOUND, ErrorCode.CHUNK_NOT_ON_SERVER, "other words"));

        assertTrue(laptop.sync().serverCopyIncomplete());
        assertFalse(Files.exists(laptop.file("a.txt")));
    }

    @Test
    void aShareThatDisappearsDuringADownloadStopsTheSync() throws Exception {
        write(pc.file("a.txt"), "hello", now());
        pc.sync();
        answerWith(laptop, SyncServiceGrpc.getDownloadChunkMethod(),
                RemoteError.of(Status.NOT_FOUND, ErrorCode.SHARE_NOT_FOUND, "other words"));

        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> laptop.sync());
        assertEquals(ErrorCode.SHARE_NOT_FOUND, SyncRunner.code(e));
    }

    @Test
    void aShareTheServerDoesNotKnowIsReportedWithItsCode() {
        answerWith(pc, RemoteError.of(Status.NOT_FOUND, ErrorCode.SHARE_NOT_FOUND, "other words"));

        assertEquals(ErrorCode.SHARE_NOT_FOUND,
                assertThrows(FolderSync.SyncException.class, () -> pc.sync.manifest(FOLDER_ID)).code());
        assertEquals(ErrorCode.SHARE_NOT_FOUND,
                assertThrows(FolderSync.SyncException.class, () -> pc.sync.serverVersion(FOLDER_ID)).code());
    }

    @Test
    void theTextAloneDoesNotEndAShare() {
        answerWith(pc, RemoteError.of(Status.FAILED_PRECONDITION, ErrorCode.SERVER_ERROR,
                ShareRetired.DESCRIPTION));

        assertThrows(StatusRuntimeException.class, () -> pc.sync());
    }
}
