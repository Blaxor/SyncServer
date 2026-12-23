package ro.deiutzentertainment.nodefilesync.server;

import com.google.protobuf.ByteString;
import com.google.protobuf.InvalidProtocolBufferException;
import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateFileException;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.proto.TEnrolledDevice;
import ro.deiutzentertainment.nodefilesync.proto.TEnrolledDevices;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollmentToken;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollmentTokens;
import ro.deiutzentertainment.nodefilesync.proto.TRemovedDevice;
import ro.deiutzentertainment.nodefilesync.proto.TRemovedDevices;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The devices allowed to call the server. A one-time expiring token is exchanged for a device
 * id and a random secret; only hashes of tokens and secrets are stored, in
 * {@code enrollment-tokens.pb}, {@code enrolled-devices.pb} and {@code removed-devices.pb}.
 */
public final class DeviceRegistry {

    /** Last seen is written to disk at most this often per device; it is kept exact in memory. */
    static final long LAST_SEEN_WRITE_INTERVAL_MILLIS = 60_000;

    private static final int SECRET_BYTES = 32;
    private static final int TOKEN_ID_BYTES = 4;

    public record Enrollment(String deviceId, String secret) {
    }

    /** A new token: {@code id} names it in lists, {@code token} is the secret handed to the device. */
    public record CreatedToken(String id, String token, long expiresMillis) {
    }

    public enum AuthOutcome {
        OK,
        /** The device was removed; {@link AuthResult#reason()} says why. */
        REMOVED,
        /** Unknown device or wrong secret. */
        UNKNOWN
    }

    public record AuthResult(AuthOutcome outcome, String reason) {
    }

    private final Path tokensFile;
    private final Path devicesFile;
    private final Path removedFile;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    private final Map<String, TEnrolledDevice> devices = new LinkedHashMap<>();
    private final Map<String, Long> lastSeenWritten = new LinkedHashMap<>();

    public DeviceRegistry(Path stateRoot, Clock clock) {
        this.tokensFile = stateRoot.resolve("enrollment-tokens.pb");
        this.devicesFile = stateRoot.resolve("enrolled-devices.pb");
        this.removedFile = stateRoot.resolve("removed-devices.pb");
        this.clock = clock;
        for (TEnrolledDevice d : readDevices().getDevicesList()) {
            devices.put(d.getDeviceId(), d);
            lastSeenWritten.put(d.getDeviceId(), d.getLastSeenMillis());
        }
    }

    /** Creates a one-time token that expires after {@code validFor}. Only its hash is stored. */
    public synchronized CreatedToken createToken(Duration validFor) {
        String token = randomString();
        long now = clock.millis();
        List<TEnrollmentToken> open = tokens();
        String id;
        do {
            id = HexFormat.of().formatHex(randomBytes(TOKEN_ID_BYTES));
        } while (containsId(open, id));
        long expires = now + validFor.toMillis();
        TEnrollmentTokens.Builder b = TEnrollmentTokens.newBuilder().addAllTokens(open);
        b.addTokens(TEnrollmentToken.newBuilder()
                .setTokenId(id)
                .setTokenHash(hash(token))
                .setCreatedMillis(now)
                .setExpiresMillis(expires));
        write(tokensFile, b.build().toByteArray());
        return new CreatedToken(id, token, expires);
    }

    /** Unspent tokens that have not expired, oldest first. */
    public synchronized List<TEnrollmentToken> tokens() {
        long now = clock.millis();
        return readTokens().getTokensList().stream().filter(t -> t.getExpiresMillis() > now).toList();
    }

    /** Cancels an unspent token. False if no open token has this id. */
    public synchronized boolean revokeToken(String id) {
        List<TEnrollmentToken> open = tokens();
        if (!containsId(open, id)) {
            return false;
        }
        write(tokensFile, TEnrollmentTokens.newBuilder()
                .addAllTokens(open.stream().filter(t -> !t.getTokenId().equals(id)).toList())
                .build().toByteArray());
        return true;
    }

    private static boolean containsId(List<TEnrollmentToken> tokens, String id) {
        return tokens.stream().anyMatch(t -> t.getTokenId().equals(id));
    }

    /**
     * Spends the token and enrolls a device under {@code name}. The name is checked first, so a
     * refused name leaves the token unspent.
     */
    public synchronized Enrollment enroll(String token, String name) throws EnrollmentException {
        List<String> names = devices.values().stream().map(TEnrolledDevice::getName).toList();
        Refusal nameProblem = DeviceNameRules.validate(name, names);
        if (nameProblem != null) {
            throw new EnrollmentException(nameProblem.code(),
                    "device name '" + name + "' " + nameProblem.reason()
                            + ". Choose another name with --name, or remove the existing device on the"
                            + " server first with 'admin device remove <name>'. The token was not used.");
        }

        long now = clock.millis();
        ByteString tokenHash = hash(token == null ? "" : token);
        TEnrollmentTokens.Builder remaining = TEnrollmentTokens.newBuilder();
        boolean found = false;
        for (TEnrollmentToken t : readTokens().getTokensList()) {
            if (t.getExpiresMillis() <= now) {
                continue;
            }
            if (!found && MessageDigest.isEqual(t.getTokenHash().toByteArray(), tokenHash.toByteArray())) {
                found = true;
                continue;
            }
            remaining.addTokens(t);
        }
        if (!found) {
            throw new EnrollmentException(ErrorCode.TOKEN_REFUSED,
                    "the enrollment token is unknown, expired or already used; create a new one on the server");
        }

        String deviceId = UUID.randomUUID().toString();
        String secret = randomString();
        TEnrolledDevice device = TEnrolledDevice.newBuilder()
                .setDeviceId(deviceId)
                .setName(name)
                .setSecretHash(hash(secret))
                .setEnrolledMillis(now)
                .setLastSeenMillis(now)
                .build();
        devices.put(deviceId, device);
        lastSeenWritten.put(deviceId, now);
        write(tokensFile, remaining.build().toByteArray());
        writeDevices();
        return new Enrollment(deviceId, secret);
    }

    /** Checks a call's credentials and, if they are valid, records the server's clock as last seen. */
    public AuthResult authenticate(String deviceId, String secret) {
        return authenticate(deviceId, secret, 0);
    }

    /**
     * Same as {@link #authenticate(String, String)}, and also records the device's clock offset
     * (its time minus the server's) when the call carries the device's time (above zero).
     */
    public synchronized AuthResult authenticate(String deviceId, String secret, long deviceTimeMillis) {
        if (deviceId == null || deviceId.isEmpty() || secret == null || secret.isEmpty()) {
            return new AuthResult(AuthOutcome.UNKNOWN, null);
        }
        byte[] given = hash(secret).toByteArray();
        TEnrolledDevice device = devices.get(deviceId);
        if (device != null) {
            if (!MessageDigest.isEqual(device.getSecretHash().toByteArray(), given)) {
                return new AuthResult(AuthOutcome.UNKNOWN, null);
            }
            long now = clock.millis();
            TEnrolledDevice.Builder seen = device.toBuilder().setLastSeenMillis(now);
            if (deviceTimeMillis > 0) {
                seen.setClockOffsetMillis(deviceTimeMillis - now);
            }
            devices.put(deviceId, seen.build());
            if (now - lastSeenWritten.getOrDefault(deviceId, 0L) >= LAST_SEEN_WRITE_INTERVAL_MILLIS) {
                lastSeenWritten.put(deviceId, now);
                writeDevices();
            }
            return new AuthResult(AuthOutcome.OK, null);
        }
        for (TRemovedDevice r : readRemoved().getDevicesList()) {
            if (r.getDeviceId().equals(deviceId) && MessageDigest.isEqual(r.getSecretHash().toByteArray(), given)) {
                return new AuthResult(AuthOutcome.REMOVED, "this device ('" + r.getName() + "') was removed from the server: "
                        + r.getReason() + ". Enroll again and join into empty folders.");
            }
        }
        return new AuthResult(AuthOutcome.UNKNOWN, null);
    }

    /** Removes a device: its calls are refused from now on and its name is free. Files are not touched. */
    public synchronized boolean remove(String deviceId, String reason) {
        TEnrolledDevice device = devices.remove(deviceId);
        if (device == null) {
            return false;
        }
        lastSeenWritten.remove(deviceId);
        TRemovedDevices.Builder removed = readRemoved().toBuilder();
        removed.addDevices(TRemovedDevice.newBuilder()
                .setDeviceId(deviceId)
                .setName(device.getName())
                .setSecretHash(device.getSecretHash())
                .setRemovedMillis(clock.millis())
                .setReason(reason == null ? "" : reason));
        write(removedFile, removed.build().toByteArray());
        writeDevices();
        return true;
    }

    public synchronized List<TEnrolledDevice> devices() {
        return new ArrayList<>(devices.values());
    }

    public synchronized Optional<TEnrolledDevice> device(String deviceId) {
        return Optional.ofNullable(devices.get(deviceId));
    }

    /** The device with this id, or else with this name ignoring case. */
    public synchronized Optional<TEnrolledDevice> deviceByIdOrName(String idOrName) {
        TEnrolledDevice byId = devices.get(idOrName);
        if (byId != null) {
            return Optional.of(byId);
        }
        String folded = idOrName.toLowerCase(Locale.ROOT);
        return devices.values().stream().filter(d -> d.getName().toLowerCase(Locale.ROOT).equals(folded)).findFirst();
    }

    /** Writes the exact last-seen times now, for example before the server stops. */
    public synchronized void flush() {
        devices.keySet().forEach(id -> lastSeenWritten.put(id, devices.get(id).getLastSeenMillis()));
        writeDevices();
    }

    private void writeDevices() {
        write(devicesFile, TEnrolledDevices.newBuilder().addAllDevices(devices.values()).build().toByteArray());
    }

    private String randomString() {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(SECRET_BYTES));
    }

    private byte[] randomBytes(int count) {
        byte[] bytes = new byte[count];
        random.nextBytes(bytes);
        return bytes;
    }

    private static ByteString hash(String value) {
        try {
            return ByteString.copyFrom(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private TEnrolledDevices readDevices() {
        byte[] bytes = read(devicesFile);
        return parse(devicesFile, () -> TEnrolledDevices.parseFrom(bytes));
    }

    private TEnrollmentTokens readTokens() {
        byte[] bytes = read(tokensFile);
        return parse(tokensFile, () -> TEnrollmentTokens.parseFrom(bytes));
    }

    private TRemovedDevices readRemoved() {
        byte[] bytes = read(removedFile);
        return parse(removedFile, () -> TRemovedDevices.parseFrom(bytes));
    }

    private interface Parser<T> {
        T parse() throws InvalidProtocolBufferException;
    }

    private static <T> T parse(Path file, Parser<T> parser) {
        try {
            return parser.parse();
        } catch (InvalidProtocolBufferException e) {
            throw StateFileException.unreadable("the state file " + file + " is damaged: " + e.getMessage(), e);
        }
    }

    private static byte[] read(Path file) {
        try {
            return AtomicFiles.readOrEmpty(file);
        } catch (IOException e) {
            throw StateFileException.unreadable("could not read the state file " + file + ": " + e, e);
        }
    }

    private static void write(Path file, byte[] bytes) {
        try {
            AtomicFiles.writeAtomic(file, bytes);
        } catch (IOException e) {
            throw StateFileException.notWritable("could not write the state file " + file + ": " + e, e);
        }
    }
}
