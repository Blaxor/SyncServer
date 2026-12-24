package ro.deiutzentertainment.nodefilesync.core.peer;

import com.google.protobuf.ByteString;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.proto.TPeerTicket;
import ro.deiutzentertainment.nodefilesync.proto.TSignedTicket;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TicketVerifierTest {

    private static final long EXPIRES = 1_000_000;
    private static final long IN_TIME = EXPIRES - 1;
    private static final TPeerTicket TICKET = TPeerTicket.newBuilder().setRequesterId("laptop")
            .setServingDeviceId("pc").setFolderId("saves").setExpiresMillis(EXPIRES).build();

    private KeyPair serverKey;
    private TicketVerifier verifier;

    @BeforeEach
    void setUp() throws Exception {
        serverKey = newKey();
        verifier = new TicketVerifier(serverKey.getPublic().getEncoded(), "pc");
    }

    private static KeyPair newKey() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static TSignedTicket sign(byte[] ticket, KeyPair key) throws Exception {
        Signature signature = Signature.getInstance("Ed25519");
        signature.initSign(key.getPrivate());
        signature.update(ticket);
        return TSignedTicket.newBuilder().setTicket(ByteString.copyFrom(ticket))
                .setSignature(ByteString.copyFrom(signature.sign())).build();
    }

    private Optional<ErrorCode> check(TSignedTicket signed, String folderId, long serverTimeMillis) {
        return verifier.refusal(signed, folderId, serverTimeMillis).map(Refusal::code);
    }

    @Test
    void aTicketForThisDeviceAndFolderIsAccepted() throws Exception {
        assertEquals(Optional.empty(), check(sign(TICKET.toByteArray(), serverKey), "saves", IN_TIME));
    }

    @Test
    void aMissingTicketIsRefused() {
        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED),
                check(TSignedTicket.getDefaultInstance(), "saves", IN_TIME));
    }

    @Test
    void aTicketStopsWorkingAtItsExpiryTime() throws Exception {
        assertEquals(Optional.of(ErrorCode.TICKET_EXPIRED),
                check(sign(TICKET.toByteArray(), serverKey), "saves", EXPIRES));
    }

    @Test
    void aTicketForAnotherFolderIsRefused() throws Exception {
        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED),
                check(sign(TICKET.toByteArray(), serverKey), "photos", IN_TIME));
    }

    @Test
    void aTicketForAnotherServingDeviceIsRefused() throws Exception {
        TPeerTicket forNas = TICKET.toBuilder().setServingDeviceId("nas").build();
        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED),
                check(sign(forNas.toByteArray(), serverKey), "saves", IN_TIME));
    }

    @Test
    void aTicketSignedWithAnotherKeyIsRefused() throws Exception {
        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED),
                check(sign(TICKET.toByteArray(), newKey()), "saves", IN_TIME));
    }

    @Test
    void aTicketChangedAfterSigningIsRefused() throws Exception {
        TSignedTicket changed = sign(TICKET.toByteArray(), serverKey).toBuilder()
                .setTicket(TICKET.toBuilder().setExpiresMillis(EXPIRES * 2).build().toByteString()).build();
        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED), check(changed, "saves", IN_TIME));
    }

    @Test
    void aSignatureOfTheWrongLengthIsRefused() throws Exception {
        TSignedTicket cut = sign(TICKET.toByteArray(), serverKey).toBuilder()
                .setSignature(ByteString.copyFromUtf8("short")).build();
        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED), check(cut, "saves", IN_TIME));
    }

    @Test
    void signedBytesThatAreNotATicketAreRefused() throws Exception {
        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED),
                check(sign(new byte[]{(byte) 0xff, 1, 2}, serverKey), "saves", IN_TIME));
    }

    @Test
    void aTicketLargerThanAnyRealOneIsRefused() throws Exception {
        TPeerTicket huge = TICKET.toBuilder().setRequesterId("x".repeat(TicketVerifier.MAX_TICKET_BYTES)).build();
        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED),
                check(sign(huge.toByteArray(), serverKey), "saves", IN_TIME));
    }

    @Test
    void aServerKeyThatIsNotAKeyIsReported() {
        assertThrows(IllegalArgumentException.class, () -> new TicketVerifier(new byte[]{1, 2, 3}, "pc"));
    }
}
