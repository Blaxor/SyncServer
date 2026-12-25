package ro.deiutzentertainment.nodefilesync.server;

import com.google.protobuf.ByteString;
import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateFileException;
import ro.deiutzentertainment.nodefilesync.core.peer.TicketVerifier;
import ro.deiutzentertainment.nodefilesync.proto.TPeerTicket;
import ro.deiutzentertainment.nodefilesync.proto.TSignedTicket;
import ro.deiutzentertainment.nodefilesync.proto.TTicketKey;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;

/**
 * Signs the tickets that let one device ask another for chunks of a share. The key pair is made once and
 * kept in the server's state folder, so tickets stay valid across a restart.
 */
public final class TicketSigner {

    /** How long a ticket works. */
    public static final Duration LIFETIME = Duration.ofMinutes(15);

    /** Name of the key file in the server's state folder. */
    static final String FILE_NAME = "ticket-key.pb";

    private final PrivateKey privateKey;
    private final byte[] publicKey;
    private final Clock clock;

    /** @throws StateFileException when the key file is damaged, or cannot be read or written */
    public TicketSigner(Path stateDir, Clock clock) {
        Path file = stateDir.resolve(FILE_NAME);
        TTicketKey key = Files.exists(file) ? read(file) : create(file);
        this.privateKey = privateKey(key, file);
        this.publicKey = key.getPublicKey().toByteArray();
        this.clock = clock;
    }

    /** The key devices check tickets with. */
    public byte[] publicKey() {
        return publicKey.clone();
    }

    /** A ticket with which the requester may read the folder's chunks from the serving device. */
    public TSignedTicket issue(String requesterId, String servingDeviceId, String folderId) {
        byte[] ticket = TPeerTicket.newBuilder()
                .setRequesterId(requesterId)
                .setServingDeviceId(servingDeviceId)
                .setFolderId(folderId)
                .setExpiresMillis(clock.instant().plus(LIFETIME).toEpochMilli())
                .build().toByteArray();
        try {
            Signature signature = Signature.getInstance(TicketVerifier.ALGORITHM);
            signature.initSign(privateKey);
            signature.update(ticket);
            return TSignedTicket.newBuilder().setTicket(ByteString.copyFrom(ticket))
                    .setSignature(ByteString.copyFrom(signature.sign())).build();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("cannot sign a ticket", e);
        }
    }

    private static TTicketKey read(Path file) {
        try {
            return TTicketKey.parseFrom(Files.readAllBytes(file));
        } catch (IOException e) {
            throw StateFileException.unreadable("cannot read the ticket key " + file, e);
        }
    }

    /** Makes a new key pair and stores it; the atomic write leaves a file only its owner can read. */
    private static TTicketKey create(Path file) {
        TTicketKey key;
        try {
            KeyPair pair = KeyPairGenerator.getInstance(TicketVerifier.ALGORITHM).generateKeyPair();
            key = TTicketKey.newBuilder()
                    .setPrivateKey(ByteString.copyFrom(pair.getPrivate().getEncoded()))
                    .setPublicKey(ByteString.copyFrom(pair.getPublic().getEncoded()))
                    .build();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("cannot make a ticket key", e);
        }
        try {
            AtomicFiles.writeAtomic(file, key.toByteArray());
        } catch (IOException e) {
            throw StateFileException.notWritable("cannot write the ticket key " + file, e);
        }
        return key;
    }

    private static PrivateKey privateKey(TTicketKey key, Path file) {
        try {
            return KeyFactory.getInstance(TicketVerifier.ALGORITHM)
                    .generatePrivate(new PKCS8EncodedKeySpec(key.getPrivateKey().toByteArray()));
        } catch (GeneralSecurityException e) {
            throw StateFileException.unreadable("the ticket key " + file + " is damaged", new IOException(e));
        }
    }
}
