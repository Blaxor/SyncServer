package ro.deiutzentertainment.nodefilesync.core.peer;

import com.google.protobuf.InvalidProtocolBufferException;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.proto.TPeerTicket;
import ro.deiutzentertainment.nodefilesync.proto.TSignedTicket;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.SignatureException;
import java.security.spec.X509EncodedKeySpec;
import java.util.Optional;

/**
 * Checks the tickets other devices show this device when they ask it for chunks. A ticket counts only
 * when the server signed it, it names this device and the folder asked for, and it has not expired.
 */
public final class TicketVerifier {

    /** The signature algorithm of tickets. */
    public static final String ALGORITHM = "Ed25519";

    /** The largest ticket that is looked at, well above any real one. */
    static final int MAX_TICKET_BYTES = 1024;

    private final PublicKey serverKey;
    private final String ownDeviceId;

    /**
     * @param serverPublicKey the server's ticket key, as the server sends it
     * @throws IllegalArgumentException when the bytes are not such a key
     */
    public TicketVerifier(byte[] serverPublicKey, String ownDeviceId) {
        try {
            this.serverKey = KeyFactory.getInstance(ALGORITHM).generatePublic(new X509EncodedKeySpec(serverPublicKey));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("the server's ticket key cannot be read", e);
        }
        this.ownDeviceId = ownDeviceId;
    }

    /**
     * Why the ticket does not allow reading the folder, or empty when it does.
     *
     * @param serverTimeMillis the current time by the server's clock
     */
    public Optional<Refusal> refusal(TSignedTicket signed, String folderId, long serverTimeMillis) {
        if (signed.getTicket().size() > MAX_TICKET_BYTES || !isSignedByServer(signed)) {
            return refused("the ticket was not issued by the server");
        }
        TPeerTicket ticket;
        try {
            ticket = TPeerTicket.parseFrom(signed.getTicket());
        } catch (InvalidProtocolBufferException e) {
            return refused("the ticket cannot be read");
        }
        if (!ticket.getServingDeviceId().equals(ownDeviceId)) {
            return refused("the ticket is for another device");
        }
        if (!ticket.getFolderId().equals(folderId)) {
            return refused("the ticket is for another folder");
        }
        if (serverTimeMillis >= ticket.getExpiresMillis()) {
            return Optional.of(new Refusal(ErrorCode.TICKET_EXPIRED, "the ticket has expired"));
        }
        return Optional.empty();
    }

    private boolean isSignedByServer(TSignedTicket signed) {
        try {
            Signature signature = Signature.getInstance(ALGORITHM);
            signature.initVerify(serverKey);
            signature.update(signed.getTicket().toByteArray());
            return signature.verify(signed.getSignature().toByteArray());
        } catch (SignatureException e) {
            return false;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("cannot check ticket signatures", e);
        }
    }

    private static Optional<Refusal> refused(String reason) {
        return Optional.of(new Refusal(ErrorCode.TICKET_REFUSED, reason));
    }
}
