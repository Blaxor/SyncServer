package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateFileException;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.proto.TEnrolledDevice;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeviceRegistryTest {

    @TempDir
    Path state;

    private MutableClock clock;
    private DeviceRegistry registry;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
        registry = new DeviceRegistry(state, clock);
    }

    @Test
    void aTokenIsExchangedForAnIdAndASecret() throws Exception {
        String token = registry.createToken(Duration.ofHours(1)).token();
        DeviceRegistry.Enrollment e = registry.enroll(token, "laptop");

        assertFalse(e.deviceId().isEmpty());
        assertTrue(e.secret().length() >= 40, "secret should carry at least 32 random bytes");
        assertEquals(DeviceRegistry.AuthOutcome.OK, registry.authenticate(e.deviceId(), e.secret()).outcome());
        assertEquals("laptop", registry.device(e.deviceId()).orElseThrow().getName());
    }

    @Test
    void theServerStoresNeitherTheSecretNorTheToken() throws Exception {
        String token = registry.createToken(Duration.ofHours(1)).token();
        DeviceRegistry.Enrollment e = registry.enroll(token, "laptop");
        String other = registry.createToken(Duration.ofHours(1)).token();

        try (var files = Files.walk(state)) {
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                String content = new String(Files.readAllBytes(p), StandardCharsets.ISO_8859_1);
                assertFalse(content.contains(e.secret()), p + " holds the secret");
                assertFalse(content.contains(token), p + " holds the spent token");
                assertFalse(content.contains(other), p + " holds the open token");
            }
        }
    }

    @Test
    void aTokenWorksOnlyOnce() throws Exception {
        String token = registry.createToken(Duration.ofHours(1)).token();
        registry.enroll(token, "laptop");

        EnrollmentException ex = assertThrows(EnrollmentException.class, () -> registry.enroll(token, "desktop"));
        assertEquals(ErrorCode.TOKEN_REFUSED, ex.code());
        assertEquals(1, registry.devices().size());
    }

    @Test
    void anExpiredTokenIsRefused() {
        String token = registry.createToken(Duration.ofMinutes(10)).token();
        clock.advance(Duration.ofMinutes(10));

        EnrollmentException ex = assertThrows(EnrollmentException.class, () -> registry.enroll(token, "laptop"));
        assertEquals(ErrorCode.TOKEN_REFUSED, ex.code());
    }

    @Test
    void anUnknownTokenIsRefused() {
        EnrollmentException ex = assertThrows(EnrollmentException.class, () -> registry.enroll("made-up", "laptop"));
        assertEquals(ErrorCode.TOKEN_REFUSED, ex.code());
    }

    @Test
    void aTakenNameFailsBeforeTheTokenIsSpent() throws Exception {
        registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        String token = registry.createToken(Duration.ofHours(1)).token();

        EnrollmentException ex = assertThrows(EnrollmentException.class, () -> registry.enroll(token, "LAPTOP"));
        assertEquals(ErrorCode.DEVICE_NAME_TAKEN, ex.code());
        assertTrue(ex.getMessage().contains("--name"), ex.getMessage());
        assertTrue(ex.getMessage().contains("admin device remove"), ex.getMessage());

        DeviceRegistry.Enrollment e = registry.enroll(token, "desktop");
        assertFalse(e.deviceId().isEmpty());
    }

    @Test
    void anInvalidNameFailsBeforeTheTokenIsSpent() throws Exception {
        String token = registry.createToken(Duration.ofHours(1)).token();
        assertThrows(EnrollmentException.class, () -> registry.enroll(token, "my pc"));
        registry.enroll(token, "my-pc");
    }

    @Test
    void eachEnrollmentGetsItsOwnIdAndSecret() throws Exception {
        DeviceRegistry.Enrollment a = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "a");
        DeviceRegistry.Enrollment b = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "b");
        assertNotEquals(a.deviceId(), b.deviceId());
        assertNotEquals(a.secret(), b.secret());
    }

    @Test
    void anUnknownDeviceOrAWrongSecretIsRefusedWithoutAReason() throws Exception {
        DeviceRegistry.Enrollment e = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");

        DeviceRegistry.AuthResult wrongSecret = registry.authenticate(e.deviceId(), "nope");
        assertEquals(DeviceRegistry.AuthOutcome.UNKNOWN, wrongSecret.outcome());
        assertEquals(DeviceRegistry.AuthOutcome.UNKNOWN, registry.authenticate("no-such-id", e.secret()).outcome());
        assertEquals(DeviceRegistry.AuthOutcome.UNKNOWN, registry.authenticate("", "").outcome());
    }

    @Test
    void aRemovedDeviceWithItsSecretIsToldWhy() throws Exception {
        DeviceRegistry.Enrollment e = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        assertTrue(registry.remove(e.deviceId(), "laptop was sold"));

        DeviceRegistry.AuthResult r = registry.authenticate(e.deviceId(), e.secret());
        assertEquals(DeviceRegistry.AuthOutcome.REMOVED, r.outcome());
        assertTrue(r.reason().contains("laptop was sold"), r.reason());

        assertEquals(DeviceRegistry.AuthOutcome.UNKNOWN, registry.authenticate(e.deviceId(), "guess").outcome());
    }

    @Test
    void removalFreesTheName() throws Exception {
        DeviceRegistry.Enrollment e = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        registry.remove(e.deviceId(), "reinstalled");

        DeviceRegistry.Enrollment again = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        assertNotEquals(e.deviceId(), again.deviceId());
        assertEquals(DeviceRegistry.AuthOutcome.REMOVED, registry.authenticate(e.deviceId(), e.secret()).outcome());
    }

    @Test
    void removingAnUnknownDeviceReturnsFalse() {
        assertFalse(registry.remove("no-such-id", "x"));
    }

    @Test
    void lastSeenIsTheServerClockAtTheLastAuthenticatedCall() throws Exception {
        DeviceRegistry.Enrollment e = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        assertEquals(clock.millis(), registry.device(e.deviceId()).orElseThrow().getLastSeenMillis());

        clock.advance(Duration.ofHours(2));
        registry.authenticate(e.deviceId(), e.secret());
        assertEquals(clock.millis(), registry.device(e.deviceId()).orElseThrow().getLastSeenMillis());

        long before = clock.millis();
        clock.advance(Duration.ofHours(1));
        registry.authenticate(e.deviceId(), "wrong");
        assertEquals(before, registry.device(e.deviceId()).orElseThrow().getLastSeenMillis());
    }

    @Test
    void clockOffsetIsTheDeviceTimeMinusTheServerTime() throws Exception {
        DeviceRegistry.Enrollment e = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");

        registry.authenticate(e.deviceId(), e.secret(), clock.millis() + 420_000);
        assertEquals(420_000, registry.device(e.deviceId()).orElseThrow().getClockOffsetMillis());

        registry.authenticate(e.deviceId(), e.secret(), clock.millis() - 3_000);
        assertEquals(-3_000, registry.device(e.deviceId()).orElseThrow().getClockOffsetMillis());
    }

    @Test
    void aCallWithoutDeviceTimeOrWithAWrongSecretKeepsTheLastOffset() throws Exception {
        DeviceRegistry.Enrollment e = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        registry.authenticate(e.deviceId(), e.secret(), clock.millis() + 60_000);

        registry.authenticate(e.deviceId(), e.secret());
        registry.authenticate(e.deviceId(), "wrong", clock.millis() - 999_000);

        assertEquals(60_000, registry.device(e.deviceId()).orElseThrow().getClockOffsetMillis());
    }

    @Test
    void clockOffsetSurvivesARestart() throws Exception {
        DeviceRegistry.Enrollment e = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        registry.authenticate(e.deviceId(), e.secret(), clock.millis() + 420_000);
        registry.flush();

        assertEquals(420_000, new DeviceRegistry(state, clock).device(e.deviceId()).orElseThrow().getClockOffsetMillis());
    }

    @Test
    void lastSeenSurvivesARestartToTheMinute() throws Exception {
        DeviceRegistry.Enrollment e = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        clock.advance(Duration.ofHours(3));
        registry.authenticate(e.deviceId(), e.secret());
        long seen = clock.millis();
        clock.advance(Duration.ofSeconds(20));
        registry.authenticate(e.deviceId(), e.secret());

        TEnrolledDevice reloaded = new DeviceRegistry(state, clock).device(e.deviceId()).orElseThrow();
        assertTrue(Math.abs(reloaded.getLastSeenMillis() - seen) <= 60_000, "persisted last seen too old");
    }

    @Test
    void devicesTokensAndRemovalsSurviveARestart() throws Exception {
        DeviceRegistry.Enrollment kept = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "kept");
        DeviceRegistry.Enrollment gone = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "gone");
        registry.remove(gone.deviceId(), "old");
        String open = registry.createToken(Duration.ofHours(1)).token();

        DeviceRegistry reloaded = new DeviceRegistry(state, clock);
        assertEquals(DeviceRegistry.AuthOutcome.OK, reloaded.authenticate(kept.deviceId(), kept.secret()).outcome());
        assertEquals(DeviceRegistry.AuthOutcome.REMOVED, reloaded.authenticate(gone.deviceId(), gone.secret()).outcome());
        reloaded.enroll(open, "new");
        assertEquals(2, reloaded.devices().size());
    }

    @Test
    void openTokensAreListedByIdWithTheirExpiry() {
        DeviceRegistry.CreatedToken a = registry.createToken(Duration.ofHours(1));
        DeviceRegistry.CreatedToken b = registry.createToken(Duration.ofHours(2));

        var listed = registry.tokens();
        assertEquals(java.util.List.of(a.id(), b.id()), listed.stream().map(t -> t.getTokenId()).toList());
        assertEquals(clock.millis() + Duration.ofHours(2).toMillis(), listed.get(1).getExpiresMillis());
        assertEquals(b.expiresMillis(), listed.get(1).getExpiresMillis());
        assertNotEquals(a.id(), a.token());
    }

    @Test
    void spentAndExpiredTokensAreNotListed() throws Exception {
        DeviceRegistry.CreatedToken spent = registry.createToken(Duration.ofHours(1));
        registry.createToken(Duration.ofMinutes(1));
        DeviceRegistry.CreatedToken open = registry.createToken(Duration.ofHours(1));
        registry.enroll(spent.token(), "laptop");
        clock.advance(Duration.ofMinutes(2));

        assertEquals(java.util.List.of(open.id()), registry.tokens().stream().map(t -> t.getTokenId()).toList());
    }

    @Test
    void aRevokedTokenCanNoLongerBeUsed() {
        DeviceRegistry.CreatedToken t = registry.createToken(Duration.ofHours(1));
        assertTrue(registry.revokeToken(t.id()));

        assertTrue(registry.tokens().isEmpty());
        EnrollmentException e = assertThrows(EnrollmentException.class, () -> registry.enroll(t.token(), "laptop"));
        assertEquals(ErrorCode.TOKEN_REFUSED, e.code());
    }

    @Test
    void revokingAnUnknownTokenChangesNothing() {
        DeviceRegistry.CreatedToken t = registry.createToken(Duration.ofHours(1));
        assertFalse(registry.revokeToken("nope"));
        assertEquals(1, registry.tokens().size());
        assertEquals(t.id(), registry.tokens().get(0).getTokenId());
    }

    @Test
    void aDamagedDeviceFileIsReportedWithItsNameAndCode() throws Exception {
        registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        Path damaged = state.resolve("enrolled-devices.pb");
        assertTrue(Files.exists(damaged));
        Files.write(damaged, new byte[]{(byte) 0xff, (byte) 0xff});

        StateFileException e = assertThrows(StateFileException.class,
                () -> new DeviceRegistry(state, clock).devices());
        assertEquals(ErrorCode.STATE_FILE_UNREADABLE, e.code());
        assertTrue(e.getMessage().contains(damaged.toString()), e.getMessage());
    }
}
