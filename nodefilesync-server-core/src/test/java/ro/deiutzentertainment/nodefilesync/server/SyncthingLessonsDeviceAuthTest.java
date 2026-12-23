package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Enrollment tokens and device secrets: randomness, one-time use, persistence and odd input. */
class SyncthingLessonsDeviceAuthTest {

    @TempDir
    Path state;

    private MutableClock clock;
    private DeviceRegistry registry;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        registry = new DeviceRegistry(state, clock);
    }

    @Test
    void tokensAndSecretsAreLongDistinctAndUseTheWholeUrlSafeAlphabet() throws Exception {
        Set<String> seen = new HashSet<>();
        Set<Character> characters = new HashSet<>();
        for (int i = 0; i < 400; i++) {
            DeviceRegistry.CreatedToken token = registry.createToken(Duration.ofHours(1));
            DeviceRegistry.Enrollment enrollment = registry.enroll(token.token(), "Device" + i);
            for (String value : new String[]{token.token(), enrollment.secret()}) {
                assertTrue(seen.add(value), "repeated value");
                assertEquals(32, Base64.getUrlDecoder().decode(value).length);
                value.chars().forEach(c -> characters.add((char) c));
            }
        }
        assertEquals(64, characters.size());
    }

    @Test
    void aTokenIsStoredOnlyAsAHash() throws Exception {
        DeviceRegistry.CreatedToken token = registry.createToken(Duration.ofHours(1));
        byte[] stored = Files.readAllBytes(state.resolve("enrollment-tokens.pb"));
        assertFalse(new String(stored, StandardCharsets.ISO_8859_1).contains(token.token()));
    }

    @Test
    void invalidMissingReusedAndExpiredTokensNeverEnroll() throws Exception {
        DeviceRegistry.CreatedToken used = registry.createToken(Duration.ofHours(1));
        registry.enroll(used.token(), "First");
        DeviceRegistry.CreatedToken expiring = registry.createToken(Duration.ofMinutes(5));
        clock.advance(Duration.ofMinutes(6));

        for (String token : new String[]{null, "", " ", "unknown", used.token(), expiring.token()}) {
            EnrollmentException e = assertThrows(EnrollmentException.class, () -> registry.enroll(token, "Second"));
            assertEquals(ErrorCode.TOKEN_REFUSED, e.code());
        }
        assertEquals(1, registry.devices().size());
    }

    @Test
    void aTokenUsedByManyThreadsAtOnceEnrollsExactlyOneDevice() throws Exception {
        DeviceRegistry.CreatedToken token = registry.createToken(Duration.ofHours(1));
        AtomicInteger enrolled = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            List<Future<?>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                String name = "Device" + i;
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        registry.enroll(token.token(), name);
                        enrolled.incrementAndGet();
                    } catch (EnrollmentException expected) {
                        // refused
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> r : results) {
                r.get();
            }
        }
        assertEquals(1, enrolled.get());
        assertEquals(1, registry.devices().size());
    }

    @Test
    void deviceIdentityAndRemovalSurviveARestart() throws Exception {
        DeviceRegistry.Enrollment kept = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "Kept");
        DeviceRegistry.Enrollment gone = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "Gone");
        registry.remove(gone.deviceId(), "lost");
        registry.flush();

        DeviceRegistry restarted = new DeviceRegistry(state, clock);
        assertEquals(DeviceRegistry.AuthOutcome.OK, restarted.authenticate(kept.deviceId(), kept.secret()).outcome());
        assertEquals(DeviceRegistry.AuthOutcome.REMOVED, restarted.authenticate(gone.deviceId(), gone.secret()).outcome());
        assertEquals(1, restarted.devices().size());
        assertEquals(kept.deviceId(), restarted.devices().get(0).getDeviceId());
    }

    @Test
    void oddIdsAndSecretsAreRejectedWithoutAnError() throws Exception {
        DeviceRegistry.Enrollment device = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "Dev");
        String[] ids = {null, "", " ", "x", "x".repeat(10_000), "é\u0000#", device.deviceId().substring(1)};
        for (String id : ids) {
            for (String secret : new String[]{null, "", device.secret(), "x".repeat(10_000)}) {
                assertEquals(DeviceRegistry.AuthOutcome.UNKNOWN, registry.authenticate(id, secret).outcome());
            }
        }
        assertEquals(DeviceRegistry.AuthOutcome.UNKNOWN, registry.authenticate(device.deviceId(), "wrong").outcome());
    }

    @Test
    void aDeviceRemovedWhileItsCallsAreInFlightIsToldSoNeverCrashes() throws Exception {
        DeviceRegistry.Enrollment device = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "Dev");
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Future<Boolean>> callers = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                callers.add(pool.submit(() -> {
                    for (int n = 0; n < 2000; n++) {
                        DeviceRegistry.AuthOutcome o = registry.authenticate(device.deviceId(), device.secret()).outcome();
                        if (o == DeviceRegistry.AuthOutcome.UNKNOWN) {
                            return false;
                        }
                    }
                    return true;
                }));
            }
            Thread.sleep(20);
            assertTrue(pool.submit(() -> registry.remove(device.deviceId(), "stolen")).get());
            for (Future<Boolean> c : callers) {
                assertTrue(c.get());
            }
        }
        assertEquals(DeviceRegistry.AuthOutcome.REMOVED, registry.authenticate(device.deviceId(), device.secret()).outcome());
    }

    @Test
    void manyDevicesEnrollingAtOnceAreAllStored() throws Exception {
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            tokens.add(registry.createToken(Duration.ofHours(1)).token());
        }
        try (ExecutorService pool = Executors.newFixedThreadPool(10)) {
            List<Future<DeviceRegistry.Enrollment>> results = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                String token = tokens.get(i);
                String name = "Device" + i;
                results.add(pool.submit(() -> registry.enroll(token, name)));
            }
            for (Future<DeviceRegistry.Enrollment> r : results) {
                r.get();
            }
        }
        assertEquals(20, new DeviceRegistry(state, clock).devices().size());
    }

    @Test
    void aCorruptDeviceFileFailsReadablyAndIsLeftUntouched() throws Exception {
        registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "Dev");
        registry.flush();
        byte[] corrupt = {0x0A, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x7F};
        Files.write(state.resolve("enrolled-devices.pb"), corrupt);

        assertThrows(UncheckedIOException.class, () -> new DeviceRegistry(state, clock));
        assertArrayEquals(corrupt, Files.readAllBytes(state.resolve("enrolled-devices.pb")));
    }
}
