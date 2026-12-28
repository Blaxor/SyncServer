package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateFileException;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.peer.TicketVerifier;
import ro.deiutzentertainment.nodefilesync.proto.TPeerTicket;
import ro.deiutzentertainment.nodefilesync.proto.TSignedTicket;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TicketSignerTest {

    @TempDir
    Path dir;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));

    @Test
    void anIssuedTicketNamesBothDevicesAndTheFolderAndLastsFifteenMinutes() throws Exception {
        TPeerTicket ticket = TPeerTicket.parseFrom(new TicketSigner(dir, clock).issue("laptop", "pc", "saves").getTicket());

        assertEquals(TPeerTicket.newBuilder().setRequesterId("laptop").setServingDeviceId("pc").setFolderId("saves")
                .setExpiresMillis(clock.instant().plus(Duration.ofMinutes(15)).toEpochMilli()).build(), ticket);
    }

    @Test
    void theServingDeviceAcceptsAnIssuedTicketUntilItExpires() {
        TicketSigner signer = new TicketSigner(dir, clock);
        TSignedTicket ticket = signer.issue("laptop", "pc", "saves");
        TicketVerifier verifier = new TicketVerifier(signer.publicKey(), "pc");

        assertEquals(Optional.empty(), verifier.refusal(ticket, "saves", clock.millis()));
        clock.advance(Duration.ofMinutes(15));
        assertEquals(ErrorCode.TICKET_EXPIRED,
                verifier.refusal(ticket, "saves", clock.millis()).orElseThrow().code());
    }

    @Test
    void theKeyStaysTheSameAfterARestart() {
        TicketSigner first = new TicketSigner(dir, clock);
        TSignedTicket ticket = first.issue("laptop", "pc", "saves");

        TicketSigner second = new TicketSigner(dir, clock);

        assertArrayEquals(first.publicKey(), second.publicKey());
        assertEquals(Optional.empty(),
                new TicketVerifier(second.publicKey(), "pc").refusal(ticket, "saves", clock.millis()));
    }

    @Test
    void theKeyFileIsReadableByItsOwnerOnly() throws Exception {
        assumeTrue(dir.getFileSystem().supportedFileAttributeViews().contains("posix"));
        new TicketSigner(dir, clock);
        assertEquals(PosixFilePermissions.fromString("rw-------"),
                Files.getPosixFilePermissions(dir.resolve(TicketSigner.FILE_NAME)));
    }

    @Test
    void aDamagedKeyFileIsReportedAndNotReplaced() throws Exception {
        Path file = dir.resolve(TicketSigner.FILE_NAME);
        Files.writeString(file, "damaged");

        assertThrows(StateFileException.class, () -> new TicketSigner(dir, clock));
        assertEquals("damaged", Files.readString(file));
    }
}
